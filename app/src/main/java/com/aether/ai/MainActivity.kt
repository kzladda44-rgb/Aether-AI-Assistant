package com.aether.ai

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.core.security.SecureVault
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.screens.BrowserScreen
import com.aether.ai.ui.screens.ChatScreen
import com.aether.ai.ui.screens.HubScreen
import com.aether.ai.ui.screens.JarvisLiveOverlay
import com.aether.ai.ui.screens.SettingsScreen
import com.aether.ai.ui.theme.AetherTheme
import com.aether.ai.ui.theme.CosmicColors

private data class DockTab(val label: String, val icon: ImageVector)

class MainActivity : ComponentActivity() {

    private val viewModel: AetherViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        requestInitialPermissions()
        handleIncomingIntent(intent)

        setContent {
            AetherTheme {
                val selectedTab by viewModel.selectedTab.collectAsState()
                val toastMessage by viewModel.toastMessage.collectAsState()
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(toastMessage) {
                    if (!toastMessage.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(toastMessage!!)
                        viewModel.clearToast()
                    }
                }

                val tabs = remember {
                    listOf(
                        DockTab("J.A.R.V.I.S.", Icons.Rounded.Adjust),
                        DockTab("BROWSER", Icons.Rounded.Language),
                        DockTab("SYSTEMS", Icons.Rounded.AutoAwesomeMosaic),
                        DockTab("CORE", Icons.Rounded.Tune)
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        containerColor = CosmicColors.Obsidian,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(CosmicColors.Obsidian)
                                    .navigationBarsPadding()
                            ) {
                                HorizontalDivider(color = CosmicColors.GlassBorder, thickness = 0.75.dp)
                                Row(
                                    horizontalArrangement = Arrangement.SpaceAround,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                                ) {
                                    tabs.forEachIndexed { idx, tab ->
                                        val selected = selectedTab == idx
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) { viewModel.selectTab(idx) }
                                                .padding(vertical = 4.dp)
                                        ) {
                                            Icon(
                                                imageVector = tab.icon,
                                                contentDescription = tab.label,
                                                tint = if (selected) CosmicColors.ArcCyan else CosmicColors.TextMuted,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = tab.label,
                                                color = if (selected) CosmicColors.ArcCyan else CosmicColors.TextMuted,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                letterSpacing = 0.7.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = innerPadding.calculateBottomPadding())
                                .imePadding()
                        ) {
                            when (selectedTab) {
                                0 -> ChatScreen(
                                    viewModel = viewModel,
                                    onRequestMicPermission = {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                    }
                                )
                                1 -> BrowserScreen(viewModel)
                                2 -> HubScreen(viewModel)
                                else -> SettingsScreen(
                                    viewModel = viewModel,
                                    onRequestMicPermission = {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                    },
                                    onRequestPhonePermissions = {
                                        permissionLauncher.launch(
                                            arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // Full-screen Jarvis Real-Time Live Voice HUD overlay
                    JarvisLiveOverlay(viewModel = viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        intent.data?.let { uri ->
            if (uri.scheme == "aetherai" && uri.host == "oauth") {
                viewModel.handleOAuthCallback(uri)
                return
            }
        }

        when (intent.getStringExtra("open_tab")) {
            "browser" -> viewModel.selectTab(1)
            "memory", "tasks", "hub", "systems" -> viewModel.selectTab(2)
            "studio", "settings", "core" -> viewModel.selectTab(3)
        }
        intent.getStringExtra("open_thread_id")?.let { tid ->
            viewModel.selectTab(0)
            viewModel.selectThread(tid)
        }

        val voicePrompt = intent.getStringExtra("voice_prompt")
        val autoListen = intent.getBooleanExtra("auto_listen", false)
        val isAssist = intent.action == Intent.ACTION_ASSIST

        if (!voicePrompt.isNullOrBlank()) {
            viewModel.selectTab(0)
            viewModel.sendMessage(voicePrompt, speakReply = true)
        } else if (autoListen || isAssist) {
            viewModel.selectTab(0)
            val hasGeminiKey = viewModel.container.vault.hasSecret(SecureVault.KEY_GEMINI_API)
            if (hasGeminiKey) {
                viewModel.startJarvisLiveCall()
            } else {
                viewModel.startVoiceInput()
            }
        }
    }

    private fun requestInitialPermissions() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())
    }
}
