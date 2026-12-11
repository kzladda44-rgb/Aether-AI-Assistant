package com.aether.ai.connectors

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import com.aether.ai.core.security.SecureVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Self-contained on-device Google Workspace connector supporting:
 * Gmail, Google Drive, Google Sheets, Google Docs, and Google Calendar
 * via OAuth2 PKCE (Chrome Custom Tabs) or direct OAuth token paste.
 */
class GoogleWorkspaceConnector(
    private val vault: SecureVault
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var pendingCodeVerifier: String? = null

    fun isConnected(): Boolean = vault.hasSecret(SecureVault.KEY_GOOGLE_ACCESS_TOKEN)

    fun launchOAuthPkce(context: Context, clientId: String) {
        val cleanId = clientId.trim()
        vault.setSecret(SecureVault.KEY_GOOGLE_CLIENT_ID, cleanId)

        val randomBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(randomBytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        pendingCodeVerifier = verifier

        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

        val scopes = listOf(
            "https://www.googleapis.com/auth/gmail.modify",
            "https://www.googleapis.com/auth/drive",
            "https://www.googleapis.com/auth/spreadsheets",
            "https://www.googleapis.com/auth/documents",
            "https://www.googleapis.com/auth/calendar"
        ).joinToString(" ")

        val authUri = Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon()
            .appendQueryParameter("client_id", cleanId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", scopes)
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()

        CustomTabsIntent.Builder().build().launchUrl(context, authUri)
    }

    suspend fun handleOAuthRedirect(uri: Uri): String = withContext(Dispatchers.IO) {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) return@withContext "Google OAuth cancelled/failed: $error"

        val code = uri.getQueryParameter("code")
            ?: return@withContext "No authorization code found in callback."
        val clientId = vault.getSecret(SecureVault.KEY_GOOGLE_CLIENT_ID)
        val verifier = pendingCodeVerifier ?: return@withContext "PKCE verifier expired; please try connecting again."

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("code", code)
            .add("code_verifier", verifier)
            .add("grant_type", "authorization_code")
            .add("redirect_uri", REDIRECT_URI)
            .build()

        val req = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(form)
            .build()

        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) return@withContext "Token exchange failed (${resp.code}): ${body.take(250)}"
            val json = JSONObject(body)
            vault.setSecret(SecureVault.KEY_GOOGLE_ACCESS_TOKEN, json.getString("access_token"))
            val refresh = json.optString("refresh_token", "")
            if (refresh.isNotBlank()) vault.setSecret(SecureVault.KEY_GOOGLE_REFRESH_TOKEN, refresh)
            val expiresIn = json.optLong("expires_in", 3600L)
            vault.setSecret(SecureVault.KEY_GOOGLE_TOKEN_EXPIRY, (System.currentTimeMillis() + expiresIn * 1000L).toString())
            "Connected to Google Workspace (Gmail, Drive, Sheets, Docs & Calendar)!"
        }
    }

    private fun getValidAccessToken(): String {
        val token = vault.getSecret(SecureVault.KEY_GOOGLE_ACCESS_TOKEN)
        if (token.isBlank()) {
            throw IllegalStateException("Google Workspace is not connected. Open Apps → Google Workspace to connect via OAuth or paste an access token.")
        }
        val expiry = vault.getSecret(SecureVault.KEY_GOOGLE_TOKEN_EXPIRY).toLongOrNull() ?: 0L
        val refresh = vault.getSecret(SecureVault.KEY_GOOGLE_REFRESH_TOKEN)
        val clientId = vault.getSecret(SecureVault.KEY_GOOGLE_CLIENT_ID)

        if (expiry > 0 && System.currentTimeMillis() > expiry - 60_000L && refresh.isNotBlank() && clientId.isNotBlank()) {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("refresh_token", refresh)
                .add("grant_type", "refresh_token")
                .build()
            val req = Request.Builder().url("https://oauth2.googleapis.com/token").post(form).build()
            runCatching {
                http.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        val newToken = json.getString("access_token")
                        vault.setSecret(SecureVault.KEY_GOOGLE_ACCESS_TOKEN, newToken)
                        val exp = System.currentTimeMillis() + json.optLong("expires_in", 3600L) * 1000L
                        vault.setSecret(SecureVault.KEY_GOOGLE_TOKEN_EXPIRY, exp.toString())
                        return newToken
                    }
                }
            }
        }
        return token
    }

    // ---------- GMAIL ----------

    suspend fun gmailListMessages(query: String = "", maxResults: Int = 8): String = withContext(Dispatchers.IO) {
        val qParam = if (query.isNotBlank()) "&q=" + URLEncoder.encode(query, "UTF-8") else ""
        val listBody = authedGet("https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=${maxResults.coerceIn(1, 20)}$qParam")
        val messages = JSONObject(listBody).optJSONArray("messages") ?: return@withContext "No Gmail messages found for query \"$query\"."

        val sb = StringBuilder("Gmail Messages (${messages.length()}):\n")
        for (i in 0 until minOf(messages.length(), maxResults)) {
            val id = messages.getJSONObject(i).getString("id")
            val detail = JSONObject(
                authedGet("https://gmail.googleapis.com/gmail/v1/users/me/messages/$id?format=metadata&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date")
            )
            val headers = detail.optJSONObject("payload")?.optJSONArray("headers") ?: JSONArray()
            var from = ""
            var subject = "(No subject)"
            var date = ""
            for (h in 0 until headers.length()) {
                val obj = headers.getJSONObject(h)
                when (obj.optString("name")) {
                    "From" -> from = obj.optString("value")
                    "Subject" -> subject = obj.optString("value")
                    "Date" -> date = obj.optString("value")
                }
            }
            val snippet = detail.optString("snippet", "").take(140)
            sb.appendLine("- [$id] $subject | From: $from | $date\n  $snippet")
        }
        sb.toString()
    }

    suspend fun gmailReadMessage(messageId: String): String = withContext(Dispatchers.IO) {
        val body = authedGet("https://gmail.googleapis.com/gmail/v1/users/me/messages/$messageId?format=full")
        val json = JSONObject(body)
        val snippet = json.optString("snippet", "")
        val payload = json.optJSONObject("payload")
        val extracted = extractGmailBody(payload).ifBlank { snippet }
        "Gmail Message $messageId:\n${extracted.take(6000)}"
    }

    suspend fun gmailSendEmail(to: String, subject: String, bodyText: String): String = withContext(Dispatchers.IO) {
        val mime = "To: $to\r\nSubject: $subject\r\nContent-Type: text/plain; charset=\"UTF-8\"\r\n\r\n$bodyText"
        val raw = Base64.encodeToString(mime.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val resp = authedPost(
            "https://gmail.googleapis.com/gmail/v1/users/me/messages/send",
            JSONObject().put("raw", raw).toString()
        )
        val id = JSONObject(resp).optString("id", "")
        "Email sent to $to (Subject: \"$subject\", Gmail ID: $id)."
    }

    // ---------- GOOGLE DRIVE ----------

    suspend fun driveListFiles(query: String = "", maxResults: Int = 15): String = withContext(Dispatchers.IO) {
        val qFilter = if (query.isNotBlank()) {
            val safe = query.replace("'", "\\'")
            "&q=" + URLEncoder.encode("name contains '$safe' and trashed = false", "UTF-8")
        } else {
            "&q=" + URLEncoder.encode("trashed = false", "UTF-8")
        }
        val body = authedGet(
            "https://www.googleapis.com/drive/v3/files?pageSize=${maxResults.coerceIn(1, 30)}&fields=files(id,name,mimeType,modifiedTime,webViewLink)$qFilter"
        )
        val files = JSONObject(body).optJSONArray("files") ?: return@withContext "No Drive files found."
        buildString {
            appendLine("Google Drive Files (${files.length()}):")
            for (i in 0 until files.length()) {
                val f = files.getJSONObject(i)
                appendLine("- [${f.getString("id")}] ${f.getString("name")} (${f.optString("mimeType")}) | ${f.optString("webViewLink")}")
            }
        }
    }

    suspend fun driveReadFile(fileId: String, mimeType: String = ""): String = withContext(Dispatchers.IO) {
        val url = when {
            mimeType.contains("google-apps.document") -> "https://www.googleapis.com/drive/v3/files/$fileId/export?mimeType=text/plain"
            mimeType.contains("google-apps.spreadsheet") -> "https://www.googleapis.com/drive/v3/files/$fileId/export?mimeType=text/csv"
            else -> "https://www.googleapis.com/drive/v3/files/$fileId?alt=media"
        }
        authedGet(url).take(8000)
    }

    // ---------- GOOGLE SHEETS ----------

    suspend fun sheetsReadRange(spreadsheetId: String, range: String): String = withContext(Dispatchers.IO) {
        val encodedRange = URLEncoder.encode(range, "UTF-8")
        val body = authedGet("https://sheets.googleapis.com/v4/spreadsheets/$spreadsheetId/values/$encodedRange")
        val values = JSONObject(body).optJSONArray("values") ?: return@withContext "Range $range is empty."
        buildString {
            appendLine("Google Sheet ($spreadsheetId • $range):")
            for (r in 0 until values.length()) {
                val row = values.getJSONArray(r)
                val cells = (0 until row.length()).map { row.optString(it, "") }
                appendLine("Row ${r + 1}: ${cells.joinToString(" | ")}")
            }
        }
    }

    suspend fun sheetsAppendRow(spreadsheetId: String, range: String, valuesCsv: String): String = withContext(Dispatchers.IO) {
        val encodedRange = URLEncoder.encode(range, "UTF-8")
        val row = JSONArray(valuesCsv.split(",").map { it.trim() })
        val payload = JSONObject().put("values", JSONArray().put(row))
        authedPost(
            "https://sheets.googleapis.com/v4/spreadsheets/$spreadsheetId/values/$encodedRange:append?valueInputOption=USER_ENTERED",
            payload.toString()
        )
        "Appended row [$valuesCsv] to Google Sheet $spreadsheetId ($range)."
    }

    // ---------- GOOGLE DOCS ----------

    suspend fun docsCreateDocument(title: String, content: String): String = withContext(Dispatchers.IO) {
        val created = JSONObject(
            authedPost("https://docs.googleapis.com/v1/documents", JSONObject().put("title", title).toString())
        )
        val docId = created.getString("documentId")
        if (content.isNotBlank()) {
            val batch = JSONObject().put(
                "requests",
                JSONArray().put(
                    JSONObject().put(
                        "insertText",
                        JSONObject()
                            .put("location", JSONObject().put("index", 1))
                            .put("text", content)
                    )
                )
            )
            authedPost("https://docs.googleapis.com/v1/documents/$docId:batchUpdate", batch.toString())
        }
        "Created Google Doc \"$title\" (ID: $docId) -> https://docs.google.com/document/d/$docId/edit"
    }

    // ---------- GOOGLE CALENDAR ----------

    suspend fun calendarListEvents(maxResults: Int = 10): String = withContext(Dispatchers.IO) {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val body = authedGet(
            "https://www.googleapis.com/calendar/v3/calendars/primary/events?timeMin=${URLEncoder.encode(iso, "UTF-8")}&singleEvents=true&orderBy=startTime&maxResults=${maxResults.coerceIn(1, 25)}"
        )
        val items = JSONObject(body).optJSONArray("items") ?: return@withContext "No upcoming calendar events."
        buildString {
            appendLine("Upcoming Calendar Events (${items.length()}):")
            for (i in 0 until items.length()) {
                val ev = items.getJSONObject(i)
                val start = ev.optJSONObject("start")?.let { it.optString("dateTime").ifBlank { it.optString("date") } }.orEmpty()
                appendLine("- ${ev.optString("summary", "(Untitled)")} @ $start")
            }
        }
    }

    suspend fun calendarCreateEvent(summary: String, startIso: String, endIso: String, description: String = ""): String = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("summary", summary)
            .put("description", description)
            .put("start", JSONObject().put("dateTime", startIso))
            .put("end", JSONObject().put("dateTime", endIso))
        val resp = JSONObject(
            authedPost("https://www.googleapis.com/calendar/v3/calendars/primary/events", payload.toString())
        )
        "Created Calendar event \"$summary\" -> ${resp.optString("htmlLink", resp.optString("id"))}"
    }

    private fun extractGmailBody(payload: JSONObject?): String {
        if (payload == null) return ""
        val directData = payload.optJSONObject("body")?.optString("data", "").orEmpty()
        if (directData.isNotBlank()) {
            return String(Base64.decode(directData, Base64.URL_SAFE), Charsets.UTF_8)
        }
        val parts = payload.optJSONArray("parts") ?: return ""
        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            val mime = part.optString("mimeType", "")
            if (mime == "text/plain") {
                val data = part.optJSONObject("body")?.optString("data", "").orEmpty()
                if (data.isNotBlank()) {
                    return String(Base64.decode(data, Base64.URL_SAFE), Charsets.UTF_8)
                }
            }
            val nested = extractGmailBody(part)
            if (nested.isNotBlank()) return nested
        }
        return ""
    }

    private fun authedGet(url: String): String {
        val token = getValidAccessToken()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Google API HTTP ${resp.code}: ${body.take(300)}")
            return body
        }
    }

    private fun authedPost(url: String, jsonBody: String): String {
        val token = getValidAccessToken()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .post(jsonBody.toRequestBody(jsonMediaType))
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Google API HTTP ${resp.code}: ${body.take(300)}")
            return body
        }
    }

    companion object {
        const val REDIRECT_URI = "aetherai://oauth/google"
    }
}
