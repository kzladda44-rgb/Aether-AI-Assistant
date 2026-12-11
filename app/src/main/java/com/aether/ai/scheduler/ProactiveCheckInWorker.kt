package com.aether.ai.scheduler

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aether.ai.AetherApplication
import com.aether.ai.data.db.ChatThreadEntity

/**
 * Muse + Dot inspired autonomous companion heartbeat.
 * Periodically checks memory context, ongoing goals, and recent chats to proactively
 * message the user with thoughtful check-ins, reminders, or helpful updates.
 */
class ProactiveCheckInWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AetherApplication ?: return Result.success()
        val container = app.container
        val profile = container.profileStore.profile.value
        if (!profile.proactiveCheckInEnabled) return Result.success()

        // Skip if no LLM API key is configured yet
        if (container.llmClient.getApiKey(profile.activeProvider).isBlank() &&
            profile.activeProvider.name != "CUSTOM_OPENAI"
        ) {
            return Result.success()
        }

        val reply = runCatching {
            container.orchestrator.runProactiveCheckIn()
        }.getOrNull()

        if (!reply.isNullOrBlank() && !reply.contains("NO_MESSAGE_NEEDED", ignoreCase = true)) {
            container.scheduler.notifyProactiveMessage(
                assistantName = profile.assistantName,
                title = "Thinking of you",
                body = reply,
                threadId = ChatThreadEntity.MAIN_CHAT_ID
            )
        }
        return Result.success()
    }
}
