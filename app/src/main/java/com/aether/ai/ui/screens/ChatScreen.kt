package com.aether.ai.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aether.ai.core.security.PendingApproval
import com.aether.ai.data.db.ChatMessageEntity
import com.aether.ai.data.prefs.AiProvider
import com.aether.ai.domain.llm.AttachmentItem
import com.aether.ai.phonecontrol.DeviceTelemetry
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.components.MarkdownText
import com.aether.ai.ui.components.ModelAndThinkingSheet
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.JarvisArcReactor
import com.aether.ai.ui.theme.LivingAvatar
import com.aether.ai.ui.theme.refinedCard
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: AetherViewModel,
    onRequestMicPermission: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val profile by viewModel.profile.collectAsState()
    val emotion by viewModel.emotionState.collectAsState()
    val agentStatus by viewModel.agentStatus.collectAsState()
    val telemetry by viewModel.telemetry.collectAsState()
    val threads by viewModel.threads.collectAsState()
    val activeThreadId by viewModel.activeThreadId.collectAsState()
    val messages by viewModel.activeMessages.collectAsState()
    val pendingApprovals by viewModel.pendingApprovals.collectAsState()
    val stagedUploads by viewModel.stagedUploads.collectAsState()
    val isListening by viewModel.isListeningVoice.collectAsState()
    val partialVoice by viewModel.partialVoiceText.collectAsState()

    val currentThread = threads.firstOrNull { it.id == activeThreadId }
    val hasApiKey = remember(profile.activeProvider, profile.chatModel) {
        profile.activeProvider == AiProvider.CUSTOM_OPENAI ||
            viewModel.container.llmClient.getApiKey(profile.activeProvider).isNotBlank()
    }

    // Default to the J.A.R.V.I.S. Holographic Arc Reactor Cockpit; switch seamlessly to LOG on demand
    var showHudMode by rememberSaveable { mutableStateOf(true) }
    var inputText by remember { mutableStateOf("") }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showFeelingsSheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showNewChatSheet by remember { mutableStateOf(false) }
    var showImagePromptSheet by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.stageUpload(uri)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.stageUpload(uri)
    }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, agentStatus.streamingText.length, showHudMode) {
        if (!showHudMode) {
            val total = messages.size + if (agentStatus.isBusy) 1 else 0
            if (total > 0) {
                listState.animateScrollToItem((total - 1).coerceAtLeast(0))
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = CosmicColors.DeepSpace,
                modifier = Modifier.width(304.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Text(
                                text = "${profile.assistantName.uppercase()} CHANNELS",
                                color = CosmicColors.ArcCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                letterSpacing = 1.6.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = "Single Memory Pool synced across all threads",
                                color = CosmicColors.TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch { drawerState.close() }
                                showNewChatSheet = true
                            }
                        ) {
                            Icon(Icons.Rounded.EditNote, contentDescription = "New Channel", tint = CosmicColors.ArcCyan)
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = CosmicColors.GlassBorder)
                    Spacer(Modifier.height(12.dp))

                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(threads, key = { it.id }) { thread ->
                            val selected = thread.id == activeThreadId
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) CosmicColors.SurfaceElevated else Color.Transparent)
                                    .border(
                                        width = if (selected) 0.85.dp else 0.dp,
                                        color = if (selected) CosmicColors.ArcCyan.copy(alpha = 0.45f) else Color.Transparent,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        viewModel.selectThread(thread.id)
                                        scope.launch { drawerState.close() }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 11.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                thread.isMainChat -> CosmicColors.ArcCyan
                                                selected -> CosmicColors.StarkGold
                                                else -> CosmicColors.TextMuted.copy(alpha = 0.4f)
                                            }
                                        )
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (thread.isMainChat) "${profile.assistantName} Main Core" else thread.title,
                                        color = if (selected) CosmicColors.TextPrimary else CosmicColors.TextSecondary,
                                        fontWeight = if (selected || thread.isMainChat) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (thread.isMainChat) "Unified command feed • Knows all chats"
                                        else thread.lastMessagePreview.ifBlank { "Linked to Single Memory Pool" },
                                        color = CosmicColors.TextMuted,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (thread.unreadCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(CosmicColors.ArcCyan)
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text("${thread.unreadCount}", color = CosmicColors.Obsidian, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (!thread.isMainChat) {
                                    IconButton(
                                        onClick = { viewModel.deleteTopicChat(thread.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = CosmicColors.TextMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CosmicColors.Obsidian)
        ) {
            // Subtle Stark Arc Reactor upper holographic horizon glow
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                CosmicColors.ArcCyan.copy(alpha = 0.09f),
                                CosmicColors.StarkGold.copy(alpha = 0.02f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // ---------- STARK HUD TOP COMMAND BAR ----------
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    IconButton(onClick = { scope.launch { drawerState.open() } }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Menu, contentDescription = "Channels", tint = CosmicColors.ArcCyan, modifier = Modifier.size(22.dp))
                    }

                    // Center tappable Model + Thinking selector pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(horizontal = 4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(CosmicColors.SurfaceCard)
                            .border(0.85.dp, CosmicColors.GlassBorder, RoundedCornerShape(50))
                            .clickable { showModelSheet = true }
                            .padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Box(modifier = Modifier.clickable { showFeelingsSheet = true }) {
                            LivingAvatar(
                                avatarUri = profile.avatarUri,
                                preset = profile.avatarPreset,
                                mood = emotion.mood,
                                assistantName = profile.assistantName,
                                size = 26.dp,
                                isThinking = agentStatus.isBusy
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.widthIn(max = 155.dp)) {
                            Text(
                                text = if (currentThread?.isMainChat != false) profile.assistantName.uppercase() else currentThread.title,
                                color = CosmicColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                letterSpacing = 1.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${profile.chatModel} • ${profile.thinkingLevel.label}",
                                color = CosmicColors.ArcCyan.copy(alpha = 0.85f),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(3.dp))
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Switch Model", tint = CosmicColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }

                    // HUD / LOG instant toggle chip
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(CosmicColors.SurfaceCard)
                            .border(0.8.dp, CosmicColors.GlassBorder, RoundedCornerShape(50))
                            .padding(2.dp)
                    ) {
                        HudModeChip("HUD", showHudMode) { showHudMode = true }
                        HudModeChip("LOG", !showHudMode) { showHudMode = false }
                    }
                }

                // ---------- LIVE ANDROID TELEMETRY STRIP ----------
                StarkTelemetryStrip(
                    telemetry = telemetry,
                    onSetupPhoneControl = { viewModel.selectTab(3) }
                )

                // ---------- OPTIONAL APPROVAL CARDS (ONLY WHEN USER CHOOSES BALANCED / ALWAYS ASK) ----------
                pendingApprovals.forEach { approval ->
                    RefinedApprovalCard(
                        approval = approval,
                        onApprove = { viewModel.resolveApproval(approval.id, true) },
                        onDeny = { viewModel.resolveApproval(approval.id, false) }
                    )
                }

                // ---------- MAIN AREA: HOLOGRAPHIC ARC REACTOR HUD OR FULL COMMS LOG ----------
                if (showHudMode) {
                    JarvisHudCockpit(
                        assistantName = profile.assistantName,
                        userName = profile.userName,
                        preset = profile.avatarPreset,
                        moodLabel = emotion.mood.displayName,
                        feelingNote = emotion.feelingNote,
                        hasApiKey = hasApiKey,
                        isBusy = agentStatus.isBusy,
                        stepDescription = agentStatus.stepDescription,
                        telemetry = telemetry,
                        latestMessage = messages.lastOrNull(),
                        messageCount = messages.size,
                        onOpenCoreSetup = { viewModel.selectTab(3) },
                        onStartLiveCall = {
                            onRequestMicPermission()
                            viewModel.startJarvisLiveCall()
                        },
                        onToggleFlashlight = { viewModel.quickToggleFlashlight() },
                        onToggleMedia = { viewModel.quickToggleMedia() },
                        onSeeScreen = {
                            showHudMode = false
                            viewModel.sendMessage("Use phone_see_screen right now to inspect what is on my phone screen and tell me what you see.")
                        },
                        onDeviceScan = {
                            showHudMode = false
                            viewModel.sendMessage("Run phone_get_device_status and give me a crisp J.A.R.V.I.S. system diagnostics briefing.")
                        },
                        onOpenBrowser = { viewModel.selectTab(1) },
                        onCreateImage = { showImagePromptSheet = true },
                        onOpenFullLog = { showHudMode = false },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    if (messages.isEmpty() && !agentStatus.isBusy) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.weight(1f).fillMaxWidth().padding(28.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "COMMS LOG STANDING BY",
                                    color = CosmicColors.ArcCyan,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    letterSpacing = 1.5.sp
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Issue any text, voice, or phone control command below, ${profile.userName}.",
                                    color = CosmicColors.TextSecondary,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                EditorialMessageRow(
                                    message = msg,
                                    profileName = profile.assistantName,
                                    avatarUri = profile.avatarUri,
                                    preset = profile.avatarPreset,
                                    mood = emotion.mood,
                                    onSpeakAloud = { viewModel.speakMessageAloud(msg.content) },
                                    onSaveImage = { viewModel.saveImageToGallery(it) },
                                    onSetAvatar = { viewModel.setAvatarFromLocalFile(it) },
                                    onShareFile = { path, mime ->
                                        viewModel.container.fileManager.createShareIntent(path, mime)?.let { shareIntent ->
                                            context.startActivity(Intent.createChooser(shareIntent, "Share File"))
                                        }
                                    }
                                )
                            }

                            // Real-time LIVE STREAMING bubble as J.A.R.V.I.S. executes & responds
                            if (agentStatus.isBusy && agentStatus.activeThreadId == activeThreadId) {
                                item(key = "live_streaming_msg") {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            LivingAvatar(profile.avatarUri, profile.avatarPreset, emotion.mood, profile.assistantName, size = 22.dp, isThinking = true)
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = agentStatus.stepDescription.ifBlank { "${profile.assistantName.uppercase()} PROCESSING..." },
                                                color = CosmicColors.ArcCyan,
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        if (agentStatus.streamingThinking.isNotBlank() && agentStatus.streamingText.isBlank()) {
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = agentStatus.streamingThinking.takeLast(260),
                                                color = CosmicColors.TextMuted,
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .refinedCard(cornerRadius = 12.dp)
                                                    .padding(10.dp)
                                            )
                                        }
                                        if (agentStatus.streamingText.isNotBlank()) {
                                            Spacer(Modifier.height(8.dp))
                                            MarkdownText(markdown = agentStatus.streamingText)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---------- LIVE VOICE DICTATION STRIP ----------
                AnimatedVisibility(visible = isListening) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .refinedCard(
                                cornerRadius = 14.dp,
                                borderColor = CosmicColors.ArcCyan.copy(alpha = 0.55f),
                                fillColor = CosmicColors.SurfaceElevated
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, tint = CosmicColors.ArcCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(partialVoice.ifBlank { "Listening for command..." }, color = CosmicColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = CosmicColors.TextSecondary, modifier = Modifier.size(18.dp).clickable { viewModel.stopVoiceInput() })
                    }
                }

                // ---------- STAGED ATTACHMENTS STRIP ----------
                if (stagedUploads.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        stagedUploads.forEachIndexed { idx, up ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .refinedCard(cornerRadius = 12.dp, fillColor = CosmicColors.SurfaceElevated)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    if (up.inlineImage != null) Icons.Rounded.Image else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = CosmicColors.ArcCyan,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(up.attachment.name, color = CosmicColors.TextPrimary, fontSize = 12.sp, maxLines = 1)
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = CosmicColors.TextMuted, modifier = Modifier.size(14.dp).clickable { viewModel.removeStagedUpload(idx) })
                            }
                        }
                    }
                }

                // ---------- STARK COMMAND CONSOLE COMPOSER ----------
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(CosmicColors.SurfaceCard)
                        .border(0.9.dp, CosmicColors.HairlineStrong, RoundedCornerShape(26.dp))
                        .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                ) {
                    IconButton(onClick = { showAttachSheet = true }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = "Tools & Upload", tint = CosmicColors.ArcCyan, modifier = Modifier.size(22.dp))
                    }

                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        if (inputText.isEmpty()) {
                            Text("Command ${profile.assistantName}...", color = CosmicColors.TextMuted, fontSize = 15.sp)
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            textStyle = TextStyle(color = CosmicColors.TextPrimary, fontSize = 15.sp, lineHeight = 21.sp),
                            cursorBrush = SolidColor(CosmicColors.ArcCyan),
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    val hasPayload = inputText.isNotBlank() || stagedUploads.isNotEmpty()
                    if (agentStatus.isBusy) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(CosmicColors.AccentCoral.copy(alpha = 0.2f))
                                .border(1.dp, CosmicColors.AccentCoral, CircleShape)
                                .clickable { viewModel.stopCurrentGeneration() }
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = "Emergency Stop", tint = CosmicColors.AccentCoral, modifier = Modifier.size(18.dp))
                        }
                    } else if (hasPayload) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(CosmicColors.ArcCyan)
                                .clickable {
                                    val msg = inputText
                                    inputText = ""
                                    showHudMode = false
                                    viewModel.sendMessage(msg)
                                }
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Execute", tint = CosmicColors.Obsidian, modifier = Modifier.size(19.dp))
                        }
                    } else {
                        IconButton(
                            onClick = {
                                onRequestMicPermission()
                                if (isListening) viewModel.stopVoiceInput() else {
                                    showHudMode = false
                                    viewModel.startVoiceInput()
                                }
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Mic,
                                contentDescription = "Voice Command",
                                tint = if (isListening) CosmicColors.ArcCyan else CosmicColors.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        // 1-Tap Full-Duplex J.A.R.V.I.S. Live Voice Pill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(CosmicColors.ArcCyan)
                                .clickable {
                                    onRequestMicPermission()
                                    viewModel.startJarvisLiveCall()
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = "Live Voice", tint = CosmicColors.Obsidian, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("LIVE", color = CosmicColors.Obsidian, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                        }
                    }
                }
            }
        }
    }

    if (showModelSheet) {
        ModelAndThinkingSheet(viewModel = viewModel, onDismiss = { showModelSheet = false })
    }

    if (showAttachSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)
            ) {
                Text("Command Tools & Attachments", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                SheetActionRow(Icons.Rounded.Screenshot, "See My Phone Screen", "Capture screen + numbered UI elements for Jarvis") {
                    showAttachSheet = false
                    showHudMode = false
                    viewModel.sendMessage("Use phone_see_screen right now to inspect what is on my phone screen and tell me what you see.")
                }
                SheetActionRow(Icons.Rounded.Image, "Upload Photo", "Analyze an image with vision") {
                    showAttachSheet = false
                    photoPicker.launch("image/*")
                }
                SheetActionRow(Icons.Rounded.UploadFile, "Upload File or Document", "PDF, code, CSV, JSON, text") {
                    showAttachSheet = false
                    filePicker.launch(arrayOf("*/*"))
                }
                SheetActionRow(Icons.Rounded.AutoAwesome, "Create Image", "Generate original artwork with AI") {
                    showAttachSheet = false
                    showImagePromptSheet = true
                }
                SheetActionRow(Icons.Rounded.Language, "Inspect Browser Page", "Let ${profile.assistantName} see the active browser tab") {
                    showAttachSheet = false
                    showHudMode = false
                    viewModel.askAiAboutCurrentBrowserPage("Describe what you see and offer helpful next steps.")
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    if (showFeelingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFeelingsSheet = false },
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)
            ) {
                LivingAvatar(profile.avatarUri, profile.avatarPreset, emotion.mood, profile.assistantName, size = 68.dp)
                Spacer(Modifier.height(12.dp))
                Text(profile.assistantName.uppercase(), color = CosmicColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp, letterSpacing = 1.5.sp)
                Text("${emotion.mood.displayName} • ${profile.personalityStyle.displayName}", color = CosmicColors.ArcCyan, fontSize = 12.5.sp)
                Spacer(Modifier.height(14.dp))
                Text(
                    emotion.feelingNote,
                    color = CosmicColors.TextPrimary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 21.sp,
                    modifier = Modifier.fillMaxWidth().refinedCard(cornerRadius = 16.dp).padding(16.dp)
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Companion Bond", color = CosmicColors.TextSecondary, fontSize = 12.5.sp)
                    Text("${(emotion.warmthBond * 100).toInt()}%", color = CosmicColors.ArcCyan, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { emotion.warmthBond },
                    color = CosmicColors.ArcCyan,
                    trackColor = CosmicColors.SurfaceElevated,
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50))
                )
                Spacer(Modifier.height(28.dp))
            }
        }
    }

    if (showNewChatSheet) {
        var newTitle by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { showNewChatSheet = false }, containerColor = CosmicColors.DeepSpace) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("New Topic Channel", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text("Dedicated thread linked to your Single Memory Pool so Main Core remembers everything.", color = CosmicColors.TextSecondary, fontSize = 13.sp)
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    placeholder = { Text("e.g. Coding, Automation, Research") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.ArcCyan, unfocusedBorderColor = CosmicColors.GlassBorder),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.createTopicChat(newTitle); showNewChatSheet = false },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.ArcCyan, contentColor = CosmicColors.Obsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Create Channel", fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    if (showImagePromptSheet) {
        var imgPrompt by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { showImagePromptSheet = false }, containerColor = CosmicColors.DeepSpace) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Generate Visual Asset", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                OutlinedTextField(
                    value = imgPrompt,
                    onValueChange = { imgPrompt = it },
                    placeholder = { Text("Describe the image to create...") },
                    minLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CosmicColors.ArcCyan, unfocusedBorderColor = CosmicColors.GlassBorder),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (imgPrompt.isNotBlank()) {
                            showHudMode = false
                            viewModel.sendMessage("Use the create_image tool right now to generate: $imgPrompt")
                        }
                        showImagePromptSheet = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.ArcCyan, contentColor = CosmicColors.Obsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Generate Image", fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun HudModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) CosmicColors.ArcCyan else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (selected) CosmicColors.Obsidian else CosmicColors.TextSecondary,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 10.5.sp,
            letterSpacing = 0.6.sp
        )
    }
}

@Composable
private fun StarkTelemetryStrip(
    telemetry: DeviceTelemetry,
    onSetupPhoneControl: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CosmicColors.DeepSpace.copy(alpha = 0.9f))
            .border(0.75.dp, CosmicColors.GlassBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (telemetry.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                    contentDescription = null,
                    tint = if (telemetry.batteryPercent > 20) CosmicColors.ArcCyan else CosmicColors.AccentCoral,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = "${telemetry.batteryPercent}%",
                    color = CosmicColors.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = telemetry.networkLabel,
                color = CosmicColors.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp
            )
            Text(
                text = "RAM ${telemetry.ramUsedPercent}%",
                color = CosmicColors.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp
            )
        }

        val ctrlOnline = telemetry.accessibilityOnline
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (ctrlOnline) CosmicColors.AccentMint.copy(alpha = 0.16f) else CosmicColors.StarkGold.copy(alpha = 0.16f))
                .clickable { if (!ctrlOnline) onSetupPhoneControl() }
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (ctrlOnline) CosmicColors.AccentMint else CosmicColors.StarkGold)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = if (ctrlOnline) "CTRL ONLINE" else "CTRL SETUP ▸",
                color = if (ctrlOnline) CosmicColors.AccentMint else CosmicColors.StarkGold,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 9.5.sp,
                letterSpacing = 0.6.sp
            )
        }
    }
}

@Composable
private fun JarvisHudCockpit(
    assistantName: String,
    userName: String,
    preset: com.aether.ai.data.prefs.AvatarPreset,
    moodLabel: String,
    feelingNote: String,
    hasApiKey: Boolean,
    isBusy: Boolean,
    stepDescription: String,
    telemetry: DeviceTelemetry,
    latestMessage: ChatMessageEntity?,
    messageCount: Int,
    onOpenCoreSetup: () -> Unit,
    onStartLiveCall: () -> Unit,
    onToggleFlashlight: () -> Unit,
    onToggleMedia: () -> Unit,
    onSeeScreen: () -> Unit,
    onDeviceScan: () -> Unit,
    onOpenBrowser: () -> Unit,
    onCreateImage: () -> Unit,
    onOpenFullLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Spacer(Modifier.height(6.dp))

        // ---------- INTERACTIVE ROTATING STARK ARC REACTOR CORE ----------
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(204.dp)
                .clip(CircleShape)
                .clickable(onClick = onStartLiveCall)
        ) {
            JarvisArcReactor(
                primaryColor = Color(preset.primaryHex),
                secondaryColor = Color(preset.secondaryHex),
                energy = if (isBusy) 0.8f else 0.25f,
                isActive = isBusy,
                modifier = Modifier.fillMaxSize()
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = "Tap for Live Voice",
                    tint = CosmicColors.Obsidian,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = if (isBusy) stepDescription.ifBlank { "EXECUTING DIRECTIVE..." }.uppercase()
            else "${assistantName.uppercase()} SYSTEMS ONLINE",
            color = CosmicColors.ArcCyan,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 1.6.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = "Ready for your command, $userName • $moodLabel • Tap Arc Core to Talk Live",
            color = CosmicColors.TextSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )

        if (!hasApiKey) {
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(CosmicColors.ArcCyan.copy(alpha = 0.14f))
                    .border(1.dp, CosmicColors.ArcCyan.copy(alpha = 0.65f), RoundedCornerShape(50))
                    .clickable(onClick = onOpenCoreSetup)
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = CosmicColors.ArcCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add Gemini / AI API Key in CORE ▸", color = CosmicColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(18.dp))

        // ---------- 2x3 TACTICAL QUICK COMMAND DECK ----------
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            TacticalTile(
                icon = if (telemetry.flashlightOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                label = if (telemetry.flashlightOn) "Torch ON" else "Flashlight",
                subtitle = "Instant hardware",
                highlighted = telemetry.flashlightOn,
                onClick = onToggleFlashlight,
                modifier = Modifier.weight(1f)
            )
            TacticalTile(
                icon = Icons.Rounded.PlayArrow,
                label = "Media ⏯",
                subtitle = "Vol ${telemetry.mediaVolumePercent}%",
                highlighted = false,
                onClick = onToggleMedia,
                modifier = Modifier.weight(1f)
            )
            TacticalTile(
                icon = Icons.Rounded.Visibility,
                label = "See Screen",
                subtitle = "Vision UI",
                highlighted = false,
                onClick = onSeeScreen,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            TacticalTile(
                icon = Icons.Rounded.Memory,
                label = "Diagnostics",
                subtitle = "System scan",
                highlighted = false,
                onClick = onDeviceScan,
                modifier = Modifier.weight(1f)
            )
            TacticalTile(
                icon = Icons.Rounded.Language,
                label = "Browser",
                subtitle = "Autonomous web",
                highlighted = false,
                onClick = onOpenBrowser,
                modifier = Modifier.weight(1f)
            )
            TacticalTile(
                icon = Icons.Rounded.AutoAwesome,
                label = "Create Art",
                subtitle = "AI image",
                highlighted = false,
                onClick = onCreateImage,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(16.dp))

        // ---------- LATEST COMMS PREVIEW OR FEELING STATUS CARD ----------
        if (latestMessage != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .refinedCard(cornerRadius = 16.dp, borderColor = CosmicColors.ArcCyan.copy(alpha = 0.35f))
                    .clickable(onClick = onOpenFullLog)
                    .padding(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (latestMessage.role == "user") "LAST DIRECTIVE" else "LATEST TRANSMISSION",
                        color = CosmicColors.ArcCyan,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "OPEN LOG ($messageCount) ▸",
                        color = CosmicColors.StarkGold,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = latestMessage.content.ifBlank { "Attachment / Action completed." },
                    color = CosmicColors.TextPrimary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .refinedCard(cornerRadius = 16.dp)
                    .padding(14.dp)
            ) {
                Text(
                    text = "FULL AUTONOMY • MY WORD = APPROVAL",
                    color = CosmicColors.ArcCyan,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = feelingNote.ifBlank { "Try saying: \"Turn on flashlight\", \"Set a 5 minute timer\", \"Open YouTube and search Iron Man\", or \"Set volume to 80%\"." },
                    color = CosmicColors.TextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
            }
        }

        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun TacticalTile(
    icon: ImageVector,
    label: String,
    subtitle: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .refinedCard(
                cornerRadius = 15.dp,
                borderColor = if (highlighted) CosmicColors.ArcCyan else CosmicColors.GlassBorder,
                fillColor = if (highlighted) CosmicColors.ArcCyan.copy(alpha = 0.16f) else CosmicColors.SurfaceCard
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (highlighted) CosmicColors.ArcCyan else CosmicColors.TextPrimary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            color = if (highlighted) CosmicColors.ArcCyan else CosmicColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            color = CosmicColors.TextMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RefinedApprovalCard(
    approval: PendingApproval,
    onApprove: () -> Unit,
    onDeny: () -> Unit
) {
    val accent = if (approval.isPhoneControl) CosmicColors.StarkGold else CosmicColors.ArcCyan
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .refinedCard(cornerRadius = 18.dp, borderColor = accent.copy(alpha = 0.55f), fillColor = CosmicColors.SurfaceElevated)
            .padding(15.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Shield, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (approval.isPhoneControl) "PHONE CONTROL CONFIRMATION" else "ACTION CONFIRMATION",
                color = accent,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(approval.title, color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Text(approval.details, color = CosmicColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onDeny, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                Text("Deny", color = CosmicColors.TextSecondary)
            }
            Button(
                onClick = onApprove,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = CosmicColors.Obsidian),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) { Text("Approve", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun EditorialMessageRow(
    message: ChatMessageEntity,
    profileName: String,
    avatarUri: String,
    preset: com.aether.ai.data.prefs.AvatarPreset,
    mood: com.aether.ai.domain.emotion.EmotionMood,
    onSpeakAloud: () -> Unit,
    onSaveImage: (String) -> Unit,
    onSetAvatar: (String) -> Unit,
    onShareFile: (String, String) -> Unit
) {
    val isUser = message.role == "user"
    var expandThinking by remember { mutableStateOf(false) }
    var expandTools by remember { mutableStateOf(false) }
    val attachments = remember(message.attachmentsJson) { parseAttachments(message.attachmentsJson) }
    val traces = remember(message.toolTraceJson) { parseStringList(message.toolTraceJson) }

    if (isUser) {
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .widthIn(max = 304.dp)
                    .clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                    .background(CosmicColors.SurfaceElevated)
                    .border(0.85.dp, CosmicColors.ArcCyan.copy(alpha = 0.35f), RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                    .padding(horizontal = 15.dp, vertical = 11.dp)
            ) {
                Text(message.content, color = CosmicColors.TextPrimary, fontSize = 15.sp, lineHeight = 22.sp)
                AttachmentList(attachments, onSaveImage, onSetAvatar, onShareFile)
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                LivingAvatar(avatarUri, preset, mood, profileName, size = 22.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    profileName.uppercase(),
                    color = CosmicColors.ArcCyan,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    letterSpacing = 0.8.sp
                )
                if (message.isProactive) {
                    Spacer(Modifier.width(8.dp))
                    Text("PROACTIVE", color = CosmicColors.AccentMint, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.weight(1f))
                if (message.content.isNotBlank()) {
                    IconButton(onClick = onSpeakAloud, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Speak in neural voice", tint = CosmicColors.ArcCyan.copy(alpha = 0.8f), modifier = Modifier.size(16.dp))
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            if (message.thinkingContent.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(CosmicColors.SurfaceCard)
                        .border(0.75.dp, CosmicColors.GlassBorder, RoundedCornerShape(10.dp))
                        .clickable { expandThinking = !expandThinking }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Psychology, contentDescription = null, tint = CosmicColors.ArcCyan, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reasoning trace", color = CosmicColors.TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.width(4.dp))
                    Icon(if (expandThinking) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = CosmicColors.TextMuted, modifier = Modifier.size(16.dp))
                }
                AnimatedVisibility(visible = expandThinking) {
                    Text(
                        text = message.thinkingContent,
                        color = CosmicColors.TextMuted,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).refinedCard(cornerRadius = 12.dp).padding(12.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            if (message.content.isNotBlank()) {
                MarkdownText(markdown = message.content)
            }

            AttachmentList(attachments, onSaveImage, onSetAvatar, onShareFile)

            if (traces.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(CosmicColors.SurfaceCard)
                        .border(0.75.dp, CosmicColors.GlassBorder, RoundedCornerShape(10.dp))
                        .clickable { expandTools = !expandTools }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = CosmicColors.StarkGold, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("${traces.size} action${if (traces.size == 1) "" else "s"} executed", color = CosmicColors.TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.width(4.dp))
                    Icon(if (expandTools) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = CosmicColors.TextMuted, modifier = Modifier.size(15.dp))
                }
                AnimatedVisibility(visible = expandTools) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).refinedCard(cornerRadius = 12.dp).padding(10.dp)
                    ) {
                        traces.forEach { t -> Text("• $t", color = CosmicColors.TextMuted, fontSize = 11.5.sp, lineHeight = 16.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentList(
    attachments: List<AttachmentItem>,
    onSaveImage: (String) -> Unit,
    onSetAvatar: (String) -> Unit,
    onShareFile: (String, String) -> Unit
) {
    attachments.forEach { att ->
        Spacer(Modifier.height(10.dp))
        when (att.type) {
            "generated_image", "uploaded_image", "browser_snapshot" -> {
                val file = File(att.localPath)
                if (file.exists()) {
                    Column(modifier = Modifier.fillMaxWidth().refinedCard(cornerRadius = 16.dp).padding(8.dp)) {
                        AsyncImage(
                            model = file,
                            contentDescription = att.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp))
                        )
                        if (att.type == "generated_image") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                TextButton(onClick = { onSaveImage(att.localPath) }) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save", fontSize = 12.5.sp)
                                }
                                TextButton(onClick = { onSetAvatar(att.localPath) }) {
                                    Icon(Icons.Rounded.Face, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Set as Avatar", fontSize = 12.5.sp)
                                }
                            }
                        } else if (att.type == "browser_snapshot") {
                            Text("Visual capture • ${att.name}", color = CosmicColors.TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(4.dp))
                        }
                    }
                }
            }

            else -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().refinedCard(cornerRadius = 14.dp).padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, tint = CosmicColors.ArcCyan, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(att.name, color = CosmicColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        if (att.subtitle.isNotBlank()) Text(att.subtitle, color = CosmicColors.TextMuted, fontSize = 11.5.sp)
                    }
                    IconButton(onClick = { onShareFile(att.localPath, att.mimeType) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", tint = CosmicColors.ArcCyan, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetActionRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 12.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(38.dp).clip(CircleShape).background(CosmicColors.SurfaceElevated)) {
            Icon(icon, contentDescription = null, tint = CosmicColors.ArcCyan, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = CosmicColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.5.sp)
            Text(subtitle, color = CosmicColors.TextSecondary, fontSize = 12.sp)
        }
    }
}

private fun parseAttachments(json: String): List<AttachmentItem> {
    return runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            AttachmentItem(
                type = o.optString("type"),
                name = o.optString("name"),
                localPath = o.optString("localPath"),
                mimeType = o.optString("mimeType", "application/octet-stream"),
                subtitle = o.optString("subtitle")
            )
        }
    }.getOrDefault(emptyList())
}

private fun parseStringList(json: String): List<String> {
    return runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())
}
