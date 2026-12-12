package com.aether.ai.triggers

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Base64
import com.aether.ai.core.security.SecureVault
import com.aether.ai.data.prefs.AssistantProfile
import com.aether.ai.domain.emotion.EmotionalState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Neural-first Voice Engine:
 * 1. Uses Gemini 3.8 Flash TTS / Gemini 2.5 Flash TTS (`responseModalities: ["AUDIO"]`)
 *    with human studio voices (Charon, Fenrir, Kore, Puck, Aoede, Zephyr...) & emotional style metadata!
 * 2. Or OpenAI Neural TTS (`gpt-4o-mini-tts`) if OpenAI key is set.
 * 3. Falls back cleanly to Android system TTS ONLY when offline or when no neural API key is available.
 */
class VoiceEngine(
    private val context: Context,
    private val vault: SecureVault
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private var androidTts: TextToSpeech? = null
    private var androidTtsReady = false
    private var recognizer: SpeechRecognizer? = null
    @Volatile
    private var activeAudioTrack: AudioTrack? = null
    private var speakJob: Job? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    init {
        androidTts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                androidTts?.language = Locale.getDefault()
                androidTtsReady = true
            }
        }
    }

    fun speak(text: String, profile: AssistantProfile, emotion: EmotionalState) {
        if (!profile.voiceReplyEnabled) return
        val clean = sanitizeForSpeech(text)
        if (clean.isBlank()) return

        stopSpeaking()
        speakJob = scope.launch {
            _isSpeaking.value = true
            try {
                if (profile.useNeuralTts) {
                    val geminiKey = vault.getSecret(SecureVault.KEY_GEMINI_API)
                    if (geminiKey.isNotBlank()) {
                        val played = tryGeminiNeuralTts(
                            apiKey = geminiKey,
                            preferredModel = profile.ttsModel,
                            voiceName = profile.neuralVoiceName,
                            text = clean.take(1200),
                            emotionStyle = "${emotion.mood.displayName}, natural warm human cadence"
                        )
                        if (played) return@launch
                    }

                    val openAiKey = vault.getSecret(SecureVault.KEY_OPENAI_API)
                    if (openAiKey.isNotBlank()) {
                        val played = tryOpenAiNeuralTts(openAiKey, clean.take(1200))
                        if (played) return@launch
                    }
                }

                // Graceful offline fallback
                speakWithAndroidFallback(clean, profile, emotion)
            } finally {
                _isSpeaking.value = false
            }
        }
    }

    private fun tryGeminiNeuralTts(
        apiKey: String,
        preferredModel: String,
        voiceName: String,
        text: String,
        emotionStyle: String
    ): Boolean {
        val candidates = listOf(
            preferredModel.removePrefix("models/"),
            "gemini-3.8-flash-tts",
            "gemini-3.8-flash-lite-tts",
            "gemini-2.5-flash-preview-tts"
        ).filter { it.isNotBlank() }.distinct()

        for (model in candidates) {
            val attempt = runCatching {
                val partObj = JSONObject().put("text", text)
                if ("3.8" in model) {
                    partObj.put("speechMetadata", JSONObject().put("style", emotionStyle))
                }

                val payload = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(partObj))))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("responseModalities", JSONArray().put("AUDIO"))
                            .put(
                                "speechConfig",
                                JSONObject().put(
                                    "voiceConfig",
                                    JSONObject().put(
                                        "prebuiltVoiceConfig",
                                        JSONObject().put("voiceName", voiceName.ifBlank { "Charon" })
                                    )
                                )
                            )
                    )

                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                    .header("x-goog-api-key", apiKey)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()

                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("TTS HTTP ${resp.code}")
                    val body = resp.body?.string().orEmpty()
                    val parts = JSONObject(body)
                        .optJSONArray("candidates")?.optJSONObject(0)
                        ?.optJSONObject("content")?.optJSONArray("parts")
                        ?: throw IllegalStateException("No audio parts")

                    for (i in 0 until parts.length()) {
                        val inline = parts.getJSONObject(i).optJSONObject("inlineData")
                        if (inline != null && inline.optString("data").isNotBlank()) {
                            val raw = Base64.decode(inline.getString("data"), Base64.DEFAULT)
                            playPcm24kAudio(stripWavHeaderIfPresent(raw))
                            return@runCatching true
                        }
                    }
                    false
                }
            }
            if (attempt.getOrDefault(false)) return true
        }
        return false
    }

    private fun tryOpenAiNeuralTts(apiKey: String, text: String): Boolean {
        return runCatching {
            val payload = JSONObject()
                .put("model", "gpt-4o-mini-tts")
                .put("voice", "onyx")
                .put("input", text)
                .put("response_format", "pcm")
            val req = Request.Builder()
                .url("https://api.openai.com/v1/audio/speech")
                .header("Authorization", "Bearer $apiKey")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val bytes = resp.body?.bytes() ?: return false
                playPcm24kAudio(bytes)
                true
            }
        }.getOrDefault(false)
    }

    private fun playPcm24kAudio(pcmBytes: ByteArray) {
        if (pcmBytes.isEmpty()) return
        val minBuf = AudioTrack.getMinBufferSize(
            24000,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(24000)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeAudioTrack = track
        track.play()
        try {
            var offset = 0
            val step = 4800
            while (offset < pcmBytes.size && _isSpeaking.value) {
                val len = minOf(step, pcmBytes.size - offset)
                track.write(pcmBytes, offset, len)
                offset += len
            }
        } finally {
            runCatching {
                track.stop()
                track.release()
            }
            if (activeAudioTrack === track) activeAudioTrack = null
        }
    }

    private fun speakWithAndroidFallback(clean: String, profile: AssistantProfile, emotion: EmotionalState) {
        if (!androidTtsReady) return
        val pitch = (profile.ttsPitch + emotion.mood.ttsPitchDelta).coerceIn(0.6f, 1.5f)
        val rate = (profile.ttsSpeechRate + emotion.mood.ttsRateDelta).coerceIn(0.6f, 1.5f)
        androidTts?.setPitch(pitch)
        androidTts?.setSpeechRate(rate)
        androidTts?.speak(clean.take(1500), TextToSpeech.QUEUE_FLUSH, null, "aether_${System.currentTimeMillis()}")
    }

    fun stopSpeaking() {
        speakJob?.cancel()
        speakJob = null
        _isSpeaking.value = false
        runCatching {
            activeAudioTrack?.pause()
            activeAudioTrack?.flush()
            activeAudioTrack?.stop()
            activeAudioTrack?.release()
        }
        activeAudioTrack = null
        androidTts?.stop()
    }

    fun startSingleShotListening(
        onResult: (String) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Speech recognition service not available on this device.")
            return
        }
        stopListening()
        stopSpeaking()
        _partialTranscript.value = ""
        _isListening.value = true

        val sr = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                _isListening.value = false
            }

            override fun onError(error: Int) {
                _isListening.value = false
                _partialTranscript.value = ""
                onError("Voice capture ended (code $error)")
            }

            override fun onResults(results: Bundle?) {
                _isListening.value = false
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                    .trim()
                _partialTranscript.value = ""
                if (spoken.isNotBlank()) onResult(spoken)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (partial.isNotBlank()) _partialTranscript.value = partial
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        sr.startListening(intent)
    }

    fun stopListening() {
        _isListening.value = false
        _partialTranscript.value = ""
        recognizer?.stopListening()
        recognizer?.destroy()
        recognizer = null
    }

    fun shutdown() {
        stopListening()
        stopSpeaking()
        androidTts?.shutdown()
        androidTts = null
    }

    companion object {
        fun stripWavHeaderIfPresent(bytes: ByteArray): ByteArray {
            if (bytes.size > 44 &&
                bytes[0] == 'R'.code.toByte() &&
                bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() &&
                bytes[3] == 'F'.code.toByte()
            ) {
                return bytes.copyOfRange(44, bytes.size)
            }
            return bytes
        }

        fun sanitizeForSpeech(markdown: String): String {
            return markdown
                .replace(Regex("""```[\s\S]*?```"""), " code snippet omitted. ")
                .replace(Regex("""\[MOOD:[^\]]+\]"""), "")
                .replace(Regex("""[#*_`~>]"""), "")
                .replace(Regex("""https?://\S+"""), "a link")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }
    }
}
