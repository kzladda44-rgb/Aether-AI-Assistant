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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aether.ai.core.security.PendingApproval
import com.aether.ai.data.db.ChatMessageEntity
import com.aether.ai.data.db.ChatThreadEntity
import com.aether.ai.domain.llm.AttachmentItem
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.LivingAvatar
import com.aether.ai.ui.theme.cosmicGlassCard
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File

@Composable
fun ChatScreen(viewModel: AetherViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val profile by viewModel.profile.collectAsState()
    val emotion by viewModel.emotionState.collectAsState()
    val agentStatus by viewModel.agentStatus.collectAsState()
    val threads by viewModel.threads.collectAsState()
    val activeThreadId by viewModel.activeThreadId.collectAsState()
    val messages by viewModel.activeMessages.collectAsState()
    val pendingApprovals by viewModel.pendingApprovals.collectAsState()
    val stagedUploads by viewModel.stagedUploads.collectAsState()
    val isListening by viewModel.isListeningVoice.collectAsState()
    val partialVoice by viewModel.partialVoiceText.collectAsState()

    val currentThread = threads.firstOrNull { it.id == activeThreadId }
    var inputText by remember { mutableStateOf("") }
    var showNewChatDialog by remember { mutableStateOf(false) }
    var showFeelingsDialog by remember { mutableStateOf(false) }
    var showQuickImageDialog by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.stageUpload(uri)
    }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = CosmicColors.DeepSpace,
                modifier = Modifier.width(300.dp)
            ) {
                Column(modifier = Modifier.fillMaxHeight().padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Text(
                                "${profile.assistantName}'s Mind",
                                color = CosmicColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Text(
                                "Single Memory Pool across all chats",
                                color = CosmicColors.StarlightCyan,
                                fontSize = 12.sp
                            )
                        }
                        IconButton(onClick = { showNewChatDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = "New Chat", tint = CosmicColors.StarlightCyan)
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { showNewChatDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.NebulaViolet),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Create New Topic Chat")
                    }

                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = CosmicColors.GlassBorder)
                    Spacer(Modifier.height(10.dp))

                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(threads, key = { it.id }) { thread ->
                            val selected = thread.id == activeThreadId
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .cosmicGlassCard(
                                        cornerRadius = 14.dp,
                                        borderColor = if (selected) CosmicColors.StarlightCyan else CosmicColors.GlassBorder,
                                        fillColor = if (selected) CosmicColors.GlassElevated else CosmicColors.GlassSurface
                                    )
                                    .clickable {
                                        viewModel.selectThread(thread.id)
                                        scope.launch { drawerState.close() }
                                    }
                                    .padding(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (thread.isMainChat) {
                                            Text("✦ ", color = CosmicColors.StarlightCyan, fontWeight = FontWeight.Bold)
                                        }
                                        Text(
                                            thread.title,
                                            color = CosmicColors.TextPrimary,
                                            fontWeight = if (thread.isMainChat) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        if (thread.isMainChat) "Main Chat • Knows all chats & memories"
                                        else thread.lastMessagePreview.ifBlank { "Linked to Single Memory Pool" },
                                        color = CosmicColors.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (thread.unreadCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(CosmicColors.NebulaViolet)
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text("${thread.unreadCount}", color = Color.White, fontSize = 11.sp)
                                    }
                                }
                                if (!thread.isMainChat) {
                                    IconButton(
                                        onClick = { viewModel.deleteTopicChat(thread.id) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Delete chat",
                                            tint = CosmicColors.TextMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(CosmicColors.Obsidian, CosmicColors.DeepSpace, CosmicColors.Obsidian))
                )
        ) {
            // ---------- TOP HEADER WITH LIVING AVATAR & EMOTION PILL ----------
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CosmicColors.DeepSpace.copy(alpha = 0.92f))
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                    Icon(Icons.Default.Menu, contentDescription = "Chats", tint = CosmicColors.TextPrimary)
                }

                LivingAvatar(
                    avatarUri = profile.avatarUri,
                    preset = profile.avatarPreset,
                    mood = emotion.mood,
                    assistantName = profile.assistantName,
                    size = 42.dp,
                    isThinking = agentStatus.isBusy
                )

                Spacer(Modifier.width(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showFeelingsDialog = true }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            profile.assistantName,
                            color = CosmicColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(emotion.mood.auraStartHex).copy(alpha = 0.22f))
                                .border(1.dp, Color(emotion.mood.auraEndHex).copy(alpha = 0.5f), RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                "${emotion.mood.emoji} ${emotion.mood.displayName}",
                                color = CosmicColors.TextPrimary,
                                fontSize = 10.sp
                            )
                        }
                    }
                    Text(
                        if (currentThread?.isMainChat != false) "Main Chat • Unified Single Memory Pool"
                        else "${currentThread.title} • Shared Memory Pool",
                        color = CosmicColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = { showNewChatDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "New Chat", tint = CosmicColors.StarlightCyan)
                }
            }

            // ---------- LIVE AGENT THINKING / STEP BAR ----------
            AnimatedVisibility(visible = agentStatus.isBusy) {
                Column(modifier = Modifier.fillMaxWidth().background(CosmicColors.GlassElevated).padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = CosmicColors.StarlightCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            agentStatus.stepDescription.ifBlank { "Working..." },
                            color = CosmicColors.StarlightCyan,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.stopCurrentGeneration() }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                            Icon(Icons.Default.Stop, contentDescription = null, tint = CosmicColors.AlertCoral, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop", color = CosmicColors.AlertCoral, fontSize = 12.sp)
                        }
                    }
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = CosmicColors.StarlightCyan,
                        trackColor = CosmicColors.GlassBorder
                    )
                }
            }

            // ---------- STRICT LIVE APPROVAL GATE BANNER (PHONE CONTROL & SENSITIVE TOOLS) ----------
            pendingApprovals.forEach { approval ->
                ApprovalBannerCard(
                    approval = approval,
                    onApprove = { viewModel.resolveApproval(approval.id, true) },
                    onDeny = { viewModel.resolveApproval(approval.id, false) }
                )
            }

            // ---------- MESSAGES LIST ----------
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                items(messages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        message = msg,
                        assistantName = profile.assistantName,
                        onSaveImage = { viewModel.saveImageToGallery(it) },
                        onSetAvatar = { viewModel.setAvatarFromLocalFile(it) },
                        onShareFile = { path, mime ->
                            viewModel.container.fileManager.createShareIntent(path, mime)?.let { shareIntent ->
                                context.startActivity(Intent.createChooser(shareIntent, "Share File"))
                            }
                        }
                    )
                }
            }

            // ---------- VOICE LIVE TRANSCRIPT STRIP ----------
            AnimatedVisibility(visible = isListening) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CosmicColors.NebulaViolet.copy(alpha = 0.25f))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = CosmicColors.StarlightCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        partialVoice.ifBlank { "Listening... speak anything!" },
                        color = CosmicColors.TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.stopVoiceInput() }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel", tint = CosmicColors.TextPrimary)
                    }
                }
            }

            // ---------- STAGED UPLOAD CHIPS ----------
            if (stagedUploads.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    stagedUploads.forEachIndexed { idx, up ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .cosmicGlassCard(cornerRadius = 12.dp)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                if (up.inlineImage != null) Icons.Default.Image else Icons.Default.Description,
                                contentDescription = null,
                                tint = CosmicColors.StarlightCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(up.attachment.name, color = CosmicColors.TextPrimary, fontSize = 12.sp, maxLines = 1)
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remove",
                                tint = CosmicColors.TextMuted,
                                modifier = Modifier.size(15.dp).clickable { viewModel.removeStagedUpload(idx) }
                            )
                        }
                    }
                }
            }

            // ---------- COMPOSER BAR ----------
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CosmicColors.DeepSpace)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                IconButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Default.AttachFile, contentDescription = "Upload file or image", tint = CosmicColors.TextSecondary)
                }
                IconButton(onClick = { showQuickImageDialog = true }) {
                    Icon(Icons.Default.Image, contentDescription = "Generate image", tint = CosmicColors.StarlightCyan)
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            "Ask ${profile.assistantName} anything...",
                            color = CosmicColors.TextMuted,
                            fontSize = 14.sp
                        )
                    },
                    maxLines = 4,
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CosmicColors.GlassSurface,
                        unfocusedContainerColor = CosmicColors.GlassSurface,
                        focusedBorderColor = CosmicColors.StarlightCyan,
                        unfocusedBorderColor = CosmicColors.GlassBorder,
                        focusedTextColor = CosmicColors.TextPrimary,
                        unfocusedTextColor = CosmicColors.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )

                Spacer(Modifier.width(6.dp))

                if (inputText.isBlank() && stagedUploads.isEmpty()) {
                    IconButton(
                        onClick = { if (isListening) viewModel.stopVoiceInput() else viewModel.startVoiceInput() },
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(CosmicColors.NebulaViolet, CosmicColors.StarlightCyan))
                            )
                    ) {
                        Icon(
                            if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = "Speak",
                            tint = Color.White
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            val toSend = inputText
                            inputText = ""
                            viewModel.sendMessage(toSend)
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(CosmicColors.NebulaViolet, CosmicColors.StarlightCyan))
                            )
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White)
                    }
                }
            }
        }
    }

    if (showNewChatDialog) {
        var newTitle by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewChatDialog = false },
            containerColor = CosmicColors.DeepSpace,
            title = { Text("Create New Topic Chat", color = CosmicColors.TextPrimary) },
            text = {
                Column {
                    Text(
                        "Topic chats stay organized while sharing one Single Memory Pool with Main Chat.",
                        color = CosmicColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        label = { Text("Chat Name") },
                        placeholder = { Text("e.g., Fitness Coach, Startup Plan, Coding") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.createTopicChat(newTitle)
                    showNewChatDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewChatDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showFeelingsDialog) {
        AlertDialog(
            onDismissRequest = { showFeelingsDialog = false },
            containerColor = CosmicColors.DeepSpace,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${emotion.mood.emoji} ${profile.assistantName}'s Inner Feelings", color = CosmicColors.TextPrimary, fontSize = 17.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Mood: ${emotion.mood.displayName}", color = CosmicColors.StarlightCyan, fontWeight = FontWeight.SemiBold)
                    Text(emotion.feelingNote, color = CosmicColors.TextPrimary, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("Trust & Warmth Bond: ${(emotion.warmthBond * 100).toInt()}%", color = CosmicColors.AuroraMint, fontSize = 13.sp)
                    LinearProgressIndicator(
                        progress = { emotion.warmthBond },
                        color = CosmicColors.AuroraMint,
                        trackColor = CosmicColors.GlassBorder,
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                    )
                    Text(
                        "Personality: ${profile.personalityStyle.displayName}",
                        color = CosmicColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showFeelingsDialog = false }) { Text("Close") }
            }
        )
    }

    if (showQuickImageDialog) {
        var imgPrompt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showQuickImageDialog = false },
            containerColor = CosmicColors.DeepSpace,
            title = { Text("Create Image with ${profile.assistantName}", color = CosmicColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = imgPrompt,
                    onValueChange = { imgPrompt = it },
                    label = { Text("Describe the image") },
                    placeholder = { Text("A neon futuristic skyline in rain, cinematic 8k") },
                    maxLines = 4
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (imgPrompt.isNotBlank()) {
                        viewModel.sendMessage("Use the create_image tool right now to generate this image: $imgPrompt")
                    }
                    showQuickImageDialog = false
                }) { Text("Generate") }
            },
            dismissButton = {
                TextButton(onClick = { showQuickImageDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ApprovalBannerCard(
    approval: PendingApproval,
    onApprove: () -> Unit,
    onDeny: () -> Unit
) {
    val accent = if (approval.isPhoneControl) CosmicColors.SolarAmber else CosmicColors.StarlightCyan
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .cosmicGlassCard(
                cornerRadius = 16.dp,
                borderColor = accent,
                fillColor = CosmicColors.GlassElevated
            )
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Shield, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (approval.isPhoneControl) "PHONE CONTROL — EXPLICIT APPROVAL REQUIRED" else "IN-APP ACTION APPROVAL",
                color = accent,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(approval.title, color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Text(approval.details, color = CosmicColors.TextSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        Text(approval.reason, color = CosmicColors.TextMuted, fontSize = 11.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onDeny) {
                Text("Deny", color = CosmicColors.AlertCoral)
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = onApprove,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black)
            ) {
                Text("Approve", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessageEntity,
    assistantName: String,
    onSaveImage: (String) -> Unit,
    onSetAvatar: (String) -> Unit,
    onShareFile: (String, String) -> Unit
) {
    val isUser = message.role == "user"
    var expandThinking by remember { mutableStateOf(false) }
    var expandTools by remember { mutableStateOf(false) }

    val attachments = remember(message.attachmentsJson) { parseAttachments(message.attachmentsJson) }
    val traces = remember(message.toolTraceJson) { parseStringList(message.toolTraceJson) }

    Column(
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (!isUser && message.isProactive) {
            Text(
                "✦ $assistantName messaged you autonomously",
                color = CosmicColors.AuroraMint,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 6.dp, bottom = 3.dp)
            )
        }

        Column(
            modifier = Modifier
                .widthIn(max = 335.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (isUser) 18.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 18.dp
                    )
                )
                .background(
                    if (isUser) {
                        Brush.linearGradient(listOf(CosmicColors.NebulaViolet, Color(0xFF5340D6)))
                    } else {
                        Brush.linearGradient(listOf(CosmicColors.GlassSurface, CosmicColors.GlassElevated))
                    }
                )
                .border(
                    1.dp,
                    if (isUser) Color.White.copy(alpha = 0.2f) else CosmicColors.GlassBorder,
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (isUser) 18.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 18.dp
                    )
                )
                .padding(13.dp)
        ) {
            // Grok-style collapsible Thinking Trace
            if (message.thinkingContent.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .clickable { expandThinking = !expandThinking }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.Default.Psychology, contentDescription = null, tint = CosmicColors.StarlightCyan, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Thinking Trace", color = CosmicColors.StarlightCyan, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Icon(
                        if (expandThinking) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = CosmicColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(visible = expandThinking) {
                    Text(
                        message.thinkingContent,
                        color = CosmicColors.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
            }

            if (message.content.isNotBlank()) {
                Text(
                    text = message.content,
                    color = CosmicColors.TextPrimary,
                    fontSize = 14.5.sp,
                    lineHeight = 20.sp
                )
            }

            // Attachments: Generated Images, Uploaded Images, Browser Snapshots, Created Files
            attachments.forEach { att ->
                Spacer(Modifier.height(8.dp))
                when (att.type) {
                    "generated_image", "uploaded_image", "browser_snapshot" -> {
                        val file = File(att.localPath)
                        if (file.exists()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.35f))
                                    .padding(6.dp)
                            ) {
                                Text(
                                    when (att.type) {
                                        "browser_snapshot" -> "🌐 Browser Sight: ${att.name}"
                                        "generated_image" -> "🎨 Generated Image"
                                        else -> "📷 ${att.name}"
                                    },
                                    color = CosmicColors.StarlightCyan,
                                    fontSize = 11.sp
                                )
                                Spacer(Modifier.height(4.dp))
                                AsyncImage(
                                    model = file,
                                    contentDescription = att.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(210.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                if (att.type == "generated_image") {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(top = 6.dp)
                                    ) {
                                        TextButton(onClick = { onSaveImage(att.localPath) }) {
                                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Save", fontSize = 12.sp)
                                        }
                                        TextButton(onClick = { onSetAvatar(att.localPath) }) {
                                            Icon(Icons.Default.Face, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Use as Avatar", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .padding(10.dp)
                        ) {
                            Icon(Icons.Default.Description, contentDescription = null, tint = CosmicColors.AuroraMint, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(att.name, color = CosmicColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                if (att.subtitle.isNotBlank()) {
                                    Text(att.subtitle, color = CosmicColors.TextSecondary, fontSize = 11.sp)
                                }
                            }
                            IconButton(onClick = { onShareFile(att.localPath, att.mimeType) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Share, contentDescription = "Share file", tint = CosmicColors.StarlightCyan, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // Collapsible Tool Execution Trace
            if (traces.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .clickable { expandTools = !expandTools }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        "⚡ ${traces.size} action${if (traces.size == 1) "" else "s"} executed",
                        color = CosmicColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    Icon(
                        if (expandTools) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = CosmicColors.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
                AnimatedVisibility(visible = expandTools) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 6.dp)) {
                        traces.forEach { t ->
                            Text("• $t", color = CosmicColors.TextMuted, fontSize = 11.sp)
                        }
                    }
                }
            }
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
