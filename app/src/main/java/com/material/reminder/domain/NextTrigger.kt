package com.material.reminder.domain

import com.material.reminder.data.Reminder
import com.material.reminder.data.RepeatPreset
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
     * or null when nothing will ever fire again (overdue one-shot, empty custom
     * mask, or an out-of-range repeat anchor). Note: [Reminder.endsAt] is NOT
     * consulted here — series ending is enforced by RemindMeRepository, which
     * disarms rows whose trigger falls past the end date.
     */
    fun compute(reminder: Reminder, now: ZonedDateTime): Long? {
        reminder.snoozedUntil?.let { if (it > now.toInstant().toEpochMilli()) return it }

        val zone = ZoneId.of(reminder.zoneId)
        val t = now.withZoneSameInstant(zone)
        val wall = wallClock(reminder)
        val time = wall.toLocalTime()

        // CUSTOM series start no earlier than their picked date: a Wed/Thu/Fri plan
        // picked on a Thursday opens on that Thursday, not the Wednesday before it.
        val customFloor = maxOf(wall.toLocalDate(), t.toLocalDate())
        return nextFor(reminder, t, time, zone, customFloor)
            ?: reminder.repeat.let { r ->
                // Only a repeating row reaches nextFor with a null result for
                // "broken anchor" — one-shots keep the past-due contract below.
                if (r == RepeatPreset.NONE) {
                    wall.atZone(zone).takeIf { it.isAfter(t) }?.toInstant()?.toEpochMilli()
                } else null
            }
    }

    /**
     * Chain arithmetic: the next occurrence of [reminder]'s pattern strictly after the
     * instant [baseAt] (epoch-milli) — each instance's date derives from the previous
     * instance rather than from the wall clock, so late check-offs never skip beats.
     * Null for non-repeating reminders (single items have no "next") and for broken
     * repeat parameters.
     */
    fun after(reminder: Reminder, baseAt: Long): Long? {
        val zone = ZoneId.of(reminder.zoneId)
        val t = Instant.ofEpochMilli(baseAt).atZone(zone)
        val time = wallClock(reminder).toLocalTime()
        return nextFor(reminder, t, time, zone, t.toLocalDate())
    }

    /**
     * One shared pattern matcher for [compute] and [after]. [customFloor] is the
     * earliest date a CUSTOM series may open on. Any broken repeat parameter
     * (empty custom mask, WEEKLY anchor outside 1..7, MONTHLY anchor 0) returns
     * null instead of scanning forever.
     */
    private fun nextFor(
        r: Reminder,
        t: ZonedDateTime,
        time: LocalTime,
        zone: ZoneId,
        customFloor: LocalDate,
    ): Long? = when (r.repeat) {
        RepeatPreset.NONE -> null
        RepeatPreset.DAILY -> scan(t.toLocalDate(), time, zone, t) { true }
        RepeatPreset.WEEKDAYS -> scan(t.toLocalDate(), time, zone, t) { it.dayOfWeek.value <= 5 }
        RepeatPreset.WEEKENDS -> scan(t.toLocalDate(), time, zone, t) { it.dayOfWeek.value >= 6 }
        RepeatPreset.WEEKLY ->
            if (r.repeatAnchor < 1 || r.repeatAnchor > 7) null
            else scan(t.toLocalDate(), time, zone, t) { it.dayOfWeek.value == r.repeatAnchor }
        RepeatPreset.MONTHLY ->
            if (r.repeatAnchor < 1) null
            else nextMonthly(t.toLocalDate(), time, zone, t, r.repeatAnchor)
        RepeatPreset.CUSTOM ->
            if (r.repeatAnchor and 0x7F == 0) null
            else scan(customFloor, time, zone, t) {
                r.repeatAnchor and (1 shl (it.dayOfWeek.value - 1)) != 0
            }
    }

    /**
     * First instant on/after [firstDate] at [time] that matches [matches] and lies
     * strictly after [t]. Bounded: every valid weekly-ish pattern matches within a
     * week of the floor, so anything that gets outlived is a broken parameter and
     * returns null rather than spinning forever.
     */
    private fun scan(
        firstDate: LocalDate,
        time: LocalTime,
        zone: ZoneId,
        t: ZonedDateTime,
        matches: (LocalDate) -> Boolean,
    ): Long? {
        var date = firstDate
        val horizon = firstDate.plusDays(370)
        while (date <= horizon) {
            if (matches(date)) {
                val zdt = ZonedDateTime.of(date, time, zone)
                if (zdt.isAfter(t)) return zdt.toInstant().toEpochMilli()
            }
            date = date.plusDays(1)
        }
        return null
    }

    /** Day-of-month anchor is clamped: a "31st" reminder fires on the 28th of February. */
    private fun nextMonthly(
        firstDate: LocalDate,
        time: LocalTime,
        zone: ZoneId,
        t: ZonedDateTime,
        anchor: Int,
    ): Long? {
        var month = firstDate.withDayOfMonth(1)
        val horizon = firstDate.plusDays(370)
        while (month <= horizon) {
            val day = anchor.coerceIn(1, month.lengthOfMonth())
            val zdt = ZonedDateTime.of(month.withDayOfMonth(day), time, zone)
            if (zdt.isAfter(t)) return zdt.toInstant().toEpochMilli()
            month = month.plusMonths(1)
        }
        return null
    }
}
