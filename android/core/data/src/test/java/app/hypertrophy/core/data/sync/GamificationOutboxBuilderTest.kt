package app.hypertrophy.core.data.sync

import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GamificationOutboxBuilderTest {
    private val now = 1_760_000_000_000L
    private val startTime = now
    private val endTime = now + 86_400_000L

    @Test
    fun challengeMirrorsBackendPayloadAndRoomRow() {
        val id = UUID.randomUUID().toString()
        val built = GamificationOutboxBuilder.challenge(
            userId = "user-1",
            squadId = "squad-1",
            title = "  Volume week  ",
            metricType = "total_volume",
            targetValue = 5_000L,
            startsAt = startTime,
            endsAt = endTime,
            createdAt = now,
            id = id,
        )

        val payload = JSONObject(built.outboxEntry.payloadJson)
        assertEquals(id, payload.getString("id"))
        assertEquals("squad-1", payload.getString("squadId"))
        assertEquals("Volume week", payload.getString("title"))
        assertEquals("total_volume", payload.getString("metricType"))
        assertEquals(5_000L, payload.getLong("targetValue"))
        assertEquals(startTime, payload.getLong("startsAt"))
        assertEquals(endTime, payload.getLong("endsAt"))
        assertEquals("challenge", built.outboxEntry.entityType)
        assertEquals(id, built.outboxEntry.entityId)
        assertEquals("challenge:$id", built.outboxEntry.id)
        assertEquals("user-1", built.challenge.createdBy)
    }

    @Test
    fun groupGoalMirrorsBackendPayload() {
        val id = UUID.randomUUID().toString()
        val built = GamificationOutboxBuilder.groupGoal(
            userId = "user-1",
            squadId = "squad-1",
            title = "Squad tonnage",
            metricType = "reps",
            targetValue = 1_000L,
            startsAt = startTime,
            endsAt = endTime,
            createdAt = now,
            id = id,
        )

        val payload = JSONObject(built.outboxEntry.payloadJson)
        assertEquals("group_goal", built.outboxEntry.entityType)
        assertEquals(id, payload.getString("id"))
        assertEquals("reps", payload.getString("metricType"))
        assertEquals(1_000L, payload.getLong("targetValue"))
        assertEquals("user-1", built.goal.createdBy)
    }

    @Test
    fun battleMirrorsBackendPayloadAndRequiresDistinctOpponent() {
        val id = UUID.randomUUID().toString()
        val built = GamificationOutboxBuilder.battle(
            userId = "user-1",
            squadId = "squad-1",
            opponentId = "user-2",
            metricType = "sessions",
            targetValue = 4L,
            startsAt = startTime,
            endsAt = endTime,
            createdAt = now,
            id = id,
        )

        val payload = JSONObject(built.outboxEntry.payloadJson)
        assertEquals("battle", built.outboxEntry.entityType)
        assertEquals("user-2", payload.getString("opponentId"))
        assertEquals("sessions", payload.getString("metricType"))
        assertEquals("user-1", built.battle.challengerId)
        assertEquals("scheduled", built.battle.status)

        assertThrows(IllegalArgumentException::class.java) {
            GamificationOutboxBuilder.battle(
                userId = "user-1",
                squadId = "squad-1",
                opponentId = "user-1",
                metricType = "sessions",
                targetValue = 4L,
                startsAt = startTime,
                endsAt = endTime,
                createdAt = now,
                id = id,
            )
        }
    }

    @Test
    fun invalidWindowsAndMetricsAreRejectedLocally() {
        assertThrows(IllegalArgumentException::class.java) {
            GamificationOutboxBuilder.challenge(
                userId = "user-1",
                squadId = "squad-1",
                title = "Bad window",
                metricType = "total_volume",
                targetValue = 100L,
                startsAt = endTime,
                endsAt = startTime,
                createdAt = now,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            GamificationOutboxBuilder.groupGoal(
                userId = "user-1",
                squadId = "squad-1",
                title = "Bad metric",
                metricType = "unknown_metric",
                targetValue = 100L,
                startsAt = startTime,
                endsAt = endTime,
                createdAt = now,
            )
        }
    }
}
