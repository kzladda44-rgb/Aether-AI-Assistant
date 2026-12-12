package com.aether.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Webhook
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.core.security.SecureVault
import com.aether.ai.data.db.ConnectorConfigEntity
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.refinedCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectorsScreen(viewModel: AetherViewModel) {
    val context = LocalContext.current
    val connectors by viewModel.connectors.collectAsState()
    var editingConnector by remember { mutableStateOf<ConnectorConfigEntity?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Text("Connected Apps", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Text("Encrypted directly on your device", color = CosmicColors.TextSecondary, fontSize = 12.5.sp)

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 18.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(connectors, key = { it.id }) { conn ->
                val (icon, tint) = connectorVisual(conn.id)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .refinedCard(cornerRadius = 16.dp)
                        .clickable(enabled = conn.id != "weather") { editingConnector = conn }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(tint.copy(alpha = 0.14f))
                    ) {
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(conn.displayName, color = CosmicColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.5.sp)
                        Text(conn.subtitle, color = CosmicColors.TextSecondary, fontSize = 12.sp)
                    }

                    if (conn.enabled) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(CosmicColors.AccentMint)
                        )
                        Spacer(Modifier.width(8.dp))
                    }

                    if (conn.id != "weather") {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = CosmicColors.TextMuted, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }

    editingConnector?.let { conn ->
        ConnectorConfigSheet(
            connector = conn,
            viewModel = viewModel,
            onDismiss = { editingConnector = null },
            onLaunchGoogleOAuth = { clientId -> viewModel.launchGoogleOAuth(context, clientId) }
        )
    }
}

private fun connectorVisual(id: String): Pair<ImageVector, Color> = when (id) {
    "gmail" -> Icons.Rounded.Email to Color(0xFFEA4335)
    "google_drive" -> Icons.Rounded.Folder to Color(0xFF34A853)
    "google_sheets" -> Icons.Rounded.TableChart to Color(0xFF0F9D58)
    "google_docs" -> Icons.Rounded.Description to Color(0xFF4285F4)
    "google_calendar" -> Icons.Rounded.CalendarMonth to Color(0xFF60A5FA)
    "github" -> Icons.Rounded.Code to Color(0xFFE5E7EB)
    "notion" -> Icons.Rounded.Description to Color(0xFFD4D4D8)
    "slack" -> Icons.Rounded.Forum to Color(0xFFE879F9)
    "discord" -> Icons.Rounded.Forum to Color(0xFF818CF8)
    "telegram" -> Icons.AutoMirrored.Rounded.Send to Color(0xFF38BDF8)
    "web_search" -> Icons.Rounded.Public to Color(0xFFA78BFA)
    "weather" -> Icons.Rounded.WbSunny to Color(0xFFFBBF24)
    "custom_mcp" -> Icons.Rounded.Hub to Color(0xFF2DD4BF)
    "custom_webhook" -> Icons.Rounded.Webhook to Color(0xFFFB7185)
    else -> Icons.Rounded.Cloud to CosmicColors.TextSecondary
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectorConfigSheet(
    connector: ConnectorConfigEntity,
    viewModel: AetherViewModel,
    onDismiss: () -> Unit,
    onLaunchGoogleOAuth: (String) -> Unit
) {
    val isGoogleSuite = connector.id in setOf("gmail", "google_drive", "google_sheets", "google_docs", "google_calendar")
    var primaryInput by remember { mutableStateOf("") }
    var secondaryInput by remember { mutableStateOf(connector.endpointUrl) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.DeepSpace
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                if (isGoogleSuite) "Connect Google Workspace" else "Connect ${connector.displayName}",
                color = CosmicColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp
            )

            when {
                isGoogleSuite -> {
                    Text(
                        "One sign-in unlocks Gmail, Drive, Sheets, Docs & Calendar. Use OAuth2 PKCE (redirect URI: aetherai://oauth/google) or paste an OAuth Access Token.",
                        color = CosmicColors.TextSecondary,
                        fontSize = 12.5.sp
                    )
                    OutlinedTextField(
                        value = secondaryInput,
                        onValueChange = { secondaryInput = it },
                        label = { Text("Google OAuth Client ID") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { onLaunchGoogleOAuth(secondaryInput) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) { Text("Sign in with Google", color = CosmicColors.TextPrimary) }
                    OutlinedTextField(
                        value = primaryInput,
                        onValueChange = { primaryInput = it },
                        label = { Text("Or paste OAuth Access Token") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                connector.id == "telegram" -> {
                    OutlinedTextField(
                        value = primaryInput,
                        onValueChange = { primaryInput = it },
                        label = { Text("Bot Token (@BotFather)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = secondaryInput,
                        onValueChange = { secondaryInput = it },
                        label = { Text("Chat ID") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                connector.id == "custom_mcp" -> {
                    Text("Connect any Model Context Protocol (MCP) JSON-RPC HTTP server.", color = CosmicColors.TextSecondary, fontSize = 12.5.sp)
                    OutlinedTextField(
                        value = secondaryInput,
                        onValueChange = { secondaryInput = it },
                        label = { Text("MCP Endpoint URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = primaryInput,
                        onValueChange = { primaryInput = it },
                        label = { Text("Optional Bearer Token") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                connector.id == "custom_webhook" -> {
                    OutlinedTextField(
                        value = secondaryInput,
                        onValueChange = { secondaryInput = it },
                        label = { Text("Webhook / Zapier / n8n / Make URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                else -> {
                    val label = when (connector.id) {
                        "github" -> "GitHub Personal Access Token"
                        "notion" -> "Notion Integration Token"
                        "slack" -> "Slack Bot Token"
                        "discord" -> "Discord Webhook URL"
                        "web_search" -> "Optional Tavily API Key (DuckDuckGo works free)"
                        else -> "API Key / Token"
                    }
                    OutlinedTextField(
                        value = primaryInput,
                        onValueChange = { primaryInput = it },
                        label = { Text(label) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Button(
                onClick = {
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
                },
                colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.Pearl, contentColor = CosmicColors.Obsidian),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) { Text("Save Connection", fontWeight = FontWeight.SemiBold) }

            if (connector.enabled) {
                TextButton(
                    onClick = {
                        viewModel.disconnectConnector(connector.id)
                        onDismiss()
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) { Text("Disconnect", color = CosmicColors.AccentCoral) }
            }

            Spacer(Modifier.height(18.dp))
        }
    }
}
