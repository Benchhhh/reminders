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
     * mask, an out-of-range repeat anchor, or a series whose next beat falls
     * past [Reminder.endsAt]). The endsAt clamp lives HERE so every consumer —
     * save, restore, snooze, fire, reschedule — gets the guard, not just the
     * repository's nextOccurrence path.
     */
    fun compute(reminder: Reminder, now: ZonedDateTime): Long? {
        reminder.snoozedUntil?.let {
            if (it > now.toInstant().toEpochMilli()) {
                return endsGuard(reminder, it)
            }
        }

        val zone = ZoneId.of(reminder.zoneId)
        val t = now.withZoneSameInstant(zone)
        val wall = wallClock(reminder)
        val time = wall.toLocalTime()

        // Every series starts no earlier than its picked date: a monthly-on-the-15th
        // saved with a 2027 start must not fire in Dec 2026, and a Wed/Thu/Fri plan
        // picked on a Thursday opens on that Thursday, not the Wednesday before it.
        val floorDate = maxOf(wall.toLocalDate(), t.toLocalDate())
        val result = nextFor(reminder, t, time, zone, floorDate)
            ?: reminder.repeat.let { r ->
                // Only a repeating row reaches nextFor with a null result for
                // "broken anchor" — one-shots keep the past-due contract below.
                if (r == RepeatPreset.NONE) {
                    wall.atZone(zone).takeIf { it.isAfter(t) }?.toInstant()?.toEpochMilli()
                } else null
            }
        return endsGuard(reminder, result)
    }

    /** Null when [instant] is past the series end; otherwise passes it through. */
    private fun endsGuard(r: Reminder, instant: Long?): Long? =
        if (instant != null && r.endsAt != null && instant > r.endsAt) null else instant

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
     * One shared pattern matcher for [compute] and [after]. [floorDate] is the
     * earliest date a series may open on (its picked start date, clamped to
     * today). Any broken repeat parameter (empty custom mask, WEEKLY anchor
     * outside 1..7, MONTHLY anchor 0, malformed YEARLY month-day anchor) returns
     * null instead of scanning forever.
     */
    private fun nextFor(
        r: Reminder,
        t: ZonedDateTime,
        time: LocalTime,
        zone: ZoneId,
        floorDate: LocalDate,
    ): Long? = when (r.repeat) {
        RepeatPreset.NONE -> null
        RepeatPreset.DAILY -> scan(floorDate, time, zone, t) { true }
        RepeatPreset.WEEKDAYS -> scan(floorDate, time, zone, t) { it.dayOfWeek.value <= 5 }
        RepeatPreset.WEEKENDS -> scan(floorDate, time, zone, t) { it.dayOfWeek.value >= 6 }
        RepeatPreset.WEEKLY ->
            if (r.repeatAnchor < 1 || r.repeatAnchor > 7) null
            else scan(floorDate, time, zone, t) { it.dayOfWeek.value == r.repeatAnchor }
        RepeatPreset.MONTHLY ->
            if (r.repeatAnchor < 1) null
            else nextMonthly(floorDate, time, zone, t, r.repeatAnchor)
        RepeatPreset.YEARLY ->
            if (yearMonth(r.repeatAnchor) !in 1..12 || yearDay(r.repeatAnchor) !in 1..31) null
            else nextYearly(floorDate, time, zone, t, r.repeatAnchor)
        RepeatPreset.CUSTOM ->
            if (r.repeatAnchor and 0x7F == 0) null
            else scan(floorDate, time, zone, t) {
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

    /** YEARLY anchor packs a month-day: month*100+day, so 1218 = Dec 18, 229 = Feb 29. */
    fun yearMonth(anchor: Int): Int = anchor / 100

    fun yearDay(anchor: Int): Int = anchor % 100

    /**
     * Month-day anchor clamps like [nextMonthly]: a "Feb 29" reminder fires on
     * the 28th in common years, on the 29th when one exists.
     */
    private fun nextYearly(
        firstDate: LocalDate,
        time: LocalTime,
        zone: ZoneId,
        t: ZonedDateTime,
        anchor: Int,
    ): Long? {
        val month = yearMonth(anchor)
        val day = yearDay(anchor)
        var year = firstDate.year
        val horizonYear = firstDate.plusDays(370).year
        while (year <= horizonYear) {
            val anchorMonth = LocalDate.of(year, month, 1)
            val zdt = ZonedDateTime.of(
                anchorMonth.withDayOfMonth(day.coerceIn(1, anchorMonth.lengthOfMonth())),
                time,
                zone,
            )
            if (zdt.isAfter(t)) return zdt.toInstant().toEpochMilli()
            year++
        }
        return null
    }
}
