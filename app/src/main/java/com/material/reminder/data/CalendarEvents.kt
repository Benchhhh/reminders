package com.material.reminder.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.accounts.Account
import android.accounts.AccountManager
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.util.Log

/**
 * The "Event" mirror to the system calendar, built entirely on the officially
 * documented CalendarProvider contract (android.provider.CalendarContract): the
 * default calendar is the first row of [Calendars.CONTENT_URI] ordered by
 * [Calendars.DEFAULT_SORT_ORDER] — the platform's own "default calendar" ordering —
 * and events are created, updated and deleted through ContentResolver writes on
 * [Events.CONTENT_URI]. DTSTART/DTEND carry true UTC epoch-milli instants with
 * EVENT_TIMEZONE "UTC", the combination calendar clients map back to local display.
 *
 * Requires the runtime permissions READ_CALENDAR (to pick the calendar) and
 * WRITE_CALENDAR (mutations). Every call degrades to null / no-op instead of
 * throwing when permission, provider or calendar is missing.
 */
class CalendarEvents(private val context: Context) {

    /** The calendar the system would default to, or null when none exists / is readable. */
    fun defaultCalendarId(): Long? = try {
        context.contentResolver.query(
            Calendars.CONTENT_URI,
            arrayOf(Calendars._ID),
            null,
            null,
            Calendars.DEFAULT_SORT_ORDER,
        )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
            ?.also { Log.d(TAG, "defaultCalendarId=$it (visible calendars readable)") }
    } catch (_: Exception) {
        null
    }

    /**
     * Create — or refresh in place — the event mirroring a reminder. With
     * [existingId] pointing at a still-present event its title, description and time
     * are updated; otherwise a fresh event is created on the default calendar.
     * Returns the event row id, or null when nothing could be written.
     */
    fun upsert(
        existingId: Long?,
        title: String,
        description: String,
        startMs: Long,
        endMs: Long,
        rrule: String? = null,
    ): Long? {
        if (existingId != null && eventExists(existingId)) {
            val updated = try {
                context.contentResolver.update(
                    Events.CONTENT_URI,
                    eventValues(title, description, startMs, endMs, rrule),
                    "${Events._ID} = ?",
                    arrayOf(existingId.toString()),
                ) > 0
            } catch (_: Exception) {
                false
            }
            if (updated) return existingId
        }
        val calendarId = defaultCalendarId()
            ?: provisionLocalCalendar()
            ?: run {
                Log.w(TAG, "upsert: no calendar available; event not created")
                return null
            }
        return try {
            context.contentResolver.insert(
                Events.CONTENT_URI,
                eventValues(title, description, startMs, endMs, rrule).apply {
                    put(Events.CALENDAR_ID, calendarId)
                },
            )?.let { uri -> ContentUris.parseId(uri).also { Log.d(TAG, "inserted event id=$it on calendar=$calendarId") } }
        } catch (e: Exception) {
            Log.w(TAG, "insert failed on calendar=$calendarId", e)
            null
        }
    }

    fun eventExists(id: Long): Boolean = try {
        context.contentResolver.query(
            ContentUris.withAppendedId(Events.CONTENT_URI, id),
            arrayOf(Events._ID),
            null,
            null,
            null,
        )?.use { it.count > 0 } ?: false
    } catch (_: Exception) {
        false
    }

    /** Remove the event; failure is ignored — it may already be gone in a calendar app. */
    fun delete(id: Long) {
        try {
            context.contentResolver.delete(
                ContentUris.withAppendedId(Events.CONTENT_URI, id),
                null,
                null,
            )
        } catch (_: Exception) {
        }
    }

    /** Shared insert/update payload. A recurring event carries RRULE + DURATION
     *  instead of DTEND (RFC 5545 discourages DTEND on recurrences); a plain event
     *  clears both so an edited reminder that stopped repeating loses its series. */
    private fun eventValues(
        title: String,
        description: String,
        startMs: Long,
        endMs: Long,
        rrule: String?,
    ): ContentValues = ContentValues().apply {
        put(Events.TITLE, title)
        put(Events.DESCRIPTION, description)
        put(Events.DTSTART, startMs)
        put(Events.EVENT_TIMEZONE, EVENT_ZONE)
        if (rrule != null) {
            put(Events.RRULE, rrule)
            put(Events.DURATION, "PT${(endMs - startMs) / 60_000L}M")
            putNull(Events.DTEND)
        } else {
            put(Events.DTEND, endMs)
            putNull(Events.RRULE)
            putNull(Events.DURATION)
        }
    }

    /**
     * One-shot rename of the auto-provisioned account ("RemindMe" → "Reminders"):
     * older builds provisioned it under the legacy name. Deletes the legacy calendar
     * rows (their events cascade away with the calendar) and then the account; the
     * next provisioning creates everything under the current name. Idempotent,
     * cheap, runs on every app start.
     */
    fun migrateAccount() {
        try {
            val am = context.getSystemService(Context.ACCOUNT_SERVICE) as AccountManager
            val legacy = am.getAccountsByType(ACCOUNT_TYPE).filter { it.name == LEGACY_ACCOUNT_NAME }
            if (legacy.isEmpty()) return
            val syncUri = Calendars.CONTENT_URI.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(Calendars.ACCOUNT_NAME, LEGACY_ACCOUNT_NAME)
                .appendQueryParameter(Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE)
                .build()
            context.contentResolver.delete(
                syncUri,
                "${Calendars.ACCOUNT_NAME} = ? AND ${Calendars.ACCOUNT_TYPE} = ?",
                arrayOf(LEGACY_ACCOUNT_NAME, ACCOUNT_TYPE),
            )
            // API 37 dropped the async variants; explicit removal is the symmetric
            // counterpart of addAccountExplicitly used in provisioning.
            legacy.forEach { am.removeAccountExplicitly(it) }
            Log.d(TAG, "removed legacy '$LEGACY_ACCOUNT_NAME' account and calendars")
        } catch (e: Exception) {
            Log.w(TAG, "migrateAccount failed", e)
        }
    }

    /**
     * Last-resort calendar for devices with no calendar account at all (fresh emulator,
     * kiosk device): creates a silent local account — type declared by
     * [CalendarAuthenticatorService] — and one owner-level calendar under it. Never used
     * on phones with a real account: [defaultCalendarId] finds those first, and events
     * written there sync through that account as usual.
     */
    private fun provisionLocalCalendar(): Long? = try {
        val account = Account(ACCOUNT_NAME, ACCOUNT_TYPE)
        val am = context.getSystemService(Context.ACCOUNT_SERVICE) as AccountManager
        if (am.getAccountsByType(ACCOUNT_TYPE).isEmpty()) {
            am.addAccountExplicitly(account, null, null)
        }
        // CalendarProvider only lets the account's own sync adapter write calendar rows; we
        // are that adapter (see CalendarSyncService), so the URI carries the official
        // CALLER_IS_SYNCADAPTER marker — the same contract CalDAV clients use.
        val syncAdapterUri = Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(Calendars.ACCOUNT_NAME, ACCOUNT_NAME)
            .appendQueryParameter(Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE)
            .build()
        context.contentResolver.insert(
            syncAdapterUri,
            ContentValues().apply {
                put(Calendars.ACCOUNT_NAME, ACCOUNT_NAME)
                put(Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE)
                put(Calendars.CALENDAR_DISPLAY_NAME, ACCOUNT_NAME)
                put(Calendars.CALENDAR_COLOR, 0xFF6650A4.toInt())
                put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER)
                put(Calendars.CALENDAR_TIME_ZONE, EVENT_ZONE)
                put(Calendars.VISIBLE, 1)
                put(Calendars.SYNC_EVENTS, 1)
            },
        )?.let { uri ->
            ContentUris.parseId(uri).also { Log.d(TAG, "provisioned local calendar id=$it") }
        }
    } catch (e: Exception) {
        Log.w(TAG, "provisionLocalCalendar failed", e)
        null
    }

    private companion object {
        const val EVENT_ZONE = "UTC"
        const val TAG = "CalendarEvents"
        const val ACCOUNT_NAME = "Reminders"
        const val LEGACY_ACCOUNT_NAME = "RemindMe"
        const val ACCOUNT_TYPE = "com.material.reminder.calendar"
    }
}
