package app.hypertrophy.core.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.WorkManager

/**
 * Alarms are not durable across a reboot. The receiver only enqueues a local
 * reconcile worker; the worker rebuilds alarms from Room on the next run.
 */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .enqueue(ReminderScheduler.reconcileRequest())
        }
    }
}
