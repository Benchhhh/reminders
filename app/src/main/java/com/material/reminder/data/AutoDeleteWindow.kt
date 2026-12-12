package com.material.reminder.data

/** Choices for the "Auto delete completed" setting (Settings → General). Stored in
 *  prefs by enum name — keep entry names stable (same rule as BarStyle). */
enum class AutoDeleteWindow(val label: String, val days: Int) {
    OFF("Off", 0),
    SEVEN_DAYS("7 days", 7),
    THIRTY_DAYS("30 days", 30),
    ;

    /** Epoch-milli before which a completed row's countdown ([Reminder.completedAt])
     *  has elapsed and the row is eligible for individual deletion. */
    fun cutoffMs(nowMs: Long): Long =
        if (days <= 0) Long.MIN_VALUE else nowMs - days * MILLIS_PER_DAY

    companion object {
        /** Key in the shared "settings" prefs. */
        const val PREF_KEY = "auto_delete"
        private const val MILLIS_PER_DAY = 86_400_000L

        /** Parsed from prefs; unknown or missing values fall back to [OFF]. */
        fun fromName(name: String?): AutoDeleteWindow =
            entries.firstOrNull { it.name == name } ?: OFF
    }
}
