package com.bence.remindme.domain

import com.bence.remindme.data.Reminder
import com.bence.remindme.data.RepeatPreset
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * Pure recurrence math: projects a reminder's wall-clock plan onto the next alarm instant.
 * Kept free of Android types so it is directly unit-testable.
 */
object NextTrigger {

    /** The wall-clock time the user entered, independent of any zone. */
    fun wallClock(reminder: Reminder): LocalDateTime =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(reminder.localTime), ZoneOffset.UTC)

    /**
     * Next alarm instant (epoch-milli) for [reminder] as seen from [now],
     * or null when nothing will ever fire again (overdue one-shot).
     */
    fun compute(reminder: Reminder, now: ZonedDateTime): Long? {
        reminder.snoozedUntil?.let { if (it > now.toInstant().toEpochMilli()) return it }

        val zone = ZoneId.of(reminder.zoneId)
        val t = now.withZoneSameInstant(zone)
        val time = wallClock(reminder).toLocalTime()

        return when (reminder.repeat) {
            RepeatPreset.NONE ->
                wallClock(reminder).atZone(zone)
                    .takeIf { it.isAfter(t) }
                    ?.toInstant()?.toEpochMilli()

            RepeatPreset.DAILY ->
                nextMatching(t.toLocalDate(), time, zone, t) { true }

            RepeatPreset.WEEKDAYS ->
                nextMatching(t.toLocalDate(), time, zone, t) { it.dayOfWeek.value <= 5 }

            RepeatPreset.WEEKLY ->
                nextMatching(t.toLocalDate(), time, zone, t) {
                    it.dayOfWeek.value == reminder.repeatAnchor
                }

            RepeatPreset.MONTHLY ->
                nextMonthly(t.toLocalDate(), time, zone, t, reminder.repeatAnchor)
        }
    }

    private fun nextMatching(
        firstDate: LocalDate,
        time: LocalTime,
        zone: ZoneId,
        t: ZonedDateTime,
        matches: (LocalDate) -> Boolean,
    ): Long {
        var date = firstDate
        while (true) {
            if (matches(date)) {
                val zdt = ZonedDateTime.of(date, time, zone)
                if (zdt.isAfter(t)) return zdt.toInstant().toEpochMilli()
            }
            date = date.plusDays(1)
        }
    }

    /** Day-of-month anchor is clamped: a "31st" reminder fires on the 28th of February. */
    private fun nextMonthly(
        firstDate: LocalDate,
        time: LocalTime,
        zone: ZoneId,
        t: ZonedDateTime,
        anchor: Int,
    ): Long {
        var month = firstDate.withDayOfMonth(1)
        while (true) {
            val day = anchor.coerceAtMost(month.lengthOfMonth())
            val zdt = ZonedDateTime.of(month.withDayOfMonth(day), time, zone)
            if (zdt.isAfter(t)) return zdt.toInstant().toEpochMilli()
            month = month.plusMonths(1)
        }
    }
}
