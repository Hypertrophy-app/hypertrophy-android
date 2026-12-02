package app.hypertrophy.feature.coach

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.hypertrophy.core.data.catalog.ExerciseCatalog
import app.hypertrophy.core.data.local.PersonalRecordEntity
import app.hypertrophy.core.data.local.ScheduledWorkoutEntity
import app.hypertrophy.core.data.local.SocialDao
import app.hypertrophy.core.data.local.TrainingDao
import app.hypertrophy.core.data.local.WorkoutDao
import app.hypertrophy.core.data.network.AuthSessionStore
import app.hypertrophy.core.data.plan.PlannedExercise
import app.hypertrophy.core.data.plan.TempoTarget
import app.hypertrophy.core.data.plan.WorkoutPlanCodec
import app.hypertrophy.core.data.session.RestTimerController
import app.hypertrophy.core.data.session.RestTimerEvent
import app.hypertrophy.core.data.squad.ActiveWorkoutPlan
import app.hypertrophy.core.data.squad.SquadPresenceStatus
import app.hypertrophy.core.data.squad.SquadRealtimeBus
import app.hypertrophy.core.data.squad.SquadRealtimeCommand
import app.hypertrophy.core.data.sync.SessionOutboxBuilder
import app.hypertrophy.core.data.sync.SessionSetInput
import app.hypertrophy.core.data.sync.SyncScheduler
import app.hypertrophy.core.data.reminder.ReminderScheduler
import app.hypertrophy.core.kinematics.AutoSetRestDetector
import app.hypertrophy.core.kinematics.BiomechanicalAnalyzer
import app.hypertrophy.core.kinematics.CameraAim
import app.hypertrophy.core.kinematics.CameraPositionAssistant
import app.hypertrophy.core.kinematics.ExerciseKind
import app.hypertrophy.core.kinematics.ExercisePattern
import app.hypertrophy.core.kinematics.ExerciseRecognitionSession
import app.hypertrophy.core.kinematics.ExerciseStateMachine
import app.hypertrophy.core.kinematics.FormCue
import app.hypertrophy.core.kinematics.FormFault
import app.hypertrophy.core.kinematics.FormFaultDetector
import app.hypertrophy.core.kinematics.FormScoreTracker
import app.hypertrophy.core.kinematics.PoseFrame
import app.hypertrophy.core.kinematics.RepPhase
import app.hypertrophy.core.kinematics.SquatAnalyzer
import app.hypertrophy.core.kinematics.TempoSnapshot
import app.hypertrophy.core.kinematics.analyzerFor
import app.hypertrophy.feature.coach.music.MusicController
import app.hypertrophy.feature.coach.music.MusicState
import app.hypertrophy.feature.coach.recap.PersonalRecordMath
import app.hypertrophy.feature.coach.recap.SessionHistoryKey
import app.hypertrophy.feature.coach.recap.SessionHistoryStore
import app.hypertrophy.feature.coach.recap.SessionRecap
import app.hypertrophy.feature.coach.recap.SessionRecapGenerator
import app.hypertrophy.feature.coach.voice.VoiceCoach
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal fun shouldStartRestAfterSet(reachedTarget: Boolean, hasNextExercise: Boolean): Boolean =
    !reachedTarget || hasNextExercise

internal fun restLabel(
    reachedTarget: Boolean,
    hasNextExercise: Boolean,
    completedSets: Int,
    nextExerciseName: String?,
): String = when {
    reachedTarget && hasNextExercise -> "Next exercise: ${nextExerciseName.orEmpty()}"
    reachedTarget -> "Final set complete"
    else -> "Set ${completedSets + 1} up next"
}

/** One row in the coach exercise queue. */
data class CoachQueueItem(
    val exerciseId: String,
    val name: String,
    val targetSets: Int,
    val completedSets: Int,
    val isCurrent: Boolean,
)

data class CoachUiState(
    val workoutTitle: String = "Quick Workout",
    val exerciseName: String = SquatAnalyzer.displayName,
    val kind: ExerciseKind = ExerciseKind.SQUAT,
    val phase: RepPhase = RepPhase.TOP_READY,
    val reps: Int = 0,
    /** Completed sets for the current exercise. */
    val sets: Int = 0,
    val targetSets: Int = 3,
    /** Completed sets across every exercise in the session. */
    val totalSets: Int = 0,
    val targetReps: Int = 8,
    val weightKg: Double = 60.0,
    val restSeconds: Int = 90,
    val exerciseIndex: Int = 0,
    val exerciseCount: Int = 1,
    val queue: List<CoachQueueItem> = emptyList(),
    val planLoaded: Boolean = true,
    val planNotice: String? = null,
    val romPercent: Float = 0f,
    val angle: Float? = null,
    val targetAngle: Float = SquatAnalyzer.bottomAngle,
    val targetRomPercent: Float = 100f,
    val tempoLabel: String = "3-1-1",
    val tempoTarget: TempoTarget = TempoTarget.DEFAULT,
    val formCue: FormCue? = null,
    val formScore: Int = 100,
    val cameraAim: CameraAim? = null,
    val isResting: Boolean = false,
    val restLabel: String = "",
    val restSecondsRemaining: Int = 0,
    val restProgress: Float = 0f,
    val music: MusicState = MusicState(),
    val autoClassify: Boolean = false,
    val detectedKind: ExerciseKind? = null,
    val detectedPattern: ExercisePattern? = null,
    val recap: SessionRecap? = null,
    val lastSetWasPr: Boolean = false,
    /** Monotonic counter so consecutive PR sets each trigger one haptic. */
    val prEventId: Long = 0L,
)

private data class ActiveExercise(
    val exerciseId: String,
    val name: String,
    val kind: ExerciseKind,
    val targetSets: Int,
    val targetReps: Int,
    val weightKg: Double,
    val restSeconds: Int,
    val tempoTarget: TempoTarget,
)

/** Wrapper that lets the concurrent cache store a known "no record" result. */
private data class RecordCacheEntry(val record: PersonalRecordEntity?)

/** Immutable inputs captured when a session ends. */
private data class SessionSnapshot(
    val sets: List<CompletedSet>,
    val tempos: List<TempoSnapshot>,
    val recurringFaults: Map<FormFault, Int>,
    val tempoTarget: TempoTarget,
    val targetRomPercent: Float,
    val historyKey: String,
    val formScore: Int,
)

@HiltViewModel
class CoachViewModel @Inject constructor(
    private val voiceCoach: VoiceCoach,
    private val musicController: MusicController,
    private val historyStore: SessionHistoryStore,
    private val workoutDao: WorkoutDao,
    private val trainingDao: TrainingDao,
    private val socialDao: SocialDao,
    private val syncScheduler: SyncScheduler,
    private val restTimer: RestTimerController,
    private val reminderScheduler: ReminderScheduler,
) : ViewModel() {
    private val userId: String = AuthSessionStore.requireUserId
    private val lock = Any()
    // Written from viewModelScope and read from the MediaPipe result thread.
    private val personalRecordCache = ConcurrentHashMap<String, RecordCacheEntry>()
    private val _state = MutableStateFlow(CoachUiState())
    val state: StateFlow<CoachUiState> = _state.asStateFlow()

    private var analyzer: BiomechanicalAnalyzer = SquatAnalyzer
    private var stateMachine = ExerciseStateMachine(analyzer)
    private var faultDetector = FormFaultDetector()
    private var restDetector = AutoSetRestDetector()
    private val cameraAssistant = CameraPositionAssistant()
    private val recognition = ExerciseRecognitionSession()

    private var formCue: FormCue? = null
    private var cueClearJob: Job? = null
    private val formScoreTracker = FormScoreTracker()

    private val repTempos = mutableListOf<TempoSnapshot>()
    private val sessionTempos = mutableListOf<TempoSnapshot>()
    private val sessionFaultCounts = mutableMapOf<FormFault, Int>()
    private var setRomSum = 0f
    private var setRomCount = 0

    private var workoutTitle = "Quick Workout"
    private var plan: List<ActiveExercise> = listOf(quickExercise(ExerciseKind.SQUAT))
    private var currentIndex = 0
    private var scheduledWorkoutId: String? = null
    private var planLocked = false
    private var planLoaded = true
    private var pendingAdvance = false
    private var startHandled = false
    private val setsByExercise = linkedMapOf<String, MutableList<CompletedSet>>()

    /** Epoch millis of the first camera frame; anchors the session timeline. */
    private var sessionStartedAtMs = 0L

    init {
        voiceCoach.initialize()
        applyActiveExercise(0)
        viewModelScope.launch {
            restTimer.state.collect { timer ->
                _state.update {
                    if (
                        it.isResting == timer.isActive &&
                        it.restSecondsRemaining == timer.remainingSeconds &&
                        it.restProgress == timer.progress
                    ) {
                        it
                    } else {
                        it.copy(
                            isResting = timer.isActive,
                            restSecondsRemaining = timer.remainingSeconds,
                            restProgress = timer.progress,
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            restTimer.events.collect { event ->
                when (event) {
                    RestTimerEvent.Completed -> finishRest(announceCompletion = true)
                    RestTimerEvent.Skipped -> finishRest(announceCompletion = false)
                }
            }
        }
        // MediaSessionManager calls are binder round trips; keep them off the
        // main thread while the HUD renders at camera frame rate.
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val music = musicController.state()
                _state.update { if (it.music == music) it else it.copy(music = music) }
                delay(1_500L)
            }
        }
    }

    /**
     * Called once by the route. A blank id keeps the quick workout, `today`
     * resolves the first incomplete scheduled session, `squad:<id>` loads the
     * cached group-session queue, and anything else is a scheduled workout id.
     */
    fun start(workoutId: String?) {
        val request = workoutId?.takeIf { it.isNotBlank() }
        synchronized(lock) {
            if (startHandled) return
            startHandled = true
            if (request == null) {
                cachePersonalRecords(plan)
                publishActiveWorkout()
                publishPresence(SquadPresenceStatus.WORKING_OUT)
                return
            }
            planLoaded = false
            _state.update { it.copy(planLoaded = false, planNotice = null) }
        }
        val target = request ?: return
        viewModelScope.launch {
            if (target.startsWith(HOST_SESSION_PREFIX)) {
                loadHostSession(target.removePrefix(HOST_SESSION_PREFIX))
            } else {
                loadWorkout(target)
            }
        }
    }

    /**
     * Frame entry point. MediaPipe calls this from its result thread, so the
     * whole pipeline is serialized on [lock].
     */
    fun onPoseFrame(frame: PoseFrame) {
        synchronized(lock) {
            val current = _state.value
            // Rest is not part of a set: rep state must not accumulate while the timer runs.
            if (!current.planLoaded || current.recap != null || current.isResting) return

            if (sessionStartedAtMs == 0L) {
                sessionStartedAtMs = System.currentTimeMillis()
            }

            // An incomplete pose can never finish a set or advance a rep.
            if (!frame.isComplete) return

            val aim = cameraAssistant.update(frame)

            if (current.autoClassify) {
                val recognized = recognition.addFrame(frame)
                if (recognized != null) {
                    val safeToSwitch = stateMachine.completedReps == 0 ||
                        stateMachine.phase == RepPhase.TOP_READY ||
                        stateMachine.phase == RepPhase.REP_COMPLETE
                    if (recognized.kind != analyzer.kind && safeToSwitch) {
                        applyDetectedKind(recognized.kind, recognized.pattern)
                    } else {
                        _state.update {
                            it.copy(
                                detectedKind = recognized.kind,
                                detectedPattern = recognized.pattern,
                            )
                        }
                    }
                }
            }

            val update = stateMachine.process(frame)
            val cue = faultDetector.evaluate(
                frame = frame,
                analyzer = analyzer,
                phase = update.phase,
                minAngleThisRep = stateMachine.minAngleThisRep,
            )
            if (cue != null) {
                formCue = cue
                formScoreTracker.onCue()
                voiceCoach.announce(cue.message)
                scheduleCueClear()
            }

            update.completedRep?.let { rep ->
                formScoreTracker.onRep(rep.valid)
                repTempos += rep.tempo
                sessionTempos += rep.tempo
                setRomSum += rep.romPercent
                setRomCount++
                val milestone = when {
                    rep.index == 1 -> "First rep."
                    rep.index % 5 == 0 -> "${rep.index} reps."
                    else -> null
                }
                milestone?.let(voiceCoach::announce)
            }

            val completed = update.completedRep
            _state.update {
                it.copy(
                    phase = update.phase,
                    reps = stateMachine.completedReps,
                    romPercent = completed?.romPercent ?: stateMachine.currentRomPercent,
                    angle = update.angle,
                    targetAngle = analyzer.bottomAngle,
                    tempoLabel = completed?.tempo?.label() ?: it.tempoLabel,
                    formCue = formCue,
                    formScore = formScoreTracker.score,
                    cameraAim = aim,
                )
            }

            maybeAutoSet(frame)
        }
    }

    fun selectExercise(index: Int) {
        synchronized(lock) {
            if (!planLoaded || index !in plan.indices || index == currentIndex) return
            cancelRest()
            pendingAdvance = false
            applyActiveExercise(index, announce = true)
            publishPresence(SquadPresenceStatus.WORKING_OUT)
        }
    }

    fun selectKind(kind: ExerciseKind) {
        synchronized(lock) {
            if (!planLoaded) return
            if (planLocked) {
                // Planned exercise keeps its id and name; the chips only
                // override the joint triangle used for rep counting.
                applyAnalyzerKind(kind)
            } else {
                switchQuickKind(kind)
            }
        }
    }

    fun toggleAutoClassify() {
        synchronized(lock) {
            recognition.reset()
            _state.update {
                it.copy(
                    autoClassify = !it.autoClassify,
                    detectedKind = null,
                    detectedPattern = null,
                )
            }
        }
    }

    fun adjustWeight(deltaKg: Double) {
        synchronized(lock) {
            val active = plan.getOrNull(currentIndex) ?: return
            val updated = (_state.value.weightKg + deltaKg).coerceIn(0.0, 500.0)
            plan = plan.toMutableList().also {
                it[currentIndex] = active.copy(weightKg = updated)
            }
            _state.update { it.copy(weightKg = updated) }
            publishActiveWorkout()
        }
    }

    fun adjustTargetReps(delta: Int) {
        synchronized(lock) {
            val active = plan.getOrNull(currentIndex) ?: return
            val updated = (_state.value.targetReps + delta).coerceIn(1, 30)
            plan = plan.toMutableList().also {
                it[currentIndex] = active.copy(targetReps = updated)
            }
            _state.update { it.copy(targetReps = updated) }
            publishActiveWorkout()
        }
    }

    /** Adjusts the share of the exercise's full depth aimed for in this session. */
    fun adjustTargetRomPercent(delta: Int) {
        synchronized(lock) {
            val step = if (delta >= 0) 5 else -5
            _state.update {
                it.copy(
                    targetRomPercent = (it.targetRomPercent + step).coerceIn(50f, 100f),
                )
            }
        }
    }

    /** Cycles the local tempo prescription; the plan supplies the initial value. */
    fun adjustTempoTarget(delta: Int) {
        synchronized(lock) {
            val active = plan.getOrNull(currentIndex) ?: return
            val currentIndexInPresets = TEMPO_PRESETS.indexOf(active.tempoTarget)
                .takeIf { it >= 0 } ?: 0
            val updated = TEMPO_PRESETS[
                (currentIndexInPresets + delta).coerceIn(TEMPO_PRESETS.indices)
            ]
            plan = plan.toMutableList().also {
                it[currentIndex] = active.copy(tempoTarget = updated)
            }
            _state.update {
                it.copy(
                    tempoTarget = updated,
                    tempoLabel = updated.label,
                )
            }
            publishActiveWorkout()
        }
    }

    fun addRestTime(seconds: Int = 15) {
        restTimer.addTime(seconds)
    }

    fun skipRest() {
        restTimer.skip()
    }

    fun logSetManually() {
        synchronized(lock) {
            if (!planLoaded || _state.value.isResting || _state.value.recap != null) return
            val reps = stateMachine.completedReps
            if (reps < 1) return
            completeSet(reps)
        }
    }

    fun endSession() {
        viewModelScope.launch {
            if (!_state.value.planLoaded || _state.value.recap != null) return@launch
            val snapshot = synchronized(lock) {
                val current = _state.value
                val all = setsByExercise.values.flatten().toMutableList()
                if (stateMachine.completedReps > 0) {
                    val active = plan.getOrNull(currentIndex)
                    if (active != null) {
                        all += CompletedSet(
                            exerciseId = active.exerciseId,
                            reps = stateMachine.completedReps,
                            weightKg = current.weightKg,
                            romPercent = if (setRomCount > 0) {
                                setRomSum / setRomCount
                            } else {
                                stateMachine.currentRomPercent
                            },
                            tempoLabel = repTempos.lastOrNull()?.label()
                                ?: active.tempoTarget.label,
                            formScore = current.formScore,
                            exerciseName = active.name,
                        )
                    }
                }
                accumulateFaultCounts()
                SessionSnapshot(
                    sets = all.toList(),
                    tempos = sessionTempos.toList(),
                    recurringFaults = sessionFaultCounts.toMap(),
                    tempoTarget = current.tempoTarget,
                    targetRomPercent = current.targetRomPercent,
                    historyKey = sessionHistoryKey(),
                    formScore = current.formScore,
                )
            }
            val sets = snapshot.sets
            val tempos = snapshot.tempos
            cancelRest()
            if (sets.isEmpty()) {
                // A quick workout with no logged sets must still be stoppable.
                // Show a recap and skip persistence: the outbox requires at
                // least one set and there are no metrics worth saving.
                val recap = SessionRecapGenerator.empty(workoutTitle)
                _state.update {
                    it.copy(
                        recap = recap,
                        isResting = false,
                        restSecondsRemaining = 0,
                        restProgress = 0f,
                    )
                }
                publishPresence(SquadPresenceStatus.IDLE)
                SquadRealtimeBus.clearActiveWorkout()
                voiceCoach.announce("Session ended. No sets were logged.")
                return@launch
            }

            val now = System.currentTimeMillis()
            val startedAt = sessionStartedAtMs.takeIf { it > 0L } ?: now
            val durationSeconds = ((now - startedAt) / 1_000L).coerceAtLeast(0L)
            var newPr = false
            SessionSummaryBuilder.byExercise(sets).forEach { summary ->
                val previous = workoutDao.findPersonalRecord(userId, summary.exerciseId)
                val isRecord = PersonalRecordMath.isNewRecord(
                    previous = previous,
                    topWeightKg = summary.topWeightKg,
                    estimated1Rm = summary.estimated1RmKg,
                )
                if (previous == null || isRecord) {
                    workoutDao.upsertPersonalRecord(
                        PersonalRecordMath.merge(
                            previous = previous,
                            userId = userId,
                            exerciseId = summary.exerciseId,
                            topWeightKg = summary.topWeightKg,
                            topReps = summary.topReps,
                            estimated1Rm = summary.estimated1RmKg,
                            achievedAtMillis = now,
                            newId = UUID.randomUUID().toString(),
                        ),
                    )
                }
                if (isRecord) newPr = true
            }

            val metrics = SessionSummaryBuilder.metrics(
                title = workoutTitle,
                sets = sets,
                tempos = tempos,
                formScore = snapshot.formScore,
                recurringFaults = snapshot.recurringFaults,
                targetRomPercent = snapshot.targetRomPercent,
                tempoTarget = snapshot.tempoTarget,
            )
            val historyKey = snapshot.historyKey
            val previousSession = historyStore.previous(userId, historyKey)
            historyStore.save(userId, historyKey, metrics)
            val recap = SessionRecapGenerator.generate(metrics, previousSession, newPr)

            // Offline-first: Room is the source of truth and the outbox entry
            // lets SyncWorker flush one batched payload per session to D1.
            // Stealth mode strips the squad id before the payload leaves the
            // device, so a completed workout is never attributed to a squad.
            val squadId = SquadRealtimeBus.context.value
                .takeIf { !it.stealthMode }
                ?.squadId
                ?.takeIf { it.isNotBlank() }
            val built = SessionOutboxBuilder.build(
                userId = userId,
                sessionId = UUID.randomUUID().toString(),
                title = workoutTitle,
                startedAt = startedAt,
                endedAt = now,
                durationSeconds = durationSeconds,
                squadId = squadId,
                sets = sets.map {
                    SessionSetInput(
                        exerciseId = it.exerciseId,
                        reps = it.reps,
                        weightKg = it.weightKg,
                        romPercent = it.romPercent,
                        tempoLabel = it.tempoLabel,
                        formScore = it.formScore,
                    )
                },
                avgFormScore = sets.map { it.formScore }.average(),
                aiRecapText = recap.shareText,
                createdAt = now,
            )
            workoutDao.saveCompletedSession(built.session, built.outboxEntry)
            scheduledWorkoutId?.let { trainingDao.markScheduledCompleted(it, userId) }
            reminderScheduler.reconcileNow(userId)
            syncScheduler.syncNow()

            _state.update {
                it.copy(
                    recap = recap,
                    isResting = false,
                    restSecondsRemaining = 0,
                    restProgress = 1f,
                    totalSets = sets.size,
                    queue = queueItems(),
                )
            }
            publishPresence(SquadPresenceStatus.IDLE)
            SquadRealtimeBus.clearActiveWorkout()
            voiceCoach.announce("Session complete. Nice work.")
        }
    }

    fun toggleMusic() = musicController.togglePlayPause()

    fun nextTrack() = musicController.next()

    override fun onCleared() {
        super.onCleared()
        publishPresence(SquadPresenceStatus.IDLE)
        SquadRealtimeBus.clearActiveWorkout()
        voiceCoach.shutdown()
    }

    private suspend fun loadWorkout(request: String) {
        val scheduled = if (request == TODAY_SENTINEL) {
            trainingDao.scheduledForDay(userId, LocalDate.now().toEpochDay())
                .firstOrNull { !it.isCompleted && !it.isRestDay }
        } else {
            trainingDao.findScheduled(request)
        }

        if (scheduled == null || scheduled.userId != userId) {
            synchronized(lock) {
                planLoaded = true
                _state.update {
                    it.copy(
                        planLoaded = true,
                        planNotice = "No scheduled session found. Quick workout loaded.",
                    )
                }
            }
            cachePersonalRecords(plan)
            publishActiveWorkout()
            publishPresence(SquadPresenceStatus.WORKING_OUT)
            return
        }
        loadScheduled(scheduled)
    }

    private suspend fun loadScheduled(scheduled: ScheduledWorkoutEntity) {
        val resolved = resolvePlan(WorkoutPlanCodec.decode(scheduled.exercisesJson))
        if (resolved.isEmpty()) {
            synchronized(lock) {
                planLocked = false
                planLoaded = true
                _state.update {
                    it.copy(
                        planLoaded = true,
                        planNotice = "This session has no exercises. Quick workout loaded.",
                    )
                }
            }
            cachePersonalRecords(plan)
            publishActiveWorkout()
            publishPresence(SquadPresenceStatus.WORKING_OUT)
            return
        }

        synchronized(lock) {
            workoutTitle = scheduled.title
            scheduledWorkoutId = scheduled.id
            planLocked = true
            plan = resolved
            currentIndex = 0
            planLoaded = true
            pendingAdvance = false
            setsByExercise.clear()
            sessionTempos.clear()
            faultDetector = FormFaultDetector()
            sessionFaultCounts.clear()
            applyActiveExercise(0)
            _state.update {
                it.copy(
                    workoutTitle = workoutTitle,
                    planLoaded = true,
                    planNotice = null,
                )
            }
        }
        cachePersonalRecords(resolved)
        publishActiveWorkout()
        publishPresence(SquadPresenceStatus.WORKING_OUT)
        voiceCoach.announce("${scheduled.title}. ${resolved.size} exercises.")
    }

    private suspend fun loadHostSession(squadId: String) {
        val session = socialDao.findHostSession(squadId)
        if (session == null) {
            synchronized(lock) {
                planLocked = false
                planLoaded = true
                _state.update {
                    it.copy(
                        planLoaded = true,
                        planNotice = "No group session found. Quick workout loaded.",
                    )
                }
            }
            cachePersonalRecords(plan)
            publishActiveWorkout()
            publishPresence(SquadPresenceStatus.WORKING_OUT)
            return
        }
        val queue = WorkoutPlanCodec.decode(session.queueJson)
        val resolved = resolvePlan(queue)
        if (resolved.isEmpty()) {
            synchronized(lock) {
                planLocked = false
                planLoaded = true
                _state.update {
                    it.copy(
                        planLoaded = true,
                        planNotice = "The group queue is empty. Quick workout loaded.",
                    )
                }
            }
            cachePersonalRecords(plan)
            publishActiveWorkout()
            publishPresence(SquadPresenceStatus.WORKING_OUT)
            return
        }

        synchronized(lock) {
            workoutTitle = "Group workout"
            scheduledWorkoutId = null
            planLocked = true
            plan = resolved
            currentIndex = 0
            planLoaded = true
            pendingAdvance = false
            setsByExercise.clear()
            sessionTempos.clear()
            faultDetector = FormFaultDetector()
            sessionFaultCounts.clear()
            applyActiveExercise(0)
            _state.update {
                it.copy(
                    workoutTitle = workoutTitle,
                    planLoaded = true,
                    planNotice = null,
                )
            }
        }
        cachePersonalRecords(resolved)
        publishActiveWorkout()
        publishPresence(SquadPresenceStatus.WORKING_OUT)
        voiceCoach.announce("Group workout. ${resolved.size} exercises.")
    }

    private suspend fun resolvePlan(planned: List<PlannedExercise>): List<ActiveExercise> {
        if (planned.isEmpty()) return emptyList()
        val catalog = ExerciseCatalog.exercises.associateBy { it.id }
        val fromRoom = trainingDao.findExercisesByIds(planned.map { it.exerciseId })
            .associateBy { it.id }
        return planned.mapNotNull { item ->
            val exercise = fromRoom[item.exerciseId]
                ?: catalog[item.exerciseId]
                ?: return@mapNotNull null
            ActiveExercise(
                exerciseId = exercise.id,
                name = exercise.name,
                kind = ExerciseKindMapping.forProfile(
                    exercise.kinematicProfileType,
                    exercise.primaryMuscle,
                ),
                targetSets = item.sets,
                targetReps = item.reps,
                weightKg = item.weightKg,
                restSeconds = item.restSeconds,
                tempoTarget = item.tempo,
            )
        }
    }

    private fun applyActiveExercise(index: Int, announce: Boolean = false) {
        val active = plan.getOrNull(index) ?: return
        currentIndex = index
        analyzer = analyzerFor(active.kind)
        stateMachine = ExerciseStateMachine(analyzer)
        restDetector = AutoSetRestDetector()
        cameraAssistant.reset()
        recognition.reset()
        formScoreTracker.reset()
        accumulateFaultCounts()
        faultDetector = FormFaultDetector()
        repTempos.clear()
        setRomSum = 0f
        setRomCount = 0
        formCue = null

        val completed = setsByExercise[active.exerciseId]?.size ?: 0
        _state.update {
            it.copy(
                workoutTitle = workoutTitle,
                exerciseName = active.name,
                kind = active.kind,
                reps = 0,
                sets = completed,
                targetSets = active.targetSets,
                totalSets = setsByExercise.values.sumOf { sets -> sets.size },
                targetReps = active.targetReps,
                weightKg = active.weightKg,
                restSeconds = active.restSeconds,
                tempoTarget = active.tempoTarget,
                tempoLabel = active.tempoTarget.label,
                exerciseIndex = index,
                exerciseCount = plan.size,
                queue = queueItems(),
                planLoaded = planLoaded,
                phase = RepPhase.TOP_READY,
                romPercent = 0f,
                angle = null,
                targetAngle = analyzer.bottomAngle,
                formCue = null,
                formScore = formScoreTracker.score,
                detectedKind = null,
                detectedPattern = null,
            )
        }
        if (announce) {
            voiceCoach.announce("${active.name}. ${active.targetSets} sets of ${active.targetReps}.")
        }
    }

    private fun applyAnalyzerKind(
        kind: ExerciseKind,
        detected: Boolean = false,
        pattern: ExercisePattern? = null,
    ) {
        analyzer = analyzerFor(kind)
        stateMachine = ExerciseStateMachine(analyzer)
        restDetector = AutoSetRestDetector()
        cameraAssistant.reset()
        recognition.reset()
        formScoreTracker.reset()
        accumulateFaultCounts()
        faultDetector = FormFaultDetector()
        repTempos.clear()
        setRomSum = 0f
        setRomCount = 0
        formCue = null
        _state.update {
            it.copy(
                kind = kind,
                reps = 0,
                phase = RepPhase.TOP_READY,
                romPercent = 0f,
                angle = null,
                targetAngle = analyzer.bottomAngle,
                formCue = null,
                formScore = formScoreTracker.score,
                detectedKind = if (detected) kind else null,
                detectedPattern = if (detected) pattern else null,
            )
        }
    }

    private fun applyDetectedKind(kind: ExerciseKind, pattern: ExercisePattern) {
        if (planLocked) {
            applyAnalyzerKind(kind, detected = true, pattern = pattern)
        } else {
            switchQuickKind(kind, detected = true, pattern = pattern)
        }
    }

    private fun switchQuickKind(
        kind: ExerciseKind,
        detected: Boolean = false,
        pattern: ExercisePattern? = null,
    ) {
        planLocked = false
        scheduledWorkoutId = null
        plan = listOf(quickExercise(kind))
        currentIndex = 0
        applyActiveExercise(0)
        cachePersonalRecords(plan)
        publishActiveWorkout()
        if (detected) {
            _state.update {
                it.copy(
                    detectedKind = kind,
                    detectedPattern = pattern,
                )
            }
        }
    }

    private fun maybeAutoSet(frame: PoseFrame) {
        val current = _state.value
        if (!current.planLoaded || current.isResting || current.recap != null) return
        val event = restDetector.update(frame, stateMachine.completedReps)
        if (event != null) completeSet(event.reps)
    }

    private fun completeSet(reps: Int) {
        if (reps < 1 || !planLoaded) return
        val active = plan.getOrNull(currentIndex) ?: return
        val rom = if (setRomCount > 0) setRomSum / setRomCount else 0f
        val set = CompletedSet(
            exerciseId = active.exerciseId,
            reps = reps,
            weightKg = _state.value.weightKg,
            romPercent = rom,
            tempoLabel = repTempos.lastOrNull()?.label() ?: active.tempoTarget.label,
            formScore = _state.value.formScore,
            exerciseName = active.name,
        )
        val exerciseSets = setsByExercise.getOrPut(active.exerciseId) { mutableListOf() }
        exerciseSets += set
        val completedForExercise = exerciseSets.size
        val totalCompleted = setsByExercise.values.sumOf { it.size }
        val reachedTarget = completedForExercise >= active.targetSets
        val hasNext = currentIndex < plan.lastIndex
        val nextName = plan.getOrNull(currentIndex + 1)?.name
        pendingAdvance = reachedTarget && hasNext

        val previous = personalRecordCache[active.exerciseId]?.record
        val isPr = PersonalRecordMath.isNewRecord(
            previous = previous,
            topWeightKg = set.weightKg,
            estimated1Rm = PersonalRecordMath.estimateOneRepMax(set.weightKg, reps),
        )
        if (isPr) {
            personalRecordCache[active.exerciseId] = RecordCacheEntry(
                PersonalRecordMath.merge(
                    previous = previous,
                    userId = userId,
                    exerciseId = active.exerciseId,
                    topWeightKg = set.weightKg,
                    topReps = reps,
                    estimated1Rm = PersonalRecordMath.estimateOneRepMax(set.weightKg, reps),
                    achievedAtMillis = System.currentTimeMillis(),
                    newId = UUID.randomUUID().toString(),
                ),
            )
        }
        _state.update {
            it.copy(
                sets = completedForExercise,
                totalSets = totalCompleted,
                reps = 0,
                phase = RepPhase.TOP_READY,
                romPercent = 0f,
                formCue = null,
                restLabel = restLabel(reachedTarget, hasNext, completedForExercise, nextName),
                lastSetWasPr = isPr,
                prEventId = if (isPr) it.prEventId + 1 else it.prEventId,
                queue = queueItems(),
            )
        }
        SquadRealtimeBus.publish(
            SquadRealtimeCommand.LiveSet(
                exerciseId = active.exerciseId,
                setIndex = completedForExercise - 1,
                reps = reps,
                weightKg = set.weightKg,
                isPr = isPr,
            ),
        )
        resetTracking()

        when {
            pendingAdvance && nextName != null ->
                voiceCoach.announce("Set logged. $reps reps. $nextName is next after rest.")
            reachedTarget && !hasNext ->
                voiceCoach.announce("Set logged. $reps reps. Final set complete. End the session when ready.")
            else ->
                voiceCoach.announce("Set logged. $reps reps. Rest ${active.restSeconds} seconds.")
        }
        if (shouldStartRestAfterSet(reachedTarget, hasNext)) {
            startRest(active.restSeconds)
        }
    }

    private fun resetTracking() {
        accumulateFaultCounts()
        stateMachine = ExerciseStateMachine(analyzer)
        faultDetector.reset()
        restDetector.reset()
        repTempos.clear()
        setRomSum = 0f
        setRomCount = 0
        formCue = null
    }

    private fun startRest(seconds: Int) {
        publishPresence(SquadPresenceStatus.RESTING)
        restTimer.start(seconds)
    }

    /** Applies workout-side effects after the app-scoped controller finishes. */
    private fun finishRest(announceCompletion: Boolean) {
        val advanceTo = if (pendingAdvance) currentIndex + 1 else null
        pendingAdvance = false
        _state.update {
            it.copy(
                isResting = false,
                restSecondsRemaining = 0,
                restProgress = if (announceCompletion) 1f else 0f,
                reps = 0,
                phase = RepPhase.TOP_READY,
                romPercent = 0f,
            )
        }
        if (advanceTo != null && advanceTo in plan.indices) {
            applyActiveExercise(advanceTo, announce = true)
        } else {
            // The next set starts with clean rep, fault, score, and recognition state.
            resetTracking()
            recognition.reset()
            formScoreTracker.reset()
            if (announceCompletion) {
                voiceCoach.announce("Rest complete. Next set.")
            }
        }
        if (!announceCompletion) {
            voiceCoach.announce("Rest skipped.")
        }
        publishPresence(SquadPresenceStatus.WORKING_OUT)
    }

    private fun cancelRest() {
        restTimer.clear()
        _state.update {
            it.copy(isResting = false, restSecondsRemaining = 0, restProgress = 0f)
        }
    }

    private fun scheduleCueClear() {
        cueClearJob?.cancel()
        cueClearJob = viewModelScope.launch {
            delay(2_500L)
            formCue = null
            _state.update { it.copy(formCue = null) }
        }
    }

    private fun queueItems(): List<CoachQueueItem> = plan.mapIndexed { index, active ->
        CoachQueueItem(
            exerciseId = active.exerciseId,
            name = active.name,
            targetSets = active.targetSets,
            completedSets = setsByExercise[active.exerciseId]?.size ?: 0,
            isCurrent = index == currentIndex,
        )
    }

    private fun sessionHistoryKey(): String = scheduledWorkoutId
        ?.let(SessionHistoryKey::scheduled)
        ?: SessionHistoryKey.quick((setsByExercise.keys + plan.map { it.exerciseId }).toList())

    private fun publishActiveWorkout() {
        val planned = plan.map { exercise ->
            PlannedExercise(
                exerciseId = exercise.exerciseId,
                sets = exercise.targetSets,
                reps = exercise.targetReps,
                weightKg = exercise.weightKg,
                restSeconds = exercise.restSeconds,
                tempo = exercise.tempoTarget,
            )
        }
        SquadRealtimeBus.setActiveWorkout(
            ActiveWorkoutPlan(
                title = workoutTitle,
                exercisesJson = WorkoutPlanCodec.encode(planned),
            ),
        )
    }

    private fun publishPresence(status: SquadPresenceStatus) {
        SquadRealtimeBus.publish(SquadRealtimeCommand.Presence(status))
    }

    private fun cachePersonalRecords(exercises: List<ActiveExercise>) {
        viewModelScope.launch {
            exercises.forEach { exercise ->
                personalRecordCache[exercise.exerciseId] = RecordCacheEntry(
                    workoutDao.findPersonalRecord(userId, exercise.exerciseId),
                )
            }
        }
    }

    private fun accumulateFaultCounts() {
        faultDetector.faultCounts.forEach { (fault, count) ->
            sessionFaultCounts.merge(fault, count, Int::plus)
        }
    }

    private fun quickExercise(kind: ExerciseKind): ActiveExercise {
        val info = exerciseInfo(kind)
        return ActiveExercise(
            exerciseId = info.second,
            name = info.first,
            kind = kind,
            targetSets = 3,
            targetReps = 8,
            weightKg = 60.0,
            restSeconds = REST_SECONDS,
            tempoTarget = TempoTarget.DEFAULT,
        )
    }

    private fun exerciseInfo(kind: ExerciseKind): Pair<String, String> = when (kind) {
        ExerciseKind.SQUAT -> "Back Squat" to "ex_back_squat"
        ExerciseKind.HINGE -> "Romanian Deadlift" to "ex_rdl"
        ExerciseKind.PUSH -> "Bench Press" to "ex_bench_press"
        ExerciseKind.PULL -> "Pull-Up" to "ex_pull_up"
        ExerciseKind.CURL_RAISE -> "Bicep Curl" to "ex_bicep_curl"
        ExerciseKind.UNKNOWN -> "Quick Workout" to "ex_back_squat"
    }

    companion object {
        const val REST_SECONDS = 90
        const val TODAY_SENTINEL = "today"
        const val HOST_SESSION_PREFIX = "squad:"
        private val TEMPO_PRESETS = listOf(
            TempoTarget(2, 1, 1),
            TempoTarget(3, 1, 1),
            TempoTarget(4, 1, 1),
            TempoTarget(3, 1, 2),
            TempoTarget(4, 2, 2),
        )
    }
}
