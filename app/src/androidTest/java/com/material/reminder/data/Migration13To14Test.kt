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
 * Verifies the v13 -> v14 migration: every surviving row gains empty-string url
 * and location columns (no reminder is retro-annotated by the upgrade itself),
 * and the row data is otherwise untouched.
 */
@RunWith(AndroidJUnit4::class)
class Migration13To14Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        RemindMeDatabase::class.java,
    )

    @Test
    fun addsEmptyUrlAndLocationAndKeepsEveryRow() {
        helper.createDatabase(TEST_DB, 13).apply {
            execSQL(
                "INSERT INTO reminders (id, title, notes, listId, localTime, zoneId, `repeat`, " +
                    "repeatAnchor, done, urgent, deletedAt) VALUES (1, 'kept', 'note', 1, 0, 'UTC', 'NONE', 1, 0, 0, NULL)",
            )
            close()
        }

        // runMigrationsAndValidate also validates the result against the exported
        // 14.json asset — the DDL is checked, not trusted.
        val db = helper.runMigrationsAndValidate(TEST_DB, 14, true, RemindMeDatabase.MIGRATION_13_14)

        db.query("SELECT id, title, url, location FROM reminders").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals(1L, c.getLong(0))
            assertEquals("kept", c.getString(1))
            assertEquals("url defaults to empty", "", c.getString(2))
            assertEquals("location defaults to empty", "", c.getString(3))
        }
        db.query("SELECT deletedAt FROM reminders").use { c ->
            c.moveToFirst()
            assertTrue("pre-existing tombstone column survives", c.isNull(0))
        }
        db.close()
    }

    private companion object {
        const val TEST_DB = "migration-test-13-14"
    }
}
