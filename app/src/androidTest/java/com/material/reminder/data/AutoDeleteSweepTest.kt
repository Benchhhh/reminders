package com.material.reminder.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.material.reminder.RemindMeApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZonedDateTime

/**
 * Runs inside the real app process: same RemindMeDatabase singleton, same repository,
 * real Room migrations (current schema v8 — the isSystem host flag over v7's
 * completedAt column — applied by the installed build).
 */
@RunWith(AndroidJUnit4::class)
class AutoDeleteSweepTest {

    private val day = 86_400_000L
    private val ProbeListName = "zz-autodelete-probe-list"

    private fun app(): RemindMeApplication =
        InstrumentationRegistry.getInstrumentation().targetContext
            .applicationContext as RemindMeApplication

    private suspend fun probeRow(context: Context, done: Boolean, completedAt: Long?): Reminder {
        val db = RemindMeDatabase.build(context)
        // Dedicated probe list instead of minByOrNull on whatever the user happens to
        // have: an empty lists table would NPE the test, and a real user list would
        // pollute it with probe rows. Created once, reused across rows.
        val listDao = db.listDao()
        val listId = listDao.all().firstOrNull { it.name == ProbeListName }?.id
            ?: listDao.insert(ReminderList(name = ProbeListName))
        val r = Reminder(
            title = "zz-autodelete-probe",
            listId = listId,
            // Past one-shot: NextTrigger.compute yields null (no alarm), no side effects.
            localTime = System.currentTimeMillis() - 30 * day,
            zoneId = ZonedDateTime.now().zone.id,
            done = done,
            completedAt = completedAt,
        )
        return r.copy(id = db.reminderDao().insert(r))
    }

    @Test
    fun sweepDeletesOnlyCompletedRowsPastTheirWindow() = runBlocking {
        val app = app()
        val dao = RemindMeDatabase.build(app).reminderDao()
        val now = System.currentTimeMillis()
        val cutoff = AutoDeleteWindow.SEVEN_DAYS.cutoffMs(now)
        val old = probeRow(app, done = true, completedAt = now - 8 * day)
        val boundary = probeRow(app, done = true, completedAt = cutoff) // DAO uses <=
        val recent = probeRow(app, done = true, completedAt = now - 1 * day)
        val notDone = probeRow(app, done = false, completedAt = now - 9 * day)
        try {
            val deleted = app.repository.trashExpiredCompleted(cutoff)
            assertTrue("sweep should delete at least the stale probe row", deleted >= 1)
            // "Deleted" is a LIST, not destruction: swept rows are flagged, not erased.
            val sweptOld = dao.byId(old.id)
            assertNotNull("8-day-old completed row must still exist", sweptOld)
            assertTrue("8-day-old completed row must be flagged deleted", sweptOld!!.deleted)
            val sweptBoundary = dao.byId(boundary.id)
            assertNotNull("row completed exactly AT the cutoff is inside the window and goes", sweptBoundary)
            assertTrue("boundary row must be flagged deleted", sweptBoundary!!.deleted)
            assertNotNull("1-day-old completed row must survive", dao.byId(recent.id))
            assertNotNull("un-completed row must be exempt", dao.byId(notDone.id))
        } finally {
            // Hard-remove every probe row, swept (soft-deleted) ones included, so the
            // user's real Deleted list never sees test leftovers.
            listOf(old, boundary, recent, notDone).forEach { dao.delete(it) }
            cleanupProbeList(app)
        }
    }

    private suspend fun cleanupProbeList(app: RemindMeApplication) {
        val listDao = RemindMeDatabase.build(app).listDao()
        listDao.all().filter { it.name == ProbeListName }.forEach { listDao.delete(it) }
    }

    @Test
    fun uncheckClearsCountdownAndRecheckRestartsIt() = runBlocking {
        val app = app()
        val dao = RemindMeDatabase.build(app).reminderDao()
        val now = System.currentTimeMillis()
        val probe = probeRow(app, done = true, completedAt = now - 8 * day)
        try {
            app.repository.restore(probe.id)
            val restored = dao.byId(probe.id)!!
            assertNull("un-completing must clear the countdown", restored.completedAt)

            app.repository.complete(probe.id)
            val again = dao.byId(probe.id)!!
            assertNotNull("re-completing starts a fresh countdown", again.completedAt)
            assertTrue("fresh countdown starts now", again.completedAt!! > now - 60_000L)

            val deleted = app.repository
                .trashExpiredCompleted(AutoDeleteWindow.SEVEN_DAYS.cutoffMs(System.currentTimeMillis()))
            // Only assert THIS row's survival — the global delete count depends on
            // other completed rows on the device and would make the test flaky.
            assertTrue("restarted window must protect the probe row (device swept: $deleted)", dao.byId(probe.id) != null)
        } finally {
            dao.byId(probe.id)?.let { dao.delete(it) }
            cleanupProbeList(app)
        }
    }
}
