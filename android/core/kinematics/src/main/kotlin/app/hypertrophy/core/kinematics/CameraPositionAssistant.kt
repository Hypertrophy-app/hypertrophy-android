package app.hypertrophy.core.kinematics

import kotlin.math.roundToInt

enum class CameraAimState {
    ALIGNING,
    LOCKED_READY,
    LOCK_LOST,
}

enum class CameraDistance {
    TOO_CLOSE,
    GOOD,
    TOO_FAR,
}

enum class CameraAngle {
    SQUARE,
    TURN_TOWARD_CAMERA,
}

/**
 * Guidance for placing the phone so the full body stays in frame.
 *
 * [progress] is the fraction of the required 1.5 second hold. The assistant
 * locks only while framing, visibility, distance, and angle stay healthy.
 * Losing any of those drops the state back to ALIGNING, or to LOCK_LOST if a
 * lock had already been earned, so the UI can tell the athlete to reacquire.
 */
data class CameraAim(
    val state: CameraAimState,
    val framingOk: Boolean,
    val visibility: Float,
    val progress: Float,
    val message: String,
    val bodyHeight: Float,
    val distance: CameraDistance,
    val angle: CameraAngle,
) {
    val isLocked: Boolean get() = state == CameraAimState.LOCKED_READY
    val progressPercent: Int get() = (progress * 100f).roundToInt().coerceIn(0, 100)
}

/**
 * Validates head-to-ankle landmark framing plus lighting/visibility confidence.
 * A full-body view held for [requiredHoldMs] promotes ALIGNING -> LOCKED_READY.
 */
class CameraPositionAssistant(
    private val requiredHoldMs: Long = 1_500L,
    private val minVisibility: Float = PoseMath.MIN_VISIBILITY,
) {
    var state: CameraAimState = CameraAimState.ALIGNING
        private set

    var progress: Float = 0f
        private set

    private var stableSinceMs: Long? = null

    fun update(frame: PoseFrame): CameraAim {
        val visibility = PoseMath.averageVisibility(frame)
        val distance = classifyDistance(frame)
        val angle = classifyAngle(frame)
        val framingOk = frame.isComplete &&
            PoseMath.isFullyFramed(frame) &&
            visibility > minVisibility &&
            distance == CameraDistance.GOOD &&
            angle == CameraAngle.SQUARE

        if (!framingOk) {
            val lockLost = state == CameraAimState.LOCKED_READY
            stableSinceMs = null
            progress = 0f
            state = if (lockLost) CameraAimState.LOCK_LOST else CameraAimState.ALIGNING
            return CameraAim(
                state = state,
                framingOk = false,
                visibility = visibility,
                progress = 0f,
                message = guidance(frame, visibility, distance, angle, lockLost),
                bodyHeight = bodyHeight(frame),
                distance = distance,
                angle = angle,
            )
        }

        val start = stableSinceMs ?: frame.timestampMillis.also { stableSinceMs = it }
        val heldMs = (frame.timestampMillis - start).coerceAtLeast(0L)
        progress = (heldMs.toFloat() / requiredHoldMs.toFloat()).coerceIn(0f, 1f)

        state = if (heldMs >= requiredHoldMs) {
            CameraAimState.LOCKED_READY
        } else {
            CameraAimState.ALIGNING
        }

        val message = when (state) {
            CameraAimState.LOCKED_READY -> "Locked in. Start your set."
            else -> "Hold still for ${((requiredHoldMs - heldMs) / 1000f).coerceAtLeast(0.1f)}s"
        }

        return CameraAim(
            state = state,
            framingOk = true,
            visibility = visibility,
            progress = progress,
            message = message,
            bodyHeight = bodyHeight(frame),
            distance = distance,
            angle = angle,
        )
    }

    fun reset() {
        state = CameraAimState.ALIGNING
        progress = 0f
        stableSinceMs = null
    }

    private fun bodyHeight(frame: PoseFrame): Float {
        val head = frame.landmark(PoseLandmarks.NOSE)
        val ankles = listOf(
            frame.landmark(PoseLandmarks.LEFT_ANKLE),
            frame.landmark(PoseLandmarks.RIGHT_ANKLE),
        ).filterNotNull()
        if (head == null || !PoseMath.isVisible(head) || ankles.isEmpty()) return 0f
        val visibleAnkles = ankles.filter { PoseMath.isVisible(it) }
        if (visibleAnkles.isEmpty()) return 0f
        return (visibleAnkles.sumOf { it.y.toDouble() }.toFloat() / visibleAnkles.size) - head.y
    }

    private fun classifyDistance(frame: PoseFrame): CameraDistance {
        val height = bodyHeight(frame)
        return when {
            height <= 0f -> CameraDistance.TOO_FAR
            height > MAX_BODY_HEIGHT -> CameraDistance.TOO_CLOSE
            height < MIN_BODY_HEIGHT -> CameraDistance.TOO_FAR
            else -> CameraDistance.GOOD
        }
    }

    private fun classifyAngle(frame: PoseFrame): CameraAngle {
        val inclination = PoseMath.torsoInclination(
            leftShoulder = frame.landmark(PoseLandmarks.LEFT_SHOULDER),
            rightShoulder = frame.landmark(PoseLandmarks.RIGHT_SHOULDER),
            leftHip = frame.landmark(PoseLandmarks.LEFT_HIP),
            rightHip = frame.landmark(PoseLandmarks.RIGHT_HIP),
        ) ?: return CameraAngle.SQUARE
        return if (inclination > MAX_SETUP_LEAN_DEGREES) {
            CameraAngle.TURN_TOWARD_CAMERA
        } else {
            CameraAngle.SQUARE
        }
    }

    private fun guidance(
        frame: PoseFrame,
        visibility: Float,
        distance: CameraDistance,
        angle: CameraAngle,
        lockLost: Boolean,
    ): String {
        if (lockLost) return "Position lost. Recenter and hold still."
        if (visibility <= minVisibility) return "Add light or face the camera"
        if (!frame.isComplete) return "Step back until your whole body is visible"

        val head = frame.landmark(PoseLandmarks.NOSE)
        if (head == null || !PoseMath.isVisible(head) || head.y < EDGE_MARGIN) {
            return "Tilt the phone up or step back - head is clipped"
        }
        val ankles = listOf(
            frame.landmark(PoseLandmarks.LEFT_ANKLE),
            frame.landmark(PoseLandmarks.RIGHT_ANKLE),
        )
        if (ankles.any { it == null || !PoseMath.isVisible(it) || it.y > 1f - EDGE_MARGIN }) {
            return "Step back - feet are clipped"
        }
        if (distance == CameraDistance.TOO_CLOSE) {
            return "Step back - your whole body almost fills the frame"
        }
        if (distance == CameraDistance.TOO_FAR) {
            return "Move closer - you are too small in the frame"
        }
        if (angle == CameraAngle.TURN_TOWARD_CAMERA) {
            return "Turn to face the camera squarely"
        }
        return "Center yourself in the frame"
    }

    private companion object {
        const val MIN_BODY_HEIGHT = 0.45f
        const val MAX_BODY_HEIGHT = 0.92f
        const val MAX_SETUP_LEAN_DEGREES = 20f
        const val EDGE_MARGIN = 0.02f
    }
}
