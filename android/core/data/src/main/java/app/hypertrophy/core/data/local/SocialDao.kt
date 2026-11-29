package app.hypertrophy.core.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Offline-first social cache. Socket frames and REST snapshots write here;
 * every squad surface observes these flows and never reads the network.
 */
@Dao
interface SocialDao {
    @Query(
        """
        SELECT * FROM squad_messages
        WHERE squad_id = :squadId
        ORDER BY created_at ASC
        LIMIT 200
        """,
    )
    fun observeMessages(squadId: String): Flow<List<SquadMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(messages: List<SquadMessageEntity>)

    @Query("DELETE FROM squad_messages WHERE squad_id = :squadId")
    suspend fun clearMessages(squadId: String)

    @Query(
        """
        SELECT * FROM squad_presence
        WHERE squad_id = :squadId
        ORDER BY updated_at DESC
        """,
    )
    fun observePresence(squadId: String): Flow<List<SquadPresenceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPresence(presence: List<SquadPresenceEntity>)

    @Query("DELETE FROM squad_presence WHERE squad_id = :squadId")
    suspend fun clearPresence(squadId: String)

    @Query(
        """
        SELECT * FROM squad_activities
        WHERE squad_id = :squadId
        ORDER BY created_at DESC
        LIMIT :limit
        """,
    )
    fun observeActivities(squadId: String, limit: Int = 50): Flow<List<SquadActivityEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM squad_activities
        WHERE squad_id = :squadId AND is_read = 0
        """,
    )
    fun observeUnreadCount(squadId: String): Flow<Int>

    @Query("SELECT id FROM squad_activities WHERE id IN (:ids)")
    suspend fun existingActivityIds(ids: List<String>): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertActivities(activities: List<SquadActivityEntity>)

    @Query("UPDATE squad_activities SET is_read = 1 WHERE squad_id = :squadId")
    suspend fun markAllActivitiesRead(squadId: String)

    @Query("UPDATE squad_activities SET is_read = 1 WHERE id = :id")
    suspend fun markActivityRead(id: String)

    @Query(
        """
        SELECT * FROM workout_invitations
        WHERE squad_id = :squadId
          AND (to_user_id = :userId OR from_user_id = :userId)
        ORDER BY created_at DESC
        LIMIT 50
        """,
    )
    fun observeInvitations(squadId: String, userId: String): Flow<List<WorkoutInvitationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInvitations(invitations: List<WorkoutInvitationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueOutbox(entry: SyncOutboxEntity)

    @Transaction
    suspend fun saveInvitationWithOutbox(
        invitation: WorkoutInvitationEntity,
        outbox: SyncOutboxEntity,
    ) {
        upsertInvitations(listOf(invitation))
        enqueueOutbox(outbox)
    }

    @Query(
        """
        UPDATE workout_invitations
        SET status = :status, responded_at = :respondedAt
        WHERE id = :id
        """,
    )
    suspend fun updateInvitationStatus(id: String, status: String, respondedAt: Long)

    @Transaction
    suspend fun respondInvitationWithOutbox(
        id: String,
        status: String,
        respondedAt: Long,
        outbox: SyncOutboxEntity,
    ) {
        updateInvitationStatus(id, status, respondedAt)
        enqueueOutbox(outbox)
    }

    @Query("SELECT * FROM workout_invitations WHERE id = :id LIMIT 1")
    suspend fun findInvitation(id: String): WorkoutInvitationEntity?

    @Query("SELECT * FROM host_sessions WHERE squad_id = :squadId LIMIT 1")
    fun observeHostSession(squadId: String): Flow<HostSessionEntity?>

    @Query("SELECT * FROM host_sessions WHERE squad_id = :squadId LIMIT 1")
    suspend fun findHostSession(squadId: String): HostSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHostSession(session: HostSessionEntity)

    @Query("DELETE FROM host_sessions WHERE squad_id = :squadId")
    suspend fun clearHostSession(squadId: String)
}
