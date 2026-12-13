package com.material.reminder.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "lists")
data class ReminderList(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Index into the app's accent palette; keeps v1 free of per-list custom colors. */
    val colorIndex: Int = 0,
    /** Manual slot in "My Lists", maintained by Move/Duplicate. */
    val position: Int = 0,
    /** Pinned groups sort above everything else on home. */
    val pinned: Boolean = false,
    /** Marks the system-hosted "Scheduled" group. Identity is the FLAG, never the
     *  display name — renaming any list (to or away from "Scheduled") cannot hand
     *  host behavior to the wrong group. */
    val isSystem: Boolean = false,
)

private val DuplicateSuffix = Regex("""(.*) \((\d+)\)""")

/** "X" → "X (2)", "X (2)" → "X (3)" — first bracketed suffix not already taken. */
fun nextDuplicateName(existing: Collection<String>, name: String): String {
    val m = DuplicateSuffix.matchEntire(name)
    val stem = m?.groupValues?.get(1) ?: name
    var n = (m?.groupValues?.get(2)?.toIntOrNull() ?: 1) + 1
    while ("$stem ($n)" in existing) n++
    return "$stem ($n)"
}
