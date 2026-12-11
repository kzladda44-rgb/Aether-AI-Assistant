package com.aether.ai.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.aether.ai.AetherApplication
import com.aether.ai.phonecontrol.FloatingOverlayService
import com.aether.ai.triggers.WakeWordAndGestureService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ScheduledAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(ScheduledTaskWorker.KEY_TASK_ID) ?: return
        val app = context.applicationContext as? AetherApplication ?: return
        app.container.scheduler.runTaskNow(taskId)
    }
}

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? AetherApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.scheduler.rearmAllEnabledTasks()
                val profile = app.container.profileStore.profile.value
                app.container.scheduler.configureProactiveCheckIns(
                    enabled = profile.proactiveCheckInEnabled,
                    intervalHours = profile.proactiveIntervalHours
                )
                if (profile.wakeWordEnabled || profile.gestureShakeEnabled || profile.gestureProximityWaveEnabled) {
                    val wakeIntent = Intent(context, WakeWordAndGestureService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(wakeIntent)
                    } else {
                        context.startService(wakeIntent)
                    }
                }
                if (profile.floatingOrbEnabled) {
                    val orbIntent = Intent(context, FloatingOverlayService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(orbIntent)
                    } else {
                        context.startService(orbIntent)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
