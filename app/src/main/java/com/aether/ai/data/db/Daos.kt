package com.aether.ai.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_threads ORDER BY isMainChat DESC, pinned DESC, updatedAt DESC")
    fun observeThreads(): Flow<List<ChatThreadEntity>>

    @Query("SELECT * FROM chat_threads ORDER BY isMainChat DESC, pinned DESC, updatedAt DESC")
    suspend fun getAllThreads(): List<ChatThreadEntity>

    @Query("SELECT * FROM chat_threads WHERE id = :threadId LIMIT 1")
    suspend fun getThread(threadId: String): ChatThreadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThread(thread: ChatThreadEntity)

    @Query("UPDATE chat_threads SET summary = :summary, updatedAt = :updatedAt WHERE id = :threadId")
    suspend fun updateThreadSummary(threadId: String, summary: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE chat_threads SET lastMessagePreview = :preview, updatedAt = :updatedAt WHERE id = :threadId")
    suspend fun updateThreadPreview(threadId: String, preview: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE chat_threads SET unreadCount = unreadCount + 1, updatedAt = :updatedAt WHERE id = :threadId")
    suspend fun incrementUnread(threadId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE chat_threads SET unreadCount = 0 WHERE id = :threadId")
    suspend fun clearUnread(threadId: String)

    @Query("DELETE FROM chat_threads WHERE id = :threadId AND isMainChat = 0")
    suspend fun deleteTopicThread(threadId: String)

    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY createdAt ASC")
    fun observeMessages(threadId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getRecentMessages(threadId: String, limit: Int): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getGlobalRecentMessages(limit: Int): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM chat_messages WHERE threadId = :threadId")
    suspend fun clearThreadMessages(threadId: String)
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory_entries ORDER BY pinned DESC, importance DESC, updatedAt DESC")
    fun observeAllMemories(): Flow<List<MemoryEntryEntity>>

    @Query("SELECT * FROM memory_entries ORDER BY pinned DESC, importance DESC, updatedAt DESC")
    suspend fun getAllMemories(): List<MemoryEntryEntity>

    @Query("SELECT * FROM memory_entries WHERE content LIKE '%' || :query || '%' OR tagsCsv LIKE '%' || :query || '%' ORDER BY pinned DESC, importance DESC, updatedAt DESC")
    suspend fun searchMemories(query: String): List<MemoryEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemory(entry: MemoryEntryEntity)

    @Update
    suspend fun updateMemory(entry: MemoryEntryEntity)

    @Delete
    suspend fun deleteMemory(entry: MemoryEntryEntity)

    @Query("DELETE FROM memory_entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE memory_entries SET accessCount = accessCount + 1, lastAccessedAt = :now WHERE id IN (:ids)")
    suspend fun touchMemories(ids: List<String>, now: Long = System.currentTimeMillis())

    @Query("SELECT COUNT(*) FROM memory_entries")
    suspend fun countMemories(): Int
}

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM scheduled_tasks ORDER BY enabled DESC, nextRunAt ASC")
    fun observeTasks(): Flow<List<ScheduledTaskEntity>>

    @Query("SELECT * FROM scheduled_tasks WHERE enabled = 1 ORDER BY nextRunAt ASC")
    suspend fun getEnabledTasks(): List<ScheduledTaskEntity>

    @Query("SELECT * FROM scheduled_tasks WHERE id = :id LIMIT 1")
    suspend fun getTask(id: String): ScheduledTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: ScheduledTaskEntity)

    @Query("DELETE FROM scheduled_tasks WHERE id = :id")
    suspend fun deleteTask(id: String)
}

@Dao
interface ConnectorDao {
    @Query("SELECT * FROM connector_configs ORDER BY enabled DESC, displayName ASC")
    fun observeConnectors(): Flow<List<ConnectorConfigEntity>>

    @Query("SELECT * FROM connector_configs")
    suspend fun getAllConnectors(): List<ConnectorConfigEntity>

    @Query("SELECT * FROM connector_configs WHERE id = :id LIMIT 1")
    suspend fun getConnector(id: String): ConnectorConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConnector(connector: ConnectorConfigEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDefaults(connectors: List<ConnectorConfigEntity>)
}

@Dao
interface WorkspaceFileDao {
    @Query("SELECT * FROM workspace_files ORDER BY createdAt DESC")
    fun observeFiles(): Flow<List<WorkspaceFileEntity>>

    @Query("SELECT * FROM workspace_files ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getRecentFiles(limit: Int = 30): List<WorkspaceFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFile(file: WorkspaceFileEntity)

    @Query("DELETE FROM workspace_files WHERE id = :id")
    suspend fun deleteFile(id: String)
}

@Dao
interface BrowserHistoryDao {
    @Query("SELECT * FROM browser_history ORDER BY visitedAt DESC LIMIT 50")
    fun observeHistory(): Flow<List<BrowserHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: BrowserHistoryEntity)
}
