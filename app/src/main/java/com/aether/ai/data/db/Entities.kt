package com.aether.ai.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "chat_threads")
data class ChatThreadEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val isMainChat: Boolean = false,
    val summary: String = "",
    val pinned: Boolean = false,
    val unreadCount: Int = 0,
    val lastMessagePreview: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val MAIN_CHAT_ID = "main_chat"
    }
}

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatThreadEntity::class,
            parentColumns = ["id"],
            childColumns = ["threadId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("threadId"), Index("createdAt")]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val threadId: String,
    val role: String, // "user", "assistant", "system", "tool"
    val content: String,
    val thinkingContent: String = "",
    val emotionTag: String = "",
    val isProactive: Boolean = false,
    val attachmentsJson: String = "[]",
    val toolTraceJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis()
)

enum class MemoryCategory(val displayName: String) {
    FACT("Fact"),
    PREFERENCE("Preference"),
    PERSON("Person"),
    GOAL("Goal"),
    PROJECT("Project"),
    ROUTINE("Routine"),
    EMOTIONAL_CONTEXT("Emotion & Life"),
    CHAT_INSIGHT("Chat Insight"),
    INSTRUCTION("Standing Rule")
}

/**
 * Single Unified Memory Pool (Muse + Dot inspired):
 * Shared across Main Chat and every created Topic Chat.
 */
@Entity(
    tableName = "memory_entries",
    indices = [Index("category"), Index("importance"), Index("updatedAt")]
)
data class MemoryEntryEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val category: String = MemoryCategory.FACT.name,
    val content: String,
    val importance: Int = 3, // 1..5
    val sourceThreadId: String = ChatThreadEntity.MAIN_CHAT_ID,
    val sourceThreadTitle: String = "Main Chat",
    val tagsCsv: String = "",
    val pinned: Boolean = false,
    val accessCount: Int = 0,
    val lastAccessedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class ScheduleFrequency(val label: String) {
    ONCE("Once"),
    EVERY_30_MIN("Every 30 min"),
    HOURLY("Hourly"),
    DAILY("Daily"),
    WEEKLY("Weekly"),
    CUSTOM_MINUTES("Custom Interval")
}

@Entity(tableName = "scheduled_tasks")
data class ScheduledTaskEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val instructionPrompt: String,
    val frequency: String = ScheduleFrequency.ONCE.name,
    val intervalMinutes: Long = 0L,
    val nextRunAt: Long,
    val lastRunAt: Long = 0L,
    val lastStatus: String = "Scheduled",
    val lastResultSummary: String = "",
    val enabled: Boolean = true,
    val targetThreadId: String = ChatThreadEntity.MAIN_CHAT_ID,
    val createdByAi: Boolean = false,
    val useBackgroundBrowser: Boolean = false,
    val notifyUser: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "connector_configs")
data class ConnectorConfigEntity(
    @PrimaryKey val id: String,
    val type: String,
    val displayName: String,
    val subtitle: String,
    val enabled: Boolean = false,
    val endpointUrl: String = "",
    val metadataJson: String = "{}",
    val lastSyncedAt: Long = 0L
)

@Entity(tableName = "workspace_files")
data class WorkspaceFileEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val mimeType: String,
    val localPath: String,
    val sizeBytes: Long,
    val createdByAi: Boolean = true,
    val threadId: String = ChatThreadEntity.MAIN_CHAT_ID,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "browser_history")
data class BrowserHistoryEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val url: String,
    val title: String,
    val desktopMode: Boolean = false,
    val screenshotPath: String = "",
    val visitedAt: Long = System.currentTimeMillis()
)
