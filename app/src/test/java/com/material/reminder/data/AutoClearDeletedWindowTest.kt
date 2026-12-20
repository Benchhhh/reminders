package com.material.reminder.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure logic behind "Auto-clear deleted reminders" (Settings → General). */
class AutoClearDeletedWindowTest {

    @Test
    fun `unknown or missing pref names fall back to off`() {
        assertEquals(AutoClearDeletedWindow.OFF, AutoClearDeletedWindow.fromName(null))
        assertEquals(AutoClearDeletedWindow.OFF, AutoClearDeletedWindow.fromName("TWO_DAYS"))
        assertEquals(AutoClearDeletedWindow.OFF, AutoClearDeletedWindow.fromName(""))
    }

    @Test
    fun `stored enum names round-trip`() {
        for (w in AutoClearDeletedWindow.entries) assertEquals(w, AutoClearDeletedWindow.fromName(w.name))
    }

    @Test
    fun `off never cuts anything off`() {
        assertEquals(Long.MIN_VALUE, AutoClearDeletedWindow.OFF.cutoffMs(System.currentTimeMillis()))
    }

    @Test
    fun `windows measure days back from now`() {
        val now = 1_750_000_000_000L
        val day = 86_400_000L
        assertEquals(now - day, AutoClearDeletedWindow.ONE_DAY.cutoffMs(now))
        assertEquals(now - 3 * day, AutoClearDeletedWindow.THREE_DAYS.cutoffMs(now))
        assertEquals(now - 7 * day, AutoClearDeletedWindow.SEVEN_DAYS.cutoffMs(now))
    }
}
