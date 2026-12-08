package com.bence.remindme.data

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun repeatToString(value: RepeatPreset): String = value.name

    @TypeConverter
    fun stringToRepeat(value: String): RepeatPreset = RepeatPreset.valueOf(value)
}
