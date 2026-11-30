package app.hypertrophy.core.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Room source of truth for squad challenges, goals, battles, and rankings. */
@Dao
interface GamificationDao {
    @Query("SELECT * FROM challenges WHERE squad_id = :squadId ORDER BY ends_at ASC")
    fun observeChallenges(squadId: String): Flow<List<ChallengeEntity>>

    @Query("SELECT * FROM challenge_progress WHERE challenge_id = :challengeId")
    fun observeChallengeProgress(challengeId: String): Flow<List<ChallengeProgressEntity>>

    @Query(
        "SELECT cp.* FROM challenge_progress cp " +
            "INNER JOIN challenges c ON c.id = cp.challenge_id " +
            "WHERE c.squad_id = :squadId",
    )
    fun observeChallengeProgressForSquad(squadId: String): Flow<List<ChallengeProgressEntity>>

    @Query("SELECT * FROM group_goals WHERE squad_id = :squadId ORDER BY ends_at ASC")
    fun observeGroupGoals(squadId: String): Flow<List<GroupGoalEntity>>

    @Query("SELECT * FROM group_goal_progress WHERE goal_id = :goalId LIMIT 1")
    fun observeGroupGoalProgress(goalId: String): Flow<GroupGoalProgressEntity?>

    @Query(
        "SELECT gp.* FROM group_goal_progress gp " +
            "INNER JOIN group_goals g ON g.id = gp.goal_id " +
            "WHERE g.squad_id = :squadId",
    )
    fun observeGroupGoalProgressForSquad(squadId: String): Flow<List<GroupGoalProgressEntity>>

    @Query("SELECT * FROM battles WHERE squad_id = :squadId ORDER BY ends_at ASC")
    fun observeBattles(squadId: String): Flow<List<BattleEntity>>

    @Query(
        "SELECT * FROM weekly_rankings WHERE squad_id = :squadId AND week_key = :weekKey " +
            "ORDER BY rank ASC",
    )
    fun observeWeeklyRankings(squadId: String, weekKey: String): Flow<List<WeeklyRankingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChallenge(challenge: ChallengeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChallengeProgress(rows: List<ChallengeProgressEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroupGoal(goal: GroupGoalEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroupGoalProgress(row: GroupGoalProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBattle(battle: BattleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRankings(rows: List<WeeklyRankingEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueOutbox(entry: SyncOutboxEntity)

    @Transaction
    suspend fun saveChallengeWithOutbox(challenge: ChallengeEntity, outbox: SyncOutboxEntity) {
        upsertChallenge(challenge)
        enqueueOutbox(outbox)
    }

    @Transaction
    suspend fun saveGroupGoalWithOutbox(goal: GroupGoalEntity, outbox: SyncOutboxEntity) {
        upsertGroupGoal(goal)
        enqueueOutbox(outbox)
    }

    @Transaction
    suspend fun saveBattleWithOutbox(battle: BattleEntity, outbox: SyncOutboxEntity) {
        upsertBattle(battle)
        enqueueOutbox(outbox)
    }

    @Query("DELETE FROM challenge_progress WHERE challenge_id IN (SELECT id FROM challenges WHERE squad_id = :squadId)")
    suspend fun clearChallengeProgressForSquad(squadId: String)

    @Query("DELETE FROM challenges WHERE squad_id = :squadId")
    suspend fun clearChallengesForSquad(squadId: String)

    @Query("DELETE FROM group_goal_progress WHERE goal_id IN (SELECT id FROM group_goals WHERE squad_id = :squadId)")
    suspend fun clearGoalProgressForSquad(squadId: String)

    @Query("DELETE FROM group_goals WHERE squad_id = :squadId")
    suspend fun clearGoalsForSquad(squadId: String)

    @Query("DELETE FROM battles WHERE squad_id = :squadId")
    suspend fun clearBattlesForSquad(squadId: String)

    @Query("DELETE FROM weekly_rankings WHERE squad_id = :squadId")
    suspend fun clearRankingsForSquad(squadId: String)

    @Transaction
    suspend fun refreshGamification(
        squadId: String,
        challenges: List<ChallengeEntity>,
        progress: List<ChallengeProgressEntity>,
        goals: List<GroupGoalEntity>,
        goalProgress: List<GroupGoalProgressEntity>,
        battles: List<BattleEntity>,
        rankings: List<WeeklyRankingEntity>,
    ) {
        // A refresh is a full snapshot. Clear dependent rows before their parents, then remove
        // stale parents so deleted challenges, goals, and battles cannot linger in the UI.
        clearChallengeProgressForSquad(squadId)
        clearChallengesForSquad(squadId)
        challenges.forEach { upsertChallenge(it) }
        if (progress.isNotEmpty()) upsertChallengeProgress(progress)

        clearGoalProgressForSquad(squadId)
        clearGoalsForSquad(squadId)
        goals.forEach { upsertGroupGoal(it) }
        goalProgress.forEach { upsertGroupGoalProgress(it) }

        clearBattlesForSquad(squadId)
        battles.forEach { upsertBattle(it) }

        clearRankingsForSquad(squadId)
        if (rankings.isNotEmpty()) upsertRankings(rankings)
    }
}
