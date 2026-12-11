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
 * Multi-provider image generator supporting OpenAI (gpt-image-1 / dall-e-3),
 * xAI Grok (grok-2-image), Google Gemini Imagen, and Pollinations (zero-key free default).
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
            ImageProvider.GEMINI -> generateGeminiImagen(
                apiKey = vault.getSecret(SecureVault.KEY_GEMINI_API),
                model = profile.imageModel.ifBlank { "imagen-3.0-generate-002" },
                prompt = prompt,
                aspectRatio = aspectRatio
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

    private fun generateOpenAiStyle(
        url: String,
        apiKey: String,
        model: String,
        prompt: String,
        size: String?
    ): ByteArray {
        if (apiKey.isBlank()) throw IllegalStateException("API key required for image provider ($model). Switch to Pollinations Free or add your key in Settings.")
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
            if (!resp.isSuccessful) throw IllegalStateException("Image Gen HTTP ${resp.code}: ${body.take(300)}")
            val item = JSONObject(body).getJSONArray("data").getJSONObject(0)
            val b64 = item.optString("b64_json", "")
            if (b64.isNotBlank()) return Base64.decode(b64, Base64.DEFAULT)
            val imgUrl = item.optString("url", "")
            if (imgUrl.isNotBlank()) return downloadBytes(imgUrl)
            throw IllegalStateException("No image bytes returned")
        }
    }

    private fun generateGeminiImagen(
        apiKey: String,
        model: String,
        prompt: String,
        aspectRatio: String
    ): ByteArray {
        if (apiKey.isBlank()) throw IllegalStateException("Gemini API key required for Imagen. Add key in Settings or switch to Pollinations Free.")
        val payload = JSONObject()
            .put("instances", org.json.JSONArray().put(JSONObject().put("prompt", prompt)))
            .put(
                "parameters",
                JSONObject()
                    .put("sampleCount", 1)
                    .put("aspectRatio", aspectRatio)
            )
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:predict?key=$apiKey"
        val req = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Gemini Imagen HTTP ${resp.code}: ${body.take(300)}")
            val pred = JSONObject(body).getJSONArray("predictions").getJSONObject(0)
            val b64 = pred.getString("bytesBase64Encoded")
            return Base64.decode(b64, Base64.DEFAULT)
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
        val url = "https://image.pollinations.ai/prompt/$encoded?width=$w&height=$h&seed=$seed&nologo=true"
        return downloadBytes(url)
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
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return false
            context.contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            true
        }.getOrDefault(false)
    }
}
