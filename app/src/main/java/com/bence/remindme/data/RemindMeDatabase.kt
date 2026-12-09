package com.bence.remindme.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Reminder::class, ReminderList::class], version = 3, exportSchema = true)
@TypeConverters(Converters::class)
abstract class RemindMeDatabase : RoomDatabase() {

    abstract fun reminderDao(): ReminderDao
    abstract fun listDao(): ReminderListDao

    companion object {
        /** v2: manual ordering + pinning for groups. position stays 0 for existing rows
         *  and the id tie-break in the DAO keeps the old order untouched. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lists ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE lists ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v3: nullable link from "Scheduled" preview rows to the repeating reminder
         *  they mirror. NULL for every pre-existing row. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN mirrorOf INTEGER DEFAULT NULL")
            }
        }

        fun build(context: Context): RemindMeDatabase =
            Room.databaseBuilder(context, RemindMeDatabase::class.java, "remindme.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
