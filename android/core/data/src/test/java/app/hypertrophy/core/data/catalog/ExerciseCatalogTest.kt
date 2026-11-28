package app.hypertrophy.core.data.catalog

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseCatalogTest {
    @Test
    fun everyExerciseHasUsableOfflineInstructions() {
        assertTrue(ExerciseCatalog.exercises.isNotEmpty())
        assertEquals(
            ExerciseCatalog.exercises.size,
            ExerciseCatalog.exercises.map { it.id }.distinct().size,
        )
        ExerciseCatalog.exercises.forEach { exercise ->
            val instructions = JSONArray(exercise.instructionsJson ?: "[]")
            assertTrue("${exercise.id} needs instructions", instructions.length() >= 3)
            for (index in 0 until instructions.length()) {
                assertTrue(
                    "${exercise.id} instruction $index must not be blank",
                    instructions.getString(index).isNotBlank(),
                )
            }
        }
    }

    @Test
    fun everyExerciseDeclaresMetadataForTheLibrary() {
        val difficulties = setOf("beginner", "intermediate", "advanced")
        ExerciseCatalog.exercises.forEach { exercise ->
            assertTrue(difficulties.contains(exercise.difficulty))
            assertTrue(exercise.primaryMuscle.isNotBlank())
            assertTrue(exercise.equipment.isNotBlank())
            assertTrue(exercise.kinematicProfileType.isNotBlank())
            JSONArray(exercise.secondaryMusclesJson ?: "[]")
        }
    }

    @Test
    fun facePullUsesTheSharedCatalogId() {
        assertTrue(ExerciseCatalog.exercises.any { it.id == "ex_face_pull" })
        assertTrue(ExerciseCatalog.exercises.none { it.id == "ex_lateral_pulldown" })
    }
}
