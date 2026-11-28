package app.hypertrophy.core.kinematics

import kotlin.math.abs

/** Real-time form rules evaluated against the current pose frame. */
enum class FormFault {
    KNEE_CAVE,
    TORSO_LEAN,
    INSUFFICIENT_DEPTH,
    BAR_PATH_ASYMMETRY,
    HEEL_RISE,
    ELBOW_FLARE,
    SHOULDER_SHRUG,
    WRIST_DEVIATION,
    BACK_ROUNDED,
    KNEE_BEND,
    ELBOW_DRIFT,
}

/**
 * A spoken/visual correction. [jointIndex] points at the MediaPipe landmark to
 * pulse crimson in the skeleton overlay.
 */
data class FormCue(
    val fault: FormFault,
    val message: String,
    val jointIndex: Int,
    val severity: Float,
    val timestampMillis: Long,
)

private data class FormRule(
    val fault: FormFault,
    val kinds: Set<ExerciseKind>,
    val phases: Set<RepPhase>,
    val priority: Float,
    val whenKind: (ExerciseKind) -> Boolean = { true },
    val detect: (PoseFrame, BiomechanicalAnalyzer, Float?) -> FormCue?,
)

/**
 * Evaluates exercise-aware form rules for the active phase and emits the
 * highest-priority violation.
 *
 * A global minimum gap prevents overlapping voice cues, while a longer
 * [throttleMs] prevents the same fault from repeating. [cueHistory] keeps a
 * bounded record so recap and analytics can report recurring faults without
 * storing any raw pose data.
 */
class FormFaultDetector(
    private val throttleMs: Long = 4_000L,
    private val kneeCaveRatio: Float = 0.45f,
    private val shoulderAsymmetry: Float = 0.035f,
) {
    var lastCue: FormCue? = null
        private set

    val cueHistory: List<FormCue> get() = history.toList()

    /** Aggregate fault counts without revealing any raw pose data. */
    val faultCounts: Map<FormFault, Int> get() = history.groupingBy { it.fault }.eachCount()

    private val history = ArrayDeque<FormCue>()
    private val lastCueAtByFault = mutableMapOf<FormFault, Long>()
    private var lastEmittedAtMs: Long? = null

    private val rules = listOf(
        FormRule(
            FormFault.KNEE_CAVE,
            setOf(ExerciseKind.SQUAT),
            DOWN_PHASES,
            priority = 1.25f,
        ) { frame, _, _ -> kneeCaveCue(frame) },
        FormRule(
            FormFault.HEEL_RISE,
            setOf(ExerciseKind.SQUAT),
            DOWN_PHASES,
            priority = 1f,
        ) { frame, _, _ -> heelRiseCue(frame) },
        FormRule(
            FormFault.TORSO_LEAN,
            setOf(
                ExerciseKind.SQUAT,
                ExerciseKind.PUSH,
                ExerciseKind.PULL,
                ExerciseKind.CURL_RAISE,
            ),
            ACTIVE_PHASES,
            priority = 1.1f,
        ) { frame, analyzer, _ -> torsoLeanCue(frame, analyzer) },
        FormRule(
            FormFault.BACK_ROUNDED,
            setOf(ExerciseKind.HINGE),
            ACTIVE_PHASES,
            priority = 1.2f,
        ) { frame, analyzer, _ -> backRoundedCue(frame, analyzer) },
        FormRule(
            FormFault.KNEE_BEND,
            setOf(ExerciseKind.HINGE),
            DOWN_PHASES,
            priority = 0.9f,
        ) { frame, _, _ -> kneeBendCue(frame) },
        FormRule(
            FormFault.ELBOW_FLARE,
            setOf(ExerciseKind.PUSH, ExerciseKind.PULL),
            ACTIVE_PHASES,
            priority = 1.15f,
        ) { frame, _, _ -> elbowFlareCue(frame) },
        FormRule(
            FormFault.SHOULDER_SHRUG,
            setOf(ExerciseKind.PUSH, ExerciseKind.PULL),
            ACTIVE_PHASES,
            priority = 1f,
        ) { frame, _, _ -> shoulderShrugCue(frame) },
        FormRule(
            FormFault.WRIST_DEVIATION,
            setOf(ExerciseKind.PUSH, ExerciseKind.PULL),
            ACTIVE_PHASES,
            priority = 0.85f,
        ) { frame, _, _ -> wristDeviationCue(frame) },
        FormRule(
            FormFault.ELBOW_DRIFT,
            setOf(ExerciseKind.CURL_RAISE),
            ACTIVE_PHASES,
            priority = 1f,
        ) { frame, _, _ -> elbowDriftCue(frame) },
        FormRule(
            FormFault.INSUFFICIENT_DEPTH,
            ALL_EXERCISES,
            setOf(RepPhase.CONCENTRIC),
            priority = 1.3f,
        ) { _, analyzer, minAngleThisRep -> depthCue(analyzer, minAngleThisRep) },
        FormRule(
            FormFault.BAR_PATH_ASYMMETRY,
            ALL_EXERCISES,
            whenKind = { it != ExerciseKind.HINGE },
            phases = setOf(RepPhase.CONCENTRIC),
            priority = 0.8f,
        ) { frame, _, _ -> asymmetryCue(frame) },
    )

    fun evaluate(
        frame: PoseFrame,
        analyzer: BiomechanicalAnalyzer,
        phase: RepPhase,
        minAngleThisRep: Float? = null,
    ): FormCue? {
        if (phase !in ACTIVE_PHASES || !frame.isComplete) return null

        val candidate = rules
            .filter { rule ->
                analyzer.kind in rule.kinds &&
                    rule.whenKind(analyzer.kind) &&
                    phase in rule.phases
            }
            .mapNotNull { it.detect(frame, analyzer, minAngleThisRep) }
            .maxByOrNull { it.severity * priorityOf(it.fault) }
            ?: return null

        val timestamp = frame.timestampMillis
        val globalGap = lastEmittedAtMs
        if (globalGap != null && timestamp - globalGap < MIN_CUE_GAP_MS) return null

        val faultGap = lastCueAtByFault[candidate.fault]
        if (faultGap != null && timestamp - faultGap < throttleMs) return null

        val timed = candidate.copy(timestampMillis = timestamp)
        lastEmittedAtMs = timestamp
        lastCueAtByFault[timed.fault] = timestamp
        lastCue = timed
        history.addLast(timed)
        while (history.size > HISTORY_LIMIT) history.removeFirst()
        return timed
    }

    /** Counts faults from the trailing time window for recap and analytics. */
    fun recentFaults(windowMs: Long, nowMs: Long): Map<FormFault, Int> =
        history
            .filter { nowMs - it.timestampMillis in 0..windowMs }
            .groupingBy { it.fault }
            .eachCount()

    fun reset() {
        lastCue = null
        lastEmittedAtMs = null
        lastCueAtByFault.clear()
        history.clear()
    }

    private fun priorityOf(fault: FormFault): Float =
        rules.first { it.fault == fault }.priority

    private fun kneeCaveCue(frame: PoseFrame): FormCue? {
        val ratio = PoseMath.kneeValgus(
            leftKnee = frame.landmark(PoseLandmarks.LEFT_KNEE),
            rightKnee = frame.landmark(PoseLandmarks.RIGHT_KNEE),
            leftAnkle = frame.landmark(PoseLandmarks.LEFT_ANKLE),
            rightAnkle = frame.landmark(PoseLandmarks.RIGHT_ANKLE),
        )
        if (ratio <= kneeCaveRatio) return null

        val leftKnee = frame.landmark(PoseLandmarks.LEFT_KNEE)
        val rightKnee = frame.landmark(PoseLandmarks.RIGHT_KNEE)
        val joint = if (
            leftKnee != null && rightKnee != null && leftKnee.x > rightKnee.x
        ) {
            PoseLandmarks.RIGHT_KNEE
        } else {
            PoseLandmarks.LEFT_KNEE
        }

        return cue(
            fault = FormFault.KNEE_CAVE,
            jointIndex = joint,
            excess = ratio - kneeCaveRatio,
            scale = 0.4f,
        )
    }

    private fun heelRiseCue(frame: PoseFrame): FormCue? {
        val left = heelSeparation(
            frame.landmark(PoseLandmarks.LEFT_ANKLE),
            frame.landmark(PoseLandmarks.LEFT_HEEL),
        )
        val right = heelSeparation(
            frame.landmark(PoseLandmarks.RIGHT_ANKLE),
            frame.landmark(PoseLandmarks.RIGHT_HEEL),
        )
        val worst = listOfNotNull(left, right).minByOrNull { it.second } ?: return null
        if (worst.second >= MIN_HEEL_SEPARATION) return null

        return cue(
            fault = FormFault.HEEL_RISE,
            jointIndex = worst.first,
            excess = MIN_HEEL_SEPARATION - worst.second,
            scale = MIN_HEEL_SEPARATION,
        )
    }

    private fun torsoLeanCue(frame: PoseFrame, analyzer: BiomechanicalAnalyzer): FormCue? {
        val inclination = PoseMath.torsoInclination(
            leftShoulder = frame.landmark(PoseLandmarks.LEFT_SHOULDER),
            rightShoulder = frame.landmark(PoseLandmarks.RIGHT_SHOULDER),
            leftHip = frame.landmark(PoseLandmarks.LEFT_HIP),
            rightHip = frame.landmark(PoseLandmarks.RIGHT_HIP),
        ) ?: return null

        if (inclination <= analyzer.maxTorsoInclination) return null

        return cue(
            fault = FormFault.TORSO_LEAN,
            jointIndex = PoseLandmarks.LEFT_SHOULDER,
            excess = inclination - analyzer.maxTorsoInclination,
            scale = analyzer.maxTorsoInclination.coerceAtLeast(1f),
        )
    }

    private fun backRoundedCue(frame: PoseFrame, analyzer: BiomechanicalAnalyzer): FormCue? {
        val inclination = PoseMath.torsoInclination(
            leftShoulder = frame.landmark(PoseLandmarks.LEFT_SHOULDER),
            rightShoulder = frame.landmark(PoseLandmarks.RIGHT_SHOULDER),
            leftHip = frame.landmark(PoseLandmarks.LEFT_HIP),
            rightHip = frame.landmark(PoseLandmarks.RIGHT_HIP),
        ) ?: return null

        val limit = analyzer.maxTorsoInclination - 10f
        if (inclination <= limit) return null

        return cue(
            fault = FormFault.BACK_ROUNDED,
            jointIndex = PoseLandmarks.NOSE,
            excess = inclination - limit,
            scale = 20f,
        )
    }

    private fun kneeBendCue(frame: PoseFrame): FormCue? {
        val worst = worstVisibleAngle(
            frame,
            PoseLandmarks.LEFT_HIP,
            PoseLandmarks.LEFT_KNEE,
            PoseLandmarks.LEFT_ANKLE,
            PoseLandmarks.RIGHT_HIP,
            PoseLandmarks.RIGHT_KNEE,
            PoseLandmarks.RIGHT_ANKLE,
        ) ?: return null
        if (worst.second >= MIN_HINGE_KNEE_ANGLE) return null

        return cue(
            fault = FormFault.KNEE_BEND,
            jointIndex = worst.first,
            excess = MIN_HINGE_KNEE_ANGLE - worst.second,
            scale = 40f,
        )
    }

    private fun elbowFlareCue(frame: PoseFrame): FormCue? {
        val worst = worstNormalizedDeviation(frame, ::elbowFlareRatio) ?: return null
        if (worst.second <= MAX_ELBOW_FLARE_RATIO) return null

        return cue(
            fault = FormFault.ELBOW_FLARE,
            jointIndex = worst.first,
            excess = worst.second - MAX_ELBOW_FLARE_RATIO,
            scale = 1f,
        )
    }

    private fun shoulderShrugCue(frame: PoseFrame): FormCue? {
        val worst = listOf(
            shoulderEarGap(
                frame.landmark(PoseLandmarks.LEFT_SHOULDER),
                frame.landmark(PoseLandmarks.LEFT_EAR),
                PoseLandmarks.LEFT_SHOULDER,
            ),
            shoulderEarGap(
                frame.landmark(PoseLandmarks.RIGHT_SHOULDER),
                frame.landmark(PoseLandmarks.RIGHT_EAR),
                PoseLandmarks.RIGHT_SHOULDER,
            ),
        ).filterNotNull().minByOrNull { it.second } ?: return null
        if (worst.second >= MIN_SHOULDER_EAR_GAP) return null

        return cue(
            fault = FormFault.SHOULDER_SHRUG,
            jointIndex = worst.first,
            excess = MIN_SHOULDER_EAR_GAP - worst.second,
            scale = MIN_SHOULDER_EAR_GAP,
        )
    }

    private fun wristDeviationCue(frame: PoseFrame): FormCue? {
        val worst = worstNormalizedDeviation(frame, ::wristDeviation) ?: return null
        if (worst.second <= MAX_WRIST_DEVIATION) return null

        return cue(
            fault = FormFault.WRIST_DEVIATION,
            jointIndex = worst.first,
            excess = worst.second - MAX_WRIST_DEVIATION,
            scale = 0.15f,
        )
    }

    private fun elbowDriftCue(frame: PoseFrame): FormCue? {
        val worst = worstNormalizedDeviation(frame, ::elbowDrift) ?: return null
        if (worst.second <= MAX_ELBOW_DRIFT) return null

        return cue(
            fault = FormFault.ELBOW_DRIFT,
            jointIndex = worst.first,
            excess = worst.second - MAX_ELBOW_DRIFT,
            scale = 0.2f,
        )
    }

    private fun depthCue(analyzer: BiomechanicalAnalyzer, minAngleThisRep: Float?): FormCue? {
        if (minAngleThisRep == null) return null
        val target = analyzer.bottomAngle + analyzer.depthTolerance
        if (minAngleThisRep <= target) return null

        return cue(
            fault = FormFault.INSUFFICIENT_DEPTH,
            jointIndex = when (analyzer.kind) {
                ExerciseKind.SQUAT, ExerciseKind.HINGE -> PoseLandmarks.LEFT_KNEE
                else -> PoseLandmarks.LEFT_ELBOW
            },
            excess = minAngleThisRep - target,
            scale = 45f,
        )
    }

    private fun asymmetryCue(frame: PoseFrame): FormCue? {
        val left = frame.landmark(PoseLandmarks.LEFT_SHOULDER) ?: return null
        val right = frame.landmark(PoseLandmarks.RIGHT_SHOULDER) ?: return null
        if (!PoseMath.isVisible(left) || !PoseMath.isVisible(right)) return null

        val drop = abs(left.y - right.y)
        if (drop <= shoulderAsymmetry) return null

        return cue(
            fault = FormFault.BAR_PATH_ASYMMETRY,
            jointIndex = if (left.y > right.y) {
                PoseLandmarks.LEFT_SHOULDER
            } else {
                PoseLandmarks.RIGHT_SHOULDER
            },
            excess = drop - shoulderAsymmetry,
            scale = 0.1f,
        )
    }

    private fun cue(
        fault: FormFault,
        jointIndex: Int,
        excess: Float,
        scale: Float,
    ): FormCue = FormCue(
        fault = fault,
        message = messageFor(fault),
        jointIndex = jointIndex,
        severity = (excess / scale.coerceAtLeast(1e-4f)).coerceIn(0.2f, 1f),
        timestampMillis = 0L,
    )

    private fun heelSeparation(
        ankle: Landmark?,
        heel: Landmark?,
    ): Pair<Int, Float>? {
        if (ankle == null || heel == null || !PoseMath.isVisible(ankle) || !PoseMath.isVisible(heel)) {
            return null
        }
        return PoseLandmarks.LEFT_HEEL to (heel.y - ankle.y)
    }

    private fun shoulderEarGap(
        shoulder: Landmark?,
        ear: Landmark?,
        jointIndex: Int,
    ): Pair<Int, Float>? {
        if (shoulder == null || ear == null || !PoseMath.isVisible(shoulder) || !PoseMath.isVisible(ear)) {
            return null
        }
        return jointIndex to (shoulder.y - ear.y)
    }

    private fun worstVisibleAngle(
        frame: PoseFrame,
        leftA: Int,
        leftB: Int,
        leftC: Int,
        rightA: Int,
        rightB: Int,
        rightC: Int,
    ): Pair<Int, Float>? {
        val candidates = listOf(
            PoseLandmarks.LEFT_KNEE to PoseMath.angleBetween(
                frame.landmark(leftA), frame.landmark(leftB), frame.landmark(leftC),
            ),
            PoseLandmarks.RIGHT_KNEE to PoseMath.angleBetween(
                frame.landmark(rightA), frame.landmark(rightB), frame.landmark(rightC),
            ),
        ).mapNotNull { (index, angle) -> angle?.let { index to it } }
        return candidates.minByOrNull { it.second }
    }

    private fun worstNormalizedDeviation(
        frame: PoseFrame,
        metric: (PoseFrame, BodySide) -> Pair<Int, Float>?,
    ): Pair<Int, Float>? = listOfNotNull(
        metric(frame, BodySide.LEFT),
        metric(frame, BodySide.RIGHT),
    ).maxByOrNull { it.second }

    private fun elbowFlareRatio(frame: PoseFrame, side: BodySide): Pair<Int, Float>? {
        val shoulderIndex = if (side == BodySide.LEFT) {
            PoseLandmarks.LEFT_SHOULDER
        } else {
            PoseLandmarks.RIGHT_SHOULDER
        }
        val elbowIndex = if (side == BodySide.LEFT) {
            PoseLandmarks.LEFT_ELBOW
        } else {
            PoseLandmarks.RIGHT_ELBOW
        }
        val shoulder = frame.landmark(shoulderIndex) ?: return null
        val elbow = frame.landmark(elbowIndex) ?: return null
        val otherShoulder = frame.landmark(
            if (side == BodySide.LEFT) PoseLandmarks.RIGHT_SHOULDER else PoseLandmarks.LEFT_SHOULDER,
        ) ?: return null
        if (!PoseMath.isVisible(shoulder) || !PoseMath.isVisible(elbow) ||
            !PoseMath.isVisible(otherShoulder)
        ) {
            return null
        }
        val shoulderHalfWidth = (abs(shoulder.x - otherShoulder.x) / 2f).coerceAtLeast(0.01f)
        return elbowIndex to (abs(elbow.x - shoulder.x) / shoulderHalfWidth)
    }

    private fun wristDeviation(frame: PoseFrame, side: BodySide): Pair<Int, Float>? {
        val elbowIndex = if (side == BodySide.LEFT) {
            PoseLandmarks.LEFT_ELBOW
        } else {
            PoseLandmarks.RIGHT_ELBOW
        }
        val wristIndex = if (side == BodySide.LEFT) {
            PoseLandmarks.LEFT_WRIST
        } else {
            PoseLandmarks.RIGHT_WRIST
        }
        val elbow = frame.landmark(elbowIndex) ?: return null
        val wrist = frame.landmark(wristIndex) ?: return null
        if (!PoseMath.isVisible(elbow) || !PoseMath.isVisible(wrist)) return null
        return wristIndex to abs(wrist.x - elbow.x)
    }

    private fun elbowDrift(frame: PoseFrame, side: BodySide): Pair<Int, Float>? {
        val elbowIndex = if (side == BodySide.LEFT) {
            PoseLandmarks.LEFT_ELBOW
        } else {
            PoseLandmarks.RIGHT_ELBOW
        }
        val hipIndex = if (side == BodySide.LEFT) {
            PoseLandmarks.LEFT_HIP
        } else {
            PoseLandmarks.RIGHT_HIP
        }
        val elbow = frame.landmark(elbowIndex) ?: return null
        val hip = frame.landmark(hipIndex) ?: return null
        if (!PoseMath.isVisible(elbow) || !PoseMath.isVisible(hip)) return null
        return elbowIndex to abs(elbow.x - hip.x)
    }

    private fun messageFor(fault: FormFault): String = when (fault) {
        FormFault.KNEE_CAVE -> "Knees caving in. Push them out over your toes."
        FormFault.TORSO_LEAN -> "Chest up. Reduce the torso lean."
        FormFault.INSUFFICIENT_DEPTH -> "Go deeper. Hit full depth next rep."
        FormFault.BAR_PATH_ASYMMETRY -> "Keep the bar level. One side is drifting."
        FormFault.HEEL_RISE -> "Heels down. Drive through the whole foot."
        FormFault.ELBOW_FLARE -> "Tuck your elbows closer to your ribs."
        FormFault.SHOULDER_SHRUG -> "Drop your shoulders away from your ears."
        FormFault.WRIST_DEVIATION -> "Stack your wrist over your elbow."
        FormFault.BACK_ROUNDED -> "Hinge from the hips. Keep your back neutral."
        FormFault.KNEE_BEND -> "Soften the knee bend and hinge at the hips."
        FormFault.ELBOW_DRIFT -> "Keep your elbows pinned by your sides."
    }

    companion object {
        private const val MIN_CUE_GAP_MS = 1_000L
        private const val HISTORY_LIMIT = 24
        private const val MIN_HEEL_SEPARATION = 0.012f
        private const val MIN_HINGE_KNEE_ANGLE = 145f
        private const val MAX_ELBOW_FLARE_RATIO = 0.9f
        private const val MIN_SHOULDER_EAR_GAP = 0.045f
        private const val MAX_WRIST_DEVIATION = 0.07f
        private const val MAX_ELBOW_DRIFT = 0.1f

        private val ALL_EXERCISES = enumValues<ExerciseKind>().toSet()
        private val ACTIVE_PHASES = setOf(
            RepPhase.ECCENTRIC,
            RepPhase.BOTTOM_INFLECTION,
            RepPhase.CONCENTRIC,
        )
        private val DOWN_PHASES = setOf(
            RepPhase.ECCENTRIC,
            RepPhase.BOTTOM_INFLECTION,
        )
    }
}
