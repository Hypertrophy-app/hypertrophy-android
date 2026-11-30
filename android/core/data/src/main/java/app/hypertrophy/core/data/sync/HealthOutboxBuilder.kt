package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.HealthSummaryEntity
import app.hypertrophy.core.data.local.SyncOutboxEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** Compact daily totals only. Health Connect records and routes are never sent. */
@Serializable
data class HealthSummarySyncPayload(
    val userId: String,
    val dayEpoch: Long,
    val steps: Long,
    val distanceMeters: Double,
    val activeCalories: Double,
    val workoutMinutes: Int,
    val updatedAt: Long,
)

object HealthOutboxBuilder {
    const val HEALTH_SUMMARY_ENTITY = "health_summary"

    private val json = Json { encodeDefaults = true }

    fun summary(
        summary: HealthSummaryEntity,
        createdAt: Long = System.currentTimeMillis(),
    ): SyncOutboxEntity {
        val payload = json.encodeToString(
            HealthSummarySyncPayload(
                userId = summary.userId,
                dayEpoch = summary.dayEpoch,
                steps = summary.steps,
                distanceMeters = summary.distanceMeters,
                activeCalories = summary.activeCalories,
                workoutMinutes = summary.workoutMinutes,
                updatedAt = summary.updatedAt,
            ),
        )
        // A refresh can import the same daily summary many times. Deriving the id from the
        // user, day, and revision lets Room collapse duplicates instead of filling the outbox
        // with copies of one fact.
        val id = UUID.nameUUIDFromBytes(
            "${summary.userId}:${summary.dayEpoch}:${summary.updatedAt}".toByteArray(Charsets.UTF_8),
        ).toString()
        return SyncOutboxEntity(
            id = id,
            userId = summary.userId,
            entityType = HEALTH_SUMMARY_ENTITY,
            entityId = "${summary.userId}:${summary.dayEpoch}",
            operation = "update",
            payloadJson = payload,
            createdAt = createdAt,
        )
    }
}
