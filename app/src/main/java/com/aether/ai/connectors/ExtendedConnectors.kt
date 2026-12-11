package com.aether.ai.connectors

import com.aether.ai.core.security.SecureVault
import com.aether.ai.data.db.ConnectorConfigEntity
import com.aether.ai.data.db.ConnectorDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Extended App Connectors Hub:
 * - Live Web Search (Tavily / Brave / DuckDuckGo zero-key fallback)
 * - Live Weather (Open-Meteo zero-key)
 * - Notion, Slack, Discord Webhook, Telegram Bot
 * - Universal Custom MCP Server (JSON-RPC 2.0) & Custom REST Webhook for unlimited integrations!
 */
class ExtendedConnectors(
    private val vault: SecureVault,
    private val connectorDao: ConnectorDao
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    // ---------- LIVE WEB SEARCH (Grok-style real-time info) ----------

    suspend fun webSearch(query: String, maxResults: Int = 6): String = withContext(Dispatchers.IO) {
        val tavilyKey = vault.getSecret(SecureVault.KEY_TAVILY_API_KEY)
        if (tavilyKey.isNotBlank()) {
            return@withContext runCatching { searchTavily(tavilyKey, query, maxResults) }
                .getOrElse { searchDuckDuckGo(query, maxResults) }
        }
        val braveKey = vault.getSecret(SecureVault.KEY_BRAVE_SEARCH_KEY)
        if (braveKey.isNotBlank()) {
            return@withContext runCatching { searchBrave(braveKey, query, maxResults) }
                .getOrElse { searchDuckDuckGo(query, maxResults) }
        }
        searchDuckDuckGo(query, maxResults)
    }

    private fun searchTavily(apiKey: String, query: String, maxResults: Int): String {
        val payload = JSONObject()
            .put("api_key", apiKey)
            .put("query", query)
            .put("max_results", maxResults)
            .put("include_answer", true)
        val req = Request.Builder()
            .url("https://api.tavily.com/search")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        return http.newCall(req).execute().use { resp ->
            val json = JSONObject(resp.body?.string().orEmpty())
            val answer = json.optString("answer", "")
            val results = json.optJSONArray("results") ?: JSONArray()
            buildString {
                if (answer.isNotBlank()) appendLine("Quick Answer: $answer\n")
                for (i in 0 until results.length()) {
                    val r = results.getJSONObject(i)
                    appendLine("${i + 1}. ${r.optString("title")} (${r.optString("url")})\n   ${r.optString("content").take(260)}")
                }
            }
        }
    }

    private fun searchBrave(apiKey: String, query: String, maxResults: Int): String {
        val url = "https://api.search.brave.com/res/v1/web/search?q=${URLEncoder.encode(query, "UTF-8")}&count=$maxResults"
        val req = Request.Builder().url(url).header("X-Subscription-Token", apiKey).get().build()
        return http.newCall(req).execute().use { resp ->
            val json = JSONObject(resp.body?.string().orEmpty())
            val results = json.optJSONObject("web")?.optJSONArray("results") ?: JSONArray()
            buildString {
                appendLine("Web Search Results for \"$query\":")
                for (i in 0 until results.length()) {
                    val r = results.getJSONObject(i)
                    appendLine("${i + 1}. ${r.optString("title")} (${r.optString("url")})\n   ${r.optString("description")}")
                }
            }
        }
    }

    private fun searchDuckDuckGo(query: String, maxResults: Int): String {
        val enc = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://html.duckduckgo.com/html/?q=$enc")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            val html = resp.body?.string().orEmpty()
            val linkRegex = Regex("""<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
            val snipRegex = Regex("""<a[^>]*class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
            val links = linkRegex.findAll(html).take(maxResults).toList()
            val snips = snipRegex.findAll(html).take(maxResults).toList()
            if (links.isEmpty()) {
                // Fallback to instant answer API
                val iaReq = Request.Builder().url("https://api.duckduckgo.com/?q=$enc&format=json&no_html=1").get().build()
                http.newCall(iaReq).execute().use { iaResp ->
                    val j = JSONObject(iaResp.body?.string().orEmpty())
                    val abs = j.optString("AbstractText", "")
                    if (abs.isNotBlank()) return abs
                }
                return "No direct web search snippets extracted for \"$query\". Tip: use `browser_open_url` to browse live pages directly."
            }
            return buildString {
                appendLine("Live Web Search Results for \"$query\":")
                links.forEachIndexed { idx, match ->
                    val title = stripHtml(match.groupValues[2])
                    val href = match.groupValues[1]
                    val snippet = snips.getOrNull(idx)?.let { stripHtml(it.groupValues[1]) }.orEmpty()
                    appendLine("${idx + 1}. $title\n   URL: $href\n   $snippet")
                }
            }
        }
    }

    // ---------- WEATHER (Free Open-Meteo) ----------

    suspend fun getWeather(city: String): String = withContext(Dispatchers.IO) {
        val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(city, "UTF-8")}&count=1"
        val geoResp = http.newCall(Request.Builder().url(geoUrl).get().build()).execute().use { it.body?.string().orEmpty() }
        val loc = JSONObject(geoResp).optJSONArray("results")?.optJSONObject(0)
            ?: return@withContext "Could not find location \"$city\"."
        val lat = loc.getDouble("latitude")
        val lon = loc.getDouble("longitude")
        val resolvedName = "${loc.optString("name")}, ${loc.optString("country")}"

        val wxUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,apparent_temperature,wind_speed_10m,weather_code&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=3"
        val wxResp = http.newCall(Request.Builder().url(wxUrl).get().build()).execute().use { it.body?.string().orEmpty() }
        val wx = JSONObject(wxResp)
        val cur = wx.optJSONObject("current") ?: return@withContext "Weather unavailable for $resolvedName."
        "Weather in $resolvedName: ${cur.optDouble("temperature_2m")}°C (feels like ${cur.optDouble("apparent_temperature")}°C), Humidity ${cur.optInt("relative_humidity_2m")}%, Wind ${cur.optDouble("wind_speed_10m")} km/h."
    }

    // ---------- NOTION ----------

    suspend fun notionSearch(query: String): String = withContext(Dispatchers.IO) {
        val token = vault.getSecret(SecureVault.KEY_NOTION_TOKEN)
        if (token.isBlank()) throw IllegalStateException("Notion is not connected. Add your Notion Integration Token in Apps → Notion.")
        val payload = JSONObject().put("query", query).put("page_size", 10)
        val req = Request.Builder()
            .url("https://api.notion.com/v1/search")
            .header("Authorization", "Bearer $token")
            .header("Notion-Version", "2022-06-28")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Notion HTTP ${resp.code}: ${body.take(250)}")
            val arr = JSONObject(body).optJSONArray("results") ?: JSONArray()
            buildString {
                appendLine("Notion Search Results (${arr.length()}):")
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    appendLine("- [${item.optString("id")}] (${item.optString("object")}) ${item.optString("url")}")
                }
            }
        }
    }

    // ---------- SLACK ----------

    suspend fun slackPostMessage(channelId: String, text: String): String = withContext(Dispatchers.IO) {
        val token = vault.getSecret(SecureVault.KEY_SLACK_TOKEN)
        if (token.isBlank()) throw IllegalStateException("Slack not connected. Add your Slack Bot Token in Apps → Slack.")
        val payload = JSONObject().put("channel", channelId).put("text", text)
        val req = Request.Builder()
            .url("https://slack.com/api/chat.postMessage")
            .header("Authorization", "Bearer $token")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        http.newCall(req).execute().use { resp ->
            val json = JSONObject(resp.body?.string().orEmpty())
            if (!json.optBoolean("ok")) throw IllegalStateException("Slack error: ${json.optString("error")}")
            "Posted message to Slack channel $channelId."
        }
    }

    // ---------- DISCORD ----------

    suspend fun discordSendWebhook(content: String): String = withContext(Dispatchers.IO) {
        val url = vault.getSecret(SecureVault.KEY_DISCORD_WEBHOOK)
        if (url.isBlank()) throw IllegalStateException("Discord Webhook not configured. Add webhook URL in Apps → Discord.")
        val req = Request.Builder()
            .url(url)
            .post(JSONObject().put("content", content).toString().toRequestBody(jsonMediaType))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Discord HTTP ${resp.code}")
            "Sent message to Discord webhook."
        }
    }

    // ---------- TELEGRAM ----------

    suspend fun telegramSendMessage(text: String, overrideChatId: String = ""): String = withContext(Dispatchers.IO) {
        val botToken = vault.getSecret(SecureVault.KEY_TELEGRAM_BOT_TOKEN)
        val chatId = overrideChatId.ifBlank { vault.getSecret(SecureVault.KEY_TELEGRAM_CHAT_ID) }
        if (botToken.isBlank() || chatId.isBlank()) {
            throw IllegalStateException("Telegram not configured. Add Bot Token & Chat ID in Apps → Telegram.")
        }
        val payload = JSONObject().put("chat_id", chatId).put("text", text)
        val req = Request.Builder()
            .url("https://api.telegram.org/bot$botToken/sendMessage")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Telegram HTTP ${resp.code}: ${body.take(250)}")
            "Sent Telegram message to chat $chatId."
        }
    }

    // ---------- UNIVERSAL CUSTOM MCP SERVER & WEBHOOK ----------

    suspend fun callCustomMcp(method: String, paramsJson: String = "{}"): String = withContext(Dispatchers.IO) {
        val cfg = connectorDao.getConnector("custom_mcp")
        val endpoint = cfg?.endpointUrl.orEmpty()
        if (endpoint.isBlank()) throw IllegalStateException("Custom MCP server URL is not configured in Apps → Custom MCP Server.")
        val token = vault.getSecret(SecureVault.KEY_CUSTOM_MCP_TOKEN)
        val rpc = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", System.currentTimeMillis())
            .put("method", method)
            .put("params", runCatching { JSONObject(paramsJson) }.getOrDefault(JSONObject()))
        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(rpc.toString().toRequestBody(jsonMediaType))
        if (token.isNotBlank()) reqBuilder.header("Authorization", "Bearer $token")
        http.newCall(reqBuilder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("MCP HTTP ${resp.code}: ${body.take(300)}")
            body.take(6000)
        }
    }

    suspend fun callCustomWebhook(url: String, method: String = "POST", bodyJson: String = "{}"): String = withContext(Dispatchers.IO) {
        val targetUrl = url.ifBlank { connectorDao.getConnector("custom_webhook")?.endpointUrl.orEmpty() }
        if (targetUrl.isBlank()) throw IllegalStateException("No Webhook URL provided or configured in Apps → Custom Webhook.")
        val reqBuilder = Request.Builder().url(targetUrl)
        when (method.uppercase()) {
            "GET" -> reqBuilder.get()
            "PUT" -> reqBuilder.put(bodyJson.toRequestBody(jsonMediaType))
            else -> reqBuilder.post(bodyJson.toRequestBody(jsonMediaType))
        }
        http.newCall(reqBuilder.build()).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            "Webhook HTTP ${resp.code}: ${respBody.take(3000)}"
        }
    }

    private fun stripHtml(s: String): String = s
        .replace(Regex("<[^>]*>"), "")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#x27;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(Regex("\\s+"), " ")
        .trim()

    companion object {
        fun defaultConnectorCatalog(): List<ConnectorConfigEntity> = listOf(
            ConnectorConfigEntity("gmail", "GMAIL", "Gmail", "Read, search, draft & send emails", false),
            ConnectorConfigEntity("google_drive", "GOOGLE_DRIVE", "Google Drive", "Search, list & read Drive files", false),
            ConnectorConfigEntity("google_sheets", "GOOGLE_SHEETS", "Google Sheets", "Read ranges & append spreadsheet rows", false),
            ConnectorConfigEntity("google_docs", "GOOGLE_DOCS", "Google Docs", "Create & write Google Documents", false),
            ConnectorConfigEntity("google_calendar", "GOOGLE_CALENDAR", "Google Calendar", "Check agenda & schedule events", false),
            ConnectorConfigEntity("github", "GITHUB", "GitHub", "Repos, issues, files & notifications", false),
            ConnectorConfigEntity("notion", "NOTION", "Notion", "Search workspaces & pages", false),
            ConnectorConfigEntity("slack", "SLACK", "Slack", "Post updates to Slack channels", false),
            ConnectorConfigEntity("discord", "DISCORD", "Discord", "Send messages via Discord webhooks", false),
            ConnectorConfigEntity("telegram", "TELEGRAM", "Telegram", "Send Telegram bot messages", false),
            ConnectorConfigEntity("web_search", "WEB_SEARCH", "Live Web Search", "DuckDuckGo built-in + optional Tavily/Brave", true),
            ConnectorConfigEntity("weather", "WEATHER", "Live Weather", "Open-Meteo forecasts (ready out of the box)", true),
            ConnectorConfigEntity("custom_mcp", "CUSTOM_MCP", "Custom MCP Server", "Connect any Model Context Protocol JSON-RPC server", false),
            ConnectorConfigEntity("custom_webhook", "CUSTOM_WEBHOOK", "Custom REST Webhook", "Trigger Zapier, Make, n8n, or any custom API", false)
        )
    }
}
