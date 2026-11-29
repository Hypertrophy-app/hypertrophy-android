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
    ],
    version = 5,
    exportSchema = false,
)
abstract class HypertrophyDatabase : RoomDatabase() {
    abstract fun workoutDao(): WorkoutDao
    abstract fun trainingDao(): TrainingDao
    abstract fun userDao(): UserDao
    abstract fun squadDao(): SquadDao
    abstract fun gamificationDao(): GamificationDao
}
