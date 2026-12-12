package com.material.reminder.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.material.reminder.RemindMeApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZonedDateTime

/**
 * Runs inside the real app process: same RemindMeDatabase singleton, same repository,
 * real Room migrations (v7 completedAt column already applied by the installed build).
 */
@RunWith(AndroidJUnit4::class)
class AutoDeleteSweepTest {

    private val day = 86_400_000L

    private fun app(): RemindMeApplication =
        InstrumentationRegistry.getInstrumentation().targetContext
            .applicationContext as RemindMeApplication

    private suspend fun probeRow(context: Context, done: Boolean, completedAt: Long?): Reminder {
        val db = RemindMeDatabase.build(context)
        val listId = db.listDao().all().minByOrNull { it.id }!!.id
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
        val old = probeRow(app, done = true, completedAt = now - 8 * day)
        val recent = probeRow(app, done = true, completedAt = now - 1 * day)
        val notDone = probeRow(app, done = false, completedAt = now - 9 * day)
        try {
            val deleted = app.repository
                .pruneExpiredCompleted(AutoDeleteWindow.SEVEN_DAYS.cutoffMs(now))
            assertTrue("sweep should delete at least the stale probe row", deleted >= 1)
            assertNull("8-day-old completed row must be gone", dao.byId(old.id))
            assertNotNull("1-day-old completed row must survive", dao.byId(recent.id))
            assertNotNull("un-completed row must be exempt", dao.byId(notDone.id))
        } finally {
            listOfNotNull(dao.byId(recent.id), dao.byId(notDone.id)).forEach { dao.delete(it) }
        }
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
                .pruneExpiredCompleted(AutoDeleteWindow.SEVEN_DAYS.cutoffMs(System.currentTimeMillis()))
            assertEquals("row with a restarted window must not be re-deleted", 0, deleted)
            assertNotNull(dao.byId(probe.id))
        } finally {
            dao.byId(probe.id)?.let { dao.delete(it) }
        }
    }
}
