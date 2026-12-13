package com.material.reminder.data

import android.util.Log
import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun repeatToString(value: RepeatPreset): String = value.name

    /** Unknown stored values fall back to NONE: one corrupt row must not poison
     *  every read of the reminders table (valueOf would throw). Logged so a lost
     *  repeat rule after an enum change is at least diagnosable. */
    @TypeConverter
    fun stringToRepeat(value: String): RepeatPreset =
        RepeatPreset.entries.firstOrNull { it.name == value } ?: RepeatPreset.NONE.also {
            Log.w("Converters", "unknown RepeatPreset in DB: '$value' → NONE")
        }
}
