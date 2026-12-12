package com.aether.ai.domain.llm

import org.json.JSONObject

data class InlineImage(
    val mimeType: String = "image/jpeg",
    val base64Data: String,
    val label: String = ""
)

data class LlmToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String,
    val thoughtSignature: String? = null
) {
    fun args(): JSONObject = runCatching { JSONObject(argumentsJson) }.getOrDefault(JSONObject())
}

data class LlmMessage(
    val role: String, // "system", "user", "assistant", "tool"
    val content: String = "",
    val images: List<InlineImage> = emptyList(),
    val toolCalls: List<LlmToolCall> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null,
    /** Preserves exact raw Gemini model parts (including mandatory Gemini 3/4 thoughtSignature fields). */
    val rawGeminiPartsJson: String? = null
)

data class ToolParameter(
    val name: String,
    val type: String, // "string", "integer", "number", "boolean"
    val description: String,
    val required: Boolean = false,
    val enumValues: List<String> = emptyList()
)

data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: List<ToolParameter>
)

data class LlmResponse(
    val text: String,
    val thinking: String = "",
    val toolCalls: List<LlmToolCall> = emptyList(),
    val finishReason: String = "stop",
    val rawGeminiPartsJson: String? = null
)

data class AttachmentItem(
    val type: String, // "uploaded_image", "uploaded_file", "generated_image", "created_file", "browser_snapshot"
    val name: String,
    val localPath: String,
    val mimeType: String = "application/octet-stream",
    val subtitle: String = ""
)
