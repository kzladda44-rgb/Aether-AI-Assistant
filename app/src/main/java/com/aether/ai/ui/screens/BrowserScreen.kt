package com.aether.ai.ui.screens

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.cosmicGlassCard

@Composable
fun BrowserScreen(viewModel: AetherViewModel) {
    val browserState by viewModel.browserState.collectAsState()
    val profile by viewModel.profile.collectAsState()
    var urlInput by remember { mutableStateOf(browserState.currentUrl) }
    var aiPageInstruction by remember { mutableStateOf("") }
    var attachedWebView by remember { mutableStateOf<android.webkit.WebView?>(null) }

    LaunchedEffect(browserState.currentUrl) {
        urlInput = browserState.currentUrl
    }

    LaunchedEffect(Unit) {
        attachedWebView = viewModel.container.browserEngine.getOrCreateWebView()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CosmicColors.Obsidian)
    ) {
        // ---------- TOP BROWSER TOOLBAR (URL + DESKTOP/MOBILE MODE) ----------
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CosmicColors.DeepSpace)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = { viewModel.browserGoBack() }, enabled = browserState.canGoBack, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CosmicColors.TextPrimary)
                }
                IconButton(onClick = { viewModel.browserGoForward() }, enabled = browserState.canGoForward, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward", tint = CosmicColors.TextPrimary)
                }
                IconButton(onClick = { viewModel.browserReload() }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reload", tint = CosmicColors.TextPrimary)
                }

                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    singleLine = true,
                    placeholder = { Text("Search or enter URL...", color = CosmicColors.TextMuted, fontSize = 13.sp) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { viewModel.browserOpenUrl(urlInput) }),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CosmicColors.GlassSurface,
                        unfocusedContainerColor = CosmicColors.GlassSurface,
                        focusedBorderColor = CosmicColors.StarlightCyan,
                        unfocusedBorderColor = CosmicColors.GlassBorder,
                        focusedTextColor = CosmicColors.TextPrimary,
                        unfocusedTextColor = CosmicColors.TextPrimary
                    ),
                    modifier = Modifier.weight(1f).padding(start = 4.dp)
                )
            }

            Spacer(Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = !browserState.desktopMode,
                    onClick = { viewModel.browserToggleDesktop(false) },
                    label = { Text("Mobile View", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.PhoneAndroid, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = browserState.desktopMode,
                    onClick = { viewModel.browserToggleDesktop(true) },
                    label = { Text("Desktop View", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Computer, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (browserState.backgroundServiceActive) "● BG Active" else "● Vision Ready",
                    color = if (browserState.backgroundServiceActive) CosmicColors.AuroraMint else CosmicColors.StarlightCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (browserState.activeAiStatus.isNotBlank()) {
                Text(
                    "✦ ${profile.assistantName}: ${browserState.activeAiStatus}",
                    color = CosmicColors.AuroraMint,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        if (browserState.isLoading) {
            LinearProgressIndicator(
                progress = { browserState.progress / 100f },
                color = CosmicColors.StarlightCyan,
                trackColor = CosmicColors.GlassBorder,
                modifier = Modifier.fillMaxWidth().height(2.dp)
            )
        }

        // ---------- LIVE AUTONOMOUS WEBVIEW ----------
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val wv = attachedWebView
            if (wv != null) {
                AndroidView(
                    factory = {
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        wv
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Initializing autonomous visual browser...", color = CosmicColors.TextSecondary)
                }
            }
        }

        // ---------- QUICK "ASK AI TO SEE & WORK ON THIS PAGE" BAR ----------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .cosmicGlassCard(cornerRadius = 16.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            OutlinedTextField(
                value = aiPageInstruction,
                onValueChange = { aiPageInstruction = it },
                singleLine = true,
                placeholder = { Text("Tell ${profile.assistantName} what to see or do on this page...", fontSize = 12.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = CosmicColors.TextPrimary,
                    unfocusedTextColor = CosmicColors.TextPrimary
                ),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = {
                    val prompt = aiPageInstruction.ifBlank { "Summarize what you visually see on this page." }
                    aiPageInstruction = ""
                    viewModel.askAiAboutCurrentBrowserPage(prompt)
                },
                colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.NebulaViolet),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("See & Act", fontSize = 12.sp)
            }
        }
    }
}
