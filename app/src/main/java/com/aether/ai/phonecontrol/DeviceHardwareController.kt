package com.aether.ai.phonecontrol

import android.Manifest
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URLEncoder

data class DeviceTelemetry(
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val networkLabel: String = "ONLINE",
    val ramUsedPercent: Int = 0,
    val mediaVolumePercent: Int = 50,
    val flashlightOn: Boolean = false,
    val accessibilityOnline: Boolean = false
)

/**
 * Direct Android Hardware & System Phone Controller for J.A.R.V.I.S.
 * Works immediately on real Android phones: Flashlight, Volume, Media Playback,
 * Alarms, Timers, Calls, SMS, Maps Navigation, YouTube, WhatsApp, Clipboard,
 * System Settings, and Live Device Telemetry.
 */
class DeviceHardwareController(private val context: Context) {

    private val _flashlightOn = MutableStateFlow(false)
    val flashlightOn: StateFlow<Boolean> = _flashlightOn.asStateFlow()

    fun getLiveTelemetry(): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val net = when {
            caps == null -> "OFFLINE"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "5G/CELL"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETH"
            else -> "ONLINE"
        }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val ramPct = if (memInfo.totalMem > 0) {
            (((memInfo.totalMem - memInfo.availMem) * 100) / memInfo.totalMem).toInt().coerceIn(0, 100)
        } else 0

        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val volPct = (curVol * 100) / maxVol

        return DeviceTelemetry(
            batteryPercent = pct,
            isCharging = charging,
            networkLabel = net,
            ramUsedPercent = ramPct,
            mediaVolumePercent = volPct,
            flashlightOn = _flashlightOn.value,
            accessibilityOnline = AetherAccessibilityService.isConnected.value
        )
    }

    fun getDeviceStatusReport(): String {
        val t = getLiveTelemetry()
        return buildString {
            appendLine("J.A.R.V.I.S. Device Telemetry:")
            appendLine("- Battery: ${t.batteryPercent}% (${if (t.isCharging) "Charging" else "On Battery"})")
            appendLine("- Network: ${t.networkLabel}")
            appendLine("- Memory (RAM) Used: ${t.ramUsedPercent}%")
            appendLine("- Media Volume: ${t.mediaVolumePercent}%")
            appendLine("- Flashlight: ${if (t.flashlightOn) "ON" else "OFF"}")
            appendLine("- Full Screen Control (Accessibility): ${if (t.accessibilityOnline) "ONLINE" else "OFFLINE (user can enable in Core → Phone Control)"}")
            val activePkg = AetherAccessibilityService.activePackage.value
            if (activePkg.isNotBlank()) appendLine("- Active Foreground App: $activePkg")
        }
    }

    fun toggleFlashlight(turnOn: Boolean? = null): String {
        return runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "No LED flashlight hardware found on this device."
            val target = turnOn ?: !_flashlightOn.value
            cm.setTorchMode(cameraId, target)
            _flashlightOn.value = target
            "Flashlight turned ${if (target) "ON" else "OFF"}."
        }.getOrElse { "Could not toggle flashlight: ${it.message}" }
    }

    fun setVolume(streamName: String, percent: Int): String {
        return runCatching {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val stream = when (streamName.lowercase()) {
                "ring", "ringer", "call" -> AudioManager.STREAM_RING
                "alarm" -> AudioManager.STREAM_ALARM
                "notification", "notif" -> AudioManager.STREAM_NOTIFICATION
                else -> AudioManager.STREAM_MUSIC
            }
            val clamped = percent.coerceIn(0, 100)
            val max = audio.getStreamMaxVolume(stream)
            val targetIndex = ((clamped / 100.0) * max).toInt().coerceIn(0, max)
            audio.setStreamVolume(stream, targetIndex, AudioManager.FLAG_SHOW_UI)
            "Set ${streamName.ifBlank { "media" }} volume to $clamped% ($targetIndex/$max)."
        }.getOrElse { "Volume control failed: ${it.message}" }
    }

    fun controlMedia(action: String): String {
        val keyCode = when (action.lowercase()) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        return "Sent media command: $action."
    }

    fun setAlarm(hour24: Int, minute: Int, message: String = "J.A.R.V.I.S. Alarm"): String {
        return runCatching {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour24.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            String.format("Alarm set for %02d:%02d (%s).", hour24.coerceIn(0, 23), minute.coerceIn(0, 59), message)
        }.getOrElse { "Failed to set alarm: ${it.message}" }
    }

    fun setTimer(seconds: Int, message: String = "J.A.R.V.I.S. Timer"): String {
        return runCatching {
            val safeSec = seconds.coerceAtLeast(1)
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, safeSec)
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Started countdown timer for ${safeSec}s ($message)."
        }.getOrElse { "Failed to set timer: ${it.message}" }
    }

    fun callOrDial(query: String): String {
        val number = resolvePhoneNumber(query)
            ?: return "Could not find a phone number for \"$query\". Grant Contacts permission or provide the phone number."
        val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(number)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return if (hasCallPerm) "Calling $query ($number)." else "Opened phone dialer for $query ($number)."
    }

    fun openSms(recipient: String, message: String): String {
        val number = resolvePhoneNumber(recipient) ?: recipient
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).apply {
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Opened SMS composer to $recipient ($number) with message prepared."
    }

    fun openWhatsApp(phoneOrQuery: String, message: String): String {
        val cleaned = (resolvePhoneNumber(phoneOrQuery) ?: phoneOrQuery).filter { it.isDigit() || it == '+' }
        val encodedMsg = URLEncoder.encode(message, "UTF-8")
        val url = if (cleaned.length >= 7) {
            "https://wa.me/${cleaned.removePrefix("+")}?text=$encodedMsg"
        } else {
            "https://wa.me/?text=$encodedMsg"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Opened WhatsApp with message prepared for $phoneOrQuery."
    }

    fun openMapsNavigation(destination: String): String {
        val uri = Uri.parse("google.navigation:q=${Uri.encode(destination)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            "Launched Google Maps navigation to $destination."
        }.getOrElse {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(destination)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
            "Opened Maps directions to $destination."
        }
    }

    fun openYouTubeSearch(query: String): String {
        val intent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            "Opened YouTube searching for \"$query\"."
        }.getOrElse {
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(web)
            "Opened YouTube results for \"$query\"."
        }
    }

    fun openSystemSettingsPanel(panel: String): String {
        val intent = when (panel.lowercase()) {
            "wifi", "wi-fi" -> Intent(Settings.ACTION_WIFI_SETTINGS)
            "bluetooth", "bt" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "display", "brightness" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "sound", "volume" -> Intent(Settings.ACTION_SOUND_SETTINGS)
            "battery" -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            "app_info", "restricted" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            else -> Intent(Settings.ACTION_SETTINGS)
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        return "Opened Android $panel settings."
    }

    fun setClipboard(text: String): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("JARVIS", text))
        return "Copied text to phone clipboard."
    }

    fun getClipboard(): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        return if (txt.isBlank()) "Clipboard is currently empty." else "Clipboard content: $txt"
    }

    private fun resolvePhoneNumber(query: String): String? {
        val digits = query.filter { it.isDigit() || it == '+' }
        if (digits.count(Char::isDigit) >= 6) return digits
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%${query.trim()}%"),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(1) else null
            }
        }.getOrNull()
    }
}
