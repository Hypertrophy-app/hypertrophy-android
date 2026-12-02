package app.hypertrophy.feature.today

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.hypertrophy.core.data.catalog.ExerciseCatalog
import app.hypertrophy.core.data.local.ChallengeEntity
import app.hypertrophy.core.data.local.ExerciseEntity
import app.hypertrophy.core.data.local.PersonalRecordWithExercise
import app.hypertrophy.core.data.local.ScheduledWorkoutEntity
import app.hypertrophy.core.data.local.TrainingDao
import app.hypertrophy.core.data.local.WorkoutDao
import app.hypertrophy.core.data.local.WorkoutSessionEntity
import app.hypertrophy.core.data.network.AuthSessionStore
import app.hypertrophy.core.data.squad.SquadLiveBus
import app.hypertrophy.core.data.squad.TeammateSetProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TodayUiState(
    val todayEpochDay: Long = LocalDate.now().toEpochDay(),
    val scheduled: List<ScheduledWorkoutEntity> = emptyList(),
    val week: WeekStats = WeekStats(sessions = 0, volumeKg = 0.0),
    val streakDays: Int = 0,
    val sessionsLast30Days: Int = 0,
    val sessionDays: Set<Long> = emptySet(),
    val personalRecords: List<PersonalRecordWithExercise> = emptyList(),
    val challenges: List<ChallengeEntity> = emptyList(),
    val muscleTraining: List<MuscleTraining> = emptyList(),
    val squadProgress: Map<String, TeammateSetProgress> = emptyMap(),
) {
    val activeChallenge: ChallengeEntity? get() = challenges.firstOrNull()
}

@HiltViewModel
class TodayViewModel @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val workoutDao: WorkoutDao,
    private val trainingDao: TrainingDao,
) : ViewModel() {
    private val userId: String = AuthSessionStore.requireUserId
    private val store = DashboardStore(dataStore, userId)

    val layout: StateFlow<DashboardLayout> = store.layout
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardLayout())

    private val todayEpochDay = MutableStateFlow(LocalDate.now().toEpochDay())
    private val todayEpoch: StateFlow<Long> = todayEpochDay.asStateFlow()
    private val historyWindowStart = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(90)

    // Room only re-evaluates the SQL filter when a table changes, so the challenge window is
    // refreshed on a slow tick instead of being frozen at ViewModel creation.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val activeChallenges = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(CHALLENGE_CLOCK_INTERVAL_MS)
        }
    }.flatMapLatest { now -> trainingDao.observeActiveChallenges(userId, now) }

    private val exerciseMap = trainingDao
        .searchExercises(query = null, muscle = null, equipment = null)
        .map { exercises -> exercises.associateBy(ExerciseEntity::id) }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scheduledForToday = todayEpoch.flatMapLatest { day ->
        trainingDao.observeScheduledForDay(userId, day)
    }

    private val rows = combine(
        scheduledForToday,
        activeChallenges,
        workoutDao.observeSessionsSince(userId, historyWindowStart),
        workoutDao.observePersonalRecordBoard(userId, limit = 4),
        workoutDao.observeSessionTimestamps(userId),
    ) { scheduled, challenges, sessions, records, timestamps ->
        TodayRows(
            scheduled = scheduled,
            challenges = challenges,
            sessions = sessions,
            records = records,
            timestamps = timestamps,
        )
    }

    val state: StateFlow<TodayUiState> = combine(
        todayEpoch,
        rows,
        exerciseMap,
        SquadLiveBus.teammateProgress,
    ) { day, todayRows, exercises, progress ->
        val base = buildBaseState(
            scheduled = todayRows.scheduled,
            challenges = todayRows.challenges,
            sessions = todayRows.sessions,
            records = todayRows.records,
            allSessionTimestamps = todayRows.timestamps,
            todayEpochDay = day,
        )
        base.state.copy(
            muscleTraining = TodayInsights.lastTrainedByMuscle(base.sessionsForMuscles, exercises),
            squadProgress = progress,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TodayUiState(todayEpochDay = todayEpochDay.value),
    )

    init {
        viewModelScope.launch {
            if (trainingDao.countExercises() == 0) {
                trainingDao.upsertExercises(ExerciseCatalog.exercises)
            }
            // A fresh install has no planned days. The schedule stays empty
            // until the user plans a workout; Today renders its empty state.
        }
        viewModelScope.launch {
            DashboardCollapseSignal.collapse.collect {
                store.setLayout(store.layout.first().collapseAll())
            }
        }
        viewModelScope.launch {
            while (isActive) {
                val epochDay = LocalDate.now().toEpochDay()
                if (epochDay != todayEpochDay.value) {
                    todayEpochDay.value = epochDay
                }
                delay(TODAY_CLOCK_INTERVAL_MS)
            }
        }
    }

    fun moveUp(card: TodayCard) {
        viewModelScope.launch { store.setLayout(layout.value.moveUp(card)) }
    }

    fun moveDown(card: TodayCard) {
        viewModelScope.launch { store.setLayout(layout.value.moveDown(card)) }
    }

    fun toggle(card: TodayCard) {
        viewModelScope.launch { store.setLayout(layout.value.toggle(card)) }
    }

    fun setVisible(card: TodayCard, isVisible: Boolean) {
        viewModelScope.launch { store.setLayout(layout.value.setVisible(card, isVisible)) }
    }

    fun toggleCollapsed(card: TodayCard) {
        viewModelScope.launch { store.setLayout(layout.value.toggleCollapsed(card)) }
    }

    fun expandAll() {
        viewModelScope.launch { store.setLayout(layout.value.expandAll()) }
    }

    private data class TodayRows(
        val scheduled: List<ScheduledWorkoutEntity>,
        val challenges: List<ChallengeEntity>,
        val sessions: List<WorkoutSessionEntity>,
        val records: List<PersonalRecordWithExercise>,
        val timestamps: List<Long>,
    )

    private data class BaseState(
        val state: TodayUiState,
        val sessionsForMuscles: List<WorkoutSessionEntity>,
    )

    private fun buildBaseState(
        scheduled: List<ScheduledWorkoutEntity>,
        challenges: List<ChallengeEntity>,
        sessions: List<WorkoutSessionEntity>,
        records: List<PersonalRecordWithExercise>,
        allSessionTimestamps: List<Long>,
        todayEpochDay: Long,
    ): BaseState {
        val sessionDays = allSessionTimestamps
            .map { TodayInsights.epochDayOf(it) }
            .toSet()
        val base = TodayUiState(
            todayEpochDay = todayEpochDay,
            scheduled = scheduled,
            week = TodayInsights.weekStats(sessions, todayEpochDay),
            streakDays = TodayInsights.streakDays(sessionDays, todayEpochDay),
            sessionsLast30Days = TodayInsights.sessionsInWindow(sessions, days = 30, todayEpochDay),
            sessionDays = sessionDays,
            personalRecords = records,
            challenges = challenges,
        )
        return BaseState(state = base, sessionsForMuscles = sessions)
    }

    private companion object {
        const val CHALLENGE_CLOCK_INTERVAL_MS = 30_000L
        const val TODAY_CLOCK_INTERVAL_MS = 30_000L
    }
}
