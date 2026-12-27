package com.material.reminder.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderListDao {

    @Query("SELECT * FROM lists ORDER BY pinned DESC, position ASC, id ASC")
    fun observeAll(): Flow<List<ReminderList>>

    @Query("SELECT * FROM lists ORDER BY pinned DESC, position ASC, id ASC")
    suspend fun all(): List<ReminderList>

    @Query("SELECT name FROM lists WHERE id = :id")
    suspend fun name(id: Long): String?

    @Query("SELECT colorIndex FROM lists WHERE id = :id")
    suspend fun colorIndex(id: Long): Int?

    @Insert
    suspend fun insert(list: ReminderList): Long

    @Delete
    suspend fun delete(list: ReminderList)

    @Query("UPDATE lists SET name = :name, colorIndex = :colorIndex WHERE id = :id")
    suspend fun rename(id: Long, name: String, colorIndex: Int)

    @Query("UPDATE lists SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("UPDATE lists SET position = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Int)
}
