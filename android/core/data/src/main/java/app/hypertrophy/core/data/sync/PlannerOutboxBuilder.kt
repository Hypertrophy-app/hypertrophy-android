package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.ScheduledWorkoutEntity
import app.hypertrophy.core.data.local.SyncOutboxEntity
import app.hypertrophy.core.data.local.WorkoutTemplateEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class TemplateSyncPayload(
    val id: String,
    val userId: String,
    val title: String,
    val exercisesJson: String,
    val isPublic: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class ScheduledWorkoutSyncPayload(
    val id: String,
    val userId: String,
    val templateId: String?,
    val title: String,
    val scheduledDay: Long,
    val isRestDay: Boolean,
    val isCompleted: Boolean,
    val isKeyCompound: Boolean,
    val exercisesJson: String?,
    val createdAt: Long,
)

@Serializable
data class PlannerDeletePayload(val id: String, val userId: String)

/** Builds idempotent outbox rows for planner mutations. */
object PlannerOutboxBuilder {
    const val TEMPLATE_ENTITY = "workout_template"
    const val SCHEDULE_ENTITY = "scheduled_workout"

    private val json = Json { encodeDefaults = true }

    fun template(
        template: WorkoutTemplateEntity,
        operation: String,
        createdAt: Long = System.currentTimeMillis(),
    ): SyncOutboxEntity = entry(
        entityType = TEMPLATE_ENTITY,
        entityId = template.id,
        operation = operation,
        payload = json.encodeToString(
            TemplateSyncPayload(
                id = template.id,
                userId = template.userId,
                title = template.title,
                exercisesJson = template.exercisesJson,
                isPublic = template.isPublic,
                createdAt = template.createdAt,
                updatedAt = template.updatedAt,
            ),
        ),
        createdAt = createdAt,
    )

    fun schedule(
        workout: ScheduledWorkoutEntity,
        operation: String,
        createdAt: Long = System.currentTimeMillis(),
    ): SyncOutboxEntity = entry(
        entityType = SCHEDULE_ENTITY,
        entityId = workout.id,
        operation = operation,
        payload = json.encodeToString(
            ScheduledWorkoutSyncPayload(
                id = workout.id,
                userId = workout.userId,
                templateId = workout.templateId,
                title = workout.title,
                scheduledDay = workout.scheduledDay,
                isRestDay = workout.isRestDay,
                isCompleted = workout.isCompleted,
                isKeyCompound = workout.isKeyCompound,
                exercisesJson = workout.exercisesJson,
                createdAt = workout.createdAt,
            ),
        ),
        createdAt = createdAt,
    )

    fun scheduleDelete(
        id: String,
        userId: String,
        createdAt: Long = System.currentTimeMillis(),
    ): SyncOutboxEntity = entry(
        entityType = SCHEDULE_ENTITY,
        entityId = id,
        operation = "delete",
        payload = json.encodeToString(PlannerDeletePayload(id = id, userId = userId)),
        createdAt = createdAt,
    )

    fun templateDelete(
        id: String,
        userId: String,
        createdAt: Long = System.currentTimeMillis(),
    ): SyncOutboxEntity = entry(
        entityType = TEMPLATE_ENTITY,
        entityId = id,
        operation = "delete",
        payload = json.encodeToString(PlannerDeletePayload(id = id, userId = userId)),
        createdAt = createdAt,
    )

    private fun entry(
        entityType: String,
        entityId: String,
        operation: String,
        payload: String,
        createdAt: Long,
    ): SyncOutboxEntity = SyncOutboxEntity(
        id = UUID.randomUUID().toString(),
        userId = extractUserId(payload),
        entityType = entityType,
        entityId = entityId,
        operation = operation,
        payloadJson = payload,
        createdAt = createdAt,
    )

    private fun extractUserId(payload: String): String = runCatching {
        JSONObject(payload).getString("userId")
    }.getOrDefault("")
}

private fun JSONObject(raw: String): org.json.JSONObject = org.json.JSONObject(raw)
