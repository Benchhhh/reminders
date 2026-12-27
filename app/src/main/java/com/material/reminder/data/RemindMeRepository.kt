package com.material.reminder.data

import android.content.Context
import androidx.room.withTransaction
import com.material.reminder.domain.NextTrigger
import com.material.reminder.notifications.Notifier
import com.material.reminder.notifications.ReminderScheduler
import com.material.reminder.widget.WidgetRefresh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.ZonedDateTime

/**
 * Single owner of every write. Invariants:
 * - Room is the source of truth; AlarmManager, notifications and the widget are caches.
 * - Non-repeating reminders are single items: their [Reminder.nextTriggerAt] comes from
 *   the wall-clock plan via [NextTrigger].
 * - Repeating reminders are instance groups ([Reminder.groupId]): exactly one live
 *   instance at a time; each next instance is chained forward from the checked-off
 *   instance's own date ([NextTrigger.after] through [nextOccurrence]), never from the
 *   wall clock, and the series ends at [Reminder.endsAt].
 */
class RemindMeRepository(
    private val context: Context,
    private val db: RemindMeDatabase,
    private val scheduler: ReminderScheduler,
) {
    private val reminders = db.reminderDao()
    private val lists = db.listDao()

    // The "Event" mirror into the system calendar (see [CalendarEvents]).
    private val calendarEvents = CalendarEvents(context)

    // region reads

    fun observeUpcoming() = reminders.observeUpcoming()
    fun observeCompleted() = reminders.observeCompleted()
    /** Bounded "recently deleted" feed for the Deleted section. */
    fun observeDeleted(limit: Int = 100) = reminders.observeDeleted(limit)
    fun observeLists() = lists.observeAll()
    suspend fun upcomingSnapshot(limit: Int) = reminders.upcoming(limit)

    /** Whole-collection snapshots for the configurable home-screen widget. */
    suspend fun activeAllSnapshot(): List<Reminder> = reminders.activeAll()
    suspend fun activeInListSnapshot(listId: Long): List<Reminder> = reminders.activeInList(listId)
    suspend fun listNameSnapshot(listId: Long): String? = lists.name(listId)
    suspend fun reminderSnapshot(id: Long): Reminder? = reminders.byId(id)

    /** Badge accent for widget composition (mirrors [listNameSnapshot]'s single-row read). */
    suspend fun listColorIndexSnapshot(listId: Long): Int? = lists.colorIndex(listId)

    /** Observed widget sources: a running session recomposes when these emit (WidgetData.observe). */
    fun observeActiveAll() = reminders.observeActiveAll()
    fun observeActiveInList(listId: Long) = reminders.observeActiveInList(listId)

    // endregion

    // region mutations

    /** First-run seed so there is always at least one list to attach reminders to. */
    suspend fun ensureDefaultList() = io {
        if (lists.all().isEmpty()) lists.insert(ReminderList(name = DEFAULT_LIST))
    }

    /**
     * The row the editor should actually open: a "Scheduled" preview opens the series
     * owner it mirrors, so tapping a preview configures the real repeating series
     * instead of promoting the copy.
     */
    suspend fun editTarget(id: Long): Reminder? = io {
        val r = reminders.byId(id) ?: return@io null
        r.mirrorOf?.let { reminders.byId(it) } ?: r
    }

    /** Raw row lookup for notification plumbing (urgent dismiss → live hand-off). */
    suspend fun reminderById(id: Long): Reminder? = io { reminders.byId(id) }

    suspend fun save(reminder: Reminder): Long = io {
        // localTime == 0 is the editor's "no date and no time picked" sentinel:
        // the reminder is stored without a trigger — no alarm, no notification.
        val next = if (reminder.done || reminder.localTime <= 0L) null
        else NextTrigger.compute(reminder, ZonedDateTime.now())
        // An explicit editor save always yields a real reminder: saving a "Scheduled"
        // preview promotes it (it keeps its time, gains a real alarm, and the owner
        // immediately re-derives a fresh preview below).
        val promotedFrom = reminder.mirrorOf
        // The editor's "Event" request rides on calendarEventId: NULL = no event,
        // -1 = create one on this save, id > 0 = keep/refresh that event. Only NULL
        // or a real event id ever reaches the row.
        val prev = if (reminder.id != 0L) reminders.byId(reminder.id) else null
        val incomingEvent = reminder.calendarEventId
        val priorEvent = prev?.calendarEventId?.takeIf { it > 0L }
        val keepEventId = when {
            incomingEvent != null && incomingEvent > 0L -> incomingEvent
            incomingEvent == -1L -> priorEvent
            else -> null
        }
        var stored = reminder.copy(
            nextTriggerAt = next,
            snoozedUntil = null,
            mirrorOf = null,
            calendarEventId = keepEventId,
        )
        // The "Scheduled" group is system-hosted: a real reminder living there shows
        // up right next to its own preview (duplicate rows). Redirect to a normal group.
        val host = scheduledHostId()
        if (host != null && stored.listId == host) {
            stored = stored.copy(listId = normalListTarget()
                ?: lists.insert(ReminderList(name = DEFAULT_LIST)))
        }
        // Auto-delete countdown survives editor round-trips: the editor never carries
        // completedAt, so an edit of a completed row keeps its original timestamp;
        // un-completing through the editor clears it like restore() does.
        if (stored.completedAt == null && stored.id != 0L) {
            // Newly completed via the editor (prev not done): START the auto-delete
            // countdown now; an edit of an already-completed row keeps prev.completedAt.
            stored = stored.copy(
                completedAt = if (stored.done) prev?.completedAt ?: System.currentTimeMillis() else null,
            )
        }
        val id = if (stored.id == 0L) reminders.insert(stored)
        else {
            reminders.update(stored)
            stored.id
        }
        // A repeating row saved without a group becomes the root of its own instance group.
        if (stored.repeat != RepeatPreset.NONE && stored.groupId == null) {
            reminders.setGroupId(id, id)
        }
        // Keep the calendar mirror in step with the row that was just written: the
        // event anchors on the armed trigger, else on the picked wall-clock instant
        // (a fired/past row still mirrors to a real — if historical — event).
        if (incomingEvent == null) {
            priorEvent?.let { calendarEvents.delete(it) }
        } else {
            val finalRow = stored.copy(id = id)
            val start = finalRow.nextTriggerAt
                ?: finalRow.localTime.takeIf { it > 0L }?.let {
                    NextTrigger.wallClock(finalRow).atZone(ZoneId.of(finalRow.zoneId))
                        .toInstant().toEpochMilli()
                }
            val event = if (start != null) {
                calendarEvents.upsert(
                    keepEventId,
                    finalRow.title,
                    finalRow.notes,
                    start,
                    start + EVENT_LENGTH_MS,
                    rruleFor(finalRow),
                    finalRow.location,
                    finalRow.url,
                )
            } else {
                null
            }
            if (event != null && event != keepEventId) reminders.setCalendarEventId(id, event)
            if (event == null && keepEventId == null) priorEvent?.let { calendarEvents.delete(it) }
        }
        scheduler.cancel(id)
        if (next != null) scheduler.schedule(stored.copy(id = id))
        syncMirror(id)
        promotedFrom?.let { syncMirror(it) }
        refreshWidget()
        id
    }

    /**
     * Completing a reminder. Repeating reminders are instance groups: ticking the row
     * checks off that ONE occurrence — it lands in the completed section keeping the
     * date it was due at — and the next instance of the group takes its place, dated
     * by chaining the pattern forward from the checked instance (not from the wall
     * clock). The chain stops once an occurrence would fall past the group's end date
     * or the group is deleted. The DB writes happen in one transaction so a crash can
     * never leave a completed instance without its successor.
     */
    suspend fun complete(id: Long) = io {
        var r = reminders.byId(id) ?: return@io
        if (r.done) return@io // double-tap / notification+tap race: one completion only
        if (r.mirrorOf != null) {
            // Completing a "Scheduled" preview completes the schedule it belongs to;
            // the preview is never consumed and the Scheduled group never empties out.
            r = reminders.byId(r.mirrorOf) ?: return@io
        }
        if (r.repeat != RepeatPreset.NONE) {
            val group = r.groupId ?: r.id
            val occurredAt = r.nextTriggerAt ?: System.currentTimeMillis()
            val now = System.currentTimeMillis()
            var child: Reminder? = null
            db.withTransaction {
                if (r.groupId == null) reminders.setGroupId(r.id, r.id)
                reminders.update(
                    r.copy(
                        done = true,
                        nextTriggerAt = occurredAt,
                        snoozedUntil = null,
                        groupId = group,
                        completedAt = now,
                        // A tick is a tombstone for the Completed list: every row in
                        // Completed may be undone back into the list it came from.
                        deletedAt = now,
                    ),
                )
                reminders.deleteMirrorsOf(r.id)
                val next = nextOccurrence(r.copy(groupId = group), occurredAt)
                if (next != null) {
                    val proto = r.copy(
                        id = 0,
                        done = false,
                        nextTriggerAt = next,
                        snoozedUntil = null,
                        mirrorOf = null,
                        spawnedFrom = r.id,
                        groupId = group,
                        completedAt = null,
                        // A calendar event belongs to the row the user edited;
                        // auto-spawned successors never inherit it.
                        calendarEventId = null,
                    )
                    child = proto.copy(id = reminders.insert(proto))
                }
            }
            scheduler.cancel(r.id)
            Notifier.dismiss(context, r.id)
            val c = child
            if (c != null) {
                scheduler.schedule(c)
                syncMirror(c.id)
            } else {
                // Series ended (end date passed): nothing pending, so no preview.
                mirrorLock.withLock { pruneScheduled() }
            }
            refreshWidget()
            return@io
        }
        // One-shot: done, drop its preview row, then retire the group if now empty.
        // nextTriggerAt is deliberately KEPT as the scheduled instant — every pending/
        // arming query filters done = 0, so the stale value can never fire; it lets the
        // Completed section keep showing what the reminder was scheduled for (matches
        // the repeat branch above, which pins nextTriggerAt = occurredAt).
        val now = System.currentTimeMillis()
        reminders.update(r.copy(done = true, snoozedUntil = null, completedAt = now, deletedAt = now))
        disarm(r.id)
        mirrorLock.withLock {
            reminders.deleteMirrorsOf(r.id)
            pruneScheduled()
        }
        refreshWidget()
    }

    /**
     * Un-complete. Repeating groups: the unticked instance re-enters the group at its
     * own (chronological) position and takes over from whatever row the group currently
     * shows as next up — the current active instance is retired so the group always has
     * exactly one live item. Later occurrences are not pre-generated: they are chained
     * forward again from the re-entered instance as the user ticks through. One-shots:
     * back to upcoming with their trigger recomputed and the alarm re-armed.
     */
    suspend fun restore(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        if (!r.done) return@io // only completed rows can re-enter; guards double races
        if (r.mirrorOf != null) return@io // previews are never completed; nothing to restore
        // Completed rows carry deletedAt from the tick on (see complete()); leaving it
        // in place would pin the row in Deleted forever.
        val unTicked = r.copy(done = false, deletedAt = null)
        if (r.repeat != RepeatPreset.NONE) {
            val group = r.groupId ?: r.id
            // The completed row kept its instance date; that IS its position in the
            // group's timeline. (Pre-group rows may have lost it — fall back to the
            // wall-clock projection, exactly like the old behavior.)
            val due = r.nextTriggerAt ?: NextTrigger.compute(r, ZonedDateTime.now())
            val stored = unTicked.copy(nextTriggerAt = due, snoozedUntil = null, groupId = group, completedAt = null)
            // Sibling surgery + reactivation in ONE transaction: a crash midway
            // must never leave the repeat group with zero live instances
            // (same hazard complete() guards).
            db.withTransaction {
                if (r.groupId == null) reminders.setGroupId(r.id, r.id)
                reminders.activeInstances(group).filter { it.id != r.id }.forEach { other ->
                    scheduler.cancel(other.id)
                    Notifier.dismiss(context, other.id)
                    reminders.deleteMirrorsOf(other.id)
                    other.calendarEventId?.takeIf { cid -> cid > 0L }?.let { cid -> calendarEvents.delete(cid) }
                    reminders.delete(other)
                }
                reminders.update(stored)
            }
            scheduler.cancel(id)
            // A re-entered past occurrence shows as overdue; only future dates arm alarms.
            if (due != null && due > System.currentTimeMillis()) scheduler.schedule(stored)
            syncMirror(id)
            refreshWidget()
            return@io
        }
        val next = NextTrigger.compute(r, ZonedDateTime.now())
        val stored = unTicked.copy(nextTriggerAt = next, snoozedUntil = null, completedAt = null)
        reminders.update(stored)
        scheduler.cancel(id)
        if (next != null) scheduler.schedule(stored)
        syncMirror(id)
        refreshWidget()
    }

    /**
     * Auto-delete sweep: removes each completed reminder whose individual countdown
     * ([Reminder.completedAt], started when it was checked off) has passed [cutoff]
     * — the cutoff an [AutoDeleteWindow] computes for "now". Rows never completed, or
     * un-completed since (timestamp cleared), are exempt; each survivor keeps its own
     * clock. Returns the number deleted.
     */
    suspend fun pruneExpiredCompleted(cutoff: Long): Int = io {
        val expired = reminders.expiredCompleted(cutoff)
        if (expired.isEmpty()) return@io 0
        expired.forEach { r ->
            disarm(r.id) // completed rows are already disarmed; defensive
            r.calendarEventId?.takeIf { cid -> cid > 0L }?.let { cid -> calendarEvents.delete(cid) }
            reminders.delete(r)
            reminders.deleteMirrorsOf(r.id)
        }
        mirrorLock.withLock { pruneScheduled() }
        refreshWidget()
        expired.size
    }

    /**
     * Auto-clear sweep for the Deleted section: hard-removes each tombstone whose
     * [Reminder.deletedAt] stamp has passed [cutoff] — the cutoff an
     * [AutoClearDeletedWindow] computes for "now". Same full cleanup as [delete];
     * tombstones are already disarmed and calendar-detached from [softDelete], the
     * per-row calls here stay defensive. Returns the number purged.
     */
    suspend fun pruneExpiredDeleted(cutoff: Long): Int = io {
        val expired = reminders.expiredDeleted(cutoff)
        if (expired.isEmpty()) return@io 0
        expired.forEach { r ->
            disarm(r.id)
            r.calendarEventId?.takeIf { cid -> cid > 0L }?.let { cid -> calendarEvents.delete(cid) }
            reminders.delete(r)
            reminders.deleteMirrorsOf(r.id)
        }
        mirrorLock.withLock { pruneScheduled() }
        refreshWidget()
        expired.size
    }

    /**
     * Manual "Clear lists" action (Settings → General): empties the Completed list,
     * the Deleted list, or [ClearScope.BOTH] — every row in the chosen section(s)
     * goes, no age condition, same per-row cleanup as the auto sweeps. This is the
     * only user-facing path that hard-deletes tombstones without waiting for
     * [AutoClearDeletedWindow]. Returns the number removed.
     */
    suspend fun clearLists(scope: ClearScope): Int = io {
        val doomed = reminders.all().filter { r ->
            when (scope) {
                // v16 true completions carry deletedAt = completedAt; only rows with a
                // distinct Deleted stamp (or active deletes) belong to the Deleted scope.
                ClearScope.COMPLETED -> r.done && (r.deletedAt == null || r.deletedAt == r.completedAt)
                ClearScope.DELETED -> r.deletedAt != null &&
                    (!r.done || r.completedAt == null || r.deletedAt != r.completedAt)
                ClearScope.BOTH -> r.done || r.deletedAt != null
            }
        }
        if (doomed.isEmpty()) return@io 0
        doomed.forEach { r ->
            disarm(r.id)
            r.calendarEventId?.takeIf { cid -> cid > 0L }?.let { cid -> calendarEvents.delete(cid) }
            reminders.delete(r)
            reminders.deleteMirrorsOf(r.id)
        }
        mirrorLock.withLock { pruneScheduled() }
        refreshWidget()
        doomed.size
    }

    suspend fun snooze(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        if (r.mirrorOf != null) return@io // previews never arm alarms
        if (r.done) return@io // notification outlived the Done action: re-snoozing revives it
        val at = System.currentTimeMillis() + SNOOZE_MINUTES * 60_000L
        if (r.endsAt != null && at > r.endsAt) {
            // Series already ended: drop the notification, do not re-arm past the end.
            Notifier.dismiss(context, id)
            return@io
        }
        val updated = r.copy(nextTriggerAt = at, snoozedUntil = at)
        reminders.update(updated)
        scheduler.schedule(updated)
        Notifier.dismiss(context, id)
        syncMirror(id)
        refreshWidget()
    }

    /** Called by [com.material.reminder.notifications.ReminderReceiver] when an alarm fires. */
    suspend fun fire(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        if (r.mirrorOf != null) return@io // previews never fire; belt on the braces
        if (r.done) return@io // alarm raced a completion: never notify for a done row
        Notifier.showReminder(context, r)
        if (r.repeat == RepeatPreset.NONE) {
            val next = NextTrigger.compute(r.copy(snoozedUntil = null), ZonedDateTime.now())
            if (next == null) {
                // The due moment has passed and the notification is out. The row is
                // deliberately left UNCOMPLETED with its fired trigger: it sorts to the
                // top of the group as a red "Overdue · …" item and only the user's
                // checkbox moves it to completed. (This used to auto-complete at due
                // time — the bug: the notification and the checkmark appeared together.)
            } else {
                reminders.updateNextTrigger(id, next)
                scheduler.schedule(r.copy(nextTriggerAt = next))
            }
        } else {
            // Chain catch-up: step forward from THIS instance's date (never skipping
            // ahead of what the user still has to tick off), past already-held dates,
            // and stop dead at the end date. A row that already carries a date chains
            // ONLY through the chain — falling back to the wall clock here would jump
            // past the end date.
            val next = catchUp(r, r.nextTriggerAt, System.currentTimeMillis())
            if (next == null) {
                // Series ran out while the phone was off: leave the last instance for
                // the user to tick off, but keep nothing armed.
                reminders.updateNextTrigger(id, null)
            } else {
                reminders.updateNextTrigger(id, next)
                scheduler.schedule(r.copy(nextTriggerAt = next))
            }
        }
        syncMirror(id)
        refreshWidget()
    }

    suspend fun delete(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        disarm(id)
        r.calendarEventId?.takeIf { cid -> cid > 0L }?.let { cid -> calendarEvents.delete(cid) }
        reminders.delete(r)
        mirrorLock.withLock {
            reminders.deleteMirrorsOf(id)
            pruneScheduled()
        }
        refreshWidget()
    }

    /**
     * User-facing delete: the row becomes a tombstone (`deletedAt` set) and lands in the
     * Deleted section, KEEPING its done flag and listId so [undelete] puts it back
     * exactly where it was. Everything live-only goes: alarm disarmed, notification
     * dismissed, calendar mirror removed (the reminder may come back; a stale event
     * would double-book), previews dropped. Hard purge stays in [delete] for the
     * auto-delete sweep.
     */
    suspend fun softDelete(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        if (r.deletedAt != null) return@io
        disarm(id)
        Notifier.dismiss(context, id)
        r.calendarEventId?.takeIf { cid -> cid > 0L }?.let { cid -> calendarEvents.delete(cid) }
        db.withTransaction {
            reminders.deleteMirrorsOf(id)
            reminders.update(
                r.copy(
                    deletedAt = System.currentTimeMillis(),
                    nextTriggerAt = null,
                    snoozedUntil = null,
                    calendarEventId = null,
                ),
            )
        }
        mirrorLock.withLock { pruneScheduled() }
        refreshWidget()
    }

    /** Take a tombstone out of Deleted: a completed row returns to Completed, an active
     *  one gets a fresh next trigger (the schedule clock resumes from NOW — an old
     *  instant is not replayed as a surprise alarm) and re-arms if it is in the future. */
    suspend fun undelete(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        if (r.deletedAt == null) return@io
        val restored = if (r.done) {
            r.copy(deletedAt = null)
        } else {
            val next = NextTrigger.compute(r, ZonedDateTime.now())
            r.copy(deletedAt = null, nextTriggerAt = next, snoozedUntil = null)
        }
        reminders.update(restored)
        if (!restored.done && restored.nextTriggerAt != null &&
            restored.nextTriggerAt > System.currentTimeMillis()
        ) {
            scheduler.schedule(restored)
        }
        syncMirror(id)
        refreshWidget()
    }

    suspend fun createList(name: String, colorIndex: Int = 0): Long = io {
        val pos = (lists.all().maxOfOrNull { it.position } ?: -1) + 1
        lists.insert(ReminderList(name = name, colorIndex = colorIndex, position = pos))
    }

    /** Save from the long-press menu's "Edit": rename + recolor in place. */
    suspend fun editList(id: Long, name: String, colorIndex: Int) = io {
        lists.rename(id, name, colorIndex)
    }

    /** Deep copy of a group — renamed with "(n)", slotted right below the original —
     *  plus every reminder it holds, with alarms armed for the copies. */
    suspend fun duplicateList(id: Long) = io {
        val dupIds = mutableListOf<Long>()
        db.withTransaction {
            val all = lists.all()
            val src = all.firstOrNull { it.id == id } ?: return@withTransaction
            val copy = src.copy(
                id = 0,
                name = nextDuplicateName(all.map { it.name }, src.name),
                pinned = false,
                // Only ONE list may ever host the previews; a copy is a plain user group.
                isSystem = false,
            )
            val newId = lists.insert(copy)
            val order = all.toMutableList()
            order.add(order.indexOfFirst { it.id == id } + 1, copy.copy(id = newId))
            order.forEachIndexed { i, l -> lists.setPosition(l.id, i) }
            val now = ZonedDateTime.now()
            // Mirrors are derived data — never copy them (their owners get fresh ones).
            reminders.all()
                .filter { it.listId == id && it.mirrorOf == null && it.deletedAt == null }
                .forEach { r ->
                val next = if (r.done) null else NextTrigger.compute(r, now)
                // A copy starts a brand-new group of its own — never shares the
                // original's instance chain.
                val saved = r.copy(
                    id = 0, listId = newId, nextTriggerAt = next, groupId = null, spawnedFrom = null,
                    // The original keeps its calendar event; the copy starts without one.
                    calendarEventId = null,
                )
                val newRid = reminders.insert(saved)
                if (saved.repeat != RepeatPreset.NONE) reminders.setGroupId(newRid, newRid)
                if (next != null) scheduler.schedule(saved.copy(id = newRid))
                if (saved.repeat != RepeatPreset.NONE) dupIds += newRid
            }
        }
        // Outside the transaction, so the mirror lock is never taken while holding a
        // SQLite write lock — every path keeps the same lock ordering.
        dupIds.forEach { syncMirror(it) }
        refreshWidget()
    }

    suspend fun setPinned(id: Long, pinned: Boolean) = io {
        lists.setPinned(id, pinned)
    }

    /** Persist a Move: ids in their new top-to-bottom order. Lists missing from
     *  [orderedIds] are appended, and every position is renumbered so gaps left by
     *  earlier partial writes heal themselves. */
    suspend fun reorderLists(orderedIds: List<Long>) = io {
        db.withTransaction {
            val all = lists.all()
            val known = orderedIds.filter { id -> all.any { it.id == id } }
            val order = known + all.filter { it.id !in known }.map { it.id }
            order.forEachIndexed { i, id -> lists.setPosition(id, i) }
        }
    }

    suspend fun deleteList(list: ReminderList) = io {
        mirrorLock.withLock {
            db.withTransaction {
                reminders.all().filter { it.listId == list.id }.forEach {
                    disarm(it.id)
                    it.calendarEventId?.takeIf { cid -> cid > 0L }?.let { cid -> calendarEvents.delete(cid) }
                    reminders.delete(it)
                    reminders.deleteMirrorsOf(it.id) // previews of these owners live in "Scheduled"
                }
                lists.delete(list)
            }
            pruneScheduled()
        }
        refreshWidget()
    }

    /** The list holding next-occurrence previews; created on first use and re-created
     *  if the user deleted or renamed it. */
    private suspend fun ensureScheduledList(): Long {
        scheduledHostId()?.let { return it }
        val pos = (lists.all().maxOfOrNull { it.position } ?: -1) + 1
        return lists.insert(ReminderList(name = SCHEDULED_LIST, position = pos, isSystem = true))
    }

    /** Drop the auto-created "Scheduled" group once it holds nothing. Caller holds [mirrorLock]. */
    private suspend fun pruneScheduled() {
        scheduledHostId()?.takeIf { reminders.countInList(it) == 0 }?.let { host ->
            lists.all().firstOrNull { l -> l.id == host }?.let { lists.delete(it) }
        }
    }

    /** Row id of the system-hosted "Scheduled" group, or null when it does not exist.
     *  Identity is the [ReminderList.isSystem] flag — never the display name. */
    private suspend fun scheduledHostId(): Long? =
        lists.all().firstOrNull { it.isSystem }?.id

    // Serializes preview read-modify-writes: fire() runs on its own scope and can race
    // a user save; without this both could insert a mirror for the same owner.
    private val mirrorLock = Mutex()

    /**
     * Moves real (non-preview) rows out of the system-hosted "Scheduled" group.
     * Pre-fix editors allowed creating reminders directly in it, which displayed the
     * item next to its own preview. Idempotent self-heal; runs on app start and boot.
     */
    suspend fun healScheduledHost() = io {
        val host = lists.all().firstOrNull { it.isSystem } ?: return@io
        val strays = reminders.all().filter { it.listId == host.id && it.mirrorOf == null }
        if (strays.isEmpty()) return@io
        val target = normalListTarget() ?: lists.insert(ReminderList(name = "Reminders"))
        strays.forEach {
            reminders.update(it.copy(listId = target))
            syncMirror(it.id) // its next occurrence keeps appearing under "Scheduled"
        }
        refreshWidget()
    }

    /** First sane group for a redirected reminder: 'Reminders', else lowest-id non-host. */
    private suspend fun normalListTarget(): Long? {
        val all = lists.all()
        return all.firstOrNull { it.name == "Reminders" && !it.isSystem }?.id
            ?: all.filter { !it.isSystem }.minByOrNull { it.id }?.id
    }

    /**
     * RFC 5545 recurrence rule mirroring the row's repeat schedule onto the calendar
     * event, so the whole series shows up ahead of time in any calendar app. UNTIL
     * carries [Reminder.endsAt] (the inclusive end-of-series instant) so the series
     * ends exactly when the app's end date says it does. MONTHLY keeps the plain day
     * anchor: the app clamps e.g. "31st" into short months while a calendar client
     * skips them — RFC 5545 cannot express the clamp. Null = no rule (non-repeating
     * or broken repeat parameters).
     */
    private fun rruleFor(r: Reminder): String? {
        val freq = when (r.repeat) {
            RepeatPreset.NONE -> return null
            RepeatPreset.DAILY -> "FREQ=DAILY"
            RepeatPreset.WEEKDAYS -> "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"
            RepeatPreset.WEEKENDS -> "FREQ=WEEKLY;BYDAY=SA,SU"
            RepeatPreset.WEEKLY ->
                if (r.repeatAnchor < 1 || r.repeatAnchor > 7) null
                else "FREQ=WEEKLY;BYDAY=${DAY_ABBR[r.repeatAnchor - 1]}"
            RepeatPreset.MONTHLY ->
                if (r.repeatAnchor < 1 || r.repeatAnchor > 31) null
                else "FREQ=MONTHLY;BYMONTHDAY=${r.repeatAnchor}"
            RepeatPreset.YEARLY ->
                if (NextTrigger.yearMonth(r.repeatAnchor) !in 1..12 ||
                    NextTrigger.yearDay(r.repeatAnchor) !in 1..31
                ) null
                else "FREQ=YEARLY;BYMONTH=${NextTrigger.yearMonth(r.repeatAnchor)};BYMONTHDAY=${NextTrigger.yearDay(r.repeatAnchor)}"
            RepeatPreset.CUSTOM -> {
                val days = (1..7).filter { r.repeatAnchor and (1 shl (it - 1)) != 0 }
                    .joinToString(",") { DAY_ABBR[it - 1] }
                if (days.isEmpty()) null else "FREQ=WEEKLY;BYDAY=$days"
            }
        } ?: return null
        val until = r.endsAt?.let { "UNTIL=" + RRULE_UTC.format(Instant.ofEpochMilli(it)) }
        return listOfNotNull(freq, until).joinToString(";")
    }

    /**
     * Next occurrence of group [r]'s pattern strictly after [baseAt] (epoch-milli),
     * derived by chain arithmetic from that instant — never from the wall clock. Dates
     * the group already holds (completed or active instances) are skipped so the
     * timeline never duplicates an occurrence, and the search stops once [Reminder.endsAt]
     * is passed. Null = the group has no further instance (series over / non-repeating).
     */
    private suspend fun nextOccurrence(r: Reminder, baseAt: Long): Long? {
        if (r.repeat == RepeatPreset.NONE) return null
        var candidate = NextTrigger.after(r, baseAt)
        while (candidate != null) {
            val c = candidate
            if (r.endsAt != null && c > r.endsAt) return null
            if (reminders.occurrenceCount(r.groupId ?: r.id, c) == 0) return c
            candidate = NextTrigger.after(r, c)
        }
        return null
    }

    /**
     * Keep the inert "Scheduled" preview for repeating reminder [ownerId]: it mirrors the
     * owner's CURRENTLY pending [Reminder.nextTriggerAt] verbatim, so the Scheduled row
     * always shows the date of the next upcoming occurrence — including right after a
     * completion swap, where the fresh instance's trigger is what the preview re-derives
     * to. Previews never arm alarms (enforced in [ReminderScheduler.schedule]) and never
     * advance on their own — every owner write re-derives them; a non-repeating or
     * completed owner has none. Callers must already be on the IO dispatcher.
     */
    private suspend fun syncMirror(ownerId: Long) = mirrorLock.withLock {
        val r = reminders.byId(ownerId) ?: return@withLock
        val existing = reminders.mirrorOf(ownerId)
        // Defensive: an owner living inside the host group would duplicate itself
        // (itself + its own preview). healScheduledHost relocates such rows at launch;
        // until then keep the host showing only the real row and drop the preview.
        val hostId = lists.all().firstOrNull { it.isSystem }?.id
        if (hostId != null && r.listId == hostId) {
            existing?.let { m ->
                scheduler.cancel(m.id)
                reminders.delete(m)
            }
            return@withLock
        }
        val after = if (r.done || r.repeat == RepeatPreset.NONE) null else r.nextTriggerAt
        if (after == null) {
            existing?.let { reminders.delete(it) }
            pruneScheduled()
            return@withLock
        }
        val listId = ensureScheduledList()
        if (existing != null) {
            reminders.update(
                existing.copy(
                    title = r.title, notes = r.notes, listId = listId, localTime = after,
                    zoneId = r.zoneId, nextTriggerAt = after, snoozedUntil = null, done = false,
                ),
            )
        } else {
            reminders.insert(
                Reminder(
                    title = r.title, notes = r.notes, listId = listId, localTime = after,
                    zoneId = r.zoneId, nextTriggerAt = after, mirrorOf = ownerId,
                ),
            )
        }
    }

    /** Rebuild pass after boot — idempotent. */
    suspend fun rescheduleAll() = io {
        healScheduledHost()
        val now = ZonedDateTime.now()
        val nowMs = now.toInstant().toEpochMilli()
        // Deleted tombstones stay parked: never re-arm or reschedule them.
        reminders.all().filter { !it.done && it.mirrorOf == null && it.deletedAt == null }.forEach { r ->
            var next = NextTrigger.compute(r, now)
            if (r.repeat != RepeatPreset.NONE) {
                // Same chain catch-up as fire(): advance instance-by-instance from the
                // stored date; stop at the end date instead of jumping past it. A row
                // already disarmed to NULL is an ENDED series — the wall-clock
                // projection must not resurrect it.
                next = r.nextTriggerAt?.let { start ->
                    // Fast-forward the obvious gap first (a DAILY series after months
                    // off would otherwise run thousands of occurrence-count queries):
                    // start the walk at the wall-clock projection's beat, then walk
                    // the chain from there so dedup and the endsAt clamp still apply.
                    val jump = NextTrigger.compute(r, now)?.let { w -> if (w > nowMs) nowMs else w }
                    var e: Long? = maxOf(start, jump ?: start)
                    var steps = 0
                    while (e != null && e <= nowMs && steps < 400) {
                        e = nextOccurrence(r, e)
                        steps++
                    }
                    e
                }
            }
            if (next != null) {
                reminders.updateNextTrigger(r.id, next)
                scheduler.schedule(r.copy(nextTriggerAt = next))
            } else if (r.repeat != RepeatPreset.NONE) {
                reminders.updateNextTrigger(r.id, null) // series ended while the phone was off
            }
            if (r.repeat != RepeatPreset.NONE) syncMirror(r.id)
        }
        mirrorLock.withLock { pruneScheduled() } // heal any list left empty by a crash/older build
        refreshWidget()
    }

    // endregion

    /** Cancel a reminder's alarm and any live notification. */
    private fun disarm(id: Long) {
        scheduler.cancel(id)
        Notifier.dismiss(context, id)
    }

    /** Advance a repeating row instance-by-instance from [startMs] until its next
     *  trigger is past [nowMs]. Returns that trigger, or null when the series ends.
     *  A null [startMs] (a disarmed/ended series) stays null — the wall clock must
     *  not resurrect an ended series. Shared by [fire] and [rescheduleAll]. */
    private suspend fun catchUp(r: Reminder, startMs: Long?, nowMs: Long): Long? {
        var e = startMs
        while (e != null && e <= nowMs) e = nextOccurrence(r, e)
        return e
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun refreshWidget() {
        // Repainting a widget must never break a data mutation: the request is
        // fire-and-forget, coalesced and logged inside WidgetRefresh.
        WidgetRefresh.request(context)
    }

    /**
     * Undo for [toggleDeleted]'s move-to-Deleted: the row comes straight back to
     * Completed, so only a row the tick actually tombstoned returns. A row that
     * already had a stamp from the Deleted section itself (undelete's own job) is
     * left alone — it never left Completed, so there is nothing to undo.
     */
    suspend fun undoMoveToDeleted(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        // Only a row the tick actually moved (a Deleted stamp distinct from
        // completedAt) comes back; a true completion (deletedAt = completedAt) stays.
        if (!r.done || r.deletedAt == null || r.deletedAt == r.completedAt) return@io
        reminders.update(r.copy(deletedAt = null))
        syncMirror(id)
        refreshWidget()
    }

    /**
     * The Undo of the Deleted section's move-back: re-tombstone a row the user lifted
     * out of Deleted with its checkbox. Unlike [softDelete] this is a RE-STAMP only —
     * the row is already done, its list is unchanged, nothing to disarm or dismiss.
     * A row the user moved again meanwhile (newer deletedAt, or restored out of
     * Completed) is left alone: the snack was stale.
     */
    suspend fun redoMove(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        if (!r.done || r.deletedAt != null) return@io
        // Re-stamp with a fresh tombstone time: a null completedAt (legacy row) needs
        // no special case, and the row is back in Deleted where undo can lift it again.
        reminders.update(r.copy(deletedAt = System.currentTimeMillis()))
        syncMirror(id)
        refreshWidget()
    }

    companion object {
        const val SNOOZE_MINUTES = 15L
        const val SCHEDULED_LIST = "Scheduled"
        /** Name of the first-run list seeded when the database has no lists. */
        const val DEFAULT_LIST = "Reminders"
        /** Default duration of a mirrored calendar event: one hour. */
        const val EVENT_LENGTH_MS = 3_600_000L
        internal val DAY_ABBR = arrayOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
        internal val RRULE_UTC: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
    }
}
