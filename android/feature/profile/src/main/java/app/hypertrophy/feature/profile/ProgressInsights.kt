package app.hypertrophy.feature.profile

import app.hypertrophy.core.data.local.ExerciseEntity
import app.hypertrophy.core.data.local.PersonalRecordWithExercise
import app.hypertrophy.core.data.local.WorkoutSessionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.serialization.json.Json

enum class ProgressPeriod { WEEK, MONTH }

data class HistoryExercise(
    val exerciseId: String,
    val name: String,
    val sets: Int,
    val reps: Int,
    val volumeKg: Double,
    val bestEstimated1RmKg: Double,
)

data class HistoryEntry(
    val id: String,
    val title: String,
    val createdAtMillis: Long,
    val durationSeconds: Long,
    val totalVolumeKg: Double,
    val avgFormScore: Double?,
    val exercises: List<HistoryExercise>,
)

data class ProgressBucket(
    val key: String,
    val label: String,
    val startMillis: Long,
    val endMillis: Long,
    val dayCount: Int,
    val sessions: Int,
    val volumeKg: Double,
    val sets: Int,
    val reps: Int,
    val durationSeconds: Long,
    val activeDays: Int,
    val avgFormScore: Double,
)

data class MuscleActivity(
    val muscle: MuscleGroup,
    val sessions: Int,
    val primarySets: Int,
    val secondarySets: Int,
    val reps: Int,
    val volumeKg: Double,
) {
    /** Secondary work counts half so assistance volume never outranks compounds. */
    val activityScore: Double get() = primarySets + secondarySets * 0.5
}

data class WorkoutStatistics(
    val sessions: Int,
    val totalVolumeKg: Double,
    val totalSets: Int,
    val totalReps: Int,
    val totalDurationSeconds: Long,
    val avgSessionMinutes: Int,
    val avgFormScore: Double,
    val bestEstimated1RmKg: Double,
)

sealed interface ProgressInsight {
    data class VolumeChange(val percent: Float) : ProgressInsight
    data class SessionChange(val count: Int) : ProgressInsight
    data class TopMuscle(val muscle: MuscleGroup, val score: Double) : ProgressInsight
    data class Consistency(val percent: Int) : ProgressInsight
    object NoData : ProgressInsight
}

data class ProgressReport(
    val label: String,
    val sessions: Int,
    val volumeKg: Double,
    val sets: Int,
    val reps: Int,
    val sessionDelta: Int,
    val volumeDeltaPercent: Float,
    val consistencyPercent: Int,
    val topMuscle: MuscleGroup?,
    val topExercise: ExerciseOption?,
    val insights: List<ProgressInsight>,
)

/** Pure offline analytics over the same Room session rows the UI already observes. */
object ProgressInsights {
    private val weekFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val monthFormatter = DateTimeFormatter.ofPattern("MMM uuuu", Locale.US)
    private val stringListJson = Json { ignoreUnknownKeys = true }

    fun history(
        sessions: List<WorkoutSessionEntity>,
        exerciseById: Map<String, ExerciseEntity>,
    ): List<HistoryEntry> = sessions.sortedByDescending { it.createdAt }.map { session ->
        val sets = ProfileInsights.parseSets(session.setsJson)
        val exercises = sets.groupBy { it.exerciseId }.map { (exerciseId, rows) ->
            HistoryExercise(
                exerciseId = exerciseId,
                name = exerciseById[exerciseId]?.name
                    ?: exerciseId.removePrefix("ex_").replace('_', ' '),
                sets = rows.size,
                reps = rows.sumOf { it.reps },
                volumeKg = rows.sumOf { it.weightKg * it.reps },
                bestEstimated1RmKg = rows.maxOfOrNull {
                    ProfileInsights.estimatedOneRepMax(it.weightKg, it.reps)
                } ?: 0.0,
            )
        }.sortedByDescending { it.volumeKg }
        HistoryEntry(
            id = session.id,
            title = session.title,
            createdAtMillis = session.createdAt,
            durationSeconds = session.durationSeconds,
            totalVolumeKg = session.totalVolumeKg,
            avgFormScore = session.avgFormScore,
            exercises = exercises,
        )
    }

    fun buckets(
        sessions: List<WorkoutSessionEntity>,
        period: ProgressPeriod,
        count: Int,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<ProgressBucket> {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return (0 until count).map { offset ->
            when (period) {
                ProgressPeriod.WEEK -> weekBucket(today, sessions, offset.toLong(), zone)
                ProgressPeriod.MONTH -> monthBucket(today, sessions, offset.toLong(), zone)
            }
        }
    }

    fun muscleActivity(
        sessions: List<WorkoutSessionEntity>,
        exerciseById: Map<String, ExerciseEntity>,
        sinceMillis: Long,
    ): List<MuscleActivity> {
        val primarySets = mutableMapOf<MuscleGroup, Int>()
        val secondarySets = mutableMapOf<MuscleGroup, Int>()
        val sessionDays = mutableMapOf<MuscleGroup, MutableSet<String>>()
        val reps = mutableMapOf<MuscleGroup, Int>()
        val volume = mutableMapOf<MuscleGroup, Double>()

        for (session in sessions) {
            if (session.createdAt < sinceMillis) continue
            for (set in ProfileInsights.parseSets(session.setsJson)) {
                val exercise = exerciseById[set.exerciseId] ?: continue
                val repVolume = set.weightKg * set.reps
                val primary = MuscleGroup.fromCatalogKey(exercise.primaryMuscle)
                if (primary != null) {
                    primarySets[primary] = (primarySets[primary] ?: 0) + 1
                    sessionDays.getOrPut(primary) { linkedSetOf() }.add(session.id)
                    reps[primary] = (reps[primary] ?: 0) + set.reps
                    volume[primary] = (volume[primary] ?: 0.0) + repVolume
                }
                for (secondary in secondaryMuscles(exercise)) {
                    secondarySets[secondary] = (secondarySets[secondary] ?: 0) + 1
                    sessionDays.getOrPut(secondary) { linkedSetOf() }.add(session.id)
                }
            }
        }

        return MuscleGroup.entries.map { muscle ->
            MuscleActivity(
                muscle = muscle,
                sessions = sessionDays[muscle]?.size ?: 0,
                primarySets = primarySets[muscle] ?: 0,
                secondarySets = secondarySets[muscle] ?: 0,
                reps = reps[muscle] ?: 0,
                volumeKg = volume[muscle] ?: 0.0,
            )
        }.sortedByDescending { it.activityScore }
    }

    fun statistics(
        sessions: List<WorkoutSessionEntity>,
        prs: List<PersonalRecordWithExercise>,
    ): WorkoutStatistics {
        if (sessions.isEmpty()) return WorkoutStatistics(0, 0.0, 0, 0, 0L, 0, 0.0, 0.0)
        val sets = sessions.sumOf { ProfileInsights.parseSets(it.setsJson).size }
        val scored = sessions.filter { (it.avgFormScore ?: 0.0) > 0.0 }
        val bestBySets = sessions.asSequence()
            .flatMap { ProfileInsights.parseSets(it.setsJson).asSequence() }
            .maxOfOrNull { ProfileInsights.estimatedOneRepMax(it.weightKg, it.reps) }
            ?: 0.0
        val best = maxOf(bestBySets, prs.maxOfOrNull { it.record.estimated1rm } ?: 0.0)
        val duration = sessions.sumOf { it.durationSeconds.coerceAtLeast(0L) }
        return WorkoutStatistics(
            sessions = sessions.size,
            totalVolumeKg = sessions.sumOf { it.totalVolumeKg },
            totalSets = sets,
            totalReps = sessions.sumOf { session ->
                ProfileInsights.parseSets(session.setsJson).sumOf { it.reps }
            },
            totalDurationSeconds = duration,
            avgSessionMinutes = (duration / sessions.size / 60L).toInt(),
            avgFormScore = if (scored.isEmpty()) {
                0.0
            } else {
                scored.sumOf { it.avgFormScore ?: 0.0 } / scored.size
            },
            bestEstimated1RmKg = best,
        )
    }

    fun report(
        current: ProgressBucket?,
        previous: ProgressBucket?,
        activity: List<MuscleActivity>,
        exerciseOptions: List<ExerciseOption>,
    ): ProgressReport? {
        if (current == null) return null
        val volumeDelta = when {
            current.volumeKg <= 0.0 -> 0f
            previous == null || previous.volumeKg <= 0.0 -> 100f
            else -> ((current.volumeKg - previous.volumeKg) / previous.volumeKg * 100.0).toFloat()
        }
        val sessionDelta = current.sessions - (previous?.sessions ?: 0)
        val consistency = if (current.dayCount <= 0) {
            0
        } else {
            (current.activeDays * 100f / current.dayCount).toInt().coerceIn(0, 100)
        }
        val topMuscle = activity.firstOrNull { it.activityScore > 0.0 }?.muscle
        val insights = buildList {
            if (current.sessions == 0) {
                add(ProgressInsight.NoData)
            } else {
                add(ProgressInsight.VolumeChange(volumeDelta))
                add(ProgressInsight.SessionChange(sessionDelta))
                if (topMuscle != null) {
                    val top = activity.first { it.muscle == topMuscle }
                    add(ProgressInsight.TopMuscle(topMuscle, top.activityScore))
                }
                add(ProgressInsight.Consistency(consistency))
            }
        }
        return ProgressReport(
            label = current.label,
            sessions = current.sessions,
            volumeKg = current.volumeKg,
            sets = current.sets,
            reps = current.reps,
            sessionDelta = sessionDelta,
            volumeDeltaPercent = volumeDelta,
            consistencyPercent = consistency,
            topMuscle = topMuscle,
            topExercise = exerciseOptions.firstOrNull(),
            insights = insights,
        )
    }

    private fun weekBucket(
        today: LocalDate,
        sessions: List<WorkoutSessionEntity>,
        offsetWeeks: Long,
        zone: ZoneId,
    ): ProgressBucket {
        val start = today.with(WeekFields.ISO.dayOfWeek(), 1).minusWeeks(offsetWeeks)
        val end = start.plusDays(6)
        return buildBucket(
            key = "${start.year}-W${start.get(WeekFields.ISO.weekOfWeekBasedYear()).toString().padStart(2, '0')}",
            label = "${weekFormatter.format(start)} - ${weekFormatter.format(end)}",
            start = start,
            end = end,
            sessions = sessions,
            zone = zone,
        )
    }

    private fun monthBucket(
        today: LocalDate,
        sessions: List<WorkoutSessionEntity>,
        offsetMonths: Long,
        zone: ZoneId,
    ): ProgressBucket {
        val month = YearMonth.from(today).minusMonths(offsetMonths)
        return buildBucket(
            key = month.toString(),
            label = monthFormatter.format(month.atDay(1)),
            start = month.atDay(1),
            end = month.atEndOfMonth(),
            sessions = sessions,
            zone = zone,
        )
    }

    private fun buildBucket(
        key: String,
        label: String,
        start: LocalDate,
        end: LocalDate,
        sessions: List<WorkoutSessionEntity>,
        zone: ZoneId,
    ): ProgressBucket {
        val startMillis = start.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMillis = end.atTime(23, 59, 59, 999_999_999).atZone(zone).toInstant().toEpochMilli()
        val scoped = sessions.filter { it.createdAt in startMillis..endMillis }
        val sets = scoped.flatMap { ProfileInsights.parseSets(it.setsJson) }
        val days = ProfileInsights.sessionEpochDays(scoped, zone).toSet()
        val scored = scoped.filter { (it.avgFormScore ?: 0.0) > 0.0 }
        return ProgressBucket(
            key = key,
            label = label,
            startMillis = startMillis,
            endMillis = endMillis,
            dayCount = start.until(end.plusDays(1)).days,
            sessions = scoped.size,
            volumeKg = scoped.sumOf { it.totalVolumeKg },
            sets = sets.size,
            reps = sets.sumOf { it.reps },
            durationSeconds = scoped.sumOf { it.durationSeconds.coerceAtLeast(0L) },
            activeDays = days.size,
            avgFormScore = if (scored.isEmpty()) {
                0.0
            } else {
                scored.sumOf { it.avgFormScore ?: 0.0 } / scored.size
            },
        )
    }

    private fun secondaryMuscles(exercise: ExerciseEntity): List<MuscleGroup> {
        val raw = exercise.secondaryMusclesJson ?: return emptyList()
        return runCatching { stringListJson.decodeFromString<List<String>>(raw) }
            .getOrDefault(emptyList())
            .mapNotNull { MuscleGroup.fromCatalogKey(it) }
    }
}
