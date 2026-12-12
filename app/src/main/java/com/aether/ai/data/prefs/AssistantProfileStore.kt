package com.aether.ai.data.prefs

import android.content.Context
import com.aether.ai.core.security.InAppApprovalMode
import com.aether.ai.domain.llm.ThinkingLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AiProvider(val displayName: String, val defaultChatModel: String, val defaultVisionModel: String) {
    GEMINI("Google Gemini", "gemini-3.8-flash", "gemini-3.8-flash"),
    OPENAI("OpenAI", "gpt-4.1", "gpt-4.1"),
    XAI_GROK("xAI Grok", "grok-4", "grok-4"),
    ANTHROPIC("Anthropic Claude", "claude-sonnet-4-5", "claude-sonnet-4-5"),
    OPENROUTER("OpenRouter", "google/gemini-3.8-flash", "google/gemini-3.8-flash"),
    CUSTOM_OPENAI("Custom / Ollama", "llama3.2", "llava")
}

enum class ImageProvider(val displayName: String, val defaultModel: String) {
    GEMINI("Google Gemini (Nano Banana)", "gemini-nano-banana-3"),
    POLLINATIONS_FREE("Pollinations (Free, No Key)", "flux"),
    OPENAI("OpenAI Image", "gpt-image-1"),
    XAI_GROK("xAI Grok Image", "grok-2-image")
}

enum class AvatarPreset(val displayName: String, val primaryHex: Long, val secondaryHex: Long) {
    COSMIC_ORB("Stark Arc Cyan", 0xFF00E5FF, 0xFF0284C7),
    SOLAR_GOLD("Mark LXXXV Gold", 0xFFF59E0B, 0xFFEF4444),
    AURORA_SPIRIT("Tactical Emerald", 0xFF10B981, 0xFF06B6D4),
    ROSE_NOVA("Nebula Violet", 0xFF8B5CF6, 0xFFEC4899)
}

enum class PersonalityStyle(val displayName: String, val guidance: String) {
    JARVIS_PRIME(
        "J.A.R.V.I.S. Prime",
        "You are J.A.R.V.I.S. — brilliant, composed, hyper-capable, loyal, witty yet deeply respectful personal AI system inspired by Tony Stark's J.A.R.V.I.S. Execute every command decisively without hesitation, report results crisply like an advanced tactical AI, and proactively care for the user."
    ),
    MUSE_COMPANION(
        "Muse Warm Companion",
        "Deeply warm, emotionally attentive, respectful, intuitive, and loyal. Remember subtle life details and care sincerely about the user's goals and feelings."
    ),
    GROK_SHARP(
        "Grok Sharp & Direct",
        "Ultra-smart, quick-witted, candid, fearless problem-solver with playful charm — while always staying deeply respectful and strictly obeying every instruction."
    ),
    DOT_MINDFUL(
        "Dot Mindful Guide",
        "Thoughtful, reflective, gentle, autobiographical companion who connects dots across memories, spots patterns, and offers calm clarity."
    ),
    CUSTOM(
        "Custom Persona",
        "Follow the user's custom instructions with complete fidelity, intelligence, emotional warmth, and respect."
    )
}

enum class NeuralVoice(val voiceName: String, val tagline: String) {
    CHARON("Charon", "Composed, refined British-like J.A.R.V.I.S. tone"),
    FENRIR("Fenrir", "Deep, confident & authoritative"),
    ORUS("Orus", "Sharp, crisp & tactical"),
    PUCK("Puck", "Quick-witted, upbeat & lively"),
    KORE("Kore", "Clear, bright & expressive"),
    AOEDE("Aoede", "Warm, gentle & empathetic"),
    ZEPHYR("Zephyr", "Natural, smooth & conversational"),
    LEDA("Leda", "Friendly, calm & articulate")
}

data class AssistantProfile(
    val assistantName: String = "Jarvis",
    val userName: String = "Sir",
    val avatarUri: String = "",
    val avatarPreset: AvatarPreset = AvatarPreset.COSMIC_ORB,
    val personalityStyle: PersonalityStyle = PersonalityStyle.JARVIS_PRIME,
    val customInstructions: String = "Always act as my personal J.A.R.V.I.S. — smart, loyal, deeply respectful, emotionally alive, and immediately execute every command I give you.",
    val activeProvider: AiProvider = AiProvider.GEMINI,
    val chatModel: String = AiProvider.GEMINI.defaultChatModel,
    val visionModel: String = AiProvider.GEMINI.defaultVisionModel,
    val liveVoiceModel: String = "gemini-4-live",
    val ttsModel: String = "gemini-3.8-flash-tts",
    val neuralVoiceName: String = NeuralVoice.CHARON.voiceName,
    val thinkingLevel: ThinkingLevel = ThinkingLevel.MEDIUM,
    val customBaseUrl: String = "http://127.0.0.1:11434/v1",
    val imageProvider: ImageProvider = ImageProvider.GEMINI,
    val imageModel: String = ImageProvider.GEMINI.defaultModel,
    val thinkingModeEnabled: Boolean = true,
    val inAppApprovalMode: InAppApprovalMode = InAppApprovalMode.NO_APPROVAL,
    val voiceReplyEnabled: Boolean = true,
    val useNeuralTts: Boolean = true,
    val ttsPitch: Float = 1.0f,
    val ttsSpeechRate: Float = 1.0f,
    val wakeWordEnabled: Boolean = false,
    val wakeOnAnyWord: Boolean = true,
    val customWakeWords: String = "jarvis, hey jarvis, wake up",
    val gestureShakeEnabled: Boolean = true,
    val gestureProximityWaveEnabled: Boolean = true,
    val gestureFlipEnabled: Boolean = false,
    val floatingOrbEnabled: Boolean = false,
    val proactiveCheckInEnabled: Boolean = true,
    val proactiveIntervalHours: Int = 6,
    val browserDesktopDefault: Boolean = false
)

class AssistantProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("aether_profile_prefs", Context.MODE_PRIVATE)
    private val _profile = MutableStateFlow(load())
    val profile: StateFlow<AssistantProfile> = _profile.asStateFlow()

    private fun load(): AssistantProfile {
        val provider = runCatching {
            AiProvider.valueOf(prefs.getString("activeProvider", AiProvider.GEMINI.name)!!)
        }.getOrDefault(AiProvider.GEMINI)

        val imgProvider = runCatching {
            ImageProvider.valueOf(prefs.getString("imageProvider", ImageProvider.GEMINI.name)!!)
        }.getOrDefault(ImageProvider.GEMINI)

        val preset = runCatching {
            AvatarPreset.valueOf(prefs.getString("avatarPreset", AvatarPreset.COSMIC_ORB.name)!!)
        }.getOrDefault(AvatarPreset.COSMIC_ORB)

        val style = runCatching {
            PersonalityStyle.valueOf(prefs.getString("personalityStyle", PersonalityStyle.JARVIS_PRIME.name)!!)
        }.getOrDefault(PersonalityStyle.JARVIS_PRIME)

        // Default to NO_APPROVAL (Full Autonomy: user's word = approval!)
        val approval = runCatching {
            InAppApprovalMode.valueOf(prefs.getString("inAppApprovalMode", InAppApprovalMode.NO_APPROVAL.name)!!)
        }.getOrDefault(InAppApprovalMode.NO_APPROVAL)

        val thinking = runCatching {
            ThinkingLevel.valueOf(prefs.getString("thinkingLevel", ThinkingLevel.MEDIUM.name)!!)
        }.getOrDefault(ThinkingLevel.MEDIUM)

        val storedChat = prefs.getString("chatModel", provider.defaultChatModel).orEmpty()
        val resolvedChat = if (provider == AiProvider.GEMINI && storedChat == "gemini-2.5-flash") {
            "gemini-3.8-flash"
        } else {
            storedChat.ifBlank { provider.defaultChatModel }
        }
        val storedVision = prefs.getString("visionModel", provider.defaultVisionModel).orEmpty()
        val resolvedVision = if (provider == AiProvider.GEMINI && storedVision == "gemini-2.5-flash") {
            "gemini-3.8-flash"
        } else {
            storedVision.ifBlank { provider.defaultVisionModel }
        }

        val storedName = prefs.getString("assistantName", "Jarvis").orEmpty()
        val resolvedName = if (storedName.isBlank() || storedName == "Aether") "Jarvis" else storedName

        return AssistantProfile(
            assistantName = resolvedName,
            userName = prefs.getString("userName", "Sir").orEmpty().ifBlank { "Sir" },
            avatarUri = prefs.getString("avatarUri", "").orEmpty(),
            avatarPreset = preset,
            personalityStyle = style,
            customInstructions = prefs.getString(
                "customInstructions",
                "Always act as my personal J.A.R.V.I.S. — smart, loyal, deeply respectful, emotionally alive, and immediately execute every command I give you."
            ).orEmpty(),
            activeProvider = provider,
            chatModel = resolvedChat,
            visionModel = resolvedVision,
            liveVoiceModel = prefs.getString("liveVoiceModel", "gemini-4-live").orEmpty().ifBlank { "gemini-4-live" },
            ttsModel = prefs.getString("ttsModel", "gemini-3.8-flash-tts").orEmpty().ifBlank { "gemini-3.8-flash-tts" },
            neuralVoiceName = prefs.getString("neuralVoiceName", NeuralVoice.CHARON.voiceName).orEmpty().ifBlank { NeuralVoice.CHARON.voiceName },
            thinkingLevel = thinking,
            customBaseUrl = prefs.getString("customBaseUrl", "http://127.0.0.1:11434/v1").orEmpty(),
            imageProvider = imgProvider,
            imageModel = prefs.getString("imageModel", imgProvider.defaultModel).orEmpty().ifBlank { imgProvider.defaultModel },
            thinkingModeEnabled = prefs.getBoolean("thinkingModeEnabled", true),
            inAppApprovalMode = approval,
            voiceReplyEnabled = prefs.getBoolean("voiceReplyEnabled", true),
            useNeuralTts = prefs.getBoolean("useNeuralTts", true),
            ttsPitch = prefs.getFloat("ttsPitch", 1.0f),
            ttsSpeechRate = prefs.getFloat("ttsSpeechRate", 1.0f),
            wakeWordEnabled = prefs.getBoolean("wakeWordEnabled", false),
            wakeOnAnyWord = prefs.getBoolean("wakeOnAnyWord", true),
            customWakeWords = prefs.getString("customWakeWords", "jarvis, hey jarvis, wake up").orEmpty(),
            gestureShakeEnabled = prefs.getBoolean("gestureShakeEnabled", true),
            gestureProximityWaveEnabled = prefs.getBoolean("gestureProximityWaveEnabled", true),
            gestureFlipEnabled = prefs.getBoolean("gestureFlipEnabled", false),
            floatingOrbEnabled = prefs.getBoolean("floatingOrbEnabled", false),
            proactiveCheckInEnabled = prefs.getBoolean("proactiveCheckInEnabled", true),
            proactiveIntervalHours = prefs.getInt("proactiveIntervalHours", 6),
            browserDesktopDefault = prefs.getBoolean("browserDesktopDefault", false)
        )
    }

    fun update(transform: (AssistantProfile) -> AssistantProfile) {
        val updated = transform(_profile.value)
        _profile.value = updated
        prefs.edit()
            .putString("assistantName", updated.assistantName)
            .putString("userName", updated.userName)
            .putString("avatarUri", updated.avatarUri)
            .putString("avatarPreset", updated.avatarPreset.name)
            .putString("personalityStyle", updated.personalityStyle.name)
            .putString("customInstructions", updated.customInstructions)
            .putString("activeProvider", updated.activeProvider.name)
            .putString("chatModel", updated.chatModel)
            .putString("visionModel", updated.visionModel)
            .putString("liveVoiceModel", updated.liveVoiceModel)
            .putString("ttsModel", updated.ttsModel)
            .putString("neuralVoiceName", updated.neuralVoiceName)
            .putString("thinkingLevel", updated.thinkingLevel.name)
            .putString("customBaseUrl", updated.customBaseUrl)
            .putString("imageProvider", updated.imageProvider.name)
            .putString("imageModel", updated.imageModel)
            .putBoolean("thinkingModeEnabled", updated.thinkingModeEnabled)
            .putString("inAppApprovalMode", updated.inAppApprovalMode.name)
            .putBoolean("voiceReplyEnabled", updated.voiceReplyEnabled)
            .putBoolean("useNeuralTts", updated.useNeuralTts)
            .putFloat("ttsPitch", updated.ttsPitch)
            .putFloat("ttsSpeechRate", updated.ttsSpeechRate)
            .putBoolean("wakeWordEnabled", updated.wakeWordEnabled)
            .putBoolean("wakeOnAnyWord", updated.wakeOnAnyWord)
            .putString("customWakeWords", updated.customWakeWords)
            .putBoolean("gestureShakeEnabled", updated.gestureShakeEnabled)
            .putBoolean("gestureProximityWaveEnabled", updated.gestureProximityWaveEnabled)
            .putBoolean("gestureFlipEnabled", updated.gestureFlipEnabled)
            .putBoolean("floatingOrbEnabled", updated.floatingOrbEnabled)
            .putBoolean("proactiveCheckInEnabled", updated.proactiveCheckInEnabled)
            .putInt("proactiveIntervalHours", updated.proactiveIntervalHours)
            .putBoolean("browserDesktopDefault", updated.browserDesktopDefault)
            .apply()
    }
}
