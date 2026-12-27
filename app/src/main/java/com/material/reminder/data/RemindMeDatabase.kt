package com.material.reminder.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Reminder::class, ReminderList::class], version = 16, exportSchema = true)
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

        /** Internal (not private): Migration10To11Test runs the exact object the
         *  production builder installs, so the test can never drift from it.
         *  v11: the Deleted section is gone. Rows it had flagged are hard-deleted now —
         *  mirrors of them included, as the pre-v10 sweep used to do — and the columns
         *  are dropped by TABLE REBUILD: ALTER TABLE DROP COLUMN needs SQLite 3.35,
         *  which minSdk 26 devices lack. No foreign keys exist on reminders, so the
         *  copy-drop-rename is safe inside the migration transaction. */
        internal val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "DELETE FROM reminders WHERE mirrorOf IS NOT NULL AND mirrorOf IN " +
                        "(SELECT id FROM reminders WHERE deleted = 1)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reminders_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, `notes` TEXT NOT NULL, `listId` INTEGER NOT NULL, " +
                        "`localTime` INTEGER NOT NULL, `zoneId` TEXT NOT NULL, `repeat` TEXT NOT NULL, " +
                        "`repeatAnchor` INTEGER NOT NULL, `nextTriggerAt` INTEGER, `snoozedUntil` INTEGER, " +
                        "`done` INTEGER NOT NULL, `mirrorOf` INTEGER, `spawnedFrom` INTEGER, `groupId` INTEGER, " +
                        "`endsAt` INTEGER, `completedAt` INTEGER, `urgent` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "INSERT INTO `reminders_new` (`id`, `title`, `notes`, `listId`, `localTime`, `zoneId`, " +
                        "`repeat`, `repeatAnchor`, `nextTriggerAt`, `snoozedUntil`, `done`, `mirrorOf`, " +
                        "`spawnedFrom`, `groupId`, `endsAt`, `completedAt`, `urgent`) " +
                        "SELECT `id`, `title`, `notes`, `listId`, `localTime`, `zoneId`, `repeat`, " +
                        "`repeatAnchor`, `nextTriggerAt`, `snoozedUntil`, `done`, `mirrorOf`, `spawnedFrom`, " +
                        "`groupId`, `endsAt`, `completedAt`, `urgent` FROM `reminders` WHERE `deleted` = 0",
                )
                db.execSQL("DROP TABLE `reminders`")
                db.execSQL("ALTER TABLE `reminders_new` RENAME TO `reminders`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_done_nextTriggerAt` ON `reminders` (`done`, `nextTriggerAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_listId` ON `reminders` (`listId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_groupId` ON `reminders` (`groupId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_mirrorOf` ON `reminders` (`mirrorOf`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_spawnedFrom` ON `reminders` (`spawnedFrom`)")
            }
        }

        /** v12: the "Event" switch. Reminders gain a link to the calendar event they
         *  are mirrored to; every existing row starts without one. Internal so
         *  Migration11To12Test runs the exact object the production builder installs. */
        internal val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN calendarEventId INTEGER DEFAULT NULL")
            }
        }

        /** v13: the Deleted section returns, as a pure tombstone timestamp — the row
         *  keeps its done flag and list, so restoring puts it back exactly where it
         *  was. Existing rows are live (NULL). Internal so a test runs the exact
         *  object the production builder installs. */
        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN deletedAt INTEGER DEFAULT NULL")
            }
        }

        /** v14: URL and Location fields on the editor. Existing rows get empty
         *  strings — no event is retro-annotated. Internal so a test runs the exact
         *  object the production builder installs. */
        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN url TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE reminders ADD COLUMN location TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v15: user tags. Existing rows have none. Internal so a test runs the
         *  exact object the production builder installs. */
        internal val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * v15 -> v16: completed rows carry a `deletedAt` stamp from creation on, so
         * "Completed" is the single completion list and every tick is undoable.
         *
         * The backfill covers the window before the stamp existed, when a row's
         * `deletedAt` stayed NULL while it sat in Deleted: those tombstones are the
         * only rows `done = 1 AND deletedAt IS NULL` that are NOT true completions
         * (a soft delete of an un-done row never sets done; a repeat tick stamps
         * deletedAt in the same transaction that flips done). They get the stamp so
         * the v16 read rules classify every row correctly.
         */
        internal val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "UPDATE reminders SET deletedAt = completedAt " +
                        "WHERE done = 1 AND deletedAt IS NULL AND completedAt IS NOT NULL",
                )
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
                        MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
                        MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16,
                    )
                    .build()
                    .also { instance = it }
            }
    }
}
