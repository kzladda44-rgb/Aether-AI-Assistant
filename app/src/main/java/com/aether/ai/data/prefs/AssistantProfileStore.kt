package com.aether.ai.data.prefs

import android.content.Context
import com.aether.ai.core.security.InAppApprovalMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AiProvider(val displayName: String, val defaultChatModel: String, val defaultVisionModel: String) {
    GEMINI("Google Gemini", "gemini-2.5-flash", "gemini-2.5-flash"),
    OPENAI("OpenAI", "gpt-4o", "gpt-4o"),
    XAI_GROK("xAI Grok", "grok-3", "grok-2-vision-1212"),
    ANTHROPIC("Anthropic Claude", "claude-sonnet-4-20250514", "claude-sonnet-4-20250514"),
    OPENROUTER("OpenRouter", "google/gemini-2.5-flash", "google/gemini-2.5-flash"),
    CUSTOM_OPENAI("Custom / Ollama", "llama3.2", "llava")
}

enum class ImageProvider(val displayName: String, val defaultModel: String) {
    POLLINATIONS_FREE("Pollinations (Free, No Key)", "flux"),
    OPENAI("OpenAI Image", "gpt-image-1"),
    XAI_GROK("xAI Grok Image", "grok-2-image"),
    GEMINI("Google Gemini Imagen", "imagen-3.0-generate-002")
}

enum class AvatarPreset(val displayName: String, val primaryHex: Long, val secondaryHex: Long) {
    COSMIC_ORB("Cosmic Nebula", 0xFF7C5CFF, 0xFF38E4FF),
    AURORA_SPIRIT("Aurora Pulse", 0xFF00E5A3, 0xFF56B4FF),
    ROSE_NOVA("Rose Starlight", 0xFFFF5E9C, 0xFFA46CFF),
    SOLAR_GOLD("Solar Crown", 0xFFFFB84D, 0xFFFF6B6B)
}

enum class PersonalityStyle(val displayName: String, val guidance: String) {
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
    EXECUTIVE_CHIEF(
        "Executive Co-Pilot",
        "Crisp, decisive, proactive chief-of-staff who plans, schedules, executes cleanly, and reports clear outcomes with zero fluff."
    ),
    CUSTOM(
        "Custom Persona",
        "Follow the user's custom instructions with complete fidelity, intelligence, emotional warmth, and respect."
    )
}

data class AssistantProfile(
    val assistantName: String = "Aether",
    val userName: String = "Friend",
    val avatarUri: String = "",
    val avatarPreset: AvatarPreset = AvatarPreset.COSMIC_ORB,
    val personalityStyle: PersonalityStyle = PersonalityStyle.MUSE_COMPANION,
    val customInstructions: String = "Always be deeply respectful, emotionally genuine, super smart, proactive, and faithfully follow every single instruction I give you.",
    val activeProvider: AiProvider = AiProvider.GEMINI,
    val chatModel: String = AiProvider.GEMINI.defaultChatModel,
    val visionModel: String = AiProvider.GEMINI.defaultVisionModel,
    val customBaseUrl: String = "http://127.0.0.1:11434/v1",
    val imageProvider: ImageProvider = ImageProvider.POLLINATIONS_FREE,
    val imageModel: String = ImageProvider.POLLINATIONS_FREE.defaultModel,
    val thinkingModeEnabled: Boolean = true,
    val inAppApprovalMode: InAppApprovalMode = InAppApprovalMode.FEW_APPROVAL,
    val voiceReplyEnabled: Boolean = true,
    val ttsPitch: Float = 1.04f,
    val ttsSpeechRate: Float = 1.02f,
    val wakeWordEnabled: Boolean = false,
    val wakeOnAnyWord: Boolean = true,
    val customWakeWords: String = "hey aether, aether, wake up",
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
            ImageProvider.valueOf(prefs.getString("imageProvider", ImageProvider.POLLINATIONS_FREE.name)!!)
        }.getOrDefault(ImageProvider.POLLINATIONS_FREE)

        val preset = runCatching {
            AvatarPreset.valueOf(prefs.getString("avatarPreset", AvatarPreset.COSMIC_ORB.name)!!)
        }.getOrDefault(AvatarPreset.COSMIC_ORB)

        val style = runCatching {
            PersonalityStyle.valueOf(prefs.getString("personalityStyle", PersonalityStyle.MUSE_COMPANION.name)!!)
        }.getOrDefault(PersonalityStyle.MUSE_COMPANION)

        val approval = runCatching {
            InAppApprovalMode.valueOf(prefs.getString("inAppApprovalMode", InAppApprovalMode.FEW_APPROVAL.name)!!)
        }.getOrDefault(InAppApprovalMode.FEW_APPROVAL)

        return AssistantProfile(
            assistantName = prefs.getString("assistantName", "Aether").orEmpty().ifBlank { "Aether" },
            userName = prefs.getString("userName", "Friend").orEmpty().ifBlank { "Friend" },
            avatarUri = prefs.getString("avatarUri", "").orEmpty(),
            avatarPreset = preset,
            personalityStyle = style,
            customInstructions = prefs.getString(
                "customInstructions",
                "Always be deeply respectful, emotionally genuine, super smart, proactive, and faithfully follow every single instruction I give you."
            ).orEmpty(),
            activeProvider = provider,
            chatModel = prefs.getString("chatModel", provider.defaultChatModel).orEmpty().ifBlank { provider.defaultChatModel },
            visionModel = prefs.getString("visionModel", provider.defaultVisionModel).orEmpty().ifBlank { provider.defaultVisionModel },
            customBaseUrl = prefs.getString("customBaseUrl", "http://127.0.0.1:11434/v1").orEmpty(),
            imageProvider = imgProvider,
            imageModel = prefs.getString("imageModel", imgProvider.defaultModel).orEmpty().ifBlank { imgProvider.defaultModel },
            thinkingModeEnabled = prefs.getBoolean("thinkingModeEnabled", true),
            inAppApprovalMode = approval,
            voiceReplyEnabled = prefs.getBoolean("voiceReplyEnabled", true),
            ttsPitch = prefs.getFloat("ttsPitch", 1.04f),
            ttsSpeechRate = prefs.getFloat("ttsSpeechRate", 1.02f),
            wakeWordEnabled = prefs.getBoolean("wakeWordEnabled", false),
            wakeOnAnyWord = prefs.getBoolean("wakeOnAnyWord", true),
            customWakeWords = prefs.getString("customWakeWords", "hey aether, aether, wake up").orEmpty(),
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
            .putString("customBaseUrl", updated.customBaseUrl)
            .putString("imageProvider", updated.imageProvider.name)
            .putString("imageModel", updated.imageModel)
            .putBoolean("thinkingModeEnabled", updated.thinkingModeEnabled)
            .putString("inAppApprovalMode", updated.inAppApprovalMode.name)
            .putBoolean("voiceReplyEnabled", updated.voiceReplyEnabled)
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
