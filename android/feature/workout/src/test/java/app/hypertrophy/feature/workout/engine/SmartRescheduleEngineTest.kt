package app.hypertrophy.feature.workout.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartRescheduleEngineTest {
    private val today = 20_000L

    @Test
    fun overdueIgnoresCompletedAndRestDays() {
        val plans = listOf(
            plan("a", today - 2),
            plan("b", today - 1, completed = true),
            plan("c", today - 1, rest = true),
            plan("d", today),
        )

        val overdue = SmartRescheduleEngine.overdue(plans, today)

        assertEquals(listOf("a"), overdue.map { it.id })
    }

    @Test
    fun suggestRecoveryAvoidsRestDaysAndRecentlyTrainedMuscles() {
        val plans = listOf(
            plan(
                "late",
                today - 2,
                exerciseIds = listOf("ex_back_squat", "ex_bench_press"),
            ),
            plan("rest", today + 1, rest = true),
        )
        val recovery = RecoveryContext(
            lastTrainedByMuscle = mapOf(
                "quadriceps" to today - 1,
                "chest" to today - 8,
            ),
            muscleByExercise = mapOf(
                "ex_back_squat" to "quadriceps",
                "ex_bench_press" to "chest",
            ),
            restDays = setOf(today + 1),
            recoveryDays = 2,
        )

        val suggestion = SmartRescheduleEngine.suggestRecovery(plans, today, recovery)

        assertEquals(today + 2, suggestion?.targetDayEpoch)
        assertEquals(RescheduleReason.MUSCLE_RECOVERY, suggestion?.reason)
        assertEquals(listOf("late"), suggestion?.overdueIds)
    }

    @Test
    fun suggestRecoveryReportsRestDayAvoidance() {
        val plans = listOf(plan("late", today - 1))
        val recovery = RecoveryContext(restDays = setOf(today, today + 1))

        val suggestion = SmartRescheduleEngine.suggestRecovery(plans, today, recovery)

        assertEquals(today + 2, suggestion?.targetDayEpoch)
        assertEquals(RescheduleReason.REST_DAY_AVOIDED, suggestion?.reason)
    }

    @Test
    fun suggestRecoveryReturnsNullWhenNothingIsOverdue() {
        assertNull(
            SmartRescheduleEngine.suggestRecovery(
                listOf(plan("today", today)),
                today,
                RecoveryContext(),
            ),
        )
    }

    @Test
    fun acceptedSuggestionMergesIntoExistingOpenTarget() {
        val plans = listOf(
            plan("late", today - 2, exerciseIds = listOf("ex_back_squat", "ex_rdl")),
            plan("target", today + 2, exerciseIds = listOf("ex_bench_press")),
        )

        val result = SmartRescheduleEngine.applyRecoverySuggestion(
            plans = plans,
            todayEpoch = today,
            targetDayEpoch = today + 2,
            action = RescheduleAction.ACCEPT_RECOVERY_SUGGESTION,
        )

        assertEquals(RescheduleAction.ACCEPT_RECOVERY_SUGGESTION, result.action)
        assertTrue(result.removeOverdue)
        assertEquals(listOf("late"), result.overdueIds)
        assertTrue(result.plans.none { it.id == "late" })
        assertEquals(
            listOf("ex_bench_press", "ex_back_squat", "ex_rdl"),
            result.plans.first { it.id == "target" }.exerciseIds,
        )
    }

    @Test
    fun manualRescheduleMovesOverdueSessionToEmptyDay() {
        val plans = listOf(plan("late", today - 3, exerciseIds = listOf("ex_back_squat")))

        val result = SmartRescheduleEngine.applyRecoverySuggestion(
            plans = plans,
            todayEpoch = today,
            targetDayEpoch = today + 4,
            action = RescheduleAction.RESCHEDULE_TO_DAY,
        )

        assertEquals(RescheduleAction.RESCHEDULE_TO_DAY, result.action)
        assertFalse(result.removeOverdue)
        assertEquals(today + 4, result.plans.first { it.id == "late" }.dayEpoch)
        assertEquals(listOf("ex_back_squat"), result.plans.first { it.id == "late" }.exerciseIds)
    }

    @Test
    fun applyRecoverySuggestionRejectsPastTarget() {
        val plans = listOf(plan("late", today - 3))

        val result = SmartRescheduleEngine.applyRecoverySuggestion(
            plans = plans,
            todayEpoch = today,
            targetDayEpoch = today - 1,
            action = RescheduleAction.RESCHEDULE_TO_DAY,
        )

        assertEquals(RescheduleAction.NONE, result.action)
        assertEquals(plans, result.plans)
    }

    @Test
    fun shiftWeekPlusOneDayMovesOnlyOverduePlans() {
        val plans = listOf(
            plan("a", today - 2),
            plan("b", today - 1, completed = true),
            plan("c", today),
            plan("rest", today + 1, rest = true),
        )

        val result = SmartRescheduleEngine.shiftWeekPlusOneDay(plans, today)

        assertEquals(RescheduleAction.SHIFT_WEEK_PLUS_ONE_DAY, result.action)
        assertEquals(today - 1, result.plans.first { it.id == "a" }.dayEpoch)
        assertEquals(today - 1, result.plans.first { it.id == "b" }.dayEpoch)
        assertEquals(today, result.plans.first { it.id == "c" }.dayEpoch)
        assertEquals(today + 1, result.plans.first { it.id == "rest" }.dayEpoch)
        assertEquals(listOf("a"), result.overdueIds)
    }

    @Test
    fun mergeKeyCompoundMovesCompoundsIntoTodaysPlan() {
        val plans = listOf(
            plan("overdue", today - 3, keyCompound = true, exerciseIds = listOf("ex_back_squat", "ex_rdl")),
            plan("accessory", today - 1, exerciseIds = listOf("ex_bicep_curl")),
            plan("today", today, exerciseIds = listOf("ex_bench_press")),
        )

        val result = SmartRescheduleEngine.mergeKeyCompoundLiftsToday(plans, today)

        assertEquals(RescheduleAction.MERGE_KEY_COMPOUND_TODAY, result.action)
        assertEquals(listOf("ex_back_squat", "ex_rdl"), result.mergedExerciseIds)
        assertTrue(result.plans.none { it.id == "overdue" })
        assertTrue(result.plans.none { it.id == "accessory" })
        val todayPlan = result.plans.first { it.id == "today" }
        assertEquals(listOf("ex_bench_press", "ex_back_squat", "ex_rdl"), todayPlan.exerciseIds)
        assertTrue(todayPlan.isKeyCompound)
    }

    @Test
    fun noOverdueReturnsNone() {
        val plans = listOf(plan("today", today), plan("tomorrow", today + 1))

        val shift = SmartRescheduleEngine.shiftWeekPlusOneDay(plans, today)
        val merge = SmartRescheduleEngine.mergeKeyCompoundLiftsToday(plans, today)

        assertEquals(RescheduleAction.NONE, shift.action)
        assertEquals(RescheduleAction.NONE, merge.action)
        assertEquals(plans, shift.plans)
        assertEquals(plans, merge.plans)
    }

    private fun plan(
        id: String,
        day: Long,
        completed: Boolean = false,
        rest: Boolean = false,
        keyCompound: Boolean = false,
        exerciseIds: List<String> = emptyList(),
    ) = PlannedWorkout(
        id = id,
        dayEpoch = day,
        title = id,
        isCompleted = completed,
        isRestDay = rest,
        isKeyCompound = keyCompound,
        exerciseIds = exerciseIds,
    )
}
