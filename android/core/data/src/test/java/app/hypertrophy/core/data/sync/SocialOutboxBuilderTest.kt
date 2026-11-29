package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.WorkoutInvitationEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialOutboxBuilderTest {
    private val now = 1_760_000_000_000L

    private fun invitation(note: String?) = WorkoutInvitationEntity(
        id = "inv-1",
        squadId = "squad-1",
        fromUserId = "alice",
        toUserId = "bob",
        title = "Push Day",
        note = note,
        exercisesJson = """[{"exerciseId":"ex_bench_press","sets":3,"reps":8}]""",
        createdAt = now - 1_000L,
        expiresAt = now + 86_400_000L,
    )

    @Test
    fun privacyPayloadCarriesStealthOnly() {
        val entry = SocialOutboxBuilder.privacy("alice", stealthMode = true, updatedAt = now)

        assertEquals(SocialOutboxBuilder.PRIVACY_ENTITY, entry.entityType)
        assertEquals("alice", entry.entityId)
        assertEquals("update", entry.operation)
        assertEquals(now, entry.createdAt)
        assertEquals(null, entry.syncedAt)
        assertEquals(0, entry.attempts)

        val payload = JSONObject(entry.payloadJson)
        assertTrue(payload.getBoolean("stealthMode"))
        assertEquals(now, payload.getLong("updatedAt"))
        assertFalse(payload.has("fromUserId"))
    }

    @Test
    fun invitationPayloadMatchesBackendSchema() {
        val entry = SocialOutboxBuilder.invitation("alice", invitation(note = "Bring bands"))

        assertEquals(SocialOutboxBuilder.INVITATION_ENTITY, entry.entityType)
        assertEquals("inv-1", entry.entityId)
        assertEquals("create", entry.operation)
        assertEquals(now - 1_000L, entry.createdAt)

        val payload = JSONObject(entry.payloadJson)
        assertEquals("inv-1", payload.getString("id"))
        assertEquals("squad-1", payload.getString("squadId"))
        assertEquals("bob", payload.getString("toUserId"))
        assertEquals("Push Day", payload.getString("title"))
        assertEquals("Bring bands", payload.getString("note"))
        assertTrue(payload.getString("exercisesJson").contains("ex_bench_press"))
        assertEquals(now - 1_000L, payload.getLong("createdAt"))
        assertEquals(now + 86_400_000L, payload.getLong("expiresAt"))
    }

    @Test
    fun nullInvitationNoteIsOmitted() {
        val payload = JSONObject(SocialOutboxBuilder.invitation("alice", invitation(note = null)).payloadJson)

        assertFalse(payload.has("note"))
    }

    @Test
    fun invitationResponsePayloadCarriesStableResponseId() {
        val entry = SocialOutboxBuilder.invitationResponse(
            userId = "bob",
            invitationId = "inv-1",
            response = "accepted",
            respondedAt = now,
        )

        assertEquals(SocialOutboxBuilder.INVITATION_RESPONSE_ENTITY, entry.entityType)
        assertEquals("inv-1", entry.entityId)
        assertEquals("update", entry.operation)
        assertEquals(now, entry.createdAt)

        val payload = JSONObject(entry.payloadJson)
        assertTrue(payload.getString("id").isNotBlank())
        assertEquals("inv-1", payload.getString("invitationId"))
        assertEquals("accepted", payload.getString("response"))
        assertEquals(now, payload.getLong("respondedAt"))
    }
}
