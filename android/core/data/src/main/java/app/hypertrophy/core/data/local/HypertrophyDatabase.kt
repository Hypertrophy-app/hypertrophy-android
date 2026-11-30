package app.hypertrophy.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        UserEntity::class,
        ExerciseEntity::class,
        WorkoutTemplateEntity::class,
        WorkoutSessionEntity::class,
        PersonalRecordEntity::class,
        SquadEntity::class,
        SquadMemberEntity::class,
        ChallengeEntity::class,
        ChallengeProgressEntity::class,
        GroupGoalEntity::class,
        GroupGoalProgressEntity::class,
        BattleEntity::class,
        WeeklyRankingEntity::class,
        UserBadgeEntity::class,
        SyncOutboxEntity::class,
        ScheduledWorkoutEntity::class,
        SquadMessageEntity::class,
        SquadPresenceEntity::class,
        SquadActivityEntity::class,
        WorkoutInvitationEntity::class,
        HostSessionEntity::class,
        ReminderSettingsEntity::class,
        HealthSummaryEntity::class,
        SyncStateEntity::class,
    ],
    version = 7,
    exportSchema = false,
)
abstract class HypertrophyDatabase : RoomDatabase() {
    abstract fun workoutDao(): WorkoutDao
    abstract fun trainingDao(): TrainingDao
    abstract fun userDao(): UserDao
    abstract fun squadDao(): SquadDao
    abstract fun gamificationDao(): GamificationDao
    abstract fun socialDao(): SocialDao
}
