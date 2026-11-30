package app.hypertrophy.feature.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RestAfterSetTest {
    @Test
    fun restStartsUnlessTheFinalSetOfTheWorkoutIsComplete() {
        assertTrue(shouldStartRestAfterSet(reachedTarget = false, hasNextExercise = true))
        assertTrue(shouldStartRestAfterSet(reachedTarget = true, hasNextExercise = true))
        assertFalse(shouldStartRestAfterSet(reachedTarget = true, hasNextExercise = false))
    }

    @Test
    fun restLabelDescribesTheActualNextWork() {
        assertEquals("Set 3 up next", restLabel(false, true, 2, "Bench Press"))
        assertEquals("Next exercise: Bench Press", restLabel(true, true, 3, "Bench Press"))
        assertEquals("Final set complete", restLabel(true, false, 3, null))
    }
}
