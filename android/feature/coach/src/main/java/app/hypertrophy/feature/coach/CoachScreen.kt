package app.hypertrophy.feature.coach

import android.content.Intent
import androidx.camera.core.CameraSelector
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.hypertrophy.core.data.plan.TempoTarget
import app.hypertrophy.core.data.squad.SquadLiveBus
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.BackHandler
import app.hypertrophy.core.designsystem.component.PhoenixIgnitionButton
import app.hypertrophy.core.designsystem.component.PhoenixSharedKeys
import app.hypertrophy.core.designsystem.component.ThermalProgressRing
import app.hypertrophy.core.designsystem.component.sharedFireElement
import app.hypertrophy.core.designsystem.theme.LocalPhoenixColors
import app.hypertrophy.core.designsystem.theme.PhoenixColors
import app.hypertrophy.core.designsystem.theme.PhoenixMonoTextStyle
import app.hypertrophy.core.kinematics.CameraAim
import app.hypertrophy.core.kinematics.ExerciseKind
import app.hypertrophy.core.kinematics.ExercisePattern
import app.hypertrophy.core.kinematics.FormCue
import app.hypertrophy.core.kinematics.PoseFrame
import app.hypertrophy.core.kinematics.RepPhase
import app.hypertrophy.core.vision.CameraPermissionGate
import app.hypertrophy.core.vision.CameraPosePreview
import app.hypertrophy.feature.coach.music.MusicController
import app.hypertrophy.feature.coach.music.MusicState
import app.hypertrophy.feature.coach.recap.SessionRecap
import kotlin.math.roundToInt

/**
 * Entry point for the live coach experience. It owns the stateful pieces
 * (Hilt view model, haptics, share intents) and delegates rendering to the
 * stateless [CoachScreen].
 */
@Composable
fun CoachRoute(
    workoutId: String? = null,
    onBack: () -> Unit,
    viewModel: CoachViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var announcedReps by remember { mutableStateOf(0) }

    // Route arguments are resolved once. The view model guards against a
    // second start so recomposition cannot reload or duplicate a plan.
    LaunchedEffect(workoutId) {
        viewModel.start(workoutId)
    }

    // A long haptic pulses at gym distance on every validated rep.
    LaunchedEffect(state.reps) {
        if (state.reps > announcedReps) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        announcedReps = state.reps
    }

    // Consecutive PR sets keep lastSetWasPr true, so a monotonic event id is
    // what makes every new record pulse instead of only the first one.
    var announcedPrEvent by remember { mutableStateOf(0L) }
    LaunchedEffect(state.prEventId) {
        if (state.prEventId > announcedPrEvent) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        announcedPrEvent = state.prEventId
    }

    CoachScreen(
        state = state,
        onPoseFrame = viewModel::onPoseFrame,
        onSelectExercise = viewModel::selectExercise,
        onSelectKind = viewModel::selectKind,
        onToggleAutoClassify = viewModel::toggleAutoClassify,
        onAdjustWeight = viewModel::adjustWeight,
        onAdjustTargetReps = viewModel::adjustTargetReps,
        onAdjustTargetRomPercent = viewModel::adjustTargetRomPercent,
        onAdjustTempoTarget = viewModel::adjustTempoTarget,
        onLogSet = viewModel::logSetManually,
        onEndSession = viewModel::endSession,
        onAddRestTime = { viewModel.addRestTime(15) },
        onSkipRest = viewModel::skipRest,
        onToggleMusic = viewModel::toggleMusic,
        onNextTrack = viewModel::nextTrack,
        onOpenMusicSettings = {
            runCatching { context.startActivity(MusicController.settingsIntent()) }
        },
        onShareRecap = {
            state.recap?.let { recap ->
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, recap.shareText)
                }
                context.startActivity(
                    Intent.createChooser(share, "Share with your squad"),
                )
            }
        },
        onFinishWorkout = onBack,
        onBack = onBack,
    )
}

/**
 * Gym-distance HUD over the live camera feed.
 *
 * The rep counter, tempo bars, and ROM gauge sit low on the screen so they
 * remain readable from a metre away while the skeleton overlay stays visible.
 * Rest and recap replace the HUD with focused full-screen surfaces.
 */
@Composable
fun CoachScreen(
    state: CoachUiState,
    onPoseFrame: (PoseFrame) -> Unit,
    onSelectExercise: (Int) -> Unit,
    onSelectKind: (ExerciseKind) -> Unit,
    onToggleAutoClassify: () -> Unit,
    onAdjustWeight: (Double) -> Unit,
    onAdjustTargetReps: (Int) -> Unit,
    onAdjustTargetRomPercent: (Int) -> Unit,
    onAdjustTempoTarget: (Int) -> Unit,
    onLogSet: () -> Unit,
    onEndSession: () -> Unit,
    onAddRestTime: () -> Unit,
    onSkipRest: () -> Unit,
    onToggleMusic: () -> Unit,
    onNextTrack: () -> Unit,
    onOpenMusicSettings: () -> Unit,
    onShareRecap: () -> Unit,
    onFinishWorkout: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPhoenixColors.current
    var cameraError by remember { mutableStateOf<String?>(null) }
    // Front camera is the default because it lets the athlete see their own
    // framing. The switch is available for floor work and side-on lifts.
    var lensFacing by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_FRONT) }
    // The camera and skeleton are the primary surface, so the HUD starts
    // compact. Athletes can expand the full controls when adjusting a set.
    var hudExpanded by rememberSaveable { mutableStateOf(false) }

    // Back dismisses the recap or rest overlay before leaving the session.
    BackHandler(enabled = state.recap != null || state.isResting) {
        when {
            state.recap != null -> onFinishWorkout()
            else -> onSkipRest()
        }
    }

    Box(modifier = modifier.fillMaxSize().background(colors.canvas)) {
        CameraPermissionGate(modifier = Modifier.fillMaxSize()) {
            CameraPosePreview(
                modifier = Modifier.fillMaxSize(),
                lensFacing = lensFacing,
                onPoseFrame = onPoseFrame,
                onCameraError = { message -> cameraError = message },
                violatingJoint = state.formCue?.jointIndex,
                formOptimal = state.formCue == null,
            )
        }

        // Legibility scrims above and below keep the camera visible in the
        // middle third of the screen without washing out the skeleton.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to colors.canvas.copy(alpha = 0.9f),
                            0.30f to colors.canvas.copy(alpha = 0f),
                            0.56f to colors.canvas.copy(alpha = 0f),
                            1f to colors.canvas.copy(alpha = 0.97f),
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            CoachTopBar(
                state = state,
                onBack = onBack,
                onEndSession = onEndSession,
            )
            if (state.exerciseCount > 1 && state.queue.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                ExerciseQueueStrip(
                    queue = state.queue,
                    onSelect = onSelectExercise,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            state.planNotice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textGold,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
            ExerciseKindChips(
                selected = state.kind,
                autoClassify = state.autoClassify,
                detectedKind = state.detectedKind,
                detectedPattern = state.detectedPattern,
                onSelect = onSelectKind,
                onToggleAutoClassify = onToggleAutoClassify,
            )
            Spacer(modifier = Modifier.height(10.dp))
            state.cameraAim?.let { aim ->
                if (!aim.isLocked) {
                    CameraAimBanner(aim = aim)
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
            cameraError?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.formErrorCrimson,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            state.formCue?.let { cue ->
                FormBanner(cue = cue)
                Spacer(modifier = Modifier.height(10.dp))
            }

            CoachHud(
                state = state,
                expanded = hudExpanded,
                onToggleExpanded = { hudExpanded = !hudExpanded },
                onAdjustWeight = onAdjustWeight,
                onAdjustTargetReps = onAdjustTargetReps,
                onAdjustTargetRomPercent = onAdjustTargetRomPercent,
                onAdjustTempoTarget = onAdjustTempoTarget,
                onLogSet = onLogSet,
                onEndSession = onEndSession,
                onToggleMusic = onToggleMusic,
                onNextTrack = onNextTrack,
                onOpenMusicSettings = onOpenMusicSettings,
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        CameraLensToggle(
            lensFacing = lensFacing,
            onToggle = {
                cameraError = null
                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                    CameraSelector.LENS_FACING_BACK
                } else {
                    CameraSelector.LENS_FACING_FRONT
                }
            },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
        )

        if (state.isResting) {
            RestOverlay(
                state = state,
                onAddRestTime = onAddRestTime,
                onSkipRest = onSkipRest,
                onAdjustWeight = onAdjustWeight,
                onAdjustTargetReps = onAdjustTargetReps,
            )
        }

        state.recap?.let { recap ->
            RecapOverlay(
                recap = recap,
                onShare = onShareRecap,
                onFinish = onFinishWorkout,
            )
        }
    }
}

@Composable
private fun CameraLensToggle(
    lensFacing: Int,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPhoenixColors.current
    val isFront = lensFacing == CameraSelector.LENS_FACING_FRONT
    val label = stringResource(
        if (isFront) R.string.coach_camera_switch_to_back else R.string.coach_camera_switch_to_front,
    )
    val lensName = stringResource(
        if (isFront) R.string.coach_camera_lens_front else R.string.coach_camera_lens_back,
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(colors.surface.copy(alpha = 0.88f))
                .border(1.dp, colors.solarGold.copy(alpha = 0.55f), CircleShape)
                .clickable(onClick = onToggle, onClickLabel = label)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.coach_camera_flip_short),
                style = PhoenixMonoTextStyle.copy(fontSize = 11.sp, lineHeight = 12.sp),
                color = colors.textGold,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = lensName.uppercase(),
            style = PhoenixMonoTextStyle.copy(fontSize = 9.sp, lineHeight = 10.sp),
            color = colors.textSecondary,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(colors.canvas.copy(alpha = 0.7f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun CoachTopBar(
    state: CoachUiState,
    onBack: () -> Unit,
    onEndSession: () -> Unit,
) {
    val colors = LocalPhoenixColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .sharedFireElement(PhoenixSharedKeys.PLAN_TO_WORKOUT),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Back",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textSecondary,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .wrapContentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onBack, onClickLabel = "Leave workout")
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = buildString {
                    append("EX ")
                    append(state.exerciseIndex + 1)
                    append('/')
                    append(state.exerciseCount)
                    append(" | SET ")
                    append((state.sets + 1).coerceAtMost(state.targetSets))
                    append('/')
                    append(state.targetSets)
                },
                style = PhoenixMonoTextStyle.copy(fontSize = 14.sp, lineHeight = 16.sp),
                color = colors.textGold,
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = "End session",
                style = MaterialTheme.typography.labelLarge,
                color = colors.formErrorCrimson,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .wrapContentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onEndSession, onClickLabel = "End workout and show recap")
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        if (state.workoutTitle.isNotBlank()) {
            Text(
                text = state.workoutTitle.uppercase(),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = state.exerciseName.uppercase(),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )
        Text(
            text = "${state.reps} of ${state.targetReps} target reps this set",
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** Thin planned-exercise selector; it never expands over the camera feed. */
@Composable
private fun ExerciseQueueStrip(
    queue: List<CoachQueueItem>,
    onSelect: (Int) -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        queue.forEachIndexed { index, item ->
            val complete = item.completedSets >= item.targetSets
            val background = when {
                item.isCurrent -> colors.crimsonPrimary
                complete -> colors.solarGold.copy(alpha = 0.22f)
                else -> colors.surface.copy(alpha = 0.86f)
            }
            val contentColor = when {
                item.isCurrent -> colors.onCrimson
                complete -> colors.solarGold
                else -> colors.textSecondary
            }
            Text(
                text = "${index + 1}. ${item.name} ${item.completedSets}/${item.targetSets}",
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .wrapContentSize()
                    .clip(RoundedCornerShape(50))
                    .background(background)
                    .border(
                        1.dp,
                        if (complete && !item.isCurrent) colors.solarGold.copy(alpha = 0.6f)
                        else colors.canvas.copy(alpha = 0f),
                        RoundedCornerShape(50),
                    )
                    .clickable(
                        onClick = { onSelect(index) },
                        onClickLabel = "Select exercise ${item.name}",
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ExerciseKindChips(
    selected: ExerciseKind,
    autoClassify: Boolean,
    detectedKind: ExerciseKind?,
    detectedPattern: ExercisePattern?,
    onSelect: (ExerciseKind) -> Unit,
    onToggleAutoClassify: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val kinds = listOf(
        ExerciseKind.SQUAT,
        ExerciseKind.HINGE,
        ExerciseKind.PUSH,
        ExerciseKind.PULL,
        ExerciseKind.CURL_RAISE,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        kinds.forEach { kind ->
            Chip(
                label = kindLabel(kind),
                selected = kind == selected,
                onClick = { onSelect(kind) },
            )
        }
        Chip(
            label = when {
                autoClassify && detectedPattern != null -> "Auto: ${patternLabel(detectedPattern)}"
                autoClassify && detectedKind != null -> "Auto: ${kindLabel(detectedKind)}"
                autoClassify -> "Auto-detect on"
                else -> "Auto-detect"
            },
            selected = autoClassify,
            onClick = onToggleAutoClassify,
            accent = colors.solarGold,
        )
    }
}

@Composable
private fun Chip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    accent: Color? = null,
) {
    val colors = LocalPhoenixColors.current
    val background = when {
        selected -> (accent ?: colors.crimsonPrimary).copy(alpha = 0.9f)
        else -> colors.surface.copy(alpha = 0.82f)
    }
    val contentColor = when {
        !selected -> colors.textSecondary
        accent == colors.solarGold -> colors.onGold
        else -> colors.onCrimson
    }

    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = contentColor,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .wrapContentSize()
            .clip(RoundedCornerShape(50))
            .background(background)
            .clickable(onClick = onClick, onClickLabel = label)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun CameraAimBanner(aim: CameraAim) {
    val colors = LocalPhoenixColors.current
    val progress by animateFloatAsState(
        targetValue = aim.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "camera-aim",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface.copy(alpha = 0.9f))
            .border(1.dp, colors.solarGold.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = aim.message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${aim.progressPercent}%",
                style = PhoenixMonoTextStyle.copy(fontSize = 14.sp, lineHeight = 16.sp),
                color = colors.textGold,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.elevated)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.solarGold),
            )
        }
    }
}

@Composable
private fun FormBanner(cue: FormCue) {
    val colors = LocalPhoenixColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.formErrorCrimson.copy(alpha = 0.18f))
            .border(1.dp, colors.formErrorCrimson.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(colors.formErrorCrimson),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = cue.message,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = colors.textPrimary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun CoachHud(
    state: CoachUiState,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onAdjustWeight: (Double) -> Unit,
    onAdjustTargetReps: (Int) -> Unit,
    onAdjustTargetRomPercent: (Int) -> Unit,
    onAdjustTempoTarget: (Int) -> Unit,
    onLogSet: () -> Unit,
    onEndSession: () -> Unit,
    onToggleMusic: () -> Unit,
    onNextTrack: () -> Unit,
    onOpenMusicSettings: () -> Unit,
) {
    val colors = LocalPhoenixColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.surface.copy(alpha = 0.95f))
            .animateContentSize(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onToggleExpanded, onClickLabel = "Toggle live controls")
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "LIVE CONTROLS",
                style = MaterialTheme.typography.titleSmall,
                color = colors.textSecondary,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = if (expanded) "HIDE" else "SHOW",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textGold,
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            ) {
                TempoBars(
                    phase = state.phase,
                    tempoLabel = state.tempoLabel,
                    target = state.tempoTarget,
                )
                Spacer(modifier = Modifier.height(14.dp))
                DepthGauge(
                    romPercent = state.romPercent,
                    angle = state.angle,
                    targetAngle = state.targetAngle,
                    targetRomPercent = state.targetRomPercent,
                )
                Spacer(modifier = Modifier.height(14.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.reps.toString().padStart(2, '0'),
                            style = PhoenixMonoTextStyle.copy(
                                fontSize = 84.sp,
                                lineHeight = 84.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "REPS THIS SET",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CompactStepper(
                            label = "WEIGHT",
                            value = "${formatWeight(state.weightKg)} kg",
                            onDecrease = { onAdjustWeight(-2.5) },
                            onIncrease = { onAdjustWeight(2.5) },
                        )
                        CompactStepper(
                            label = "TARGET",
                            value = "${state.targetReps} reps",
                            onDecrease = { onAdjustTargetReps(-1) },
                            onIncrease = { onAdjustTargetReps(1) },
                        )
                        CompactStepper(
                            label = "DEPTH TARGET",
                            value = "${state.targetRomPercent.roundToInt()}%",
                            onDecrease = { onAdjustTargetRomPercent(-1) },
                            onIncrease = { onAdjustTargetRomPercent(1) },
                        )
                        CompactStepper(
                            label = "TEMPO",
                            value = state.tempoTarget.label,
                            onDecrease = { onAdjustTempoTarget(-1) },
                            onIncrease = { onAdjustTempoTarget(1) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    PhoenixIgnitionButton(
                        text = "Log set",
                        onClick = onLogSet,
                        enabled = state.reps > 0 && !state.isResting,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    OutlinedButton(
                        onClick = onEndSession,
                        modifier = Modifier.height(56.dp),
                    ) {
                        Text(
                            text = "Finish",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                TeammateTicker()

                MusicChip(
                    music = state.music,
                    onToggle = onToggleMusic,
                    onNext = onNextTrack,
                    onOpenSettings = onOpenMusicSettings,
                )
            }
        }

        if (!expanded) {
            CompactCoachHud(state = state, onLogSet = onLogSet)
        }
    }
}

/** Collapsed HUD: reps, load, target and the primary set action stay visible. */
@Composable
private fun CompactCoachHud(
    state: CoachUiState,
    onLogSet: () -> Unit,
) {
    val colors = LocalPhoenixColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = state.reps.toString().padStart(2, '0'),
                    style = PhoenixMonoTextStyle.copy(
                        fontSize = 40.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = colors.textPrimary,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "REPS",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
            Text(
                text = "${formatWeight(state.weightKg)} kg x ${state.targetReps} target",
                style = PhoenixMonoTextStyle.copy(fontSize = 14.sp, lineHeight = 16.sp),
                color = colors.textSecondary,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        OutlinedButton(
            onClick = onLogSet,
            enabled = state.reps > 0 && !state.isResting,
        ) {
            Text(
                text = "Log set",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
            )
        }
    }
}

/**
 * Live teammate progress relayed from the squad room through [SquadLiveBus].
 * Entries expire after [SquadLiveBus.MAX_AGE_MILLIS] so a finished set never
 * lingers in the HUD.
 */
@Composable
private fun TeammateTicker() {
    val colors = LocalPhoenixColors.current
    val progress by SquadLiveBus.teammateProgress.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000L)
            now = System.currentTimeMillis()
        }
    }

    val fresh = progress.values
        .filter { now - it.at <= SquadLiveBus.MAX_AGE_MILLIS }
        .sortedByDescending { it.at }
    if (fresh.isEmpty()) return

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "SQUAD LIVE",
            style = MaterialTheme.typography.titleSmall,
            color = colors.textSecondary,
        )
        fresh.forEach { teammate ->
            Text(
                text = buildString {
                    append(teammate.userId)
                    append(" set ")
                    append(teammate.setIndex + 1)
                    append(" | ")
                    append(formatWeight(teammate.weightKg))
                    append(" kg x ")
                    append(teammate.reps)
                    if (teammate.isPr) append(" PR")
                },
                style = PhoenixMonoTextStyle.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = if (teammate.isPr) colors.textGold else colors.textPrimary,
            )
        }
    }
}

@Composable
private fun TempoBars(phase: RepPhase, tempoLabel: String, target: TempoTarget) {
    val colors = LocalPhoenixColors.current
    val active = when (phase) {
        RepPhase.ECCENTRIC -> 0
        RepPhase.BOTTOM_INFLECTION -> 1
        RepPhase.CONCENTRIC, RepPhase.REP_COMPLETE -> 2
        RepPhase.TOP_READY -> -1
    }
    val eccentricWeight = target.eccentricSec.coerceAtLeast(1).toFloat()
    val pauseWeight = target.pauseSec.coerceAtLeast(1).toFloat()
    val concentricWeight = target.concentricSec.coerceAtLeast(1).toFloat()

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "TEMPO TARGET ${target.label}",
                style = MaterialTheme.typography.titleSmall,
                color = colors.textSecondary,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = tempoLabel,
                style = PhoenixMonoTextStyle.copy(fontSize = 16.sp, lineHeight = 18.sp),
                color = colors.textGold,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TempoSegment(
                weight = eccentricWeight,
                active = active == 0,
                color = colors.crimsonPrimary,
            )
            TempoSegment(
                weight = pauseWeight,
                active = active == 1,
                color = colors.emberOrange,
            )
            TempoSegment(
                weight = concentricWeight,
                active = active == 2,
                color = colors.solarGold,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TempoLabel("ECC ${target.eccentricSec}s", eccentricWeight, active == 0, colors)
            TempoLabel("PAUSE ${target.pauseSec}s", pauseWeight, active == 1, colors)
            TempoLabel("CON ${target.concentricSec}s", concentricWeight, active == 2, colors)
        }
    }
}

@Composable
private fun RowScope.TempoSegment(weight: Float, active: Boolean, color: Color) {
    val alpha by animateFloatAsState(
        targetValue = if (active) 1f else 0.18f,
        animationSpec = tween(durationMillis = 160),
        label = "tempo-alpha",
    )
    Box(
        modifier = Modifier
            .weight(weight)
            .fillMaxHeight()
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = alpha)),
    )
}

@Composable
private fun RowScope.TempoLabel(
    text: String,
    weight: Float,
    active: Boolean,
    colors: PhoenixColors,
) {
    Text(
        text = text,
        style = PhoenixMonoTextStyle.copy(fontSize = 12.sp, lineHeight = 16.sp),
        color = if (active) colors.textPrimary else colors.textSecondary,
        modifier = Modifier.weight(weight),
    )
}

@Composable
private fun DepthGauge(
    romPercent: Float,
    angle: Float?,
    targetAngle: Float,
    targetRomPercent: Float,
) {
    val colors = LocalPhoenixColors.current
    val animatedRom by animateFloatAsState(
        targetValue = (romPercent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 160),
        label = "rom-gauge",
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "DEPTH",
                style = MaterialTheme.typography.titleSmall,
                color = colors.textSecondary,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "${romPercent.roundToInt()}%",
                style = PhoenixMonoTextStyle.copy(fontSize = 18.sp, lineHeight = 20.sp),
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "target ${targetRomPercent.roundToInt()}% / ${targetAngle.roundToInt()} deg",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.elevated),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedRom)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                colors.crimsonPrimary,
                                colors.emberOrange,
                                colors.solarGold,
                            ),
                        ),
                    ),
            )
        }
        angle?.let { live ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Live joint angle ${live.roundToInt()} deg",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun CompactStepper(
    label: String,
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    val colors = LocalPhoenixColors.current

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
            Text(
                text = value,
                style = PhoenixMonoTextStyle.copy(fontSize = 20.sp, lineHeight = 22.sp),
                color = colors.textPrimary,
            )
        }
        StepperButton(symbol = "-", label = "Decrease $label", onClick = onDecrease)
        StepperButton(symbol = "+", label = "Increase $label", onClick = onIncrease)
    }
}

@Composable
private fun StepperButton(symbol: String, label: String, onClick: () -> Unit) {
    val colors = LocalPhoenixColors.current

    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(colors.elevated)
            .clickable(onClick = onClick, onClickLabel = label),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            style = PhoenixMonoTextStyle.copy(fontSize = 20.sp, lineHeight = 20.sp),
            color = colors.textPrimary,
        )
    }
}

@Composable
private fun MusicChip(
    music: MusicState,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalPhoenixColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.elevated)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!music.available) {
            Text(
                text = "Connect music controls",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "ENABLE",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textGold,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .wrapContentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onOpenSettings, onClickLabel = "Enable music controls")
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        } else {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = music.title.ifBlank { "Now playing" },
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = music.artist.ifBlank { "Media session" },
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = if (music.isPlaying) "PAUSE" else "PLAY",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textGold,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .wrapContentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onToggle, onClickLabel = "Play or pause music")
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
            Text(
                text = "NEXT",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textSecondary,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .wrapContentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onNext, onClickLabel = "Next track")
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun RestOverlay(
    state: CoachUiState,
    onAddRestTime: () -> Unit,
    onSkipRest: () -> Unit,
    onAdjustWeight: (Double) -> Unit,
    onAdjustTargetReps: (Int) -> Unit,
) {
    val colors = LocalPhoenixColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas.copy(alpha = 0.98f))
            .pointerInput(Unit) { detectTapGestures { } }
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "REST",
            style = MaterialTheme.typography.titleSmall,
            color = colors.textEmber,
        )
        Text(
            text = state.restLabel.ifBlank { "Set ${state.sets + 1} up next" },
            style = MaterialTheme.typography.titleLarge,
            color = colors.textPrimary,
        )

        Spacer(modifier = Modifier.weight(1f))

        Box(
            modifier = Modifier.size(300.dp),
            contentAlignment = Alignment.Center,
        ) {
            ThermalProgressRing(
                progress = state.restProgress,
                modifier = Modifier.fillMaxSize(),
                strokeWidth = 14.dp,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = formatSeconds(state.restSecondsRemaining),
                    style = PhoenixMonoTextStyle.copy(
                        fontSize = 78.sp,
                        lineHeight = 82.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "SECONDS",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RestStepper(
                label = "WEIGHT",
                value = "${formatWeight(state.weightKg)} kg",
                onDecrease = { onAdjustWeight(-2.5) },
                onIncrease = { onAdjustWeight(2.5) },
                modifier = Modifier.weight(1f),
            )
            RestStepper(
                label = "TARGET",
                value = "${state.targetReps} reps",
                onDecrease = { onAdjustTargetReps(-1) },
                onIncrease = { onAdjustTargetReps(1) },
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = onAddRestTime,
                modifier = Modifier.height(56.dp),
            ) {
                Text(
                    text = "+15s",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            PhoenixIgnitionButton(
                text = "Skip rest",
                onClick = onSkipRest,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RestStepper(
    label: String,
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPhoenixColors.current

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
        )
        Text(
            text = value,
            style = PhoenixMonoTextStyle.copy(fontSize = 22.sp, lineHeight = 24.sp),
            color = colors.textPrimary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StepperButton(symbol = "-", label = "Decrease $label", onClick = onDecrease)
            StepperButton(symbol = "+", label = "Increase $label", onClick = onIncrease)
        }
    }
}

@Composable
private fun RecapOverlay(
    recap: SessionRecap,
    onShare: () -> Unit,
    onFinish: () -> Unit,
) {
    val colors = LocalPhoenixColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .pointerInput(Unit) { detectTapGestures { } }
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 24.dp),
    ) {
        Text(
            text = "SESSION RECAP",
            style = MaterialTheme.typography.titleSmall,
            color = colors.textEmber,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = recap.headline,
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )

        if (recap.newPr) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "NEW PERSONAL RECORD",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onGold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(colors.solarGold)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RecapStat(label = "FORM", value = "${recap.formScore}", modifier = Modifier.weight(1f))
            RecapStat(
                label = "ROM",
                value = "${recap.romPercent.roundToInt()}%",
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = recap.body,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textSecondary,
        )

        if (recap.insights.isNotEmpty()) {
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "COACH INSIGHTS",
                style = MaterialTheme.typography.titleSmall,
                color = colors.textEmber,
            )
            Spacer(modifier = Modifier.height(8.dp))
            recap.insights.forEach { insight ->
                Text(
                    text = "- $insight",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(vertical = 3.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))
        Text(
            text = "SQUAD SHARE PREVIEW",
            style = MaterialTheme.typography.titleSmall,
            color = colors.textSecondary,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = recap.shareText,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .padding(14.dp),
        )

        Spacer(modifier = Modifier.height(24.dp))
        PhoenixIgnitionButton(
            text = "Share to Squad",
            onClick = onShare,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onFinish,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text(
                text = "Finish workout",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
            )
        }
    }
}

@Composable
private fun RecapStat(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalPhoenixColors.current

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .padding(16.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
        )
        Text(
            text = value,
            style = PhoenixMonoTextStyle.copy(fontSize = 32.sp, lineHeight = 34.sp),
            color = colors.textGold,
        )
    }
}

private fun patternLabel(pattern: ExercisePattern): String = when (pattern) {
    ExercisePattern.BACK_SQUAT -> "Back Squat"
    ExercisePattern.ROMANIAN_DEADLIFT -> "Romanian Deadlift"
    ExercisePattern.BENCH_PRESS -> "Bench Press"
    ExercisePattern.OVERHEAD_PRESS -> "Overhead Press"
    ExercisePattern.PULL_UP -> "Pull-Up"
    ExercisePattern.BARBELL_ROW -> "Barbell Row"
    ExercisePattern.BICEP_CURL -> "Bicep Curl"
    ExercisePattern.LATERAL_RAISE -> "Lateral Raise"
    ExercisePattern.UNKNOWN -> "Auto"
}

private fun kindLabel(kind: ExerciseKind): String = when (kind) {
    ExerciseKind.SQUAT -> "Squat"
    ExerciseKind.HINGE -> "Hinge"
    ExerciseKind.PUSH -> "Push"
    ExerciseKind.PULL -> "Pull"
    ExerciseKind.CURL_RAISE -> "Curl"
    ExerciseKind.UNKNOWN -> "Auto"
}

private fun formatWeight(value: Double): String =
    if (value == value.toLong().toDouble()) {
        value.toLong().toString()
    } else {
        String.format(java.util.Locale.US, "%.1f", value)
    }

private fun formatSeconds(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val minutes = safe / 60
    val remainder = safe % 60
    return if (minutes > 0) {
        "$minutes:${remainder.toString().padStart(2, '0')}"
    } else {
        safe.toString()
    }
}
