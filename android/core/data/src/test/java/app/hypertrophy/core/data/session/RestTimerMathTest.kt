package app.hypertrophy.core.data.session

import org.junit.Assert.assertEquals
import org.junit.Test

class RestTimerMathTest {
    @Test
    fun remainingSecondsRoundsUpPartialSeconds() {
        assertEquals(1, RestTimerMath.remainingSeconds(1L))
        assertEquals(1, RestTimerMath.remainingSeconds(999L))
        assertEquals(1, RestTimerMath.remainingSeconds(1_000L))
        assertEquals(0, RestTimerMath.remainingSeconds(-5L))
    }

    @Test
    fun progressIsClampedToTheCountdownRange() {
        assertEquals(0f, RestTimerMath.progress(90_000L, 90_000L), 0.0001f)
        assertEquals(0.5f, RestTimerMath.progress(45_000L, 90_000L), 0.0001f)
        assertEquals(1f, RestTimerMath.progress(0L, 90_000L), 0.0001f)
        assertEquals(1f, RestTimerMath.progress(-1L, 90_000L), 0.0001f)
        assertEquals(0f, RestTimerMath.progress(1L, 0L), 0.0001f)
    }
}
