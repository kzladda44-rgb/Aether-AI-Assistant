package com.aether.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.core.security.SecureVault
import com.aether.ai.data.db.ConnectorConfigEntity
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.cosmicGlassCard

@Composable
fun ConnectorsScreen(viewModel: AetherViewModel) {
    val context = LocalContext.current
    val connectors by viewModel.connectors.collectAsState()
    var editingConnector by remember { mutableStateOf<ConnectorConfigEntity?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CosmicColors.Obsidian)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text("Apps & Integrations Hub", color = CosmicColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(
            "100% on-device encrypted connectors — Gmail, Drive, Sheets, Docs, Calendar, GitHub, Notion, Slack, Discord, Telegram, MCP & Webhooks.",
            color = CosmicColors.TextSecondary,
            fontSize = 12.sp
        )

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(connectors, key = { it.id }) { conn ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .cosmicGlassCard(
                            cornerRadius = 16.dp,
                            borderColor = if (conn.enabled) CosmicColors.AuroraMint.copy(alpha = 0.65f) else CosmicColors.GlassBorder
                        )
                        .padding(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(conn.displayName, color = CosmicColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(
                                if (conn.enabled) "● Connected" else "○ Not Connected",
                                color = if (conn.enabled) CosmicColors.AuroraMint else CosmicColors.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                        Text(conn.subtitle, color = CosmicColors.TextSecondary, fontSize = 12.sp)
                        if (conn.endpointUrl.isNotBlank()) {
                            Text(conn.endpointUrl, color = CosmicColors.StarlightCyan, fontSize = 11.sp)
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    if (conn.id != "weather") {
                        Button(
                            onClick = { editingConnector = conn },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (conn.enabled) CosmicColors.GlassElevated else CosmicColors.NebulaViolet
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (conn.enabled) "Edit" else "Connect", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    editingConnector?.let { conn ->
        ConnectorConfigDialog(
            connector = conn,
            viewModel = viewModel,
            onDismiss = { editingConnector = null },
            onLaunchGoogleOAuth = { clientId -> viewModel.launchGoogleOAuth(context, clientId) }
        )
    }
}

@Composable
private fun ConnectorConfigDialog(
    connector: ConnectorConfigEntity,
    viewModel: AetherViewModel,
    onDismiss: () -> Unit,
    onLaunchGoogleOAuth: (String) -> Unit
) {
    val isGoogleSuite = connector.id in setOf("gmail", "google_drive", "google_sheets", "google_docs", "google_calendar")
    var primaryInput by remember { mutableStateOf("") }
    var secondaryInput by remember { mutableStateOf(connector.endpointUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.DeepSpace,
        title = {
            Text(
                if (isGoogleSuite) "Connect Google Workspace" else "Connect ${connector.displayName}",
                color = CosmicColors.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    isGoogleSuite -> {
                        Text(
                            "One connection powers Gmail, Drive, Sheets, Docs & Calendar. Use OAuth2 PKCE with your Google Cloud OAuth Client ID (redirect URI: aetherai://oauth/google) OR paste an OAuth Access Token directly:",
                            color = CosmicColors.TextSecondary,
                            fontSize = 12.sp
                        )
                        OutlinedTextField(
                            value = secondaryInput,
                            onValueChange = { secondaryInput = it },
                            label = { Text("Google OAuth Client ID (for Sign-In)") },
                            singleLine = true
                        )
                        OutlinedButton(
                            onClick = { onLaunchGoogleOAuth(secondaryInput) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Sign in with Google (OAuth PKCE)")
                        }
                        OutlinedTextField(
                            value = primaryInput,
                            onValueChange = { primaryInput = it },
                            label = { Text("Or paste OAuth Access Token directly") },
                            singleLine = true
                        )
                    }

                    connector.id == "telegram" -> {
                        OutlinedTextField(
                            value = primaryInput,
                            onValueChange = { primaryInput = it },
                            label = { Text("Telegram Bot Token (from @BotFather)") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = secondaryInput,
                            onValueChange = { secondaryInput = it },
                            label = { Text("Default Chat ID") },
                            singleLine = true
                        )
                    }

                    connector.id == "custom_mcp" -> {
                        Text(
                            "Connect any Model Context Protocol (MCP) JSON-RPC server so your assistant gains unlimited custom tools.",
                            color = CosmicColors.TextSecondary,
                            fontSize = 12.sp
                        )
                        OutlinedTextField(
                            value = secondaryInput,
                            onValueChange = { secondaryInput = it },
                            label = { Text("MCP HTTP Endpoint URL") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = primaryInput,
                            onValueChange = { primaryInput = it },
                            label = { Text("Optional Bearer Token") },
                            singleLine = true
                        )
                    }

                    connector.id == "custom_webhook" -> {
                        OutlinedTextField(
                            value = secondaryInput,
                            onValueChange = { secondaryInput = it },
                            label = { Text("Webhook / Zapier / n8n / Make URL") },
                            singleLine = true
                        )
                    }

                    else -> {
                        val label = when (connector.id) {
                            "github" -> "GitHub Personal Access Token (ghp_...)"
                            "notion" -> "Notion Internal Integration Token"
                            "slack" -> "Slack Bot Token (xoxb-...)"
                            "discord" -> "Discord Webhook URL"
                            "web_search" -> "Optional Tavily API Key (DuckDuckGo already works free!)"
                            else -> "API Key / Token"
                        }
                        OutlinedTextField(
                            value = primaryInput,
                            onValueChange = { primaryInput = it },
                            label = { Text(label) },
                            singleLine = true
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                when {
                    isGoogleSuite -> viewModel.saveGoogleWorkspaceTokens(primaryInput, secondaryInput)
                    connector.id == "github" -> viewModel.saveConnectorSecret("github", SecureVault.KEY_GITHUB_TOKEN, primaryInput)
                    connector.id == "notion" -> viewModel.saveConnectorSecret("notion", SecureVault.KEY_NOTION_TOKEN, primaryInput)
                    connector.id == "slack" -> viewModel.saveConnectorSecret("slack", SecureVault.KEY_SLACK_TOKEN, primaryInput)
                    connector.id == "discord" -> viewModel.saveConnectorSecret("discord", SecureVault.KEY_DISCORD_WEBHOOK, primaryInput)
                    connector.id == "telegram" -> {
                        viewModel.container.vault.setSecret(SecureVault.KEY_TELEGRAM_CHAT_ID, secondaryInput)
                        viewModel.saveConnectorSecret("telegram", SecureVault.KEY_TELEGRAM_BOT_TOKEN, primaryInput)
                    }
                    connector.id == "web_search" -> viewModel.saveConnectorSecret("web_search", SecureVault.KEY_TAVILY_API_KEY, primaryInput)
                    connector.id == "custom_mcp" -> viewModel.saveConnectorSecret("custom_mcp", SecureVault.KEY_CUSTOM_MCP_TOKEN, primaryInput, secondaryInput)
                    connector.id == "custom_webhook" -> viewModel.saveConnectorSecret("custom_webhook", "", "", secondaryInput)
                }
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (connector.enabled) {
                    TextButton(onClick = {
                        viewModel.disconnectConnector(connector.id)
                        onDismiss()
                    }) { Text("Disconnect", color = CosmicColors.AlertCoral) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
