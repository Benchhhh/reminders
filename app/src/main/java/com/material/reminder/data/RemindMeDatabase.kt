package com.material.reminder.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Reminder::class, ReminderList::class], version = 10, exportSchema = true)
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

        /** v4: chain link between consecutive instance rows of a repeating reminder.
         *  NULL for every pre-existing row. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN spawnedFrom INTEGER DEFAULT NULL")
            }
        }

        /** v5: repeating reminders become instance GROUPS. Every row of one series
         *  shares a groupId (the chain root's row id — backfilled here by walking the
         *  v4 spawnedFrom chains), and every repeating row gains an optional end date.
         *  NULL for non-repeating rows and previews. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN groupId INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE reminders ADD COLUMN endsAt INTEGER DEFAULT NULL")
                db.execSQL(
                    "WITH RECURSIVE chain(root, node) AS (" +
                        "SELECT id, id FROM reminders WHERE spawnedFrom IS NULL " +
                        "UNION ALL " +
                        "SELECT chain.root, r.id FROM reminders r JOIN chain ON r.spawnedFrom = chain.node" +
                        ") " +
                        "UPDATE reminders SET groupId = " +
                        "(SELECT root FROM chain WHERE chain.node = reminders.id) " +
                        "WHERE groupId IS NULL AND repeat != 'NONE'",
                )
                // Pre-fix editors let real reminders be created inside the system-hosted
                // "Scheduled" group (duplicate rows next to the preview); move them out.
                db.execSQL(
                    "UPDATE reminders SET listId = COALESCE(" +
                        "(SELECT id FROM lists WHERE name = 'Reminders' LIMIT 1), " +
                        "(SELECT id FROM lists WHERE name <> 'Scheduled' ORDER BY id LIMIT 1)) " +
                        "WHERE mirrorOf IS NULL " +
                        "AND listId = (SELECT id FROM lists WHERE name = 'Scheduled' LIMIT 1) " +
                        "AND COALESCE(" +
                        "(SELECT id FROM lists WHERE name = 'Reminders' LIMIT 1), " +
                        "(SELECT id FROM lists WHERE name <> 'Scheduled' ORDER BY id LIMIT 1)) IS NOT NULL",
                )
            }
        }

        /** v6: indexes behind the scheduled-morning queries (see Reminder's
         *  @Entity indices). Index names follow Room's convention or schema
         *  validation fails after the migration. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_done_nextTriggerAt` ON `reminders` (`done`, `nextTriggerAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_listId` ON `reminders` (`listId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_groupId` ON `reminders` (`groupId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_mirrorOf` ON `reminders` (`mirrorOf`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_spawnedFrom` ON `reminders` (`spawnedFrom`)")
            }
        }

        /** v7: auto-delete countdown start for completed rows. Rows already sitting
         *  completed when the upgrade runs start their window at upgrade time. */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN completedAt INTEGER DEFAULT NULL")
                db.execSQL("UPDATE reminders SET completedAt = strftime('%s','now') * 1000 WHERE done = 1")
            }
        }

        /** v8: the "Scheduled" host is flagged instead of matched by display name;
         *  the oldest list still called "Scheduled" inherits the flag. */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lists ADD COLUMN isSystem INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "UPDATE lists SET isSystem = 1 " +
                        "WHERE name = 'Scheduled' " +
                        "AND id = (SELECT MIN(id) FROM lists WHERE name = 'Scheduled')",
                )
            }
        }

        /** v9: urgent flag on reminders. Existing rows are never urgent. */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN urgent INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v10: the Deleted section. Completed rows the auto-delete sweep passes are
         *  flagged and kept instead of removed; the trash button still deletes hard. */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE reminders ADD COLUMN deletedAt INTEGER DEFAULT NULL")
            }
        }

        @Volatile
        private var instance: RemindMeDatabase? = null

        /** Single shared instance: two databaseBuilder handles on one SQLite file
         *  invite write-lock contention, and the repository assumes one. */
        fun build(context: Context): RemindMeDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RemindMeDatabase::class.java,
                    "remindme.db",
                )
                    .addMigrations(
                        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                        MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
                    )
                    .build()
                    .also { instance = it }
            }
    }
}
