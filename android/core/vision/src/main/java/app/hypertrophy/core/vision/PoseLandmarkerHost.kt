package app.hypertrophy.core.vision

import android.content.Context

/**
 * Process-wide owner of the MediaPipe pose engine.
 *
 * Rebuilding the GPU delegate each time the coach screen opens can crash the
 * native `mediapipe_gl_ru` thread on some older Adreno drivers (SIGBUS while
 * the previous EGL context is torn down). Camera surfaces are still created
 * and released per screen, but the landmarker itself is created once and its
 * listener is re-pointed by [CameraPosePreview].
 */
internal object PoseLandmarkerHost {
    @Volatile
    private var helper: PoseLandmarkerHelper? = null

    @Synchronized
    fun get(context: Context): PoseLandmarkerHelper {
        helper?.let { return it }
        return PoseLandmarkerHelper(
            context = context.applicationContext,
            listener = PoseLandmarkerHelper.NoopListener,
        ).also { helper = it }
    }
}
