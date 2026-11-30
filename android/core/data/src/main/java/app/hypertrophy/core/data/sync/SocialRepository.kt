package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.HostSessionEntity
import app.hypertrophy.core.data.local.SocialDao
import app.hypertrophy.core.data.local.SquadActivityEntity
import app.hypertrophy.core.data.local.SquadMessageEntity
import app.hypertrophy.core.data.local.WorkoutInvitationEntity
import app.hypertrophy.core.data.network.TokenProvider
import app.hypertrophy.core.data.remote.HypertrophyApi
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.appendPathSegments
import io.ktor.http.isSuccess
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class SocialMessageDto(
    val id: String,
    val squadId: String,
    val userId: String,
    val body: String,
    val createdAt: Long,
    val isSystem: Boolean = false,
)

@Serializable
data class SocialActivityDto(
    val id: String,
    val squadId: String,
    val userId: String,
    val type: String,
    val title: String,
    val body: String,
    val payloadJson: String = "{}",
    val createdAt: Long,
)

@Serializable
data class WorkoutInvitationDto(
    val id: String,
    val squadId: String,
    val fromUserId: String,
    val toUserId: String,
    val title: String,
    val note: String? = null,
    val exercisesJson: String,
    val status: String = "pending",
    val createdAt: Long,
    val expiresAt: Long,
    val respondedAt: Long? = null,
)

@Serializable
data class HostExerciseDto(
    val exerciseId: String,
    val sets: Int,
    val reps: Int,
    val restSeconds: Int,
)

@Serializable
data class HostSessionDto(
    val hostUserId: String,
    val queue: List<HostExerciseDto> = emptyList(),
    val restSeconds: Int = 90,
    val startedAt: Long? = null,
    val createdAt: Long,
)

@Serializable
data class SocialSnapshotDto(
    val messages: List<SocialMessageDto> = emptyList(),
    val activities: List<SocialActivityDto> = emptyList(),
    val invitations: List<WorkoutInvitationDto> = emptyList(),
    val session: HostSessionDto? = null,
)

data class SocialRefreshResult(
    val newActivities: List<SquadActivityEntity> = emptyList(),
)

/**
 * Network boundary for Phase 5. The snapshot is written to Room before this
 * returns; callers may use [SocialRefreshResult.newActivities] only to raise a
 * local notification, never to render state directly.
 */
@Singleton
class SocialRepository @Inject constructor(
    private val dao: SocialDao,
    private val httpClient: HttpClient,
    private val tokenProvider: TokenProvider,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun refresh(squadId: String, userId: String): Result<SocialRefreshResult> = runCatching {
        if (tokenProvider.currentToken().isNullOrBlank()) {
            return@runCatching SocialRefreshResult()
        }

        val response = httpClient.get("${HypertrophyApi.BASE_URL}/api") {
            url {
                appendPathSegments("squads", squadId, "social")
            }
        }
        if (!response.status.isSuccess()) {
            error("social_refresh_failed_${response.status.value}")
        }
        val snapshot = response.body<SocialSnapshotDto>()

        dao.upsertMessages(
            snapshot.messages.map { message ->
                SquadMessageEntity(
                    id = message.id,
                    squadId = message.squadId.ifBlank { squadId },
                    userId = message.userId,
                    body = message.body,
                    createdAt = message.createdAt,
                    isSystem = message.isSystem || message.userId == "system",
                )
            },
        )

        val existingIds = snapshot.activities
            .map { it.id }
            .takeIf { it.isNotEmpty() }
            ?.let { dao.existingActivityIds(it) }
            ?.toSet()
            ?: emptySet()
        val newActivities = snapshot.activities
            .filter { it.id !in existingIds }
            .map { activity -> activity.toEntity(squadId) }
        if (newActivities.isNotEmpty()) {
            dao.insertActivities(newActivities)
        }

        dao.upsertInvitations(
            snapshot.invitations.map { invitation -> invitation.toEntity(squadId) },
        )

        snapshot.session?.let { session ->
            dao.upsertHostSession(
                HostSessionEntity(
                    squadId = squadId,
                    hostUserId = session.hostUserId,
                    queueJson = json.encodeToString(session.queue),
                    restSeconds = session.restSeconds,
                    startedAt = session.startedAt,
                    createdAt = session.createdAt,
                ),
            )
        }

        SocialRefreshResult(newActivities = newActivities)
    }

    private fun SocialActivityDto.toEntity(squadId: String) = SquadActivityEntity(
        id = id,
        // The server's squad id is authoritative; the requested id is only a fallback for
        // older payloads that omitted it.
        squadId = this.squadId.ifBlank { squadId },
        userId = userId,
        type = type,
        title = title,
        body = body,
        payloadJson = payloadJson,
        createdAt = createdAt,
        isRead = false,
    )

    private fun WorkoutInvitationDto.toEntity(squadId: String) = WorkoutInvitationEntity(
        id = id,
        squadId = this.squadId.ifBlank { squadId },
        fromUserId = fromUserId,
        toUserId = toUserId,
        title = title,
        note = note,
        exercisesJson = exercisesJson,
        status = status,
        createdAt = createdAt,
        expiresAt = expiresAt,
        respondedAt = respondedAt,
    )
}
