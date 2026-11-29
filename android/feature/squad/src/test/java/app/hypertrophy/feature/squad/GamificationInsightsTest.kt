package app.hypertrophy.feature.squad

import app.hypertrophy.core.data.local.BattleEntity
import app.hypertrophy.core.data.local.ChallengeEntity
import app.hypertrophy.core.data.local.ChallengeProgressEntity
import app.hypertrophy.core.data.local.GroupGoalEntity
import app.hypertrophy.core.data.local.PersonalRecordEntity
import app.hypertrophy.core.data.local.SquadMemberEntity
import app.hypertrophy.core.data.local.UserBadgeEntity
import app.hypertrophy.core.data.local.WeeklyRankingEntity
import app.hypertrophy.core.data.local.WorkoutSessionEntity
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamificationInsightsTest {
    private fun at(day: Int): Long = Instant.parse("2026-01-${day.toString().padStart(2, '0')}T10:00:00Z").toEpochMilli()

    private fun session(
        id: String,
        userId: String,
        day: Int,
        volume: Double,
        reps: Int,
    ) = WorkoutSessionEntity(
        id = id,
        userId = userId,
        squadId = "squad-1",
        title = "Session $id",
        startedAt = at(day),
        endedAt = at(day) + 3_600_000L,
        totalVolumeKg = volume,
        setsJson = "[{\"exerciseId\":\"squat\",\"reps\":$reps,\"weightKg\":10.0}]",
        createdAt = at(day),
    )

    private val members = listOf(
        SquadMemberEntity(squadId = "squad-1", userId = "a", joinedAt = at(1)),
        SquadMemberEntity(squadId = "squad-1", userId = "b", joinedAt = at(1)),
    )

    @Test
    fun weekKeyUsesIsoYearAndMetricMathMatchesBackend() {
        assertEquals("2026-W01", GamificationInsights.isoWeekKey(at(1)))
        assertEquals("2026-W53", GamificationInsights.isoWeekKey(Instant.parse("2027-01-01T00:00:00Z").toEpochMilli()))

        val sessions = listOf(session("s1", "a", 5, 100.0, 10), session("s2", "a", 6, 150.0, 15))
        assertEquals(250.0, GamificationInsights.metricValue(sessions, GamificationMetric.TOTAL_VOLUME), 0.001)
        assertEquals(2.0, GamificationInsights.metricValue(sessions, GamificationMetric.SESSIONS), 0.001)
        assertEquals(25.0, GamificationInsights.metricValue(sessions, GamificationMetric.REPS), 0.001)
        assertEquals(2.0, GamificationInsights.metricValue(sessions, GamificationMetric.STREAK), 0.001)
    }

    @Test
    fun challengesPreferServerProgressAndExposeLeader() {
        val challenge = ChallengeEntity(
            id = "c1",
            squadId = "squad-1",
            title = "Volume week",
            metricType = "total_volume",
            targetValue = 200L,
            startsAt = at(1),
            endsAt = at(31),
            createdAt = at(1),
        )
        val rows = GamificationInsights.challenges(
            rows = listOf(challenge),
            cachedProgress = listOf(
                ChallengeProgressEntity("c1", "a", "Atlas", 250.0, at(10)),
                ChallengeProgressEntity("c1", "b", "Bolt", 80.0, at(10)),
            ),
            sessions = emptyList(),
            members = members,
            userId = "a",
        )

        val row = rows.single()
        assertEquals(250.0, row.progressValue, 0.001)
        assertTrue(row.completed)
        assertEquals("Atlas", row.leaderName)
        assertEquals(250.0, row.leaderProgress, 0.001)
        assertEquals(1f, row.progressFraction)
    }

    @Test
    fun groupGoalsAggregateCachedProgressAndBattlesResolveCompletedWinner() {
        val goal = GroupGoalEntity(
            id = "g1",
            squadId = "squad-1",
            title = "Squad tonnage",
            metricType = "total_volume",
            targetValue = 300L,
            startsAt = at(1),
            endsAt = at(31),
            createdAt = at(1),
        )
        val goalUi = GamificationInsights.groupGoals(
            rows = listOf(goal),
            cachedProgress = emptyList(),
            sessions = listOf(session("s1", "a", 5, 200.0, 10), session("s2", "b", 6, 150.0, 15)),
            members = members,
        ).single()
        assertEquals(350.0, goalUi.progressValue, 0.001)
        assertEquals(2, goalUi.contributorCount)
        assertTrue(goalUi.completed)

        val battle = BattleEntity(
            id = "b1",
            squadId = "squad-1",
            challengerId = "a",
            opponentId = "b",
            metricType = "total_volume",
            targetValue = 200L,
            startsAt = at(1),
            endsAt = at(8),
            status = "active",
            createdAt = at(1),
        )
        val battleUi = GamificationInsights.battles(
            rows = listOf(battle),
            sessions = listOf(session("s1", "a", 5, 250.0, 10), session("s2", "b", 6, 80.0, 8)),
            members = members,
            rankings = emptyList(),
            nowMillis = at(10),
        ).single()
        assertEquals("completed", battleUi.status)
        assertEquals("a", battleUi.winnerId)
        assertEquals(250.0, battleUi.challengerProgress, 0.001)
    }

    @Test
    fun milestonesCombineLocalHistoryAndCachedCompetitions() {
        val sessions = listOf(session("s1", "a", 5, 250.0, 10))
        val challenge = GamificationInsights.challenges(
            rows = listOf(
                ChallengeEntity("c1", "squad-1", "Volume week", "total_volume", 100L, at(1), at(31), at(1)),
            ),
            cachedProgress = listOf(ChallengeProgressEntity("c1", "a", "Atlas", 250.0, at(10))),
            sessions = sessions,
            members = members,
            userId = "a",
        )
        val goals = GamificationInsights.groupGoals(emptyList(), emptyList(), sessions, members)
        val battles = GamificationInsights.battles(emptyList(), sessions, members, emptyList(), at(10))
        val rankings = listOf(
            WeeklyRankingEntity("squad-1", "2026-W02", "a", "Atlas", 250.0, 1, 1, at(10)),
        )
        val events = GamificationInsights.milestones(
            sessions = sessions,
            records = listOf(
                PersonalRecordEntity("pr1", "a", "squat", 100.0, 8, 126.7, at(5)),
            ),
            badges = listOf(UserBadgeEntity("a", "first_session", at(5))),
            challenges = challenge,
            goals = goals,
            battles = battles,
            rankings = rankings,
            members = members,
            userId = "a",
        )

        assertTrue(events.any { it is MilestoneEvent.PersonalRecord })
        assertTrue(events.any { it is MilestoneEvent.Badge })
        assertTrue(events.any { it is MilestoneEvent.FirstWorkout })
        assertTrue(events.any { it is MilestoneEvent.ChallengeCompleted })
        assertTrue(events.any { it is MilestoneEvent.WeeklyPodium })
        assertTrue(events.first() is MilestoneEvent.ChallengeCompleted)
        assertEquals(at(31), events.first().achievedAtMillis)
    }

    @Test
    fun unfinishedBattleHasNoWinner() {
        val battle = BattleEntity(
            id = "b2",
            squadId = "squad-1",
            challengerId = "a",
            opponentId = "b",
            metricType = "sessions",
            targetValue = 3L,
            startsAt = at(1),
            endsAt = at(31),
            status = "active",
            createdAt = at(1),
        )
        val row = GamificationInsights.battles(
            rows = listOf(battle),
            sessions = listOf(session("s1", "a", 5, 100.0, 10)),
            members = members,
            rankings = emptyList(),
            nowMillis = at(10),
        ).single()
        assertNull(row.winnerId)
        assertEquals("active", row.status)
    }
}
