package app.hypertrophy.feature.profile

import app.hypertrophy.core.data.local.ExerciseEntity
import app.hypertrophy.core.data.local.WorkoutSessionEntity
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressInsightsTest {
    private val zone = ZoneOffset.UTC
    private val now = LocalDate.of(2026, 11, 29).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun historyGroupsSetsByExerciseAndOrdersSessionsNewestFirst() {
        val older = session(
            id = "old",
            createdAt = now - TimeUnit.DAYS.toMillis(2),
            setsJson = sets(
                set("ex_bench_press", reps = 8, weight = 80.0),
                set("ex_bench_press", reps = 6, weight = 80.0),
            ),
        )
        val newer = session(
            id = "new",
            createdAt = now - TimeUnit.DAYS.toMillis(1),
            setsJson = sets(set("ex_back_squat", reps = 5, weight = 100.0)),
        )
        val exercises = mapOf(
            "ex_bench_press" to exercise("ex_bench_press", "Bench Press", "chest"),
            "ex_back_squat" to exercise("ex_back_squat", "Back Squat", "quadriceps"),
        )

        val history = ProgressInsights.history(listOf(older, newer), exercises)

        assertEquals(listOf("new", "old"), history.map { it.id })
        assertEquals(2, history[1].exercises.single { it.exerciseId == "ex_bench_press" }.sets)
        assertEquals(1_120.0, history[1].exercises.single().volumeKg, 0.001)
        assertEquals(101.333, history[1].exercises.single().bestEstimated1RmKg, 0.001)
    }

    @Test
    fun weeklyBucketsSeparateCurrentAndPreviousWeeks() {
        val current = session("current", now - TimeUnit.HOURS.toMillis(2))
        val previous = session("previous", now - TimeUnit.DAYS.toMillis(8))
        val old = session("old", now - TimeUnit.DAYS.toMillis(40))

        val buckets = ProgressInsights.buckets(
            sessions = listOf(current, previous, old),
            period = ProgressPeriod.WEEK,
            count = 2,
            nowMillis = now,
            zone = zone,
        )

        assertEquals(2, buckets.size)
        assertEquals(1, buckets[0].sessions)
        assertEquals(1, buckets[1].sessions)
        assertEquals(7, buckets[0].dayCount)
        assertTrue(buckets[0].key != buckets[1].key)
        assertTrue(buckets[0].label.isNotBlank())
    }

    @Test
    fun monthlyBucketsSeparateMonths() {
        val thisMonth = session("this", now - TimeUnit.DAYS.toMillis(1))
        val lastMonth = session("last", now - TimeUnit.DAYS.toMillis(31))
        val buckets = ProgressInsights.buckets(
            sessions = listOf(thisMonth, lastMonth),
            period = ProgressPeriod.MONTH,
            count = 2,
            nowMillis = now,
            zone = zone,
        )

        assertEquals("2026-11", buckets[0].key)
        assertEquals("2026-10", buckets[1].key)
        assertEquals(1, buckets[0].sessions)
        assertEquals(1, buckets[1].sessions)
    }

    @Test
    fun muscleActivityCountsPrimaryAndSecondaryWork() {
        val bench = exercise(
            "ex_bench_press",
            "Bench Press",
            "chest",
            secondaryMusclesJson = """["front_delts","triceps"]""",
        )
        val sessionAt = session(
            id = "s1",
            createdAt = now,
            setsJson = sets(set("ex_bench_press", reps = 10, weight = 60.0)),
        )

        val activity = ProgressInsights.muscleActivity(
            sessions = listOf(sessionAt),
            exerciseById = mapOf("ex_bench_press" to bench),
            sinceMillis = now - 1L,
        )

        val chest = activity.first { it.muscle == MuscleGroup.CHEST }
        val triceps = activity.first { it.muscle == MuscleGroup.TRICEPS }
        assertEquals(1, chest.primarySets)
        assertEquals(1, chest.sessions)
        assertEquals(600.0, chest.volumeKg, 0.001)
        assertEquals(0, triceps.primarySets)
        assertEquals(1, triceps.secondarySets)
        assertEquals(1.0, chest.activityScore, 0.001)
    }

    @Test
    fun statisticsAggregateDurationSetsRepsAndBestEstimate() {
        val sessionAt = session(
            id = "s1",
            createdAt = now,
            durationSeconds = 3_600L,
            avgFormScore = 88.0,
            setsJson = sets(
                set("ex_back_squat", reps = 5, weight = 100.0),
                set("ex_bench_press", reps = 10, weight = 60.0),
            ),
        )

        val stats = ProgressInsights.statistics(listOf(sessionAt), emptyList())

        assertEquals(1, stats.sessions)
        assertEquals(2, stats.totalSets)
        assertEquals(15, stats.totalReps)
        assertEquals(3_600L, stats.totalDurationSeconds)
        assertEquals(60, stats.avgSessionMinutes)
        assertEquals(88.0, stats.avgFormScore, 0.001)
        assertEquals(116.667, stats.bestEstimated1RmKg, 0.001)
    }

    @Test
    fun reportSummarizesCurrentPeriodAgainstPrevious() {
        val current = bucket("current", sessions = 4, volume = 1_200.0, activeDays = 3, dayCount = 7)
        val previous = bucket("previous", sessions = 2, volume = 1_000.0, activeDays = 2, dayCount = 7)
        val activity = ProgressInsights.muscleActivity(
            sessions = listOf(
                session(
                    "s1",
                    current.startMillis,
                    setsJson = sets(set("ex_bench_press", 8, 80.0)),
                ),
            ),
            exerciseById = mapOf("ex_bench_press" to exercise("ex_bench_press", "Bench Press", "chest")),
            sinceMillis = current.startMillis,
        )

        val report = ProgressInsights.report(
            current = current,
            previous = previous,
            activity = activity,
            exerciseOptions = listOf(ExerciseOption("ex_bench_press", "Bench Press", 104.0)),
        )!!

        assertEquals(4, report.sessions)
        assertEquals(2, report.sessionDelta)
        assertEquals(20f, report.volumeDeltaPercent, 0.001f)
        assertEquals(42, report.consistencyPercent)
        assertEquals(MuscleGroup.CHEST, report.topMuscle)
        assertEquals("Bench Press", report.topExercise?.name)
        assertTrue(report.insights.any { it is ProgressInsight.VolumeChange })
    }

    private fun session(
        id: String,
        createdAt: Long,
        setsJson: String = sets(),
        durationSeconds: Long = 1_800L,
        avgFormScore: Double = 90.0,
    ) = WorkoutSessionEntity(
        id = id,
        userId = "local-user",
        squadId = null,
        title = "Session $id",
        startedAt = createdAt - TimeUnit.SECONDS.toMillis(durationSeconds),
        endedAt = createdAt,
        durationSeconds = durationSeconds,
        totalVolumeKg = 1_000.0,
        avgFormScore = avgFormScore,
        setsJson = setsJson,
        createdAt = createdAt,
    )

    private fun exercise(
        id: String,
        name: String,
        primaryMuscle: String,
        secondaryMusclesJson: String? = null,
    ) = ExerciseEntity(
        id = id,
        name = name,
        primaryMuscle = primaryMuscle,
        secondaryMusclesJson = secondaryMusclesJson,
        equipment = "Barbell",
        kinematicProfileType = "SQUAT",
        createdAt = 0L,
    )

    private fun set(exerciseId: String, reps: Int, weight: Double) =
        """{"exerciseId":"$exerciseId","reps":$reps,"weightKg":$weight,"romPercent":90.0,"tempoLabel":"3-1-1","formScore":90}"""

    private fun sets(vararg rows: String) = rows.joinToString(prefix = "[", postfix = "]")

    private fun bucket(
        key: String,
        sessions: Int,
        volume: Double,
        activeDays: Int,
        dayCount: Int,
    ) = ProgressBucket(
        key = key,
        label = key,
        startMillis = now - TimeUnit.DAYS.toMillis(dayCount.toLong() - 1L),
        endMillis = now,
        dayCount = dayCount,
        sessions = sessions,
        volumeKg = volume,
        sets = sessions * 5,
        reps = sessions * 40,
        durationSeconds = sessions * 3_600L,
        activeDays = activeDays,
        avgFormScore = 88.0,
    )
}
