package app.hypertrophy.core.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val username: String? = null,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "avatar_url") val avatarUrl: String? = null,
    @ColumnInfo(name = "streak_count") val streakCount: Int = 0,
    @ColumnInfo(name = "last_workout_date") val lastWorkoutDate: Long? = null,
    @ColumnInfo(name = "privacy_stealth_mode") val privacyStealthMode: Boolean = false,
    @ColumnInfo(name = "dashboard_layout_json") val dashboardLayoutJson: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "exercises",
    indices = [Index(value = ["primary_muscle"]), Index(value = ["kinematic_profile_type"])],
)
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "primary_muscle") val primaryMuscle: String,
    @ColumnInfo(name = "secondary_muscles_json") val secondaryMusclesJson: String? = null,
    val equipment: String,
    val difficulty: String = "intermediate",
    @ColumnInfo(name = "instructions_json") val instructionsJson: String? = null,
    @ColumnInfo(name = "glb_asset_key") val glbAssetKey: String? = null,
    @ColumnInfo(name = "kinematic_profile_type") val kinematicProfileType: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "workout_templates", indices = [Index(value = ["user_id", "updated_at"])])
data class WorkoutTemplateEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "user_id") val userId: String,
    val title: String,
    @ColumnInfo(name = "exercises_json") val exercisesJson: String,
    @ColumnInfo(name = "is_public") val isPublic: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "personal_records",
    indices = [Index(value = ["user_id", "exercise_id"]), Index(value = ["achieved_at"])],
)
data class PersonalRecordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "max_weight_kg") val maxWeightKg: Double = 0.0,
    @ColumnInfo(name = "max_reps") val maxReps: Int = 0,
    @ColumnInfo(name = "estimated_1rm") val estimated1rm: Double = 0.0,
    @ColumnInfo(name = "achieved_at") val achievedAt: Long,
)

@Entity(tableName = "squads")
data class SquadEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "invite_code") val inviteCode: String,
    @ColumnInfo(name = "owner_id") val ownerId: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "squad_members",
    primaryKeys = ["squad_id", "user_id"],
    indices = [Index(value = ["squad_id", "joined_at"]), Index(value = ["user_id", "joined_at"])],
)
data class SquadMemberEntity(
    @ColumnInfo(name = "squad_id") val squadId: String,
    @ColumnInfo(name = "user_id") val userId: String,
    val role: String = "athlete",
    @ColumnInfo(name = "joined_at") val joinedAt: Long,
)

@Entity(tableName = "challenges", indices = [Index(value = ["squad_id", "ends_at"])])
data class ChallengeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "squad_id") val squadId: String,
    val title: String,
    @ColumnInfo(name = "metric_type") val metricType: String,
    @ColumnInfo(name = "target_value") val targetValue: Long,
    @ColumnInfo(name = "starts_at") val startsAt: Long,
    @ColumnInfo(name = "ends_at") val endsAt: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "created_by") val createdBy: String = "",
)

@Entity(
    tableName = "challenge_progress",
    primaryKeys = ["challenge_id", "user_id"],
    indices = [
        Index(value = ["challenge_id"]),
        Index(value = ["squad_id", "created_at"]),
        Index(value = ["user_id", "updated_at"]),
    ],
)
data class ChallengeProgressEntity(
    @ColumnInfo(name = "challenge_id") val challengeId: String,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "display_name") val displayName: String = "",
    @ColumnInfo(name = "progress_value") val progressValue: Double,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "squad_id") val squadId: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long = 0L,
)

@Entity(tableName = "group_goals", indices = [Index(value = ["squad_id", "ends_at"])])
data class GroupGoalEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "squad_id") val squadId: String,
    val title: String,
    @ColumnInfo(name = "metric_type") val metricType: String,
    @ColumnInfo(name = "target_value") val targetValue: Long,
    @ColumnInfo(name = "starts_at") val startsAt: Long,
    @ColumnInfo(name = "ends_at") val endsAt: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "created_by") val createdBy: String = "",
)

@Entity(tableName = "group_goal_progress", primaryKeys = ["goal_id"])
data class GroupGoalProgressEntity(
    @ColumnInfo(name = "goal_id") val goalId: String,
    @ColumnInfo(name = "progress_value") val progressValue: Double,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "battles", indices = [Index(value = ["squad_id", "ends_at"])])
data class BattleEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "squad_id") val squadId: String,
    @ColumnInfo(name = "challenger_id") val challengerId: String,
    @ColumnInfo(name = "opponent_id") val opponentId: String,
    @ColumnInfo(name = "metric_type") val metricType: String,
    @ColumnInfo(name = "target_value") val targetValue: Long,
    @ColumnInfo(name = "starts_at") val startsAt: Long,
    @ColumnInfo(name = "ends_at") val endsAt: Long,
    val status: String,
    @ColumnInfo(name = "winner_id") val winnerId: String? = null,
    @ColumnInfo(name = "challenger_progress") val challengerProgress: Double = 0.0,
    @ColumnInfo(name = "opponent_progress") val opponentProgress: Double = 0.0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "weekly_rankings",
    primaryKeys = ["squad_id", "week_key", "user_id"],
    indices = [Index(value = ["squad_id", "week_key", "rank"])],
)
data class WeeklyRankingEntity(
    @ColumnInfo(name = "squad_id") val squadId: String,
    @ColumnInfo(name = "week_key") val weekKey: String,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "volume_kg") val volumeKg: Double,
    @ColumnInfo(name = "sessions") val sessions: Int,
    val rank: Int,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "user_badges", primaryKeys = ["user_id", "badge_code"])
data class UserBadgeEntity(
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "badge_code") val badgeCode: String,
    @ColumnInfo(name = "unlocked_at") val unlockedAt: Long,
)

@Entity(
    tableName = "squad_messages",
    indices = [
        Index(value = ["squad_id", "created_at"]),
        Index(value = ["user_id", "created_at"]),
    ],
)
data class SquadMessageEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "squad_id") val squadId: String,
    @ColumnInfo(name = "user_id") val userId: String,
    val body: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "is_system") val isSystem: Boolean = false,
)

@Entity(
    tableName = "squad_presence",
    primaryKeys = ["squad_id", "user_id"],
    indices = [Index(value = ["squad_id", "updated_at"])],
)
data class SquadPresenceEntity(
    @ColumnInfo(name = "squad_id") val squadId: String,
    @ColumnInfo(name = "user_id") val userId: String,
    val status: String,
    val detail: String = "",
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "squad_activities",
    indices = [
        Index(value = ["squad_id", "created_at"]),
        Index(value = ["squad_id", "is_read", "created_at"]),
        Index(value = ["user_id", "created_at"]),
    ],
)
data class SquadActivityEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "squad_id") val squadId: String,
    @ColumnInfo(name = "user_id") val userId: String,
    val type: String,
    val title: String,
    val body: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String = "{}",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "is_read") val isRead: Boolean = false,
)

@Entity(
    tableName = "workout_invitations",
    indices = [
        Index(value = ["squad_id", "created_at"]),
        Index(value = ["squad_id", "status", "created_at"]),
        Index(value = ["from_user_id", "created_at"]),
        Index(value = ["to_user_id", "created_at"]),
    ],
)
data class WorkoutInvitationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "squad_id") val squadId: String,
    @ColumnInfo(name = "from_user_id") val fromUserId: String,
    @ColumnInfo(name = "to_user_id") val toUserId: String,
    val title: String,
    val note: String? = null,
    @ColumnInfo(name = "exercises_json") val exercisesJson: String,
    val status: String = "pending",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "expires_at") val expiresAt: Long,
    @ColumnInfo(name = "responded_at") val respondedAt: Long? = null,
)

@Entity(
    tableName = "host_sessions",
    primaryKeys = ["squad_id"],
    indices = [Index(value = ["squad_id", "created_at"])],
)
data class HostSessionEntity(
    @ColumnInfo(name = "squad_id") val squadId: String,
    @ColumnInfo(name = "host_user_id") val hostUserId: String,
    @ColumnInfo(name = "queue_json") val queueJson: String,
    @ColumnInfo(name = "rest_seconds") val restSeconds: Int,
    @ColumnInfo(name = "started_at") val startedAt: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** Local-only reminder preferences. The UI observes this through Room. */
@Entity(
    tableName = "reminder_settings",
    indices = [Index(value = ["user_id", "updated_at"])],
)
data class ReminderSettingsEntity(
    @ColumnInfo(name = "user_id") @PrimaryKey val userId: String,
    val enabled: Boolean = true,
    @ColumnInfo(name = "lead_minutes") val leadMinutes: Int = 30,
    @ColumnInfo(name = "reminder_hour") val reminderHour: Int = 8,
    @ColumnInfo(name = "reminder_minute") val reminderMinute: Int = 0,
    @ColumnInfo(name = "include_rest_days") val includeRestDays: Boolean = false,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** One locally aggregated day of Health Connect input. Health Connect is never authoritative. */
@Entity(
    tableName = "health_summaries",
    primaryKeys = ["user_id", "day_epoch"],
    indices = [
        Index(value = ["user_id", "updated_at"]),
        Index(value = ["day_epoch"]),
    ],
)
data class HealthSummaryEntity(
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "day_epoch") val dayEpoch: Long,
    val steps: Long = 0L,
    @ColumnInfo(name = "distance_meters") val distanceMeters: Double = 0.0,
    @ColumnInfo(name = "active_calories") val activeCalories: Double = 0.0,
    @ColumnInfo(name = "workout_minutes") val workoutMinutes: Int = 0,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** Durable pull cursor so a restore never replays or skips remote rows. */
@Entity(tableName = "sync_state", primaryKeys = ["user_id"])
data class SyncStateEntity(
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "last_pull_at") val lastPullAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)
