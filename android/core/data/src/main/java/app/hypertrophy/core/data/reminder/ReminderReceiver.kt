package app.hypertrophy.core.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Handles only locally produced alarms; there is no network payload here. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val epochDay = intent.getLongExtra(ReminderNotification.EXTRA_EPOCH_DAY, Long.MIN_VALUE)
        if (epochDay == Long.MIN_VALUE) return
        val alarm = ReminderAlarm(
            key = intent.getStringExtra(ReminderNotification.EXTRA_KEY).orEmpty(),
            scheduledId = "",
            epochDay = epochDay,
            title = intent.getStringExtra(ReminderNotification.EXTRA_TITLE).orEmpty(),
            triggerAtMillis = 0L,
        )
        if (alarm.key.isBlank()) return
        ReminderNotification.show(context, alarm)
    }
}
