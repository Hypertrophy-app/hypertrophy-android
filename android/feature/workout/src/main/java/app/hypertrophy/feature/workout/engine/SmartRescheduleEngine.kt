package app.hypertrophy.feature.workout.engine

/** Planner entry used by the smart rescheduling engine. Days are epoch days. */
data class PlannedWorkout(
    val id: String,
    val dayEpoch: Long,
    val title: String,
    val isCompleted: Boolean = false,
    val isRestDay: Boolean = false,
    val isKeyCompound: Boolean = false,
    val exerciseIds: List<String> = emptyList(),
)

enum class RescheduleAction {
    NONE,
    SHIFT_WEEK_PLUS_ONE_DAY,
    MERGE_KEY_COMPOUND_TODAY,
    ACCEPT_RECOVERY_SUGGESTION,
    RESCHEDULE_TO_DAY,
}

enum class RescheduleReason {
    NEXT_OPEN_DAY,
    REST_DAY_AVOIDED,
    MUSCLE_RECOVERY,
}

/** Local recovery inputs derived from Room schedule rows and logged sessions. */
data class RecoveryContext(
    val lastTrainedByMuscle: Map<String, Long> = emptyMap(),
    val muscleByExercise: Map<String, String> = emptyMap(),
    val restDays: Set<Long> = emptySet(),
    val recoveryDays: Int = 2,
)

data class RescheduleSuggestion(
    val targetDayEpoch: Long,
    val reason: RescheduleReason,
    val overdueIds: List<String>,
    val plans: List<PlannedWorkout>,
)

data class RescheduleResult(
    val action: RescheduleAction,
    val plans: List<PlannedWorkout>,
    val overdueIds: List<String>,
    val mergedExerciseIds: List<String>,
    val removeOverdue: Boolean = false,
)

/**
 * Detects uncompleted sessions from previous days and produces an actionable
 * recovery plan. Pure functions keep the behavior unit-testable and offline.
 */
object SmartRescheduleEngine {
    fun overdue(plans: List<PlannedWorkout>, todayEpoch: Long): List<PlannedWorkout> =
        plans.filter { !it.isCompleted && !it.isRestDay && it.dayEpoch < todayEpoch }
            .sortedBy { it.dayEpoch }

    /**
     * Picks the earliest suitable day, skipping rest days, completed days, and
     * days that fall inside the recovery window of muscles trained recently.
     */
    fun suggestRecovery(
        plans: List<PlannedWorkout>,
        todayEpoch: Long,
        recovery: RecoveryContext,
        lookaheadDays: Int = 14,
    ): RescheduleSuggestion? {
        val late = overdue(plans, todayEpoch)
        if (late.isEmpty()) return null

        var skippedRestDay = false
        var skippedForRecovery = false
        var bestDay: Long? = null
        var bestScore = Int.MAX_VALUE

        for (offset in 0..lookaheadDays) {
            val candidate = todayEpoch + offset
            val completed = plans.any { it.dayEpoch == candidate && it.isCompleted }
            val isRest = recovery.restDays.any { it == candidate } ||
                plans.any { it.dayEpoch == candidate && it.isRestDay }
            if (completed || isRest) {
                if (isRest) skippedRestDay = true
                continue
            }

            val involvedMuscles = late.flatMap { it.exerciseIds }
                .mapNotNull { recovery.muscleByExercise[it] }
                .distinct()
            val conflicts = involvedMuscles.count { muscle ->
                val last = recovery.lastTrainedByMuscle[muscle] ?: return@count false
                candidate - last in 0 until recovery.recoveryDays.coerceAtLeast(0)
            }
            if (conflicts > 0) skippedForRecovery = true
            // An existing open session is a valid merge target, but a second
            // penalty keeps a clear day ahead of a crowded one.
            val hasSession = plans.any { it.dayEpoch == candidate && !it.isRestDay }
            val score = conflicts * 10 + if (hasSession) 1 else 0
            if (score < bestScore) {
                bestScore = score
                bestDay = candidate
            }
            if (bestScore == 0) break
        }

        val target = bestDay ?: return null
        val reason = when {
            skippedForRecovery -> RescheduleReason.MUSCLE_RECOVERY
            skippedRestDay -> RescheduleReason.REST_DAY_AVOIDED
            else -> RescheduleReason.NEXT_OPEN_DAY
        }
        return RescheduleSuggestion(
            targetDayEpoch = target,
            reason = reason,
            overdueIds = late.map { it.id },
            plans = plans,
        )
    }

    /** Applies an accepted or manually chosen target day without silent overwrite. */
    fun applyRecoverySuggestion(
        plans: List<PlannedWorkout>,
        todayEpoch: Long,
        targetDayEpoch: Long,
        action: RescheduleAction,
    ): RescheduleResult {
        val late = overdue(plans, todayEpoch)
        if (late.isEmpty() || targetDayEpoch < todayEpoch) {
            return RescheduleResult(RescheduleAction.NONE, plans, emptyList(), emptyList())
        }
        val lateIds = late.map { it.id }.toSet()
        val target = plans.firstOrNull {
            it.dayEpoch == targetDayEpoch && !it.isCompleted && !it.isRestDay
        }

        if (target != null) {
            val mergedExerciseIds = (target.exerciseIds + late.flatMap { it.exerciseIds }).distinct()
            val mergedTarget = target.copy(
                exerciseIds = mergedExerciseIds,
                isKeyCompound = target.isKeyCompound || late.any { it.isKeyCompound },
            )
            return RescheduleResult(
                action = action,
                plans = plans.filterNot { it.id in lateIds || it.id == target.id } + mergedTarget,
                overdueIds = late.map { it.id },
                mergedExerciseIds = late.flatMap { it.exerciseIds }.distinct(),
                removeOverdue = true,
            )
        }

        return RescheduleResult(
            action = action,
            plans = plans.map { plan ->
                if (plan.id in lateIds) plan.copy(dayEpoch = targetDayEpoch) else plan
            },
            overdueIds = late.map { it.id },
            mergedExerciseIds = emptyList(),
        )
    }

    /** Shifts every uncompleted plan forward by one day, preserving rest days. */
    fun shiftWeekPlusOneDay(plans: List<PlannedWorkout>, todayEpoch: Long): RescheduleResult {
        val late = overdue(plans, todayEpoch)
        if (late.isEmpty()) {
            return RescheduleResult(RescheduleAction.NONE, plans, emptyList(), emptyList())
        }
        val lateIds = late.map { it.id }.toSet()
        val shifted = plans.map { plan ->
            if (plan.id in lateIds) plan.copy(dayEpoch = plan.dayEpoch + 1) else plan
        }
        return RescheduleResult(
            action = RescheduleAction.SHIFT_WEEK_PLUS_ONE_DAY,
            plans = shifted,
            overdueIds = late.map { it.id },
            mergedExerciseIds = emptyList(),
        )
    }

    /**
     * Merges key compound lifts from overdue sessions into today's session and
     * drops the remainder of those overdue plans.
     */
    fun mergeKeyCompoundLiftsToday(plans: List<PlannedWorkout>, todayEpoch: Long): RescheduleResult {
        val late = overdue(plans, todayEpoch)
        if (late.isEmpty()) {
            return RescheduleResult(RescheduleAction.NONE, plans, emptyList(), emptyList())
        }

        val lateIds = late.map { it.id }.toSet()
        val compounds = late.filter { it.isKeyCompound }
        val mergedExerciseIds = compounds.flatMap { it.exerciseIds }.distinct()

        val today = plans.firstOrNull { it.dayEpoch == todayEpoch && !it.isRestDay }
        val updatedPlans = plans.mapNotNull { plan ->
            when {
                plan.id in lateIds -> null
                today != null && plan.id == today.id -> plan.copy(
                    exerciseIds = (plan.exerciseIds + mergedExerciseIds).distinct(),
                    isKeyCompound = true,
                )
                else -> plan
            }
        }

        return RescheduleResult(
            action = RescheduleAction.MERGE_KEY_COMPOUND_TODAY,
            plans = updatedPlans,
            overdueIds = late.map { it.id },
            mergedExerciseIds = mergedExerciseIds,
            removeOverdue = true,
        )
    }
}
