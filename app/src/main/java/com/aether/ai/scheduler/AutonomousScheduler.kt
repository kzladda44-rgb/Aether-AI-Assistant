package com.aether.ai.scheduler

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.aether.ai.MainActivity
import com.aether.ai.R
import com.aether.ai.data.db.ScheduleDao
import com.aether.ai.data.db.ScheduleFrequency
import com.aether.ai.data.db.ScheduledTaskEntity
import java.util.concurrent.TimeUnit

/**
 * Autonomous Task Scheduler & Proactive Self-Messaging Coordinator.
 * Combines AlarmManager (exact wall-clock timing) + WorkManager (reliable background execution)
 * so scheduled tasks and companion check-ins run automatically without user prompting.
 */
class AutonomousScheduler(
    private val context: Context,
    private val scheduleDao: ScheduleDao
) {
    private val workManager = WorkManager.getInstance(context)

    init {
        createNotificationChannels()
    }

    suspend fun scheduleOrUpdate(task: ScheduledTaskEntity) {
        scheduleDao.upsertTask(task)
        if (task.enabled) {
            armTask(task)
        } else {
            cancelTaskAlarms(task.id)
        }
    }

    suspend fun deleteTask(taskId: String) {
        cancelTaskAlarms(taskId)
        scheduleDao.deleteTask(taskId)
    }

    suspend fun rearmAllEnabledTasks() {
        scheduleDao.getEnabledTasks().forEach { armTask(it) }
    }

    fun runTaskNow(taskId: String) {
        val data = Data.Builder()
            .putString(ScheduledTaskWorker.KEY_TASK_ID, taskId)
            .build()
        val req = OneTimeWorkRequestBuilder<ScheduledTaskWorker>()
            .setInputData(data)
            .build()
        workManager.enqueueUniqueWork("aether_task_now_$taskId", ExistingWorkPolicy.REPLACE, req)
    }

    fun armTask(task: ScheduledTaskEntity) {
        val delayMs = (task.nextRunAt - System.currentTimeMillis()).coerceAtLeast(5_000L)

        // Arm AlarmManager for exact wall-clock precision when permitted
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ScheduledAlarmReceiver::class.java).apply {
            putExtra(ScheduledTaskWorker.KEY_TASK_ID, task.id)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            task.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val canUseExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else {
            true
        }

        if (canUseExact) {
            runCatching {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs, pi)
            }
        }

        // Also enqueue a WorkManager backup so Doze/OEM battery limits never drop the job
        val data = Data.Builder()
            .putString(ScheduledTaskWorker.KEY_TASK_ID, task.id)
            .build()
        val workReq = OneTimeWorkRequestBuilder<ScheduledTaskWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        workManager.enqueueUniqueWork("aether_task_${task.id}", ExistingWorkPolicy.REPLACE, workReq)
    }

    fun cancelTaskAlarms(taskId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ScheduledAlarmReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) am.cancel(pi)
        workManager.cancelUniqueWork("aether_task_$taskId")
    }

    fun configureProactiveCheckIns(enabled: Boolean, intervalHours: Int) {
        if (!enabled) {
            workManager.cancelUniqueWork(PROACTIVE_WORK_NAME)
            return
        }
        val safeHours = intervalHours.coerceIn(1, 24).toLong()
        val req = PeriodicWorkRequestBuilder<ProactiveCheckInWorker>(safeHours, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        workManager.enqueueUniquePeriodicWork(
            PROACTIVE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            req
        )
    }

    fun notifyProactiveMessage(
        assistantName: String,
        title: String,
        body: String,
        threadId: String
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = PendingIntent.getActivity(
            context,
            (title + System.currentTimeMillis()).hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open_thread_id", threadId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, PROACTIVE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aether_tile)
            .setContentTitle("$assistantName • $title")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()

        runCatching { nm.notify((System.currentTimeMillis() % 100_000).toInt(), notification) }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                PROACTIVE_CHANNEL_ID,
                "Assistant Messages & Scheduled Tasks",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Proactive messages from your assistant and autonomous scheduled task results"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val PROACTIVE_CHANNEL_ID = "aether_proactive_messages"
        const val PROACTIVE_WORK_NAME = "aether_proactive_checkin"

        fun computeNextRunAt(
            frequency: ScheduleFrequency,
            customIntervalMinutes: Long,
            fromMillis: Long = System.currentTimeMillis()
        ): Long? {
            return when (frequency) {
                ScheduleFrequency.ONCE -> null
                ScheduleFrequency.EVERY_30_MIN -> fromMillis + TimeUnit.MINUTES.toMillis(30)
                ScheduleFrequency.HOURLY -> fromMillis + TimeUnit.HOURS.toMillis(1)
                ScheduleFrequency.DAILY -> fromMillis + TimeUnit.DAYS.toMillis(1)
                ScheduleFrequency.WEEKLY -> fromMillis + TimeUnit.DAYS.toMillis(7)
                ScheduleFrequency.CUSTOM_MINUTES -> fromMillis + TimeUnit.MINUTES.toMillis(customIntervalMinutes.coerceAtLeast(15L))
            }
        }
    }
}
