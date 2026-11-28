package app.hypertrophy.core.kinematics

import kotlin.math.abs

/** Specific local movement patterns recognised before the coarse analyzer kind. */
enum class ExercisePattern(val label: String, val kind: ExerciseKind) {
    BACK_SQUAT("Back Squat", ExerciseKind.SQUAT),
    ROMANIAN_DEADLIFT("Romanian Deadlift", ExerciseKind.HINGE),
    BENCH_PRESS("Bench Press", ExerciseKind.PUSH),
    OVERHEAD_PRESS("Overhead Press", ExerciseKind.PUSH),
    PULL_UP("Pull-Up", ExerciseKind.PULL),
    BARBELL_ROW("Barbell Row", ExerciseKind.PULL),
    BICEP_CURL("Bicep Curl", ExerciseKind.CURL_RAISE),
    LATERAL_RAISE("Lateral Raise", ExerciseKind.CURL_RAISE),
    UNKNOWN("Unknown", ExerciseKind.UNKNOWN),
}

/** Result of a Quick Workout auto-classification pass. */
data class ExerciseClassification(
    val kind: ExerciseKind,
    val confidence: Float,
    val reason: String,
    val pattern: ExercisePattern = ExercisePattern.UNKNOWN,
)

/**
 * Sliding-window exercise classifier for Quick Workout mode.
 *
 * The classifier keeps the latest [windowSize] frames (60 frames by default,
 * roughly two seconds at 30 fps) and compares the variance of joint
 * velocities. Lower-body dominance separates squats from hinges using average
 * torso inclination. Upper-body dominance uses wrist travel, shoulder rise, and
 * elbow excursion to separate presses, rows, pull-ups, curls, and raises.
 *
 * The clearer limb is selected from the whole window, so an occluded left arm
 * or leg does not silently disable recognition. Everything runs on-device.
 */
class ExerciseAutoClassifier(
    private val windowSize: Int = 60,
) {
    private val window = ArrayDeque<PoseFrame>()

    val frameCount: Int get() = window.size
    val isReady: Boolean get() = window.size >= windowSize

    fun addFrame(frame: PoseFrame) {
        window.addLast(frame)
        while (window.size > windowSize) window.removeFirst()
    }

    fun reset() = window.clear()

    fun classify(): ExerciseClassification? {
        if (!isReady) return null
        val frames = window.toList()

        val legSide = preferredSide(frames, LEFT_LEG, RIGHT_LEG)
        val armSide = preferredSide(frames, LEFT_ARM, RIGHT_ARM)

        val kneeAngles = frames.mapNotNull { kneeAngle(it, legSide) }
        val elbowAngles = frames.mapNotNull { elbowAngle(it, armSide) }
        if (kneeAngles.size < 10 || elbowAngles.size < 10) return null

        val kneeRange = range(kneeAngles)
        val elbowRange = range(elbowAngles)
        val kneeVelocityVariance = maxOf(
            velocityVariance(frames, PoseLandmarks.LEFT_KNEE, PoseLandmarks.RIGHT_KNEE, legSide),
            velocityVariance(frames, PoseLandmarks.LEFT_ANKLE, PoseLandmarks.RIGHT_ANKLE, legSide),
        )
        val upperVelocityVariance = maxOf(
            velocityVariance(frames, PoseLandmarks.LEFT_ELBOW, PoseLandmarks.RIGHT_ELBOW, armSide),
            velocityVariance(frames, PoseLandmarks.LEFT_WRIST, PoseLandmarks.RIGHT_WRIST, armSide),
        )
        if (kneeVelocityVariance + upperVelocityVariance < MIN_MOVEMENT) {
            return ExerciseClassification(
                kind = ExerciseKind.UNKNOWN,
                confidence = 0f,
                reason = "Not enough movement",
                pattern = ExercisePattern.UNKNOWN,
            )
        }

        val lowerDominant = kneeVelocityVariance > upperVelocityVariance * 1.2f
        val upperDominant = upperVelocityVariance > kneeVelocityVariance * 1.2f

        if (lowerDominant && kneeRange >= 20f) {
            val lean = averageTorsoLean(frames)
            val pattern = if (lean >= HINGE_LEAN_DEGREES) {
                ExercisePattern.ROMANIAN_DEADLIFT
            } else {
                ExercisePattern.BACK_SQUAT
            }
            return ExerciseClassification(
                kind = pattern.kind,
                confidence = confidenceOf(kneeVelocityVariance, upperVelocityVariance),
                reason = "Knee excursion ${kneeRange.toInt()} deg, torso lean ${lean.toInt()} deg",
                pattern = pattern,
            )
        }

        if (upperDominant && elbowRange >= MIN_UPPER_ELBOW_RANGE) {
            val shoulderYRange = coordinateRange(
                frames, PoseLandmarks.LEFT_SHOULDER, PoseLandmarks.RIGHT_SHOULDER, armSide, Landmark::y,
            )
            val wristYRange = coordinateRange(
                frames, PoseLandmarks.LEFT_WRIST, PoseLandmarks.RIGHT_WRIST, armSide, Landmark::y,
            )
            val wristXRange = coordinateRange(
                frames, PoseLandmarks.LEFT_WRIST, PoseLandmarks.RIGHT_WRIST, armSide, Landmark::x,
            )
            val minWristY = minCoordinate(
                frames, PoseLandmarks.LEFT_WRIST, PoseLandmarks.RIGHT_WRIST, armSide, Landmark::y,
            )
            val minShoulderY = minCoordinate(
                frames, PoseLandmarks.LEFT_SHOULDER, PoseLandmarks.RIGHT_SHOULDER, armSide, Landmark::y,
            )
            val lean = averageTorsoLean(frames)

            val horizontalTravel = wristXRange > wristYRange * 1.3f && wristXRange > 0.08f
            val verticalTravel = wristYRange > wristXRange * 1.4f
            val overhead = minWristY != null && minShoulderY != null &&
                shoulderYRange < STABLE_SHOULDER_RANGE &&
                minWristY < minShoulderY - OVERHEAD_MARGIN

            val pattern = when {
                overhead -> ExercisePattern.OVERHEAD_PRESS
                horizontalTravel && elbowRange < LATERAL_RAISE_MAX_ELBOW_RANGE &&
                    wristYRange < LATERAL_RAISE_MAX_WRIST_Y_RANGE ->
                    ExercisePattern.LATERAL_RAISE
                horizontalTravel -> ExercisePattern.BARBELL_ROW
                verticalTravel && shoulderYRange < STABLE_SHOULDER_RANGE &&
                    lean < CURL_LEAN_DEGREES -> ExercisePattern.BICEP_CURL
                verticalTravel -> ExercisePattern.PULL_UP
                else -> ExercisePattern.BENCH_PRESS
            }

            return ExerciseClassification(
                kind = pattern.kind,
                confidence = confidenceOf(upperVelocityVariance, kneeVelocityVariance),
                reason = "${pattern.label}: elbow ${elbowRange.toInt()} deg, wrist " +
                    "${(wristYRange * 100).toInt()}/${(wristXRange * 100).toInt()}",
                pattern = pattern,
            )
        }

        return ExerciseClassification(
            kind = ExerciseKind.UNKNOWN,
            confidence = 0.2f,
            reason = "Ambiguous movement",
            pattern = ExercisePattern.UNKNOWN,
        )
    }

    private fun preferredSide(
        frames: List<PoseFrame>,
        leftIndices: IntArray,
        rightIndices: IntArray,
    ): BodySide {
        val left = frames.sumOf { PoseMath.sideVisibility(it, leftIndices).toDouble() }
        val right = frames.sumOf { PoseMath.sideVisibility(it, rightIndices).toDouble() }
        return if (right > left + SIDE_VISIBILITY_MARGIN * frames.size) {
            BodySide.RIGHT
        } else {
            BodySide.LEFT
        }
    }

    private fun index(side: BodySide, left: Int, right: Int): Int =
        if (side == BodySide.LEFT) left else right

    private fun kneeAngle(frame: PoseFrame, side: BodySide): Float? = PoseMath.angleBetween(
        frame.landmark(index(side, PoseLandmarks.LEFT_HIP, PoseLandmarks.RIGHT_HIP)),
        frame.landmark(index(side, PoseLandmarks.LEFT_KNEE, PoseLandmarks.RIGHT_KNEE)),
        frame.landmark(index(side, PoseLandmarks.LEFT_ANKLE, PoseLandmarks.RIGHT_ANKLE)),
    )

    private fun elbowAngle(frame: PoseFrame, side: BodySide): Float? = PoseMath.angleBetween(
        frame.landmark(index(side, PoseLandmarks.LEFT_SHOULDER, PoseLandmarks.RIGHT_SHOULDER)),
        frame.landmark(index(side, PoseLandmarks.LEFT_ELBOW, PoseLandmarks.RIGHT_ELBOW)),
        frame.landmark(index(side, PoseLandmarks.LEFT_WRIST, PoseLandmarks.RIGHT_WRIST)),
    )

    private fun averageTorsoLean(frames: List<PoseFrame>): Float {
        val samples = frames.mapNotNull {
            PoseMath.torsoInclination(
                it.landmark(PoseLandmarks.LEFT_SHOULDER),
                it.landmark(PoseLandmarks.RIGHT_SHOULDER),
                it.landmark(PoseLandmarks.LEFT_HIP),
                it.landmark(PoseLandmarks.RIGHT_HIP),
            )
        }
        return if (samples.isEmpty()) 0f else samples.average().toFloat()
    }

    /**
     * Variance of per-axis joint velocities over the window. Per-axis terms
     * matter because a constant-speed rotation has near-zero variance in speed
     * magnitude while each axis still accelerates and decelerates.
     */
    private fun velocityVariance(
        frames: List<PoseFrame>,
        leftIndex: Int,
        rightIndex: Int,
        side: BodySide,
    ): Float {
        val joint = index(side, leftIndex, rightIndex)
        val vx = ArrayList<Float>(frames.size)
        val vy = ArrayList<Float>(frames.size)
        val vz = ArrayList<Float>(frames.size)

        for (i in 1 until frames.size) {
            val previous = frames[i - 1]
            val current = frames[i]
            val a = previous.landmark(joint) ?: continue
            val b = current.landmark(joint) ?: continue
            if (!PoseMath.isVisible(a) || !PoseMath.isVisible(b)) continue
            val dt = (current.timestampMillis - previous.timestampMillis).coerceAtLeast(1L)
            val seconds = dt / 1000f
            vx += (b.x - a.x) / seconds
            vy += (b.y - a.y) / seconds
            vz += (b.z - a.z) / seconds
        }
        if (vx.size < 2) return 0f

        return variance(vx) + variance(vy) + variance(vz)
    }

    private fun variance(values: List<Float>): Float {
        val mean = values.average().toFloat()
        return values.sumOf { value ->
            val delta = (value - mean).toDouble()
            delta * delta
        }.div(values.size).toFloat()
    }

    private fun coordinateRange(
        frames: List<PoseFrame>,
        leftIndex: Int,
        rightIndex: Int,
        side: BodySide,
        selector: (Landmark) -> Float,
    ): Float {
        val values = visibleValues(frames, leftIndex, rightIndex, side, selector)
        if (values.isEmpty()) return 0f
        return abs(values.maxOrNull()!! - values.minOrNull()!!)
    }

    private fun minCoordinate(
        frames: List<PoseFrame>,
        leftIndex: Int,
        rightIndex: Int,
        side: BodySide,
        selector: (Landmark) -> Float,
    ): Float? = visibleValues(frames, leftIndex, rightIndex, side, selector).minOrNull()

    private fun visibleValues(
        frames: List<PoseFrame>,
        leftIndex: Int,
        rightIndex: Int,
        side: BodySide,
        selector: (Landmark) -> Float,
    ): List<Float> = frames.mapNotNull { frame ->
        frame.landmark(index(side, leftIndex, rightIndex))
            ?.takeIf { PoseMath.isVisible(it) }
            ?.let(selector)
    }

    private fun range(values: List<Float>): Float =
        values.maxOrNull()!! - values.minOrNull()!!

    private fun confidenceOf(dominant: Float, other: Float): Float {
        val total = dominant + other
        if (total <= 1e-6f) return 0.5f
        return (dominant / total).coerceIn(0.5f, 0.99f)
    }

    private companion object {
        const val MIN_MOVEMENT = 0.0005f
        const val HINGE_LEAN_DEGREES = 40f
        const val CURL_LEAN_DEGREES = 30f
        const val MIN_UPPER_ELBOW_RANGE = 25f
        const val LATERAL_RAISE_MAX_ELBOW_RANGE = 110f
        const val LATERAL_RAISE_MAX_WRIST_Y_RANGE = 0.01f
        const val STABLE_SHOULDER_RANGE = 0.06f
        const val OVERHEAD_MARGIN = 0.04f
        const val SIDE_VISIBILITY_MARGIN = 0.08f

        val LEFT_LEG = intArrayOf(
            PoseLandmarks.LEFT_HIP,
            PoseLandmarks.LEFT_KNEE,
            PoseLandmarks.LEFT_ANKLE,
        )
        val RIGHT_LEG = intArrayOf(
            PoseLandmarks.RIGHT_HIP,
            PoseLandmarks.RIGHT_KNEE,
            PoseLandmarks.RIGHT_ANKLE,
        )
        val LEFT_ARM = intArrayOf(
            PoseLandmarks.LEFT_SHOULDER,
            PoseLandmarks.LEFT_ELBOW,
            PoseLandmarks.LEFT_WRIST,
        )
        val RIGHT_ARM = intArrayOf(
            PoseLandmarks.RIGHT_SHOULDER,
            PoseLandmarks.RIGHT_ELBOW,
            PoseLandmarks.RIGHT_WRIST,
        )
    }
}
