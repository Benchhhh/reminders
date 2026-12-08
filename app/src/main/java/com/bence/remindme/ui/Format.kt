package com.bence.remindme.ui

import com.bence.remindme.data.RepeatPreset
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

val RepeatPreset.label: String
    get() = when (this) {
        RepeatPreset.NONE -> "Once"
        RepeatPreset.DAILY -> "Daily"
        RepeatPreset.WEEKDAYS -> "Weekdays"
        RepeatPreset.WEEKLY -> "Weekly"
        RepeatPreset.MONTHLY -> "Monthly"
    }

/** Human-readable suffix like " · Weekly (Tue)" for list rows and the widget. */
fun repeatSuffix(repeat: RepeatPreset, anchor: Int): String = when (repeat) {
    RepeatPreset.NONE -> ""
    RepeatPreset.DAILY, RepeatPreset.WEEKDAYS -> " · ${repeat.label.lowercase(Locale.ROOT)}"
    RepeatPreset.WEEKLY -> {
        val day = DayOfWeek.of(anchor.coerceIn(1, 7))
            .getDisplayName(TextStyle.SHORT, Locale.getDefault())
        " · Weekly ($day)"
    }
    RepeatPreset.MONTHLY -> " · Monthly (day ${anchor.coerceAtMost(31)})"
}
