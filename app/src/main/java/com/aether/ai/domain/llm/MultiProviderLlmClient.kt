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
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Multi-provider direct-from-device HTTPS LLM client with:
 * - Full Gemini 3 / Gemini 4 compliance: verbatim thoughtSignature preservation,
 *   zero-param tool schema omission, strict role merging, thinkingLevel/thinkingBudget config,
 *   real-time SSE streaming, and automatic parameter-downgrade retries.
 * - OpenAI, xAI Grok, OpenRouter, Custom/Ollama SSE streaming & reasoning_effort support.
 * - Anthropic Claude native Messages API with extended thinking & tool use.
 */
class MultiProviderLlmClient(
    private val vault: SecureVault
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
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
        useVisionModel: Boolean = false,
        onTextDelta: ((String) -> Unit)? = null,
        onThinkingDelta: ((String) -> Unit)? = null
    ): LlmResponse = withContext(Dispatchers.IO) {
        val provider = profile.activeProvider
        val apiKey = getApiKey(provider)
        if (apiKey.isBlank() && provider != AiProvider.CUSTOM_OPENAI) {
            throw IllegalStateException(
                "No API key configured for ${provider.displayName}. Open Studio → AI Brain to add your key and fetch models."
            )
        }

        val model = if (useVisionModel && profile.visionModel.isNotBlank()) {
            profile.visionModel
        } else {
            profile.chatModel.ifBlank { provider.defaultChatModel }
        }

        when (provider) {
            AiProvider.GEMINI -> callGeminiResilient(
                apiKey = apiKey,
                model = model,
                thinkingLevel = profile.thinkingLevel,
                systemPrompt = systemPrompt,
                messages = messages,
                tools = tools,
                onTextDelta = onTextDelta,
                onThinkingDelta = onThinkingDelta
            )
            AiProvider.ANTHROPIC -> callAnthropic(
                apiKey = apiKey,
                model = model,
                thinkingLevel = profile.thinkingLevel,
                systemPrompt = systemPrompt,
                messages = messages,
                tools = tools
            )
            AiProvider.OPENAI -> callOpenAiCompatibleResilient(
                baseUrl = "https://api.openai.com/v1",
                apiKey = apiKey,
                model = model,
                thinkingLevel = profile.thinkingLevel,
                systemPrompt = systemPrompt,
                messages = messages,
                tools = tools,
                onTextDelta = onTextDelta,
                onThinkingDelta = onThinkingDelta
            )
            AiProvider.XAI_GROK -> callOpenAiCompatibleResilient(
                baseUrl = "https://api.x.ai/v1",
                apiKey = apiKey,
                model = model,
                thinkingLevel = profile.thinkingLevel,
                systemPrompt = systemPrompt,
                messages = messages,
                tools = tools,
                onTextDelta = onTextDelta,
                onThinkingDelta = onThinkingDelta
            )
            AiProvider.OPENROUTER -> callOpenAiCompatibleResilient(
                baseUrl = "https://openrouter.ai/api/v1",
                apiKey = apiKey,
                model = model,
                thinkingLevel = profile.thinkingLevel,
                systemPrompt = systemPrompt,
                messages = messages,
                tools = tools,
                extraHeaders = mapOf(
                    "HTTP-Referer" to "https://github.com/kzladda44-rgb/Aether-AI-Assistant",
                    "X-Title" to "Aether AI Android Assistant"
                ),
                onTextDelta = onTextDelta,
                onThinkingDelta = onThinkingDelta
            )
            AiProvider.CUSTOM_OPENAI -> callOpenAiCompatibleResilient(
                baseUrl = profile.customBaseUrl.trimEnd('/'),
                apiKey = apiKey,
                model = model,
                thinkingLevel = profile.thinkingLevel,
                systemPrompt = systemPrompt,
                messages = messages,
                tools = tools,
                onTextDelta = onTextDelta,
                onThinkingDelta = onThinkingDelta
            )
        }
    }

    // ==================== GEMINI (2026 Gemini 3 & 4 Native SSE + Thought Signatures) ====================

    private fun callGeminiResilient(
        apiKey: String,
        model: String,
        thinkingLevel: ThinkingLevel,
        systemPrompt: String,
        messages: List<LlmMessage>,
        tools: List<ToolSpec>,
        onTextDelta: ((String) -> Unit)?,
        onThinkingDelta: ((String) -> Unit)?
    ): LlmResponse {
        return try {
            callGeminiStream(apiKey, model, thinkingLevel, systemPrompt, messages, tools, includeThinkingConfig = true, onTextDelta, onThinkingDelta)
        } catch (e: HttpStatusException) {
            val msg = e.body.lowercase()
            // Auto-retry cleanly if selected model rejects thinkingConfig (e.g. XHIGH or non-thinking model)
            if (e.code == 400 && ("thinking" in msg || "budget" in msg || "level" in msg)) {
                return try {
                    callGeminiStream(apiKey, model, ThinkingLevel.AUTO, systemPrompt, messages, tools, includeThinkingConfig = false, onTextDelta, onThinkingDelta)
                } catch (e2: HttpStatusException) {
                    if (e2.code == 400 && ("tool" in e2.body.lowercase() || "function" in e2.body.lowercase())) {
                        callGeminiStream(apiKey, model, ThinkingLevel.AUTO, systemPrompt, messages, emptyList(), includeThinkingConfig = false, onTextDelta, onThinkingDelta)
                    } else throw IllegalStateException("Gemini (${e2.code}): ${ModelCatalogClient.extractFriendlyError(e2.body)}")
                }
            }
            // Auto-retry cleanly if a chosen model doesn't support function calling tools
            if (e.code == 400 && ("tool" in msg || "function" in msg) && tools.isNotEmpty()) {
                return callGeminiStream(apiKey, model, thinkingLevel, systemPrompt, messages, emptyList(), includeThinkingConfig = true, onTextDelta, onThinkingDelta)
            }
            throw IllegalStateException("Gemini (${e.code}): ${ModelCatalogClient.extractFriendlyError(e.body)}")
        }
    }

    private fun callGeminiStream(
        apiKey: String,
        model: String,
        thinkingLevel: ThinkingLevel,
        systemPrompt: String,
        messages: List<LlmMessage>,
        tools: List<ToolSpec>,
        includeThinkingConfig: Boolean,
        onTextDelta: ((String) -> Unit)?,
        onThinkingDelta: ((String) -> Unit)?
    ): LlmResponse {
        val contents = buildGeminiContents(messages)

        val generationConfig = JSONObject()
        if (includeThinkingConfig) {
            buildGeminiThinkingConfig(model, thinkingLevel)?.let { tc ->
                generationConfig.put("thinkingConfig", tc)
            }
        }

        val payload = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            .put("contents", contents)

        if (generationConfig.length() > 0) {
            payload.put("generationConfig", generationConfig)
        }

        if (tools.isNotEmpty()) {
            val decls = JSONArray()
            tools.forEach { spec ->
                val decl = JSONObject()
                    .put("name", spec.name)
                    .put("description", spec.description)
                // CRITICAL GEMINI RULE: NEVER pass empty "parameters: {type: object, properties: {}}" for 0-param tools!
                if (spec.parameters.isNotEmpty()) {
                    decl.put("parameters", buildJsonSchema(spec.parameters))
                }
                decls.put(decl)
            }
            payload.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", decls)))
        }

        val cleanModel = model.removePrefix("models/")
        val useStream = onTextDelta != null || onThinkingDelta != null
        val url = if (useStream) {
            "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:streamGenerateContent?alt=sse"
        } else {
            "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"
        }

        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw HttpStatusException(resp.code, errBody)
            }

            if (!useStream) {
                val body = resp.body?.string().orEmpty()
                return parseSingleGeminiPayload(body)
            }

            val textBuf = StringBuilder()
            val thoughtBuf = StringBuilder()
            val toolCalls = mutableListOf<LlmToolCall>()
            val rawPartsAccum = JSONArray()
            var finishReason = "STOP"

            val reader = BufferedReader(InputStreamReader(resp.body!!.byteStream()))
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val l = line!!.trim()
                if (!l.startsWith("data:")) continue
                val data = l.removePrefix("data:").trim()
                if (data.isBlank() || data == "[DONE]") continue

                val chunk = runCatching { JSONObject(data) }.getOrNull() ?: continue
                val candidate = chunk.optJSONArray("candidates")?.optJSONObject(0) ?: continue
                val fr = candidate.optString("finishReason", "")
                if (fr.isNotBlank()) finishReason = fr
                val parts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: continue

                for (i in 0 until parts.length()) {
                    val part = parts.getJSONObject(i)
                    rawPartsAccum.put(part)
                    val isThought = part.optBoolean("thought", false)
                    val sig = part.optString("thoughtSignature", "").takeIf { it.isNotBlank() }

                    if (part.has("text")) {
                        val delta = part.getString("text")
                        if (isThought) {
                            thoughtBuf.append(delta)
                            onThinkingDelta?.invoke(delta)
                        } else {
                            textBuf.append(delta)
                            onTextDelta?.invoke(delta)
                        }
                    }
                    if (part.has("functionCall")) {
                        val fc = part.getJSONObject("functionCall")
                        toolCalls.add(
                            LlmToolCall(
                                id = fc.optString("id", "gemini_${UUID.randomUUID().toString().take(8)}"),
                                name = fc.getString("name"),
                                argumentsJson = (fc.optJSONObject("args") ?: JSONObject()).toString(),
                                thoughtSignature = sig
                            )
                        )
                    }
                }
            }

            val mergedRawParts = compactGeminiPartsForHistory(rawPartsAccum)
            val (cleanText, inlineThought) = extractThinkBlocks(textBuf.toString())
            val fullThought = listOf(thoughtBuf.toString(), inlineThought).filter { it.isNotBlank() }.joinToString("\n")

            return LlmResponse(
                text = cleanText,
                thinking = fullThought,
                toolCalls = toolCalls,
                finishReason = finishReason,
                rawGeminiPartsJson = if (mergedRawParts.length() > 0) mergedRawParts.toString() else null
            )
        }
    }

    private fun parseSingleGeminiPayload(body: String): LlmResponse {
        val root = JSONObject(body)
        val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
            ?: throw IllegalStateException("Gemini returned no candidates: ${body.take(300)}")
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()

        val textParts = mutableListOf<String>()
        val thoughtParts = mutableListOf<String>()
        val toolCalls = mutableListOf<LlmToolCall>()

        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            val isThought = part.optBoolean("thought", false)
            val sig = part.optString("thoughtSignature", "").takeIf { it.isNotBlank() }
            if (part.has("text")) {
                val t = part.getString("text")
                if (isThought) thoughtParts.add(t) else textParts.add(t)
            }
            if (part.has("functionCall")) {
                val fc = part.getJSONObject("functionCall")
                toolCalls.add(
                    LlmToolCall(
                        id = fc.optString("id", "gemini_${UUID.randomUUID().toString().take(8)}"),
                        name = fc.getString("name"),
                        argumentsJson = (fc.optJSONObject("args") ?: JSONObject()).toString(),
                        thoughtSignature = sig
                    )
                )
            }
        }

        val (cleanText, inlineThought) = extractThinkBlocks(textParts.joinToString("\n"))
        return LlmResponse(
            text = cleanText,
            thinking = (thoughtParts + inlineThought).filter { it.isNotBlank() }.joinToString("\n"),
            toolCalls = toolCalls,
            finishReason = candidate.optString("finishReason", "STOP"),
            rawGeminiPartsJson = if (parts.length() > 0) parts.toString() else null
        )
    }

    // ==================== OPENAI / XAI GROK / OPENROUTER / CUSTOM (SSE STREAMING) ====================

    private fun callOpenAiCompatibleResilient(
        baseUrl: String,
        apiKey: String,
        model: String,
        thinkingLevel: ThinkingLevel,
        systemPrompt: String,
        messages: List<LlmMessage>,
        tools: List<ToolSpec>,
        extraHeaders: Map<String, String> = emptyMap(),
        onTextDelta: ((String) -> Unit)?,
        onThinkingDelta: ((String) -> Unit)?
    ): LlmResponse {
        return try {
            callOpenAiCompatibleStream(
                baseUrl, apiKey, model, thinkingLevel, systemPrompt, messages, tools,
                includeReasoningEffort = true, includeTemperature = true, extraHeaders = extraHeaders,
                onTextDelta = onTextDelta, onThinkingDelta = onThinkingDelta
            )
        } catch (e: HttpStatusException) {
            val lower = e.body.lowercase()
            if (e.code == 400 && ("temperature" in lower || "reasoning_effort" in lower || "unsupported" in lower)) {
                return callOpenAiCompatibleStream(
                    baseUrl, apiKey, model, ThinkingLevel.AUTO, systemPrompt, messages, tools,
                    includeReasoningEffort = false, includeTemperature = false, extraHeaders = extraHeaders,
                    onTextDelta = onTextDelta, onThinkingDelta = onThinkingDelta
                )
            }
            if (e.code == 400 && ("tool" in lower || "function" in lower) && tools.isNotEmpty()) {
                return callOpenAiCompatibleStream(
                    baseUrl, apiKey, model, ThinkingLevel.AUTO, systemPrompt, messages, emptyList(),
                    includeReasoningEffort = false, includeTemperature = true, extraHeaders = extraHeaders,
                    onTextDelta = onTextDelta, onThinkingDelta = onThinkingDelta
                )
            }
            throw IllegalStateException("AI Provider (${e.code}): ${ModelCatalogClient.extractFriendlyError(e.body)}")
        }
    }

    private fun callOpenAiCompatibleStream(
        baseUrl: String,
        apiKey: String,
        model: String,
        thinkingLevel: ThinkingLevel,
        systemPrompt: String,
        messages: List<LlmMessage>,
        tools: List<ToolSpec>,
        includeReasoningEffort: Boolean,
        includeTemperature: Boolean,
        extraHeaders: Map<String, String>,
        onTextDelta: ((String) -> Unit)?,
        onThinkingDelta: ((String) -> Unit)?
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
                                    .put("function", JSONObject().put("name", tc.name).put("arguments", tc.argumentsJson))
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
                                    .put("image_url", JSONObject().put("url", "data:${img.mimeType};base64,${img.base64Data}"))
                            )
                        }
                        msgArray.put(JSONObject().put("role", msg.role).put("content", contentParts))
                    }
                }
            }
        }

        val useStream = onTextDelta != null || onThinkingDelta != null
        val payload = JSONObject()
            .put("model", model)
            .put("messages", msgArray)
            .put("stream", useStream)

        val lowerModel = model.lowercase()
        val isReasoningModel = lowerModel.startsWith("o1") || lowerModel.startsWith("o3") || lowerModel.startsWith("o4") || "gpt-5" in lowerModel
        if (includeTemperature && !isReasoningModel) {
            payload.put("temperature", 0.7)
        }
        if (includeReasoningEffort && thinkingLevel != ThinkingLevel.AUTO && thinkingLevel.openAiEffort != null &&
            (isReasoningModel || "grok-3" in lowerModel || "grok-4" in lowerModel)
        ) {
            payload.put("reasoning_effort", thinkingLevel.openAiEffort)
        }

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
        if (apiKey.isNotBlank()) reqBuilder.header("Authorization", "Bearer $apiKey")
        extraHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw HttpStatusException(resp.code, resp.body?.string().orEmpty())
            }
            if (!useStream) {
                return parseOpenAiSingle(resp.body?.string().orEmpty())
            }

            val textBuf = StringBuilder()
            val reasoningBuf = StringBuilder()
            val tcBuilders = linkedMapOf<Int, Triple<StringBuilder, StringBuilder, StringBuilder>>()
            var finishReason = "stop"

            val reader = BufferedReader(InputStreamReader(resp.body!!.byteStream()))
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val l = line!!.trim()
                if (!l.startsWith("data:")) continue
                val data = l.removePrefix("data:").trim()
                if (data.isBlank() || data == "[DONE]") continue
                val chunk = runCatching { JSONObject(data) }.getOrNull() ?: continue
                val choice = chunk.optJSONArray("choices")?.optJSONObject(0) ?: continue
                val fr = choice.optString("finish_reason", "")
                if (fr.isNotBlank() && fr != "null") finishReason = fr
                val delta = choice.optJSONObject("delta") ?: continue

                val contentDelta = delta.optString("content", "").takeIf { it.isNotEmpty() && !delta.isNull("content") }
                if (contentDelta != null) {
                    textBuf.append(contentDelta)
                    onTextDelta?.invoke(contentDelta)
                }

                val rDelta = delta.optString("reasoning_content", "")
                    .ifBlank { delta.optString("reasoning", "") }
                    .takeIf { it.isNotEmpty() && it != "null" }
                if (rDelta != null) {
                    reasoningBuf.append(rDelta)
                    onThinkingDelta?.invoke(rDelta)
                }

                val tcArr = delta.optJSONArray("tool_calls")
                if (tcArr != null) {
                    for (i in 0 until tcArr.length()) {
                        val tcObj = tcArr.getJSONObject(i)
                        val idx = tcObj.optInt("index", i)
                        val holder = tcBuilders.getOrPut(idx) { Triple(StringBuilder(), StringBuilder(), StringBuilder()) }
                        val idPart = tcObj.optString("id", "")
                        if (idPart.isNotBlank()) holder.first.append(idPart)
                        val fn = tcObj.optJSONObject("function")
                        if (fn != null) {
                            val namePart = fn.optString("name", "")
                            if (namePart.isNotBlank()) holder.second.append(namePart)
                            val argsPart = fn.optString("arguments", "")
                            if (argsPart.isNotEmpty()) holder.third.append(argsPart)
                        }
                    }
                }
            }

            val parsedCalls = tcBuilders.values.mapNotNull { (idB, nameB, argsB) ->
                val name = nameB.toString().trim()
                if (name.isBlank()) null else LlmToolCall(
                    id = idB.toString().ifBlank { "call_${UUID.randomUUID().toString().take(8)}" },
                    name = name,
                    argumentsJson = argsB.toString().ifBlank { "{}" }
                )
            }

            val (cleanText, inlineThought) = extractThinkBlocks(textBuf.toString())
            return LlmResponse(
                text = cleanText,
                thinking = listOf(reasoningBuf.toString(), inlineThought).filter { it.isNotBlank() }.joinToString("\n"),
                toolCalls = parsedCalls,
                finishReason = finishReason
            )
        }
    }

    private fun parseOpenAiSingle(responseText: String): LlmResponse {
        val root = JSONObject(responseText)
        val choice = root.optJSONArray("choices")?.optJSONObject(0)
            ?: throw IllegalStateException("Empty choices returned: ${responseText.take(300)}")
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

    // ==================== ANTHROPIC CLAUDE ====================

    private fun callAnthropic(
        apiKey: String,
        model: String,
        thinkingLevel: ThinkingLevel,
        systemPrompt: String,
        messages: List<LlmMessage>,
        tools: List<ToolSpec>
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
                    if (msg.content.isNotBlank()) blocks.put(JSONObject().put("type", "text").put("text", msg.content))
                    msg.toolCalls.forEach { tc ->
                        blocks.put(JSONObject().put("type", "tool_use").put("id", tc.id).put("name", tc.name).put("input", tc.args()))
                    }
                    if (blocks.length() > 0) msgArray.put(JSONObject().put("role", "assistant").put("content", blocks))
                }
                else -> {
                    val blocks = JSONArray()
                    msg.images.forEach { img ->
                        blocks.put(
                            JSONObject()
                                .put("type", "image")
                                .put("source", JSONObject().put("type", "base64").put("media_type", img.mimeType).put("data", img.base64Data))
                        )
                    }
                    if (msg.content.isNotBlank()) blocks.put(JSONObject().put("type", "text").put("text", msg.content))
                    msgArray.put(JSONObject().put("role", "user").put("content", blocks))
                }
            }
        }

        val budget = thinkingLevel.claudeBudget
        val payload = JSONObject()
            .put("model", model)
            .put("max_tokens", if (budget > 0) maxOf(budget + 4096, 8192) else 4096)
            .put("system", systemPrompt)
            .put("messages", msgArray)

        if (budget > 0) {
            payload.put("thinking", JSONObject().put("type", "enabled").put("budget_tokens", budget))
        }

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

        httpClient.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Claude (${resp.code}): ${ModelCatalogClient.extractFriendlyError(body)}")
            }
            val root = JSONObject(body)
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

    private fun extractTextContent(content: Any?): String = when (content) {
        is String -> content
        is JSONArray -> buildString {
            for (i in 0 until content.length()) {
                val obj = content.optJSONObject(i)
                if (obj?.optString("type") == "text") append(obj.optString("text", ""))
            }
        }
        else -> ""
    }

    private class HttpStatusException(val code: Int, val body: String) : Exception("HTTP $code")

    companion object {
        /**
         * Builds Gemini `contents` strictly enforcing:
         * 1. Verbatim raw model parts (preserving mandatory Gemini 3/4 `thoughtSignature`!).
         * 2. Merging consecutive `tool` / `user` parts into ONE single `user` turn (never adjacent same-role turns!).
         */
        fun buildGeminiContents(messages: List<LlmMessage>): JSONArray {
            val contents = JSONArray()

            fun appendTurn(role: String, newParts: JSONArray) {
                if (newParts.length() == 0) return
                if (contents.length() > 0) {
                    val last = contents.getJSONObject(contents.length() - 1)
                    if (last.getString("role") == role) {
                        val existingParts = last.getJSONArray("parts")
                        for (i in 0 until newParts.length()) {
                            existingParts.put(newParts.get(i))
                        }
                        return
                    }
                }
                contents.put(JSONObject().put("role", role).put("parts", newParts))
            }

            for (msg in messages) {
                when (msg.role) {
                    "assistant" -> {
                        if (!msg.rawGeminiPartsJson.isNullOrBlank()) {
                            val rawArr = runCatching { JSONArray(msg.rawGeminiPartsJson) }.getOrNull()
                            if (rawArr != null && rawArr.length() > 0) {
                                appendTurn("model", rawArr)
                                continue
                            }
                        }
                        val parts = JSONArray()
                        if (msg.content.isNotBlank()) parts.put(JSONObject().put("text", msg.content))
                        msg.toolCalls.forEach { tc ->
                            val p = JSONObject().put(
                                "functionCall",
                                JSONObject().put("name", tc.name).put("args", tc.args())
                            )
                            if (!tc.thoughtSignature.isNullOrBlank()) {
                                p.put("thoughtSignature", tc.thoughtSignature)
                            }
                            parts.put(p)
                        }
                        appendTurn("model", parts)
                    }

                    "tool" -> {
                        val fr = JSONObject()
                            .put("name", msg.toolName ?: "tool")
                            .put("response", JSONObject().put("result", msg.content))
                        if (!msg.toolCallId.isNullOrBlank() && !msg.toolCallId.startsWith("gemini_")) {
                            fr.put("id", msg.toolCallId)
                        }
                        val parts = JSONArray().put(JSONObject().put("functionResponse", fr))
                        appendTurn("user", parts)
                    }

                    else -> {
                        val parts = JSONArray()
                        if (msg.content.isNotBlank()) parts.put(JSONObject().put("text", msg.content))
                        msg.images.forEach { img ->
                            parts.put(
                                JSONObject().put(
                                    "inlineData",
                                    JSONObject().put("mimeType", img.mimeType).put("data", img.base64Data)
                                )
                            )
                        }
                        appendTurn("user", parts)
                    }
                }
            }
            return contents
        }

        /**
         * Builds the exact up-to-date 2026 Gemini `thinkingConfig`:
         * - Gemini 3 & Gemini 4 models use `thinkingLevel` (`MINIMAL`, `LOW`, `MEDIUM`, `HIGH`, `XHIGH`)
         * - Legacy Gemini 2.5 models use `thinkingBudget`
         */
        fun buildGeminiThinkingConfig(model: String, level: ThinkingLevel): JSONObject? {
            val lower = model.lowercase()
            if (level == ThinkingLevel.AUTO) {
                return if ("gemini-4" in lower || "gemini-3" in lower || "gemini-2.5" in lower) {
                    JSONObject().put("includeThoughts", true)
                } else null
            }

            if ("gemini-4" in lower || "gemini-3" in lower) {
                val resolvedLevel = when {
                    level == ThinkingLevel.XHIGH && "gemini-4" !in lower -> "HIGH"
                    else -> level.geminiValue ?: "MEDIUM"
                }
                return JSONObject()
                    .put("thinkingLevel", resolvedLevel)
                    .put("includeThoughts", resolvedLevel != "MINIMAL")
            }

            if ("gemini-2.5" in lower) {
                val budget = when (level) {
                    ThinkingLevel.OFF -> 0
                    ThinkingLevel.LOW -> 1024
                    ThinkingLevel.MEDIUM -> 6144
                    ThinkingLevel.HIGH -> 16384
                    ThinkingLevel.XHIGH -> 24576
                    ThinkingLevel.AUTO -> -1
                }
                return JSONObject()
                    .put("thinkingBudget", budget)
                    .put("includeThoughts", budget != 0)
            }

            return null
        }

        /**
         * Compacts streamed text/thought chunks while keeping every `functionCall` part
         * and its `thoughtSignature` intact for the next Gemini 3/4 multi-turn step.
         */
        fun compactGeminiPartsForHistory(rawParts: JSONArray): JSONArray {
            val out = JSONArray()
            val textBuf = StringBuilder()
            var lastTextSig: String? = null

            fun flushText() {
                if (textBuf.isNotEmpty()) {
                    val obj = JSONObject().put("text", textBuf.toString())
                    if (!lastTextSig.isNullOrBlank()) obj.put("thoughtSignature", lastTextSig)
                    out.put(obj)
                    textBuf.clear()
                    lastTextSig = null
                }
            }

            for (i in 0 until rawParts.length()) {
                val p = rawParts.getJSONObject(i)
                when {
                    p.has("functionCall") -> {
                        flushText()
                        out.put(p) // keep verbatim including thoughtSignature!
                    }
                    p.optBoolean("thought", false) -> {
                        // Preserve thoughtSignature if attached to a thought part
                        val sig = p.optString("thoughtSignature", "")
                        if (sig.isNotBlank()) lastTextSig = sig
                    }
                    p.has("text") -> {
                        textBuf.append(p.getString("text"))
                        val sig = p.optString("thoughtSignature", "")
                        if (sig.isNotBlank()) lastTextSig = sig
                    }
                }
            }
            flushText()
            return out
        }

        fun extractThinkBlocks(text: String): Pair<String, String> {
            val regex = Regex("""<think>(.*?)</think>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val thoughts = regex.findAll(text).map { it.groupValues[1].trim() }.filter { it.isNotBlank() }.toList()
            val clean = text.replace(regex, "").trim()
            return clean to thoughts.joinToString("\n")
        }
    }
}
