package com.aether.ai.scheduler

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aether.ai.AetherApplication
import com.aether.ai.data.db.ScheduleFrequency

/**
 * Executes a scheduled autonomous task completely in the background without user intervention,
 * using Aether's Single Memory Pool, connected apps, and background browser if needed.
 * Note: Any Phone Control action STILL obeys the strict approval gate!
 */
class ScheduledTaskWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        val app = applicationContext as? AetherApplication ?: return Result.failure()
        val container = app.container
        val task = container.db.scheduleDao().getTask(taskId) ?: return Result.success()
        if (!task.enabled) return Result.success()

        // Guard against duplicate immediate firing when both AlarmManager & WorkManager enqueue
        val now = System.currentTimeMillis()
        if (task.lastRunAt > 0 && now - task.lastRunAt < 45_000L) {
            return Result.success()
        }

        if (task.useBackgroundBrowser) {
            container.browserEngine.startBackgroundMode("Running scheduled task: ${task.title}")
        }

        val outcome = runCatching {
            container.orchestrator.executeAutonomousScheduledPrompt(
                threadId = task.targetThreadId,
                taskTitle = task.title,
                instructionPrompt = task.instructionPrompt
            )
        }

        if (task.useBackgroundBrowser) {
            container.browserEngine.stopBackgroundStatus()
        }

        val freq = runCatching { ScheduleFrequency.valueOf(task.frequency) }.getOrDefault(ScheduleFrequency.ONCE)
        val nextRun = AutonomousScheduler.computeNextRunAt(freq, task.intervalMinutes, now)

        val summaryText = outcome.fold(
            onSuccess = { it.take(400) },
            onFailure = { "Error: ${it.message ?: "Execution failed"}" }
        )

        val updatedTask = task.copy(
            lastRunAt = now,
            lastStatus = if (outcome.isSuccess) "Completed" else "Failed",
            lastResultSummary = summaryText,
            enabled = nextRun != null,
            nextRunAt = nextRun ?: task.nextRunAt
        )
        container.db.scheduleDao().upsertTask(updatedTask)
        if (updatedTask.enabled) {
            container.scheduler.armTask(updatedTask)
        }

        if (task.notifyUser) {
            val name = container.profileStore.profile.value.assistantName
            container.scheduler.notifyProactiveMessage(
                assistantName = name,
                title = task.title,
                body = summaryText,
                threadId = task.targetThreadId
            )
        }

        return Result.success()
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
    }
}
