package com.bence.remindme.data

import android.content.Context
import androidx.room.withTransaction
import com.bence.remindme.domain.NextTrigger
import com.bence.remindme.notifications.Notifier
import com.bence.remindme.notifications.ReminderScheduler
import com.bence.remindme.widget.ReminderWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Single owner of every write. Invariants:
 * - Room is the source of truth; AlarmManager, notifications and the widget are caches.
 * - Any state change recomputes [Reminder.nextTriggerAt] via [NextTrigger] and re-arms the alarm.
 */
class RemindMeRepository(
    private val context: Context,
    private val db: RemindMeDatabase,
    private val scheduler: ReminderScheduler,
) {
    private val reminders = db.reminderDao()
    private val lists = db.listDao()

    // region reads

    fun observeUpcoming() = reminders.observeUpcoming()
    fun observeCompleted() = reminders.observeCompleted()
    fun observeLists() = lists.observeAll()
    suspend fun upcomingSnapshot(limit: Int) = reminders.upcoming(limit)

    // endregion

    // region mutations

    /** First-run seed so there is always at least one list to attach reminders to. */
    suspend fun ensureDefaultList() = io {
        if (lists.all().isEmpty()) lists.insert(ReminderList(name = "Reminders"))
    }

    suspend fun save(reminder: Reminder): Long = io {
        val next = if (reminder.done) null else NextTrigger.compute(reminder, ZonedDateTime.now())
        // An explicit editor save always yields a real reminder: saving a "Scheduled"
        // preview promotes it (it keeps its time, gains a real alarm, and the owner
        // immediately re-derives a fresh preview below).
        val promotedFrom = reminder.mirrorOf
        val stored = reminder.copy(nextTriggerAt = next, snoozedUntil = null, mirrorOf = null)
        val id = if (stored.id == 0L) reminders.insert(stored)
        else {
            reminders.update(stored)
            stored.id
        }
        scheduler.cancel(id)
        if (next != null) scheduler.schedule(stored.copy(id = id))
        syncMirror(id)
        promotedFrom?.let { syncMirror(it) }
        refreshWidget()
        id
    }

    suspend fun complete(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        if (r.mirrorOf != null) {
            // Completing a preview consumes it: derived data is deleted rather than
            // done-flagged; the owner re-derives a fresh preview on its next write.
            reminders.delete(r)
            mirrorLock.withLock { pruneScheduled() }
            refreshWidget()
            return@io
        }
        reminders.update(r.copy(done = true, nextTriggerAt = null, snoozedUntil = null))
        scheduler.cancel(id)
        Notifier.dismiss(context, id)
        mirrorLock.withLock {
            reminders.deleteMirrorsOf(id)
            pruneScheduled()
        }
        refreshWidget()
    }

    /** Un-complete: back to upcoming, next trigger recomputed and alarm re-armed. */
    suspend fun restore(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        if (r.mirrorOf != null) return@io // previews are never "completed", nothing to restore
        val next = NextTrigger.compute(r, ZonedDateTime.now())
        val stored = r.copy(done = false, nextTriggerAt = next, snoozedUntil = null)
        reminders.update(stored)
        scheduler.cancel(id)
        if (next != null) scheduler.schedule(stored)
        syncMirror(id)
        refreshWidget()
    }

    suspend fun snooze(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        val at = System.currentTimeMillis() + SNOOZE_MINUTES * 60_000L
        val updated = r.copy(nextTriggerAt = at, snoozedUntil = at)
        reminders.update(updated)
        scheduler.schedule(updated)
        Notifier.dismiss(context, id)
        syncMirror(id)
        refreshWidget()
    }

    /** Called by [com.bence.remindme.notifications.ReminderReceiver] when an alarm fires. */
    suspend fun fire(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        if (r.mirrorOf != null) return@io // previews never fire; belt on the braces
        Notifier.showReminder(context, r)
        val next = NextTrigger.compute(r.copy(snoozedUntil = null), ZonedDateTime.now())
        if (next == null) {
            reminders.update(r.copy(done = true, nextTriggerAt = null, snoozedUntil = null))
        } else {
            reminders.updateNextTrigger(id, next)
            scheduler.schedule(r.copy(nextTriggerAt = next))
        }
        syncMirror(id)
        refreshWidget()
    }

    suspend fun delete(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        scheduler.cancel(id)
        reminders.delete(r)
        mirrorLock.withLock {
            reminders.deleteMirrorsOf(id)
            pruneScheduled()
        }
        Notifier.dismiss(context, id)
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
            )
            val newId = lists.insert(copy)
            val order = all.toMutableList()
            order.add(order.indexOfFirst { it.id == id } + 1, copy.copy(id = newId))
            order.forEachIndexed { i, l -> lists.setPosition(l.id, i) }
            val now = ZonedDateTime.now()
            // Mirrors are derived data — never copy them (their owners get fresh ones).
            reminders.all().filter { it.listId == id && it.mirrorOf == null }.forEach { r ->
                val next = if (r.done) null else NextTrigger.compute(r, now)
                val saved = r.copy(id = 0, listId = newId, nextTriggerAt = next)
                val newRid = reminders.insert(saved)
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

    /** Persist a Move: ids in their new top-to-bottom order. */
    suspend fun reorderLists(orderedIds: List<Long>) = io {
        db.withTransaction {
            lists.all().forEach { l ->
                val i = orderedIds.indexOf(l.id)
                if (i >= 0) lists.setPosition(l.id, i)
            }
        }
    }

    suspend fun deleteList(list: ReminderList) = io {
        mirrorLock.withLock {
            reminders.all().filter { it.listId == list.id }.forEach {
                scheduler.cancel(it.id)
                reminders.delete(it)
                reminders.deleteMirrorsOf(it.id) // previews of these owners live in "Scheduled"
                Notifier.dismiss(context, it.id)
            }
            pruneScheduled()
        }
        lists.delete(list)
        refreshWidget()
    }

    /** The list holding next-occurrence previews; created on first use and re-created
     *  if the user deleted or renamed it. */
    private suspend fun ensureScheduledList(): Long {
        val all = lists.all()
        all.firstOrNull { it.name == SCHEDULED_LIST }?.let { return it.id }
        val pos = (all.maxOfOrNull { it.position } ?: -1) + 1
        return lists.insert(ReminderList(name = SCHEDULED_LIST, position = pos))
    }

    /** Drop the auto-created "Scheduled" group once it holds nothing. Caller holds [mirrorLock]. */
    private suspend fun pruneScheduled() {
        lists.all().firstOrNull { it.name == SCHEDULED_LIST }?.takeIf {
            reminders.countInList(it.id) == 0
        }?.let { lists.delete(it) }
    }

    // Serializes preview read-modify-writes: fire() runs on its own scope and can race
    // a user save; without this both could insert a mirror for the same owner.
    private val mirrorLock = Mutex()

    /**
     * Keep the inert "Scheduled" preview for repeating reminder [ownerId]: the occurrence
     * AFTER its current [Reminder.nextTriggerAt], produced by running [NextTrigger.compute]
     * once more with that instant as "now". Previews never arm alarms (enforced in
     * [ReminderScheduler.schedule]) and never advance on their own — every owner write
     * re-derives them; a non-repeating or completed owner has none. Callers must already
     * be on the IO dispatcher.
     */
    private suspend fun syncMirror(ownerId: Long) = mirrorLock.withLock {
        val r = reminders.byId(ownerId) ?: return@withLock
        val existing = reminders.mirrorOf(ownerId)
        val after = if (r.done || r.repeat == RepeatPreset.NONE || r.nextTriggerAt == null) null
        else NextTrigger.compute(
            r,
            Instant.ofEpochMilli(r.nextTriggerAt).atZone(ZoneId.of(r.zoneId)),
        )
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
        val now = ZonedDateTime.now()
        reminders.all().filter { !it.done && it.mirrorOf == null }.forEach { r ->
            NextTrigger.compute(r, now)?.let { next ->
                reminders.updateNextTrigger(r.id, next)
                scheduler.schedule(r.copy(nextTriggerAt = next))
            }
            if (r.repeat != RepeatPreset.NONE) syncMirror(r.id)
        }
        mirrorLock.withLock { pruneScheduled() } // heal any list left empty by a crash/older build
        refreshWidget()
    }

    // endregion

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun refreshWidget() {
        // Repainting a widget must never break a data mutation, so failures are swallowed.
        widgetScope.launch {
            try {
                ReminderWidget.updateAll(context)
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        const val SNOOZE_MINUTES = 15L
        const val SCHEDULED_LIST = "Scheduled"
    }
}
