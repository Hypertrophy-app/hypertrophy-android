package app.hypertrophy.feature.workout.ui

import java.io.File

/**
 * Pure mapping from an exercise and its movement profile to a bundled local model.
 *
 * A known exercise id resolves to its dedicated generated `.glb` first. Unknown ids still fall
 * back to one of the six kinematic-profile assets. A plain cached `.glb` wins for the plain
 * variant; highlight requests use a cached `_target.glb` sibling when present, otherwise they
 * fall back to the bundled highlighted asset so the target toggle stays correct.
 */
object ExerciseFormAssetResolver {
    private const val ASSET_DIRECTORY = "models/"
    private const val DEFAULT_PROFILE = "squat"

    private val profileSlugs = mapOf(
        "SQUAT" to "squat",
        "HINGE" to "hinge",
        "HORIZONTAL_PUSH" to "horizontal_push",
        "VERTICAL_PUSH" to "vertical_push",
        "PULL" to "pull",
        "ISOLATION" to "isolation",
    )

    val bundledProfiles: Set<String> = profileSlugs.keys

    /** Ids with dedicated generated assets. Keep in sync with ExerciseCatalog and the generator. */
    val dedicatedExerciseIds: Set<String> = setOf(
        "ex_back_squat",
        "ex_front_squat",
        "ex_goblet_squat",
        "ex_leg_press",
        "ex_bulgarian_split_squat",
        "ex_deadlift",
        "ex_rdl",
        "ex_hip_thrust",
        "ex_kettlebell_swing",
        "ex_good_morning",
        "ex_bench_press",
        "ex_dumbbell_bench",
        "ex_push_up",
        "ex_incline_bench",
        "ex_dips",
        "ex_overhead_press",
        "ex_dumbbell_shoulder_press",
        "ex_lateral_raise",
        "ex_pike_push_up",
        "ex_handstand_push_up",
        "ex_pull_up",
        "ex_chin_up",
        "ex_barbell_row",
        "ex_dumbbell_row",
        "ex_lat_pulldown",
        "ex_bicep_curl",
        "ex_tricep_pushdown",
        "ex_face_pull",
        "ex_plank",
        "ex_hanging_leg_raise",
    )

    fun slugFor(kinematicProfile: String?): String =
        profileSlugs[kinematicProfile?.trim()?.uppercase()] ?: DEFAULT_PROFILE

    fun slugFor(exerciseId: String?, kinematicProfile: String?): String {
        val id = exerciseId?.trim()
        return if (id != null && id in dedicatedExerciseIds) id else slugFor(kinematicProfile)
    }

    fun assetFor(kinematicProfile: String?, highlightTarget: Boolean): String =
        assetFor(null, kinematicProfile, highlightTarget)

    fun assetFor(
        exerciseId: String?,
        kinematicProfile: String?,
        highlightTarget: Boolean,
    ): String {
        val dedicatedId = exerciseId?.trim()?.takeIf { it in dedicatedExerciseIds }
        val slug = dedicatedId ?: slugFor(kinematicProfile)
        val prefix = if (dedicatedId != null) "" else "exercise_"
        val suffix = if (highlightTarget) "_target.glb" else ".glb"
        return ASSET_DIRECTORY + prefix + slug + suffix
    }

    fun sourceFor(
        modelFile: File?,
        kinematicProfile: String?,
        highlightTarget: Boolean,
    ): String = sourceFor(modelFile, null, kinematicProfile, highlightTarget)

    fun sourceFor(
        modelFile: File?,
        exerciseId: String?,
        kinematicProfile: String?,
        highlightTarget: Boolean,
    ): String {
        val cached = modelFile?.takeIf { it.exists() && it.length() > 0 }
        if (cached != null) {
            if (!highlightTarget) return cached.toURI().toString()
            val target = File(cached.parentFile, "${cached.nameWithoutExtension}_target.glb")
            if (target.exists() && target.length() > 0) return target.toURI().toString()
            // A plain cached model cannot represent the target-highlight variant.
            return assetFor(exerciseId, kinematicProfile, true)
        }
        return assetFor(exerciseId, kinematicProfile, highlightTarget)
    }
}
