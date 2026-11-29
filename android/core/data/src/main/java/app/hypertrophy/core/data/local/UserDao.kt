package app.hypertrophy.core.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Offline-first profile source. The UI observes Room; successful profile syncs
 * write through [upsertUser] and never expose the network directly.
 */
@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    fun observeUser(userId: String): Flow<UserEntity?>

    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    suspend fun findUser(userId: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUser(user: UserEntity)

    @Query(
        """
        UPDATE users
        SET privacy_stealth_mode = :enabled, updated_at = :updatedAt
        WHERE id = :userId
        """,
    )
    suspend fun updatePrivacyStealthMode(userId: String, enabled: Boolean, updatedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueOutbox(entry: SyncOutboxEntity)

    @Transaction
    suspend fun savePrivacyWithOutbox(
        userId: String,
        enabled: Boolean,
        outboxEntry: SyncOutboxEntity,
        updatedAt: Long,
    ) {
        updatePrivacyStealthMode(userId, enabled, updatedAt)
        enqueueOutbox(outboxEntry)
    }
}
