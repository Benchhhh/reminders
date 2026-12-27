package com.material.reminder.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {

    @Query(
        "SELECT * FROM reminders WHERE done = 0 " +
            "AND deletedAt IS NULL " +
            "ORDER BY nextTriggerAt IS NULL, nextTriggerAt ASC"
    )
    fun observeUpcoming(): Flow<List<Reminder>>

    @Query(
        // v16 true completions carry deletedAt = completedAt (complete()/migration
        // backfill); only rows actually moved to Deleted (a distinct stamp) leave
        // the Completed feed.
        "SELECT * FROM reminders WHERE done = 1 " +
            "AND (deletedAt IS NULL OR deletedAt = completedAt) " +
            "ORDER BY COALESCE(spawnedFrom, id) DESC, id DESC"
    )
    fun observeCompleted(): Flow<List<Reminder>>

    /** Recently deleted first; the Deleted section is a bounded "recent" view. */
    @Query(
        // Disjoint from Completed: true completions (deletedAt = completedAt) stay
        // in Completed; only active deletes and rows moved out of Completed land here.
        "SELECT * FROM reminders WHERE deletedAt IS NOT NULL " +
            "AND (done = 0 OR completedAt IS NULL OR deletedAt != completedAt) " +
            "ORDER BY deletedAt DESC LIMIT :limit"
    )
    fun observeDeleted(limit: Int): Flow<List<Reminder>>

    @Query(
        "SELECT * FROM reminders WHERE done = 0 AND nextTriggerAt IS NOT NULL " +
            "AND mirrorOf IS NULL " +
            "AND deletedAt IS NULL " +
            "ORDER BY nextTriggerAt ASC LIMIT :limit"
    )
    suspend fun upcoming(limit: Int): List<Reminder>

    // Widget snapshot variants: one-shot reads for the widget's initial composition;
    // the Flow variants below drive live repaints inside a running session.
    @Query(
        "SELECT * FROM reminders WHERE done = 0 AND mirrorOf IS NULL AND deletedAt IS NULL " +
            "ORDER BY nextTriggerAt IS NULL, nextTriggerAt ASC"
    )
    suspend fun activeAll(): List<Reminder>

    @Query(
        "SELECT * FROM reminders WHERE done = 0 AND listId = :listId " +
            "AND mirrorOf IS NULL AND deletedAt IS NULL " +
            "ORDER BY nextTriggerAt IS NULL, nextTriggerAt ASC"
    )
    suspend fun activeInList(listId: Long): List<Reminder>

    @Query(
        "SELECT * FROM reminders WHERE done = 0 AND mirrorOf IS NULL AND deletedAt IS NULL " +
            "ORDER BY nextTriggerAt IS NULL, nextTriggerAt ASC"
    )
    fun observeActiveAll(): Flow<List<Reminder>>

    @Query(
        "SELECT * FROM reminders WHERE done = 0 AND listId = :listId " +
            "AND mirrorOf IS NULL AND deletedAt IS NULL " +
            "ORDER BY nextTriggerAt IS NULL, nextTriggerAt ASC"
    )
    fun observeActiveInList(listId: Long): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun byId(id: Long): Reminder?

    @Query("SELECT * FROM reminders")
    suspend fun all(): List<Reminder>

    @Insert
    suspend fun insert(reminder: Reminder): Long

    @Update
    suspend fun update(reminder: Reminder)

    @Delete
    suspend fun delete(reminder: Reminder)

    @Query("UPDATE reminders SET nextTriggerAt = :at, snoozedUntil = NULL WHERE id = :id")
    suspend fun updateNextTrigger(id: Long, at: Long?)

    @Query("SELECT * FROM reminders WHERE mirrorOf = :ownerId LIMIT 1")
    suspend fun mirrorOf(ownerId: Long): Reminder?

    @Query("SELECT * FROM reminders WHERE spawnedFrom = :parentId")
    suspend fun descendantsOf(parentId: Long): List<Reminder>

    @Query(
        "SELECT * FROM reminders WHERE groupId = :groupId AND done = 0 " +
            "AND mirrorOf IS NULL AND deletedAt IS NULL"
    )
    suspend fun activeInstances(groupId: Long): List<Reminder>

    @Query("SELECT COUNT(*) FROM reminders WHERE groupId = :groupId AND nextTriggerAt = :at")
    suspend fun occurrenceCount(groupId: Long, at: Long): Int

    @Query("UPDATE reminders SET groupId = :groupId WHERE id = :id")
    suspend fun setGroupId(id: Long, groupId: Long)

    @Query("UPDATE reminders SET calendarEventId = :eventId WHERE id = :id")
    suspend fun setCalendarEventId(id: Long, eventId: Long?)

    @Query("DELETE FROM reminders WHERE mirrorOf = :ownerId")
    suspend fun deleteMirrorsOf(ownerId: Long)

    @Query("SELECT COUNT(*) FROM reminders WHERE listId = :listId")
    suspend fun countInList(listId: Long): Int

    @Query(
        "SELECT * FROM reminders WHERE done = 1 AND completedAt IS NOT NULL " +
            "AND completedAt <= :cutoff " +
            "AND (deletedAt IS NULL OR deletedAt = completedAt)"
    )
    suspend fun expiredCompleted(cutoff: Long): List<Reminder>

    @Query(
        "SELECT * FROM reminders WHERE deletedAt IS NOT NULL AND deletedAt <= :cutoff " +
            "AND (done = 0 OR completedAt IS NULL OR deletedAt != completedAt)"
    )
    suspend fun expiredDeleted(cutoff: Long): List<Reminder>
}
