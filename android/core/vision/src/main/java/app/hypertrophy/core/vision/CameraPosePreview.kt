package app.hypertrophy.core.vision

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.hypertrophy.core.designsystem.theme.LocalPhoenixColors
import app.hypertrophy.core.kinematics.Landmark
import app.hypertrophy.core.kinematics.PoseFrame
import java.util.concurrent.Executors

/**
 * CameraX Preview + ImageAnalysis (STRATEGY_KEEP_ONLY_LATEST) feeding the
 * MediaPipe landmarker, with the skeleton overlay stacked on top.
 *
 * [onPoseFrame] is invoked off the main thread as soon as a landmark result is
 * available. Consumers should hand it to a thread-safe state holder or post it
 * to their own dispatcher.
 */
@Composable
fun CameraPosePreview(
    modifier: Modifier = Modifier,
    lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    onPoseFrame: (PoseFrame) -> Unit = {},
    onCameraError: (String) -> Unit = {},
    violatingJoint: Int? = null,
    formOptimal: Boolean = true,
    showSkeleton: Boolean = true,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestFrame by rememberUpdatedState(onPoseFrame)
    val latestError by rememberUpdatedState(onCameraError)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var landmarks by remember(lensFacing) { mutableStateOf<List<Landmark>>(emptyList()) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    // The landmarker is owned by the process, not by this screen. Recreating
    // the GPU delegate every time the coach opens crashes the native GL thread
    // on some drivers, so only the camera surface and listener are per-screen.
    val helper = remember(context) { PoseLandmarkerHost.get(context) }

    val listener = remember(helper, lensFacing) {
        object : PoseLandmarkerHelper.Listener {
            override fun onPoseFrame(frame: PoseFrame) {
                // Analysis runs off the main thread; compose state must be
                // written on the main thread via the handler.
                mainHandler.post { landmarks = frame.landmarks }
                latestFrame(frame)
            }

            override fun onPoseError(message: String) {
                latestError(message)
            }

            override fun onDelegateChanged(delegate: PoseLandmarkerHelper.PoseDelegate) = Unit
        }
    }

    SideEffect { helper.updateListener(listener) }

    DisposableEffect(lifecycleOwner, lensFacing, helper, listener) {
        val executor = Executors.newSingleThreadExecutor()
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val analyzer = PoseImageAnalyzer(helper)
        var disposed = false

        executor.execute {
            // The helper already reports the underlying load failure through
            // onPoseError, so don't overwrite it with a generic message here.
            if (!helper.setup()) return@execute

            providerFuture.addListener(
                {
                    if (disposed) return@addListener
                    try {
                        val provider = providerFuture.get()
                        if (disposed) return@addListener
                        val selector = CameraSelector.Builder()
                            .requireLensFacing(lensFacing)
                            .build()
                        val preview = Preview.Builder()
                            .build()
                            .also { it.setSurfaceProvider(previewView.surfaceProvider) }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                            .build()
                            .also { it.setAnalyzer(executor, analyzer) }

                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            preview,
                            analysis,
                        )
                    } catch (error: Throwable) {
                        latestError(error.message ?: "Camera could not start")
                    }
                },
                mainExecutor,
            )
        }

        onDispose {
            disposed = true
            if (providerFuture.isDone) {
                runCatching { providerFuture.get().unbindAll() }
            } else {
                // A late provider must never bind a camera to a disposed analyzer.
                providerFuture.addListener(
                    { runCatching { providerFuture.get().unbindAll() } },
                    mainExecutor,
                )
            }
            executor.shutdownNow()
            analyzer.close()
            helper.clearListener(listener)
        }
    }

    Box(modifier = modifier.semantics { contentDescription = "Camera exercise form preview" }) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )
        if (showSkeleton) {
            SkeletonOverlayCanvas(
                landmarks = landmarks,
                violatingJoint = violatingJoint,
                formOptimal = formOptimal,
                mirrorHorizontally = lensFacing == CameraSelector.LENS_FACING_FRONT,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Requests CAMERA once and hosts [content] after it is granted. The button
 * remains available if the user dismissed the first system dialog.
 */
private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun CameraPermissionGate(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalPhoenixColors.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val activity = context.findActivity()
    var requestedOnce by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { result -> granted = result }

    // The user can grant the permission from system Settings and come back;
    // without a resume check the gate would keep showing the request card.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        if (!granted && !requestedOnce && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
        ) {
            requestedOnce = true
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    if (granted) {
        content()
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.canvas)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Button(
                onClick = {
                    val canAskAgain = activity != null &&
                        ActivityCompat.shouldShowRequestPermissionRationale(
                            activity,
                            Manifest.permission.CAMERA,
                        )
                    if (canAskAgain) {
                        requestedOnce = true
                        launcher.launch(Manifest.permission.CAMERA)
                    } else {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            ),
                        )
                    }
                },
            ) {
                Text("Grant camera access to start form coaching")
            }
        }
    }
}
