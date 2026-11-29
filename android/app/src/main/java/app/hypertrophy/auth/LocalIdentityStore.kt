package app.hypertrophy.auth

import android.content.Context
import java.util.UUID

/**
 * Stable local user identity for an installation.
 *
 * Planner data must work with no account and no network, so local rows are
 * never keyed by the signed-in Clerk id. The backend derives the account from
 * the bearer token at sync time; this id only partitions on-device Room data.
 */
object LocalIdentityStore {
    private const val PREFS_NAME = "hypertrophy_local_identity"
    private const val KEY_USER_ID = "local_user_id"

    @Volatile
    private var cachedUserId: String? = null

    /** Returns the persisted id, creating it on first launch. */
    fun getOrCreate(context: Context): String {
        cachedUserId?.let { return it }
        val preferences = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = preferences.getString(KEY_USER_ID, null)
        val id = if (existing.isNullOrBlank()) {
            UUID.randomUUID().toString().also { generated ->
                preferences.edit().putString(KEY_USER_ID, generated).commit()
            }
        } else {
            existing
        }
        cachedUserId = id
        return id
    }
}
