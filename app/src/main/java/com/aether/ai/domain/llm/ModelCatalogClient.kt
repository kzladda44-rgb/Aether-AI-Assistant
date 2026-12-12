package com.aether.ai.domain.llm

import com.aether.ai.data.prefs.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class ThinkingLevel(val label: String, val geminiValue: String?, val openAiEffort: String?, val claudeBudget: Int) {
    AUTO("Auto", null, null, 0),
    OFF("Off / Minimal", "MINIMAL", "minimal", 0),
    LOW("Low", "LOW", "low", 2048),
    MEDIUM("Medium", "MEDIUM", "medium", 8192),
    HIGH("High", "HIGH", "high", 16384),
    XHIGH("Max / XHigh", "XHIGH", "high", 32768)
}

enum class ModelKind {
    CHAT,
    LIVE_VOICE,
    TTS,
    IMAGE,
    OTHER
}

data class DiscoveredModel(
    val id: String,
    val displayName: String,
    val description: String = "",
    val kind: ModelKind = ModelKind.CHAT,
    val supportsThinking: Boolean = false,
    val supportedThinkingLevels: List<ThinkingLevel> = listOf(ThinkingLevel.AUTO),
    val inputTokenLimit: Int = 0
)

data class ModelDiscoveryResult(
    val provider: AiProvider,
    val chatModels: List<DiscoveredModel>,
    val liveVoiceModels: List<DiscoveredModel>,
    val ttsModels: List<DiscoveredModel>,
    val imageModels: List<DiscoveredModel>,
    val errorMessage: String? = null
)

/**
 * Fetches live up-to-date model catalogs directly from each AI provider's API
 * whenever the user adds or refreshes an API key.
 */
class ModelCatalogClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun fetchModels(
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String = ""
    ): ModelDiscoveryResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() && provider != AiProvider.CUSTOM_OPENAI) {
            return@withContext ModelDiscoveryResult(
                provider = provider,
                chatModels = emptyList(),
                liveVoiceModels = emptyList(),
                ttsModels = emptyList(),
                imageModels = emptyList(),
                errorMessage = "Enter your ${provider.displayName} API key first."
            )
        }

        runCatching {
            when (provider) {
                AiProvider.GEMINI -> fetchGeminiModels(apiKey)
                AiProvider.OPENAI -> fetchOpenAiStyleModels(provider, "https://api.openai.com/v1/models", apiKey)
                AiProvider.XAI_GROK -> fetchOpenAiStyleModels(provider, "https://api.x.ai/v1/models", apiKey)
                AiProvider.OPENROUTER -> fetchOpenAiStyleModels(provider, "https://openrouter.ai/api/v1/models", apiKey)
                AiProvider.ANTHROPIC -> fetchAnthropicModels(apiKey)
                AiProvider.CUSTOM_OPENAI -> fetchCustomModels(customBaseUrl.trimEnd('/'), apiKey)
            }
        }.getOrElse { err ->
            ModelDiscoveryResult(
                provider = provider,
                chatModels = emptyList(),
                liveVoiceModels = emptyList(),
                ttsModels = emptyList(),
                imageModels = emptyList(),
                errorMessage = err.message ?: "Failed to fetch models"
            )
        }
    }

    private fun fetchGeminiModels(apiKey: String): ModelDiscoveryResult {
        val all = mutableListOf<DiscoveredModel>()
        var nextPageToken: String? = null
        var pageCount = 0

        do {
            val pageParam = if (!nextPageToken.isNullOrBlank()) "&pageToken=$nextPageToken" else ""
            val url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100$pageParam"
            val req = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey)
                .get()
                .build()

            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Gemini HTTP ${resp.code}: ${extractFriendlyError(body)}")
                }
                val root = JSONObject(body)
                val modelsArr = root.optJSONArray("models") ?: JSONArray()
                for (i in 0 until modelsArr.length()) {
                    val m = modelsArr.getJSONObject(i)
                    val id = m.optString("name", "").removePrefix("models/")
                    if (id.isBlank()) continue
                    val displayName = m.optString("displayName", id).ifBlank { id }
                    val description = m.optString("description", "")
                    val inputLimit = m.optInt("inputTokenLimit", 0)
                    val thinkingFlag = m.optBoolean("thinking", false)
                    val methodsArr = m.optJSONArray("supportedGenerationMethods") ?: JSONArray()
                    val methods = (0 until methodsArr.length()).map { methodsArr.optString(it) }.toSet()

                    val lower = id.lowercase()
                    val kind = when {
                        "embed" in lower || "aqa" in lower || "attribution" in lower -> ModelKind.OTHER
                        "live" in lower || "native-audio" in lower || "bidiGenerateContent" in methods -> {
                            if ("translate" in lower) ModelKind.OTHER else ModelKind.LIVE_VOICE
                        }
                        "tts" in lower -> ModelKind.TTS
                        "imagen" in lower || "image" in lower || "nano-banana" in lower -> ModelKind.IMAGE
                        "generateContent" in methods -> ModelKind.CHAT
                        else -> ModelKind.OTHER
                    }

                    if (kind == ModelKind.OTHER) continue

                    val levels = inferThinkingLevels(AiProvider.GEMINI, id, thinkingFlag)
                    all.add(
                        DiscoveredModel(
                            id = id,
                            displayName = displayName,
                            description = description,
                            kind = kind,
                            supportsThinking = levels.size > 1,
                            supportedThinkingLevels = levels,
                            inputTokenLimit = inputLimit
                        )
                    )
                }
                nextPageToken = root.optString("nextPageToken", "").takeIf { it.isNotBlank() }
            }
            pageCount++
        } while (!nextPageToken.isNullOrBlank() && pageCount < 4)

        val sortedChat = all.filter { it.kind == ModelKind.CHAT }.sortedByDescending { geminiSortWeight(it.id) }
        val sortedLive = all.filter { it.kind == ModelKind.LIVE_VOICE }.sortedByDescending { geminiSortWeight(it.id) }
        val sortedTts = all.filter { it.kind == ModelKind.TTS }.sortedByDescending { geminiSortWeight(it.id) }
        val sortedImg = all.filter { it.kind == ModelKind.IMAGE }.sortedByDescending { geminiSortWeight(it.id) }

        return ModelDiscoveryResult(
            provider = AiProvider.GEMINI,
            chatModels = sortedChat,
            liveVoiceModels = sortedLive,
            ttsModels = sortedTts,
            imageModels = sortedImg
        )
    }

    private fun fetchOpenAiStyleModels(provider: AiProvider, url: String, apiKey: String): ModelDiscoveryResult {
        val reqBuilder = Request.Builder().url(url).get()
        if (apiKey.isNotBlank()) reqBuilder.header("Authorization", "Bearer $apiKey")
        http.newCall(reqBuilder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("${provider.displayName} HTTP ${resp.code}: ${extractFriendlyError(body)}")
            }
            val root = JSONObject(body)
            val data = root.optJSONArray("data") ?: JSONArray()
            val chats = mutableListOf<DiscoveredModel>()
            val imgs = mutableListOf<DiscoveredModel>()
            val tts = mutableListOf<DiscoveredModel>()

            for (i in 0 until data.length()) {
                val obj = data.getJSONObject(i)
                val id = obj.optString("id", "")
                if (id.isBlank()) continue
                val lower = id.lowercase()
                val name = obj.optString("name", id).ifBlank { id }
                val desc = obj.optString("description", "")

                when {
                    "embed" in lower || "whisper" in lower || "moderation" in lower || "transcribe" in lower -> continue
                    "tts" in lower -> tts.add(DiscoveredModel(id, name, desc, ModelKind.TTS))
                    "dall-e" in lower || "image" in lower -> imgs.add(DiscoveredModel(id, name, desc, ModelKind.IMAGE))
                    else -> {
                        val levels = inferThinkingLevels(provider, id, false)
                        chats.add(
                            DiscoveredModel(
                                id = id,
                                displayName = name,
                                description = desc,
                                kind = ModelKind.CHAT,
                                supportsThinking = levels.size > 1,
                                supportedThinkingLevels = levels
                            )
                        )
                    }
                }
            }
            return ModelDiscoveryResult(
                provider = provider,
                chatModels = chats.sortedBy { it.id },
                liveVoiceModels = emptyList(),
                ttsModels = tts,
                imageModels = imgs
            )
        }
    }

    private fun fetchAnthropicModels(apiKey: String): ModelDiscoveryResult {
        val req = Request.Builder()
            .url("https://api.anthropic.com/v1/models?limit=100")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Anthropic HTTP ${resp.code}: ${extractFriendlyError(body)}")
            }
            val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
            val chats = (0 until data.length()).mapNotNull { i ->
                val obj = data.getJSONObject(i)
                val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = obj.optString("display_name", id).ifBlank { id }
                val levels = inferThinkingLevels(AiProvider.ANTHROPIC, id, true)
                DiscoveredModel(
                    id = id,
                    displayName = name,
                    kind = ModelKind.CHAT,
                    supportsThinking = levels.size > 1,
                    supportedThinkingLevels = levels
                )
            }
            return ModelDiscoveryResult(AiProvider.ANTHROPIC, chats, emptyList(), emptyList(), emptyList())
        }
    }

    private fun fetchCustomModels(baseUrl: String, apiKey: String): ModelDiscoveryResult {
        val primary = runCatching {
            fetchOpenAiStyleModels(AiProvider.CUSTOM_OPENAI, "$baseUrl/models", apiKey)
        }
        if (primary.isSuccess && primary.getOrNull()?.chatModels?.isNotEmpty() == true) {
            return primary.getOrThrow()
        }
        // Ollama native /api/tags fallback
        val rootBase = baseUrl.removeSuffix("/v1")
        val req = Request.Builder().url("$rootBase/api/tags").get().build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Custom endpoint HTTP ${resp.code}")
            val arr = JSONObject(body).optJSONArray("models") ?: JSONArray()
            val chats = (0 until arr.length()).mapNotNull { i ->
                val name = arr.getJSONObject(i).optString("name", "").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val levels = inferThinkingLevels(AiProvider.CUSTOM_OPENAI, name, false)
                DiscoveredModel(name, name, "Local Ollama model", ModelKind.CHAT, levels.size > 1, levels)
            }
            return ModelDiscoveryResult(AiProvider.CUSTOM_OPENAI, chats, emptyList(), emptyList(), emptyList())
        }
    }

    companion object {
        fun inferThinkingLevels(provider: AiProvider, modelId: String, apiThinkingFlag: Boolean): List<ThinkingLevel> {
            val m = modelId.lowercase()
            return when (provider) {
                AiProvider.GEMINI -> when {
                    "gemini-4" in m -> listOf(
                        ThinkingLevel.AUTO,
                        ThinkingLevel.OFF,
                        ThinkingLevel.LOW,
                        ThinkingLevel.MEDIUM,
                        ThinkingLevel.HIGH,
                        ThinkingLevel.XHIGH
                    )
                    "gemini-3" in m || "thinking" in m -> listOf(
                        ThinkingLevel.AUTO,
                        ThinkingLevel.OFF,
                        ThinkingLevel.LOW,
                        ThinkingLevel.MEDIUM,
                        ThinkingLevel.HIGH
                    )
                    "gemini-2.5" in m || apiThinkingFlag -> listOf(
                        ThinkingLevel.AUTO,
                        ThinkingLevel.OFF,
                        ThinkingLevel.LOW,
                        ThinkingLevel.MEDIUM,
                        ThinkingLevel.HIGH
                    )
                    else -> listOf(ThinkingLevel.AUTO)
                }

                AiProvider.OPENAI -> when {
                    m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4") || "gpt-5" in m -> listOf(
                        ThinkingLevel.AUTO,
                        ThinkingLevel.LOW,
                        ThinkingLevel.MEDIUM,
                        ThinkingLevel.HIGH
                    )
                    else -> listOf(ThinkingLevel.AUTO)
                }

                AiProvider.XAI_GROK -> when {
                    "grok-4" in m || "grok-3" in m || "reasoning" in m -> listOf(
                        ThinkingLevel.AUTO,
                        ThinkingLevel.LOW,
                        ThinkingLevel.MEDIUM,
                        ThinkingLevel.HIGH
                    )
                    else -> listOf(ThinkingLevel.AUTO)
                }

                AiProvider.ANTHROPIC -> when {
                    "claude-4" in m || "claude-sonnet-4" in m || "claude-opus-4" in m || "claude-3-7" in m || "claude-3.7" in m -> listOf(
                        ThinkingLevel.AUTO,
                        ThinkingLevel.OFF,
                        ThinkingLevel.LOW,
                        ThinkingLevel.MEDIUM,
                        ThinkingLevel.HIGH
                    )
                    else -> listOf(ThinkingLevel.AUTO)
                }

                else -> if ("r1" in m || "thinking" in m || "reasoning" in m || "o3" in m || "gemini-3" in m || "gemini-4" in m || "qwq" in m) {
                    listOf(ThinkingLevel.AUTO, ThinkingLevel.LOW, ThinkingLevel.MEDIUM, ThinkingLevel.HIGH)
                } else {
                    listOf(ThinkingLevel.AUTO)
                }
            }
        }

        private fun geminiSortWeight(id: String): Int {
            val l = id.lowercase()
            var score = 0
            if ("gemini-4" in l) score += 400
            else if ("gemini-3.8" in l) score += 380
            else if ("gemini-3.6" in l) score += 360
            else if ("gemini-3.5" in l) score += 350
            else if ("gemini-3" in l) score += 300
            else if ("gemini-2.5" in l) score += 250
            else if ("gemini-2" in l) score += 200
            if ("live" in l) score += 50
            if ("pro" in l || "carbon" in l || "neon" in l) score += 30
            if ("flash" in l) score += 25
            if ("lite" in l) score -= 5
            if ("exp" in l || "preview" in l) score -= 2
            return score
        }

        fun extractFriendlyError(rawBody: String): String {
            return runCatching {
                val root = JSONObject(rawBody)
                val err = root.optJSONObject("error")
                err?.optString("message")?.takeIf { it.isNotBlank() } ?: rawBody.take(240)
            }.getOrElse { rawBody.take(240) }
        }
    }
}
