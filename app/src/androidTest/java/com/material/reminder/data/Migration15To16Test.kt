package com.material.reminder.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the v15 -> v16 backfill: a row that sat Completed before the stamp existed
 * (done = 1, deletedAt NULL, completedAt set) is the one class of "pre-stamp Completed
 * rows" — every tick since v7 stamped completedAt, and the pre-v16 complete() only
 * left deletedAt NULL for those. The migration gives them the stamp so the v16 read
 * rules classify every row; rows that were never completed, and tombstones that
 * already carry a stamp, must be untouched.
 */
@RunWith(AndroidJUnit4::class)
class Migration15To16Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        RemindMeDatabase::class.java,
    )

    @Test
    fun backfillsCompletedRowsAndLeavesTheRestAlone() {
        helper.createDatabase(TEST_DB, 15).apply {
            // Three shapes of row, one of each:
            //  - pre-stamp completed (the backfill target)
            //  - an active row (never completed)
            //  - a tombstone deleted from Upcoming (stamp stays distinct from completedAt)
            execSQL(
                "INSERT INTO reminders (id, title, notes, listId, localTime, zoneId, `repeat`, " +
                    "repeatAnchor, nextTriggerAt, done, deletedAt, completedAt) " +
                    "VALUES (1, 'old completed', '', 1, 0, 'UTC', 'NONE', 1, 1000, 1, NULL, 2000)",
            )
            execSQL(
                "INSERT INTO reminders (id, title, notes, listId, localTime, zoneId, `repeat`, " +
                    "repeatAnchor, nextTriggerAt, done, deletedAt, completedAt) " +
                    "VALUES (2, 'active', '', 1, 0, 'UTC', 'NONE', 1, 5000, 0, NULL, NULL)",
            )
            execSQL(
                "INSERT INTO reminders (id, title, notes, listId, localTime, zoneId, `repeat`, " +
                    "repeatAnchor, nextTriggerAt, done, deletedAt, completedAt) " +
                    "VALUES (3, 'deleted live', '', 1, 0, 'UTC', 'NONE', 1, 6000, 0, 3000, NULL)",
            )
            close()
        }

        // runMigrationsAndValidate also validates the result against the exported
        // 16.json asset — the DDL is checked, not trusted.
        val db = helper.runMigrationsAndValidate(TEST_DB, 16, true, RemindMeDatabase.MIGRATION_15_16)

        db.query("SELECT id, title, done, deletedAt, completedAt FROM reminders ORDER BY id").use { c ->
            assertEquals(3, c.count)
            c.moveToFirst()
            assertEquals(1L, c.getLong(0))
            assertEquals("old completed", c.getString(1))
            assertEquals(1L, c.getLong(2))
            assertEquals("pre-stamp completed row gets the stamp", 2000L, c.getLong(3))
            assertEquals(2000L, c.getLong(4))
            c.moveToNext()
            assertEquals(2L, c.getLong(0))
            assertTrue("active row stays un-tombstoned", c.isNull(3))
            assertTrue(c.isNull(4))
            c.moveToNext()
            assertEquals(3L, c.getLong(0))
            assertEquals(3000L, c.getLong(3))
            assertTrue(c.isNull(4))
        }
        db.close()
    }

    private companion object {
        const val TEST_DB = "migration-test-15-16"
    }
}
