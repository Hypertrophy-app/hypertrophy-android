package app.hypertrophy

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.hypertrophy.auth.SessionStore
import app.hypertrophy.core.data.reminder.ReminderScheduler
import app.hypertrophy.core.data.sync.SyncScheduler
import com.clerk.api.Clerk
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class HypertrophyApplication : Application(), Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var syncScheduler: SyncScheduler

    @Inject
    lateinit var reminderScheduler: ReminderScheduler

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Clerk is the only identity source. SessionStore publishes the active
        // account id before the signed-in shell can be composed, and clears it
        // on sign-out, so no Hilt view model or worker reads a stale account.
        val publishableKey = BuildConfig.CLERK_PUBLISHABLE_KEY
        if (publishableKey.isNotBlank()) {
            Clerk.initialize(this, publishableKey = publishableKey)
            SessionStore.start()
        }
        syncScheduler.ensureScheduled()
        reminderScheduler.scheduleReconcile()
    }
}
