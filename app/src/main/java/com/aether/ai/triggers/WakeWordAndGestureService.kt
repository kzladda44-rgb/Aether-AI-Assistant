package com.aether.ai.triggers

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.aether.ai.AetherApplication
import com.aether.ai.MainActivity
import com.aether.ai.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Persistent foreground service powering:
 * - Voice Wake: supports BOTH "Wake on Any Word" AND custom user-defined wake phrases.
 * - Any-Gesture Wake: Shake-to-Wake (accelerometer), Hand-Wave (proximity sensor), and Flip/Twist gesture.
 */
class WakeWordAndGestureService : Service(), SensorEventListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var sensorManager: SensorManager? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var listeningActive = false

    private var lastTriggerMs = 0L
    private var lastNearWaveMs = 0L
    private var lastFlipStateDown = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val hasMicPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val notification = buildNotification(hasMicPerm)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val fgsType = if (hasMicPerm) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            startForeground(NOTIFICATION_ID, notification, fgsType)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMicPerm) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        _isRunning.value = true
        registerGestureSensors()

        val profile = (application as? AetherApplication)?.container?.profileStore?.profile?.value
        if (profile?.wakeWordEnabled == true && hasMicPerm) {
            startContinuousVoiceListening()
        }

        return START_STICKY
    }

    private fun registerGestureSensors() {
        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sensorManager = sm
        sm.unregisterListener(this)

        val profile = (application as? AetherApplication)?.container?.profileStore?.profile?.value
        if (profile == null || profile.gestureShakeEnabled || profile.gestureFlipEnabled) {
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { accel ->
                sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI)
            }
        }
        if (profile == null || profile.gestureProximityWaveEnabled) {
            sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let { prox ->
                sm.registerListener(this, prox, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val profile = (application as? AetherApplication)?.container?.profileStore?.profile?.value ?: return
        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < TRIGGER_COOLDOWN_MS) return

        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val gForce = sqrt((x * x + y * y + z * z).toDouble()) / SensorManager.GRAVITY_EARTH

                if (profile.gestureShakeEnabled && gForce > 2.45) {
                    onGestureTriggered("shake_gesture", "Woke up via Shake gesture")
                    return
                }

                if (profile.gestureFlipEnabled) {
                    val isFaceDown = z < -7.5f && abs(x) < 4.5f && abs(y) < 4.5f
                    if (isFaceDown && !lastFlipStateDown) {
                        lastFlipStateDown = true
                    } else if (!isFaceDown && lastFlipStateDown && z > 6.5f) {
                        lastFlipStateDown = false
                        onGestureTriggered("flip_gesture", "Woke up via Flip gesture")
                    }
                }
            }

            Sensor.TYPE_PROXIMITY -> {
                if (!profile.gestureProximityWaveEnabled) return
                val maxRange = event.sensor.maximumRange
                val isNear = event.values[0] < (maxRange / 2f).coerceAtLeast(1f)
                if (isNear) {
                    if (now - lastNearWaveMs in 180L..1200L) {
                        lastNearWaveMs = 0L
                        onGestureTriggered("proximity_wave", "Woke up via Hand-Wave gesture")
                    } else {
                        lastNearWaveMs = now
                    }
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun startContinuousVoiceListening() {
        if (listeningActive) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        listeningActive = true
        mainHandler.post { launchSpeechLoop() }
    }

    private fun launchSpeechLoop() {
        if (!listeningActive) return
        val profile = (application as? AetherApplication)?.container?.profileStore?.profile?.value
        if (profile == null || !profile.wakeWordEnabled) {
            stopVoiceListening()
            return
        }

        speechRecognizer?.destroy()
        val sr = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer = sr

        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                if (listeningActive) {
                    mainHandler.postDelayed({ launchSpeechLoop() }, 900L)
                }
            }

            override fun onResults(results: Bundle?) {
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                    .trim()
                handleSpokenUtterance(spoken)
                if (listeningActive) {
                    mainHandler.postDelayed({ launchSpeechLoop() }, 700L)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                    .trim()
                if (partial.length >= 2) {
                    _lastHeardText.value = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { sr.startListening(intent) }
    }

    private fun handleSpokenUtterance(spoken: String) {
        if (spoken.isBlank()) return
        _lastHeardText.value = spoken
        val profile = (application as? AetherApplication)?.container?.profileStore?.profile?.value ?: return

        val matchedPrompt = extractWakeCommand(
            spoken = spoken,
            wakeOnAnyWord = profile.wakeOnAnyWord,
            customWakeWordsCsv = profile.customWakeWords,
            assistantName = profile.assistantName
        ) ?: return

        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < 1500L) return
        lastTriggerMs = now
        vibrateFeedback()

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("wake_trigger", "voice_wake")
            if (matchedPrompt.isNotBlank()) {
                putExtra("voice_prompt", matchedPrompt)
            } else {
                putExtra("auto_listen", true)
            }
        }
        startActivity(intent)
    }

    private fun onGestureTriggered(trigger: String, label: String) {
        lastTriggerMs = System.currentTimeMillis()
        _lastHeardText.value = label
        vibrateFeedback()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("wake_trigger", trigger)
            putExtra("auto_listen", true)
        }
        startActivity(intent)
    }

    private fun vibrateFeedback() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(60)
                }
            }
        }
    }

    private fun stopVoiceListening() {
        listeningActive = false
        mainHandler.removeCallbacksAndMessages(null)
        speechRecognizer?.destroy()
        speechRecognizer = null
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Wake Word & Gesture Listeners",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(hasMic: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val desc = if (hasMic) {
            "Listening for voice wake & gestures (shake / wave / flip)"
        } else {
            "Listening for gesture triggers (grant microphone permission for voice wake)"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aether_tile)
            .setContentTitle("Aether Always Ready")
            .setContentText(desc)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }

    override fun onDestroy() {
        _isRunning.value = false
        sensorManager?.unregisterListener(this)
        stopVoiceListening()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "aether_wake_triggers"
        const val NOTIFICATION_ID = 4201
        private const val TRIGGER_COOLDOWN_MS = 2800L

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _lastHeardText = MutableStateFlow("")
        val lastHeardText: StateFlow<String> = _lastHeardText.asStateFlow()

        /**
         * Returns the command text to pass to the assistant (or empty string to open mic),
         * or null if the utterance did not match any wake rule.
         */
        fun extractWakeCommand(
            spoken: String,
            wakeOnAnyWord: Boolean,
            customWakeWordsCsv: String,
            assistantName: String
        ): String? {
            val trimmed = spoken.trim()
            if (trimmed.isBlank()) return null
            if (wakeOnAnyWord) return trimmed

            val lower = trimmed.lowercase()
            val phrases = (customWakeWordsCsv.split(",") + listOf(assistantName, "hey $assistantName"))
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() }
                .distinct()

            val hit = phrases.firstOrNull { lower.contains(it) } ?: return null
            val idx = lower.indexOf(hit)
            val after = trimmed.substring((idx + hit.length).coerceAtMost(trimmed.length))
                .trimStart(',', ' ', ':', '.')
            return after
        }
    }
}
