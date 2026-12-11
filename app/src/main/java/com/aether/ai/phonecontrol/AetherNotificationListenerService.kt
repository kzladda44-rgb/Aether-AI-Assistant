package com.aether.ai.phonecontrol

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList

data class CapturedNotification(
    val packageName: String,
    val title: String,
    val text: String,
    val postedAt: Long
)

/**
 * Optional Notification Listener allowing Aether to read recent phone notifications
 * when explicitly approved by the user.
 */
class AetherNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        runCatching {
            activeNotifications?.forEach { record(it) }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) record(sbn)
    }

    private fun record(sbn: StatusBarNotification) {
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        if (sbn.packageName == packageName) return

        recentList.add(
            0,
            CapturedNotification(
                packageName = sbn.packageName,
                title = title,
                text = text,
                postedAt = sbn.postTime
            )
        )
        while (recentList.size > 40) {
            recentList.removeAt(recentList.lastIndex)
        }
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val recentList = CopyOnWriteArrayList<CapturedNotification>()

        fun getRecentNotifications(limit: Int = 15): List<CapturedNotification> =
            recentList.take(limit)
    }
}
