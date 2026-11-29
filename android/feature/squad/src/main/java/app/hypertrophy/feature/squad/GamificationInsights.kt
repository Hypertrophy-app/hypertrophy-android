package app.hypertrophy.feature.squad

import app.hypertrophy.core.data.local.BattleEntity
import app.hypertrophy.core.data.local.ChallengeEntity
import app.hypertrophy.core.data.local.ChallengeProgressEntity
import app.hypertrophy.core.data.local.GroupGoalEntity
import app.hypertrophy.core.data.local.GroupGoalProgressEntity
import app.hypertrophy.core.data.local.PersonalRecordEntity
import app.hypertrophy.core.data.local.SquadMemberEntity
import app.hypertrophy.core.data.local.UserBadgeEntity
import app.hypertrophy.core.data.local.WeeklyRankingEntity
import app.hypertrophy.core.data.local.WorkoutSessionEntity
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.WeekFields
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class GamificationMetric(val key: String) {
    TOTAL_VOLUME("total_volume"),
    SESSIONS("sessions"),
    STREAK("streak"),
    REPS("reps"),
    ;

    companion object {
        fun from(key: String): GamificationMetric =
            entries.firstOrNull { it.key == key } ?: TOTAL_VOLUME
    }
}

@Serializable
private data class GamificationSet(
    val exerciseId: String = "",
    val reps: Int = 0,
    val weightKg: Double = 0.0,
)

data class ChallengeUi(
    val id: String,
    val title: String,
    val metric: GamificationMetric,
    val targetValue: Long,
    val startsAt: Long,
    val endsAt: Long,
    val createdBy: String,
    val progressValue: Double,
    val progressFraction: Float,
    val completed: Boolean,
    val leaderName: String?,
    val leaderProgress: Double,
)

data class GroupGoalUi(
    val id: String,
    val title: String,
    val metric: GamificationMetric,
    val targetValue: Long,
    val startsAt: Long,
    val endsAt: Long,
    val progressValue: Double,
    val progressFraction: Float,
    val completed: Boolean,
    val contributorCount: Int,
)

data class BattleUi(
    val id: String,
    val challengerId: String,
    val opponentId: String,
    val challengerName: String,
    val opponentName: String,
    val metric: GamificationMetric,
    val targetValue: Long,
    val startsAt: Long,
    val endsAt: Long,
    val status: String,
    val winnerId: String?,
    val challengerProgress: Double,
    val opponentProgress: Double,
)

sealed interface MilestoneEvent {
    val achievedAtMillis: Long

    data class PersonalRecord(
        val exerciseId: String,
        val weightKg: Double,
        val reps: Int,
        val estimated1rmKg: Double,
        override val achievedAtMillis: Long,
    ) : MilestoneEvent

    data class Badge(
        val code: String,
        override val achievedAtMillis: Long,
    ) : MilestoneEvent

    data class FirstWorkout(override val achievedAtMillis: Long) : MilestoneEvent

    data class ConsistencyStreak(
        val days: Int,
        override val achievedAtMillis: Long,
    ) : MilestoneEvent

    data class ChallengeCompleted(
        val title: String,
        override val achievedAtMillis: Long,
    ) : MilestoneEvent

    data class GoalCompleted(
        val title: String,
        override val achievedAtMillis: Long,
    ) : MilestoneEvent

    data class BattleWon(
        val opponentName: String,
        override val achievedAtMillis: Long,
    ) : MilestoneEvent

    data class WeeklyPodium(
        val rank: Int,
        val weekKey: String,
        override val achievedAtMillis: Long,
    ) : MilestoneEvent
}

/**
 * Pure offline gamification math. Every input is a cached Room row; the same
 * metric definitions are mirrored by `backend/src/gamification.ts` so a locally
 * computed progress bar matches the server snapshot after sync.
 */
object GamificationInsights {
    private val setJson = Json { ignoreUnknownKeys = true }

    fun isoWeekKey(nowMillis: Long): String {
        val date = Instant.ofEpochMilli(nowMillis).atZone(ZoneOffset.UTC).toLocalDate()
        val thursday = date.plusDays(4L - date.dayOfWeek.value.toLong())
        val week = thursday.get(WeekFields.ISO.weekOfWeekBasedYear()).toString().padStart(2, '0')
        return "${thursday.year}-W$week"
    }

    fun metricValue(sessions: List<WorkoutSessionEntity>, metric: GamificationMetric): Double =
        when (metric) {
            GamificationMetric.TOTAL_VOLUME -> sessions.sumOf { it.totalVolumeKg }
            GamificationMetric.SESSIONS -> sessions.size.toDouble()
            GamificationMetric.STREAK -> longestStreakDays(sessions).toDouble()
            GamificationMetric.REPS -> sessions.sumOf { session ->
                parseSets(session.setsJson).sumOf { it.reps }
            }.toDouble()
        }

    fun longestStreakDays(sessions: List<WorkoutSessionEntity>): Int {
        val days = sessions.asSequence()
            .map { Instant.ofEpochMilli(it.createdAt).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
            .toSortedSet()
        if (days.isEmpty()) return 0
        var best = 1
        var current = 1
        var previous = days.first()
        for (day in days.drop(1)) {
            current = if (day == previous + 1L) current + 1 else 1
            best = maxOf(best, current)
            previous = day
        }
        return best
    }

    fun challenges(
        rows: List<ChallengeEntity>,
        cachedProgress: List<ChallengeProgressEntity>,
        sessions: List<WorkoutSessionEntity>,
        members: List<SquadMemberEntity>,
        userId: String,
    ): List<ChallengeUi> {
        val names = memberNames(members) + cachedProgress.associate {
            it.userId to it.displayName.ifBlank { it.userId }
        }
        return rows.map { row ->
            val metric = GamificationMetric.from(row.metricType)
            val cached = cachedProgress.filter { it.challengeId == row.id }
            val progress = if (cached.isEmpty()) {
                members.map { member ->
                    member.userId to metricValue(
                        sessionsFor(sessions, member.userId, row.startsAt, row.endsAt),
                        metric,
                    )
                }
            } else {
                cached.map { it.userId to it.progressValue }
            }
            val leader = progress.maxByOrNull { it.second }
            val own = progress.firstOrNull { it.first == userId }?.second ?: 0.0
            ChallengeUi(
                id = row.id,
                title = row.title,
                metric = metric,
                targetValue = row.targetValue,
                startsAt = row.startsAt,
                endsAt = row.endsAt,
                createdBy = row.createdBy,
                progressValue = own,
                progressFraction = fraction(own, row.targetValue),
                completed = own >= row.targetValue,
                leaderName = leader?.let { names[it.first] ?: it.first },
                leaderProgress = leader?.second ?: 0.0,
            )
        }
    }

    fun groupGoals(
        rows: List<GroupGoalEntity>,
        cachedProgress: List<GroupGoalProgressEntity>,
        sessions: List<WorkoutSessionEntity>,
        members: List<SquadMemberEntity>,
    ): List<GroupGoalUi> = rows.map { row ->
        val metric = GamificationMetric.from(row.metricType)
        val scoped = sessions.filter { it.createdAt in row.startsAt..row.endsAt }
        val progress = cachedProgress.firstOrNull { it.goalId == row.id }?.progressValue
            ?: metricValue(scoped, metric)
        GroupGoalUi(
            id = row.id,
            title = row.title,
            metric = metric,
            targetValue = row.targetValue,
            startsAt = row.startsAt,
            endsAt = row.endsAt,
            progressValue = progress,
            progressFraction = fraction(progress, row.targetValue),
            completed = progress >= row.targetValue,
            contributorCount = scoped.map { it.userId }.toSet().size,
        )
    }

    fun battles(
        rows: List<BattleEntity>,
        sessions: List<WorkoutSessionEntity>,
        members: List<SquadMemberEntity>,
        rankings: List<WeeklyRankingEntity>,
        nowMillis: Long,
    ): List<BattleUi> {
        val names = memberNames(members) + rankings.associate {
            it.userId to it.displayName.ifBlank { it.userId }
        }
        return rows.map { row ->
            val metric = GamificationMetric.from(row.metricType)
            val hasServerProgress = row.challengerProgress != 0.0 || row.opponentProgress != 0.0
            val challengerProgress = if (hasServerProgress) {
                row.challengerProgress
            } else {
                metricValue(
                    sessionsFor(sessions, row.challengerId, row.startsAt, row.endsAt),
                    metric,
                )
            }
            val opponentProgress = if (hasServerProgress) {
                row.opponentProgress
            } else {
                metricValue(
                    sessionsFor(sessions, row.opponentId, row.startsAt, row.endsAt),
                    metric,
                )
            }
            val status = when {
                nowMillis < row.startsAt -> "scheduled"
                nowMillis < row.endsAt -> "active"
                else -> "completed"
            }
            val winnerId = row.winnerId ?: when {
                status != "completed" || challengerProgress == opponentProgress -> null
                challengerProgress > opponentProgress -> row.challengerId
                else -> row.opponentId
            }
            BattleUi(
                id = row.id,
                challengerId = row.challengerId,
                opponentId = row.opponentId,
                challengerName = names[row.challengerId] ?: row.challengerId,
                opponentName = names[row.opponentId] ?: row.opponentId,
                metric = metric,
                targetValue = row.targetValue,
                startsAt = row.startsAt,
                endsAt = row.endsAt,
                status = status,
                winnerId = winnerId,
                challengerProgress = challengerProgress,
                opponentProgress = opponentProgress,
            )
        }
    }

    fun milestones(
        sessions: List<WorkoutSessionEntity>,
        records: List<PersonalRecordEntity>,
        badges: List<UserBadgeEntity>,
        challenges: List<ChallengeUi>,
        goals: List<GroupGoalUi>,
        battles: List<BattleUi>,
        rankings: List<WeeklyRankingEntity>,
        members: List<SquadMemberEntity>,
        userId: String,
    ): List<MilestoneEvent> {
        val names = memberNames(members) + rankings.associate {
            it.userId to it.displayName.ifBlank { it.userId }
        }
        val events = mutableListOf<MilestoneEvent>()
        sessions.minByOrNull { it.createdAt }?.let {
            events.add(MilestoneEvent.FirstWorkout(it.createdAt))
        }
        val streak = longestStreakDays(sessions)
        if (streak >= 3 && sessions.isNotEmpty()) {
            events.add(
                MilestoneEvent.ConsistencyStreak(
                    days = streak,
                    achievedAtMillis = sessions.maxOf { it.createdAt },
                ),
            )
        }
        records.forEach { record ->
            events.add(
                MilestoneEvent.PersonalRecord(
                    exerciseId = record.exerciseId,
                    weightKg = record.maxWeightKg,
                    reps = record.maxReps,
                    estimated1rmKg = record.estimated1rm,
                    achievedAtMillis = record.achievedAt,
                ),
            )
        }
        badges.forEach { badge ->
            events.add(MilestoneEvent.Badge(badge.badgeCode, badge.unlockedAt))
        }
        challenges.filter { it.completed }.forEach { challenge ->
            events.add(MilestoneEvent.ChallengeCompleted(challenge.title, challenge.endsAt))
        }
        goals.filter { it.completed }.forEach { goal ->
            events.add(MilestoneEvent.GoalCompleted(goal.title, goal.endsAt))
        }
        battles.filter { it.winnerId == userId }.forEach { battle ->
            events.add(
                MilestoneEvent.BattleWon(
                    opponentName = names[battle.opponentId] ?: battle.opponentId,
                    achievedAtMillis = battle.endsAt,
                ),
            )
        }
        rankings.filter { it.userId == userId && it.rank <= 3 }.forEach { ranking ->
            events.add(
                MilestoneEvent.WeeklyPodium(
                    rank = ranking.rank,
                    weekKey = ranking.weekKey,
                    achievedAtMillis = ranking.updatedAt,
                ),
            )
        }
        return events.sortedByDescending { it.achievedAtMillis }.take(30)
    }

    private fun sessionsFor(
        sessions: List<WorkoutSessionEntity>,
        userId: String,
        startsAt: Long,
        endsAt: Long,
    ): List<WorkoutSessionEntity> = sessions.filter {
        it.userId == userId && it.createdAt in startsAt..endsAt
    }

    private fun memberNames(members: List<SquadMemberEntity>): Map<String, String> =
        members.associate { it.userId to it.userId }

    private fun fraction(value: Double, target: Long): Float = when {
        target <= 0L || value <= 0.0 -> 0f
        else -> (value / target.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    private fun parseSets(raw: String): List<GamificationSet> = runCatching {
        setJson.decodeFromString<List<GamificationSet>>(raw)
    }.getOrDefault(emptyList())
}
