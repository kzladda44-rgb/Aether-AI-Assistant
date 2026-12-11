package com.aether.ai.ui.screens

import android.net.Uri
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.refinedCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(viewModel: AetherViewModel) {
    val browserState by viewModel.browserState.collectAsState()
    val profile by viewModel.profile.collectAsState()
    var urlInput by remember { mutableStateOf(browserState.currentUrl) }
    var editingUrl by remember { mutableStateOf(false) }
    var showAiPageSheet by remember { mutableStateOf(false) }
    var attachedWebView by remember { mutableStateOf<android.webkit.WebView?>(null) }

    LaunchedEffect(browserState.currentUrl) {
        if (!editingUrl) urlInput = browserState.currentUrl
    }

    LaunchedEffect(Unit) {
        attachedWebView = viewModel.container.browserEngine.getOrCreateWebView()
    }

    val cleanHost = remember(browserState.currentUrl) {
        runCatching { Uri.parse(browserState.currentUrl).host?.removePrefix("www.") }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: browserState.currentUrl
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CosmicColors.Obsidian)
            .statusBarsPadding()
    ) {
        // Slim status strip ONLY when loading or AI is actively browsing
        AnimatedVisibility(visible = browserState.activeAiStatus.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CosmicColors.SurfaceCard)
                    .padding(horizontal = 16.dp, vertical = 7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(CosmicColors.AccentMint)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${profile.assistantName}: ${browserState.activeAiStatus}",
                    color = CosmicColors.TextPrimary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (browserState.isLoading) {
            LinearProgressIndicator(
                progress = { browserState.progress / 100f },
                color = CosmicColors.Pearl,
                trackColor = Color.Transparent,
                modifier = Modifier.fillMaxWidth().height(1.5.dp)
            )
        }

        // Full-bleed live WebView canvas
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
            }
        }

        // Arc / Safari style sleek single floating control dock
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(CosmicColors.SurfaceCard)
                .border(0.75.dp, CosmicColors.HairlineStrong, RoundedCornerShape(24.dp))
                .padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            IconButton(
                onClick = { viewModel.browserGoBack() },
                enabled = browserState.canGoBack,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = if (browserState.canGoBack) CosmicColors.TextPrimary else CosmicColors.TextMuted.copy(alpha = 0.35f),
                    modifier = Modifier.size(19.dp)
                )
            }

            IconButton(
                onClick = { viewModel.browserGoForward() },
                enabled = browserState.canGoForward,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Forward",
                    tint = if (browserState.canGoForward) CosmicColors.TextPrimary else CosmicColors.TextMuted.copy(alpha = 0.35f),
                    modifier = Modifier.size(19.dp)
                )
            }

            // Compact clean address pill
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CosmicColors.SurfaceElevated)
                    .clickable { editingUrl = true }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (editingUrl) {
                    BasicTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        singleLine = true,
                        textStyle = TextStyle(color = CosmicColors.TextPrimary, fontSize = 13.5.sp),
                        cursorBrush = SolidColor(CosmicColors.Pearl),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            editingUrl = false
                            viewModel.browserOpenUrl(urlInput)
                        }),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        text = cleanHost,
                        color = CosmicColors.TextPrimary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Seamless Mobile / Desktop toggle icon
            IconButton(
                onClick = {
                    val nextDesktop = !browserState.desktopMode
                    viewModel.browserToggleDesktop(nextDesktop)
                    viewModel.showToast(if (nextDesktop) "Switched to Desktop mode" else "Switched to Mobile mode")
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = if (browserState.desktopMode) Icons.Rounded.DesktopWindows else Icons.Rounded.Smartphone,
                    contentDescription = "Toggle Desktop or Mobile",
                    tint = if (browserState.desktopMode) CosmicColors.AccentIris else CosmicColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = { viewModel.browserReload() },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = "Reload",
                    tint = CosmicColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(Modifier.width(2.dp))

            // Pearl AI Vision Action button
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(CosmicColors.Pearl)
                    .clickable { showAiPageSheet = true }
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = "Ask AI about page",
                    tint = CosmicColors.Obsidian,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    if (showAiPageSheet) {
        var instruction by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { showAiPageSheet = false },
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    "Ask ${profile.assistantName} about this page",
                    color = CosmicColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp
                )
                Text(
                    "$cleanHost • ${if (browserState.desktopMode) "Desktop" else "Mobile"} view • Vision sight enabled",
                    color = CosmicColors.TextSecondary,
                    fontSize = 12.5.sp
                )
                OutlinedTextField(
                    value = instruction,
                    onValueChange = { instruction = it },
                    placeholder = { Text("Summarize this page, extract data, or click & fill...") },
                    minLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CosmicColors.Pearl,
                        unfocusedBorderColor = CosmicColors.GlassBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .refinedCard(cornerRadius = 12.dp)
                            .clickable {
                                showAiPageSheet = false
                                viewModel.askAiAboutCurrentBrowserPage("Summarize what you visually see on this page.")
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) { Text("Summarize", color = CosmicColors.TextSecondary, fontSize = 13.sp) }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .refinedCard(cornerRadius = 12.dp)
                            .clickable {
                                showAiPageSheet = false
                                viewModel.browserToggleDesktop(!browserState.desktopMode)
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (browserState.desktopMode) "Mobile View" else "Desktop View",
                            color = CosmicColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
                Button(
                    onClick = {
                        val prompt = instruction.ifBlank { "Inspect this page visually and summarize key details." }
                        showAiPageSheet = false
                        viewModel.askAiAboutCurrentBrowserPage(prompt)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.Pearl, contentColor = CosmicColors.Obsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("See & Act", fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}
