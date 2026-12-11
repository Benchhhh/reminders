package com.material.reminder.data

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun repeatToString(value: RepeatPreset): String = value.name

    /** Unknown stored values fall back to NONE: one corrupt row must not poison
     *  every read of the reminders table (valueOf would throw). */
    @TypeConverter
    fun stringToRepeat(value: String): RepeatPreset =
        RepeatPreset.entries.firstOrNull { it.name == value } ?: RepeatPreset.NONE
}
