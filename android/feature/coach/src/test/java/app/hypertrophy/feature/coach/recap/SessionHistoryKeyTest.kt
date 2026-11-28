package app.hypertrophy.feature.coach.recap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SessionHistoryKeyTest {
    @Test
    fun scheduledWorkoutsUseTheirImmutableId() {
        val first = SessionHistoryKey.scheduled("scheduled-1")
        val second = SessionHistoryKey.scheduled("scheduled-2")

        assertEquals(first, SessionHistoryKey.scheduled("scheduled-1"))
        assertNotEquals(first, second)
    }

    @Test
    fun quickWorkoutsUseSortedDistinctExerciseIds() {
        val key = SessionHistoryKey.quick(
            listOf("ex_bench_press", " ex_back_squat ", "ex_bench_press", "", "ex_rdl"),
        )

        assertEquals(
            SessionHistoryKey.quick(listOf("ex_back_squat", "ex_bench_press", "ex_rdl")),
            key,
        )
    }

    @Test
    fun scheduledAndQuickIdentitiesNeverCollide() {
        assertNotEquals(
            SessionHistoryKey.scheduled("ex_back_squat"),
            SessionHistoryKey.quick(listOf("ex_back_squat")),
        )
    }
}
