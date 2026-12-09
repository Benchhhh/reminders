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
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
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
        val stored = reminder.copy(nextTriggerAt = next, snoozedUntil = null)
        val id = if (stored.id == 0L) reminders.insert(stored)
        else {
            reminders.update(stored)
            stored.id
        }
        scheduler.cancel(id)
        if (next != null) scheduler.schedule(stored.copy(id = id))
        refreshWidget()
        id
    }

    suspend fun complete(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        reminders.update(r.copy(done = true, nextTriggerAt = null, snoozedUntil = null))
        scheduler.cancel(id)
        Notifier.dismiss(context, id)
        refreshWidget()
    }

    /** Un-complete: back to upcoming, next trigger recomputed and alarm re-armed. */
    suspend fun restore(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        val next = NextTrigger.compute(r, ZonedDateTime.now())
        val stored = r.copy(done = false, nextTriggerAt = next, snoozedUntil = null)
        reminders.update(stored)
        scheduler.cancel(id)
        if (next != null) scheduler.schedule(stored)
        refreshWidget()
    }

    suspend fun snooze(id: Long, minutes: Long = SNOOZE_MINUTES) = io {
        val r = reminders.byId(id) ?: return@io
        val at = System.currentTimeMillis() + minutes * 60_000L
        val updated = r.copy(nextTriggerAt = at, snoozedUntil = at)
        reminders.update(updated)
        scheduler.schedule(updated)
        Notifier.dismiss(context, id)
        refreshWidget()
    }

    /** Called by [com.bence.remindme.notifications.ReminderReceiver] when an alarm fires. */
    suspend fun fire(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        Notifier.showReminder(context, r)
        val next = NextTrigger.compute(r.copy(snoozedUntil = null), ZonedDateTime.now())
        if (next == null) {
            reminders.update(r.copy(done = true, nextTriggerAt = null, snoozedUntil = null))
        } else {
            reminders.updateNextTrigger(id, next)
            scheduler.schedule(r.copy(nextTriggerAt = next))
        }
        refreshWidget()
    }

    suspend fun delete(id: Long) = io {
        val r = reminders.byId(id) ?: return@io
        scheduler.cancel(id)
        reminders.delete(r)
        Notifier.dismiss(context, id)
        refreshWidget()
    }

    suspend fun clearCompleted() = io {
        reminders.clearCompleted()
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
            reminders.all().filter { it.listId == id }.forEach { r ->
                val next = if (r.done) null else NextTrigger.compute(r, now)
                val saved = r.copy(id = 0, listId = newId, nextTriggerAt = next)
                val newRid = reminders.insert(saved)
                if (next != null) scheduler.schedule(saved.copy(id = newRid))
            }
        }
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
        reminders.all().filter { it.listId == list.id }.forEach {
            scheduler.cancel(it.id)
            reminders.delete(it)
            Notifier.dismiss(context, it.id)
        }
        lists.delete(list)
        refreshWidget()
    }

    /** Rebuild pass after boot / update / import — idempotent. */
    suspend fun rescheduleAll() = io {
        val now = ZonedDateTime.now()
        reminders.all().filter { !it.done }.forEach { r ->
            NextTrigger.compute(r, now)?.let { next ->
                reminders.updateNextTrigger(r.id, next)
                scheduler.schedule(r.copy(nextTriggerAt = next))
            }
        }
        refreshWidget()
    }

    // endregion

    // region manual JSON backup (driven by SAF pickers in the UI)

    suspend fun exportJson(): String = io {
        val listsJson = JSONArray()
        lists.all().forEach {
            listsJson.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("colorIndex", it.colorIndex)
            )
        }
        val remindersJson = JSONArray()
        reminders.all().forEach {
            remindersJson.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("notes", it.notes)
                    .put("listId", it.listId)
                    .put("localTime", it.localTime)
                    .put("zoneId", it.zoneId)
                    .put("repeat", it.repeat.name)
                    .put("repeatAnchor", it.repeatAnchor)
                    .put("done", it.done)
            )
        }
        JSONObject()
            .put("version", BACKUP_VERSION)
            .put("lists", listsJson)
            .put("reminders", remindersJson)
            .toString(2)
    }

    /** Replace-all restore: keeps "recover from this file" semantics predictable. */
    suspend fun importJson(json: String) = io {
        val root = JSONObject(json)
        val listsJson = root.optJSONArray("lists") ?: JSONArray()
        val remindersJson = root.optJSONArray("reminders") ?: JSONArray()

        reminders.all().forEach { scheduler.cancel(it.id) }
        reminders.clearAll()
        lists.clearAll()

        val idMap = HashMap<Long, Long>()
        for (i in 0 until listsJson.length()) {
            val o = listsJson.getJSONObject(i)
            idMap[o.getLong("id")] =
                lists.insert(ReminderList(name = o.getString("name"), colorIndex = o.optInt("colorIndex")))
        }
        for (i in 0 until remindersJson.length()) {
            val o = remindersJson.getJSONObject(i)
            val r = Reminder(
                title = o.getString("title"),
                notes = o.optString("notes"),
                listId = idMap[o.getLong("listId")] ?: 0L,
                localTime = o.getLong("localTime"),
                zoneId = o.getString("zoneId"),
                repeat = RepeatPreset.valueOf(o.optString("repeat", "NONE")),
                repeatAnchor = o.optInt("repeatAnchor", 1),
                done = o.optBoolean("done"),
            )
            val next = if (r.done) null else NextTrigger.compute(r, ZonedDateTime.now())
            reminders.insert(r.copy(nextTriggerAt = next))
        }
        rescheduleAll()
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
        const val BACKUP_VERSION = 1
        const val SNOOZE_MINUTES = 15L
    }
}
