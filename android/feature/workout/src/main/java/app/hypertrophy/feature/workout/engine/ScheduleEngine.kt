package app.hypertrophy.feature.workout.engine

import app.hypertrophy.core.data.local.ScheduledWorkoutEntity

enum class ScheduleRequestKind {
    PLAN_DRAFT,
    REST_DAY,
}

data class ScheduleDecision(
    val allowed: Boolean,
    val requiresConfirmation: Boolean,
    val reason: String? = null,
)

/**
 * Pure conflict rules for calendar writes. A completed day is immutable, and a
 * populated day always requires an explicit choice before any builder action
 * can replace it. Move/copy actions add alongside and never enter this path.
 */
object ScheduleEngine {
    fun decide(
        existing: List<ScheduledWorkoutEntity>,
        kind: ScheduleRequestKind,
    ): ScheduleDecision = when {
        existing.any { it.isCompleted } -> ScheduleDecision(
            allowed = false,
            requiresConfirmation = false,
            reason = "Completed days cannot be changed",
        )
        existing.isEmpty() -> ScheduleDecision(allowed = true, requiresConfirmation = false)
        else -> ScheduleDecision(
            allowed = true,
            requiresConfirmation = true,
            reason = when (kind) {
                ScheduleRequestKind.PLAN_DRAFT -> "This day already has a plan"
                ScheduleRequestKind.REST_DAY -> "This day already has a plan"
            },
        )
    }

    fun canMutate(entry: ScheduledWorkoutEntity, userId: String): Boolean =
        entry.userId == userId && !entry.isCompleted
}
