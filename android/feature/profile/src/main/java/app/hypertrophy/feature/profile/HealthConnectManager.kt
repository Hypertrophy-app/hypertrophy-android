package app.hypertrophy.feature.profile

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import app.hypertrophy.core.data.local.HealthSummaryEntity
import app.hypertrophy.core.data.local.WorkoutSessionEntity
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.reflect.KClass

/**
 * Thin wrapper around the Health Connect client. Writes use session-derived
 * client record ids, which makes exports idempotent: syncing twice updates the
 * same records instead of duplicating activities in the user's health store.
 */
class HealthConnectManager(private val context: Context) {
    val availability: Int get() = HealthConnectClient.getSdkStatus(context)

    val isAvailable: Boolean
        get() = availability == HealthConnectClient.SDK_AVAILABLE

    private val client: HealthConnectClient? by lazy {
        if (isAvailable) HealthConnectClient.getOrCreate(context) else null
    }

    val writePermissions: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
    )

    val readPermissions: Set<String> = setOf(
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
    )

    val permissions: Set<String> = writePermissions + readPermissions

    suspend fun hasWritePermissions(): Boolean = hasPermissions(writePermissions)

    suspend fun hasReadPermissions(): Boolean = hasPermissions(readPermissions)

    private suspend fun hasPermissions(required: Set<String>): Boolean {
        val c = client ?: return false
        val granted = runCatching { c.permissionController.getGrantedPermissions() }
            .getOrDefault(emptySet())
        return granted.containsAll(required)
    }

    /**
     * Reads only daily aggregate totals. No record stream, route, or raw sensor
     * sample ever leaves Health Connect or enters this app's sync outbox.
     */
    suspend fun readDailySummaries(
        userId: String,
        days: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<HealthSummaryEntity> {
        val c = client ?: return emptyList()
        if (!hasReadPermissions()) return emptyList()
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()

        return (days - 1 downTo 0).mapNotNull { offset ->
            val date = today.minusDays(offset.toLong())
            val start = date.atStartOfDay(zone).toInstant()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant()
            val aggregate = runCatching {
                c.aggregate(
                    AggregateRequest(
                        metrics = setOf(
                            StepsRecord.COUNT_TOTAL,
                            DistanceRecord.DISTANCE_TOTAL,
                            ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL,
                            ExerciseSessionRecord.EXERCISE_DURATION_TOTAL,
                        ),
                        timeRangeFilter = TimeRangeFilter.between(start, end),
                    ),
                )
            }.getOrNull() ?: return@mapNotNull null

            HealthSummaryEntity(
                userId = userId,
                dayEpoch = date.toEpochDay(),
                steps = aggregate[StepsRecord.COUNT_TOTAL] ?: 0L,
                distanceMeters = aggregate[DistanceRecord.DISTANCE_TOTAL]?.inMeters ?: 0.0,
                activeCalories = aggregate[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]
                    ?.inKilocalories ?: 0.0,
                workoutMinutes = aggregate[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]
                    ?.toMinutes()?.toInt() ?: 0,
                updatedAt = nowMillis,
            )
        }
    }

    /**
     * Writes one exercise session and its estimated active-calorie record per
     * local workout. Returns the number of workouts exported, or zero when the
     * client or permissions are unavailable.
     */
    suspend fun writeSessions(sessions: List<WorkoutSessionEntity>): Int {
        val c = client ?: return 0
        // Reading the existing client record is required to calculate the next revision; without
        // it a second export would reuse version 1 and Health Connect would reject the update.
        if (!hasWritePermissions() || !hasReadPermissions()) return 0

        val drafts = HealthConnectExport.drafts(sessions)
        if (drafts.isEmpty()) return 0

        var written = 0
        for (chunk in drafts.chunked(MAX_SESSIONS_PER_BATCH)) {
            val records = mutableListOf<Record>()
            for (draft in chunk) {
                val start = Instant.ofEpochMilli(draft.startMillis)
                val end = Instant.ofEpochMilli(draft.endMillis)
                val startOffset = offsetAt(start)
                val endOffset = offsetAt(end)
                records += ExerciseSessionRecord(
                    startTime = start,
                    startZoneOffset = startOffset,
                    endTime = end,
                    endZoneOffset = endOffset,
                    metadata = Metadata.manualEntry(
                        draft.exerciseClientRecordId,
                        nextClientRecordVersion(c, ExerciseSessionRecord::class, draft.exerciseClientRecordId),
                    ),
                    exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
                    title = draft.title,
                )
                records += ActiveCaloriesBurnedRecord(
                    startTime = start,
                    startZoneOffset = startOffset,
                    endTime = end,
                    endZoneOffset = endOffset,
                    energy = Energy.kilocalories(draft.activeCalories),
                    metadata = Metadata.manualEntry(
                        draft.caloriesClientRecordId,
                        nextClientRecordVersion(c, ActiveCaloriesBurnedRecord::class, draft.caloriesClientRecordId),
                    ),
                )
            }
            c.insertRecords(records)
            written += chunk.size
        }
        return written
    }

    /** Health Connect requires a strictly increasing client record version on every update. */
    private suspend fun <T : Record> nextClientRecordVersion(
        client: HealthConnectClient,
        recordType: KClass<T>,
        clientRecordId: String,
    ): Long {
        val existing = runCatching { client.readRecord(recordType, clientRecordId).record }
            .getOrNull()
        return (existing?.metadata?.clientRecordVersion ?: 0L) + 1L
    }

    suspend fun writeExerciseSession(
        title: String,
        startTime: Instant,
        endTime: Instant,
        exerciseType: Int = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
    ): Boolean {
        val c = client ?: return false
        if (!hasWritePermissions()) return false
        return runCatching {
            c.insertRecords(
                listOf(
                    ExerciseSessionRecord(
                        startTime = startTime,
                        startZoneOffset = offsetAt(startTime),
                        endTime = endTime,
                        endZoneOffset = offsetAt(endTime),
                        metadata = Metadata.manualEntry(),
                        exerciseType = exerciseType,
                        title = title.take(HealthConnectExport.MAX_TITLE_LENGTH),
                    ),
                ),
            )
            true
        }.getOrDefault(false)
    }

    suspend fun writeActiveCalories(calories: Double, startTime: Instant, endTime: Instant): Boolean {
        val c = client ?: return false
        if (!hasWritePermissions()) return false
        return runCatching {
            c.insertRecords(
                listOf(
                    ActiveCaloriesBurnedRecord(
                        startTime = startTime,
                        startZoneOffset = offsetAt(startTime),
                        endTime = endTime,
                        endZoneOffset = offsetAt(endTime),
                        energy = Energy.kilocalories(calories.coerceAtLeast(0.0)),
                        metadata = Metadata.manualEntry(),
                    ),
                ),
            )
            true
        }.getOrDefault(false)
    }

    private fun offsetAt(instant: Instant): ZoneOffset =
        ZoneId.systemDefault().rules.getOffset(instant)

    companion object {
        /** Two records per session; Health Connect caps a request at 1,000. */
        const val MAX_SESSIONS_PER_BATCH = 250
    }
}
