package com.material.reminder.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Repeat presets supported by v1. Deliberately small — full RRULE support is out of scope. */
enum class RepeatPreset { NONE, DAILY, WEEKDAYS, WEEKENDS, WEEKLY, MONTHLY, CUSTOM }

@Entity(
    tableName = "reminders",
    indices = [
        // Every scheduled-morning query filters/orders these columns; without
        // indexes each one is a full table scan + sort.
        Index(value = ["done", "nextTriggerAt"]),
        Index("listId"),
        Index("groupId"),
        Index("mirrorOf"),
        Index("spawnedFrom"),
    ],
)
data class Reminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    val listId: Long,
    /**
     * Planned wall-clock time as epoch-milli of the UTC interpretation of a LocalDateTime
     * (i.e. what the user typed, no zone applied yet). Repeat rules project this onto the
     * future in [zoneId], which is what makes "9am weekly" survive DST shifts.
     */
    val localTime: Long,
    /** IANA zone id captured when the reminder was created. */
    val zoneId: String,
    val repeat: RepeatPreset = RepeatPreset.NONE,
    /** WEEKLY: ISO DayOfWeek value (1=Mon..7=Sun). MONTHLY: day-of-month, clamped per
     *  month. CUSTOM: weekday bitmask, bit0=Mon..bit6=Sun. */
    val repeatAnchor: Int = 1,
    /** Absolute instant (epoch-milli) of the next scheduled alarm; null = nothing pending. */
    val nextTriggerAt: Long? = null,
    /** Absolute instant until which firing is deferred; cleared once it elapses. */
    val snoozedUntil: Long? = null,
    val done: Boolean = false,
    /** Set on inert "Scheduled" preview rows: id of the repeating reminder this mirrors.
     *  Mirrors never arm alarms, never advance on their own, and are re-derived by the
     *  owner's writes (see RemindMeRepository.syncMirror). */
    val mirrorOf: Long? = null,
    /** Chain link for repeating reminders: id of the completed instance row this row was
     *  spawned from when the user checked it off (see RemindMeRepository.complete).
     *  NULL for rows that no completion ever spawned. */
    val spawnedFrom: Long? = null,
    /** Shared id of every instance row of one repeating reminder's group (the root
     *  instance's row id). NULL for non-repeating rows and "Scheduled" previews. */
    val groupId: Long? = null,
    /** Inclusive end of a repeating series (epoch-milli of the last allowed moment,
     *  23:59:59.999 local on the end date in [zoneId]); NULL = never ends on its own. */
    val endsAt: Long? = null,
    /** Epoch-milli when this row was completed — the auto-delete countdown start
     *  ([AutoDeleteWindow]). NULL while not done; cleared on un-complete so a row
     *  re-added to the completed section restarts the window at the configured length. */
    val completedAt: Long? = null,
    /** Urgent flag: the fire notification is alarm-style, and dismissing it by hand
     *  (instead of completing the reminder) starts a persistent live-update
     *  notification that lasts until the reminder is completed (see Notifier.startLive).
     *  Every occurrence of a repeating series fires with the same behavior. */
    val urgent: Boolean = false,
    /** The auto-delete sweep moved this completed row out of the Completed section
     *  into the Deleted one (kept, not removed). False for every other row. */
    val deleted: Boolean = false,
    /** Epoch-milli when the sweep moved it to the Deleted section; orders that
     *  section (the DAO falls back to [completedAt] when it is null). */
    val deletedAt: Long? = null,
)
