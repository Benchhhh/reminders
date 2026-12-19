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
 * Verifies the v11 -> v12 migration: every surviving row gains a NULL
 * calendarEventId (no reminder is mirrored to a calendar by the upgrade itself),
 * and the row data is otherwise untouched.
 */
@RunWith(AndroidJUnit4::class)
class Migration11To12Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        RemindMeDatabase::class.java,
    )

    @Test
    fun addsNullCalendarEventIdAndKeepsEveryRow() {
        helper.createDatabase(TEST_DB, 11).apply {
            execSQL(
                "INSERT INTO reminders (id, title, notes, listId, localTime, zoneId, `repeat`, " +
                    "repeatAnchor, done, urgent) VALUES (1, 'kept', 'note', 1, 0, 'UTC', 'NONE', 1, 0, 0)",
            )
            close()
        }

        // runMigrationsAndValidate also validates the result against the exported
        // 12.json asset — the DDL is checked, not trusted.
        val db = helper.runMigrationsAndValidate(TEST_DB, 12, true, RemindMeDatabase.MIGRATION_11_12)

        db.query("SELECT id, title, calendarEventId FROM reminders").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals(1L, c.getLong(0))
            assertEquals("kept", c.getString(1))
            assertTrue("existing rows start with no calendar event", c.isNull(2))
        }
        db.close()
    }

    private companion object {
        const val TEST_DB = "migration-test-11-12"
    }
}
