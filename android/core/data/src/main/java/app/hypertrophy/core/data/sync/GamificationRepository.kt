package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.BattleEntity
import app.hypertrophy.core.data.local.ChallengeEntity
import app.hypertrophy.core.data.local.ChallengeProgressEntity
import app.hypertrophy.core.data.local.GamificationDao
import app.hypertrophy.core.data.local.GroupGoalEntity
import app.hypertrophy.core.data.local.GroupGoalProgressEntity
import app.hypertrophy.core.data.local.WeeklyRankingEntity
import app.hypertrophy.core.data.network.TokenProvider
import app.hypertrophy.core.data.remote.HypertrophyApi
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.appendPathSegments
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class ChallengeProgressDto(
    val userId: String,
    val displayName: String,
    val progressValue: Double,
)

@Serializable
data class ChallengeSnapshotDto(
    val id: String,
    val squadId: String,
    val title: String,
    val metricType: String,
    val targetValue: Long,
    val startsAt: Long,
    val endsAt: Long,
    val createdAt: Long,
    val createdBy: String = "",
    val progress: List<ChallengeProgressDto> = emptyList(),
    val leader: ChallengeProgressDto? = null,
)

@Serializable
data class GroupGoalSnapshotDto(
    val id: String,
    val squadId: String,
    val title: String,
    val metricType: String,
    val targetValue: Long,
    val startsAt: Long,
    val endsAt: Long,
    val createdAt: Long,
    val createdBy: String = "",
    val progressValue: Double,
    val contributorCount: Int,
    val completed: Boolean,
)

@Serializable
data class BattleSnapshotDto(
    val id: String,
    val squadId: String,
    val challengerId: String,
    val opponentId: String,
    val metricType: String,
    val targetValue: Long,
    val startsAt: Long,
    val endsAt: Long,
    val createdAt: Long,
    val status: String,
    val winnerId: String? = null,
    val challengerProgress: Double,
    val opponentProgress: Double,
)

@Serializable
data class WeeklyRankingDto(
    val squadId: String,
    val weekKey: String,
    val userId: String,
    val displayName: String,
    val volumeKg: Double,
    val sessions: Int,
    val rank: Int,
)

@Serializable
data class GamificationSnapshotDto(
    val generatedAt: Long,
    val challenges: List<ChallengeSnapshotDto> = emptyList(),
    val groupGoals: List<GroupGoalSnapshotDto> = emptyList(),
    val battles: List<BattleSnapshotDto> = emptyList(),
    val rankings: List<WeeklyRankingDto> = emptyList(),
)

/**
 * The only network boundary for Phase 4. It fetches the server-computed
 * snapshot and immediately materialises it into Room; the UI observes Room flows
 * and never reads this response directly.
 */
@Singleton
class GamificationRepository @Inject constructor(
    private val dao: GamificationDao,
    private val httpClient: HttpClient,
    private val tokenProvider: TokenProvider,
) {
    suspend fun refresh(squadId: String, weekKey: String): Result<Unit> = runCatching {
        if (tokenProvider.currentToken().isNullOrBlank()) return@runCatching

        val response = httpClient.get("${HypertrophyApi.BASE_URL}/api") {
            url {
                appendPathSegments("squads", squadId, "gamification")
                parameters.append("weekKey", weekKey)
            }
        }
        if (!response.status.isSuccess()) {
            error("gamification_refresh_failed_${response.status.value}")
        }
        val snapshot = response.body<GamificationSnapshotDto>()
        val updatedAt = snapshot.generatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()

        dao.refreshGamification(
            squadId = squadId,
            challenges = snapshot.challenges.map { it.toEntity() },
            progress = snapshot.challenges.flatMap { challenge ->
                challenge.progress.map { row ->
                    ChallengeProgressEntity(
                        challengeId = challenge.id,
                        userId = row.userId,
                        displayName = row.displayName,
                        progressValue = row.progressValue,
                        updatedAt = updatedAt,
                        squadId = challenge.squadId,
                        createdAt = challenge.createdAt,
                    )
                }
            },
            goals = snapshot.groupGoals.map { it.toEntity() },
            goalProgress = snapshot.groupGoals.map { goal ->
                GroupGoalProgressEntity(
                    goalId = goal.id,
                    progressValue = goal.progressValue,
                    updatedAt = updatedAt,
                )
            },
            battles = snapshot.battles.map { it.toEntity() },
            rankings = snapshot.rankings.map { row ->
                WeeklyRankingEntity(
                    squadId = row.squadId,
                    weekKey = row.weekKey,
                    userId = row.userId,
                    displayName = row.displayName,
                    volumeKg = row.volumeKg,
                    sessions = row.sessions,
                    rank = row.rank,
                    updatedAt = updatedAt,
                )
            },
        )
    }

    private fun ChallengeSnapshotDto.toEntity() = ChallengeEntity(
        id = id,
        squadId = squadId,
        title = title,
        metricType = metricType,
        targetValue = targetValue,
        startsAt = startsAt,
        endsAt = endsAt,
        createdAt = createdAt,
        createdBy = createdBy,
    )

    private fun GroupGoalSnapshotDto.toEntity() = GroupGoalEntity(
        id = id,
        squadId = squadId,
        title = title,
        metricType = metricType,
        targetValue = targetValue,
        startsAt = startsAt,
        endsAt = endsAt,
        createdAt = createdAt,
        createdBy = createdBy,
    )

    private fun BattleSnapshotDto.toEntity() = BattleEntity(
        id = id,
        squadId = squadId,
        challengerId = challengerId,
        opponentId = opponentId,
        metricType = metricType,
        targetValue = targetValue,
        startsAt = startsAt,
        endsAt = endsAt,
        status = status,
        winnerId = winnerId,
        challengerProgress = challengerProgress,
        opponentProgress = opponentProgress,
        createdAt = createdAt,
    )
}
