package app.hypertrophy.feature.coach.recap

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tiny offline store for the previous session per exercise. The recap compares
 * against this snapshot, so the feature never needs a network round trip to
 * produce a meaningful post-workout summary.
 */
@Singleton
class SessionHistoryStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("coach_history", Context.MODE_PRIVATE)

    fun previous(userId: String, sessionId: String): SessionMetrics? {
        val raw = prefs.getString(key(userId, sessionId), null)
        return SessionHistoryCodec.decode(raw)
    }

    fun save(userId: String, sessionId: String, metrics: SessionMetrics) {
        prefs.edit()
            .putString(key(userId, sessionId), SessionHistoryCodec.encode(metrics))
            .apply()
    }

    private fun key(userId: String, sessionId: String): String = "$userId|$sessionId"
}
