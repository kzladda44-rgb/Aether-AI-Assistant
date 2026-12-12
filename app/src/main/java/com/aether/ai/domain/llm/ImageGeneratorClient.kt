package com.aether.ai.domain.llm

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import com.aether.ai.core.security.SecureVault
import com.aether.ai.data.prefs.AssistantProfile
import com.aether.ai.data.prefs.ImageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

data class GeneratedImageResult(
    val localPath: String,
    val fileName: String,
    val providerUsed: String,
    val prompt: String
)

/**
 * Multi-provider image generator supporting 2026 Gemini Nano Banana (generateContent IMAGE),
 * Gemini Imagen, OpenAI (gpt-image-1 / dall-e-3), xAI Grok (grok-2-image), and Pollinations free fallback.
 */
class ImageGeneratorClient(
    private val context: Context,
    private val vault: SecureVault
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun generateImage(
        profile: AssistantProfile,
        prompt: String,
        aspectRatio: String = "1:1"
    ): GeneratedImageResult = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "generated_images").apply { mkdirs() }
        val fileName = "aether_img_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}.png"
        val outFile = File(dir, fileName)

        val bytes: ByteArray = when (profile.imageProvider) {
            ImageProvider.GEMINI -> generateGeminiImage(
                apiKey = vault.getSecret(SecureVault.KEY_GEMINI_API),
                model = profile.imageModel.ifBlank { "gemini-nano-banana-3" },
                prompt = prompt,
                aspectRatio = aspectRatio
            )
            ImageProvider.OPENAI -> generateOpenAiStyle(
                url = "https://api.openai.com/v1/images/generations",
                apiKey = vault.getSecret(SecureVault.KEY_OPENAI_API),
                model = profile.imageModel.ifBlank { "gpt-image-1" },
                prompt = prompt,
                size = when (aspectRatio) {
                    "16:9" -> "1536x1024"
                    "9:16" -> "1024x1536"
                    else -> "1024x1024"
                }
            )
            ImageProvider.XAI_GROK -> generateOpenAiStyle(
                url = "https://api.x.ai/v1/images/generations",
                apiKey = vault.getSecret(SecureVault.KEY_XAI_API),
                model = profile.imageModel.ifBlank { "grok-2-image" },
                prompt = prompt,
                size = null
            )
            ImageProvider.POLLINATIONS_FREE -> generatePollinations(prompt, aspectRatio)
        }

        outFile.writeBytes(bytes)
        GeneratedImageResult(
            localPath = outFile.absolutePath,
            fileName = fileName,
            providerUsed = profile.imageProvider.displayName,
            prompt = prompt
        )
    }

    private fun generateGeminiImage(
        apiKey: String,
        model: String,
        prompt: String,
        aspectRatio: String
    ): ByteArray {
        if (apiKey.isBlank()) {
            return generatePollinations(prompt, aspectRatio)
        }

        val cleanModel = model.removePrefix("models/")
        // Imagen models use :predict; Gemini Nano Banana / Flash Image models use :generateContent
        if (cleanModel.startsWith("imagen")) {
            return runCatching { callImagenPredict(apiKey, cleanModel, prompt, aspectRatio) }
                .getOrElse { generatePollinations(prompt, aspectRatio) }
        }

        val candidates = listOf(cleanModel, "gemini-nano-banana-3", "gemini-nano-banana-2.1", "gemini-2.5-flash-image").distinct()
        for (m in candidates) {
            val attempt = runCatching { callGeminiNativeImage(apiKey, m, prompt, aspectRatio) }
            if (attempt.isSuccess) return attempt.getOrThrow()
        }
        return runCatching { callImagenPredict(apiKey, "imagen-3.0-generate-002", prompt, aspectRatio) }
            .getOrElse { generatePollinations(prompt, aspectRatio) }
    }

    private fun callGeminiNativeImage(apiKey: String, model: String, prompt: String, aspectRatio: String): ByteArray {
        val payload = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "$prompt (aspect ratio $aspectRatio)")))
                )
            )
            .put(
                "generationConfig",
                JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE"))
            )
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Gemini Image HTTP ${resp.code}: ${body.take(200)}")
            val parts = JSONObject(body)
                .optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")
                ?: throw IllegalStateException("No image parts returned")

            for (i in 0 until parts.length()) {
                val inline = parts.getJSONObject(i).optJSONObject("inlineData")
                if (inline != null && inline.optString("data").isNotBlank()) {
                    return Base64.decode(inline.getString("data"), Base64.DEFAULT)
                }
            }
            throw IllegalStateException("Gemini returned text only, no image bytes")
        }
    }

    private fun callImagenPredict(apiKey: String, model: String, prompt: String, aspectRatio: String): ByteArray {
        val payload = JSONObject()
            .put("instances", JSONArray().put(JSONObject().put("prompt", prompt)))
            .put("parameters", JSONObject().put("sampleCount", 1).put("aspectRatio", aspectRatio))
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:predict")
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Imagen HTTP ${resp.code}: ${body.take(200)}")
            val pred = JSONObject(body).getJSONArray("predictions").getJSONObject(0)
            return Base64.decode(pred.getString("bytesBase64Encoded"), Base64.DEFAULT)
        }
    }

    private fun generateOpenAiStyle(url: String, apiKey: String, model: String, prompt: String, size: String?): ByteArray {
        if (apiKey.isBlank()) throw IllegalStateException("API key required for image provider ($model).")
        val payload = JSONObject()
            .put("model", model)
            .put("prompt", prompt)
            .put("n", 1)
            .put("response_format", "b64_json")
        if (size != null) payload.put("size", size)

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Image Gen HTTP ${resp.code}: ${body.take(250)}")
            val item = JSONObject(body).getJSONArray("data").getJSONObject(0)
            val b64 = item.optString("b64_json", "")
            if (b64.isNotBlank()) return Base64.decode(b64, Base64.DEFAULT)
            val imgUrl = item.optString("url", "")
            if (imgUrl.isNotBlank()) return downloadBytes(imgUrl)
            throw IllegalStateException("No image bytes returned")
        }
    }

    private fun generatePollinations(prompt: String, aspectRatio: String): ByteArray {
        val (w, h) = when (aspectRatio) {
            "16:9" -> 1024 to 576
            "9:16" -> 576 to 1024
            else -> 1024 to 1024
        }
        val encoded = URLEncoder.encode(prompt, "UTF-8").replace("+", "%20")
        val seed = (System.currentTimeMillis() % 100_000).toInt()
        return downloadBytes("https://image.pollinations.ai/prompt/$encoded?width=$w&height=$h&seed=$seed&nologo=true")
    }

    private fun downloadBytes(url: String): ByteArray {
        val req = Request.Builder().url(url).get().build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Image download HTTP ${resp.code}")
            return resp.body?.bytes() ?: throw IllegalStateException("Empty image download")
        }
    }

    fun saveToGallery(localPath: String): Boolean {
        return runCatching {
            val file = File(localPath)
            if (!file.exists()) return false
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AetherAI")
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            true
        }.getOrDefault(false)
    }
}
