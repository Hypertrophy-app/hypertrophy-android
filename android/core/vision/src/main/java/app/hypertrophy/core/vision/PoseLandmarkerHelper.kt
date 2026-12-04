package app.hypertrophy.core.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import app.hypertrophy.core.kinematics.Landmark
import app.hypertrophy.core.kinematics.PoseFrame
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

private const val TAG = "PoseLandmarkerHelper"

/** Exact pixel geometry for mapping a source bitmap into a rotated buffer. */
internal data class RotationGeometry(
    val outputWidth: Int,
    val outputHeight: Int,
    val translateX: Float,
    val translateY: Float,
    val degrees: Int,
)

/**
 * Pure rotation math shared by the camera pipeline and its JVM tests. CameraX
 * reports quarter turns, so those use exact integers; other angles use the
 * transformed corner bounds.
 */
internal object FrameRotationGeometry {
    fun normalize(degrees: Int): Int {
        val normalized = degrees % 360
        return if (normalized < 0) normalized + 360 else normalized
    }

    fun calculate(sourceWidth: Int, sourceHeight: Int, degrees: Int): RotationGeometry {
        val normalized = normalize(degrees)
        val width = sourceWidth.coerceAtLeast(0)
        val height = sourceHeight.coerceAtLeast(0)
        if (width == 0 || height == 0) {
            return RotationGeometry(width, height, 0f, 0f, normalized)
        }

        return when (normalized) {
            0 -> RotationGeometry(width, height, 0f, 0f, normalized)
            90 -> RotationGeometry(height, width, height.toFloat(), 0f, normalized)
            180 -> RotationGeometry(width, height, width.toFloat(), height.toFloat(), normalized)
            270 -> RotationGeometry(height, width, 0f, width.toFloat(), normalized)
            else -> general(width, height, normalized)
        }
    }

    private fun general(width: Int, height: Int, degrees: Int): RotationGeometry {
        val radians = Math.toRadians(degrees.toDouble())
        val cosine = cos(radians)
        val sine = sin(radians)
        val xs = listOf(
            0.0,
            width * cosine,
            -height * sine,
            width * cosine - height * sine,
        )
        val ys = listOf(
            0.0,
            width * sine,
            height * cosine,
            width * sine + height * cosine,
        )
        val minX = xs.minOrNull() ?: 0.0
        val maxX = xs.maxOrNull() ?: 0.0
        val minY = ys.minOrNull() ?: 0.0
        val maxY = ys.maxOrNull() ?: 0.0
        return RotationGeometry(
            outputWidth = ceil(maxX - minX).toInt().coerceAtLeast(1),
            outputHeight = ceil(maxY - minY).toInt().coerceAtLeast(1),
            translateX = (-minX).toFloat(),
            translateY = (-minY).toFloat(),
            degrees = degrees,
        )
    }
}

private data class RotatorBufferSize(val width: Int, val height: Int)

/**
 * Bounded pool of ARGB_8888 buffers for upright frame copies.
 *
 * MediaPipe copies bitmap pixels into its native graph during `detectAsync`, so
 * a buffer can be returned as soon as inference has been submitted. MPImage is
 * deliberately not closed here: its close path recycles the wrapped bitmap,
 * which would destroy a pooled buffer.
 */
internal class BitmapFrameRotator(
    private val maxIdlePerSize: Int = 2,
) {
    private val lock = Any()
    private val idle = mutableMapOf<RotatorBufferSize, ArrayDeque<Bitmap>>()
    private val inUse = mutableSetOf<Bitmap>()
    private var closed = false

    fun rotate(source: Bitmap, degrees: Int): Bitmap = synchronized(lock) {
        check(!closed) { "Bitmap rotator is closed" }
        val geometry = FrameRotationGeometry.calculate(
            sourceWidth = source.width,
            sourceHeight = source.height,
            degrees = degrees,
        )
        val output = obtain(geometry)
        val canvas = Canvas(output)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val matrix = Matrix().apply {
            postRotate(geometry.degrees.toFloat())
            postTranslate(geometry.translateX, geometry.translateY)
        }
        try {
            canvas.drawBitmap(source, matrix, null)
        } catch (error: Throwable) {
            inUse -= output
            output.recycle()
            throw error
        }
        output
    }

    fun release(bitmap: Bitmap): Unit = synchronized(lock) {
        if (bitmap !in inUse) return@synchronized
        inUse -= bitmap
        if (closed || bitmap.isRecycled) {
            if (!bitmap.isRecycled) bitmap.recycle()
            return@synchronized
        }
        val key = RotatorBufferSize(bitmap.width, bitmap.height)
        val bucket = idle.getOrPut(key) { ArrayDeque() }
        if (bucket.size < maxIdlePerSize) {
            bucket.addLast(bitmap)
        } else {
            bitmap.recycle()
        }
    }

    fun close(): Unit = synchronized(lock) {
        closed = true
        idle.values.flatten().forEach { bitmap ->
            if (!bitmap.isRecycled) bitmap.recycle()
        }
        idle.clear()
        // In-flight buffers are released by the analyzer after inference and
        // recycled there; they must not be recycled while MediaPipe reads them.
    }

    private fun obtain(geometry: RotationGeometry): Bitmap {
        val key = RotatorBufferSize(geometry.outputWidth, geometry.outputHeight)
        val bitmap = idle[key]?.pollFirst()
            ?: Bitmap.createBitmap(
                geometry.outputWidth,
                geometry.outputHeight,
                Bitmap.Config.ARGB_8888,
            )
        inUse += bitmap
        return bitmap
    }
}

/**
 * On-device MediaPipe PoseLandmarker wrapper in LIVE_STREAM mode.
 *
 * Frames arrive from CameraX, are rotated in memory, and are submitted to the
 * GPU delegate first. If the GPU delegate cannot initialize (older devices,
 * missing GL support) the helper rebuilds the landmarker on CPU. No frame is
 * ever written to disk or sent over the network.
 *
 * MediaPipe construction sits behind [PoseEngineFactory] so setup, fallback,
 * and close behavior can be unit tested without loading native libraries.
 */
class PoseLandmarkerHelper internal constructor(
    private val engineFactory: PoseEngineFactory,
    initialListener: Listener,
) {
    constructor(
        context: Context,
        listener: Listener,
        minPoseDetectionConfidence: Float = 0.5f,
        minPosePresenceConfidence: Float = 0.5f,
        minTrackingConfidence: Float = 0.5f,
    ) : this(
        engineFactory = MediaPipePoseEngineFactory(
            context = context,
            listener = listener,
            minPoseDetectionConfidence = minPoseDetectionConfidence,
            minPosePresenceConfidence = minPosePresenceConfidence,
            minTrackingConfidence = minTrackingConfidence,
        ),
        initialListener = listener,
    )

    /**
     * Callback target. A single engine can outlive a screen, so the target is
     * swapped whenever a new camera surface attaches.
     */
    @Volatile
    private var listener: Listener = initialListener

    enum class PoseDelegate {
        GPU,
        CPU,
    }

    interface Listener {
        fun onPoseFrame(frame: PoseFrame)
        fun onPoseError(message: String)
        fun onDelegateChanged(delegate: PoseDelegate)
    }

    var activeDelegate: PoseDelegate = PoseDelegate.CPU
        private set

    @Volatile
    private var engine: PoseEngine? = null
    private val closed = AtomicBoolean(false)

    val isReady: Boolean get() = engine != null

    /** Points callbacks at the screen that currently owns the camera. */
    fun updateListener(listener: Listener) {
        this.listener = listener
        engine?.setListener(listener)
    }

    /** Clears callbacks only if the leaving screen still owns them. */
    fun clearListener(listener: Listener) {
        if (this.listener === listener) updateListener(NoopListener)
    }

    /**
     * Builds the engine, preferring the GPU delegate. Safe to call more than
     * once; the first successful setup wins.
     */
    @Synchronized
    fun setup(): Boolean {
        if (engine != null) return true

        val failures = mutableListOf<String>()

        val gpu = attemptEngine(PoseDelegate.GPU, failures)
        if (gpu != null) {
            engine = gpu
            gpu.setListener(listener)
            activeDelegate = PoseDelegate.GPU
            listener.onDelegateChanged(PoseDelegate.GPU)
            return true
        }

        val cpu = attemptEngine(PoseDelegate.CPU, failures)
        if (cpu != null) {
            engine = cpu
            cpu.setListener(listener)
            activeDelegate = PoseDelegate.CPU
            listener.onDelegateChanged(PoseDelegate.CPU)
            return true
        }

        // The underlying cause (missing/compressed asset, unsupported delegate,
        // native library failure) is far more useful than a generic message.
        val cause = failures.firstOrNull { it.isNotBlank() }
        listener.onPoseError(
            if (cause == null) {
                "Pose model could not be loaded on GPU or CPU"
            } else {
                "Pose model could not be loaded on GPU or CPU: $cause"
            },
        )
        return false
    }

    /** Submits an already rotated frame. The timestamp drives MediaPipe tracking. */
    fun detect(bitmap: Bitmap, timestampMs: Long = SystemClock.uptimeMillis()) {
        detectFrame(PoseImage(bitmap), timestampMs)
    }

    /** Internal seam so JVM tests can exercise the closed/no-engine guards. */
    internal fun detectFrame(image: PoseImage, timestampMs: Long) {
        if (closed.get()) return
        val active = engine ?: return
        runCatching { active.detectAsync(image, timestampMs) }
            .onFailure { listener.onPoseError(it.message ?: "Pose detection failed") }
    }

    @Synchronized
    fun close() {
        closed.set(true)
        runCatching { engine?.close() }
        engine = null
    }

    /** A factory failure marks the delegate unavailable; CPU fallback still runs. */
    private fun attemptEngine(
        delegate: PoseDelegate,
        failures: MutableList<String>,
    ): PoseEngine? = try {
        engineFactory.create(delegate)
    } catch (error: Throwable) {
        Log.w(TAG, "PoseLandmarker $delegate delegate unavailable", error)
        failures += error.message?.takeIf { it.isNotBlank() }
            ?: error::class.java.simpleName
        null
    }

    companion object {
        const val MODEL_ASSET = "pose_landmarker_full.task"

        internal val NoopListener = object : Listener {
            override fun onPoseFrame(frame: PoseFrame) = Unit
            override fun onPoseError(message: String) = Unit
            override fun onDelegateChanged(delegate: PoseDelegate) = Unit
        }
    }
}

/** Frame handle for a [PoseEngine]. Tests omit the bitmap to stay off Android graphics. */
internal class PoseImage(val bitmap: Bitmap?)

internal interface PoseEngine {
    fun detectAsync(image: PoseImage, timestampMs: Long)
    fun close()
    fun setListener(listener: PoseLandmarkerHelper.Listener) = Unit
}

internal interface PoseEngineFactory {
    fun create(delegate: PoseLandmarkerHelper.PoseDelegate): PoseEngine?
}

/** Builds live-stream MediaPipe landmarkers; the helper owns delegate fallback. */
internal class MediaPipePoseEngineFactory(
    private val context: Context,
    private val listener: PoseLandmarkerHelper.Listener,
    private val minPoseDetectionConfidence: Float,
    private val minPosePresenceConfidence: Float,
    private val minTrackingConfidence: Float,
) : PoseEngineFactory {
    override fun create(delegate: PoseLandmarkerHelper.PoseDelegate): PoseEngine? = runCatching {
        // MediaPipe reads the model via AssetManager.openFd(), which cannot open
        // an asset that aapt compressed. Marking .task files noCompress in the
        // app module fixes it; this check makes any regression actionable.
        runCatching { context.assets.openFd(PoseLandmarkerHelper.MODEL_ASSET).close() }
            .onFailure {
                throw IllegalStateException(
                    "Pose model asset is missing or compressed: " +
                        PoseLandmarkerHelper.MODEL_ASSET,
                    it,
                )
            }

        val lastTimestamp = AtomicLong(0L)
        val activeListener = AtomicReference(listener)
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath(PoseLandmarkerHelper.MODEL_ASSET)
            .setDelegate(
                if (delegate == PoseLandmarkerHelper.PoseDelegate.GPU) {
                    Delegate.GPU
                } else {
                    Delegate.CPU
                },
            )
            .build()

        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setMinPoseDetectionConfidence(minPoseDetectionConfidence)
            .setMinPosePresenceConfidence(minPosePresenceConfidence)
            .setMinTrackingConfidence(minTrackingConfidence)
            .setResultListener { result, _ ->
                deliver(result, lastTimestamp.get(), activeListener.get())
            }
            .setErrorListener { error ->
                activeListener.get().onPoseError(error.message ?: "Pose landmarker error")
            }
            .build()

        MediaPipePoseEngine(
            landmarker = PoseLandmarker.createFromOptions(context, options),
            lastTimestamp = lastTimestamp,
            listener = activeListener,
        )
    }.onFailure { error ->
        Log.w(TAG, "PoseLandmarker ${delegate.name} delegate unavailable", error)
    }.getOrNull()
}

private class MediaPipePoseEngine(
    private val landmarker: PoseLandmarker,
    private val lastTimestamp: AtomicLong,
    private val listener: AtomicReference<PoseLandmarkerHelper.Listener>,
) : PoseEngine {
    override fun detectAsync(image: PoseImage, timestampMs: Long) {
        val bitmap = image.bitmap ?: return
        lastTimestamp.set(timestampMs)
        val mediaPipeImage = BitmapImageBuilder(bitmap).build()
        landmarker.detectAsync(mediaPipeImage, timestampMs)
    }

    override fun setListener(listener: PoseLandmarkerHelper.Listener) {
        this.listener.set(listener)
    }

    override fun close() {
        landmarker.close()
    }
}

private fun deliver(
    result: PoseLandmarkerResult,
    timestampMs: Long,
    listener: PoseLandmarkerHelper.Listener,
) {
    val pose = result.landmarks().firstOrNull()
    val landmarks = pose?.map { landmark ->
        Landmark(
            x = landmark.x(),
            y = landmark.y(),
            z = landmark.z(),
            visibility = landmark.visibility().orElse(0f),
        )
    } ?: emptyList()

    listener.onPoseFrame(
        PoseFrame(
            landmarks = landmarks,
            timestampMillis = timestampMs.takeIf { it > 0L } ?: SystemClock.uptimeMillis(),
        ),
    )
}

/**
 * CameraX analyzer with STRATEGY_KEEP_ONLY_LATEST upstream. Every ImageProxy is
 * closed in a finally block; only the derived landmark list escapes.
 */
class PoseImageAnalyzer internal constructor(
    private val helper: PoseLandmarkerHelper,
    private val rotator: BitmapFrameRotator = BitmapFrameRotator(),
) : ImageAnalysis.Analyzer {
    override fun analyze(image: ImageProxy) {
        var source: Bitmap? = null
        var upright: Bitmap? = null
        try {
            if (!helper.isReady) return
            source = image.toBitmap()
            upright = rotator.rotate(source, image.imageInfo.rotationDegrees)
            // Canvas copied the source pixels synchronously. The ImageProxy and
            // its temporary bitmap can be released before inference is posted.
            source.recycle()
            source = null
            helper.detect(upright, SystemClock.uptimeMillis())
        } catch (error: Throwable) {
            Log.w("PoseImageAnalyzer", "Frame analysis failed", error)
        } finally {
            upright?.let(rotator::release)
            source?.takeIf { !it.isRecycled }?.recycle()
            image.close()
        }
    }

    /** Releases pooled buffers after the camera analyzer has stopped. */
    fun close() = rotator.close()
}
