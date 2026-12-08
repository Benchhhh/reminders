package com.bence.remindme.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(entities = [Reminder::class, ReminderList::class], version = 1, exportSchema = true)
@TypeConverters(Converters::class)
abstract class RemindMeDatabase : RoomDatabase() {

    abstract fun reminderDao(): ReminderDao
    abstract fun listDao(): ReminderListDao

    companion object {
        fun build(context: Context): RemindMeDatabase =
            Room.databaseBuilder(context, RemindMeDatabase::class.java, "remindme.db")
                .build()
    }
}
