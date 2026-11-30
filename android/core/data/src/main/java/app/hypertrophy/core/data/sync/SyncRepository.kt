package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.ChallengeProgressEntity
import app.hypertrophy.core.data.local.HealthSummaryEntity
import app.hypertrophy.core.data.local.SyncOutboxEntity
import app.hypertrophy.core.data.local.SyncStateEntity
import app.hypertrophy.core.data.local.WorkoutDao
import app.hypertrophy.core.data.local.WorkoutSessionEntity
import app.hypertrophy.core.data.remote.HypertrophyApi
import io.ktor.client.HttpClient
import io.ktor.client.request.get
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
import java.security.MessageDigest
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
        // A batch is a single unit of work; using the first row's id made retries look like a
        // duplicate of that row even after a partial success.
        val batchKey = (userId + ":" + pending.map { it.id }.sorted().joinToString(","))
            .toByteArray(Charsets.UTF_8)
        val idempotencyKey = MessageDigest.getInstance("SHA-256")
            .digest(batchKey)
            .joinToString("") { "%02x".format(it) }

        val response = httpClient.post("${HypertrophyApi.BASE_URL}/api/sync") {
            header("X-Idempotency-Key", idempotencyKey)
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

    /**
     * Pulls a compact snapshot from D1 and merges only newer rows into Room.
     * The UI never observes this response: every visible change comes from a
     * Room flow after the merge and cursor write complete.
     */
    suspend fun pullSnapshot(userId: String): Int {
        val cursor = workoutDao.findSyncState(userId)?.lastPullAt ?: 0L
        val response = httpClient.get(
            "${HypertrophyApi.BASE_URL}/api/sync/pull?since=$cursor",
        )
        if (!response.status.isSuccess()) return 0

        val snapshot = parseSnapshot(response.bodyAsText(), userId) ?: return 0
        val localSessions = workoutDao.sessionsForUser(userId)
        val localProgress = workoutDao.challengeProgressForUser(userId)
        val localHealth = workoutDao.healthSummariesForUser(userId)

        val sessionWinners = winners(
            local = localSessions,
            merged = SyncMerge.sessions(localSessions, snapshot.sessions),
            keyOf = { it.id },
            timestampOf = { it.createdAt },
        )
        val progressWinners = winners(
            local = localProgress,
            merged = SyncMerge.challengeProgress(localProgress, snapshot.challengeProgress),
            keyOf = { it.challengeId to it.userId },
            timestampOf = { it.updatedAt },
        )
        val healthWinners = winners(
            local = localHealth,
            merged = SyncMerge.healthSummaries(localHealth, snapshot.healthSummaries),
            keyOf = { it.userId to it.dayEpoch },
            timestampOf = { it.updatedAt },
        )

        val nextCursor = maxOf(cursor, snapshot.pulledAt)
        workoutDao.mergePull(
            sessions = sessionWinners,
            progress = progressWinners,
            health = healthWinners,
            state = SyncStateEntity(
                userId = userId,
                lastPullAt = nextCursor,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        return sessionWinners.size + progressWinners.size + healthWinners.size
    }

    /** Local rows win ties; only strictly newer merged rows need a write. */
    private fun <T, K> winners(
        local: List<T>,
        merged: List<T>,
        keyOf: (T) -> K,
        timestampOf: (T) -> Long,
    ): List<T> {
        val localByKey = local.associateBy(keyOf)
        return merged.filter { row ->
            val current = localByKey[keyOf(row)]
            current == null || timestampOf(row) > timestampOf(current)
        }
    }

    private fun parseSnapshot(body: String, userId: String): RemoteSyncSnapshot? = try {
        val root = JSONObject(body)
        RemoteSyncSnapshot(
            sessions = parseArray(root.optJSONArray("sessions")) { row ->
                parseSession(row, userId)
            },
            challengeProgress = parseArray(root.optJSONArray("challengeProgress")) { row ->
                parseProgress(row, userId)
            },
            healthSummaries = parseArray(root.optJSONArray("healthSummaries")) { row ->
                parseHealth(row, userId)
            },
            pulledAt = root.optLong("pulledAt", 0L),
        )
    } catch (_: JSONException) {
        null
    }

    private fun <T> parseArray(
        array: JSONArray?,
        parse: (JSONObject) -> T?,
    ): List<T> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            runCatching { array.getJSONObject(index) }.getOrNull()?.let(parse)
        }
    }

    private fun parseSession(row: JSONObject, userId: String): WorkoutSessionEntity? {
        val id = row.optString("id").takeIf { it.isNotBlank() } ?: return null
        return WorkoutSessionEntity(
            id = id,
            userId = userId,
            squadId = if (row.isNull("squadId")) {
                null
            } else {
                row.optString("squadId").takeIf { it.isNotBlank() }
            },
            title = row.optString("title"),
            startedAt = row.optLong("startedAt", 0L),
            endedAt = row.optLong("endedAt", 0L),
            durationSeconds = row.optLong("durationSeconds", 0L),
            totalVolumeKg = row.optDouble("totalVolumeKg", 0.0),
            avgFormScore = if (row.isNull("avgFormScore")) {
                null
            } else {
                row.optDouble("avgFormScore", 0.0)
            },
            aiRecapText = if (row.isNull("aiRecapText")) null else row.optString("aiRecapText"),
            setsJson = row.optString("setsJson", "{}").ifBlank { "{}" },
            createdAt = row.optLong("createdAt", 0L),
        )
    }

    private fun parseProgress(row: JSONObject, userId: String): ChallengeProgressEntity? {
        val challengeId = row.optString("challengeId").takeIf { it.isNotBlank() } ?: return null
        val rowUserId = row.optString("userId").ifBlank { userId }
        if (rowUserId != userId) return null
        return ChallengeProgressEntity(
            challengeId = challengeId,
            userId = rowUserId,
            displayName = row.optString("displayName"),
            progressValue = row.optDouble("progressValue", 0.0),
            updatedAt = row.optLong("updatedAt", 0L),
            squadId = row.optString("squadId"),
            createdAt = row.optLong("createdAt", 0L),
        )
    }

    private fun parseHealth(row: JSONObject, userId: String): HealthSummaryEntity? {
        val rowUserId = row.optString("userId").ifBlank { userId }
        if (rowUserId != userId) return null
        val dayEpoch = row.optLong("dayEpoch", 0L)
        if (dayEpoch <= 0L) return null
        return HealthSummaryEntity(
            userId = rowUserId,
            dayEpoch = dayEpoch,
            steps = row.optLong("steps", 0L),
            distanceMeters = row.optDouble("distanceMeters", 0.0),
            activeCalories = row.optDouble("activeCalories", 0.0),
            workoutMinutes = row.optInt("workoutMinutes", 0),
            updatedAt = row.optLong("updatedAt", 0L),
        )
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
