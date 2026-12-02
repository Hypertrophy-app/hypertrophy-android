package app.hypertrophy.feature.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.hypertrophy.core.data.assets.ExerciseModelCache
import app.hypertrophy.core.data.catalog.ExerciseCatalog
import app.hypertrophy.core.data.local.ExerciseEntity
import app.hypertrophy.core.data.local.ReminderSettingsEntity
import app.hypertrophy.core.data.local.ScheduledWorkoutEntity
import app.hypertrophy.core.data.local.TrainingDao
import app.hypertrophy.core.data.local.WorkoutDao
import app.hypertrophy.core.data.local.WorkoutTemplateEntity
import app.hypertrophy.core.data.network.AuthSessionStore
import app.hypertrophy.core.data.plan.PlannedExercise
import app.hypertrophy.core.data.plan.TempoTarget
import app.hypertrophy.core.data.plan.WorkoutPlanCodec
import app.hypertrophy.core.data.reminder.ReminderScheduler
import app.hypertrophy.core.data.sync.PlannerOutboxBuilder
import app.hypertrophy.core.data.sync.SyncScheduler
import app.hypertrophy.feature.workout.engine.EquipmentSubstitutionEngine
import app.hypertrophy.feature.workout.engine.ExerciseOption
import app.hypertrophy.feature.workout.engine.PlannedWorkout
import app.hypertrophy.feature.workout.engine.RankedSubstitution
import app.hypertrophy.feature.workout.engine.RecoveryContext
import app.hypertrophy.feature.workout.engine.RescheduleAction
import app.hypertrophy.feature.workout.engine.RescheduleResult
import app.hypertrophy.feature.workout.engine.RescheduleSuggestion
import app.hypertrophy.feature.workout.engine.ScheduleDecision
import app.hypertrophy.feature.workout.engine.ScheduleEngine
import app.hypertrophy.feature.workout.engine.ScheduleRequestKind
import app.hypertrophy.feature.workout.engine.SmartRescheduleEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class BuilderExercise(
    val exercise: ExerciseEntity,
    val sets: Int = 3,
    val reps: Int = 8,
    val targetWeightKg: Double = 60.0,
    val restSeconds: Int = 90,
    val tempo: TempoTarget = TempoTarget.DEFAULT,
) {
    fun toPlanned(): PlannedExercise = PlannedExercise(
        exerciseId = exercise.id,
        sets = sets,
        reps = reps,
        weightKg = targetWeightKg,
        restSeconds = restSeconds,
        tempo = tempo,
    )
}

enum class ScheduleActionKind {
    PLAN_DRAFT,
    REST_DAY,
    MOVE,
    COPY,
}

data class ScheduleConflict(
    val kind: ScheduleActionKind,
    val dayEpoch: Long,
    val sourceId: String?,
    val incomingTitle: String,
    val existingIds: List<String>,
    val existingTitles: List<String>,
)

enum class ScheduleNotice {
    COMPLETED_DAY_IMMUTABLE,
    EMPTY_DRAFT,
    PAST_DAY,
    SCHEDULED,
    NOT_FOUND,
}

enum class CalendarViewMode {
    WEEK,
    MONTH,
    AGENDA,
}

private data class PendingSchedule(
    val kind: ScheduleActionKind,
    val dayEpoch: Long,
    val sourceId: String?,
    val title: String,
    val exercises: List<PlannedExercise>,
    val templateId: String?,
    val createdAt: Long,
    val startAfterSchedule: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WorkoutBuilderViewModel @Inject constructor(
    private val trainingDao: TrainingDao,
    private val workoutDao: WorkoutDao,
    private val modelCache: ExerciseModelCache,
    private val syncScheduler: SyncScheduler,
    private val reminderScheduler: ReminderScheduler,
) : ViewModel() {
    private val userId: String = AuthSessionStore.requireUserId

    private val query = MutableStateFlow("")
    private val muscle = MutableStateFlow<String?>(null)
    private val equipment = MutableStateFlow<String?>(null)

    val searchQuery: StateFlow<String> = query.asStateFlow()
    val muscleFilter: StateFlow<String?> = muscle.asStateFlow()
    val equipmentFilter: StateFlow<String?> = equipment.asStateFlow()

    val exercises: StateFlow<List<ExerciseEntity>> = combine(query, muscle, equipment) { q, m, e ->
        Triple(q.ifBlank { null }, m, e)
    }.flatMapLatest { (q, m, e) ->
        trainingDao.searchExercises(q, m, e)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExerciseCatalog.exercises)

    val templates: StateFlow<List<WorkoutTemplateEntity>> = trainingDao
        .observeTemplates(userId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val schedule: StateFlow<List<ScheduledWorkoutEntity>> = trainingDao
        .observeSchedule(userId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val reminderSettings: StateFlow<ReminderSettingsEntity?> = trainingDao
        .observeReminderSettings(userId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _calendarMode = MutableStateFlow(CalendarViewMode.WEEK)
    val calendarMode: StateFlow<CalendarViewMode> = _calendarMode

    private val _builder = MutableStateFlow<List<BuilderExercise>>(emptyList())
    val builder: StateFlow<List<BuilderExercise>> = _builder

    private val _draftTitle = MutableStateFlow("")
    val draftTitle: StateFlow<String> = _draftTitle

    private val _editingTemplateId = MutableStateFlow<String?>(null)
    val editingTemplateId: StateFlow<String?> = _editingTemplateId

    /** One-shot navigation request emitted after a workout is scheduled today. */
    private val _startWorkoutId = MutableStateFlow<String?>(null)
    val startWorkoutId: StateFlow<String?> = _startWorkoutId

    private val _banner = MutableStateFlow<RescheduleSuggestion?>(null)
    val banner: StateFlow<RescheduleSuggestion?> = _banner

    private val _scheduleConflict = MutableStateFlow<ScheduleConflict?>(null)
    val scheduleConflict: StateFlow<ScheduleConflict?> = _scheduleConflict

    private val _scheduleNotice = MutableStateFlow<ScheduleNotice?>(null)
    val scheduleNotice: StateFlow<ScheduleNotice?> = _scheduleNotice

    private val _isSavingTemplate = MutableStateFlow(false)
    val isSavingTemplate: StateFlow<Boolean> = _isSavingTemplate

    private val _isResolvingConflict = MutableStateFlow(false)
    val isResolvingConflict: StateFlow<Boolean> = _isResolvingConflict

    private val _substitutionTarget = MutableStateFlow<ExerciseEntity?>(null)
    val substitutionTarget: StateFlow<ExerciseEntity?> = _substitutionTarget

    private val _substitutionOptions = MutableStateFlow<List<RankedSubstitution>>(emptyList())
    val substitutionOptions: StateFlow<List<RankedSubstitution>> = _substitutionOptions

    private val _modelFile = MutableStateFlow<File?>(null)
    val modelFile: StateFlow<File?> = _modelFile

    private val _selectedExercise = MutableStateFlow<ExerciseEntity?>(null)
    val selectedExercise: StateFlow<ExerciseEntity?> = _selectedExercise

    private var modelGeneration = 0

    private var pendingSchedule: PendingSchedule? = null
    private var dismissedSuggestionKey: String? = null
    private val reminderMutex = Mutex()

    init {
        viewModelScope.launch {
            if (trainingDao.countExercises() == 0) {
                trainingDao.upsertExercises(ExerciseCatalog.exercises)
            }
            // A fresh install has no reminder row. Seed the same defaults the
            // card displays so enabling reminders actually schedules alarms.
            if (trainingDao.observeReminderSettings(userId).first() == null) {
                trainingDao.upsertReminderSettings(
                    defaultReminderSettings(System.currentTimeMillis()),
                )
                reminderScheduler.reconcileNow(userId)
            }
            // No fabricated plans: a fresh install starts with an empty week
            // until the user schedules a session themselves.
            detectOverdue()
        }
    }

    fun setQuery(value: String) { query.value = value }
    fun setMuscle(value: String?) { muscle.value = value }
    fun setEquipment(value: String?) { equipment.value = value }
    fun setCalendarMode(value: CalendarViewMode) { _calendarMode.value = value }

    fun setReminderEnabled(enabled: Boolean) {
        updateReminderSettings { it.copy(enabled = enabled) }
    }

    fun setReminderLeadMinutes(minutes: Int) {
        updateReminderSettings { it.copy(leadMinutes = minutes.coerceIn(0, 24 * 60)) }
    }

    fun setReminderTime(hour: Int, minute: Int) {
        updateReminderSettings {
            it.copy(
                reminderHour = hour.coerceIn(0, 23),
                reminderMinute = minute.coerceIn(0, 59),
            )
        }
    }

    fun setIncludeRestDays(enabled: Boolean) {
        updateReminderSettings { it.copy(includeRestDays = enabled) }
    }

    private fun updateReminderSettings(transform: (ReminderSettingsEntity) -> ReminderSettingsEntity) {
        viewModelScope.launch {
            reminderMutex.withLock {
                val now = System.currentTimeMillis()
                val current = trainingDao.observeReminderSettings(userId).first()
                    ?: defaultReminderSettings(now)
                trainingDao.upsertReminderSettings(transform(current).copy(updatedAt = now))
            }
            reminderScheduler.reconcileNow(userId)
        }
    }

    fun addExercise(exercise: ExerciseEntity) {
        if (_builder.value.none { it.exercise.id == exercise.id }) {
            _builder.value = _builder.value + BuilderExercise(exercise)
        }
    }

    fun removeExercise(id: String) {
        _builder.value = _builder.value.filterNot { it.exercise.id == id }
    }

    fun reorderExercise(id: String, offset: Int) {
        val items = _builder.value.toMutableList()
        val from = items.indexOfFirst { it.exercise.id == id }
        val to = from + offset
        if (from < 0 || to !in items.indices) return
        items.add(to, items.removeAt(from))
        _builder.value = items
    }

    fun updateSets(id: String, sets: Int) {
        _builder.value = _builder.value.map {
            if (it.exercise.id == id) it.copy(sets = sets.coerceIn(1, 10)) else it
        }
    }

    fun updateReps(id: String, reps: Int) {
        _builder.value = _builder.value.map {
            if (it.exercise.id == id) it.copy(reps = reps.coerceIn(1, 50)) else it
        }
    }

    fun updateWeight(id: String, weightKg: Double) {
        _builder.value = _builder.value.map {
            if (it.exercise.id == id) it.copy(targetWeightKg = weightKg.coerceAtLeast(0.0)) else it
        }
    }

    fun updateRest(id: String, seconds: Int) {
        _builder.value = _builder.value.map {
            if (it.exercise.id == id) it.copy(restSeconds = seconds.coerceIn(15, 600)) else it
        }
    }

    fun updateTempo(id: String, tempo: TempoTarget) {
        _builder.value = _builder.value.map {
            if (it.exercise.id == id) it.copy(tempo = tempo.sanitized()) else it
        }
    }

    fun setDraftTitle(value: String) {
        _draftTitle.value = value
    }

    fun newDraft() {
        _builder.value = emptyList()
        _draftTitle.value = ""
        _editingTemplateId.value = null
    }

    /** Opens ranked local alternatives. Nothing changes until an option is picked. */
    fun requestSubstitutions(target: ExerciseEntity) {
        val option = target.toOption()
        val available = (equipment.value?.let { setOf(it) } ?: ExerciseCatalog.equipmentTypes.toSet())
        _substitutionTarget.value = target
        _substitutionOptions.value = EquipmentSubstitutionEngine.rankSubstitutes(
            target = option,
            candidates = ExerciseCatalog.exercises.map { it.toOption() },
            availableEquipment = available,
            limit = 8,
        )
    }

    fun applySubstitution(targetId: String, substituteId: String) {
        val substitute = ExerciseCatalog.exercises.firstOrNull { it.id == substituteId } ?: return
        _builder.value = _builder.value.map {
            if (it.exercise.id == targetId) it.copy(exercise = substitute) else it
        }
        clearSubstitutions()
    }

    fun clearSubstitutions() {
        _substitutionTarget.value = null
        _substitutionOptions.value = emptyList()
    }

    fun selectExercise(exercise: ExerciseEntity) {
        val generation = ++modelGeneration
        _selectedExercise.value = exercise
        viewModelScope.launch {
            val model = modelCache.cachedModel(exercise.id)
                ?: modelCache.resolveModel(exercise.id)
            if (generation == modelGeneration) {
                _modelFile.value = model
            }
        }
    }

    fun clearSelection() {
        modelGeneration += 1
        _selectedExercise.value = null
        _modelFile.value = null
    }

    fun loadTemplate(templateId: String) {
        viewModelScope.launch {
            val template = trainingDao.findTemplate(templateId) ?: return@launch
            val plan = WorkoutPlanCodec.decode(template.exercisesJson)
            if (plan.isEmpty()) return@launch

            val catalog = ExerciseCatalog.exercises.associateBy { it.id }
            val fromRoom = trainingDao.findExercisesByIds(plan.map { it.exerciseId })
                .associateBy { it.id }
            _builder.value = plan.mapNotNull { planned ->
                val exercise = fromRoom[planned.exerciseId]
                    ?: catalog[planned.exerciseId]
                    ?: return@mapNotNull null
                BuilderExercise(
                    exercise = exercise,
                    sets = planned.sets,
                    reps = planned.reps,
                    targetWeightKg = planned.weightKg,
                    restSeconds = planned.restSeconds,
                    tempo = planned.tempo,
                )
            }
            _draftTitle.value = template.title
            _editingTemplateId.value = template.id
        }
    }

    fun duplicateTemplate(templateId: String, copySuffix: String) {
        viewModelScope.launch {
            val template = trainingDao.findTemplate(templateId) ?: return@launch
            val now = System.currentTimeMillis()
            val copy = template.copy(
                id = UUID.randomUUID().toString(),
                title = "${template.title}$copySuffix".take(120),
                createdAt = now,
                updatedAt = now,
            )
            persistTemplate(copy, isNew = true)
            _scheduleNotice.value = ScheduleNotice.SCHEDULED
        }
    }

    fun deleteTemplate(templateId: String) {
        viewModelScope.launch {
            trainingDao.deleteTemplateWithOutbox(
                id = templateId,
                userId = userId,
                outbox = PlannerOutboxBuilder.templateDelete(templateId, userId),
            )
            syncScheduler.syncNow()
            reminderScheduler.reconcileNow(userId)
            if (_editingTemplateId.value == templateId) {
                _editingTemplateId.value = null
            }
        }
    }

    fun saveTemplate() {
        if (_isSavingTemplate.value) return
        val items = _builder.value
        if (items.isEmpty()) return
        val title = titleOrDefault()
        _isSavingTemplate.value = true
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val existing = _editingTemplateId.value?.let { trainingDao.findTemplate(it) }
                val templateId = persistTemplate(
                    WorkoutTemplateEntity(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        userId = userId,
                        title = title,
                        exercisesJson = WorkoutPlanCodec.encode(items.map { it.toPlanned() }),
                        isPublic = false,
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                    ),
                    isNew = existing == null,
                )
                _editingTemplateId.value = templateId
                _scheduleNotice.value = ScheduleNotice.SCHEDULED
            } finally {
                _isSavingTemplate.value = false
            }
        }
    }

    private suspend fun persistTemplate(
        template: WorkoutTemplateEntity,
        isNew: Boolean,
    ): String {
        trainingDao.saveTemplateWithOutbox(
            template = template,
            outbox = PlannerOutboxBuilder.template(
                template = template,
                operation = if (isNew) "create" else "update",
            ),
        )
        syncScheduler.syncNow()
        return template.id
    }

    /**
     * Starts a calendar write. A populated or completed day never gets
     * overwritten implicitly: the conflict is surfaced to the athlete first.
     */
    fun requestSchedule(
        dayEpoch: Long,
        kind: ScheduleActionKind,
        sourceId: String? = null,
        startAfterSchedule: Boolean = false,
    ) {
        viewModelScope.launch {
            if (dayEpoch < LocalDate.now().toEpochDay()) {
                _scheduleNotice.value = ScheduleNotice.PAST_DAY
                return@launch
            }
            val details = pendingDetails(dayEpoch, kind, sourceId)
                ?.copy(startAfterSchedule = startAfterSchedule)
                ?: return@launch
            if (kind == ScheduleActionKind.MOVE && sourceId != null) {
                val source = trainingDao.findScheduled(sourceId)
                if (source?.scheduledDay == dayEpoch) {
                    // Dropping a session back on its own day is a no-op, not a
                    // replace that would delete the source row.
                    _scheduleNotice.value = ScheduleNotice.SCHEDULED
                    return@launch
                }
            }
            val existing = trainingDao.scheduledForDay(userId, dayEpoch)
            val decision: ScheduleDecision = ScheduleEngine.decide(
                existing = existing,
                kind = kind.toEngineKind(),
            )
            if (!decision.allowed) {
                _scheduleNotice.value = ScheduleNotice.COMPLETED_DAY_IMMUTABLE
                return@launch
            }
            if (decision.requiresConfirmation) {
                pendingSchedule = details
                _scheduleConflict.value = ScheduleConflict(
                    kind = kind,
                    dayEpoch = dayEpoch,
                    sourceId = sourceId,
                    incomingTitle = details.title,
                    existingIds = existing.filterNot { it.isCompleted }.map { it.id },
                    existingTitles = existing.map { it.title },
                )
                return@launch
            }
            executeSchedule(details, replace = false)
        }
    }

    fun resolveScheduleConflict(replace: Boolean) {
        if (_isResolvingConflict.value) return
        val pending = pendingSchedule ?: return
        // Clear the dialog and pending action synchronously so a second tap
        // cannot execute the same replace (and its deletes) twice.
        pendingSchedule = null
        _scheduleConflict.value = null
        _isResolvingConflict.value = true
        viewModelScope.launch {
            try {
                executeSchedule(pending, replace)
            } finally {
                _isResolvingConflict.value = false
            }
        }
    }

    fun cancelScheduleConflict() {
        pendingSchedule = null
        _scheduleConflict.value = null
    }

    fun removeScheduled(id: String) {
        viewModelScope.launch {
            val entry = trainingDao.findScheduled(id) ?: return@launch
            if (!ScheduleEngine.canMutate(entry, userId)) {
                _scheduleNotice.value = ScheduleNotice.COMPLETED_DAY_IMMUTABLE
                return@launch
            }
            trainingDao.deleteScheduledWithOutbox(
                id = id,
                userId = userId,
                outbox = PlannerOutboxBuilder.scheduleDelete(id, userId),
            )
            syncScheduler.syncNow()
            reminderScheduler.reconcileNow(userId)
            _scheduleNotice.value = ScheduleNotice.SCHEDULED
            detectOverdue()
        }
    }

    fun consumeScheduleNotice() {
        _scheduleNotice.value = null
    }

    /** Schedules the current draft for today and asks the route to open the coach. */
    fun startBuilderToday() {
        if (_builder.value.isEmpty()) return
        requestSchedule(
            dayEpoch = LocalDate.now().toEpochDay(),
            kind = ScheduleActionKind.PLAN_DRAFT,
            startAfterSchedule = true,
        )
    }

    /** Schedules a saved template for today and asks the route to open it. */
    fun startTemplateToday(templateId: String) {
        viewModelScope.launch {
            val template = trainingDao.findTemplate(templateId) ?: return@launch
            if (WorkoutPlanCodec.decode(template.exercisesJson).isEmpty()) return@launch
            requestSchedule(
                dayEpoch = LocalDate.now().toEpochDay(),
                kind = ScheduleActionKind.PLAN_DRAFT,
                sourceId = templateId,
                startAfterSchedule = true,
            )
        }
    }

    fun consumeStartWorkout() {
        _startWorkoutId.value = null
    }

    fun acceptSuggestion() {
        val suggestion = _banner.value ?: return
        viewModelScope.launch {
            val result = SmartRescheduleEngine.applyRecoverySuggestion(
                plans = suggestion.plans,
                todayEpoch = LocalDate.now().toEpochDay(),
                targetDayEpoch = suggestion.targetDayEpoch,
                action = RescheduleAction.ACCEPT_RECOVERY_SUGGESTION,
            )
            persistReschedule(result, deleteOverdue = result.removeOverdue)
            _banner.value = null
            dismissedSuggestionKey = null
            detectOverdue()
        }
    }

    fun rescheduleSuggestionTo(dayEpoch: Long) {
        val suggestion = _banner.value ?: return
        viewModelScope.launch {
            val plans = suggestion.plans
            val blocked = plans.any {
                it.dayEpoch == dayEpoch && (it.isCompleted || it.isRestDay)
            }
            if (blocked || dayEpoch < LocalDate.now().toEpochDay()) {
                _scheduleNotice.value = ScheduleNotice.COMPLETED_DAY_IMMUTABLE
                return@launch
            }
            val result = SmartRescheduleEngine.applyRecoverySuggestion(
                plans = plans,
                todayEpoch = LocalDate.now().toEpochDay(),
                targetDayEpoch = dayEpoch,
                action = RescheduleAction.RESCHEDULE_TO_DAY,
            )
            persistReschedule(result, deleteOverdue = result.removeOverdue)
            _banner.value = null
            dismissedSuggestionKey = null
            detectOverdue()
        }
    }

    fun dismissSuggestion() {
        val suggestion = _banner.value ?: return
        dismissedSuggestionKey = suggestion.overdueIds.sorted().joinToString("|")
        _banner.value = null
    }

    fun refreshBanner() {
        viewModelScope.launch { detectOverdue() }
    }

    private suspend fun pendingDetails(
        dayEpoch: Long,
        kind: ScheduleActionKind,
        sourceId: String?,
    ): PendingSchedule? {
        val now = System.currentTimeMillis()
        return when (kind) {
            ScheduleActionKind.PLAN_DRAFT -> {
                val template = sourceId?.let { trainingDao.findTemplate(it) }
                val exercises = (template?.exercisesJson?.let { WorkoutPlanCodec.decode(it) }
                    ?: _builder.value.map { it.toPlanned() })
                if (exercises.isEmpty()) {
                    _scheduleNotice.value = ScheduleNotice.EMPTY_DRAFT
                    null
                } else {
                    PendingSchedule(
                        kind = kind,
                        dayEpoch = dayEpoch,
                        sourceId = sourceId,
                        title = template?.title ?: titleOrDefault(),
                        exercises = exercises,
                        templateId = template?.id ?: _editingTemplateId.value,
                        createdAt = now,
                    )
                }
            }
            ScheduleActionKind.REST_DAY -> PendingSchedule(
                kind = kind,
                dayEpoch = dayEpoch,
                sourceId = null,
                title = REST_TITLE,
                exercises = emptyList(),
                templateId = null,
                createdAt = now,
            )
            ScheduleActionKind.MOVE,
            ScheduleActionKind.COPY,
            -> {
                val source = sourceId?.let { trainingDao.findScheduled(it) }
                    ?: run {
                        _scheduleNotice.value = ScheduleNotice.NOT_FOUND
                        return null
                    }
                if (!ScheduleEngine.canMutate(source, userId)) {
                    _scheduleNotice.value = ScheduleNotice.COMPLETED_DAY_IMMUTABLE
                    return null
                }
                PendingSchedule(
                    kind = kind,
                    dayEpoch = dayEpoch,
                    sourceId = source.id,
                    title = source.title,
                    exercises = WorkoutPlanCodec.decode(source.exercisesJson),
                    templateId = source.templateId,
                    createdAt = source.createdAt,
                )
            }
        }
    }

    private suspend fun executeSchedule(pending: PendingSchedule, replace: Boolean) {
        if (replace) {
            val open = trainingDao.scheduledForDay(userId, pending.dayEpoch)
                .filterNot { it.isCompleted }
                .filterNot { it.id == pending.sourceId }
            open.forEach { entry ->
                trainingDao.deleteScheduledWithOutbox(
                    id = entry.id,
                    userId = userId,
                    outbox = PlannerOutboxBuilder.scheduleDelete(entry.id, userId),
                )
            }
        }

        when (pending.kind) {
            ScheduleActionKind.MOVE -> {
                val source = pending.sourceId?.let { trainingDao.findScheduled(it) }
                if (source == null || !ScheduleEngine.canMutate(source, userId)) {
                    pendingSchedule = null
                    _scheduleConflict.value = null
                    _scheduleNotice.value = ScheduleNotice.NOT_FOUND
                    return
                }
                val moved = source.copy(scheduledDay = pending.dayEpoch)
                trainingDao.replaceScheduledWithOutbox(
                    oldId = source.id,
                    userId = userId,
                    moved = moved,
                    deleteOutbox = PlannerOutboxBuilder.scheduleDelete(source.id, userId),
                    updateOutbox = PlannerOutboxBuilder.schedule(moved, "update"),
                )
            }
            ScheduleActionKind.PLAN_DRAFT,
            ScheduleActionKind.REST_DAY,
            ScheduleActionKind.COPY,
            -> {
                val isRest = pending.kind == ScheduleActionKind.REST_DAY
                val entity = scheduledEntity(
                    id = UUID.randomUUID().toString(),
                    title = pending.title,
                    dayEpoch = pending.dayEpoch,
                    exercises = pending.exercises,
                    templateId = pending.templateId,
                    createdAt = pending.createdAt,
                ).copy(isRestDay = isRest, exercisesJson = if (isRest) null else entityExercises(pending))
                trainingDao.saveScheduledWithOutbox(
                    entry = entity,
                    outbox = PlannerOutboxBuilder.schedule(entity, "create"),
                )
                if (pending.startAfterSchedule && pending.kind == ScheduleActionKind.PLAN_DRAFT) {
                    _startWorkoutId.value = entity.id
                }
            }
        }

        pendingSchedule = null
        _scheduleConflict.value = null
        _scheduleNotice.value = ScheduleNotice.SCHEDULED
        syncScheduler.syncNow()
        reminderScheduler.reconcileNow(userId)
        detectOverdue()
    }

    private fun entityExercises(pending: PendingSchedule): String =
        WorkoutPlanCodec.encode(pending.exercises)

    private suspend fun detectOverdue() {
        val today = LocalDate.now().toEpochDay()
        val plans = trainingDao.observeSchedule(userId).first().map { it.toPlan() }
        val late = SmartRescheduleEngine.overdue(plans, today)
        if (late.isEmpty()) {
            _banner.value = null
            dismissedSuggestionKey = null
            return
        }
        val key = late.map { it.id }.sorted().joinToString("|")
        if (key == dismissedSuggestionKey) {
            _banner.value = null
            return
        }
        _banner.value = SmartRescheduleEngine.suggestRecovery(
            plans = plans,
            todayEpoch = today,
            recovery = recoveryContext(plans),
        )
    }

    private suspend fun recoveryContext(plans: List<PlannedWorkout>): RecoveryContext {
        val catalog = ExerciseCatalog.exercises
        val muscleByExercise = catalog.associate { it.id to it.primaryMuscle }
        val sessions = workoutDao.recentSessions(userId, 60)
        val lastTrained = mutableMapOf<String, Long>()
        val zone = ZoneId.systemDefault()
        sessions.forEach { session ->
            val day = Instant.ofEpochMilli(session.startedAt).atZone(zone).toLocalDate().toEpochDay()
            val exerciseIds = runCatching {
                val array = org.json.JSONArray(session.setsJson)
                (0 until array.length()).map { array.getJSONObject(it).optString("exerciseId") }
            }.getOrDefault(emptyList()).filter { it.isNotBlank() }.distinct()
            exerciseIds.forEach { id ->
                muscleByExercise[id]?.let { muscle ->
                    val previous = lastTrained[muscle]
                    if (previous == null || day > previous) lastTrained[muscle] = day
                }
            }
        }
        return RecoveryContext(
            lastTrainedByMuscle = lastTrained,
            muscleByExercise = muscleByExercise,
            restDays = plans.filter { it.isRestDay }.map { it.dayEpoch }.toSet(),
        )
    }

    /**
     * Applies a reschedule result without losing plan payloads. The engine owns
     * dates and completion flags; the existing entity owns ids, titles, and
     * exercise JSON. Merged key-compound lifts are rebuilt from the payloads
     * that were already on disk.
     */
    private suspend fun persistReschedule(result: RescheduleResult, deleteOverdue: Boolean) {
        val existing = trainingDao.observeSchedule(userId).first().associateBy { it.id }
        val exerciseLookup = existing.values
            .flatMap { WorkoutPlanCodec.decode(it.exercisesJson) }
            .associateBy { it.exerciseId }

        val updated = result.plans.mapNotNull { plan ->
            val base = existing[plan.id] ?: return@mapNotNull null
            val exercisesJson = if (plan.exerciseIds.isEmpty()) {
                base.exercisesJson
            } else {
                mergePlanJson(base.exercisesJson, plan.exerciseIds, exerciseLookup)
            }
            base.copy(
                title = plan.title,
                scheduledDay = plan.dayEpoch,
                isCompleted = plan.isCompleted,
                isRestDay = plan.isRestDay,
                isKeyCompound = plan.isKeyCompound,
                exercisesJson = exercisesJson,
            )
        }
        trainingDao.saveScheduledAllWithOutbox(
            entries = updated,
            outbox = updated.map { PlannerOutboxBuilder.schedule(it, "update") },
        )
        if (deleteOverdue) {
            result.overdueIds.forEach { id ->
                trainingDao.deleteScheduledWithOutbox(
                    id = id,
                    userId = userId,
                    outbox = PlannerOutboxBuilder.scheduleDelete(id, userId),
                )
            }
        }
        syncScheduler.syncNow()
        reminderScheduler.reconcileNow(userId)
    }

    private fun mergePlanJson(
        baseJson: String?,
        orderedIds: List<String>,
        lookup: Map<String, PlannedExercise>,
    ): String {
        val merged = LinkedHashMap<String, PlannedExercise>()
        WorkoutPlanCodec.decode(baseJson).forEach { merged[it.exerciseId] = it }
        orderedIds.forEach { id ->
            if (id !in merged) lookup[id]?.let { merged[id] = it }
        }
        val ordered = orderedIds.mapNotNull { merged[it] } +
            merged.values.filter { it.exerciseId !in orderedIds }
        return WorkoutPlanCodec.encode(ordered)
    }

    private fun titleOrDefault(): String =
        _draftTitle.value.trim().ifBlank { DEFAULT_TITLE }

    private fun defaultReminderSettings(now: Long): ReminderSettingsEntity = ReminderSettingsEntity(
        userId = userId,
        enabled = true,
        leadMinutes = 30,
        reminderHour = 8,
        reminderMinute = 0,
        includeRestDays = false,
        updatedAt = now,
    )

    private fun ExerciseEntity.toOption(): ExerciseOption = ExerciseOption(
        id = id,
        name = name,
        primaryMuscle = primaryMuscle,
        kinematicProfileType = kinematicProfileType,
        equipment = equipment,
        secondaryMuscles = parseJsonList(secondaryMusclesJson),
    )

    private fun parseJsonList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).map { array.getString(it) }
        }.getOrDefault(emptyList())
    }

    private fun TempoTarget.sanitized(): TempoTarget = copy(
        eccentricSec = eccentricSec.coerceIn(1, 12),
        pauseSec = pauseSec.coerceIn(0, 12),
        concentricSec = concentricSec.coerceIn(1, 12),
    )

    private fun ScheduleActionKind.toEngineKind(): ScheduleRequestKind = when (this) {
        ScheduleActionKind.PLAN_DRAFT -> ScheduleRequestKind.PLAN_DRAFT
        ScheduleActionKind.REST_DAY -> ScheduleRequestKind.REST_DAY
        ScheduleActionKind.MOVE,
        ScheduleActionKind.COPY,
        -> ScheduleRequestKind.PLAN_DRAFT
    }

    private fun scheduledEntity(
        id: String,
        title: String,
        dayEpoch: Long,
        exercises: List<PlannedExercise>,
        templateId: String?,
        createdAt: Long,
    ): ScheduledWorkoutEntity = ScheduledWorkoutEntity(
        id = id,
        userId = userId,
        templateId = templateId,
        title = title,
        scheduledDay = dayEpoch,
        isRestDay = false,
        isCompleted = false,
        isKeyCompound = exercises.any { isCompound(it.exerciseId) },
        exercisesJson = WorkoutPlanCodec.encode(exercises),
        createdAt = createdAt,
    )

    private fun isCompound(exerciseId: String): Boolean = when (exerciseId) {
        "ex_back_squat",
        "ex_front_squat",
        "ex_deadlift",
        "ex_rdl",
        "ex_bench_press",
        "ex_incline_bench",
        "ex_overhead_press",
        "ex_barbell_row",
        -> true
        else -> false
    }

    private fun ScheduledWorkoutEntity.toPlan() = PlannedWorkout(
        id = id,
        dayEpoch = scheduledDay,
        title = title,
        isCompleted = isCompleted,
        isRestDay = isRestDay,
        isKeyCompound = isKeyCompound,
        exerciseIds = WorkoutPlanCodec.decode(exercisesJson).map { it.exerciseId },
    )

    private companion object {
        const val DEFAULT_TITLE = "Custom Session"
        const val REST_TITLE = "Rest Day"
    }
}
