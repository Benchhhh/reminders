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
 * documented CalendarProvider contract (android.provider.CalendarContract): events
 * live on the app-owned "Reminders" calendar ([appCalendarId], auto-provisioned).
 * Mirroring there — not into the system-default calendar — is deliberate: default
 * ordering lands on sync feeds (the Holidays feed regenerated and wiped our events
 * on a Google-account device) and those accounts refuse our writes. Events are
 * created, updated and deleted through ContentResolver writes on
 * [Events.CONTENT_URI]. DTSTART/DTEND carry true UTC epoch-milli instants with
 * EVENT_TIMEZONE "UTC", the combination calendar clients map back to local display.
 *
 * Requires the runtime permissions READ_CALENDAR (to pick the calendar) and
 * WRITE_CALENDAR (mutations). Every call degrades to null / no-op instead of
 * throwing when permission, provider or calendar is missing.
 */
class CalendarEvents(private val context: Context) {

    /**
     * The app-owned "Reminders" calendar, provisioned on first use. Only that
     * account's sync adapter — us, via CalendarSyncService — may write its calendar
     * rows and extended properties (the event URL), and its events are never wiped
     * by feed regeneration the way Holidays/Birthdays-calendar writes were.
     */
    fun appCalendarId(): Long? = try {
        context.contentResolver.query(
            Calendars.CONTENT_URI,
            arrayOf(Calendars._ID),
            "${Calendars.ACCOUNT_NAME} = ? AND ${Calendars.ACCOUNT_TYPE} = ? AND ${Calendars.DELETED} = 0",
            arrayOf(ACCOUNT_NAME, ACCOUNT_TYPE),
            "${Calendars._ID} ASC",
        )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
    } catch (_: Exception) {
        null
    } ?: provisionLocalCalendar()

    /**
     * Create — or refresh in place — the event mirroring a reminder. With
     * [existingId] pointing at a still-present event its title, description and time
     * are updated; otherwise a fresh event is created on the app-owned calendar.
     * Returns the event row id, or null when nothing could be written.
     */
    fun upsert(
        existingId: Long?,
        title: String,
        description: String,
        startMs: Long,
        endMs: Long,
        rrule: String? = null,
        location: String = "",
        url: String = "",
    ): Long? {
        if (existingId != null && eventExists(existingId)) {
            val updated = try {
                context.contentResolver.update(
                    Events.CONTENT_URI,
                    eventValues(title, description, startMs, endMs, rrule, location),
                    "${Events._ID} = ?",
                    arrayOf(existingId.toString()),
                ) > 0
            } catch (_: Exception) {
                false
            }
            if (updated) {
                writeUrlProperty(existingId, url)
                return existingId
            }
        }
        val calendarId = appCalendarId()
            ?: run {
                Log.w(TAG, "upsert: no calendar available; event not created")
                return null
            }
        return try {
            context.contentResolver.insert(
                Events.CONTENT_URI,
                eventValues(title, description, startMs, endMs, rrule, location).apply {
                    put(Events.CALENDAR_ID, calendarId)
                },
            )?.let { uri ->
                ContentUris.parseId(uri).also {
                    Log.d(TAG, "inserted event id=$it on calendar=$calendarId")
                    writeUrlProperty(it, url)
                }
            }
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
        location: String,
    ): ContentValues = ContentValues().apply {
        put(Events.TITLE, title)
        put(Events.DESCRIPTION, description)
        // The location slot calendar apps render as "Add location"; cleared when the
        // reminder no longer carries one, so an edit removes it from the event too.
        if (location.isNotBlank()) put(Events.EVENT_LOCATION, location) else putNull(Events.EVENT_LOCATION)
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
     * The URL rides on the ExtendedProperties table: CalendarContract has no URL
     * column on Events (verified against EventsColumns in API 37), and Google
     * Calendar plus most CalDAV clients render the "website" property as the
     * event's link. Replace-in-place keeps repeated saves idempotent; an empty
     * url only clears. The provider rejects extended-property writes from ordinary
     * callers ("Only sync adapters may write using .../extendedproperties"), so the
     * URI carries the CALLER_IS_SYNCADAPTER marker for [ACCOUNT_TYPE] — legal here
     * because the event sits on that account's own calendar.
     */
    private fun writeUrlProperty(eventId: Long, url: String) {
        try {
            val extSyncUri = CalendarContract.ExtendedProperties.CONTENT_URI.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(Calendars.ACCOUNT_NAME, ACCOUNT_NAME)
                .appendQueryParameter(Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE)
                .build()
            context.contentResolver.delete(
                extSyncUri,
                "${CalendarContract.ExtendedProperties.EVENT_ID} = ? AND ${CalendarContract.ExtendedProperties.NAME} = ?",
                arrayOf(eventId.toString(), URL_PROPERTY),
            )
            if (url.isNotBlank()) {
                context.contentResolver.insert(
                    extSyncUri,
                    ContentValues().apply {
                        put(CalendarContract.ExtendedProperties.EVENT_ID, eventId)
                        put(CalendarContract.ExtendedProperties.NAME, URL_PROPERTY)
                        put(CalendarContract.ExtendedProperties.VALUE, url)
                    },
                )
                context.contentResolver.update(
                    ContentUris.withAppendedId(Events.CONTENT_URI, eventId).buildUpon()
                        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                        .appendQueryParameter(Calendars.ACCOUNT_NAME, ACCOUNT_NAME)
                        .appendQueryParameter(Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE)
                        .build(),
                    ContentValues().apply { put(Events.HAS_EXTENDED_PROPERTIES, 1) },
                    null,
                    null,
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "writeUrlProperty(event=$eventId) failed", e)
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
     * Creates the silent local account — type declared by [CalendarAuthenticatorService] —
     * and its one owner-level calendar whenever [appCalendarId] finds none: the standard
     * home for every mirrored event, on any device regardless of real accounts. Its
     * calendar rows are written through the sync-adapter URI because we are that account's
     * declared adapter (see CalendarSyncService); the same marker legitimises the
     * extended-property writes in [writeUrlProperty]. Self-heals a user-deleted calendar.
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
        const val URL_PROPERTY = "website"
    }
}
