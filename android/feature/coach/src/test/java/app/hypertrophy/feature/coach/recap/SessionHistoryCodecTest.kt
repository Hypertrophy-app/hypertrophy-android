package app.hypertrophy.feature.coach.recap

import app.hypertrophy.core.kinematics.FormFault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionHistoryCodecTest {
    @Test
    fun roundTripPreservesEveryModernField() {
        val metrics = SessionMetrics(
            exerciseName = "Push Day",
            sets = 6,
            reps = 48,
            avgRomPercent = 88.5f,
            tempoConsistencyPercent = 91.25f,
            formScore = 93,
            topWeightKg = 82.5,
            estimated1RmKg = 96.4,
            exerciseDetails = listOf(
                ExerciseDetail("ex_back_squat", "Back Squat", 3, 24, 90f, 100.0),
                ExerciseDetail("ex_bench_press", "Bench Press", 3, 24, 87f, 80.0),
            ),
            recurringFaults = mapOf(
                FormFault.KNEE_CAVE to 3,
                FormFault.TORSO_LEAN to 2,
            ),
            targetRomPercent = 95f,
            tempoTargetLabel = "4-2-2",
        )

        val encoded = SessionHistoryCodec.encode(metrics)
        val decoded = SessionHistoryCodec.decode(encoded)

        assertTrue(encoded.startsWith("v2|"))
        assertEquals(metrics, decoded)
    }

    @Test
    fun escapedSeparatorsSurviveUserEditedNames() {
        val metrics = SessionMetrics(
            exerciseName = "Push|Day: A,B%",
            sets = 1,
            reps = 8,
            avgRomPercent = 80f,
            tempoConsistencyPercent = 90f,
            formScore = 85,
            topWeightKg = 60.0,
            estimated1RmKg = 72.0,
            exerciseDetails = listOf(
                ExerciseDetail("ex:1|2", "Bench|A: B,100%", 1, 8, 80f, 60.0),
            ),
        )

        assertEquals(metrics, SessionHistoryCodec.decode(SessionHistoryCodec.encode(metrics)))
    }

    @Test
    fun legacyEightFieldRowsDecodeWithModernDefaults() {
        val legacy = "Back Squat|3|24|88.5|91.25|93|100.0|120.0"

        val decoded = SessionHistoryCodec.decode(legacy)

        assertEquals("Back Squat", decoded?.exerciseName)
        assertEquals(3, decoded?.sets)
        assertEquals(24, decoded?.reps)
        assertEquals(emptyList<ExerciseDetail>(), decoded?.exerciseDetails)
        assertEquals(emptyMap<FormFault, Int>(), decoded?.recurringFaults)
        assertEquals(100f, decoded?.targetRomPercent)
        assertEquals("3-1-1", decoded?.tempoTargetLabel)
    }

    @Test
    fun malformedRowsDecodeToNull() {
        assertNull(SessionHistoryCodec.decode(null))
        assertNull(SessionHistoryCodec.decode("  "))
        assertNull(SessionHistoryCodec.decode("v2|broken"))
        assertNull(SessionHistoryCodec.decode("legacy|not|enough"))
    }
}
