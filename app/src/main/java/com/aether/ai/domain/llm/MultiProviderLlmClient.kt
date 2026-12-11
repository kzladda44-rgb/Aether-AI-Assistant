package com.aether.ai.domain.llm

import com.aether.ai.core.security.SecureVault
import com.aether.ai.data.prefs.AiProvider
import com.aether.ai.data.prefs.AssistantProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Multi-provider direct-from-device HTTPS LLM client supporting:
 * Google Gemini, OpenAI, xAI Grok, Anthropic Claude, OpenRouter, and Custom/Ollama endpoints.
 * Supports multimodal vision inputs, native tool calling, and Grok/Claude/Gemini thinking traces.
 */
class MultiProviderLlmClient(
    private val vault: SecureVault
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun getApiKey(provider: AiProvider): String = when (provider) {
        AiProvider.GEMINI -> vault.getSecret(SecureVault.KEY_GEMINI_API)
        AiProvider.OPENAI -> vault.getSecret(SecureVault.KEY_OPENAI_API)
        AiProvider.XAI_GROK -> vault.getSecret(SecureVault.KEY_XAI_API)
        AiProvider.ANTHROPIC -> vault.getSecret(SecureVault.KEY_ANTHROPIC_API)
        AiProvider.OPENROUTER -> vault.getSecret(SecureVault.KEY_OPENROUTER_API)
        AiProvider.CUSTOM_OPENAI -> vault.getSecret(SecureVault.KEY_CUSTOM_LLM_API)
    }

    suspend fun chatComplete(
        profile: AssistantProfile,
        systemPrompt: String,
        messages: List<LlmMessage>,
        tools: List<ToolSpec>,
        useVisionModel: Boolean = false
    ): LlmResponse = withContext(Dispatchers.IO) {
        val provider = profile.activeProvider
        val apiKey = getApiKey(provider)
        if (apiKey.isBlank() && provider != AiProvider.CUSTOM_OPENAI) {
            throw IllegalStateException(
                "No API key configured for ${provider.displayName}. Open Settings → AI Brain to paste your key (or switch provider)."
            )
        }

        val model = if (useVisionModel && profile.visionModel.isNotBlank()) {
            profile.visionModel
        } else {
            profile.chatModel.ifBlank { provider.defaultChatModel }
        }

        when (provider) {
            AiProvider.GEMINI -> callGemini(apiKey, model, systemPrompt, messages, tools)
            AiProvider.ANTHROPIC -> callAnthropic(apiKey, model, systemPrompt, messages, tools, profile.thinkingModeEnabled)
            AiProvider.OPENAI -> callOpenAiCompatible(
                baseUrl = "https://api.openai.com/v1",
                apiKey = apiKey,
                model = model,
                systemPrompt = systemPrompt,
                messages = messages,
                tools = tools
            )
            AiProvider.XAI_GROK -> callOpenAiCompatible(
                baseUrl = "https://api.x.ai/v1",
                apiKey = apiKey,
                model = model,
                systemPrompt = systemPrompt,
                messages = messages,
                tools = tools
            )
            AiProvider.OPENROUTER -> callOpenAiCompatible(
                baseUrl = "https://openrouter.ai/api/v1",
                apiKey = apiKey,
                model = model,
                systemPrompt = systemPrompt,
                messages = messages,
                tools = tools,
                extraHeaders = mapOf(
                    "HTTP-Referer" to "https://github.com/kzladda44-rgb/Aether-AI-Assistant",
                    "X-Title" to "Aether AI Android Assistant"
                )
            )
            AiProvider.CUSTOM_OPENAI -> callOpenAiCompatible(
                baseUrl = profile.customBaseUrl.trimEnd('/'),
                apiKey = apiKey,
                model = model,
                systemPrompt = systemPrompt,
                messages = messages,
                tools = tools
            )
        }
    }

    private fun callOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        messages: List<LlmMessage>,
        tools: List<ToolSpec>,
        extraHeaders: Map<String, String> = emptyMap()
    ): LlmResponse {
        val msgArray = JSONArray()
        msgArray.put(JSONObject().put("role", "system").put("content", systemPrompt))

        for (msg in messages) {
            when (msg.role) {
                "tool" -> {
                    msgArray.put(
                        JSONObject()
                            .put("role", "tool")
                            .put("tool_call_id", msg.toolCallId ?: "call_0")
                            .put("content", msg.content)
                    )
                }
                "assistant" -> {
                    val obj = JSONObject().put("role", "assistant")
                    if (msg.content.isNotBlank()) obj.put("content", msg.content) else obj.put("content", JSONObject.NULL)
                    if (msg.toolCalls.isNotEmpty()) {
                        val tcArr = JSONArray()
                        msg.toolCalls.forEach { tc ->
                            tcArr.put(
                                JSONObject()
                                    .put("id", tc.id)
                                    .put("type", "function")
                                    .put(
                                        "function",
                                        JSONObject()
                                            .put("name", tc.name)
                                            .put("arguments", tc.argumentsJson)
                                    )
                            )
                        }
                        obj.put("tool_calls", tcArr)
                    }
                    msgArray.put(obj)
                }
                else -> {
                    if (msg.images.isEmpty()) {
                        msgArray.put(JSONObject().put("role", msg.role).put("content", msg.content))
                    } else {
                        val contentParts = JSONArray()
                        if (msg.content.isNotBlank()) {
                            contentParts.put(JSONObject().put("type", "text").put("text", msg.content))
                        }
                        msg.images.forEach { img ->
                            contentParts.put(
                                JSONObject()
                                    .put("type", "image_url")
                                    .put(
                                        "image_url",
                                        JSONObject().put("url", "data:${img.mimeType};base64,${img.base64Data}")
                                    )
                            )
                        }
                        msgArray.put(JSONObject().put("role", msg.role).put("content", contentParts))
                    }
                }
            }
        }

        val payload = JSONObject()
            .put("model", model)
            .put("messages", msgArray)
            .put("temperature", 0.7)

        if (tools.isNotEmpty()) {
            val toolsArr = JSONArray()
            tools.forEach { spec ->
                toolsArr.put(
                    JSONObject()
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject()
                                .put("name", spec.name)
                                .put("description", spec.description)
                                .put("parameters", buildJsonSchema(spec.parameters))
                        )
                )
            }
            payload.put("tools", toolsArr)
            payload.put("tool_choice", "auto")
        }

        val reqBuilder = Request.Builder()
            .url("$baseUrl/chat/completions")
            .post(payload.toString().toRequestBody(jsonMediaType))

        if (apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }
        extraHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }

        val responseText = executeRequest(reqBuilder.build())
        val root = JSONObject(responseText)
        val choice = root.optJSONArray("choices")?.optJSONObject(0)
            ?: throw IllegalStateException("Empty choices returned by provider: ${responseText.take(300)}")
        val messageObj = choice.optJSONObject("message") ?: JSONObject()

        val rawContent = extractTextContent(messageObj.opt("content"))
        val reasoning = messageObj.optString("reasoning_content", "")
            .ifBlank { messageObj.optString("reasoning", "") }
        val (cleanText, inlineThought) = extractThinkBlocks(rawContent)

        val parsedCalls = mutableListOf<LlmToolCall>()
        val tcArray = messageObj.optJSONArray("tool_calls")
        if (tcArray != null) {
            for (i in 0 until tcArray.length()) {
                val tc = tcArray.getJSONObject(i)
                val fn = tc.getJSONObject("function")
                parsedCalls.add(
                    LlmToolCall(
                        id = tc.optString("id", "call_${UUID.randomUUID().toString().take(8)}"),
                        name = fn.getString("name"),
                        argumentsJson = fn.optString("arguments", "{}")
                    )
                )
            }
        }

        return LlmResponse(
            text = cleanText,
            thinking = listOf(reasoning, inlineThought).filter { it.isNotBlank() }.joinToString("\n"),
            toolCalls = parsedCalls,
            finishReason = choice.optString("finish_reason", "stop")
        )
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        messages: List<LlmMessage>,
        tools: List<ToolSpec>
    ): LlmResponse {
        val contents = JSONArray()

        for (msg in messages) {
            val geminiRole = when (msg.role) {
                "assistant" -> "model"
                else -> "user"
            }
            val parts = JSONArray()

            when (msg.role) {
                "tool" -> {
                    val responseObj = JSONObject().put("result", msg.content)
                    parts.put(
                        JSONObject().put(
                            "functionResponse",
                            JSONObject()
                                .put("name", msg.toolName ?: "tool")
                                .put("response", responseObj)
                        )
                    )
                }
                "assistant" -> {
                    if (msg.content.isNotBlank()) {
                        parts.put(JSONObject().put("text", msg.content))
                    }
                    msg.toolCalls.forEach { tc ->
                        parts.put(
                            JSONObject().put(
                                "functionCall",
                                JSONObject()
                                    .put("name", tc.name)
                                    .put("args", tc.args())
                            )
                        )
                    }
                }
                else -> {
                    if (msg.content.isNotBlank()) {
                        parts.put(JSONObject().put("text", msg.content))
                    }
                    msg.images.forEach { img ->
                        parts.put(
                            JSONObject().put(
                                "inlineData",
                                JSONObject()
                                    .put("mimeType", img.mimeType)
                                    .put("data", img.base64Data)
                            )
                        )
                    }
                }
            }

            if (parts.length() > 0) {
                contents.put(JSONObject().put("role", geminiRole).put("parts", parts))
            }
        }

        val payload = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            .put("contents", contents)

        if (tools.isNotEmpty()) {
            val decls = JSONArray()
            tools.forEach { spec ->
                decls.put(
                    JSONObject()
                        .put("name", spec.name)
                        .put("description", spec.description)
                        .put("parameters", buildJsonSchema(spec.parameters))
                )
            }
            payload.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", decls)))
        }

        val cleanModel = model.removePrefix("models/")
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val responseText = executeRequest(request)
        val root = JSONObject(responseText)
        val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
            ?: throw IllegalStateException("Gemini returned no candidates: ${responseText.take(300)}")
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()

        val textParts = mutableListOf<String>()
        val thoughtParts = mutableListOf<String>()
        val toolCalls = mutableListOf<LlmToolCall>()

        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            val isThought = part.optBoolean("thought", false)
            if (part.has("text")) {
                val t = part.getString("text")
                if (isThought) thoughtParts.add(t) else textParts.add(t)
            }
            if (part.has("functionCall")) {
                val fc = part.getJSONObject("functionCall")
                toolCalls.add(
                    LlmToolCall(
                        id = "gemini_${UUID.randomUUID().toString().take(8)}",
                        name = fc.getString("name"),
                        argumentsJson = (fc.optJSONObject("args") ?: JSONObject()).toString()
                    )
                )
            }
        }

        val (cleanText, inlineThought) = extractThinkBlocks(textParts.joinToString("\n"))
        return LlmResponse(
            text = cleanText,
            thinking = (thoughtParts + inlineThought).filter { it.isNotBlank() }.joinToString("\n"),
            toolCalls = toolCalls,
            finishReason = candidate.optString("finishReason", "STOP")
        )
    }

    private fun callAnthropic(
        apiKey: String,
        model: String,
        systemPrompt: String,
        messages: List<LlmMessage>,
        tools: List<ToolSpec>,
        thinkingEnabled: Boolean
    ): LlmResponse {
        val msgArray = JSONArray()

        for (msg in messages) {
            when (msg.role) {
                "tool" -> {
                    val blocks = JSONArray().put(
                        JSONObject()
                            .put("type", "tool_result")
                            .put("tool_use_id", msg.toolCallId ?: "tool_0")
                            .put("content", msg.content)
                    )
                    msgArray.put(JSONObject().put("role", "user").put("content", blocks))
                }
                "assistant" -> {
                    val blocks = JSONArray()
                    if (msg.content.isNotBlank()) {
                        blocks.put(JSONObject().put("type", "text").put("text", msg.content))
                    }
                    msg.toolCalls.forEach { tc ->
                        blocks.put(
                            JSONObject()
                                .put("type", "tool_use")
                                .put("id", tc.id)
                                .put("name", tc.name)
                                .put("input", tc.args())
                        )
                    }
                    if (blocks.length() > 0) {
                        msgArray.put(JSONObject().put("role", "assistant").put("content", blocks))
                    }
                }
                else -> {
                    val blocks = JSONArray()
                    msg.images.forEach { img ->
                        blocks.put(
                            JSONObject()
                                .put("type", "image")
                                .put(
                                    "source",
                                    JSONObject()
                                        .put("type", "base64")
                                        .put("media_type", img.mimeType)
                                        .put("data", img.base64Data)
                                )
                        )
                    }
                    if (msg.content.isNotBlank()) {
                        blocks.put(JSONObject().put("type", "text").put("text", msg.content))
                    }
                    msgArray.put(JSONObject().put("role", "user").put("content", blocks))
                }
            }
        }

        val payload = JSONObject()
            .put("model", model)
            .put("max_tokens", 4096)
            .put("system", systemPrompt)
            .put("messages", msgArray)

        if (tools.isNotEmpty()) {
            val toolsArr = JSONArray()
            tools.forEach { spec ->
                toolsArr.put(
                    JSONObject()
                        .put("name", spec.name)
                        .put("description", spec.description)
                        .put("input_schema", buildJsonSchema(spec.parameters))
                )
            }
            payload.put("tools", toolsArr)
        }

        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val responseText = executeRequest(request)
        val root = JSONObject(responseText)
        val contentArr = root.optJSONArray("content") ?: JSONArray()

        val texts = mutableListOf<String>()
        val thoughts = mutableListOf<String>()
        val calls = mutableListOf<LlmToolCall>()

        for (i in 0 until contentArr.length()) {
            val block = contentArr.getJSONObject(i)
            when (block.optString("type")) {
                "text" -> texts.add(block.optString("text", ""))
                "thinking" -> thoughts.add(block.optString("thinking", ""))
                "tool_use" -> calls.add(
                    LlmToolCall(
                        id = block.optString("id", UUID.randomUUID().toString()),
                        name = block.getString("name"),
                        argumentsJson = (block.optJSONObject("input") ?: JSONObject()).toString()
                    )
                )
            }
        }

        val (cleanText, inlineThought) = extractThinkBlocks(texts.joinToString("\n"))
        return LlmResponse(
            text = cleanText,
            thinking = (thoughts + inlineThought).filter { it.isNotBlank() }.joinToString("\n"),
            toolCalls = calls,
            finishReason = root.optString("stop_reason", "end_turn")
        )
    }

    private fun executeRequest(request: Request): String {
        httpClient.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("AI Provider HTTP ${resp.code}: ${body.take(400)}")
            }
            return body
        }
    }

    private fun buildJsonSchema(params: List<ToolParameter>): JSONObject {
        val props = JSONObject()
        val required = JSONArray()
        params.forEach { p ->
            val propObj = JSONObject()
                .put("type", p.type)
                .put("description", p.description)
            if (p.enumValues.isNotEmpty()) {
                propObj.put("enum", JSONArray(p.enumValues))
            }
            props.put(p.name, propObj)
            if (p.required) required.put(p.name)
        }
        return JSONObject()
            .put("type", "object")
            .put("properties", props)
            .apply {
                if (required.length() > 0) put("required", required)
            }
    }

    private fun extractTextContent(content: Any?): String {
        return when (content) {
            is String -> content
            is JSONArray -> buildString {
                for (i in 0 until content.length()) {
                    val obj = content.optJSONObject(i)
                    if (obj?.optString("type") == "text") {
                        append(obj.optString("text", ""))
                    }
                }
            }
            else -> ""
        }
    }

    companion object {
        fun extractThinkBlocks(text: String): Pair<String, String> {
            val regex = Regex("""<think>(.*?)</think>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val thoughts = regex.findAll(text).map { it.groupValues[1].trim() }.filter { it.isNotBlank() }.toList()
            val clean = text.replace(regex, "").trim()
            return clean to thoughts.joinToString("\n")
        }
    }
}
