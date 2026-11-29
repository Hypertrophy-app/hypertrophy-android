package app.hypertrophy.feature.workout.ui

import java.io.File

/**
 * Pure mapping from an exercise movement profile to a bundled local model.
 *
 * A cached `.glb` written by `ExerciseModelCache` always wins. When no cached file exists, the
 * viewer falls back to a generated asset that ships inside the APK, so form previews work offline
 * and before the first sync.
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

    fun slugFor(kinematicProfile: String?): String =
        profileSlugs[kinematicProfile?.trim()?.uppercase()] ?: DEFAULT_PROFILE

    fun assetFor(kinematicProfile: String?, highlightTarget: Boolean): String {
        val suffix = if (highlightTarget) "_target.glb" else ".glb"
        return ASSET_DIRECTORY + "exercise_" + slugFor(kinematicProfile) + suffix
    }

    fun sourceFor(
        modelFile: File?,
        kinematicProfile: String?,
        highlightTarget: Boolean,
    ): String {
        val cached = modelFile?.takeIf { it.exists() }?.toURI()?.toString()
        return cached ?: assetFor(kinematicProfile, highlightTarget)
    }
}
