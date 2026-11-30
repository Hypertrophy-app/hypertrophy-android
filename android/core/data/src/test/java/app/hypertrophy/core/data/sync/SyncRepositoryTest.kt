package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.ChallengeProgressEntity
import app.hypertrophy.core.data.local.HealthSummaryEntity
import app.hypertrophy.core.data.local.PersonalRecordEntity
import app.hypertrophy.core.data.local.PersonalRecordWithExercise
import app.hypertrophy.core.data.local.SyncOutboxEntity
import app.hypertrophy.core.data.local.SyncStateEntity
import app.hypertrophy.core.data.local.WorkoutDao
import app.hypertrophy.core.data.local.WorkoutSessionEntity
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeWorkoutDao(
    initial: List<SyncOutboxEntity> = emptyList(),
    initialSessions: List<WorkoutSessionEntity> = emptyList(),
    initialProgress: List<ChallengeProgressEntity> = emptyList(),
    initialHealth: List<HealthSummaryEntity> = emptyList(),
    initialSyncState: SyncStateEntity? = null,
) : WorkoutDao {
    val outbox = initial.toMutableList()
    var sessions = initialSessions.toMutableList()
    var progress = initialProgress.toMutableList()
    var health = initialHealth.toMutableList()
    var syncState = initialSyncState
    var sessionUpserts = 0
    var sessionBatchUpserts = 0
    var progressBatchUpserts = 0
    var healthBatchUpserts = 0

    override fun observeSessions(userId: String): Flow<List<WorkoutSessionEntity>> = flowOf(emptyList())

    override fun observeSessionTimestamps(userId: String): Flow<List<Long>> = flowOf(emptyList())

    override fun observeSessionsSince(
        userId: String,
        sinceMillis: Long,
    ): Flow<List<WorkoutSessionEntity>> = flowOf(emptyList())

    override fun observeSessionsBetween(
        userId: String,
        fromMillis: Long,
        toMillis: Long,
    ): Flow<List<WorkoutSessionEntity>> = flowOf(emptyList())

    override fun observeSessionCountSince(userId: String, sinceMillis: Long): Flow<Int> = flowOf(0)

    override fun observeTotalVolumeSince(userId: String, sinceMillis: Long): Flow<Double> = flowOf(0.0)

    override suspend fun latestSession(userId: String): WorkoutSessionEntity? = null

    override fun observeRecentSessions(
        userId: String,
        limit: Int,
    ): Flow<List<WorkoutSessionEntity>> = flowOf(emptyList())

    override suspend fun recentSessions(userId: String, limit: Int): List<WorkoutSessionEntity> = emptyList()

    override fun observePersonalRecords(userId: String): Flow<List<PersonalRecordEntity>> =
        flowOf(emptyList())

    override fun observePersonalRecordBoard(
        userId: String,
        limit: Int,
    ): Flow<List<PersonalRecordWithExercise>> = flowOf(emptyList())

    override suspend fun findSession(id: String): WorkoutSessionEntity? = null

    override suspend fun findPersonalRecord(userId: String, exerciseId: String): PersonalRecordEntity? = null

    override suspend fun upsertPersonalRecord(record: PersonalRecordEntity) = Unit

    override suspend fun upsertSession(session: WorkoutSessionEntity) {
        sessionUpserts++
        sessions.removeAll { it.id == session.id }
        sessions += session
    }

    override suspend fun upsertSessions(rows: List<WorkoutSessionEntity>) {
        sessionBatchUpserts++
        rows.forEach { row ->
            sessions.removeAll { it.id == row.id }
            sessions += row
        }
    }

    override suspend fun enqueueOutbox(entry: SyncOutboxEntity) {
        outbox.removeAll { it.id == entry.id }
        outbox += entry
    }

    override suspend fun pendingOutboxForUser(
        userId: String,
        limit: Int,
        maxAttempts: Int,
    ): List<SyncOutboxEntity> =
        outbox.filter {
            it.userId == userId && it.syncedAt == null && it.attempts < maxAttempts
        }
            .sortedWith(compareBy({ it.attempts }, { it.createdAt }))
            .take(limit)

    override suspend fun markSynced(id: String, syncedAt: Long) {
        val index = outbox.indexOfFirst { it.id == id }
        if (index >= 0) {
            val old = outbox[index]
            outbox[index] = old.copy(syncedAt = syncedAt, attempts = old.attempts + 1)
        }
    }

    override suspend fun markAttempt(id: String) {
        val index = outbox.indexOfFirst { it.id == id }
        if (index >= 0) {
            val old = outbox[index]
            outbox[index] = old.copy(attempts = old.attempts + 1)
        }
    }

    override suspend fun upsertChallengeProgress(rows: List<ChallengeProgressEntity>) {
        progressBatchUpserts++
        rows.forEach { row ->
            progress.removeAll { it.challengeId == row.challengeId && it.userId == row.userId }
            progress += row
        }
    }

    override suspend fun upsertHealthSummaries(rows: List<HealthSummaryEntity>) {
        healthBatchUpserts++
        rows.forEach { row ->
            health.removeAll { it.userId == row.userId && it.dayEpoch == row.dayEpoch }
            health += row
        }
    }

    override suspend fun findSyncState(userId: String): SyncStateEntity? =
        syncState?.takeIf { it.userId == userId }

    override suspend fun upsertSyncState(state: SyncStateEntity) {
        syncState = state
    }

    override suspend fun sessionsSince(userId: String, sinceMillis: Long): List<WorkoutSessionEntity> =
        sessions.filter { it.userId == userId && it.createdAt >= sinceMillis }

    override suspend fun sessionsForUser(userId: String): List<WorkoutSessionEntity> =
        sessions.filter { it.userId == userId }

    override suspend fun challengeProgressForUser(userId: String): List<ChallengeProgressEntity> =
        progress.filter { it.userId == userId }

    override suspend fun healthSummariesForUser(userId: String): List<HealthSummaryEntity> =
        health.filter { it.userId == userId }

    override suspend fun mergePull(
        sessions: List<WorkoutSessionEntity>,
        progress: List<ChallengeProgressEntity>,
        health: List<HealthSummaryEntity>,
        state: SyncStateEntity,
    ) {
        if (sessions.isNotEmpty()) upsertSessions(sessions)
        if (progress.isNotEmpty()) upsertChallengeProgress(progress)
        if (health.isNotEmpty()) upsertHealthSummaries(health)
        upsertSyncState(state)
    }
}

private fun entry(
    id: String,
    createdAt: Long,
    payloadJson: String = """{"id":"s1","title":"Back Squat","startedAt":1,"endedAt":2,"sets":[]}""",
    userId: String = "user-1",
) = SyncOutboxEntity(
    id = id,
    userId = userId,
    entityType = "workout_session",
    entityId = "s1",
    operation = "create",
    payloadJson = payloadJson,
    createdAt = createdAt,
)

private fun session(
    id: String,
    createdAt: Long,
    title: String = "Local workout",
    userId: String = "user-1",
) = WorkoutSessionEntity(
    id = id,
    userId = userId,
    squadId = null,
    title = title,
    startedAt = createdAt - 10L,
    endedAt = createdAt,
    totalVolumeKg = 100.0,
    setsJson = "[]",
    createdAt = createdAt,
)

private fun progress(
    challengeId: String,
    updatedAt: Long,
    userId: String = "user-1",
) = ChallengeProgressEntity(
    challengeId = challengeId,
    userId = userId,
    displayName = "Athlete",
    progressValue = 1.0,
    updatedAt = updatedAt,
)

private fun health(
    dayEpoch: Long,
    updatedAt: Long,
    userId: String = "user-1",
) = HealthSummaryEntity(
    userId = userId,
    dayEpoch = dayEpoch,
    steps = 1000L,
    updatedAt = updatedAt,
)

private fun pullBody(
    pulledAt: Long = 500L,
    sessions: String = "[]",
    progress: String = "[]",
    health: String = "[]",
) = """{"since":0,"pulledAt":$pulledAt,"sessions":$sessions,"challengeProgress":$progress,"healthSummaries":$health}"""

class SyncRepositoryTest {
    private fun repository(
        dao: FakeWorkoutDao,
        status: HttpStatusCode = HttpStatusCode.OK,
        responseBody: String = """{"synced":[],"failed":[]}""",
        onRequest: (io.ktor.client.request.HttpRequestData) -> Unit = {},
    ): SyncRepository {
        val engine = MockEngine { request ->
            onRequest(request)
            respond(
                content = responseBody,
                status = status,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        return SyncRepository(dao, HttpClient(engine))
    }

    @Test
    fun successfulFlushMarksAllPendingSynced() = runBlocking {
        val dao = FakeWorkoutDao(listOf(entry("a", 1L), entry("b", 2L)))
        val repo = repository(dao, responseBody = """{"synced":["a","b"],"failed":[]}""")

        assertEquals(2, repo.syncPending("user-1"))
        assertTrue(dao.outbox.all { it.syncedAt != null })
        // Idempotent: nothing left to send.
        assertEquals(0, repo.syncPending("user-1"))
    }

    @Test
    fun flushOnlySendsTheActiveUsersEntries() = runBlocking {
        val dao = FakeWorkoutDao(
            listOf(
                entry("mine", 1L, userId = "user-1"),
                entry("theirs", 2L, userId = "user-2"),
            ),
        )
        val repo = repository(dao, responseBody = """{"synced":["mine"],"failed":[]}""")

        assertEquals(1, repo.syncPending("user-1"))
        assertNotNull(dao.outbox.first { it.id == "mine" }.syncedAt)
        assertNull(dao.outbox.first { it.id == "theirs" }.syncedAt)
    }

    @Test
    fun secondFlushSendsNoHttpRequest() = runBlocking {
        val dao = FakeWorkoutDao(listOf(entry("a", 1L)))
        var requests = 0
        val repo = repository(
            dao,
            responseBody = """{"synced":["a"],"failed":[]}""",
            onRequest = { requests++ },
        )

        repo.syncPending("user-1")
        repo.syncPending("user-1")
        assertEquals(1, requests)
    }

    @Test
    fun failureKeepsRowsPendingAndCountsAttempts() = runBlocking {
        val dao = FakeWorkoutDao(listOf(entry("a", 1L)))
        val repo = repository(dao, status = HttpStatusCode.InternalServerError)

        assertEquals(0, repo.syncPending("user-1"))
        assertNull(dao.outbox.single().syncedAt)
        assertEquals(1, dao.outbox.single().attempts)

        // A later run with a healthy endpoint still delivers the same row.
        val recovered = repository(dao, responseBody = """{"synced":["a"],"failed":[]}""")
        assertEquals(1, recovered.syncPending("user-1"))
        assertNotNull(dao.outbox.single().syncedAt)
    }

    @Test
    fun exhaustedRowsDoNotStarveHealthySyncRows() = runBlocking {
        val poison = entry("poison", 1L).copy(attempts = 8)
        val healthy = entry("healthy", 2L)
        val dao = FakeWorkoutDao(listOf(poison, healthy))
        var body: JSONObject? = null
        val repo = repository(
            dao,
            responseBody = """{"synced":["healthy"],"failed":[]}""",
            onRequest = { request -> body = JSONObject((request.body as io.ktor.http.content.TextContent).text) },
        )

        assertEquals(1, repo.syncPending("user-1"))

        val ids = body!!.getJSONArray("entries").let { array ->
            (0 until array.length()).map { array.getJSONObject(it).getString("id") }
        }
        assertEquals(listOf("healthy"), ids)
        assertEquals(8, dao.outbox.first { it.id == "poison" }.attempts)
    }

    @Test
    fun payloadIsSentAsJsonObjectNotString() = runBlocking {
        val payload = """{"id":"11111111-2222-3333-4444-555555555555","title":"Back Squat","startedAt":1,"endedAt":2,"sets":[{"exerciseId":"ex_back_squat","setIndex":0,"reps":8,"weightKg":100.0}]}"""
        val dao = FakeWorkoutDao(listOf(entry("a", 1L, payload)))
        var body: JSONObject? = null
        val repo = repository(dao, onRequest = { request -> body = JSONObject((request.body as io.ktor.http.content.TextContent).text) })

        repo.syncPending("user-1")

        assertNotNull(body)
        val sent = body!!
        val first = sent.getJSONArray("entries").getJSONObject(0)
        // Must be a JSON object: the backend's sessionPayloadSchema rejects strings.
        val sentPayload = first.get("payload")
        assertTrue(sentPayload is JSONObject)
        assertEquals("11111111-2222-3333-4444-555555555555", (sentPayload as JSONObject).getString("id"))
        assertEquals(1, sentPayload.getJSONArray("sets").length())
    }

    @Test
    fun idempotencyKeyDescribesTheWholeBatch() = runBlocking {
        val dao = FakeWorkoutDao(listOf(entry("first", 1L), entry("second", 2L)))
        var key: String? = null
        val repo = repository(dao, onRequest = { request -> key = request.headers["X-Idempotency-Key"] })

        repo.syncPending("user-1")

        val expected = MessageDigest.getInstance("SHA-256")
            .digest("user-1:first,second".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        assertEquals(expected, key)
    }

    @Test
    fun entriesAreOrderedOldestFirstAndBatchedInOneRequest() = runBlocking {
        val dao = FakeWorkoutDao(listOf(entry("newer", 5L), entry("older", 1L), entry("middle", 3L)))
        var body: JSONObject? = null
        val repo = repository(
            dao,
            responseBody = """{"synced":["older","middle","newer"],"failed":[]}""",
            onRequest = { request -> body = JSONObject((request.body as io.ktor.http.content.TextContent).text) },
        )

        assertEquals(3, repo.syncPending("user-1"))

        val order = body!!.getJSONArray("entries").let { array ->
            (0 until array.length()).map { array.getJSONObject(it).getString("id") }
        }
        assertEquals(listOf("older", "middle", "newer"), order)
        assertTrue(dao.outbox.all { it.syncedAt != null })
    }

    @Test
    fun partialSuccessOnlyMarksBackendConfirmedEntries() = runBlocking {
        val dao = FakeWorkoutDao(listOf(entry("confirmed", 1L), entry("rejected", 2L)))
        val repo = repository(
            dao,
            responseBody = """{"synced":["confirmed"],"failed":[{"id":"rejected","error":"invalid_payload"}]}""",
        )

        assertEquals(1, repo.syncPending("user-1"))
        assertNotNull(dao.outbox.first { it.id == "confirmed" }.syncedAt)
        assertNull(dao.outbox.first { it.id == "rejected" }.syncedAt)
        assertEquals(1, dao.outbox.first { it.id == "rejected" }.attempts)
    }

    @Test
    fun malformedSuccessResponseKeepsAllEntriesPending() = runBlocking {
        val dao = FakeWorkoutDao(listOf(entry("a", 1L)))
        val repo = repository(dao, responseBody = "not json")

        assertEquals(0, repo.syncPending("user-1"))
        assertNull(dao.outbox.single().syncedAt)
        assertEquals(1, dao.outbox.single().attempts)
    }

    @Test
    fun unknownConfirmedIdsAreIgnored() = runBlocking {
        val dao = FakeWorkoutDao(listOf(entry("mine", 1L)))
        val repo = repository(dao, responseBody = """{"synced":["someone-else"],"failed":[]}""")

        assertEquals(0, repo.syncPending("user-1"))
        assertNull(dao.outbox.single().syncedAt)
    }

    @Test
    fun pullMergesNewerRemoteRowsAndAdvancesCursor() = runBlocking {
        val dao = FakeWorkoutDao(
            initialSessions = listOf(session("s1", 100L)),
            initialProgress = listOf(progress("c1", 100L)),
            initialHealth = listOf(health(10L, 100L)),
        )
        val response = pullBody(
            pulledAt = 500L,
            sessions = """[
                {"id":"s1","title":"Remote workout","startedAt":90,"endedAt":200,"durationSeconds":110,"totalVolumeKg":200.0,"setsJson":"[]","createdAt":200},
                {"id":"s2","title":"Restored workout","startedAt":290,"endedAt":300,"durationSeconds":10,"totalVolumeKg":50.0,"setsJson":"[]","createdAt":300}
            ]""",
            progress = """[
                {"challengeId":"c1","userId":"user-1","squadId":"sq-1","displayName":"Athlete","progressValue":9.0,"updatedAt":200,"createdAt":50},
                {"challengeId":"c2","userId":"user-1","squadId":"sq-1","displayName":"Athlete","progressValue":2.0,"updatedAt":300,"createdAt":100}
            ]""",
            health = """[
                {"userId":"user-1","dayEpoch":10,"steps":5000,"distanceMeters":3000.0,"activeCalories":400.0,"workoutMinutes":45,"updatedAt":200},
                {"userId":"user-1","dayEpoch":11,"steps":7000,"distanceMeters":4200.0,"activeCalories":520.0,"workoutMinutes":60,"updatedAt":300}
            ]""",
        )
        val repo = repository(dao, responseBody = response)

        assertEquals(6, repo.pullSnapshot("user-1"))
        assertEquals(2, dao.sessions.size)
        assertEquals("Remote workout", dao.sessions.first { it.id == "s1" }.title)
        assertTrue(dao.sessions.any { it.id == "s2" })
        assertEquals(2, dao.progress.size)
        assertEquals(9.0, dao.progress.first { it.challengeId == "c1" }.progressValue, 0.0)
        assertEquals(2, dao.health.size)
        assertEquals(5000L, dao.health.first { it.dayEpoch == 10L }.steps)
        assertEquals(500L, dao.syncState?.lastPullAt)
        assertEquals(1, dao.sessionBatchUpserts)
        assertEquals(1, dao.progressBatchUpserts)
        assertEquals(1, dao.healthBatchUpserts)
    }

    @Test
    fun pullKeepsLocalRowsOnTiesAndNewerLocalRows() = runBlocking {
        val dao = FakeWorkoutDao(
            initialSessions = listOf(session("s1", 200L, "Local wins tie")),
            initialProgress = listOf(progress("c1", 300L)),
            initialHealth = listOf(health(10L, 300L)),
        )
        val response = pullBody(
            sessions = """[{"id":"s1","title":"Stale remote","startedAt":1,"endedAt":200,"totalVolumeKg":1.0,"setsJson":"[]","createdAt":200}]""",
            progress = """[{"challengeId":"c1","userId":"user-1","progressValue":99.0,"updatedAt":300}]""",
            health = """[{"userId":"user-1","dayEpoch":10,"steps":9999,"updatedAt":300}]""",
        )
        val repo = repository(dao, responseBody = response)

        assertEquals(0, repo.pullSnapshot("user-1"))
        assertEquals("Local wins tie", dao.sessions.single().title)
        assertEquals(1.0, dao.progress.single().progressValue, 0.0)
        assertEquals(1000L, dao.health.single().steps)
        assertEquals(0, dao.sessionBatchUpserts)
        assertEquals(0, dao.progressBatchUpserts)
        assertEquals(0, dao.healthBatchUpserts)
        assertEquals(500L, dao.syncState?.lastPullAt)
    }

    @Test
    fun pullUsesPersistedCursorAndIgnoresMalformedSnapshot() = runBlocking {
        val dao = FakeWorkoutDao(
            initialSyncState = SyncStateEntity("user-1", 42L, 40L),
        )
        var url: String? = null
        val repo = repository(
            dao,
            responseBody = "not json",
            onRequest = { request -> url = request.url.toString() },
        )

        assertEquals(0, repo.pullSnapshot("user-1"))
        assertTrue(url!!.contains("since=42"))
        assertEquals(42L, dao.syncState?.lastPullAt)
        assertTrue(dao.sessions.isEmpty())
    }

    @Test
    fun pullIgnoresRowsOwnedByAnotherUser() = runBlocking {
        val dao = FakeWorkoutDao()
        val response = pullBody(
            progress = """[{"challengeId":"c1","userId":"user-2","progressValue":9.0,"updatedAt":200}]""",
            health = """[{"userId":"user-2","dayEpoch":10,"steps":5000,"updatedAt":200}]""",
        )
        val repo = repository(dao, responseBody = response)

        assertEquals(0, repo.pullSnapshot("user-1"))
        assertTrue(dao.progress.isEmpty())
        assertTrue(dao.health.isEmpty())
        assertEquals(500L, dao.syncState?.lastPullAt)
    }

    @Test
    fun pullFailureLeavesCursorUntouched() = runBlocking {
        val dao = FakeWorkoutDao()
        val repo = repository(dao, status = HttpStatusCode.ServiceUnavailable)

        assertEquals(0, repo.pullSnapshot("user-1"))
        assertNull(dao.syncState)
    }
}
