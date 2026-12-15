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
        "SELECT * FROM reminders WHERE done = 0 AND deleted = 0 " +
            "ORDER BY nextTriggerAt IS NULL, nextTriggerAt ASC"
    )
    fun observeUpcoming(): Flow<List<Reminder>>

    @Query(
        "SELECT * FROM reminders WHERE done = 1 AND deleted = 0 " +
            "ORDER BY COALESCE(spawnedFrom, id) DESC, id DESC"
    )
    fun observeCompleted(): Flow<List<Reminder>>

    @Query(
        "SELECT * FROM reminders WHERE done = 0 AND deleted = 0 AND nextTriggerAt IS NOT NULL " +
            "AND mirrorOf IS NULL " +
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

    @Query("SELECT * FROM reminders WHERE mirrorOf = :ownerId LIMIT 1")
    suspend fun mirrorOf(ownerId: Long): Reminder?

    @Query("SELECT * FROM reminders WHERE spawnedFrom = :parentId")
    suspend fun descendantsOf(parentId: Long): List<Reminder>

    @Query("SELECT * FROM reminders WHERE groupId = :groupId AND done = 0 AND mirrorOf IS NULL")
    suspend fun activeInstances(groupId: Long): List<Reminder>

    @Query("SELECT COUNT(*) FROM reminders WHERE groupId = :groupId AND nextTriggerAt = :at")
    suspend fun occurrenceCount(groupId: Long, at: Long): Int

    @Query("UPDATE reminders SET groupId = :groupId WHERE id = :id")
    suspend fun setGroupId(id: Long, groupId: Long)

    @Query("DELETE FROM reminders WHERE mirrorOf = :ownerId")
    suspend fun deleteMirrorsOf(ownerId: Long)

    @Query("SELECT COUNT(*) FROM reminders WHERE listId = :listId")
    suspend fun countInList(listId: Long): Int

    @Query(
        "SELECT * FROM reminders WHERE done = 1 AND deleted = 0 AND completedAt IS NOT NULL " +
            "AND completedAt <= :cutoff"
    )
    suspend fun expiredCompleted(cutoff: Long): List<Reminder>

    @Query(
        "SELECT * FROM reminders WHERE done = 1 AND deleted = 1 " +
            "ORDER BY COALESCE(deletedAt, completedAt, id) DESC, id DESC"
    )
    fun observeDeleted(): Flow<List<Reminder>>

    @Query("UPDATE reminders SET deleted = 1, deletedAt = :now WHERE id IN (:ids)")
    suspend fun markDeleted(ids: List<Long>, now: Long)
}
