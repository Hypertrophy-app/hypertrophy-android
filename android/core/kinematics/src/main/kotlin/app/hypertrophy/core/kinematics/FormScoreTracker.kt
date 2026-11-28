package app.hypertrophy.core.kinematics

/**
 * Tracks the simple live form score shown in the coach HUD.
 *
 * Cues cost points, but clean, full-depth reps restore points. Without the
 * recovery path a single bad rep permanently pinned the score to zero.
 */
class FormScoreTracker {
    var score: Int = 100
        private set

    private var cuesThisRep = 0

    fun onCue() {
        cuesThisRep++
        score = (score - CUE_PENALTY).coerceAtLeast(0)
    }

    fun onRep(valid: Boolean) {
        if (valid && cuesThisRep == 0) {
            score = (score + CLEAN_REP_RECOVERY).coerceAtMost(100)
        }
        cuesThisRep = 0
    }

    fun reset() {
        score = 100
        cuesThisRep = 0
    }

    private companion object {
        const val CUE_PENALTY = 5
        const val CLEAN_REP_RECOVERY = 2
    }
}
