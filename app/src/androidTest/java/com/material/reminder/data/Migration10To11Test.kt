package com.material.reminder.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the v10 -> v11 migration (the Deleted section's removal) against the
 * exported schema assets: Room validates the rebuilt table's identity itself, and
 * the test checks the data contract — rows flagged deleted=1 and their mirrors
 * are hard-deleted, every other row survives untouched, and the deleted /
 * deletedAt columns are gone.
 */
@RunWith(AndroidJUnit4::class)
class Migration10To11Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        RemindMeDatabase::class.java,
    )

    @Test
    fun hardDeletesSweptRowsAndMirrorsAndDropsTheColumns() {
        helper.createDatabase(TEST_DB, 10).apply {
            execSQL(
                "INSERT INTO reminders (id, title, notes, listId, localTime, zoneId, `repeat`, " +
                    "repeatAnchor, done, urgent, completedAt, deleted, deletedAt) " +
                    "VALUES (1, 'swept', '', 1, 0, 'UTC', 'None', 0, 1, 0, 100, 1, 150)",
            )
            execSQL(
                "INSERT INTO reminders (id, title, notes, listId, localTime, zoneId, `repeat`, " +
                    "repeatAnchor, done, urgent, deleted, mirrorOf) VALUES (2, 'mirror', '', 1, 0, " +
                    "'UTC', 'None', 0, 0, 0, 1, 1)",
            )
            execSQL(
                "INSERT INTO reminders (id, title, notes, listId, localTime, zoneId, `repeat`, " +
                    "repeatAnchor, done, urgent, completedAt, deleted) VALUES (3, 'kept', '', 1, 0, " +
                    "'UTC', 'None', 0, 1, 0, 200, 0)",
            )
            close()
        }

        // runMigrationsAndValidate also validates the resulting schema against the
        // exported 11.json asset — the hand-written rebuild DDL is checked, not trusted.
        val db = helper.runMigrationsAndValidate(TEST_DB, 11, true, RemindMeDatabase.MIGRATION_10_11)

        db.query("SELECT id FROM reminders ORDER BY id").use { c ->
            val ids = generateSequence { if (c.moveToNext()) c.getLong(0) else null }.toList()
            assertEquals("only the un-flagged row survives", listOf(3L), ids)
        }
        db.query(
            "SELECT count(*) FROM pragma_table_info('reminders') WHERE name IN ('deleted','deletedAt')",
        ).use { c ->
            c.moveToFirst()
            assertEquals("deleted/deletedAt columns must be dropped", 0, c.getInt(0))
        }
        db.close()
    }

    private companion object {
        const val TEST_DB = "migration-test"
    }
}
