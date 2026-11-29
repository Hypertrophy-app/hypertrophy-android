package app.hypertrophy.feature.workout.engine

import app.hypertrophy.core.data.local.ScheduledWorkoutEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleEngineTest {
    private fun entry(
        id: String = "s1",
        userId: String = "u1",
        completed: Boolean = false,
        rest: Boolean = false,
    ) = ScheduledWorkoutEntity(
        id = id,
        userId = userId,
        templateId = null,
        title = "Session",
        scheduledDay = 10L,
        isRestDay = rest,
        isCompleted = completed,
        isKeyCompound = false,
        exercisesJson = null,
        createdAt = 0L,
    )

    @Test
    fun emptyDayCanBePlannedWithoutConfirmation() {
        val decision = ScheduleEngine.decide(emptyList(), ScheduleRequestKind.PLAN_DRAFT)
        assertTrue(decision.allowed)
        assertFalse(decision.requiresConfirmation)
    }

    @Test
    fun populatedDayRequiresExplicitConfirmation() {
        val decision = ScheduleEngine.decide(listOf(entry()), ScheduleRequestKind.PLAN_DRAFT)
        assertTrue(decision.allowed)
        assertTrue(decision.requiresConfirmation)
    }

    @Test
    fun completedDayIsImmutable() {
        val decision = ScheduleEngine.decide(
            listOf(entry(completed = true)),
            ScheduleRequestKind.REST_DAY,
        )
        assertFalse(decision.allowed)
        assertFalse(decision.requiresConfirmation)
    }

    @Test
    fun mutationRejectsForeignOrCompletedEntries() {
        assertFalse(ScheduleEngine.canMutate(entry(userId = "other"), "u1"))
        assertFalse(ScheduleEngine.canMutate(entry(completed = true), "u1"))
        assertTrue(ScheduleEngine.canMutate(entry(), "u1"))
    }
}
