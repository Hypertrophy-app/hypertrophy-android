package app.hypertrophy.core.data.reminder

import app.hypertrophy.core.data.local.ReminderSettingsEntity
import app.hypertrophy.core.data.local.ScheduledWorkoutEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderScheduleTest {
    private val zone = ZoneId.of("UTC")
    private val todayDate = LocalDate.of(2026, 11, 30)
    private val today = todayDate.toEpochDay()
    private val now = todayDate.atStartOfDay(zone).plusHours(7L).toInstant().toEpochMilli()

    private fun entry(
        id: String,
        day: Long,
        title: String = "Workout",
        isRestDay: Boolean = false,
        isCompleted: Boolean = false,
    ) = ScheduledWorkoutEntity(
        id = id,
        userId = "user-1",
        templateId = null,
        title = title,
        scheduledDay = day,
        isRestDay = isRestDay,
        isCompleted = isCompleted,
        createdAt = 0L,
    )

    private fun settings(
        enabled: Boolean = true,
        leadMinutes: Int = 30,
        includeRestDays: Boolean = false,
    ) = ReminderSettingsEntity(
        userId = "user-1",
        enabled = enabled,
        leadMinutes = leadMinutes,
        reminderHour = 8,
        reminderMinute = 0,
        includeRestDays = includeRestDays,
        updatedAt = 0L,
    )

    @Test
    fun plansOnlyUpcomingNonRestNonCompletedSessions() {
        val schedule = listOf(
            entry("today", today, "Today"),
            entry("rest", today, "Rest", isRestDay = true),
            entry("done", today, "Done", isCompleted = true),
            entry("past", today - 1, "Past"),
            entry("tomorrow", today + 1, "Tomorrow"),
        )

        val alarms = ReminderSchedule.plan(schedule, settings(), now, zone)

        assertEquals(listOf("today", "tomorrow"), alarms.map { it.scheduledId })
        assertEquals(
            todayDate.atTime(7, 30).atZone(zone).toInstant().toEpochMilli(),
            alarms.first().triggerAtMillis,
        )
        assertEquals("Today", alarms.first().title)
        assertTrue(alarms.all { it.key.startsWith("reminder:") })
    }

    @Test
    fun includesRestDaysWhenRequested() {
        val schedule = listOf(entry("rest", today, "Recovery", isRestDay = true))

        val alarms = ReminderSchedule.plan(schedule, settings(includeRestDays = true), now, zone)

        assertEquals(listOf("rest"), alarms.map { it.scheduledId })
    }

    @Test
    fun disabledOrInvalidSettingsProduceNoAlarms() {
        val schedule = listOf(entry("today", today))

        assertTrue(ReminderSchedule.plan(schedule, settings(enabled = false), now, zone).isEmpty())
        assertTrue(ReminderSchedule.plan(schedule, settings(leadMinutes = -1), now, zone).isEmpty())
        assertTrue(ReminderSchedule.plan(schedule, null, now, zone).isEmpty())
    }

    @Test
    fun skipsAlarmsAtOrBeforeNow() {
        val schedule = listOf(entry("today", today))

        val alarms = ReminderSchedule.plan(
            schedule,
            settings(),
            Instant.ofEpochMilli(now).atZone(zone).plusHours(8L).toInstant().toEpochMilli(),
            zone,
        )

        assertTrue(alarms.isEmpty())
    }
}
