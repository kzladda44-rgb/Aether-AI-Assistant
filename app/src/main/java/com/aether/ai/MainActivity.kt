package com.aether.ai

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.screens.BrowserScreen
import com.aether.ai.ui.screens.ChatScreen
import com.aether.ai.ui.screens.ConnectorsScreen
import com.aether.ai.ui.screens.MemoryScreen
import com.aether.ai.ui.screens.SettingsScreen
import com.aether.ai.ui.screens.TasksScreen
import com.aether.ai.ui.theme.AetherTheme
import com.aether.ai.ui.theme.CosmicColors

private data class NavTab(val label: String, val icon: ImageVector)

class MainActivity : ComponentActivity() {

    private val viewModel: AetherViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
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
                        NavTab("Chat", Icons.Default.ChatBubble),
                        NavTab("Browser", Icons.Default.Language),
                        NavTab("Memory", Icons.Default.Psychology),
                        NavTab("Tasks", Icons.Default.Schedule),
                        NavTab("Apps", Icons.Default.Apps),
                        NavTab("Studio", Icons.Default.Tune)
                    )
                }

                Scaffold(
                    containerColor = CosmicColors.Obsidian,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar(
                            containerColor = CosmicColors.DeepSpace,
                            contentColor = CosmicColors.TextPrimary
                        ) {
                            tabs.forEachIndexed { idx, tab ->
                                NavigationBarItem(
                                    selected = selectedTab == idx,
                                    onClick = { viewModel.selectTab(idx) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, fontSize = 10.sp) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = CosmicColors.StarlightCyan,
                                        selectedTextColor = CosmicColors.StarlightCyan,
                                        indicatorColor = CosmicColors.NebulaViolet.copy(alpha = 0.28f),
                                        unselectedIconColor = CosmicColors.TextMuted,
                                        unselectedTextColor = CosmicColors.TextMuted
                                    )
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        when (selectedTab) {
                            0 -> ChatScreen(viewModel)
                            1 -> BrowserScreen(viewModel)
                            2 -> MemoryScreen(viewModel)
                            3 -> TasksScreen(viewModel)
                            4 -> ConnectorsScreen(viewModel)
                            else -> SettingsScreen(
                                viewModel = viewModel,
                                onRequestMicPermission = {
                                    permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                }
                            )
                        }
                    }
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

        // Handle OAuth2 PKCE redirect (aetherai://oauth/google)
        intent.data?.let { uri ->
            if (uri.scheme == "aetherai" && uri.host == "oauth") {
                viewModel.handleOAuthCallback(uri)
                return
            }
        }

        // Open specific tab or thread from notification
        when (intent.getStringExtra("open_tab")) {
            "browser" -> viewModel.selectTab(1)
            "memory" -> viewModel.selectTab(2)
            "tasks" -> viewModel.selectTab(3)
        }
        intent.getStringExtra("open_thread_id")?.let { tid ->
            viewModel.selectTab(0)
            viewModel.selectThread(tid)
        }

        // Handle Wake Word / Any-Gesture / Floating Orb / Quick Tile / Assist triggers
        val voicePrompt = intent.getStringExtra("voice_prompt")
        val autoListen = intent.getBooleanExtra("auto_listen", false)
        val isAssist = intent.action == Intent.ACTION_ASSIST

        if (!voicePrompt.isNullOrBlank()) {
            viewModel.selectTab(0)
            viewModel.sendMessage(voicePrompt, speakReply = true)
        } else if (autoListen || isAssist) {
            viewModel.selectTab(0)
            viewModel.startVoiceInput()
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
