package com.aether.ai.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.core.security.InAppApprovalMode
import com.aether.ai.data.prefs.AiProvider
import com.aether.ai.data.prefs.AvatarPreset
import com.aether.ai.data.prefs.ImageProvider
import com.aether.ai.data.prefs.PersonalityStyle
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.LivingAvatar
import com.aether.ai.ui.theme.cosmicGlassCard

@Composable
fun SettingsScreen(
    viewModel: AetherViewModel,
    onRequestMicPermission: () -> Unit
) {
    val context = LocalContext.current
    val profile by viewModel.profile.collectAsState()
    val emotion by viewModel.emotionState.collectAsState()
    val accConnected by viewModel.accessibilityConnected.collectAsState()
    val notifConnected by viewModel.notificationListenerConnected.collectAsState()
    val wakeRunning by viewModel.wakeServiceRunning.collectAsState()
    val lastHeard by viewModel.lastHeardText.collectAsState()

    var nameInput by remember(profile.assistantName) { mutableStateOf(profile.assistantName) }
    var userNameInput by remember(profile.userName) { mutableStateOf(profile.userName) }
    var instructionsInput by remember(profile.customInstructions) { mutableStateOf(profile.customInstructions) }
    var apiKeyInput by remember(profile.activeProvider) { mutableStateOf("") }
    var chatModelInput by remember(profile.chatModel) { mutableStateOf(profile.chatModel) }
    var visionModelInput by remember(profile.visionModel) { mutableStateOf(profile.visionModel) }
    var customBaseUrlInput by remember(profile.customBaseUrl) { mutableStateOf(profile.customBaseUrl) }
    var wakeWordsInput by remember(profile.customWakeWords) { mutableStateOf(profile.customWakeWords) }
    var avatarPromptInput by remember { mutableStateOf("") }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.setCustomAvatarFromUri(uri)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(CosmicColors.Obsidian)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text("Assistant Studio & Controls", color = CosmicColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)

        // ========== 1. AVATAR, NAME & PERSONALITY STUDIO ==========
        SectionCard("Identity, Avatar & Feelings") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LivingAvatar(
                    avatarUri = profile.avatarUri,
                    preset = profile.avatarPreset,
                    mood = emotion.mood,
                    assistantName = profile.assistantName,
                    size = 68.dp
                )
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    OutlinedButton(onClick = { avatarPicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Upload Avatar Photo", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { viewModel.generateAiAvatar(avatarPromptInput) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Generate AI Avatar", fontSize = 12.sp)
                    }
                }
            }

            OutlinedTextField(
                value = avatarPromptInput,
                onValueChange = { avatarPromptInput = it },
                label = { Text("Optional AI Avatar Style Prompt") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AvatarPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = profile.avatarUri.isBlank() && profile.avatarPreset == preset,
                        onClick = { viewModel.updateAvatarPreset(preset) },
                        label = { Text(preset.displayName, fontSize = 11.sp) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Assistant Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = userNameInput,
                    onValueChange = { userNameInput = it },
                    label = { Text("Your Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text("Personality Mode (Muse / Grok / Dot / Pro)", color = CosmicColors.TextSecondary, fontSize = 12.sp)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PersonalityStyle.entries.forEach { style ->
                    FilterChip(
                        selected = profile.personalityStyle == style,
                        onClick = { viewModel.updatePersonality(style) },
                        label = { Text(style.displayName, fontSize = 11.sp) }
                    )
                }
            }

            OutlinedTextField(
                value = instructionsInput,
                onValueChange = { instructionsInput = it },
                label = { Text("Custom Directives (Obedience, Respect & Tone)") },
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    viewModel.updateProfile {
                        it.copy(
                            assistantName = nameInput.trim().ifBlank { "Aether" },
                            userName = userNameInput.trim().ifBlank { "Friend" },
                            customInstructions = instructionsInput.trim()
                        )
                    }
                    viewModel.showToast("Saved assistant identity!")
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Name & Persona") }
        }

        // ========== 2. PERMISSION & SAFETY POLICY (STRICT PHONE-CONTROL LOCK) ==========
        SectionCard("Permissions & Approval Policy") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .cosmicGlassCard(cornerRadius = 12.dp, borderColor = CosmicColors.SolarAmber)
                    .padding(10.dp)
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = CosmicColors.SolarAmber, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Phone Control Safety Lock: Controlling your phone ALWAYS requires your explicit approval — even when In-App Mode is set to No Approval or Few Approval.",
                    color = CosmicColors.SolarAmber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            InAppApprovalMode.entries.forEach { mode ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.updateApprovalMode(mode) }
                        .padding(vertical = 4.dp)
                ) {
                    RadioButton(
                        selected = profile.inAppApprovalMode == mode,
                        onClick = { viewModel.updateApprovalMode(mode) }
                    )
                    Column {
                        Text(mode.label, color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(mode.description, color = CosmicColors.TextSecondary, fontSize = 11.5.sp)
                    }
                }
            }
        }

        // ========== 3. AI BRAIN & MULTI-PROVIDER BYOK ==========
        SectionCard("AI Brain, Vision & Image Providers") {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AiProvider.entries.forEach { p ->
                    FilterChip(
                        selected = profile.activeProvider == p,
                        onClick = {
                            viewModel.updateProfile {
                                it.copy(
                                    activeProvider = p,
                                    chatModel = p.defaultChatModel,
                                    visionModel = p.defaultVisionModel
                                )
                            }
                        },
                        label = { Text(p.displayName, fontSize = 11.sp) }
                    )
                }
            }

            Text(
                "Current ${profile.activeProvider.displayName} Key: ${viewModel.getMaskedKeyHint(profile.activeProvider)}",
                color = CosmicColors.StarlightCyan,
                fontSize = 12.sp
            )

            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = { Text("Paste ${profile.activeProvider.displayName} API Key (Encrypted)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (profile.activeProvider == AiProvider.CUSTOM_OPENAI) {
                OutlinedTextField(
                    value = customBaseUrlInput,
                    onValueChange = { customBaseUrlInput = it },
                    label = { Text("Custom OpenAI-Compatible Base URL (Ollama / LM Studio)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = chatModelInput,
                    onValueChange = { chatModelInput = it },
                    label = { Text("Chat Model") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = visionModelInput,
                    onValueChange = { visionModelInput = it },
                    label = { Text("Vision Model") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Button(
                onClick = {
                    if (apiKeyInput.isNotBlank()) {
                        viewModel.saveProviderApiKey(profile.activeProvider, apiKeyInput)
                        apiKeyInput = ""
                    }
                    viewModel.updateProfile {
                        it.copy(
                            chatModel = chatModelInput.trim(),
                            visionModel = visionModelInput.trim(),
                            customBaseUrl = customBaseUrlInput.trim()
                        )
                    }
                    viewModel.showToast("Updated AI Brain configuration!")
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save AI Provider & Models") }

            Text("Image Generation Provider", color = CosmicColors.TextSecondary, fontSize = 12.sp)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ImageProvider.entries.forEach { ip ->
                    FilterChip(
                        selected = profile.imageProvider == ip,
                        onClick = { viewModel.updateImageProvider(ip) },
                        label = { Text(ip.displayName, fontSize = 11.sp) }
                    )
                }
            }
        }

        // ========== 4. WAKE WORD ("ANY WORD"), GESTURES & PHONE CONTROL ==========
        SectionCard("Wake Word, Any-Gesture & Phone Control") {
            ToggleRow(
                title = "Always-On Wake & Gesture Listener",
                subtitle = if (wakeRunning) "Active • Last heard: ${lastHeard.ifBlank { "Ready" }}" else "Start background voice + gesture wake service",
                checked = wakeRunning,
                onCheckedChange = { enabled ->
                    if (enabled) onRequestMicPermission()
                    viewModel.setWakeAndGestureServiceRunning(context, enabled)
                }
            )
            ToggleRow(
                title = "Wake on ANY Spoken Word",
                subtitle = "Respond immediately whenever you speak any word (turn off to use specific wake phrases below)",
                checked = profile.wakeOnAnyWord,
                onCheckedChange = { v -> viewModel.updateProfile { it.copy(wakeOnAnyWord = v) } }
            )
            if (!profile.wakeOnAnyWord) {
                OutlinedTextField(
                    value = wakeWordsInput,
                    onValueChange = {
                        wakeWordsInput = it
                        viewModel.updateProfile { p -> p.copy(customWakeWords = it) }
                    },
                    label = { Text("Custom Wake Words (comma-separated)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            ToggleRow(
                title = "Shake-to-Wake Gesture",
                subtitle = "Shake your phone anywhere to summon ${profile.assistantName}",
                checked = profile.gestureShakeEnabled,
                onCheckedChange = { v -> viewModel.updateProfile { it.copy(gestureShakeEnabled = v) } }
            )
            ToggleRow(
                title = "Hand-Wave Proximity Gesture",
                subtitle = "Double-wave hand over top sensor to wake ${profile.assistantName}",
                checked = profile.gestureProximityWaveEnabled,
                onCheckedChange = { v -> viewModel.updateProfile { it.copy(gestureProximityWaveEnabled = v) } }
            )
            ToggleRow(
                title = "Flip / Twist Gesture",
                subtitle = "Flip phone face-down and back up to wake",
                checked = profile.gestureFlipEnabled,
                onCheckedChange = { v -> viewModel.updateProfile { it.copy(gestureFlipEnabled = v) } }
            )

            val canOverlay = Settings.canDrawOverlays(context)
            ToggleRow(
                title = "Floating Cosmic Orb & Edge Swipe Overlay",
                subtitle = if (canOverlay) "Tap or swipe orb from any app + shows Phone Control approvals over other apps" else "Tap 'Grant Overlay Permission' below first",
                checked = profile.floatingOrbEnabled,
                onCheckedChange = { enable ->
                    if (enable && !Settings.canDrawOverlays(context)) {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        )
                    } else {
                        viewModel.setFloatingOrbRunning(context, enable)
                    }
                }
            )

            Spacer(Modifier.height(4.dp))
            Text("Android System Permissions for Phone Control:", color = CosmicColors.StarlightCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (accConnected) "✓ Accessibility ON" else "Enable Accessibility", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (canOverlay) "✓ Overlay ON" else "Grant Overlay", fontSize = 11.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (notifConnected) "✓ Notif Access ON" else "Notif Reader", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                            )
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Unrestricted BG", fontSize = 11.sp)
                }
            }
        }

        // ========== 5. VOICE & PROACTIVE SELF-MESSAGING ==========
        SectionCard("Voice & Proactive Companion Check-ins") {
            ToggleRow(
                title = "Speak Replies Aloud (Emotion-Modulated TTS)",
                subtitle = "Voice tone adapts softly to ${profile.assistantName}'s mood",
                checked = profile.voiceReplyEnabled,
                onCheckedChange = { v -> viewModel.updateProfile { it.copy(voiceReplyEnabled = v) } }
            )
            Text("Voice Pitch: ${String.format("%.2f", profile.ttsPitch)}", color = CosmicColors.TextSecondary, fontSize = 12.sp)
            Slider(
                value = profile.ttsPitch,
                onValueChange = { v -> viewModel.updateProfile { it.copy(ttsPitch = v) } },
                valueRange = 0.7f..1.4f
            )
            Text("Voice Speed: ${String.format("%.2f", profile.ttsSpeechRate)}", color = CosmicColors.TextSecondary, fontSize = 12.sp)
            Slider(
                value = profile.ttsSpeechRate,
                onValueChange = { v -> viewModel.updateProfile { it.copy(ttsSpeechRate = v) } },
                valueRange = 0.7f..1.4f
            )
            ToggleRow(
                title = "Proactive Self-Messaging (Muse / Dot Style)",
                subtitle = "Let ${profile.assistantName} check in and message you itself every ${profile.proactiveIntervalHours}h",
                checked = profile.proactiveCheckInEnabled,
                onCheckedChange = { v -> viewModel.updateProfile { it.copy(proactiveCheckInEnabled = v) } }
            )
            OutlinedButton(onClick = { viewModel.triggerProactiveCheckInNow() }, modifier = Modifier.fillMaxWidth()) {
                Text("Test Proactive Companion Check-in Now")
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .cosmicGlassCard(cornerRadius = 18.dp)
            .padding(14.dp)
    ) {
        Text(title, color = CosmicColors.StarlightCyan, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        content()
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = CosmicColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
            Text(subtitle, color = CosmicColors.TextSecondary, fontSize = 11.5.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
