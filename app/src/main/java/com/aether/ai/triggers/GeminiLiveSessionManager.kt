package com.aether.ai.triggers

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Base64
import androidx.core.content.ContextCompat
import com.aether.ai.data.prefs.AssistantProfile
import com.aether.ai.domain.llm.LlmToolCall
import com.aether.ai.domain.llm.ThinkingLevel
import com.aether.ai.domain.llm.ToolSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.sqrt

enum class LiveConnectionState {
    IDLE,
    CONNECTING,
    LISTENING,
    SPEAKING,
    THINKING_OR_TOOL,
    ERROR
}

data class LiveTranscriptLine(
    val id: Long = System.nanoTime(),
    val isUser: Boolean,
    val text: String
)

data class JarvisLiveState(
    val isActive: Boolean = false,
    val connectionState: LiveConnectionState = LiveConnectionState.IDLE,
    val activeModel: String = "",
    val voiceName: String = "Charon",
    val isMuted: Boolean = false,
    val micLevel: Float = 0f,
    val speakerLevel: Float = 0f,
    val activeToolLabel: String = "",
    val currentUserCaption: String = "",
    val currentAssistantCaption: String = "",
    val transcript: List<LiveTranscriptLine> = emptyList(),
    val errorMessage: String = ""
)

/**
 * True Full-Duplex Real-Time Jarvis Voice Engine powered by Gemini Live API (`BidiGenerateContent` WebSocket).
 * - Streams 16kHz 16-bit PCM microphone audio with hardware AcousticEchoCanceler & NoiseSuppressor.
 * - Plays back 24kHz 16-bit PCM neural human voice audio in real time with instant barge-in interruption.
 * - Supports live subtitles (input/outputAudioTranscription) and real-time Jarvis tool execution!
 */
class GeminiLiveSessionManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // infinite for streaming WebSocket
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(JarvisLiveState())
    val state: StateFlow<JarvisLiveState> = _state.asStateFlow()

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var audioRecord: AudioRecord? = null
    @Volatile
    private var audioTrack: AudioTrack? = null
    @Volatile
    private var aec: AcousticEchoCanceler? = null
    @Volatile
    private var ns: NoiseSuppressor? = null
    private var micJob: Job? = null

    private var savedAudioMode: Int = AudioManager.MODE_NORMAL
    private var savedSpeakerphone: Boolean = false

    private val userTurnBuffer = StringBuilder()
    private val assistantTurnBuffer = StringBuilder()
    private var fallbackModelsQueue: MutableList<String> = mutableListOf()
    private var sessionSetupCompleted = false

    private var activeApiKey: String = ""
    private var activeSystemInstruction: String = ""
    private var activeTools: List<ToolSpec> = emptyList()
    private var activeProfile: AssistantProfile? = null
    private var onExecuteTool: (suspend (LlmToolCall) -> String)? = null
    private var onTurnCompleted: (suspend (userText: String, assistantText: String) -> Unit)? = null

    fun startSession(
        apiKey: String,
        profile: AssistantProfile,
        discoveredLiveModels: List<String>,
        systemInstruction: String,
        tools: List<ToolSpec>,
        executeTool: suspend (LlmToolCall) -> String,
        onTurnSaved: suspend (userText: String, assistantText: String) -> Unit
    ) {
        if (apiKey.isBlank()) {
            _state.value = JarvisLiveState(
                isActive = true,
                connectionState = LiveConnectionState.ERROR,
                errorMessage = "Gemini API key required for Live Voice. Add your Gemini key in Studio → AI Brain."
            )
            return
        }

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _state.value = JarvisLiveState(
                isActive = true,
                connectionState = LiveConnectionState.ERROR,
                errorMessage = "Microphone permission is required for Live Voice."
            )
            return
        }

        stopSession()

        activeApiKey = apiKey
        activeProfile = profile
        activeSystemInstruction = systemInstruction
        activeTools = tools
        onExecuteTool = executeTool
        onTurnCompleted = onTurnSaved

        // Build prioritized fallback list from user choice + live-discovered models + known 2026 Live models
        val candidates = (
            listOf(profile.liveVoiceModel) +
                discoveredLiveModels +
                listOf(
                    "gemini-4-live",
                    "gemini-3.8-live",
                    "gemini-2.5-flash-native-audio-preview-12-2025",
                    "gemini-2.5-flash-native-audio-dialog"
                )
            )
            .map { it.removePrefix("models/").trim() }
            .filter { it.isNotBlank() && "translate" !in it.lowercase() }
            .distinct()
            .toMutableList()

        fallbackModelsQueue = candidates
        val firstModel = fallbackModelsQueue.removeFirstOrNull() ?: "gemini-4-live"
        connectWithModel(firstModel, includeTools = true, includeThinking = true)
    }

    private fun connectWithModel(modelId: String, includeTools: Boolean = true, includeThinking: Boolean = true) {
        sessionSetupCompleted = false
        val profile = activeProfile ?: return

        _state.value = _state.value.copy(
            isActive = true,
            connectionState = LiveConnectionState.CONNECTING,
            activeModel = modelId,
            voiceName = profile.neuralVoiceName,
            errorMessage = ""
        )

        val wsUrl = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$activeApiKey"
        val request = Request.Builder().url(wsUrl).build()

        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                val setupPayload = buildSetupJson(
                    modelId = modelId,
                    voiceName = profile.neuralVoiceName,
                    thinkingLevel = if (includeThinking) profile.thinkingLevel else ThinkingLevel.AUTO,
                    systemInstruction = activeSystemInstruction,
                    tools = if (includeTools) activeTools else emptyList()
                )
                ws.send(setupPayload.toString())
            }

            override fun onMessage(ws: WebSocket, text: String) {
                handleServerJson(ws, text)
            }

            override fun onMessage(ws: WebSocket, bytes: okio.ByteString) {
                handleServerJson(ws, bytes.utf8())
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                if (!sessionSetupCompleted && _state.value.isActive) {
                    if (includeThinking) {
                        connectWithModel(modelId, includeTools = includeTools, includeThinking = false)
                        return
                    }
                    if (fallbackModelsQueue.isNotEmpty()) {
                        connectWithModel(fallbackModelsQueue.removeFirst(), includeTools = true, includeThinking = false)
                        return
                    }
                }
                stopAudioHardware()
                _state.value = _state.value.copy(
                    connectionState = LiveConnectionState.ERROR,
                    errorMessage = t.message ?: "Live connection dropped"
                )
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (!sessionSetupCompleted && _state.value.isActive) {
                    if (includeThinking) {
                        connectWithModel(modelId, includeTools = includeTools, includeThinking = false)
                        return
                    }
                    if (includeTools && (code == 1007 || code == 1008)) {
                        connectWithModel(modelId, includeTools = false, includeThinking = false)
                        return
                    }
                    if (fallbackModelsQueue.isNotEmpty()) {
                        connectWithModel(fallbackModelsQueue.removeFirst(), includeTools = true, includeThinking = false)
                        return
                    }
                }
                stopAudioHardware()
                if (_state.value.isActive && code != 1000) {
                    _state.value = _state.value.copy(
                        connectionState = LiveConnectionState.ERROR,
                        errorMessage = if (reason.isNotBlank()) "Session closed ($code): $reason" else "Live session ended (code $code)"
                    )
                }
            }
        })
    }

    private fun handleServerJson(ws: WebSocket, raw: String) {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return

        if (json.has("setupComplete")) {
            sessionSetupCompleted = true
            startAudioHardware()
            _state.value = _state.value.copy(
                connectionState = LiveConnectionState.LISTENING,
                errorMessage = ""
            )
            return
        }

        // Handle real-time tool calls during live voice!
        val toolCallObj = json.optJSONObject("toolCall")
        if (toolCallObj != null) {
            val fcs = toolCallObj.optJSONArray("functionCalls")
            if (fcs != null && fcs.length() > 0) {
                scope.launch {
                    val responses = JSONArray()
                    for (i in 0 until fcs.length()) {
                        val fc = fcs.getJSONObject(i)
                        val callId = fc.optString("id", "call_$i")
                        val name = fc.getString("name")
                        val argsStr = (fc.optJSONObject("args") ?: JSONObject()).toString()
                        _state.value = _state.value.copy(
                            connectionState = LiveConnectionState.THINKING_OR_TOOL,
                            activeToolLabel = name.replace("_", " ")
                        )
                        val output = runCatching {
                            onExecuteTool?.invoke(LlmToolCall(callId, name, argsStr)) ?: "Done"
                        }.getOrElse { "Error: ${it.message}" }

                        responses.put(
                            JSONObject()
                                .put("id", callId)
                                .put("name", name)
                                .put("response", JSONObject().put("result", output))
                        )
                    }
                    _state.value = _state.value.copy(activeToolLabel = "")
                    val toolReply = JSONObject().put(
                        "toolResponse",
                        JSONObject().put("functionResponses", responses)
                    )
                    ws.send(toolReply.toString())
                }
            }
            return
        }

        val serverContent = json.optJSONObject("serverContent") ?: return

        // Instant Barge-In: user started speaking while Jarvis was talking -> flush playback immediately!
        if (serverContent.optBoolean("interrupted", false)) {
            flushPlaybackImmediately()
            _state.value = _state.value.copy(
                connectionState = LiveConnectionState.LISTENING,
                speakerLevel = 0f
            )
        }

        // Live transcripts (what the user said & what Jarvis is saying)
        serverContent.optJSONObject("inputTranscription")?.optString("text")?.let { txt ->
            if (txt.isNotBlank()) {
                userTurnBuffer.append(txt)
                _state.value = _state.value.copy(currentUserCaption = userTurnBuffer.toString().trim())
            }
        }
        serverContent.optJSONObject("outputTranscription")?.optString("text")?.let { txt ->
            if (txt.isNotBlank()) {
                assistantTurnBuffer.append(txt)
                _state.value = _state.value.copy(currentAssistantCaption = assistantTurnBuffer.toString().trim())
            }
        }

        // Play back incoming 24kHz PCM audio chunks immediately!
        val parts = serverContent.optJSONObject("modelTurn")?.optJSONArray("parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                val inline = p.optJSONObject("inlineData")
                if (inline != null && inline.optString("mimeType", "").startsWith("audio/")) {
                    val pcmBytes = Base64.decode(inline.getString("data"), Base64.DEFAULT)
                    if (pcmBytes.isNotEmpty()) {
                        playPcmChunk(pcmBytes)
                    }
                }
            }
        }

        if (serverContent.optBoolean("turnComplete", false)) {
            val uText = userTurnBuffer.toString().trim()
            val aText = assistantTurnBuffer.toString().trim()
            userTurnBuffer.clear()
            assistantTurnBuffer.clear()

            val updatedTranscript = _state.value.transcript.toMutableList()
            if (uText.isNotBlank()) updatedTranscript.add(LiveTranscriptLine(isUser = true, text = uText))
            if (aText.isNotBlank()) updatedTranscript.add(LiveTranscriptLine(isUser = false, text = aText))

            _state.value = _state.value.copy(
                connectionState = LiveConnectionState.LISTENING,
                speakerLevel = 0f,
                currentUserCaption = "",
                currentAssistantCaption = "",
                transcript = updatedTranscript.takeLast(24)
            )

            if (uText.isNotBlank() || aText.isNotBlank()) {
                scope.launch { onTurnCompleted?.invoke(uText, aText) }
            }
        }
    }

    fun toggleMute() {
        _state.value = _state.value.copy(isMuted = !_state.value.isMuted)
    }

    fun sendLiveTextHint(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val msg = JSONObject().put(
            "clientContent",
            JSONObject()
                .put(
                    "turns",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", clean)))
                    )
                )
                .put("turnComplete", true)
        )
        webSocket?.send(msg.toString())
    }

    fun stopSession() {
        _state.value = JarvisLiveState(isActive = false, connectionState = LiveConnectionState.IDLE)
        runCatching { webSocket?.close(1000, "User ended live call") }
        webSocket = null
        stopAudioHardware()
        userTurnBuffer.clear()
        assistantTurnBuffer.clear()
    }

    @SuppressLint("MissingPermission")
    private fun startAudioHardware() {
        stopAudioHardware()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        savedAudioMode = am.mode
        @Suppress("DEPRECATION")
        savedSpeakerphone = am.isSpeakerphoneOn
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = true

        // 24kHz 16-bit mono low-latency AudioTrack for Gemini Live neural voice output
        val outMinBuf = AudioTrack.getMinBufferSize(
            OUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(OUT_SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(outMinBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track.play()
        audioTrack = track

        // 16kHz 16-bit mono AudioRecord with hardware Echo Cancellation & Noise Suppression!
        val inMinBuf = AudioRecord.getMinBufferSize(
            IN_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val rec = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            IN_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            inMinBuf * 2
        )

        if (AcousticEchoCanceler.isAvailable()) {
            aec = AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
        }
        if (NoiseSuppressor.isAvailable()) {
            ns = NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true }
        }

        audioRecord = rec
        rec.startRecording()

        micJob = scope.launch {
            val chunkBytes = 3200 // 100ms at 16kHz 16-bit mono
            val buf = ByteArray(chunkBytes)
            while (isActive && _state.value.isActive) {
                val read = rec.read(buf, 0, buf.size)
                if (read <= 0) continue
                if (_state.value.isMuted) {
                    _state.value = _state.value.copy(micLevel = 0f)
                    continue
                }

                val rms = computePcm16Rms(buf, read)
                _state.value = _state.value.copy(micLevel = rms)

                val b64 = Base64.encodeToString(buf, 0, read, Base64.NO_WRAP)
                val frame = JSONObject().put(
                    "realtimeInput",
                    JSONObject().put(
                        "audio",
                        JSONObject()
                            .put("data", b64)
                            .put("mimeType", "audio/pcm;rate=16000")
                    )
                )
                webSocket?.send(frame.toString())
            }
        }
    }

    private fun playPcmChunk(pcm: ByteArray) {
        val track = audioTrack ?: return
        val rms = computePcm16Rms(pcm, pcm.size)
        _state.value = _state.value.copy(
            connectionState = LiveConnectionState.SPEAKING,
            speakerLevel = rms
        )
        runCatching {
            track.write(pcm, 0, pcm.size)
        }
    }

    private fun flushPlaybackImmediately() {
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.play()
        }
    }

    private fun stopAudioHardware() {
        micJob?.cancel()
        micJob = null
        runCatching { aec?.release() }
        aec = null
        runCatching { ns?.release() }
        ns = null
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null

        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.mode = savedAudioMode
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = savedSpeakerphone
        }
    }

    companion object {
        private const val IN_SAMPLE_RATE = 16000
        private const val OUT_SAMPLE_RATE = 24000

        fun buildSetupJson(
            modelId: String,
            voiceName: String,
            thinkingLevel: ThinkingLevel,
            systemInstruction: String,
            tools: List<ToolSpec>
        ): JSONObject {
            val cleanModel = modelId.removePrefix("models/")
            val genConfig = JSONObject()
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

            val enableBgThinking = "gemini-4-live" in cleanModel.lowercase() &&
                thinkingLevel in setOf(ThinkingLevel.LOW, ThinkingLevel.MEDIUM, ThinkingLevel.HIGH)

            if (enableBgThinking) {
                genConfig.put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel.geminiValue))
            }

            val setupObj = JSONObject()
                .put("model", "models/$cleanModel")
                .put("generationConfig", genConfig)
                .put("inputAudioTranscription", JSONObject())
                .put("outputAudioTranscription", JSONObject())
                .put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                )

            if (tools.isNotEmpty()) {
                val decls = JSONArray()
                // Include top high-value Jarvis live tools (keep schema tight for ultra-low Live latency)
                tools.take(20).forEach { spec ->
                    val decl = JSONObject()
                        .put("name", spec.name)
                        .put("description", spec.description)
                    if (enableBgThinking) {
                        decl.put("behavior", "NON_BLOCKING")
                    }
                    if (spec.parameters.isNotEmpty()) {
                        val props = JSONObject()
                        val req = JSONArray()
                        spec.parameters.forEach { p ->
                            props.put(p.name, JSONObject().put("type", p.type).put("description", p.description))
                            if (p.required) req.put(p.name)
                        }
                        val schema = JSONObject().put("type", "object").put("properties", props)
                        if (req.length() > 0) schema.put("required", req)
                        decl.put("parameters", schema)
                    }
                    decls.put(decl)
                }
                setupObj.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", decls)))
            }

            return JSONObject().put("setup", setupObj)
        }

        private fun computePcm16Rms(bytes: ByteArray, length: Int): Float {
            if (length < 2) return 0f
            var sumSq = 0.0
            var samples = 0
            var i = 0
            while (i + 1 < length) {
                val sample = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF)).toShort().toDouble()
                sumSq += sample * sample
                samples++
                i += 2
            }
            if (samples == 0) return 0f
            val rms = sqrt(sumSq / samples) / 14000.0
            return min(1f, rms.toFloat().coerceAtLeast(0f))
        }
    }
}
