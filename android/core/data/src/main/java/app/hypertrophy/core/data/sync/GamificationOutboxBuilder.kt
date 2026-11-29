package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.BattleEntity
import app.hypertrophy.core.data.local.ChallengeEntity
import app.hypertrophy.core.data.local.GroupGoalEntity
import app.hypertrophy.core.data.local.SyncOutboxEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

data class BuiltChallenge(
    val challenge: ChallengeEntity,
    val outboxEntry: SyncOutboxEntity,
)

data class BuiltGroupGoal(
    val goal: GroupGoalEntity,
    val outboxEntry: SyncOutboxEntity,
)

data class BuiltBattle(
    val battle: BattleEntity,
    val outboxEntry: SyncOutboxEntity,
)

@Serializable
data class ChallengeSyncPayload(
    val id: String,
    val squadId: String,
    val title: String,
    val metricType: String,
    val targetValue: Long,
    val startsAt: Long,
    val endsAt: Long,
)

@Serializable
data class GroupGoalSyncPayload(
    val id: String,
    val squadId: String,
    val title: String,
    val metricType: String,
    val targetValue: Long,
    val startsAt: Long,
    val endsAt: Long,
)

@Serializable
data class BattleSyncPayload(
    val id: String,
    val squadId: String,
    val opponentId: String,
    val metricType: String,
    val targetValue: Long,
    val startsAt: Long,
    val endsAt: Long,
)

/**
 * Builds gamification Room rows and their durable outbox entries in one place.
 * Payload names and bounds mirror the Zod schemas in `backend/src/routes/api.ts`,
 * so an offline creation can never drift from the sync contract.
 */
object GamificationOutboxBuilder {
    const val CHALLENGE = "challenge"
    const val GROUP_GOAL = "group_goal"
    const val BATTLE = "battle"
    const val OPERATION = "create"

    private val metrics = setOf("total_volume", "sessions", "streak", "reps")
    private val json = Json { encodeDefaults = true }

    fun challenge(
        userId: String,
        squadId: String,
        title: String,
        metricType: String,
        targetValue: Long,
        startsAt: Long,
        endsAt: Long,
        createdAt: Long,
        id: String = UUID.randomUUID().toString(),
    ): BuiltChallenge {
        validate(id, squadId, title, metricType, targetValue, startsAt, endsAt)
        val payload = ChallengeSyncPayload(
            id = id,
            squadId = squadId,
            title = title.trim(),
            metricType = metricType,
            targetValue = targetValue,
            startsAt = startsAt,
            endsAt = endsAt,
        )
        val entry = outbox(userId, CHALLENGE, id, payload, createdAt)
        return BuiltChallenge(
            challenge = ChallengeEntity(
                id = id,
                squadId = squadId,
                title = payload.title,
                metricType = metricType,
                targetValue = targetValue,
                startsAt = startsAt,
                endsAt = endsAt,
                createdAt = createdAt,
                createdBy = userId,
            ),
            outboxEntry = entry,
        )
    }

    fun groupGoal(
        userId: String,
        squadId: String,
        title: String,
        metricType: String,
        targetValue: Long,
        startsAt: Long,
        endsAt: Long,
        createdAt: Long,
        id: String = UUID.randomUUID().toString(),
    ): BuiltGroupGoal {
        validate(id, squadId, title, metricType, targetValue, startsAt, endsAt)
        val payload = GroupGoalSyncPayload(
            id = id,
            squadId = squadId,
            title = title.trim(),
            metricType = metricType,
            targetValue = targetValue,
            startsAt = startsAt,
            endsAt = endsAt,
        )
        return BuiltGroupGoal(
            goal = GroupGoalEntity(
                id = id,
                squadId = squadId,
                title = payload.title,
                metricType = metricType,
                targetValue = targetValue,
                startsAt = startsAt,
                endsAt = endsAt,
                createdAt = createdAt,
                createdBy = userId,
            ),
            outboxEntry = outbox(userId, GROUP_GOAL, id, payload, createdAt),
        )
    }

    fun battle(
        userId: String,
        squadId: String,
        opponentId: String,
        metricType: String,
        targetValue: Long,
        startsAt: Long,
        endsAt: Long,
        createdAt: Long,
        id: String = UUID.randomUUID().toString(),
    ): BuiltBattle {
        validate(id, squadId, "Battle", metricType, targetValue, startsAt, endsAt)
        require(opponentId.isNotBlank() && opponentId != userId) {
            "a battle needs a different squad member as opponent"
        }
        val payload = BattleSyncPayload(
            id = id,
            squadId = squadId,
            opponentId = opponentId,
            metricType = metricType,
            targetValue = targetValue,
            startsAt = startsAt,
            endsAt = endsAt,
        )
        return BuiltBattle(
            battle = BattleEntity(
                id = id,
                squadId = squadId,
                challengerId = userId,
                opponentId = opponentId,
                metricType = metricType,
                targetValue = targetValue,
                startsAt = startsAt,
                endsAt = endsAt,
                status = "scheduled",
                createdAt = createdAt,
            ),
            outboxEntry = outbox(userId, BATTLE, id, payload, createdAt),
        )
    }

    private fun validate(
        id: String,
        squadId: String,
        title: String,
        metricType: String,
        targetValue: Long,
        startsAt: Long,
        endsAt: Long,
    ) {
        require(runCatching { UUID.fromString(id) }.isSuccess) { "id must be a UUID" }
        require(squadId.length in 1..80) { "squadId must be 1-80 characters" }
        require(title.trim().length in 1..120) { "title must be 1-120 characters" }
        require(metricType in metrics) { "unsupported metricType: $metricType" }
        require(targetValue in 1..1_000_000_000L) { "targetValue is out of range" }
        require(startsAt > 0 && endsAt > startsAt) { "endsAt must be after startsAt" }
    }

    private inline fun <reified T> outbox(
        userId: String,
        entityType: String,
        entityId: String,
        payload: T,
        createdAt: Long,
    ): SyncOutboxEntity = SyncOutboxEntity(
        id = "$entityType:$entityId",
        userId = userId,
        entityType = entityType,
        entityId = entityId,
        operation = OPERATION,
        payloadJson = json.encodeToString(payload),
        createdAt = createdAt,
    )
}
