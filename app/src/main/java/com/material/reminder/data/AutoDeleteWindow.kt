package com.material.reminder.data

/** Choices for the "Auto-delete completed reminders" setting (Settings → General). Stored in
 *  prefs by enum name — keep entry names stable (same rule as BarStyle). */
enum class AutoDeleteWindow(val label: String, val days: Int) {
    THIRTY_DAYS("30 days", 30),
    SEVEN_DAYS("7 days", 7),
    OFF("Off", 0),
    ;

    /** Epoch-milli before which a completed row's countdown ([Reminder.completedAt])
     *  has elapsed and the row is eligible for individual deletion. */
    fun cutoffMs(nowMs: Long): Long =
        if (days <= 0) Long.MIN_VALUE else nowMs - days * MILLIS_PER_DAY

    companion object {
        /** Key in the shared "settings" prefs. */
        const val PREF_KEY = "auto_delete"
        private const val MILLIS_PER_DAY = 86_400_000L

        /** Parsed from prefs; unknown or missing values fall back to [OFF]. Declaration
         *  order is only the Settings dialog order (30 days, 7 days, Off). */
        fun fromName(name: String?): AutoDeleteWindow =
            entries.firstOrNull { it.name == name } ?: OFF
    }
}
