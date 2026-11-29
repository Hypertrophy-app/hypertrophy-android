package app.hypertrophy.feature.workout.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ExerciseFormAssetResolverTest {
    @Test
    fun mapsEveryBundledProfileToPlainAndHighlightedAssets() {
        ExerciseFormAssetResolver.bundledProfiles.forEach { profile ->
            val slug = ExerciseFormAssetResolver.slugFor(profile)
            assertEquals("models/exercise_$slug.glb", ExerciseFormAssetResolver.assetFor(profile, false))
            assertEquals(
                "models/exercise_${slug}_target.glb",
                ExerciseFormAssetResolver.assetFor(profile, true),
            )
        }
    }

    @Test
    fun unknownProfileFallsBackToSquat() {
        assertEquals("models/exercise_squat.glb", ExerciseFormAssetResolver.assetFor(null, false))
        assertEquals("models/exercise_squat.glb", ExerciseFormAssetResolver.assetFor("", false))
        assertEquals("models/exercise_squat.glb", ExerciseFormAssetResolver.assetFor("UNKNOWN", false))
        assertEquals("models/exercise_squat_target.glb", ExerciseFormAssetResolver.assetFor("UNKNOWN", true))
    }

    @Test
    fun cachedFileTakesPrecedenceOverBundledAsset() {
        val cached = Files.createTempFile("hypertrophy-form", ".glb").toFile()
        try {
            val source = ExerciseFormAssetResolver.sourceFor(cached, "PULL", true)
            assertTrue(source.startsWith("file:"))
            assertTrue(source.contains(cached.name))
            assertFalse(source.startsWith("models/"))
        } finally {
            cached.delete()
        }
    }

    @Test
    fun missingCachedFileFallsBackToBundledAsset() {
        val missing = File(System.getProperty("java.io.tmpdir"), "missing-form-model.glb")
        assertEquals(
            "models/exercise_hinge_target.glb",
            ExerciseFormAssetResolver.sourceFor(missing, "HINGE", true),
        )
    }
}
