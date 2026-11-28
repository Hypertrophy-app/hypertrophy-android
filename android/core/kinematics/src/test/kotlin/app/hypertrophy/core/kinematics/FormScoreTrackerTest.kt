package app.hypertrophy.core.kinematics

import org.junit.Assert.assertEquals
import org.junit.Test

class FormScoreTrackerTest {
    @Test
    fun cuesReduceScoreAndCleanRepsRestoreIt() {
        val tracker = FormScoreTracker()

        tracker.onCue()
        tracker.onCue()
        assertEquals(90, tracker.score)

        tracker.onRep(valid = true)
        assertEquals(90, tracker.score)

        tracker.onRep(valid = true)
        assertEquals(92, tracker.score)
        tracker.onRep(valid = true)
        assertEquals(94, tracker.score)
    }

    @Test
    fun cuedRepDoesNotRecoverScore() {
        val tracker = FormScoreTracker()

        tracker.onCue()
        tracker.onRep(valid = true)

        assertEquals(95, tracker.score)
    }

    @Test
    fun shallowRepDoesNotRecoverScore() {
        val tracker = FormScoreTracker()

        tracker.onCue()
        tracker.onRep(valid = false)

        assertEquals(95, tracker.score)
    }

    @Test
    fun resetRestoresFullScore() {
        val tracker = FormScoreTracker()
        repeat(30) { tracker.onCue() }
        assertEquals(0, tracker.score)

        tracker.reset()

        assertEquals(100, tracker.score)
    }
}
