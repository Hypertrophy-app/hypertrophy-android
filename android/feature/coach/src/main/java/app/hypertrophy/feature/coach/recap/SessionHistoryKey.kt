package app.hypertrophy.feature.coach.recap

/**
 * Stable identity for offline recap history.
 *
 * Workout titles are user-editable and quick workouts all share the same
 * generic title, so keying history by title collapses unrelated sessions into
 * one snapshot. Scheduled workouts use their immutable id; quick workouts use
 * the sorted exercise ids that actually define the session.
 */
object SessionHistoryKey {
    fun scheduled(scheduledWorkoutId: String): String =
        "scheduled:$scheduledWorkoutId"

    fun quick(exerciseIds: List<String>): String {
        val identity = exerciseIds
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
            .joinToString("+")
        return "quick:$identity"
    }
}
