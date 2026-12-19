package com.material.reminder.domain

import com.material.reminder.data.Reminder
import com.material.reminder.data.RepeatPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Pure recurrence math — no Android deps, so this runs on the JVM. */
class NextTriggerTest {

    private val zone = ZoneId.of("Europe/Budapest")

    private fun reminder(
        wall: LocalDateTime,
        repeat: RepeatPreset,
        anchor: Int = 1,
        snoozedUntil: Long? = null,
    ) = Reminder(
        id = 1,
        title = "t",
        listId = 1,
        localTime = wall.toInstant(ZoneOffset.UTC).toEpochMilli(),
        zoneId = zone.id,
        repeat = repeat,
        repeatAnchor = anchor,
        snoozedUntil = snoozedUntil,
    )

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int): ZonedDateTime =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone)

    private fun instant(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        at(y, mo, d, h, mi).toInstant().toEpochMilli()

    private fun localOf(epochMilli: Long?) = Instant.ofEpochMilli(epochMilli!!).atZone(zone)

    @Test
    fun oneTimeFutureFiresAtPlannedInstant() {
        val r = reminder(LocalDateTime.of(2026, 11, 7, 9, 0), RepeatPreset.NONE)
        assertEquals(instant(2026, 11, 7, 9, 0), NextTrigger.compute(r, at(2026, 11, 6, 20, 0)))
    }

    @Test
    fun oneTimeOverdueNeverFiresAgain() {
        val r = reminder(LocalDateTime.of(2026, 11, 6, 8, 0), RepeatPreset.NONE)
        assertNull(NextTrigger.compute(r, at(2026, 11, 6, 20, 0)))
    }

    @Test
    fun dailyAfterTodayTimeRollsToTomorrow() {
        val r = reminder(LocalDateTime.of(2025, 1, 1, 9, 0), RepeatPreset.DAILY)
        assertEquals(instant(2026, 11, 7, 9, 0), NextTrigger.compute(r, at(2026, 11, 6, 20, 0)))
    }

    @Test
    fun dailyBeforeTodayTimeIsToday() {
        val r = reminder(LocalDateTime.of(2025, 1, 1, 9, 0), RepeatPreset.DAILY)
        assertEquals(instant(2026, 11, 6, 9, 0), NextTrigger.compute(r, at(2026, 11, 6, 8, 0)))
    }

    @Test
    fun weekdaysFromFridayEveningSkipWeekend() {
        // Fri 2026-11-06 evening -> Mon 2026-11-09 morning.
        val r = reminder(LocalDateTime.of(2025, 1, 1, 9, 0), RepeatPreset.WEEKDAYS)
        assertEquals(instant(2026, 11, 9, 9, 0), NextTrigger.compute(r, at(2026, 11, 6, 20, 0)))
    }

    @Test
    fun weeklyUsesAnchorWeekday() {
        val r = reminder(LocalDateTime.of(2025, 1, 1, 9, 0), RepeatPreset.WEEKLY, anchor = DayOfWeek.SUNDAY.value)
        assertEquals(instant(2026, 11, 8, 9, 0), NextTrigger.compute(r, at(2026, 11, 6, 20, 0)))
    }

    @Test
    fun monthlyAnchor31ClampsToShortMonths() {
        val r = reminder(LocalDateTime.of(2025, 1, 1, 9, 0), RepeatPreset.MONTHLY, anchor = 31)
        assertEquals(instant(2026, 2, 28, 9, 0), NextTrigger.compute(r, at(2026, 2, 10, 12, 0)))
    }

    @Test
    fun weekendsFromFridayEveningLandOnSaturday() {
        // Fri 2026-11-06 evening -> Sat 2026-11-07 morning -> Sun 2026-11-08 morning.
        val r = reminder(LocalDateTime.of(2025, 1, 1, 9, 0), RepeatPreset.WEEKENDS)
        val sat = NextTrigger.compute(r, at(2026, 11, 6, 20, 0))
        assertEquals(instant(2026, 11, 7, 9, 0), sat)
        assertEquals(instant(2026, 11, 8, 9, 0), NextTrigger.after(r, sat!!))
    }

    // CUSTOM mask: bit0=Mon..bit6=Sun; Wed|Thu|Fri = 0b0011100 = 28.
    private val wedThuFri = (1 shl 2) or (1 shl 3) or (1 shl 4)

    @Test
    fun customOpensOnStartDateWhenItMatchesTheMask() {
        // Thu 2026-12-10 start with a Wed/Thu/Fri mask opens mid-week ON the start
        // date — the Wednesday before it must not fire.
        val r = reminder(LocalDateTime.of(2026, 12, 10, 9, 0), RepeatPreset.CUSTOM, anchor = wedThuFri)
        assertEquals(instant(2026, 12, 10, 9, 0), NextTrigger.compute(r, at(2026, 12, 10, 8, 0)))
        assertEquals(instant(2026, 12, 11, 9, 0), NextTrigger.compute(r, at(2026, 12, 10, 9, 30)))
    }

    @Test
    fun customNeverFiresBeforeItsStartDate() {
        // Start Mon Dec 7, mask Wed/Thu/Fri: the first occurrence is Dec 9, not Dec 2.
        val r = reminder(LocalDateTime.of(2026, 12, 7, 9, 0), RepeatPreset.CUSTOM, anchor = wedThuFri)
        assertEquals(instant(2026, 12, 9, 9, 0), NextTrigger.compute(r, at(2026, 11, 30, 8, 0)))
    }

    @Test
    fun customChainContinuesToNextMaskDay() {
        val r = reminder(LocalDateTime.of(2026, 12, 10, 9, 0), RepeatPreset.CUSTOM, anchor = wedThuFri)
        val fired = instant(2026, 12, 10, 9, 0)
        assertEquals(instant(2026, 12, 11, 9, 0), NextTrigger.after(r, fired))
    }

    @Test
    fun customWithEmptyMaskNeverFires() {
        val r = reminder(LocalDateTime.of(2026, 12, 10, 9, 0), RepeatPreset.CUSTOM, anchor = 0)
        assertNull(NextTrigger.compute(r, at(2026, 12, 1, 8, 0)))
        assertNull(NextTrigger.after(r, instant(2026, 12, 10, 9, 0)))
    }

    @Test
    fun futureSnoozeBeatsRecurrence() {
        val now = at(2026, 11, 6, 20, 0)
        val snooze = now.plusMinutes(10).toInstant().toEpochMilli()
        val r = reminder(LocalDateTime.of(2025, 1, 1, 9, 0), RepeatPreset.DAILY, snoozedUntil = snooze)
        assertEquals(snooze, NextTrigger.compute(r, now))
    }

    @Test
    fun weeklyKeepsWallClockAcrossDstChange() {
        // Budapest DST ends Sun 2026-10-25. A Thursday 01:30 reminder stays 01:30 local
        // on both sides of the switch.
        val r = reminder(LocalDateTime.of(2025, 1, 1, 1, 30), RepeatPreset.WEEKLY, anchor = DayOfWeek.THURSDAY.value)

        val before = localOf(NextTrigger.compute(r, at(2026, 10, 21, 12, 0))) // -> Thu Oct 22, CEST
        assertEquals(1, before.hour)
        assertEquals(30, before.minute)
        assertEquals(ZoneOffset.ofHours(2), before.offset)

        val after = localOf(NextTrigger.compute(r, at(2026, 10, 26, 12, 0))) // -> Thu Oct 29, CET
        assertEquals(1, after.hour)
        assertEquals(30, after.minute)
        assertEquals(ZoneOffset.ofHours(1), after.offset)
    }

    @Test
    fun dailyOnGapDaySlidesPastTheGapOnTheSameDay() {
        // Budapest spring-forward Sun 2026-03-29: 02:00 jumps to 03:00, so 02:30 does
        // not exist that night. LocalDateTime.atZone shifts a gap time forward by the
        // gap length, so the daily 02:30 fires at 03:30 the SAME day — it must not
        // skip the day, and must not silently land an hour early/late on other days.
        val r = reminder(LocalDateTime.of(2025, 1, 1, 2, 30), RepeatPreset.DAILY)
        val next = localOf(NextTrigger.compute(r, at(2026, 3, 29, 1, 0)))
        assertEquals(29, next.dayOfMonth)
        assertEquals(3, next.hour)
        assertEquals(30, next.minute)
        assertEquals(ZoneOffset.ofHours(2), next.offset)
    }

    @Test
    fun dailyOnFoldDayTakesTheFirstOccurrence() {
        // Budapest fall-back Sun 2026-10-25: 03:00 CEST rolls back to 02:00 CET, so
        // 02:30 happens twice. atZone keeps the earlier (CEST) occurrence, matching
        // the reminder's original CEST-side schedule.
        val r = reminder(LocalDateTime.of(2025, 1, 1, 2, 30), RepeatPreset.DAILY)
        val next = localOf(NextTrigger.compute(r, at(2026, 10, 25, 1, 0)))
        assertEquals(25, next.dayOfMonth)
        assertEquals(2, next.hour)
        assertEquals(30, next.minute)
        assertEquals(ZoneOffset.ofHours(2), next.offset)
    }

    /** "Scheduled" preview pattern: compute twice — the second pass takes the first
     *  occurrence as the reference "now", yielding the occurrence after it. */
    @Test
    fun dailyPreviewIsTheOccurrenceAfterTheNextOne() {
        val r = reminder(LocalDateTime.of(2025, 1, 1, 9, 0), RepeatPreset.DAILY)
        val next = NextTrigger.compute(r, at(2026, 11, 6, 20, 0))!!
        val preview = NextTrigger.compute(r, Instant.ofEpochMilli(next).atZone(zone))
        assertEquals(instant(2026, 11, 8, 9, 0), preview)
    }

    @Test
    fun oneTimeRepeatingNoneYieldsNoPreview() {
        val r = reminder(LocalDateTime.of(2026, 11, 7, 9, 0), RepeatPreset.NONE)
        val next = NextTrigger.compute(r, at(2026, 11, 6, 20, 0))!!
        assertNull(NextTrigger.compute(r, Instant.ofEpochMilli(next).atZone(zone)))
    }

    @Test
    fun yearlyFiresOnItsMonthDayAnniversary() {
        // anchor 1218 = Dec 18 (month*100 + day).
        val r = reminder(LocalDateTime.of(2026, 1, 1, 8, 0), RepeatPreset.YEARLY, anchor = 1218)
        assertEquals(instant(2026, 12, 18, 8, 0), NextTrigger.compute(r, at(2026, 11, 6, 20, 0)))
        // Past this year's anniversary it rolls to next year's.
        assertEquals(instant(2027, 12, 18, 8, 0), NextTrigger.compute(r, at(2026, 12, 20, 0, 0)))
    }

    @Test
    fun yearlyFeb29ClampsToFeb28InCommonYears() {
        // anchor 229 = Feb 29: the 28th in common years, the 29th when one exists.
        val r = reminder(LocalDateTime.of(2024, 3, 1, 6, 0), RepeatPreset.YEARLY, anchor = 229)
        assertEquals(instant(2027, 2, 28, 6, 0), NextTrigger.compute(r, at(2026, 11, 6, 20, 0)))
        assertEquals(instant(2028, 2, 29, 6, 0), NextTrigger.compute(r, at(2027, 3, 1, 0, 0)))
    }

    @Test
    fun yearlyBrokenAnchorNeverFires() {
        // 1300 would be month 13 — rejected rather than scanning forever.
        val r = reminder(LocalDateTime.of(2026, 1, 1, 9, 0), RepeatPreset.YEARLY, anchor = 1300)
        assertNull(NextTrigger.compute(r, at(2026, 11, 6, 20, 0)))
    }
}
