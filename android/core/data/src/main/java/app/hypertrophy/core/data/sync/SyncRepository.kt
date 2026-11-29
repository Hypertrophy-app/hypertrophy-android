package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.SyncOutboxEntity
import app.hypertrophy.core.data.local.WorkoutDao
import app.hypertrophy.core.data.remote.HypertrophyApi
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncRepository @Inject constructor(
    private val workoutDao: WorkoutDao,
    private val httpClient: HttpClient,
) {
    suspend fun syncPending(userId: String): Int {
        val pending = workoutDao.pendingOutboxForUser(userId)
        if (pending.isEmpty()) return 0

        val entries = JSONArray()
        for (entry in pending) {
            entries.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("entityType", entry.entityType)
                    .put("entityId", entry.entityId)
                    .put("operation", entry.operation)
                    // The backend parses payload as a JSON object for typed
                    // entities (workout_session); sending it as a string would
                    // fail schema validation and silently drop the session.
                    .put("payload", parsePayload(entry.payloadJson))
                    .put("createdAt", entry.createdAt),
            )
        }
        val body = JSONObject().put("entries", entries).toString()

        val response = httpClient.post("${HypertrophyApi.BASE_URL}/api/sync") {
            header("X-Idempotency-Key", pending.first().id)
            setBody(TextContent(body, ContentType.Application.Json))
        }

        if (!response.status.isSuccess()) {
            pending.forEach { workoutDao.markAttempt(it.id) }
            return 0
        }

        // The backend accepts a batch but can reject individual entries. Only
        // ids echoed in `synced` are durable; everything else stays pending.
        val confirmed = parseConfirmedIds(response.bodyAsText()) ?: run {
            pending.forEach { workoutDao.markAttempt(it.id) }
            return 0
        }
        val now = System.currentTimeMillis()
        var syncedCount = 0
        for (entry in pending) {
            if (entry.id in confirmed) {
                workoutDao.markSynced(entry.id, now)
                syncedCount++
            } else {
                workoutDao.markAttempt(entry.id)
            }
        }
        return syncedCount
    }

    private fun parseConfirmedIds(body: String): Set<String>? = try {
        val array = JSONObject(body).optJSONArray("synced") ?: return null
        (0 until array.length()).mapNotNull { index ->
            runCatching { array.getString(index) }.getOrNull()
        }.toSet()
    } catch (_: JSONException) {
        null
    }

    private fun parsePayload(payloadJson: String): Any = try {
        JSONTokener(payloadJson).nextValue()
    } catch (_: JSONException) {
        payloadJson
    }
}
