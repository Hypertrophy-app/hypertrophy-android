package app.hypertrophy.feature.squad

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.hypertrophy.core.data.local.GamificationDao
import app.hypertrophy.core.data.local.SquadDao
import app.hypertrophy.core.data.local.TrainingDao
import app.hypertrophy.core.data.local.WorkoutDao
import app.hypertrophy.core.data.network.AuthSessionStore
import app.hypertrophy.core.data.sync.GamificationOutboxBuilder
import app.hypertrophy.core.data.sync.GamificationRepository
import app.hypertrophy.core.data.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GamificationUiState(
    val squadId: String = "",
    val weekKey: String = "",
    val challenges: List<ChallengeUi> = emptyList(),
    val goals: List<GroupGoalUi> = emptyList(),
    val battles: List<BattleUi> = emptyList(),
    val rankings: List<app.hypertrophy.core.data.local.WeeklyRankingEntity> = emptyList(),
    val milestones: List<MilestoneEvent> = emptyList(),
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val isCreatingChallenge: Boolean = false,
    val isCreatingGoal: Boolean = false,
    val isCreatingBattle: Boolean = false,
)

private data class CompetitionRows(
    val challenges: List<app.hypertrophy.core.data.local.ChallengeEntity>,
    val challengeProgress: List<app.hypertrophy.core.data.local.ChallengeProgressEntity>,
    val goals: List<app.hypertrophy.core.data.local.GroupGoalEntity>,
    val goalProgress: List<app.hypertrophy.core.data.local.GroupGoalProgressEntity>,
    val battles: List<app.hypertrophy.core.data.local.BattleEntity>,
)

private data class SocialRows(
    val rankings: List<app.hypertrophy.core.data.local.WeeklyRankingEntity>,
    val members: List<app.hypertrophy.core.data.local.SquadMemberEntity>,
    val sessions: List<app.hypertrophy.core.data.local.WorkoutSessionEntity>,
    val records: List<app.hypertrophy.core.data.local.PersonalRecordEntity>,
    val badges: List<app.hypertrophy.core.data.local.UserBadgeEntity>,
)

/** Room-only UI state for squad challenges, goals, battles, rankings, and milestones. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GamificationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val gamificationDao: GamificationDao,
    private val gamificationRepository: GamificationRepository,
    private val squadDao: SquadDao,
    private val workoutDao: WorkoutDao,
    private val trainingDao: TrainingDao,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {
    private val userId: String = AuthSessionStore.requireUserId
    private val squadId: String = savedStateHandle.get<String>("squadId").orEmpty()
    private val weekKey = MutableStateFlow(GamificationInsights.isoWeekKey(System.currentTimeMillis()))

    private val _state = MutableStateFlow(
        GamificationUiState(
            squadId = squadId,
            weekKey = weekKey.value,
        ),
    )
    val state: StateFlow<GamificationUiState> = _state.asStateFlow()

    init {
        val competition = combine(
            gamificationDao.observeChallenges(squadId),
            gamificationDao.observeChallengeProgressForSquad(squadId),
            gamificationDao.observeGroupGoals(squadId),
            gamificationDao.observeGroupGoalProgressForSquad(squadId),
            gamificationDao.observeBattles(squadId),
        ) { challenges, challengeProgress, goals, goalProgress, battles ->
            CompetitionRows(challenges, challengeProgress, goals, goalProgress, battles)
        }
        val social = combine(
            weekKey.flatMapLatest { key -> gamificationDao.observeWeeklyRankings(squadId, key) },
            squadDao.observeSquadMembers(squadId),
            workoutDao.observeSessions(userId),
            workoutDao.observePersonalRecords(userId),
            trainingDao.observeBadges(userId),
        ) { rankings, members, sessions, records, badges ->
            SocialRows(rankings, members, sessions, records, badges)
        }

        viewModelScope.launch {
            combine(competition, social) { rows, people ->
                val challenges = GamificationInsights.challenges(
                    rows = rows.challenges,
                    cachedProgress = rows.challengeProgress,
                    sessions = people.sessions,
                    members = people.members,
                    userId = userId,
                )
                val goals = GamificationInsights.groupGoals(
                    rows = rows.goals,
                    cachedProgress = rows.goalProgress,
                    sessions = people.sessions,
                    members = people.members,
                )
                val battles = GamificationInsights.battles(
                    rows = rows.battles,
                    sessions = people.sessions,
                    members = people.members,
                    rankings = people.rankings,
                    nowMillis = System.currentTimeMillis(),
                )
                val milestones = GamificationInsights.milestones(
                    sessions = people.sessions,
                    records = people.records,
                    badges = people.badges,
                    challenges = challenges,
                    goals = goals,
                    battles = battles,
                    rankings = people.rankings,
                    members = people.members,
                    userId = userId,
                )
                GamificationUiState(
                    squadId = squadId,
                    weekKey = weekKey.value,
                    challenges = challenges,
                    goals = goals,
                    battles = battles,
                    rankings = people.rankings,
                    milestones = milestones,
                )
            }.collect { snapshot ->
                _state.update { current ->
                    snapshot.copy(
                        isRefreshing = current.isRefreshing,
                        error = current.error,
                        isCreatingChallenge = current.isCreatingChallenge,
                        isCreatingGoal = current.isCreatingGoal,
                        isCreatingBattle = current.isCreatingBattle,
                    )
                }
            }
        }
        refresh()
    }

    fun refresh() {
        if (squadId.isBlank()) return
        viewModelScope.launch {
            val currentWeekKey = GamificationInsights.isoWeekKey(System.currentTimeMillis())
            if (currentWeekKey != weekKey.value) {
                weekKey.value = currentWeekKey
                _state.update {
                    it.copy(
                        weekKey = currentWeekKey,
                        isRefreshing = true,
                        error = null,
                        isCreatingChallenge = false,
                        isCreatingGoal = false,
                        isCreatingBattle = false,
                    )
                }
            }
            _state.update { it.copy(isRefreshing = true, error = null) }
            val result = gamificationRepository.refresh(squadId, weekKey.value)
            result.onFailure { error ->
                _state.update { it.copy(error = error.message ?: "gamification refresh failed") }
            }
            _state.update { it.copy(isRefreshing = false) }
        }
    }

    fun createChallenge(title: String, metricKey: String, target: Long, days: Int) {
        if (_state.value.isCreatingChallenge) return
        _state.update { it.copy(isCreatingChallenge = true, error = null) }
        viewModelScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val built = GamificationOutboxBuilder.challenge(
                    userId = userId,
                    squadId = squadId,
                    title = title,
                    metricType = metricKey,
                    targetValue = target,
                    startsAt = now,
                    endsAt = now + days.toLong() * 86_400_000L,
                    createdAt = now,
                )
                gamificationDao.saveChallengeWithOutbox(built.challenge, built.outboxEntry)
            }.onSuccess {
                dispatchSync()
            }.onFailure { report(it) }
            _state.update { it.copy(isCreatingChallenge = false) }
        }
    }

    fun createGroupGoal(title: String, metricKey: String, target: Long, days: Int) {
        if (_state.value.isCreatingGoal) return
        _state.update { it.copy(isCreatingGoal = true, error = null) }
        viewModelScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val built = GamificationOutboxBuilder.groupGoal(
                    userId = userId,
                    squadId = squadId,
                    title = title,
                    metricType = metricKey,
                    targetValue = target,
                    startsAt = now,
                    endsAt = now + days.toLong() * 86_400_000L,
                    createdAt = now,
                )
                gamificationDao.saveGroupGoalWithOutbox(built.goal, built.outboxEntry)
            }.onSuccess {
                dispatchSync()
            }.onFailure { report(it) }
            _state.update { it.copy(isCreatingGoal = false) }
        }
    }

    fun createBattle(opponentId: String, metricKey: String, target: Long, days: Int) {
        if (_state.value.isCreatingBattle) return
        _state.update { it.copy(isCreatingBattle = true, error = null) }
        viewModelScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val built = GamificationOutboxBuilder.battle(
                    userId = userId,
                    squadId = squadId,
                    opponentId = opponentId,
                    metricType = metricKey,
                    targetValue = target,
                    startsAt = now,
                    endsAt = now + days.toLong() * 86_400_000L,
                    createdAt = now,
                )
                gamificationDao.saveBattleWithOutbox(built.battle, built.outboxEntry)
            }.onSuccess {
                dispatchSync()
            }.onFailure { report(it) }
            _state.update { it.copy(isCreatingBattle = false) }
        }
    }

    private fun dispatchSync() {
        syncScheduler.syncNow()
        viewModelScope.launch {
            gamificationRepository.refresh(squadId, weekKey.value)
        }
    }

    private fun report(error: Throwable) {
        _state.update { it.copy(error = error.message ?: "gamification write failed") }
    }
}
