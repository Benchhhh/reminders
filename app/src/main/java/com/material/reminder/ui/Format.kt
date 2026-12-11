package com.material.reminder.ui

import com.material.reminder.data.RepeatPreset
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

val RepeatPreset.label: String
    get() = when (this) {
        RepeatPreset.NONE -> "Once"
        RepeatPreset.DAILY -> "Daily"
        RepeatPreset.WEEKDAYS -> "Weekdays"
        RepeatPreset.WEEKENDS -> "Weekends"
        RepeatPreset.WEEKLY -> "Weekly"
        RepeatPreset.MONTHLY -> "Monthly"
        RepeatPreset.CUSTOM -> "Custom"
    }

/**
 * Two-letter weekday label ("Tu", "Th"): the one-letter NARROW style renders
 * Tuesday/Thursday and Saturday/Sunday identically.
 */
fun dayShort(day: DayOfWeek): String =
    day.getDisplayName(TextStyle.FULL, Locale.getDefault()).take(2)

/** Human-readable suffix like " · Weekly (Tue)" for list rows and the widget. */
fun repeatSuffix(repeat: RepeatPreset, anchor: Int): String = when (repeat) {
    RepeatPreset.NONE -> ""
    RepeatPreset.DAILY, RepeatPreset.WEEKDAYS, RepeatPreset.WEEKENDS ->
        " · ${repeat.label.lowercase(Locale.ROOT)}"
    RepeatPreset.WEEKLY -> {
        val day = DayOfWeek.of(anchor.coerceIn(1, 7))
            .getDisplayName(TextStyle.SHORT, Locale.getDefault())
        " · Weekly ($day)"
    }
    RepeatPreset.MONTHLY -> " · Monthly (day ${anchor.coerceAtMost(31)})"
    RepeatPreset.CUSTOM -> {
        val days = DayOfWeek.entries
            .filter { anchor and (1 shl (it.value - 1)) != 0 }
            .joinToString(", ") { dayShort(it) }
        " · Custom ($days)"
    }
}
