package com.bence.remindme.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderListDao {

    @Query("SELECT * FROM lists ORDER BY id")
    fun observeAll(): Flow<List<ReminderList>>

    @Query("SELECT * FROM lists")
    suspend fun all(): List<ReminderList>

    @Insert
    suspend fun insert(list: ReminderList): Long

    @Delete
    suspend fun delete(list: ReminderList)

    @Query("DELETE FROM lists")
    suspend fun clearAll()
}
