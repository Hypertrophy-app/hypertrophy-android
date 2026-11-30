package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.ChallengeProgressEntity
import app.hypertrophy.core.data.local.HealthSummaryEntity
import app.hypertrophy.core.data.local.WorkoutSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncMergeTest {
    private fun session(id: String, createdAt: Long, title: String) = WorkoutSessionEntity(
        id = id,
        userId = "user-1",
        squadId = null,
        title = title,
        startedAt = createdAt - 10L,
        endedAt = createdAt,
        totalVolumeKg = 1.0,
        setsJson = "[]",
        createdAt = createdAt,
    )

    private fun progress(challengeId: String, userId: String, updatedAt: Long) = ChallengeProgressEntity(
        challengeId = challengeId,
        userId = userId,
        displayName = "Athlete",
        progressValue = updatedAt.toDouble(),
        updatedAt = updatedAt,
    )

    private fun health(dayEpoch: Long, userId: String, updatedAt: Long) = HealthSummaryEntity(
        userId = userId,
        dayEpoch = dayEpoch,
        steps = updatedAt,
        updatedAt = updatedAt,
    )

    @Test
    fun sessionsUseNewerWinsAndLocalTieBreaks() {
        val local = listOf(
            session("s1", 100L, "local"),
            session("s2", 200L, "local tie"),
        )
        val remote = listOf(
            session("s1", 101L, "remote newer"),
            session("s2", 200L, "remote tie"),
            session("s1", 99L, "remote stale duplicate"),
            session("s3", 300L, "remote only"),
        )

        val merged = SyncMerge.sessions(local, remote)

        assertEquals(3, merged.size)
        assertEquals("remote newer", merged.first { it.id == "s1" }.title)
        assertEquals("local tie", merged.first { it.id == "s2" }.title)
        assertEquals("remote only", merged.first { it.id == "s3" }.title)
    }

    @Test
    fun progressIsKeyedByChallengeAndUser() {
        val local = listOf(
            progress("c1", "user-1", 100L),
            progress("c2", "user-1", 200L),
        )
        val remote = listOf(
            progress("c1", "user-1", 120L),
            progress("c2", "user-2", 300L),
            progress("c1", "user-1", 110L),
        )

        val merged = SyncMerge.challengeProgress(local, remote)

        assertEquals(3, merged.size)
        assertEquals(120.0, merged.first { it.challengeId == "c1" && it.userId == "user-1" }.progressValue, 0.0)
        assertEquals(200.0, merged.first { it.challengeId == "c2" && it.userId == "user-1" }.progressValue, 0.0)
        assertEquals(300.0, merged.first { it.challengeId == "c2" && it.userId == "user-2" }.progressValue, 0.0)
    }

    @Test
    fun healthIsKeyedByUserAndDay() {
        val local = listOf(health(10L, "user-1", 100L))
        val remote = listOf(
            health(10L, "user-1", 101L),
            health(10L, "user-2", 300L),
            health(11L, "user-1", 200L),
        )

        val merged = SyncMerge.healthSummaries(local, remote)

        assertEquals(3, merged.size)
        assertEquals(101L, merged.first { it.dayEpoch == 10L && it.userId == "user-1" }.steps)
        assertEquals(300L, merged.first { it.dayEpoch == 10L && it.userId == "user-2" }.steps)
        assertEquals(200L, merged.first { it.dayEpoch == 11L }.steps)
    }
}
