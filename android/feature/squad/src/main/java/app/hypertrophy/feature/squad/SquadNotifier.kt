package app.hypertrophy.feature.squad

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local-only activity notifications. There is no push service: the app posts a
 * notification when a new teammate activity row is observed in Room.
 */
@Singleton
class SquadNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.squad_notification_channel),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.squad_notification_channel_description)
                },
            )
        }
    }

    fun notify(activity: SquadActivityUi) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return
        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val icon = context.applicationInfo.icon.takeIf { it != 0 }
            ?: android.R.drawable.ic_dialog_info
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(icon)
            .setContentTitle(
                activity.title.ifBlank {
                    context.getString(R.string.squad_notification_fallback_title)
                },
            )
            .setContentText(activity.body)
            .setStyle(Notification.BigTextStyle().bigText(activity.body))
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        manager?.notify(activity.id.hashCode(), notification)
    }

    private companion object {
        const val CHANNEL_ID = "squad_activity"
    }
}
