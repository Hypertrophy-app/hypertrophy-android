package app.hypertrophy.feature.workout.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hypertrophy.core.data.catalog.ExerciseCatalog
import app.hypertrophy.core.data.local.ExerciseEntity
import app.hypertrophy.core.data.local.ReminderSettingsEntity
import app.hypertrophy.core.data.local.ScheduledWorkoutEntity
import app.hypertrophy.core.data.local.WorkoutTemplateEntity
import app.hypertrophy.core.data.plan.TempoTarget
import app.hypertrophy.core.data.plan.WorkoutPlanCodec
import app.hypertrophy.core.designsystem.component.PhoenixIgnitionButton
import app.hypertrophy.core.designsystem.component.PhoenixLayout
import app.hypertrophy.core.designsystem.component.PhoenixScreenHeader
import app.hypertrophy.core.designsystem.component.PhoenixSharedKeys
import app.hypertrophy.core.designsystem.component.sharedFireElement
import app.hypertrophy.core.designsystem.theme.LocalPhoenixColors
import app.hypertrophy.core.designsystem.theme.PhoenixMonoTextStyle
import app.hypertrophy.feature.workout.R
import app.hypertrophy.feature.workout.BuilderExercise
import app.hypertrophy.feature.workout.CalendarViewMode
import app.hypertrophy.feature.workout.ScheduleActionKind
import app.hypertrophy.feature.workout.ScheduleConflict
import app.hypertrophy.feature.workout.ScheduleNotice
import app.hypertrophy.feature.workout.WorkoutBuilderViewModel
import app.hypertrophy.feature.workout.engine.RankedSubstitution
import app.hypertrophy.feature.workout.engine.RescheduleReason
import app.hypertrophy.feature.workout.engine.RescheduleSuggestion
import app.hypertrophy.feature.workout.engine.SubstitutionReason
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay

@Composable
fun WorkoutBuilderRoute(
    onStartWorkout: (String) -> Unit,
    viewModel: WorkoutBuilderViewModel = hiltViewModel(),
) {
    val exercises by viewModel.exercises.collectAsStateWithLifecycle()
    val builder by viewModel.builder.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val schedule by viewModel.schedule.collectAsStateWithLifecycle()
    val reminderSettings by viewModel.reminderSettings.collectAsStateWithLifecycle()
    val calendarMode by viewModel.calendarMode.collectAsStateWithLifecycle()
    val suggestion by viewModel.banner.collectAsStateWithLifecycle()
    val selected by viewModel.selectedExercise.collectAsStateWithLifecycle()
    val draftTitle by viewModel.draftTitle.collectAsStateWithLifecycle()
    val editingTemplateId by viewModel.editingTemplateId.collectAsStateWithLifecycle()
    val startWorkoutId by viewModel.startWorkoutId.collectAsStateWithLifecycle()
    val conflict by viewModel.scheduleConflict.collectAsStateWithLifecycle()
    val notice by viewModel.scheduleNotice.collectAsStateWithLifecycle()
    val substitutionTarget by viewModel.substitutionTarget.collectAsStateWithLifecycle()
    val substitutions by viewModel.substitutionOptions.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val muscleFilter by viewModel.muscleFilter.collectAsStateWithLifecycle()
    val equipmentFilter by viewModel.equipmentFilter.collectAsStateWithLifecycle()
    val isSavingTemplate by viewModel.isSavingTemplate.collectAsStateWithLifecycle()
    val isResolvingConflict by viewModel.isResolvingConflict.collectAsStateWithLifecycle()
    val copySuffix = stringResource(R.string.planner_copy_suffix)
    var showRescheduleDays by remember { mutableStateOf(false) }

    val context = LocalContext.current
    var notificationsGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    var requestedNotifications by rememberSaveable { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsGranted = granted || hasNotificationPermission(context)
    }

    LaunchedEffect(reminderSettings?.enabled, notificationsGranted) {
        if (reminderSettings?.enabled == true && !notificationsGranted && !requestedNotifications &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            requestedNotifications = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(startWorkoutId) {
        val workoutId = startWorkoutId ?: return@LaunchedEffect
        viewModel.consumeStartWorkout()
        onStartWorkout(workoutId)
    }

    var today by remember { mutableStateOf(LocalDate.now()) }

    // Keep "today" correct when the planner stays open across midnight.
    LaunchedEffect(Unit) {
        while (true) {
            val now = LocalDate.now()
            val nextMidnight = now.plusDays(1)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            delay((nextMidnight - System.currentTimeMillis()).coerceAtLeast(1_000L))
            today = LocalDate.now()
        }
    }

    WorkoutBuilderScreen(
        exercises = exercises,
        builder = builder,
        templates = templates,
        schedule = schedule,
        reminderSettings = reminderSettings,
        calendarMode = calendarMode,
        draftTitle = draftTitle,
        isEditingTemplate = editingTemplateId != null,
        suggestion = suggestion,
        notice = notice,
        today = today,
        onCalendarModeChange = viewModel::setCalendarMode,
        onReminderEnabledChange = viewModel::setReminderEnabled,
        onReminderLeadMinutesChange = viewModel::setReminderLeadMinutes,
        onReminderTimeChange = viewModel::setReminderTime,
        onIncludeRestDaysChange = viewModel::setIncludeRestDays,
        onDismissNotice = viewModel::consumeScheduleNotice,
        onAcceptSuggestion = viewModel::acceptSuggestion,
        onDismissSuggestion = viewModel::dismissSuggestion,
        onRescheduleSuggestion = { showRescheduleDays = true },
        onQueryChange = viewModel::setQuery,
        onMuscleFilter = viewModel::setMuscle,
        onEquipmentFilter = viewModel::setEquipment,
        onExerciseClick = viewModel::selectExercise,
        onAddExercise = viewModel::addExercise,
        onRemoveExercise = viewModel::removeExercise,
        onSetsChange = viewModel::updateSets,
        onRepsChange = viewModel::updateReps,
        onWeightChange = viewModel::updateWeight,
        onRestChange = viewModel::updateRest,
        onTempoChange = viewModel::updateTempo,
        onMoveExercise = viewModel::reorderExercise,
        onRequestSubstitutions = viewModel::requestSubstitutions,
        onTitleChange = viewModel::setDraftTitle,
        onNewDraft = viewModel::newDraft,
        onSaveTemplate = viewModel::saveTemplate,
        onStartNow = viewModel::startBuilderToday,
        onLoadTemplate = viewModel::loadTemplate,
        onStartTemplate = viewModel::startTemplateToday,
        onDuplicateTemplate = { id -> viewModel.duplicateTemplate(id, copySuffix) },
        onDeleteTemplate = viewModel::deleteTemplate,
        onScheduleDay = viewModel::requestSchedule,
        onRemoveScheduled = viewModel::removeScheduled,
        searchQuery = searchQuery,
        muscleFilter = muscleFilter,
        equipmentFilter = equipmentFilter,
        isSavingTemplate = isSavingTemplate,
        isResolvingConflict = isResolvingConflict,
    )

    if (conflict != null) {
        ScheduleConflictDialog(
            conflict = conflict!!,
            isResolving = isResolvingConflict,
            onAddAlongside = { viewModel.resolveScheduleConflict(replace = false) },
            onReplace = { viewModel.resolveScheduleConflict(replace = true) },
            onCancel = viewModel::cancelScheduleConflict,
        )
    }

    if (substitutionTarget != null) {
        SubstitutionDialog(
            exerciseName = substitutionTarget!!.name,
            options = substitutions,
            onPick = { viewModel.applySubstitution(substitutionTarget!!.id, it) },
            onDismiss = viewModel::clearSubstitutions,
        )
    }

    if (showRescheduleDays && suggestion != null) {
        RescheduleDayDialog(
            schedule = schedule,
            today = today,
            onPick = { day ->
                showRescheduleDays = false
                viewModel.rescheduleSuggestionTo(day)
            },
            onDismiss = { showRescheduleDays = false },
        )
    }

    selected?.let { exercise ->
        ExerciseDetailSheet(
            exercise = exercise,
            onDismiss = viewModel::clearSelection,
        )
    }
}

@Composable
fun WorkoutBuilderScreen(
    exercises: List<ExerciseEntity>,
    builder: List<BuilderExercise>,
    templates: List<WorkoutTemplateEntity>,
    schedule: List<ScheduledWorkoutEntity>,
    reminderSettings: ReminderSettingsEntity?,
    calendarMode: CalendarViewMode,
    draftTitle: String,
    isEditingTemplate: Boolean,
    suggestion: RescheduleSuggestion?,
    notice: ScheduleNotice?,
    today: LocalDate,
    onCalendarModeChange: (CalendarViewMode) -> Unit,
    onReminderEnabledChange: (Boolean) -> Unit,
    onReminderLeadMinutesChange: (Int) -> Unit,
    onReminderTimeChange: (Int, Int) -> Unit,
    onIncludeRestDaysChange: (Boolean) -> Unit,
    onDismissNotice: () -> Unit,
    onAcceptSuggestion: () -> Unit,
    onDismissSuggestion: () -> Unit,
    onRescheduleSuggestion: () -> Unit,
    onQueryChange: (String) -> Unit,
    onMuscleFilter: (String?) -> Unit,
    onEquipmentFilter: (String?) -> Unit,
    onExerciseClick: (ExerciseEntity) -> Unit,
    onAddExercise: (ExerciseEntity) -> Unit,
    onRemoveExercise: (String) -> Unit,
    onSetsChange: (String, Int) -> Unit,
    onRepsChange: (String, Int) -> Unit,
    onWeightChange: (String, Double) -> Unit,
    onRestChange: (String, Int) -> Unit,
    onTempoChange: (String, TempoTarget) -> Unit,
    onMoveExercise: (String, Int) -> Unit,
    onRequestSubstitutions: (ExerciseEntity) -> Unit,
    onTitleChange: (String) -> Unit,
    onNewDraft: () -> Unit,
    onSaveTemplate: () -> Unit,
    onStartNow: () -> Unit,
    onLoadTemplate: (String) -> Unit,
    onStartTemplate: (String) -> Unit,
    onDuplicateTemplate: (String) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onScheduleDay: (Long, ScheduleActionKind, String?) -> Unit,
    onRemoveScheduled: (String) -> Unit,
    searchQuery: String,
    muscleFilter: String?,
    equipmentFilter: String?,
    modifier: Modifier = Modifier,
    isSavingTemplate: Boolean = false,
    isResolvingConflict: Boolean = false,
) {
    val colors = LocalPhoenixColors.current
    val search = searchQuery
    val activeMuscle = muscleFilter
    val activeEquipment = equipmentFilter
    var selectedDay by remember { mutableStateOf(today.toEpochDay()) }
    var monthAnchor by remember { mutableStateOf(today.withDayOfMonth(1)) }
    var lastToday by remember { mutableStateOf(today) }
    var pendingTarget by remember { mutableStateOf<Pair<ScheduleActionKind, String>?>(null) }

    // Roll the default day and weekly strip forward, but never discard a day
    // the user picked manually.
    LaunchedEffect(today) {
        if (today != lastToday) {
            if (selectedDay == lastToday.toEpochDay()) {
                selectedDay = today.toEpochDay()
            }
            if (monthAnchor == lastToday.withDayOfMonth(1)) {
                monthAnchor = today.withDayOfMonth(1)
            }
            lastToday = today
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .imePadding()
            .padding(horizontal = PhoenixLayout.ScreenHorizontal),
        verticalArrangement = Arrangement.spacedBy(PhoenixLayout.SectionGap),
        contentPadding = PaddingValues(top = PhoenixLayout.ScreenTop, bottom = 28.dp),
    ) {
        item {
            PhoenixScreenHeader(
                title = "Workouts",
                subtitle = "Plan the week, then build the session.",
            )
        }

        if (notice != null) {
            item {
                NoticeBanner(notice = notice, onDismiss = onDismissNotice)
            }
        }
        if (suggestion != null) {
            item {
                RescheduleBanner(
                    suggestion = suggestion,
                    onAccept = onAcceptSuggestion,
                    onDismiss = onDismissSuggestion,
                    onReschedule = onRescheduleSuggestion,
                )
            }
        }

        item {
            CalendarSection(
                schedule = schedule,
                selectedDay = selectedDay,
                pendingTarget = pendingTarget,
                mode = calendarMode,
                monthAnchor = monthAnchor,
                today = today,
                onModeChange = onCalendarModeChange,
                onMonthChange = { monthAnchor = it },
                onDayClick = { day ->
                    val pending = pendingTarget
                    if (pending != null) {
                        onScheduleDay(day, pending.first, pending.second)
                        pendingTarget = null
                    } else {
                        selectedDay = day
                        monthAnchor = LocalDate.ofEpochDay(day).withDayOfMonth(1)
                    }
                },
            )
        }

        item {
            ReminderSettingsCard(
                settings = reminderSettings,
                onEnabledChange = onReminderEnabledChange,
                onLeadMinutesChange = onReminderLeadMinutesChange,
                onTimeChange = onReminderTimeChange,
                onIncludeRestDaysChange = onIncludeRestDaysChange,
            )
        }

        item {
            SelectedDayPanel(
                dayEpoch = selectedDay,
                schedule = schedule,
                pendingTarget = pendingTarget,
                onPlanDraft = { onScheduleDay(selectedDay, ScheduleActionKind.PLAN_DRAFT, null) },
                onMarkRest = { onScheduleDay(selectedDay, ScheduleActionKind.REST_DAY, null) },
                onMove = { id -> pendingTarget = ScheduleActionKind.MOVE to id },
                onCopy = { id -> pendingTarget = ScheduleActionKind.COPY to id },
                onRemove = onRemoveScheduled,
                onCancelTarget = { pendingTarget = null },
            )
        }

        if (templates.isNotEmpty()) {
            item {
                TemplatesSection(
                    templates = templates,
                    onLoad = onLoadTemplate,
                    onStart = onStartTemplate,
                    onDuplicate = onDuplicateTemplate,
                    onDelete = onDeleteTemplate,
                )
            }
        }

        item {
            BuilderSection(
                builder = builder,
                draftTitle = draftTitle,
                isEditingTemplate = isEditingTemplate,
                onTitleChange = onTitleChange,
                onNewDraft = onNewDraft,
                onSaveTemplate = onSaveTemplate,
                onStartNow = onStartNow,
                onRemoveExercise = onRemoveExercise,
                onSetsChange = onSetsChange,
                onRepsChange = onRepsChange,
                onWeightChange = onWeightChange,
                onRestChange = onRestChange,
                onTempoChange = onTempoChange,
                onMoveExercise = onMoveExercise,
                onSubstitute = onRequestSubstitutions,
                isSavingTemplate = isSavingTemplate,
            )
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { onQueryChange(it) },
                label = { Text(stringResource(R.string.planner_search_exercises)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    AssistChip(
                        onClick = { onMuscleFilter(null) },
                        label = { Text(stringResource(R.string.planner_all_muscles)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
                items(ExerciseCatalog.muscleGroups) { muscle ->
                    AssistChip(
                        onClick = {
                            onMuscleFilter(if (activeMuscle == muscle) null else muscle)
                        },
                        label = { Text(muscle.replace('_', ' ')) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    AssistChip(
                        onClick = { onEquipmentFilter(null) },
                        label = { Text(stringResource(R.string.planner_any_equipment)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
                items(ExerciseCatalog.equipmentTypes) { equipment ->
                    AssistChip(
                        onClick = {
                            onEquipmentFilter(if (activeEquipment == equipment) null else equipment)
                        },
                        label = { Text(equipment) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }

        items(exercises, key = { it.id }) { exercise ->
            ExerciseRow(
                exercise = exercise,
                onClick = { onExerciseClick(exercise) },
                onAdd = { onAddExercise(exercise) },
            )
        }
    }
}

@Composable
private fun NoticeBanner(notice: ScheduleNotice, onDismiss: () -> Unit) {
    val colors = LocalPhoenixColors.current
    val message = when (notice) {
        ScheduleNotice.COMPLETED_DAY_IMMUTABLE -> stringResource(R.string.planner_notice_completed)
        ScheduleNotice.EMPTY_DRAFT -> stringResource(R.string.planner_notice_empty)
        ScheduleNotice.PAST_DAY -> stringResource(R.string.planner_notice_past_day)
        ScheduleNotice.SCHEDULED -> stringResource(R.string.planner_notice_scheduled)
        ScheduleNotice.NOT_FOUND -> stringResource(R.string.planner_notice_not_found)
    }
    Card(colors = CardDefaults.cardColors(containerColor = colors.elevated)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                color = colors.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(modifier = Modifier.weight(1f))
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.planner_dismiss_notice), color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun RescheduleBanner(
    suggestion: RescheduleSuggestion,
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
    onReschedule: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val reason = when (suggestion.reason) {
        RescheduleReason.NEXT_OPEN_DAY -> stringResource(R.string.planner_suggestion_reason_next)
        RescheduleReason.REST_DAY_AVOIDED -> stringResource(R.string.planner_suggestion_reason_rest)
        RescheduleReason.MUSCLE_RECOVERY -> stringResource(R.string.planner_suggestion_reason_recovery)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = colors.elevated),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.planner_suggestion_count, suggestion.overdueIds.size),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
            Text(reason, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            Text(
                text = stringResource(
                    R.string.planner_suggestion_target,
                    LocalDate.ofEpochDay(suggestion.targetDayEpoch).toString(),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textFlare,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onAccept, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.planner_accept), color = colors.textEmber)
                }
                TextButton(onClick = onReschedule, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.planner_reschedule), color = colors.textFlare)
                }
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.planner_dismiss), color = colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun RescheduleDayDialog(
    schedule: List<ScheduledWorkoutEntity>,
    today: LocalDate,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val byDay = remember(schedule) { schedule.groupBy { it.scheduledDay } }
    val days = remember(today) {
        (0L..13L).map { today.plusDays(it) }
            .filterNot { day ->
                val entries = byDay[day.toEpochDay()].orEmpty()
                entries.any { it.isCompleted || it.isRestDay }
            }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.planner_reschedule_title)) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                items(days, key = { it.toEpochDay() }) { day ->
                    TextButton(
                        onClick = { onPick(day.toEpochDay()) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(day.toString(), color = colors.textPrimary)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.planner_cancel))
            }
        },
    )
}

@Composable
private fun CalendarSection(
    schedule: List<ScheduledWorkoutEntity>,
    selectedDay: Long,
    pendingTarget: Pair<ScheduleActionKind, String>?,
    mode: CalendarViewMode,
    monthAnchor: LocalDate,
    today: LocalDate,
    onModeChange: (CalendarViewMode) -> Unit,
    onMonthChange: (LocalDate) -> Unit,
    onDayClick: (Long) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.planner_calendar_mode),
                style = MaterialTheme.typography.labelMedium,
                color = LocalPhoenixColors.current.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CalendarViewMode.entries.forEach { value ->
                    FilterChip(
                        selected = mode == value,
                        onClick = { onModeChange(value) },
                        label = { Text(calendarModeLabel(value)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
        when (mode) {
            CalendarViewMode.WEEK -> WeeklyStrip(
                schedule = schedule,
                selectedDay = selectedDay,
                pendingTarget = pendingTarget,
                today = today,
                onDayClick = onDayClick,
            )
            CalendarViewMode.MONTH -> MonthGrid(
                schedule = schedule,
                selectedDay = selectedDay,
                monthAnchor = monthAnchor,
                onMonthChange = onMonthChange,
                onDayClick = onDayClick,
            )
            CalendarViewMode.AGENDA -> AgendaList(
                schedule = schedule,
                selectedDay = selectedDay,
                onDayClick = onDayClick,
            )
        }
    }
}

@Composable
private fun calendarModeLabel(mode: CalendarViewMode): String = when (mode) {
    CalendarViewMode.WEEK -> stringResource(R.string.planner_calendar_week)
    CalendarViewMode.MONTH -> stringResource(R.string.planner_calendar_month)
    CalendarViewMode.AGENDA -> stringResource(R.string.planner_calendar_agenda)
}

@Composable
private fun MonthGrid(
    schedule: List<ScheduledWorkoutEntity>,
    selectedDay: Long,
    monthAnchor: LocalDate,
    onMonthChange: (LocalDate) -> Unit,
    onDayClick: (Long) -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val previousMonthDescription = stringResource(R.string.planner_previous_month)
    val nextMonthDescription = stringResource(R.string.planner_next_month)
    val first = monthAnchor.withDayOfMonth(1)
    val gridStart = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val days = remember(first) { (0..41).map { gridStart.plusDays(it.toLong()) } }
    val byDay = remember(schedule) { schedule.groupBy { it.scheduledDay } }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { onMonthChange(first.minusMonths(1)) },
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = previousMonthDescription },
            ) {
                Icon(Icons.Filled.KeyboardArrowLeft, contentDescription = null)
            }
            Text(
                text = first.toString().substring(0, 7),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textEmber,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = { onMonthChange(first.plusMonths(1)) },
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = nextMonthDescription },
            ) {
                Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null)
            }
        }
        days.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    val entries = byDay[day.toEpochDay()].orEmpty()
                    val description = stringResource(R.string.planner_select_day, day.toString())
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                day.toEpochDay() == selectedDay -> colors.elevated
                                entries.any { it.isCompleted } -> colors.flare.copy(alpha = 0.18f)
                                else -> colors.surface
                            },
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable(onClick = { onDayClick(day.toEpochDay()) }, onClickLabel = description)
                            .semantics { contentDescription = description },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = day.dayOfMonth.toString(),
                                style = PhoenixMonoTextStyle.copy(fontSize = 13.sp, lineHeight = 15.sp),
                                color = if (day.month == first.month) colors.textPrimary else colors.textSecondary,
                            )
                            if (entries.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(colors.ember, RoundedCornerShape(50)),
                                )
                            }
                        }
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.planner_month_hint),
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun AgendaList(
    schedule: List<ScheduledWorkoutEntity>,
    selectedDay: Long,
    onDayClick: (Long) -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val entries = remember(schedule) { schedule.sortedBy { it.scheduledDay } }
    if (entries.isEmpty()) {
        Text(
            text = stringResource(R.string.planner_agenda_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        entries.forEach { entry ->
            val day = LocalDate.ofEpochDay(entry.scheduledDay)
            val suffix = when {
                entry.isRestDay -> stringResource(R.string.planner_agenda_rest)
                entry.isCompleted -> stringResource(R.string.planner_agenda_done)
                else -> ""
            }
            val title = if (suffix.isEmpty()) entry.title else "${entry.title} - $suffix"
            val description = stringResource(R.string.planner_select_day, day.toString())
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (entry.scheduledDay == selectedDay) colors.elevated else colors.surface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = { onDayClick(entry.scheduledDay) }, onClickLabel = description)
                    .semantics { contentDescription = description },
            ) {
                Text(
                    text = stringResource(R.string.planner_agenda_row, day.toString(), title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun ReminderSettingsCard(
    settings: ReminderSettingsEntity?,
    onEnabledChange: (Boolean) -> Unit,
    onLeadMinutesChange: (Int) -> Unit,
    onTimeChange: (Int, Int) -> Unit,
    onIncludeRestDaysChange: (Boolean) -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val enabled = settings?.enabled ?: true
    val leadMinutes = settings?.leadMinutes ?: 30
    val hour = settings?.reminderHour ?: 8
    val minute = settings?.reminderMinute ?: 0
    val includeRestDays = settings?.includeRestDays ?: false

    Card(colors = CardDefaults.cardColors(containerColor = colors.surface)) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.planner_reminder_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textEmber,
            )
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.planner_reminder_enable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = enabled, onCheckedChange = onEnabledChange)
            }
            ReminderStepper(
                label = stringResource(R.string.planner_reminder_lead, leadMinutes),
                decreaseDescription = stringResource(R.string.planner_reminder_lead_minus),
                increaseDescription = stringResource(R.string.planner_reminder_lead_plus),
                onDecrease = { onLeadMinutesChange(leadMinutes - 5) },
                onIncrease = { onLeadMinutesChange(leadMinutes + 5) },
            )
            ReminderStepper(
                label = stringResource(R.string.planner_reminder_hour, hour),
                decreaseDescription = stringResource(R.string.planner_reminder_hour_minus),
                increaseDescription = stringResource(R.string.planner_reminder_hour_plus),
                onDecrease = { onTimeChange(hour - 1, minute) },
                onIncrease = { onTimeChange(hour + 1, minute) },
            )
            ReminderStepper(
                label = stringResource(R.string.planner_reminder_minute, minute),
                decreaseDescription = stringResource(R.string.planner_reminder_minute_minus),
                increaseDescription = stringResource(R.string.planner_reminder_minute_plus),
                onDecrease = { onTimeChange(hour, minute - 5) },
                onIncrease = { onTimeChange(hour, minute + 5) },
            )
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.planner_reminder_rest_days),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = includeRestDays, onCheckedChange = onIncludeRestDaysChange)
            }
            Text(
                text = stringResource(R.string.planner_reminder_summary),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun ReminderStepper(
    label: String,
    decreaseDescription: String,
    increaseDescription: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onDecrease,
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = decreaseDescription },
        ) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onIncrease,
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = increaseDescription },
        ) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null)
        }
    }
}

@Composable
private fun WeeklyStrip(
    schedule: List<ScheduledWorkoutEntity>,
    selectedDay: Long,
    pendingTarget: Pair<ScheduleActionKind, String>?,
    today: LocalDate,
    onDayClick: (Long) -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val monday = remember(today) { today.minusDays((today.dayOfWeek.value - 1).toLong()) }
    val days = remember(monday) { (0L..6L).map { monday.plusDays(it) } }
    val byDay = remember(schedule) { schedule.groupBy { it.scheduledDay } }
    val hint = if (pendingTarget != null) {
        stringResource(R.string.planner_choose_target_day, pendingTarget.second)
    } else {
        stringResource(R.string.planner_week_hint)
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.planner_this_week),
            style = MaterialTheme.typography.titleSmall,
            color = colors.textEmber,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(days, key = { it.toEpochDay() }) { day ->
                val entries = byDay[day.toEpochDay()].orEmpty()
                val primary = entries.firstOrNull()
                val isToday = day == today
                val isRest = primary?.isRestDay == true
                val isDone = primary?.isCompleted == true
                val isSelected = day.toEpochDay() == selectedDay
                val label = if (isToday) {
                    stringResource(R.string.planner_today)
                } else {
                    day.dayOfWeek.name.take(3)
                }
                val description = if (pendingTarget != null) {
                    stringResource(R.string.planner_plan_day, day.toString())
                } else {
                    stringResource(R.string.planner_select_day, day.toString())
                }

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            isSelected -> colors.elevated
                            isDone -> colors.flare.copy(alpha = 0.18f)
                            isRest -> colors.elevated
                            else -> colors.surface
                        },
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .width(92.dp)
                        .height(108.dp)
                        .clickable(onClick = { onDayClick(day.toEpochDay()) }, onClickLabel = description)
                        .semantics { contentDescription = description },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isToday) colors.textFlare else colors.textSecondary,
                        )
                        Text(
                            text = day.dayOfMonth.toString(),
                            style = PhoenixMonoTextStyle.copy(fontSize = 18.sp, lineHeight = 20.sp),
                            color = colors.textPrimary,
                        )
                        Text(
                            text = when {
                                primary == null -> stringResource(R.string.planner_assign)
                                isRest -> stringResource(R.string.planner_rest)
                                else -> primary.title
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp, lineHeight = 15.sp),
                            color = if (isRest) colors.textFlare else colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                entries.size > 1 -> stringResource(R.string.planner_more_count, entries.size - 1)
                                isDone -> stringResource(R.string.planner_completed)
                                primary == null -> stringResource(R.string.planner_tap_to_plan)
                                else -> stringResource(R.string.planner_tap_to_replace)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isDone) colors.textFlare else colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Text(
            text = hint,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun SelectedDayPanel(
    dayEpoch: Long,
    schedule: List<ScheduledWorkoutEntity>,
    pendingTarget: Pair<ScheduleActionKind, String>?,
    onPlanDraft: () -> Unit,
    onMarkRest: () -> Unit,
    onMove: (String) -> Unit,
    onCopy: (String) -> Unit,
    onRemove: (String) -> Unit,
    onCancelTarget: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val entries = remember(dayEpoch, schedule) {
        schedule.filter { it.scheduledDay == dayEpoch }
    }
    Card(colors = CardDefaults.cardColors(containerColor = colors.surface)) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "${stringResource(R.string.planner_selected_day)}: ${LocalDate.ofEpochDay(dayEpoch)}",
                style = MaterialTheme.typography.titleSmall,
                color = colors.textEmber,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onPlanDraft,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.planner_plan_draft_here), color = colors.textPrimary)
                }
                OutlinedButton(
                    onClick = onMarkRest,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.planner_mark_rest_day), color = colors.textPrimary)
                }
            }
            if (entries.isEmpty()) {
                Text(
                    text = stringResource(R.string.planner_empty_day),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
            entries.forEach { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.title, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = when {
                                entry.isRestDay -> stringResource(R.string.planner_rest)
                                entry.isCompleted -> stringResource(R.string.planner_completed)
                                else -> WorkoutPlanCodec.decode(entry.exercisesJson).size.toString()
                            },
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (!entry.isCompleted) {
                        TextButton(onClick = { onMove(entry.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.planner_move), color = colors.textFlare)
                        }
                        TextButton(onClick = { onCopy(entry.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.planner_copy), color = colors.textEmber)
                        }
                        TextButton(onClick = { onRemove(entry.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.planner_remove), color = colors.heat)
                        }
                    }
                }
            }
            if (pendingTarget != null) {
                TextButton(onClick = onCancelTarget, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.planner_cancel_target), color = colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun ScheduleConflictDialog(
    conflict: ScheduleConflict,
    isResolving: Boolean,
    onAddAlongside: () -> Unit,
    onReplace: () -> Unit,
    onCancel: () -> Unit,
) {
    val message = stringResource(
        R.string.planner_conflict_message,
        LocalDate.ofEpochDay(conflict.dayEpoch).toString(),
        conflict.existingTitles.joinToString(),
    )
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.planner_conflict_title)) },
        text = { Text(message) },
        confirmButton = {
            TextButton(
                onClick = onAddAlongside,
                enabled = !isResolving,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.planner_add_alongside))
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = onReplace,
                    enabled = !isResolving,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.planner_replace_day))
                }
                TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.planner_cancel))
                }
            }
        },
    )
}

@Composable
private fun SubstitutionDialog(
    exerciseName: String,
    options: List<RankedSubstitution>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.planner_substitution_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.planner_substitution_message, exerciseName))
                options.forEach { option ->
                    TextButton(
                        onClick = { onPick(option.option.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Column {
                            Text("${option.option.name} (${option.option.equipment})")
                            Text(reasonLabel(option.reason), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.planner_cancel))
            }
        },
    )
}

@Composable
private fun reasonLabel(reason: SubstitutionReason): String = when (reason) {
    SubstitutionReason.SAME_MUSCLE_AND_KINEMATIC -> stringResource(R.string.planner_reason_same_muscle_kinematic)
    SubstitutionReason.SAME_MUSCLE -> stringResource(R.string.planner_reason_same_muscle)
    SubstitutionReason.SAME_KINEMATIC -> stringResource(R.string.planner_reason_same_kinematic)
    SubstitutionReason.SECONDARY_MUSCLE -> stringResource(R.string.planner_reason_secondary_muscle)
    SubstitutionReason.DIFFERENT_MOVEMENT -> stringResource(R.string.planner_reason_different_movement)
    SubstitutionReason.NONE -> stringResource(R.string.planner_reason_none)
}

@Composable
private fun TemplatesSection(
    templates: List<WorkoutTemplateEntity>,
    onLoad: (String) -> Unit,
    onStart: (String) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.planner_templates),
            style = MaterialTheme.typography.titleSmall,
            color = colors.textEmber,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(templates, key = { it.id }) { template ->
                val plan = remember(template.exercisesJson) {
                    WorkoutPlanCodec.decode(template.exercisesJson)
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    modifier = Modifier.width(250.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = template.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val setCount = plan.sumOf { it.sets }
                        Text(
                            text = pluralStringResource(
                                R.plurals.planner_exercise_count,
                                plan.size,
                                plan.size,
                            ) + " | " + pluralStringResource(
                                R.plurals.planner_set_count,
                                setCount,
                                setCount,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        // Four actions do not fit on one 250dp card row; split
                        // them so DELETE is not clipped off the card edge.
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { onLoad(template.id) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.planner_load), color = colors.textFlare)
                            }
                            TextButton(
                                onClick = { onStart(template.id) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.planner_start), color = colors.textEmber)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { onDuplicate(template.id) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.planner_duplicate), color = colors.textPrimary)
                            }
                            TextButton(
                                onClick = { onDelete(template.id) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.planner_delete), color = colors.heat)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BuilderSection(
    builder: List<BuilderExercise>,
    draftTitle: String,
    isEditingTemplate: Boolean,
    onTitleChange: (String) -> Unit,
    onNewDraft: () -> Unit,
    onSaveTemplate: () -> Unit,
    onStartNow: () -> Unit,
    onRemoveExercise: (String) -> Unit,
    onSetsChange: (String, Int) -> Unit,
    onRepsChange: (String, Int) -> Unit,
    onWeightChange: (String, Double) -> Unit,
    onRestChange: (String, Int) -> Unit,
    onTempoChange: (String, TempoTarget) -> Unit,
    onMoveExercise: (String, Int) -> Unit,
    onSubstitute: (ExerciseEntity) -> Unit,
    isSavingTemplate: Boolean,
) {
    val colors = LocalPhoenixColors.current
    Column(
        modifier = Modifier.sharedFireElement(PhoenixSharedKeys.PLAN_TO_WORKOUT),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(
                    if (isEditingTemplate) R.string.planner_editing_template else R.string.planner_draft_session,
                ),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textEmber,
                modifier = Modifier.weight(1f),
            )
            if (builder.isNotEmpty() || draftTitle.isNotBlank()) {
                TextButton(onClick = onNewDraft, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.planner_new), color = colors.textSecondary)
                }
            }
        }

        if (builder.isEmpty()) {
            Text(
                text = stringResource(R.string.planner_builder_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            return@Column
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(builder, key = { it.exercise.id }) { item ->
                BuilderCard(
                    item = item,
                    onRemove = { onRemoveExercise(item.exercise.id) },
                    onSets = { onSetsChange(item.exercise.id, it) },
                    onReps = { onRepsChange(item.exercise.id, it) },
                    onWeight = { onWeightChange(item.exercise.id, it) },
                    onRest = { onRestChange(item.exercise.id, it) },
                    onTempo = { onTempoChange(item.exercise.id, it) },
                    onMove = { onMoveExercise(item.exercise.id, it) },
                    onSubstitute = { onSubstitute(item.exercise) },
                )
            }
        }

        OutlinedTextField(
            value = draftTitle,
            onValueChange = onTitleChange,
            label = { Text(stringResource(R.string.planner_session_title)) },
            placeholder = { Text(stringResource(R.string.planner_default_title)) },
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onSaveTemplate,
                enabled = !isSavingTemplate,
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp),
            ) {
                Text(
                    text = stringResource(
                        if (isEditingTemplate) R.string.planner_update_template else R.string.planner_save_template,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                )
            }
            PhoenixIgnitionButton(
                text = stringResource(R.string.planner_start_now),
                onClick = onStartNow,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ExerciseRow(
    exercise: ExerciseEntity,
    onClick: () -> Unit,
    onAdd: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val description = stringResource(R.string.planner_view_details, exercise.name)
    Card(
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(onClick = onClick, onClickLabel = description)
            .semantics { contentDescription = description },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(exercise.name, color = colors.textPrimary, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${exercise.primaryMuscle.replace('_', ' ')} | ${exercise.equipment}",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            TextButton(onClick = onAdd, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.planner_add), color = colors.textEmber)
            }
        }
    }
}

@Composable
private fun BuilderCard(
    item: BuilderExercise,
    onRemove: () -> Unit,
    onSets: (Int) -> Unit,
    onReps: (Int) -> Unit,
    onWeight: (Double) -> Unit,
    onRest: (Int) -> Unit,
    onTempo: (TempoTarget) -> Unit,
    onMove: (Int) -> Unit,
    onSubstitute: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    var weightDraft by remember(item.exercise.id) {
        mutableStateOf(item.targetWeightKg.toString())
    }
    LaunchedEffect(item.targetWeightKg) {
        val parsed = weightDraft.toDoubleOrNull()
        if (parsed == null || kotlin.math.abs(parsed - item.targetWeightKg) > 0.001) {
            weightDraft = item.targetWeightKg.toString()
        }
    }
    val restLabel = stringResource(R.string.planner_rest_seconds)
    val tempoLabel = stringResource(R.string.planner_tempo)
    val upLabel = stringResource(R.string.planner_move_up)
    val downLabel = stringResource(R.string.planner_move_down)

    Card(
        colors = CardDefaults.cardColors(containerColor = colors.elevated),
        modifier = Modifier.width(230.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.exercise.name,
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { onMove(-1) },
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = upLabel },
                ) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = upLabel, tint = colors.textPrimary)
                }
                IconButton(
                    onClick = { onMove(1) },
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = downLabel },
                ) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = downLabel, tint = colors.textPrimary)
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            StepperRow(stringResource(R.string.planner_sets), item.sets, onSets)
            StepperRow(stringResource(R.string.planner_reps), item.reps, onReps)
            StepperRow(restLabel, item.restSeconds, onRest, 15)
            OutlinedTextField(
                value = weightDraft,
                onValueChange = {
                    weightDraft = it
                    it.toDoubleOrNull()?.let(onWeight)
                },
                label = { Text(stringResource(R.string.planner_target_kg)) },
                textStyle = PhoenixMonoTextStyle.copy(fontSize = 16.sp, lineHeight = 20.sp),
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                onClick = {
                    val presets = listOf(
                        TempoTarget(3, 1, 1),
                        TempoTarget(4, 0, 2),
                        TempoTarget(2, 0, 1),
                        TempoTarget(5, 2, 2),
                    )
                    val index = presets.indexOf(item.tempo)
                    onTempo(presets[(index + 1) % presets.size])
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    stringResource(R.string.planner_tempo_value, tempoLabel, item.tempo.label),
                    style = PhoenixMonoTextStyle.copy(fontSize = 14.sp, lineHeight = 18.sp),
                    color = colors.textFlare,
                )
            }
            TextButton(
                onClick = onSubstitute,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.planner_substitutes), color = colors.textEmber)
            }
            TextButton(
                onClick = onRemove,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.planner_remove), color = colors.heat)
            }
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: Int,
    onChange: (Int) -> Unit,
    step: Int = 1,
) {
    val colors = LocalPhoenixColors.current
    val decreaseLabel = stringResource(R.string.planner_decrease, label)
    val increaseLabel = stringResource(R.string.planner_increase, label)
    Row(
        modifier = Modifier.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = colors.textSecondary, style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.weight(1f))
        IconButton(
            onClick = { onChange(value - step) },
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = decreaseLabel },
        ) {
            Text(
                text = stringResource(R.string.planner_decrease_symbol),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        }
        Text(
            text = value.toString(),
            style = PhoenixMonoTextStyle.copy(fontSize = 16.sp, lineHeight = 20.sp),
            color = colors.textPrimary,
        )
        IconButton(
            onClick = { onChange(value + step) },
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = increaseLabel },
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = increaseLabel,
                tint = colors.textPrimary,
            )
        }
    }
}

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
