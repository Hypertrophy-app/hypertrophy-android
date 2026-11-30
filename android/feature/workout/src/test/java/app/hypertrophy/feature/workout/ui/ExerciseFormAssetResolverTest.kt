package app.hypertrophy.feature.workout.ui

import app.hypertrophy.core.data.catalog.ExerciseCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.MessageDigest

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
    fun dedicatedIdsMatchTheCatalogExactly() {
        assertEquals(
            ExerciseCatalog.exercises.map { it.id }.toSet(),
            ExerciseFormAssetResolver.dedicatedExerciseIds,
        )
    }

    @Test
    fun everyCatalogExerciseResolvesToItsDedicatedAsset() {
        ExerciseCatalog.exercises.forEach { exercise ->
            assertEquals(
                "models/${exercise.id}.glb",
                exercise.glbAssetKey.orEmpty(),
            )
            assertEquals(
                "models/${exercise.id}.glb",
                ExerciseFormAssetResolver.assetFor(exercise.id, exercise.kinematicProfileType, false),
            )
            assertEquals(
                "models/${exercise.id}_target.glb",
                ExerciseFormAssetResolver.assetFor(exercise.id, exercise.kinematicProfileType, true),
            )
            assertEquals(
                exercise.id,
                ExerciseFormAssetResolver.slugFor(exercise.id, exercise.kinematicProfileType),
            )
        }
    }

    @Test
    fun everyCatalogExerciseHasAValidPlainAndHighlightedGlb() {
        ExerciseCatalog.exercises.forEach { exercise ->
            val cues = Regex("\"([^\"]+)\"")
                .findAll(exercise.instructionsJson.orEmpty())
                .map { it.groupValues[1] }
                .toList()
            listOf(false, true).forEach { highlight ->
                val suffix = if (highlight) "_target.glb" else ".glb"
                val file = File(modelsDirectory(), "${exercise.id}$suffix")
                assertTrue("missing asset ${file.name}", file.isFile)
                val parsed = parseGlb(file)
                assertTrue("${file.name} is not glTF 2.0", parsed.json.contains("\"version\":\"2.0\""))
                assertTrue("${file.name} has no FormCycle", parsed.json.contains("\"name\":\"FormCycle\""))
                assertTrue("${file.name} has no animation channels", parsed.json.contains("\"channels\":[{"))
                assertTrue("${file.name} has no exercise metadata", parsed.json.contains("\"exerciseId\":\"${exercise.id}\""))
                assertTrue(
                    "${file.name} has wrong primary muscle",
                    parsed.json.contains("\"primaryMuscle\":\"${exercise.primaryMuscle}\""),
                )
                assertTrue(
                    "${file.name} has wrong equipment",
                    parsed.json.contains("\"equipment\":\"${exercise.equipment}\""),
                )
                cues.forEach { cue ->
                    assertTrue("${file.name} is missing cue $cue", parsed.json.contains("\"$cue\""))
                }
                assertTrue("${file.name} has no geometry", parsed.binary.isNotEmpty())
            }
        }
    }

    @Test
    fun everyFallbackProfileHasAValidPlainAndHighlightedGlb() {
        ExerciseFormAssetResolver.bundledProfiles.forEach { profile ->
            val slug = ExerciseFormAssetResolver.slugFor(profile)
            listOf("", "_target").forEach { suffix ->
                val file = File(modelsDirectory(), "exercise_$slug$suffix.glb")
                assertTrue("missing fallback ${file.name}", file.isFile)
                val parsed = parseGlb(file)
                assertTrue("${file.name} is not glTF 2.0", parsed.json.contains("\"version\":\"2.0\""))
                assertTrue("${file.name} has no FormCycle", parsed.json.contains("\"name\":\"FormCycle\""))
                assertTrue("${file.name} has no animation channels", parsed.json.contains("\"channels\":[{"))
                assertTrue(
                    "${file.name} is not a profile fallback",
                    parsed.json.contains("\"variant\":\"profile_fallback\"") || suffix.isEmpty(),
                )
            }
        }
    }

    @Test
    fun dedicatedModelsHaveDistinctMotionData() {
        val signatures = ExerciseCatalog.exercises.associate { exercise ->
            val file = File(modelsDirectory(), "${exercise.id}.glb")
            exercise.id to sha256(parseGlb(file).binary)
        }
        assertEquals("every exercise needs its own animation data", signatures.size, signatures.values.toSet().size)
    }

    @Test
    fun allModelsStayGroundedForTheWholeCycle() {
        val rootTranslation = Regex(
            "\"componentType\":5126,\"count\":(\\d+),\"type\":\"VEC3\"," +
                "\"min\":\\[([^\\]]+)\\],\"max\":\\[([^\\]]+)\\]",
        )
        val files = ExerciseCatalog.exercises.map { File(modelsDirectory(), "${it.id}.glb") } +
            ExerciseFormAssetResolver.bundledProfiles.flatMap { profile ->
                val slug = ExerciseFormAssetResolver.slugFor(profile)
                listOf("exercise_$slug.glb", "exercise_${slug}_target.glb")
                    .map { File(modelsDirectory(), it) }
            }
        files.forEach { file ->
            val match = rootTranslation.find(parseGlb(file).json)
            assertTrue("${file.name} has no bounded root translation", match != null)
            val frames = match!!.groupValues[1].toInt()
            assertTrue("${file.name} has too few grounded samples: $frames", frames >= 9)
            val minY = match.groupValues[2].split(",")[1].toFloat()
            val maxY = match.groupValues[3].split(",")[1].toFloat()
            assertTrue("${file.name} sinks the root below the floor: $minY", minY >= -0.05f)
            assertTrue("${file.name} lifts the root too high: $maxY", maxY <= 2.0f)
            assertTrue("${file.name} root travel is implausible: $minY..$maxY", maxY - minY <= 1.0f)
        }
    }

    @Test
    fun handHeldEquipmentIsNotDuplicated() {
        ExerciseCatalog.exercises.forEach { exercise ->
            val file = File(modelsDirectory(), "${exercise.id}.glb")
            val json = parseGlb(file).json
            val handBars = Regex("\"name\":\"hand_[LR]_(barbell_bar|lat_bar)\"").findAll(json).count()
            assertTrue("${exercise.id} should not duplicate spanning hand bars: $handBars", handBars <= 1)
            val handKettles = Regex("\"name\":\"hand_[LR]_kettlebell_body\"").findAll(json).count()
            if (exercise.equipment == "kettlebell") {
                assertEquals("${exercise.id} should have one kettlebell", 1, handKettles)
            }
            if (exercise.id == "ex_dumbbell_row") {
                val dumbbells = Regex("\"name\":\"hand_[LR]_dumbbell_handle\"").findAll(json).count()
                assertEquals("dumbbell row should be single-arm", 1, dumbbells)
            }
        }
    }

    @Test
    fun unknownExerciseIdFallsBackToItsProfile() {
        assertEquals(
            "models/exercise_pull.glb",
            ExerciseFormAssetResolver.assetFor("ex_not_in_catalog", "PULL", false),
        )
        assertEquals(
            "models/exercise_pull_target.glb",
            ExerciseFormAssetResolver.assetFor("ex_not_in_catalog", "pull", true),
        )
        assertEquals(
            "models/exercise_horizontal_push.glb",
            ExerciseFormAssetResolver.sourceFor(null, "unknown", "HORIZONTAL_PUSH", false),
        )
        assertEquals(
            "models/exercise_squat.glb",
            ExerciseFormAssetResolver.assetFor(null, null, false),
        )
    }

    @Test
    fun cachedFileTakesPrecedenceOverDedicatedAndFallbackAssets() {
        val cached = Files.createTempFile("hypertrophy-form", ".glb").toFile()
        try {
            cached.writeBytes(byteArrayOf(1, 2, 3))
            val plainSource = ExerciseFormAssetResolver.sourceFor(
                cached,
                "ex_back_squat",
                "SQUAT",
                false,
            )
            assertTrue(plainSource.startsWith("file:"))
            assertTrue(plainSource.contains(cached.name))
            assertFalse(plainSource.startsWith("models/"))

            // A plain cached model cannot represent the highlighted variant.
            val highlightedSource = ExerciseFormAssetResolver.sourceFor(
                cached,
                "ex_back_squat",
                "SQUAT",
                true,
            )
            assertEquals(
                "models/ex_back_squat_target.glb",
                highlightedSource,
            )

            val fallbackSource = ExerciseFormAssetResolver.sourceFor(
                cached,
                "unknown",
                "PULL",
                false,
            )
            assertTrue(fallbackSource.startsWith("file:"))
            assertTrue(fallbackSource.contains(cached.name))
        } finally {
            cached.delete()
        }
    }

    @Test
    fun cachedTargetVariantWinsWhenHighlightRequested() {
        val cached = Files.createTempFile("hypertrophy-form", ".glb").toFile()
        val target = File(cached.parentFile, "${cached.nameWithoutExtension}_target.glb")
        try {
            cached.writeBytes(byteArrayOf(1, 2, 3))
            target.writeBytes(byteArrayOf(4, 5, 6))
            val source = ExerciseFormAssetResolver.sourceFor(
                cached,
                "ex_back_squat",
                "SQUAT",
                true,
            )
            assertTrue(source.startsWith("file:"))
            assertTrue(source.contains(target.name))
        } finally {
            cached.delete()
            target.delete()
        }
    }

    @Test
    fun missingCacheFallsBackToDedicatedAsset() {
        val missing = File(System.getProperty("java.io.tmpdir"), "missing-form-model.glb")
        assertEquals(
            "models/ex_pull_up_target.glb",
            ExerciseFormAssetResolver.sourceFor(missing, "ex_pull_up", "PULL", true),
        )
        assertEquals(
            "models/exercise_hinge_target.glb",
            ExerciseFormAssetResolver.sourceFor(missing, null, "HINGE", true),
        )
    }

    private data class ParsedGlb(val json: String, val binary: ByteArray)

    private fun parseGlb(file: File): ParsedGlb {
        val bytes = file.readBytes()
        assertTrue("${file.name} is too short", bytes.size >= 28)
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("${file.name} has bad magic", 0x46546C67, header.int)
        assertEquals("${file.name} has bad GLB version", 2, header.int)
        assertEquals("${file.name} has bad length", bytes.size, header.int)

        val jsonLength = header.int
        assertEquals("${file.name} has bad JSON chunk type", 0x4E4F534A, header.int)
        assertTrue("${file.name} has bad JSON length", 20 + jsonLength <= bytes.size)
        val json = String(bytes, 20, jsonLength, Charsets.UTF_8).trim()

        val binaryOffset = 20 + jsonLength
        assertTrue("${file.name} has no binary chunk header", binaryOffset + 8 <= bytes.size)
        val binaryHeader = ByteBuffer.wrap(bytes, binaryOffset, 8).order(ByteOrder.LITTLE_ENDIAN)
        val binaryLength = binaryHeader.int
        assertEquals("${file.name} has bad binary chunk type", 0x004E4942, binaryHeader.int)
        assertTrue("${file.name} has bad binary length", binaryOffset + 8 + binaryLength <= bytes.size)
        return ParsedGlb(json, bytes.copyOfRange(binaryOffset + 8, binaryOffset + 8 + binaryLength))
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun modelsDirectory(): File {
        val suffixes = listOf(
            "src/main/assets/models",
            "feature/workout/src/main/assets/models",
            "android/feature/workout/src/main/assets/models",
        )
        var directory = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (true) {
            suffixes.forEach { suffix ->
                val candidate = File(directory, suffix)
                if (candidate.isDirectory) return candidate
            }
            directory = directory.parentFile ?: error("Cannot locate bundled model assets")
        }
    }
}
