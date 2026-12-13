package com.material.reminder.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure logic behind "Auto-delete completed reminders" (Settings → General). */
class AutoDeleteWindowTest {

    @Test
    fun `unknown or missing pref names fall back to off`() {
        assertEquals(AutoDeleteWindow.OFF, AutoDeleteWindow.fromName(null))
        assertEquals(AutoDeleteWindow.OFF, AutoDeleteWindow.fromName("TWO_DAYS"))
        assertEquals(AutoDeleteWindow.OFF, AutoDeleteWindow.fromName(""))
    }

    @Test
    fun `stored enum names round-trip`() {
        for (w in AutoDeleteWindow.entries) assertEquals(w, AutoDeleteWindow.fromName(w.name))
    }

    @Test
    fun `off never cuts anything off`() {
        assertEquals(Long.MIN_VALUE, AutoDeleteWindow.OFF.cutoffMs(System.currentTimeMillis()))
    }

    @Test
    fun `windows measure days back from now`() {
        val now = 1_750_000_000_000L
        val day = 86_400_000L
        assertEquals(now - 7 * day, AutoDeleteWindow.SEVEN_DAYS.cutoffMs(now))
        assertEquals(now - 30 * day, AutoDeleteWindow.THIRTY_DAYS.cutoffMs(now))
        // A row completed just inside the window is past the cutoff; just inside is not.
        val cutoff = AutoDeleteWindow.SEVEN_DAYS.cutoffMs(now)
        assertTrue(cutoff < now)
    }
}
