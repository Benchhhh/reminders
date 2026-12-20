package com.material.reminder.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the v14 -> v15 migration: every surviving row gains an empty-string
 * tags column (existing reminders simply have no tags), and the row data is
 * otherwise untouched.
 */
@RunWith(AndroidJUnit4::class)
class Migration14To15Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        RemindMeDatabase::class.java,
    )

    @Test
    fun addsEmptyTagsAndKeepsEveryRow() {
        helper.createDatabase(TEST_DB, 14).apply {
            execSQL(
                "INSERT INTO reminders (id, title, notes, listId, localTime, zoneId, `repeat`, " +
                    "repeatAnchor, done, urgent, deletedAt, url, location) " +
                    "VALUES (1, 'kept', 'note', 1, 0, 'UTC', 'NONE', 1, 0, 0, NULL, 'https://example.com', 'Central Park')",
            )
            close()
        }

        // runMigrationsAndValidate also validates the result against the exported
        // 15.json asset — the DDL is checked, not trusted.
        val db = helper.runMigrationsAndValidate(TEST_DB, 15, true, RemindMeDatabase.MIGRATION_14_15)

        db.query("SELECT id, title, url, location, tags FROM reminders").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals(1L, c.getLong(0))
            assertEquals("kept", c.getString(1))
            assertEquals("v14 columns survive", "https://example.com", c.getString(2))
            assertEquals("v14 columns survive", "Central Park", c.getString(3))
            assertEquals("tags defaults to empty", "", c.getString(4))
        }
        db.close()
    }

    private companion object {
        const val TEST_DB = "migration-test-14-15"
    }
}
