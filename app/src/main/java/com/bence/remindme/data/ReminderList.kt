package com.bence.remindme.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "lists")
data class ReminderList(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Index into the app's accent palette; keeps v1 free of per-list custom colors. */
    val colorIndex: Int = 0,
)
