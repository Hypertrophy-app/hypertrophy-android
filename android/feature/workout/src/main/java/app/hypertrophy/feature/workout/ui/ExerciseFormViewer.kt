package app.hypertrophy.feature.workout.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.hypertrophy.core.data.local.ExerciseEntity
import app.hypertrophy.core.designsystem.theme.LocalPhoenixColors
import app.hypertrophy.feature.workout.R
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneView
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelLoadState
import java.io.File

/**
 * Real local 3D exercise form viewer.
 *
 * The cached file from `ExerciseModelCache` takes priority. Before a model has been downloaded, the
 * viewer uses a generated GLB bundled in the APK, so form previews remain available offline.
 */
@Composable
fun ExerciseFormViewer(
    exercise: ExerciseEntity,
    modelFile: File?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPhoenixColors.current
    var speed by remember { mutableFloatStateOf(1f) }
    var highlightTarget by remember { mutableStateOf(true) }
    var retry by remember { mutableIntStateOf(0) }
    var cameraReset by remember { mutableIntStateOf(0) }

    val source = remember(modelFile, exercise.id, exercise.kinematicProfileType, highlightTarget, retry) {
        ExerciseFormAssetResolver.sourceFor(
            modelFile,
            exercise.id,
            exercise.kinematicProfileType,
            highlightTarget,
        )
    }
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val loadState = key(source, retry) { rememberModelLoadState(modelLoader, source) }
    val cameraManipulator = key(cameraReset) {
        rememberCameraManipulator(orbitRadius = 2.8f)
    }
    val chipColors = AssistChipDefaults.assistChipColors(
        containerColor = colors.elevated,
        labelColor = colors.textPrimary,
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface),
        ) {
            SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                cameraManipulator = cameraManipulator,
                isOpaque = false,
                autoCenterContent = true,
                // Explicit orbit framing is used instead of autoFit: autoFit is disabled while a
                // camera manipulator is active, so leaving it on gives a false sense of framing.
                autoFitContent = false,
            ) {
                if (loadState is ModelLoadState.Ready) {
                    ModelNode(
                        modelInstance = loadState.instance,
                        autoAnimate = true,
                        animationLoop = true,
                        animationSpeed = speed,
                        scaleToUnits = 1.9f,
                    )
                }
            }

            when (loadState) {
                is ModelLoadState.Loading -> {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(16.dp),
                        color = colors.emberOrange,
                    )
                }

                is ModelLoadState.Failed -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.form_viewer_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.formErrorCrimson,
                        )
                        Button(
                            onClick = { retry++ },
                            colors = ButtonDefaults.buttonColors(containerColor = colors.crimsonPrimary),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.form_viewer_retry))
                        }
                    }
                }

                is ModelLoadState.Ready -> Unit
            }

            val cachedSource = source.startsWith("file:")
            val sourceLabel = if (cachedSource) {
                stringResource(
                    R.string.form_viewer_cached,
                    source.substringAfterLast('/'),
                )
            } else {
                stringResource(
                    R.string.form_viewer_source_bundled,
                    ExerciseFormAssetResolver.slugFor(exercise.id, exercise.kinematicProfileType),
                )
            }
            Text(
                text = sourceLabel,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .background(colors.surface.copy(alpha = 0.78f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssistChip(
                onClick = { speed = if (speed == 1f) 0.5f else 1f },
                label = {
                    Text(
                        if (speed == 1f) {
                            stringResource(R.string.form_viewer_speed_normal)
                        } else {
                            stringResource(R.string.form_viewer_speed_slow)
                        },
                    )
                },
                colors = chipColors,
                modifier = Modifier.heightIn(min = 48.dp),
            )
            AssistChip(
                onClick = { highlightTarget = !highlightTarget },
                label = {
                    Text(
                        if (highlightTarget) {
                            stringResource(R.string.form_viewer_highlight_on, exercise.primaryMuscle)
                        } else {
                            stringResource(R.string.form_viewer_highlight_off)
                        },
                    )
                },
                colors = chipColors,
                modifier = Modifier.heightIn(min = 48.dp),
            )
            AssistChip(
                onClick = {
                    speed = 1f
                    highlightTarget = true
                    cameraReset++
                    retry++
                },
                label = { Text(stringResource(R.string.form_viewer_reset)) },
                colors = chipColors,
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}
