package com.material.reminder.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Tag text normalization: the editor feeds free-form text, storage stays clean. */
class TagsTest {

    @Test
    fun splitsOnHashCommaAndSpace() {
        assertEquals(
            listOf("work", "home", "errands"),
            parseTags("#work home, #errands"),
        )
    }

    @Test
    fun deduplicatesCaseInsensitivelyKeepingFirstSpelling() {
        assertEquals(listOf("Work", "HOME"), parseTags("#Work #work HOME work"))
    }

    @Test
    fun capsTagLengthAndDropsBlanks() {
        val long = parseTags("#" + "a".repeat(40))
        assertEquals(1, long.size)
        assertEquals(32, long[0].length)
        assertEquals(emptyList<String>(), parseTags("   "))
        assertEquals(emptyList<String>(), parseTags("#,, # ; "))
    }

    @Test
    fun columnRoundTrip() {
        val tags = parseTags("#work #home")
        val stored = tagsToColumn(tags)
        assertEquals("work,home", stored)
        // The row decodes the stored form back to the same list (display form "#a #b").
        assertEquals(listOf("work", "home"), Reminder(title = "t", listId = 1, localTime = 0, zoneId = "UTC", tags = stored).tagList())
        assertEquals(emptyList<String>(), Reminder(title = "t", listId = 1, localTime = 0, zoneId = "UTC").tagList())
    }
}
