package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "command_snippets")
data class CommandSnippetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val command: String,
    val description: String,
    val category: String,
    val isFastboot: Boolean = false,
    val isDangerous: Boolean = false,
    val isFavorite: Boolean = false,
    val isBuiltIn: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "command_history")
data class CommandHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val command: String,
    val targetLabel: String,
    val protocol: String,
    val outputPreview: String,
    val success: Boolean,
    val executedAtMs: Long = System.currentTimeMillis(),
)

@Dao
interface SnippetDao {
    @Query("SELECT * FROM command_snippets ORDER BY isFavorite DESC, category ASC, title ASC")
    fun observeAll(): Flow<List<CommandSnippetEntity>>

    @Query("SELECT COUNT(*) FROM command_snippets")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CommandSnippetEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: CommandSnippetEntity): Long

    @Update
    suspend fun update(item: CommandSnippetEntity)

    @Delete
    suspend fun delete(item: CommandSnippetEntity)

    @Query("DELETE FROM command_snippets WHERE isBuiltIn = 1 AND command = :command")
    suspend fun deleteBuiltInByCommand(command: String)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM command_history ORDER BY executedAtMs DESC LIMIT 120")
    fun observeRecent(): Flow<List<CommandHistoryEntity>>

    @Insert
    suspend fun insert(entry: CommandHistoryEntity)

    @Query("DELETE FROM command_history")
    suspend fun clearAll()
}
