package app.hypertrophy.core.kinematics

/**
 * Confirms local classifications before they are allowed to change the rep
 * analyzer. Overlapping classifier windows otherwise let a single noisy frame
 * switch the movement mid-set.
 */
class ExerciseRecognitionSession(
    private val classifier: ExerciseAutoClassifier = ExerciseAutoClassifier(),
    private val minConfidence: Float = 0.65f,
    private val requiredConsecutiveWindows: Int = 2,
    private val switchIntervalMs: Long = 2_000L,
) {
    var confirmed: ExerciseClassification? = null
        private set

    val frameCount: Int get() = classifier.frameCount
    val isReady: Boolean get() = classifier.isReady

    private var candidatePattern: ExercisePattern? = null
    private var candidateCount = 0
    private var lastSwitchAtMs: Long? = null

    /**
     * Adds one frame and returns a classification only when it is newly
     * confirmed. Re-observing the confirmed pattern refreshes its confidence
     * without retriggering a set switch.
     */
    fun addFrame(frame: PoseFrame): ExerciseClassification? {
        classifier.addFrame(frame)
        val raw = classifier.classify() ?: return null

        if (raw.kind == ExerciseKind.UNKNOWN || raw.confidence < minConfidence) {
            clearCandidate()
            return null
        }

        val current = confirmed
        if (current != null && current.pattern == raw.pattern) {
            confirmed = current.copy(confidence = maxOf(current.confidence, raw.confidence))
            clearCandidate()
            return null
        }

        if (current != null) {
            val lastSwitch = lastSwitchAtMs
            if (lastSwitch != null && frame.timestampMillis - lastSwitch < switchIntervalMs) {
                return null
            }
            if (raw.confidence < current.confidence + SWITCH_CONFIDENCE_MARGIN) {
                return null
            }
        }

        if (candidatePattern == raw.pattern) {
            candidateCount++
        } else {
            candidatePattern = raw.pattern
            candidateCount = 1
        }

        if (candidateCount < requiredConsecutiveWindows) return null

        confirmed = raw
        lastSwitchAtMs = frame.timestampMillis
        clearCandidate()
        return raw
    }

    fun reset() {
        classifier.reset()
        confirmed = null
        clearCandidate()
        lastSwitchAtMs = null
    }

    private fun clearCandidate() {
        candidatePattern = null
        candidateCount = 0
    }

    private companion object {
        const val SWITCH_CONFIDENCE_MARGIN = 0.08f
    }
}
