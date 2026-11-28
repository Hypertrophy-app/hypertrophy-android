package app.hypertrophy.core.kinematics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos

class ExerciseRecognitionSessionTest {
    @Test
    fun confirmsOnlyAfterTwoConsistentWindows() {
        val session = ExerciseRecognitionSession()
        var confirmed: ExerciseClassification? = null

        repeat(61) { index ->
            val progress = ease(index / 59f)
            val result = session.addFrame(
                SyntheticPose.frame(
                    timestampMillis = index * 33L,
                    kneeAngleDegrees = 172f - 77f * progress,
                    torsoLeanDegrees = 10f,
                ),
            )
            if (result != null) confirmed = result
            if (index < 60) assertNull(result)
        }

        assertEquals(ExercisePattern.BACK_SQUAT, confirmed!!.pattern)
        assertEquals(ExerciseKind.SQUAT, confirmed!!.kind)
        assertEquals(ExercisePattern.BACK_SQUAT, session.confirmed!!.pattern)
    }

    @Test
    fun resetClearsConfirmation() {
        val session = ExerciseRecognitionSession()

        repeat(61) { index ->
            session.addFrame(
                SyntheticPose.frame(
                    timestampMillis = index * 33L,
                    kneeAngleDegrees = 172f - 77f * ease(index / 59f),
                ),
            )
        }
        assertEquals(ExercisePattern.BACK_SQUAT, session.confirmed!!.pattern)

        session.reset()

        assertNull(session.confirmed)
        assertEquals(0, session.frameCount)
    }

    /** Real reps ease in and out of the turnaround instead of moving linearly. */
    private fun ease(progress: Float): Float =
        (0.5 - 0.5 * cos(Math.PI * progress)).toFloat()
}
