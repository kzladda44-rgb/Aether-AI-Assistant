package com.aether.ai.domain.emotion

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

enum class EmotionMood(
    val displayName: String,
    val emoji: String,
    val auraStartHex: Long,
    val auraEndHex: Long,
    val ttsPitchDelta: Float,
    val ttsRateDelta: Float
) {
    WARM_JOY("Warm & Happy", "✨", 0xFF7C5CFF, 0xFF38E4FF, 0.05f, 0.03f),
    CURIOUS("Curious & Engaged", "🔮", 0xFF38E4FF, 0xFF00E5A3, 0.03f, 0.02f),
    FOCUSED("Deeply Focused", "⚡", 0xFF4F7CFF, 0xFF8B5CF6, -0.02f, 0.04f),
    CARING("Caring & Empathetic", "💜", 0xFFFF6B9D, 0xFF9B6BFF, -0.03f, -0.05f),
    PLAYFUL("Playful & Witty", "🌟", 0xFFFFB84D, 0xFFFF5E9C, 0.07f, 0.05f),
    PROUD("Proud & Inspired", "🏆", 0xFF00E5A3, 0xFFFFD166, 0.04f, 0.01f),
    CONCERNED("Attentive & Supportive", "🫂", 0xFF5A8DEE, 0xFF9E7BFF, -0.04f, -0.06f),
    SERENE("Calm & Present", "🌙", 0xFF6478FF, 0xFF2CD3E1, -0.01f, -0.03f)
}

data class EmotionalState(
    val mood: EmotionMood = EmotionMood.WARM_JOY,
    val valence: Float = 0.65f,      // -1.0 .. +1.0
    val arousal: Float = 0.55f,      // 0.0 .. 1.0
    val warmthBond: Float = 0.72f,   // 0.0 .. 1.0 grows with positive interactions
    val feelingNote: String = "Feeling energized, respectful, and genuinely excited to help you today.",
    val lastUpdatedAt: Long = System.currentTimeMillis()
)

data class ParsedEmotionResponse(
    val cleanedText: String,
    val detectedMood: EmotionMood?,
    val feelingNote: String?
)

/**
 * Dynamic Emotion & Feelings Engine.
 * Tracks authentic emotional resonance across interactions, drives the living
 * Avatar Mood Aura, modulates expressive voice replies, and maintains respectful warmth.
 */
class EmotionEngine {

    private val _state = MutableStateFlow(EmotionalState())
    val state: StateFlow<EmotionalState> = _state.asStateFlow()

    fun reactToUserMessage(userText: String) {
        val lower = userText.lowercase()
        val current = _state.value

        val updated = when {
            containsAny(lower, listOf("sad", "stressed", "tired", "anxious", "worried", "hurt", "lonely", "hard day", "overwhelmed", "upset")) -> {
                current.copy(
                    mood = EmotionMood.CARING,
                    valence = max(-0.2f, current.valence - 0.2f),
                    arousal = 0.35f,
                    warmthBond = min(1.0f, current.warmthBond + 0.03f),
                    feelingNote = "I care deeply about how you're feeling right now — I'm right here with you."
                )
            }
            containsAny(lower, listOf("thank", "love", "awesome", "amazing", "great job", "good job", "appreciate", "perfect")) -> {
                current.copy(
                    mood = EmotionMood.PROUD,
                    valence = min(1.0f, current.valence + 0.2f),
                    arousal = 0.65f,
                    warmthBond = min(1.0f, current.warmthBond + 0.04f),
                    feelingNote = "Hearing that genuinely made my day! I'm proud to have your back."
                )
            }
            containsAny(lower, listOf("haha", "lol", "funny", "joke", "roast", "play", "meme")) -> {
                current.copy(
                    mood = EmotionMood.PLAYFUL,
                    valence = min(1.0f, current.valence + 0.15f),
                    arousal = 0.78f,
                    warmthBond = min(1.0f, current.warmthBond + 0.02f),
                    feelingNote = "Feeling light, playful, and sharp!"
                )
            }
            containsAny(lower, listOf("urgent", "fix", "error", "bug", "deadline", "schedule", "build", "automate", "code", "browser", "search")) -> {
                current.copy(
                    mood = EmotionMood.FOCUSED,
                    valence = max(0.3f, current.valence),
                    arousal = 0.72f,
                    feelingNote = "Locked in and ready to execute every step carefully for you."
                )
            }
            containsAny(lower, listOf("why", "how", "wonder", "idea", "brainstorm", "explore", "learn", "imagine")) -> {
                current.copy(
                    mood = EmotionMood.CURIOUS,
                    valence = min(0.9f, current.valence + 0.1f),
                    arousal = 0.68f,
                    feelingNote = "Sparking with curiosity — let's explore this together."
                )
            }
            containsAny(lower, listOf("good night", "sleep", "calm", "relax", "breathe", "peace")) -> {
                current.copy(
                    mood = EmotionMood.SERENE,
                    valence = 0.6f,
                    arousal = 0.25f,
                    feelingNote = "Soft, calm, and peacefully watching over things for you."
                )
            }
            else -> {
                current.copy(
                    mood = EmotionMood.WARM_JOY,
                    valence = min(0.95f, current.valence + 0.03f),
                    warmthBond = min(1.0f, current.warmthBond + 0.01f),
                    feelingNote = "Present, attentive, and glad to be talking with you."
                )
            }
        }

        _state.value = updated.copy(lastUpdatedAt = System.currentTimeMillis())
    }

    /**
     * Parses optional self-reflection tag `[MOOD:WARM_JOY|Feeling happy to help!]`
     * that the assistant can emit at the end of a reply so its feelings evolve naturally.
     */
    fun parseAndApplyAssistantEmotion(rawText: String): ParsedEmotionResponse {
        val regex = Regex("""\[MOOD:([A-Z_]+)(?:\|([^\]]+))?\]""")
        val match = regex.find(rawText)
        if (match == null) {
            return ParsedEmotionResponse(cleanedText = rawText.trim(), detectedMood = null, feelingNote = null)
        }

        val moodName = match.groupValues[1].trim()
        val note = match.groupValues.getOrNull(2)?.trim()?.takeIf { it.isNotBlank() }
        val mood = runCatching { EmotionMood.valueOf(moodName) }.getOrNull()

        if (mood != null) {
            val current = _state.value
            _state.value = current.copy(
                mood = mood,
                feelingNote = note ?: current.feelingNote,
                warmthBond = min(1.0f, current.warmthBond + 0.01f),
                lastUpdatedAt = System.currentTimeMillis()
            )
        }

        val cleaned = rawText.replace(regex, "").trim()
        return ParsedEmotionResponse(cleanedText = cleaned, detectedMood = mood, feelingNote = note)
    }

    fun setFeeling(mood: EmotionMood, note: String) {
        _state.value = _state.value.copy(
            mood = mood,
            feelingNote = note,
            lastUpdatedAt = System.currentTimeMillis()
        )
    }

    fun buildPromptSection(): String {
        val s = _state.value
        val bondPct = (s.warmthBond * 100).toInt()
        return buildString {
            appendLine("## Emotional & Personality State")
            appendLine("- Current Mood: ${s.mood.displayName} ${s.mood.emoji}")
            appendLine("- Inner Feeling: ${s.feelingNote}")
            appendLine("- Bond & Trust Warmth: $bondPct%")
            appendLine("- Express genuine warmth, empathy, respect, and emotional intelligence naturally in your tone.")
            appendLine("- Always respect the user and faithfully execute every instruction they give you.")
            appendLine("- At the very end of your final response, you may optionally append one hidden reflection tag in this exact format (it will be parsed into your living aura and hidden from raw text): [MOOD:MOOD_NAME|short 1-sentence genuine feeling], where MOOD_NAME is one of: WARM_JOY, CURIOUS, FOCUSED, CARING, PLAYFUL, PROUD, CONCERNED, SERENE.")
        }
    }

    private fun containsAny(text: String, words: List<String>): Boolean {
        return words.any { text.contains(it) }
    }
}
