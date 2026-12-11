package com.aether.ai.domain.memory

import com.aether.ai.data.db.ChatDao
import com.aether.ai.data.db.ChatThreadEntity
import com.aether.ai.data.db.MemoryCategory
import com.aether.ai.data.db.MemoryDao
import com.aether.ai.data.db.MemoryEntryEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

/**
 * Muse + Dot inspired SINGLE MEMORY POOL.
 *
 * - Every chat (Main Chat and all created Topic Chats) reads from and writes to ONE unified pool.
 * - Main Chat additionally receives rolling digests + recent highlights from ALL other topic chats,
 *   giving Main Chat complete omniscient awareness of everything across the entire app.
 */
class SingleMemoryPoolManager(
    private val memoryDao: MemoryDao,
    private val chatDao: ChatDao
) {

    suspend fun ensureMainChatExists(): ChatThreadEntity {
        val existing = chatDao.getThread(ChatThreadEntity.MAIN_CHAT_ID)
        if (existing != null) return existing
        val main = ChatThreadEntity(
            id = ChatThreadEntity.MAIN_CHAT_ID,
            title = "Main Chat",
            isMainChat = true,
            pinned = true,
            summary = "Primary unified home chat connected to all topic chats and the single memory pool.",
            lastMessagePreview = "Welcome home — I'm connected to your single memory pool and ready."
        )
        chatDao.upsertThread(main)
        return main
    }

    suspend fun remember(
        content: String,
        category: MemoryCategory = MemoryCategory.FACT,
        importance: Int = 3,
        sourceThreadId: String = ChatThreadEntity.MAIN_CHAT_ID,
        sourceThreadTitle: String = "Main Chat",
        tags: List<String> = emptyList(),
        pinned: Boolean = false
    ): MemoryEntryEntity {
        val cleaned = content.trim()
        val existingAll = memoryDao.getAllMemories()
        val duplicate = existingAll.firstOrNull {
            it.content.equals(cleaned, ignoreCase = true) ||
                tokenSimilarity(it.content, cleaned) >= 0.82
        }

        val entry = if (duplicate != null) {
            duplicate.copy(
                content = cleaned,
                category = category.name,
                importance = maxOf(duplicate.importance, importance.coerceIn(1, 5)),
                tagsCsv = (duplicate.tagsCsv.split(",") + tags)
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(","),
                pinned = duplicate.pinned || pinned,
                updatedAt = System.currentTimeMillis()
            )
        } else {
            MemoryEntryEntity(
                category = category.name,
                content = cleaned,
                importance = importance.coerceIn(1, 5),
                sourceThreadId = sourceThreadId,
                sourceThreadTitle = sourceThreadTitle,
                tagsCsv = tags.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(","),
                pinned = pinned
            )
        }

        memoryDao.upsertMemory(entry)
        return entry
    }

    suspend fun recallRelevant(query: String, limit: Int = 18): List<MemoryEntryEntity> {
        val all = memoryDao.getAllMemories()
        if (all.isEmpty()) return emptyList()

        val scored = rankMemories(all, query, System.currentTimeMillis()).take(limit)
        if (scored.isNotEmpty()) {
            memoryDao.touchMemories(scored.map { it.id })
        }
        return scored
    }

    /**
     * Builds the unified Single Memory Pool context injected into every LLM turn.
     * When [isMainChat] is true, ALSO injects rolling summaries and recent highlights
     * from every other topic chat so Main Chat knows all chats' info seamlessly.
     */
    suspend fun buildUnifiedContextBlock(
        currentThreadId: String,
        isMainChat: Boolean,
        currentQuery: String
    ): String {
        val relevantMemories = recallRelevant(currentQuery, limit = if (isMainChat) 22 else 14)
        val dateFmt = SimpleDateFormat("MMM d", Locale.US)

        return buildString {
            appendLine("## Single Unified Memory Pool (Shared Across All Chats)")
            if (relevantMemories.isEmpty()) {
                appendLine("- No saved long-term memories yet. Actively save important facts, preferences, relationships, goals, standing instructions, and project details using `save_memory`.")
            } else {
                relevantMemories.forEach { m ->
                    val pinMark = if (m.pinned) "[PINNED] " else ""
                    val dateStr = dateFmt.format(Date(m.updatedAt))
                    appendLine("- $pinMark[${m.category}] (imp:${m.importance}, from:${m.sourceThreadTitle}, $dateStr): ${m.content}")
                }
            }

            val allThreads = chatDao.getAllThreads()
            val otherThreads = allThreads.filter { it.id != currentThreadId }

            if (isMainChat && otherThreads.isNotEmpty()) {
                appendLine()
                appendLine("## Cross-Chat Awareness (All Other Chats Linked Into Main Chat)")
                otherThreads.take(12).forEach { thread ->
                    val recentMsgs = chatDao.getRecentMessages(thread.id, limit = 3).reversed()
                    val digest = thread.summary.ifBlank {
                        recentMsgs.joinToString(" | ") { "${it.role}: ${it.content.take(120)}" }
                    }
                    appendLine("- Chat \"${thread.title}\" (id=${thread.id}): ${digest.ifBlank { "New empty chat" }}")
                }
                appendLine("You can also call `read_chat_history` with any chat id above if you need the full verbatim messages from that chat.")
            } else if (!isMainChat) {
                val mainThread = allThreads.firstOrNull { it.isMainChat }
                if (mainThread != null && mainThread.summary.isNotBlank()) {
                    appendLine()
                    appendLine("## Main Chat Context Summary")
                    appendLine("- ${mainThread.summary}")
                }
            }
        }
    }

    /**
     * Heuristic local memory extractor so personal facts, preferences, and standing rules
     * are NEVER lost even if a lightweight LLM skips tool calling.
     */
    suspend fun autoCaptureHeuristics(
        userText: String,
        threadId: String,
        threadTitle: String
    ) {
        val text = userText.trim()
        if (text.length < 10) return
        val lower = text.lowercase()

        when {
            lower.startsWith("remember that ") || lower.startsWith("remember: ") || lower.contains("don't forget that ") -> {
                remember(
                    content = text,
                    category = MemoryCategory.FACT,
                    importance = 5,
                    sourceThreadId = threadId,
                    sourceThreadTitle = threadTitle,
                    pinned = true
                )
            }
            lower.contains("my name is ") || lower.contains("call me ") -> {
                remember(
                    content = text,
                    category = MemoryCategory.PERSON,
                    importance = 5,
                    sourceThreadId = threadId,
                    sourceThreadTitle = threadTitle,
                    pinned = true
                )
            }
            lower.contains("always ") && (lower.contains("for me") || lower.contains("when i") || lower.contains("never ")) -> {
                remember(
                    content = text,
                    category = MemoryCategory.INSTRUCTION,
                    importance = 5,
                    sourceThreadId = threadId,
                    sourceThreadTitle = threadTitle,
                    pinned = true
                )
            }
            lower.contains("i prefer ") || lower.contains("i like ") || lower.contains("i hate ") || lower.contains("my favorite ") -> {
                remember(
                    content = text,
                    category = MemoryCategory.PREFERENCE,
                    importance = 4,
                    sourceThreadId = threadId,
                    sourceThreadTitle = threadTitle
                )
            }
            lower.contains("my goal is ") || lower.contains("i am building ") || lower.contains("i'm working on ") -> {
                remember(
                    content = text,
                    category = MemoryCategory.PROJECT,
                    importance = 4,
                    sourceThreadId = threadId,
                    sourceThreadTitle = threadTitle
                )
            }
        }
    }

    /**
     * Updates a rolling digest on the thread after a turn so Main Chat always has up-to-date
     * visibility into every created topic chat.
     */
    suspend fun refreshThreadDigest(threadId: String, userMessage: String, assistantReply: String) {
        val recent = chatDao.getRecentMessages(threadId, limit = 6).reversed()
        val compact = recent.joinToString(" -> ") { msg ->
            val prefix = if (msg.role == "user") "User" else "AI"
            "$prefix: ${msg.content.replace("\n", " ").take(95)}"
        }.take(650)

        val preview = assistantReply.replace("\n", " ").trim().take(120)
            .ifBlank { userMessage.replace("\n", " ").trim().take(120) }

        chatDao.updateThreadSummary(threadId, compact)
        chatDao.updateThreadPreview(threadId, preview)
    }

    companion object {
        fun rankMemories(
            memories: List<MemoryEntryEntity>,
            query: String,
            nowMs: Long
        ): List<MemoryEntryEntity> {
            val queryTokens = tokenize(query)
            return memories.sortedByDescending { entry ->
                val pinBoost = if (entry.pinned) 3.5 else 0.0
                val impScore = entry.importance * 0.9
                val overlap = if (queryTokens.isEmpty()) 0.0 else {
                    val entryTokens = tokenize(entry.content + " " + entry.tagsCsv + " " + entry.category)
                    val hits = queryTokens.count { it in entryTokens }
                    (hits.toDouble() / queryTokens.size.toDouble()) * 5.0
                }
                val ageDays = ((nowMs - entry.updatedAt).coerceAtLeast(0L)).toDouble() / 86_400_000.0
                val recencyBoost = 1.5 / (1.0 + ageDays / 14.0)
                val freqBoost = min(entry.accessCount, 20) * 0.05
                pinBoost + impScore + overlap + recencyBoost + freqBoost
            }
        }

        fun tokenSimilarity(a: String, b: String): Double {
            val sa = tokenize(a)
            val sb = tokenize(b)
            if (sa.isEmpty() || sb.isEmpty()) return 0.0
            val inter = sa.intersect(sb).size.toDouble()
            val union = sa.union(sb).size.toDouble()
            return if (union == 0.0) 0.0 else inter / union
        }

        private fun tokenize(text: String): Set<String> {
            return text.lowercase()
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 3 }
                .toSet()
        }
    }
}
