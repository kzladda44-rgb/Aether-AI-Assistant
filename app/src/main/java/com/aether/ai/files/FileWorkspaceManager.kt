package com.aether.ai.files

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import com.aether.ai.data.db.WorkspaceFileDao
import com.aether.ai.data.db.WorkspaceFileEntity
import com.aether.ai.domain.llm.AttachmentItem
import com.aether.ai.domain.llm.InlineImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class ImportedUpload(
    val attachment: AttachmentItem,
    val inlineImage: InlineImage? = null,
    val extractedText: String? = null
)

/**
 * Manages AI-created workspace files, user-uploaded files & images (via SAF),
 * multimodal vision encoding, and Android FileProvider sharing.
 */
class FileWorkspaceManager(
    private val context: Context,
    private val workspaceFileDao: WorkspaceFileDao
) {
    private val workspaceDir: File
        get() = File(context.filesDir, "workspace").apply { mkdirs() }

    private val uploadsDir: File
        get() = File(context.filesDir, "uploads").apply { mkdirs() }

    suspend fun createAiFile(
        fileName: String,
        content: String,
        threadId: String
    ): WorkspaceFileEntity = withContext(Dispatchers.IO) {
        val safeName = fileName.replace(Regex("""[^a-zA-Z0-9._-]"""), "_").ifBlank { "note_${System.currentTimeMillis()}.txt" }
        val file = File(workspaceDir, safeName)
        file.writeText(content)
        val mime = guessMimeType(safeName)
        val entity = WorkspaceFileEntity(
            name = safeName,
            mimeType = mime,
            localPath = file.absolutePath,
            sizeBytes = file.length(),
            createdByAi = true,
            threadId = threadId
        )
        workspaceFileDao.insertFile(entity)
        entity
    }

    suspend fun readWorkspaceFile(fileName: String): String = withContext(Dispatchers.IO) {
        val safeName = fileName.substringAfterLast('/')
        val candidates = listOf(File(workspaceDir, safeName), File(uploadsDir, safeName), File(fileName))
        val target = candidates.firstOrNull { it.exists() && it.isFile }
            ?: return@withContext "File not found: $fileName"
        if (target.length() > 250_000) {
            target.readText().take(24_000) + "\n\n[Truncated — file size ${target.length()} bytes]"
        } else {
            target.readText()
        }
    }

    suspend fun listWorkspaceFiles(): List<WorkspaceFileEntity> = withContext(Dispatchers.IO) {
        workspaceFileDao.getRecentFiles(50)
    }

    suspend fun importUserUri(uri: Uri, threadId: String): ImportedUpload = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        val displayName = resolveDisplayName(uri) ?: "upload_${System.currentTimeMillis()}"
        val safeName = "${System.currentTimeMillis()}_${displayName.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")}"
        val destFile = File(uploadsDir, safeName)

        resolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { out -> input.copyTo(out) }
        } ?: throw IllegalStateException("Could not open selected file")

        workspaceFileDao.insertFile(
            WorkspaceFileEntity(
                name = displayName,
                mimeType = mimeType,
                localPath = destFile.absolutePath,
                sizeBytes = destFile.length(),
                createdByAi = false,
                threadId = threadId
            )
        )

        if (mimeType.startsWith("image/")) {
            val b64 = encodeImageFileForVision(destFile)
            ImportedUpload(
                attachment = AttachmentItem(
                    type = "uploaded_image",
                    name = displayName,
                    localPath = destFile.absolutePath,
                    mimeType = "image/jpeg",
                    subtitle = formatSize(destFile.length())
                ),
                inlineImage = InlineImage(mimeType = "image/jpeg", base64Data = b64, label = displayName)
            )
        } else {
            val text = extractReadableText(destFile, mimeType)
            ImportedUpload(
                attachment = AttachmentItem(
                    type = "uploaded_file",
                    name = displayName,
                    localPath = destFile.absolutePath,
                    mimeType = mimeType,
                    subtitle = formatSize(destFile.length())
                ),
                extractedText = text
            )
        }
    }

    fun encodeImageFileForVision(file: File, maxDimension: Int = 1024): String {
        val original = BitmapFactory.decodeFile(file.absolutePath)
            ?: return Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        val scaled = scaleBitmap(original, maxDimension)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
        if (scaled !== original) scaled.recycle()
        original.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun copyAvatarToInternal(uri: Uri): String {
        val dir = File(context.filesDir, "generated_images").apply { mkdirs() }
        val dest = File(dir, "avatar_custom_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { out -> input.copyTo(out) }
        }
        return dest.absolutePath
    }

    fun createShareIntent(localPath: String, mimeType: String): Intent? {
        val file = File(localPath)
        if (!file.exists()) return null
        val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun extractReadableText(file: File, mimeType: String): String {
        val ext = file.extension.lowercase()
        val textExtensions = setOf("txt", "md", "csv", "json", "xml", "html", "htm", "kt", "java", "py", "js", "ts", "tsx", "css", "yaml", "yml", "sh", "sql", "log", "ini", "gradle", "properties")
        return when {
            mimeType.startsWith("text/") || ext in textExtensions -> {
                file.readText().take(18_000)
            }
            ext == "pdf" || mimeType == "application/pdf" -> {
                // Lightweight pure-JVM PDF printable string extraction fallback
                val raw = file.readBytes().toString(Charsets.ISO_8859_1)
                val matches = Regex("""\(([\x20-\x7E]{3,200})\)""").findAll(raw)
                    .map { it.groupValues[1] }
                    .filter { !it.startsWith("Adobe") && it.any(Char::isLetter) }
                    .take(400)
                    .joinToString(" ")
                if (matches.isNotBlank()) {
                    "[Extracted PDF text from ${file.name}]:\n${matches.take(14_000)}"
                } else {
                    "[Uploaded PDF file: ${file.name} (${formatSize(file.length())}) saved at ${file.absolutePath}]"
                }
            }
            else -> "[Uploaded file: ${file.name}, type=$mimeType, size=${formatSize(file.length())}, path=${file.absolutePath}]"
        }
    }

    private fun scaleBitmap(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun guessMimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "md" -> "text/markdown"
        "json" -> "application/json"
        "csv" -> "text/csv"
        "html", "htm" -> "text/html"
        "txt", "kt", "java", "py", "js", "ts" -> "text/plain"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        else -> "application/octet-stream"
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
