package com.aether.ai.connectors

import android.util.Base64
import com.aether.ai.core.security.SecureVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class GitHubConnector(private val vault: SecureVault) {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    fun isConnected(): Boolean = vault.hasSecret(SecureVault.KEY_GITHUB_TOKEN)

    suspend fun listRepos(limit: Int = 12): String = withContext(Dispatchers.IO) {
        val body = authedGet("https://api.github.com/user/repos?sort=updated&per_page=${limit.coerceIn(1, 30)}")
        val arr = JSONArray(body)
        buildString {
            appendLine("GitHub Repositories (${arr.length()}):")
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                appendLine("- ${r.getString("full_name")} [${if (r.optBoolean("private")) "private" else "public"}] ★${r.optInt("stargazers_count")} — ${r.optString("description", "")}")
            }
        }
    }

    suspend fun listIssues(ownerRepo: String, state: String = "open"): String = withContext(Dispatchers.IO) {
        val body = authedGet("https://api.github.com/repos/$ownerRepo/issues?state=$state&per_page=15")
        val arr = JSONArray(body)
        if (arr.length() == 0) return@withContext "No $state issues in $ownerRepo."
        buildString {
            appendLine("GitHub Issues ($ownerRepo • $state):")
            for (i in 0 until arr.length()) {
                val issue = arr.getJSONObject(i)
                appendLine("- #${issue.getInt("number")} ${issue.getString("title")} (${issue.optString("html_url")})")
            }
        }
    }

    suspend fun createIssue(ownerRepo: String, title: String, bodyText: String): String = withContext(Dispatchers.IO) {
        val payload = JSONObject().put("title", title).put("body", bodyText)
        val resp = JSONObject(authedPost("https://api.github.com/repos/$ownerRepo/issues", payload.toString()))
        "Created GitHub issue #${resp.optInt("number")} in $ownerRepo -> ${resp.optString("html_url")}"
    }

    suspend fun readFile(ownerRepo: String, path: String): String = withContext(Dispatchers.IO) {
        val cleanPath = path.trimStart('/')
        val resp = JSONObject(authedGet("https://api.github.com/repos/$ownerRepo/contents/$cleanPath"))
        val contentB64 = resp.optString("content", "").replace("\n", "")
        if (contentB64.isBlank()) return@withContext "Empty or non-file path: $ownerRepo/$cleanPath"
        val decoded = String(Base64.decode(contentB64, Base64.DEFAULT), Charsets.UTF_8)
        "GitHub File $ownerRepo/$cleanPath:\n${decoded.take(8000)}"
    }

    suspend fun listNotifications(): String = withContext(Dispatchers.IO) {
        val body = authedGet("https://api.github.com/notifications?per_page=12")
        val arr = JSONArray(body)
        if (arr.length() == 0) return@withContext "No unread GitHub notifications."
        buildString {
            appendLine("GitHub Notifications (${arr.length()}):")
            for (i in 0 until arr.length()) {
                val n = arr.getJSONObject(i)
                val repo = n.optJSONObject("repository")?.optString("full_name").orEmpty()
                val subj = n.optJSONObject("subject")
                appendLine("- [$repo] ${subj?.optString("type")}: ${subj?.optString("title")}")
            }
        }
    }

    private fun authedGet(url: String): String {
        val token = vault.getSecret(SecureVault.KEY_GITHUB_TOKEN)
        if (token.isBlank()) throw IllegalStateException("GitHub not connected. Open Apps → GitHub to add your Personal Access Token.")
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("GitHub HTTP ${resp.code}: ${body.take(300)}")
            return body
        }
    }

    private fun authedPost(url: String, jsonBody: String): String {
        val token = vault.getSecret(SecureVault.KEY_GITHUB_TOKEN)
        if (token.isBlank()) throw IllegalStateException("GitHub not connected. Open Apps → GitHub to add your Personal Access Token.")
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .post(jsonBody.toRequestBody(jsonMediaType))
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("GitHub HTTP ${resp.code}: ${body.take(300)}")
            return body
        }
    }
}
