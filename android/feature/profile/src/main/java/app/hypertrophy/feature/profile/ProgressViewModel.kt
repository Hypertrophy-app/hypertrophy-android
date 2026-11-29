package app.hypertrophy.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.hypertrophy.core.data.catalog.ExerciseCatalog
import app.hypertrophy.core.data.local.TrainingDao
import app.hypertrophy.core.data.local.WorkoutDao
import app.hypertrophy.core.data.network.AuthSessionStore
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProgressUiState(
    val period: ProgressPeriod = ProgressPeriod.WEEK,
    val history: List<HistoryEntry> = emptyList(),
    val buckets: List<ProgressBucket> = emptyList(),
    val report: ProgressReport? = null,
    val muscleActivity: List<MuscleActivity> = emptyList(),
    val statistics: WorkoutStatistics = WorkoutStatistics(0, 0.0, 0, 0, 0L, 0, 0.0, 0.0),
    val badges: List<BadgeState> = emptyList(),
)

@HiltViewModel
class ProgressViewModel @Inject constructor(
    private val workoutDao: WorkoutDao,
    private val trainingDao: TrainingDao,
) : ViewModel() {
    private val userId: String = AuthSessionStore.requireUserId
    private val period = MutableStateFlow(ProgressPeriod.WEEK)
    private val nowMillis = System.currentTimeMillis()

    private val exerciseMap = trainingDao
        .searchExercises(query = null, muscle = null, equipment = null)
        .map { exercises -> exercises.associateBy { it.id } }

    val state: StateFlow<ProgressUiState> = combine(
        workoutDao.observeSessions(userId),
        workoutDao.observePersonalRecordBoard(userId, limit = 50),
        exerciseMap,
        trainingDao.observeBadges(userId),
        period,
    ) { sessions, prs, exercises, persistedBadges, selectedPeriod ->
        val buckets = ProgressInsights.buckets(
            sessions = sessions,
            period = selectedPeriod,
            count = 8,
            nowMillis = nowMillis,
        )
        val currentStart = buckets.firstOrNull()?.startMillis ?: 0L
        val currentSessions = sessions.filter { it.createdAt >= currentStart }
        val activity = ProgressInsights.muscleActivity(sessions, exercises, currentStart)
        val totals = ProfileInsights.totals(sessions, LocalDate.now().toEpochDay())
        val unlocked = persistedBadges.associate { it.badgeCode to it.unlockedAt }
        ProgressUiState(
            period = selectedPeriod,
            history = ProgressInsights.history(sessions, exercises),
            buckets = buckets,
            report = ProgressInsights.report(
                current = buckets.firstOrNull(),
                previous = buckets.getOrNull(1),
                activity = activity,
                exerciseOptions = ProfileInsights.exerciseOptions(currentSessions, exercises),
            ),
            muscleActivity = activity,
            statistics = ProgressInsights.statistics(sessions, prs),
            badges = ProfileInsights.badges(totals, prs, unlocked),
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        ProgressUiState(),
    )

    init {
        viewModelScope.launch {
            if (trainingDao.countExercises() == 0) {
                trainingDao.upsertExercises(ExerciseCatalog.exercises)
            }
        }
    }

    fun selectPeriod(value: ProgressPeriod) {
        period.value = value
    }
}
