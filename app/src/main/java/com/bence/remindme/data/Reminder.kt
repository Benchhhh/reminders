package com.bence.remindme.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Repeat presets supported by v1. Deliberately small — full RRULE support is out of scope. */
enum class RepeatPreset { NONE, DAILY, WEEKDAYS, WEEKLY, MONTHLY }

@Entity(tableName = "reminders")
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
    /** WEEKLY: ISO DayOfWeek value (1=Mon..7=Sun). MONTHLY: day-of-month, clamped per month. */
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
)
