package com.bence.remindme.data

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
            "ORDER BY nextTriggerAt IS NULL, nextTriggerAt ASC"
    )
    fun observeUpcoming(): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders WHERE done = 1 ORDER BY id DESC")
    fun observeCompleted(): Flow<List<Reminder>>

    @Query(
        "SELECT * FROM reminders WHERE done = 0 AND nextTriggerAt IS NOT NULL " +
            "ORDER BY nextTriggerAt ASC LIMIT :limit"
    )
    suspend fun upcoming(limit: Int): List<Reminder>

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

    @Query("DELETE FROM reminders WHERE done = 1")
    suspend fun clearCompleted()

    @Query("DELETE FROM reminders")
    suspend fun clearAll()
}
