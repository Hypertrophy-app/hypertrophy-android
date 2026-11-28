package app.hypertrophy.core.kinematics

enum class ExerciseKind {
    SQUAT,
    HINGE,
    PUSH,
    PULL,
    CURL_RAISE,
    UNKNOWN,
}

/** The limb currently selected for measurement. */
enum class BodySide {
    LEFT,
    RIGHT,
}

/**
 * A biomechanical analyzer describes one joint triangle plus the angle targets
 * that bound a full rep. The state machine consumes these targets; analyzers
 * stay stateless so the same instance can be reused across sets.
 */
interface BiomechanicalAnalyzer {
    val kind: ExerciseKind
    val displayName: String

    /** Joint indices in [LEFT, joint, RIGHT] order, specific to this movement. */
    fun jointIndices(side: BodySide): IntArray

    /**
     * Joint angle in degrees, or null when visibility gating fails.
     *
     * The clearer limb is selected per frame. A margin prevents rapid side
     * flipping when both limbs have almost identical confidence.
     */
    fun primaryAngle(frame: PoseFrame): Float? {
        val left = jointIndices(BodySide.LEFT)
        val right = jointIndices(BodySide.RIGHT)
        return angleFor(frame, PoseMath.preferredSideIndices(frame, left, right))
    }

    fun angleForSide(frame: PoseFrame, side: BodySide): Float? =
        angleFor(frame, jointIndices(side))

    /** Fully extended / top position angle. */
    val topAngle: Float

    /** Target bottom / contracted angle for a complete rep. */
    val bottomAngle: Float

    /** How far past the target the athlete may stop and still count as depth. */
    val depthTolerance: Float

    /** Torso lean beyond this many degrees is flagged. */
    val maxTorsoInclination: Float

    fun angleFor(frame: PoseFrame, indices: IntArray): Float? =
        PoseMath.angleBetween(
            frame.landmark(indices[0]),
            frame.landmark(indices[1]),
            frame.landmark(indices[2]),
        )
}

object SquatAnalyzer : BiomechanicalAnalyzer {
    override val kind = ExerciseKind.SQUAT
    override val displayName = "Squat"
    override val topAngle = 170f
    override val bottomAngle = 90f
    override val depthTolerance = 12f
    override val maxTorsoInclination = 45f

    override fun jointIndices(side: BodySide) = when (side) {
        BodySide.LEFT -> intArrayOf(
            PoseLandmarks.LEFT_HIP,
            PoseLandmarks.LEFT_KNEE,
            PoseLandmarks.LEFT_ANKLE,
        )
        BodySide.RIGHT -> intArrayOf(
            PoseLandmarks.RIGHT_HIP,
            PoseLandmarks.RIGHT_KNEE,
            PoseLandmarks.RIGHT_ANKLE,
        )
    }
}

object HingeAnalyzer : BiomechanicalAnalyzer {
    override val kind = ExerciseKind.HINGE
    override val displayName = "Hinge"
    override val topAngle = 175f
    override val bottomAngle = 95f
    override val depthTolerance = 10f
    override val maxTorsoInclination = 75f

    override fun jointIndices(side: BodySide) = when (side) {
        BodySide.LEFT -> intArrayOf(
            PoseLandmarks.LEFT_SHOULDER,
            PoseLandmarks.LEFT_HIP,
            PoseLandmarks.LEFT_KNEE,
        )
        BodySide.RIGHT -> intArrayOf(
            PoseLandmarks.RIGHT_SHOULDER,
            PoseLandmarks.RIGHT_HIP,
            PoseLandmarks.RIGHT_KNEE,
        )
    }
}

object PushAnalyzer : BiomechanicalAnalyzer {
    override val kind = ExerciseKind.PUSH
    override val displayName = "Push"
    override val topAngle = 170f
    override val bottomAngle = 80f
    override val depthTolerance = 12f
    override val maxTorsoInclination = 60f

    override fun jointIndices(side: BodySide) = when (side) {
        BodySide.LEFT -> armIndices(
            PoseLandmarks.LEFT_SHOULDER,
            PoseLandmarks.LEFT_ELBOW,
            PoseLandmarks.LEFT_WRIST,
        )
        BodySide.RIGHT -> armIndices(
            PoseLandmarks.RIGHT_SHOULDER,
            PoseLandmarks.RIGHT_ELBOW,
            PoseLandmarks.RIGHT_WRIST,
        )
    }
}

object PullAnalyzer : BiomechanicalAnalyzer {
    override val kind = ExerciseKind.PULL
    override val displayName = "Pull"
    override val topAngle = 170f
    override val bottomAngle = 55f
    override val depthTolerance = 12f
    override val maxTorsoInclination = 60f

    override fun jointIndices(side: BodySide) = when (side) {
        BodySide.LEFT -> armIndices(
            PoseLandmarks.LEFT_SHOULDER,
            PoseLandmarks.LEFT_ELBOW,
            PoseLandmarks.LEFT_WRIST,
        )
        BodySide.RIGHT -> armIndices(
            PoseLandmarks.RIGHT_SHOULDER,
            PoseLandmarks.RIGHT_ELBOW,
            PoseLandmarks.RIGHT_WRIST,
        )
    }
}

object CurlRaiseAnalyzer : BiomechanicalAnalyzer {
    override val kind = ExerciseKind.CURL_RAISE
    override val displayName = "Curl / Raise"
    override val topAngle = 165f
    override val bottomAngle = 45f
    override val depthTolerance = 15f
    override val maxTorsoInclination = 25f

    override fun jointIndices(side: BodySide) = when (side) {
        BodySide.LEFT -> armIndices(
            PoseLandmarks.LEFT_SHOULDER,
            PoseLandmarks.LEFT_ELBOW,
            PoseLandmarks.LEFT_WRIST,
        )
        BodySide.RIGHT -> armIndices(
            PoseLandmarks.RIGHT_SHOULDER,
            PoseLandmarks.RIGHT_ELBOW,
            PoseLandmarks.RIGHT_WRIST,
        )
    }
}

/**
 * Safe fallback for poses that cannot yet be classified. It never produces an
 * angle, so no rep, ROM, tempo, or form cue can be invented from a wrong model.
 */
object UnknownAnalyzer : BiomechanicalAnalyzer {
    override val kind = ExerciseKind.UNKNOWN
    override val displayName = "Waiting for exercise"
    override val topAngle = 180f
    override val bottomAngle = 180f
    override val depthTolerance = 0f
    override val maxTorsoInclination = 180f

    override fun jointIndices(side: BodySide) = when (side) {
        BodySide.LEFT -> armIndices(
            PoseLandmarks.LEFT_SHOULDER,
            PoseLandmarks.LEFT_ELBOW,
            PoseLandmarks.LEFT_WRIST,
        )
        BodySide.RIGHT -> armIndices(
            PoseLandmarks.RIGHT_SHOULDER,
            PoseLandmarks.RIGHT_ELBOW,
            PoseLandmarks.RIGHT_WRIST,
        )
    }

    override fun primaryAngle(frame: PoseFrame): Float? = null
}

private fun armIndices(shoulder: Int, elbow: Int, wrist: Int): IntArray =
    intArrayOf(shoulder, elbow, wrist)

fun analyzerFor(kind: ExerciseKind): BiomechanicalAnalyzer = when (kind) {
    ExerciseKind.SQUAT -> SquatAnalyzer
    ExerciseKind.HINGE -> HingeAnalyzer
    ExerciseKind.PUSH -> PushAnalyzer
    ExerciseKind.PULL -> PullAnalyzer
    ExerciseKind.CURL_RAISE -> CurlRaiseAnalyzer
    ExerciseKind.UNKNOWN -> UnknownAnalyzer
}
