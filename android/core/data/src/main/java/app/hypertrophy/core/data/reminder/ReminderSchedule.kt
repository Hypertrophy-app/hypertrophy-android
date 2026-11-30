package app.hypertrophy.core.data.reminder

import app.hypertrophy.core.data.local.ReminderSettingsEntity
import app.hypertrophy.core.data.local.ScheduledWorkoutEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One locally computed alarm. Nothing here touches the network. */
data class ReminderAlarm(
    val key: String,
    val scheduledId: String,
    val epochDay: Long,
    val title: String,
    val triggerAtMillis: Long,
)

/**
 * Pure planner: upcoming Room schedule rows become deterministic local alarms.
 * A session has a calendar day, so the configured clock time is the anchor and
 * the lead time moves the notification earlier on the same day.
 */
object ReminderSchedule {
    fun plan(
        schedule: List<ScheduledWorkoutEntity>,
        settings: ReminderSettingsEntity?,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<ReminderAlarm> {
        if (settings == null || !settings.enabled || settings.leadMinutes < 0) return emptyList()
        val lead = settings.leadMinutes.coerceAtMost(24 * 60)
        val hour = settings.reminderHour.coerceIn(0, 23)
        val minute = settings.reminderMinute.coerceIn(0, 59)
        val now = Instant.ofEpochMilli(nowMillis)

        return schedule.asSequence()
            .filterNot { it.isCompleted }
            .filter { settings.includeRestDays || !it.isRestDay }
            .filter { it.scheduledDay >= now.atZone(zoneId).toLocalDate().toEpochDay() }
            .mapNotNull { entry ->
                val anchor = LocalDate.ofEpochDay(entry.scheduledDay)
                    .atTime(hour, minute)
                    .minusMinutes(lead.toLong())
                val trigger = anchor.atZone(zoneId).toInstant()
                if (!trigger.isAfter(now)) return@mapNotNull null
                ReminderAlarm(
                    key = "reminder:${entry.id}:${entry.scheduledDay}",
                    scheduledId = entry.id,
                    epochDay = entry.scheduledDay,
                    title = entry.title,
                    triggerAtMillis = trigger.toEpochMilli(),
                )
            }
            .sortedBy { it.triggerAtMillis }
            .toList()
    }
}
