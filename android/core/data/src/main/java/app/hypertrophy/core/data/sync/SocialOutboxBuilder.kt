package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.SyncOutboxEntity
import app.hypertrophy.core.data.local.WorkoutInvitationEntity
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PrivacySyncPayload(
    val stealthMode: Boolean,
    val updatedAt: Long,
)

@Serializable
data class WorkoutInvitationSyncPayload(
    val id: String,
    val squadId: String,
    val toUserId: String,
    val title: String,
    val note: String? = null,
    val exercisesJson: String,
    val createdAt: Long,
    val expiresAt: Long,
)

@Serializable
data class InvitationResponseSyncPayload(
    val id: String,
    val invitationId: String,
    val response: String,
    val respondedAt: Long,
)

/** Builds idempotent outbox rows for privacy and workout invitations. */
object SocialOutboxBuilder {
    const val PRIVACY_ENTITY = "privacy_settings"
    const val INVITATION_ENTITY = "workout_invitation"
    const val INVITATION_RESPONSE_ENTITY = "invitation_response"

    private val json = Json {
        encodeDefaults = true
        explicitNulls = false
    }

    fun privacy(
        userId: String,
        stealthMode: Boolean,
        updatedAt: Long = System.currentTimeMillis(),
    ): SyncOutboxEntity = SyncOutboxEntity(
        id = UUID.randomUUID().toString(),
        userId = userId,
        entityType = PRIVACY_ENTITY,
        entityId = userId,
        operation = "update",
        payloadJson = json.encodeToString(
            PrivacySyncPayload(stealthMode = stealthMode, updatedAt = updatedAt),
        ),
        createdAt = updatedAt,
    )

    fun invitation(
        userId: String,
        invitation: WorkoutInvitationEntity,
    ): SyncOutboxEntity = SyncOutboxEntity(
        id = UUID.randomUUID().toString(),
        userId = userId,
        entityType = INVITATION_ENTITY,
        entityId = invitation.id,
        operation = "create",
        payloadJson = json.encodeToString(
            WorkoutInvitationSyncPayload(
                id = invitation.id,
                squadId = invitation.squadId,
                toUserId = invitation.toUserId,
                title = invitation.title,
                note = invitation.note,
                exercisesJson = invitation.exercisesJson,
                createdAt = invitation.createdAt,
                expiresAt = invitation.expiresAt,
            ),
        ),
        createdAt = invitation.createdAt,
    )

    fun invitationResponse(
        userId: String,
        invitationId: String,
        response: String,
        respondedAt: Long = System.currentTimeMillis(),
    ): SyncOutboxEntity = SyncOutboxEntity(
        id = UUID.randomUUID().toString(),
        userId = userId,
        entityType = INVITATION_RESPONSE_ENTITY,
        entityId = invitationId,
        operation = "update",
        payloadJson = json.encodeToString(
            InvitationResponseSyncPayload(
                id = UUID.randomUUID().toString(),
                invitationId = invitationId,
                response = response,
                respondedAt = respondedAt,
            ),
        ),
        createdAt = respondedAt,
    )
}
