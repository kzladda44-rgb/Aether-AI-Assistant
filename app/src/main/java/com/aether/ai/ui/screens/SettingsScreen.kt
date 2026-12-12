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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.core.security.InAppApprovalMode
import com.aether.ai.data.prefs.AiProvider
import com.aether.ai.data.prefs.AvatarPreset
import com.aether.ai.data.prefs.ImageProvider
import com.aether.ai.data.prefs.NeuralVoice
import com.aether.ai.data.prefs.PersonalityStyle
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.LivingAvatar
import com.aether.ai.ui.theme.refinedCard

private enum class SettingsSheet {
    NONE, IDENTITY, AI_BRAIN, PERMISSIONS, TRIGGERS, VOICE_PROACTIVE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: AetherViewModel,
    onRequestMicPermission: () -> Unit
) {
    val context = LocalContext.current
    val profile by viewModel.profile.collectAsState()
    val emotion by viewModel.emotionState.collectAsState()
    val discovered by viewModel.discoveredModels.collectAsState()
    val isFetchingModels by viewModel.isFetchingModels.collectAsState()
    val accConnected by viewModel.accessibilityConnected.collectAsState()
    val notifConnected by viewModel.notificationListenerConnected.collectAsState()
    val wakeRunning by viewModel.wakeServiceRunning.collectAsState()
    val lastHeard by viewModel.lastHeardText.collectAsState()

    var activeSheet by remember { mutableStateOf(SettingsSheet.NONE) }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.setCustomAvatarFromUri(uri)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(CosmicColors.Obsidian)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text("Studio", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 24.sp)

        // ---------- HERO IDENTITY CARD ----------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .refinedCard(cornerRadius = 20.dp)
                .clickable { activeSheet = SettingsSheet.IDENTITY }
                .padding(16.dp)
        ) {
            LivingAvatar(profile.avatarUri, profile.avatarPreset, emotion.mood, profile.assistantName, size = 62.dp)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(profile.assistantName, color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Text("${profile.personalityStyle.displayName} • ${emotion.mood.displayName}", color = CosmicColors.TextSecondary, fontSize = 12.5.sp)
                Spacer(Modifier.height(4.dp))
                Text("Customize avatar, name & persona", color = CosmicColors.AccentIris, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = CosmicColors.TextMuted)
        }

        // ---------- CLEAN GROUPED SETTINGS LIST ----------
        Column(modifier = Modifier.fillMaxWidth().refinedCard(cornerRadius = 20.dp)) {
            SettingsMenuRow(
                icon = Icons.Rounded.Memory,
                iconTint = CosmicColors.AccentIris,
                title = "AI Brain, Live Models & Thinking",
                subtitle = "${profile.activeProvider.displayName} • ${profile.chatModel} (${profile.thinkingLevel.label})",
                onClick = { activeSheet = SettingsSheet.AI_BRAIN }
            )
            HorizontalDivider(color = CosmicColors.GlassBorder, modifier = Modifier.padding(start = 58.dp))

            SettingsMenuRow(
                icon = Icons.Rounded.RecordVoiceOver,
                iconTint = CosmicColors.AccentSky,
                title = "Live Voice & Neural Speech",
                subtitle = "${profile.neuralVoiceName} • ${profile.liveVoiceModel}",
                onClick = { activeSheet = SettingsSheet.VOICE_PROACTIVE }
            )
            HorizontalDivider(color = CosmicColors.GlassBorder, modifier = Modifier.padding(start = 58.dp))

            SettingsMenuRow(
                icon = Icons.Rounded.Shield,
                iconTint = CosmicColors.AccentAmber,
                title = "Permissions & Safety",
                subtitle = "In-app: ${profile.inAppApprovalMode.label} • Phone control always gated",
                onClick = { activeSheet = SettingsSheet.PERMISSIONS }
            )
            HorizontalDivider(color = CosmicColors.GlassBorder, modifier = Modifier.padding(start = 58.dp))

            SettingsMenuRow(
                icon = Icons.Rounded.TouchApp,
                iconTint = CosmicColors.AccentMint,
                title = "Phone Control, Wake & Gestures",
                subtitle = "${if (wakeRunning) "Wake active" else "Wake off"} • ${if (accConnected) "Phone control ready" else "Setup accessibility"}",
                onClick = { activeSheet = SettingsSheet.TRIGGERS }
            )
            HorizontalDivider(color = CosmicColors.GlassBorder, modifier = Modifier.padding(start = 58.dp))

            SettingsMenuRow(
                icon = Icons.Rounded.Face,
                iconTint = CosmicColors.Pearl,
                title = "Identity, Avatar & Rules",
                subtitle = "Calls you ${profile.userName}",
                onClick = { activeSheet = SettingsSheet.IDENTITY }
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatusChipPill("Accessibility", accConnected, Modifier.weight(1f)) {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            StatusChipPill("Overlay Orb", Settings.canDrawOverlays(context), Modifier.weight(1f)) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    // ==================== 1. IDENTITY SHEET ====================
    if (activeSheet == SettingsSheet.IDENTITY) {
        var nameInput by remember(profile.assistantName) { mutableStateOf(profile.assistantName) }
        var userNameInput by remember(profile.userName) { mutableStateOf(profile.userName) }
        var instructionsInput by remember(profile.customInstructions) { mutableStateOf(profile.customInstructions) }
        var avatarPrompt by remember { mutableStateOf("") }

        ModalBottomSheet(
            onDismissRequest = { activeSheet = SettingsSheet.NONE },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text("Identity & Avatar", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LivingAvatar(profile.avatarUri, profile.avatarPreset, emotion.mood, profile.assistantName, size = 60.dp)
                    OutlinedButton(onClick = { avatarPicker.launch("image/*") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Photo", fontSize = 13.sp, color = CosmicColors.TextPrimary)
                    }
                    OutlinedButton(onClick = { viewModel.generateAiAvatar(avatarPrompt) }, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI Avatar", fontSize = 13.sp, color = CosmicColors.TextPrimary)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    AvatarPreset.entries.forEach { preset ->
                        MinimalPill(preset.displayName, profile.avatarUri.isBlank() && profile.avatarPreset == preset) { viewModel.updateAvatarPreset(preset) }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Assistant Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = userNameInput,
                        onValueChange = { userNameInput = it },
                        label = { Text("Your Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Personality Style", color = CosmicColors.TextSecondary, fontSize = 12.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    PersonalityStyle.entries.forEach { style ->
                        MinimalPill(style.displayName, profile.personalityStyle == style) { viewModel.updatePersonality(style) }
                    }
                }

                OutlinedTextField(
                    value = instructionsInput,
                    onValueChange = { instructionsInput = it },
                    label = { Text("Standing Rules & Tone") },
                    minLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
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
                        viewModel.showToast("Saved identity")
                        activeSheet = SettingsSheet.NONE
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.Pearl, contentColor = CosmicColors.Obsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Save Changes", fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    // ==================== 2. AI BRAIN + LIVE MODEL DISCOVERY + THINKING LEVEL ====================
    if (activeSheet == SettingsSheet.AI_BRAIN) {
        var apiKeyInput by remember(profile.activeProvider) { mutableStateOf("") }
        var customBaseUrlInput by remember(profile.customBaseUrl) { mutableStateOf(profile.customBaseUrl) }
        var modelSearch by remember { mutableStateOf("") }

        val chatList = remember(discovered, modelSearch) {
            val raw = discovered?.chatModels.orEmpty()
            if (modelSearch.isBlank()) raw else raw.filter {
                it.id.contains(modelSearch, ignoreCase = true) || it.displayName.contains(modelSearch, ignoreCase = true)
            }
        }
        val liveList = discovered?.liveVoiceModels.orEmpty()
        val ttsList = discovered?.ttsModels.orEmpty()
        val imgList = discovered?.imageModels.orEmpty()
        val thinkingLevels = remember(profile.chatModel, profile.activeProvider, discovered) {
            viewModel.getSupportedThinkingLevelsForCurrentModel()
        }

        ModalBottomSheet(
            onDismissRequest = { activeSheet = SettingsSheet.NONE },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text("AI Brain & Live Models", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    AiProvider.entries.forEach { p ->
                        MinimalPill(p.displayName, profile.activeProvider == p) {
                            viewModel.saveKeyAndFetchModels(p, "", customBaseUrlInput)
                        }
                    }
                }

                Text("Key status: ${viewModel.getMaskedKeyHint(profile.activeProvider)}", color = CosmicColors.TextSecondary, fontSize = 12.5.sp)

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text("Paste ${profile.activeProvider.displayName} API Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                    modifier = Modifier.fillMaxWidth()
                )

                if (profile.activeProvider == AiProvider.CUSTOM_OPENAI) {
                    OutlinedTextField(
                        value = customBaseUrlInput,
                        onValueChange = { customBaseUrlInput = it },
                        label = { Text("Base URL (Ollama / LM Studio / Compatible)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Button(
                    onClick = {
                        viewModel.saveKeyAndFetchModels(profile.activeProvider, apiKeyInput, customBaseUrlInput)
                        apiKeyInput = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.Pearl, contentColor = CosmicColors.Obsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    if (isFetchingModels) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = CosmicColors.Obsidian)
                        Spacer(Modifier.width(8.dp))
                        Text("Fetching Live Models...", fontWeight = FontWeight.SemiBold)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save Key & Fetch All Models", fontWeight = FontWeight.SemiBold)
                    }
                }

                // Thinking Level Picker
                HorizontalDivider(color = CosmicColors.GlassBorder)
                Text("Thinking Level (${profile.chatModel})", color = CosmicColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    thinkingLevels.forEach { lvl ->
                        MinimalPill(lvl.label, profile.thinkingLevel == lvl) { viewModel.selectThinkingLevel(lvl) }
                    }
                }

                // Live Discovered Chat Models Picker
                HorizontalDivider(color = CosmicColors.GlassBorder)
                Text(
                    text = if (chatList.isNotEmpty()) "Available Chat Models (${chatList.size} fetched live)" else "Chat Model: ${profile.chatModel}",
                    color = CosmicColors.TextPrimary,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp
                )

                if (chatList.isNotEmpty()) {
                    OutlinedTextField(
                        value = modelSearch,
                        onValueChange = { modelSearch = it },
                        placeholder = { Text("Search fetched models...") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        chatList.take(25).forEach { m ->
                            val selected = m.id == profile.chatModel
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .refinedCard(
                                        cornerRadius = 12.dp,
                                        borderColor = if (selected) CosmicColors.Pearl.copy(alpha = 0.6f) else CosmicColors.GlassBorder
                                    )
                                    .clickable { viewModel.selectChatModel(m.id) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.displayName, color = CosmicColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        m.id + if (m.supportsThinking) " • Thinking" else "",
                                        color = CosmicColors.TextMuted,
                                        fontSize = 11.5.sp
                                    )
                                }
                                if (selected) {
                                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(CosmicColors.AccentMint))
                                }
                            }
                        }
                    }
                }

                // Discovered Live Voice Models (Gemini Live)
                if (liveList.isNotEmpty()) {
                    HorizontalDivider(color = CosmicColors.GlassBorder)
                    Text("Live Voice Models (${liveList.size} live)", color = CosmicColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        liveList.forEach { m ->
                            MinimalPill(m.id, profile.liveVoiceModel == m.id) {
                                viewModel.updateProfile { it.copy(liveVoiceModel = m.id) }
                                viewModel.showToast("Live Voice model: ${m.id}")
                            }
                        }
                    }
                }

                // Discovered Neural TTS Models
                if (ttsList.isNotEmpty()) {
                    Text("Neural TTS Models", color = CosmicColors.TextSecondary, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        ttsList.forEach { m ->
                            MinimalPill(m.id, profile.ttsModel == m.id) {
                                viewModel.updateProfile { it.copy(ttsModel = m.id) }
                                viewModel.showToast("TTS model: ${m.id}")
                            }
                        }
                    }
                }

                // Image Provider & Discovered Image Models
                HorizontalDivider(color = CosmicColors.GlassBorder)
                Text("Image Generator", color = CosmicColors.TextSecondary, fontSize = 12.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    ImageProvider.entries.forEach { ip ->
                        MinimalPill(ip.displayName, profile.imageProvider == ip) { viewModel.updateImageProvider(ip) }
                    }
                }
                if (imgList.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        imgList.forEach { m ->
                            MinimalPill(m.id, profile.imageModel == m.id) {
                                viewModel.updateProfile { it.copy(imageModel = m.id) }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))
            }
        }
    }

    // ==================== 3. PERMISSIONS & SAFETY ====================
    if (activeSheet == SettingsSheet.PERMISSIONS) {
        ModalBottomSheet(onDismissRequest = { activeSheet = SettingsSheet.NONE }, containerColor = CosmicColors.DeepSpace) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Permissions & Safety", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().refinedCard(cornerRadius = 14.dp, borderColor = CosmicColors.AccentAmber.copy(alpha = 0.45f)).padding(12.dp)
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = CosmicColors.AccentAmber, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Phone control ALWAYS requires your explicit approval — No Approval and Few Approval apply strictly to in-app work.",
                        color = CosmicColors.TextPrimary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                }

                InAppApprovalMode.entries.forEach { mode ->
                    val selected = profile.inAppApprovalMode == mode
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .refinedCard(cornerRadius = 14.dp, borderColor = if (selected) CosmicColors.Pearl.copy(alpha = 0.55f) else CosmicColors.GlassBorder)
                            .clickable { viewModel.updateApprovalMode(mode) }
                            .padding(12.dp)
                    ) {
                        RadioButton(selected = selected, onClick = { viewModel.updateApprovalMode(mode) })
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text(mode.label, color = CosmicColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.5.sp)
                            Text(mode.description, color = CosmicColors.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    // ==================== 4. TRIGGERS & PHONE CONTROL ====================
    if (activeSheet == SettingsSheet.TRIGGERS) {
        var wakeWordsInput by remember(profile.customWakeWords) { mutableStateOf(profile.customWakeWords) }
        val canOverlay = Settings.canDrawOverlays(context)

        ModalBottomSheet(
            onDismissRequest = { activeSheet = SettingsSheet.NONE },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text("Phone Control, Wake & Gestures", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)

                CleanToggleRow(
                    title = "Always-On Wake & Gesture Service",
                    subtitle = if (wakeRunning) "Listening • ${lastHeard.ifBlank { "Ready" }}" else "Start background wake & gesture listener",
                    checked = wakeRunning
                ) { enabled ->
                    if (enabled) onRequestMicPermission()
                    viewModel.setWakeAndGestureServiceRunning(context, enabled)
                }

                CleanToggleRow("Wake on Any Spoken Word", "Respond immediately to any spoken word", profile.wakeOnAnyWord) { v ->
                    viewModel.updateProfile { it.copy(wakeOnAnyWord = v) }
                }

                if (!profile.wakeOnAnyWord) {
                    OutlinedTextField(
                        value = wakeWordsInput,
                        onValueChange = { wakeWordsInput = it; viewModel.updateProfile { p -> p.copy(customWakeWords = it) } },
                        label = { Text("Custom Wake Phrases") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.Pearl, unfocusedBorderColor = CosmicColors.GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                CleanToggleRow("Shake-to-Wake", "Shake phone anywhere to summon ${profile.assistantName}", profile.gestureShakeEnabled) { v ->
                    viewModel.updateProfile { it.copy(gestureShakeEnabled = v) }
                }
                CleanToggleRow("Hand-Wave Proximity", "Double-wave hand over top sensor", profile.gestureProximityWaveEnabled) { v ->
                    viewModel.updateProfile { it.copy(gestureProximityWaveEnabled = v) }
                }
                CleanToggleRow("Flip Gesture", "Flip phone face-down and back up", profile.gestureFlipEnabled) { v ->
                    viewModel.updateProfile { it.copy(gestureFlipEnabled = v) }
                }
                CleanToggleRow(
                    title = "Floating Orb & Approval Overlay",
                    subtitle = "Tap or swipe orb over any app + floating Phone Control approvals",
                    checked = profile.floatingOrbEnabled
                ) { enable ->
                    if (enable && !Settings.canDrawOverlays(context)) {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    } else {
                        viewModel.setFloatingOrbRunning(context, enable)
                    }
                }

                HorizontalDivider(color = CosmicColors.GlassBorder)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    StatusChipPill("Accessibility", accConnected, Modifier.weight(1f)) { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    StatusChipPill("Overlay", canOverlay, Modifier.weight(1f)) {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    StatusChipPill("Notifications", notifConnected, Modifier.weight(1f)) { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    StatusChipPill("Unrestricted BG", true, Modifier.weight(1f)) {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    // ==================== 5. LIVE VOICE, NEURAL TTS & PROACTIVE CHECK-INS ====================
    if (activeSheet == SettingsSheet.VOICE_PROACTIVE) {
        ModalBottomSheet(
            onDismissRequest = { activeSheet = SettingsSheet.NONE },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text("Live Voice & Neural Speech", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)

                Button(
                    onClick = {
                        activeSheet = SettingsSheet.NONE
                        onRequestMicPermission()
                        viewModel.startJarvisLiveCall()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.Pearl, contentColor = CosmicColors.Obsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Start Live Voice Call (${profile.liveVoiceModel})", fontWeight = FontWeight.SemiBold)
                }

                CleanToggleRow(
                    title = "Studio Neural Voice (Gemini / OpenAI TTS)",
                    subtitle = "Natural human speech instead of robotic Android TTS",
                    checked = profile.useNeuralTts
                ) { v -> viewModel.updateProfile { it.copy(useNeuralTts = v) } }

                CleanToggleRow(
                    title = "Auto-Speak Voice Dictation Replies",
                    subtitle = "Automatically read aloud replies to voice prompts",
                    checked = profile.voiceReplyEnabled
                ) { v -> viewModel.updateProfile { it.copy(voiceReplyEnabled = v) } }

                Text("Neural Voice Persona", color = CosmicColors.TextSecondary, fontSize = 12.5.sp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NeuralVoice.entries.forEach { v ->
                        val selected = profile.neuralVoiceName.equals(v.voiceName, ignoreCase = true)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .refinedCard(
                                    cornerRadius = 12.dp,
                                    borderColor = if (selected) CosmicColors.Pearl.copy(alpha = 0.6f) else CosmicColors.GlassBorder
                                )
                                .clickable {
                                    viewModel.updateProfile { it.copy(neuralVoiceName = v.voiceName) }
                                    viewModel.showToast("Selected ${v.voiceName}")
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(v.voiceName, color = CosmicColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text(v.tagline, color = CosmicColors.TextMuted, fontSize = 11.5.sp)
                            }
                            if (selected) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(CosmicColors.AccentMint))
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        viewModel.speakMessageAloud("Hello ${profile.userName}. All systems are online and ready whenever you need me.")
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp), tint = CosmicColors.TextPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("Preview ${profile.neuralVoiceName} Voice", color = CosmicColors.TextPrimary)
                }

                HorizontalDivider(color = CosmicColors.GlassBorder)

                CleanToggleRow(
                    title = "Proactive Self-Messaging",
                    subtitle = "Let ${profile.assistantName} check in every ${profile.proactiveIntervalHours}h",
                    checked = profile.proactiveCheckInEnabled
                ) { v -> viewModel.updateProfile { it.copy(proactiveCheckInEnabled = v) } }

                OutlinedButton(
                    onClick = { viewModel.triggerProactiveCheckInNow() },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) { Text("Test Companion Check-in Now", color = CosmicColors.TextPrimary) }

                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun SettingsMenuRow(icon: ImageVector, iconTint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(iconTint.copy(alpha = 0.14f))) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = CosmicColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            Text(subtitle, color = CosmicColors.TextSecondary, fontSize = 12.sp)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = CosmicColors.TextMuted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun StatusChipPill(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier.refinedCard(cornerRadius = 14.dp).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (active) CosmicColors.AccentMint else CosmicColors.TextMuted))
        Spacer(Modifier.width(8.dp))
        Text(label, color = CosmicColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun CleanToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = CosmicColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = CosmicColors.TextSecondary, fontSize = 12.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
