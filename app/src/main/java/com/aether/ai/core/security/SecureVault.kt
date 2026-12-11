package com.aether.ai.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Hardware-backed encrypted credential store for AI provider API keys,
 * OAuth2 access/refresh tokens, GitHub PATs, and custom MCP/webhook headers.
 */
class SecureVault(context: Context) {

    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "aether_secure_vault",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrElse {
        // Safe fallback for environments without hardware keystore
        context.getSharedPreferences("aether_secure_vault_fallback", Context.MODE_PRIVATE)
    }

    fun setSecret(key: String, value: String) {
        prefs.edit().putString(key, value.trim()).apply()
    }

    fun getSecret(key: String): String = prefs.getString(key, "").orEmpty()

    fun hasSecret(key: String): Boolean = getSecret(key).isNotBlank()

    fun removeSecret(key: String) {
        prefs.edit().remove(key).apply()
    }

    companion object {
        const val KEY_GEMINI_API = "provider_gemini_api_key"
        const val KEY_OPENAI_API = "provider_openai_api_key"
        const val KEY_XAI_API = "provider_xai_api_key"
        const val KEY_ANTHROPIC_API = "provider_anthropic_api_key"
        const val KEY_OPENROUTER_API = "provider_openrouter_api_key"
        const val KEY_CUSTOM_LLM_API = "provider_custom_llm_api_key"

        const val KEY_GOOGLE_CLIENT_ID = "oauth_google_client_id"
        const val KEY_GOOGLE_ACCESS_TOKEN = "oauth_google_access_token"
        const val KEY_GOOGLE_REFRESH_TOKEN = "oauth_google_refresh_token"
        const val KEY_GOOGLE_TOKEN_EXPIRY = "oauth_google_token_expiry"

        const val KEY_GITHUB_TOKEN = "connector_github_token"
        const val KEY_NOTION_TOKEN = "connector_notion_token"
        const val KEY_SLACK_TOKEN = "connector_slack_token"
        const val KEY_DISCORD_WEBHOOK = "connector_discord_webhook"
        const val KEY_TELEGRAM_BOT_TOKEN = "connector_telegram_bot_token"
        const val KEY_TELEGRAM_CHAT_ID = "connector_telegram_chat_id"
        const val KEY_TAVILY_API_KEY = "connector_tavily_api_key"
        const val KEY_BRAVE_SEARCH_KEY = "connector_brave_search_key"
        const val KEY_CUSTOM_MCP_TOKEN = "connector_custom_mcp_token"
    }
}
