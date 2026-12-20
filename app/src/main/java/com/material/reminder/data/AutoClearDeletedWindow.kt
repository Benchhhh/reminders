package com.material.reminder.data

/** Choices for the "Auto-clear deleted reminders" setting (Settings → General). Stored in
 *  prefs by enum name — keep entry names stable (same rule as [AutoDeleteWindow]). The
 *  countdown runs from the row's [Reminder.deletedAt] stamp: the day it landed in Deleted. */
enum class AutoClearDeletedWindow(val label: String, val days: Int) {
    ONE_DAY("1 day", 1),
    THREE_DAYS("3 days", 3),
    SEVEN_DAYS("7 days", 7),
    OFF("Off", 0),
    ;

    /** Epoch-milli before which a tombstone's [Reminder.deletedAt] has elapsed and the
     *  row is eligible for hard removal from the Deleted list. */
    fun cutoffMs(nowMs: Long): Long =
        if (days <= 0) Long.MIN_VALUE else nowMs - days * MILLIS_PER_DAY

    companion object {
        /** Key in the shared "settings" prefs. */
        const val PREF_KEY = "auto_purge_deleted"
        private const val MILLIS_PER_DAY = 86_400_000L

        /** Parsed from prefs; unknown or missing values fall back to [OFF]. Declaration
         *  order is only the Settings dialog order (1 day, 3 days, 7 days, Off). */
        fun fromName(name: String?): AutoClearDeletedWindow =
            entries.firstOrNull { it.name == name } ?: OFF
    }
}
