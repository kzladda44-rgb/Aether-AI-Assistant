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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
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
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.components.MarkdownText
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.LivingAvatar
import com.aether.ai.ui.theme.refinedCard
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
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
    val hasApiKey = remember(profile.activeProvider, profile.chatModel) {
        profile.activeProvider == AiProvider.CUSTOM_OPENAI ||
            viewModel.container.llmClient.getApiKey(profile.activeProvider).isNotBlank()
    }

    var inputText by remember { mutableStateOf("") }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showFeelingsSheet by remember { mutableStateOf(false) }
    var showNewChatSheet by remember { mutableStateOf(false) }
    var showImagePromptSheet by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.stageUpload(uri)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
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
                                text = profile.assistantName,
                                color = CosmicColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 18.sp
                            )
                            Text(
                                text = "Unified memory across all chats",
                                color = CosmicColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch { drawerState.close() }
                                showNewChatSheet = true
                            }
                        ) {
                            Icon(
                                Icons.Rounded.EditNote,
                                contentDescription = "New Chat",
                                tint = CosmicColors.TextPrimary
                            )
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
                                                thread.isMainChat -> CosmicColors.AccentIris
                                                selected -> CosmicColors.Pearl
                                                else -> CosmicColors.TextMuted.copy(alpha = 0.4f)
                                            }
                                        )
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = thread.title,
                                        color = if (selected) CosmicColors.TextPrimary else CosmicColors.TextSecondary,
                                        fontWeight = if (selected || thread.isMainChat) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 14.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (thread.isMainChat) "Main home • Knows all chats"
                                        else thread.lastMessagePreview.ifBlank { "Shared memory pool" },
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
                                            .background(CosmicColors.AccentIris)
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text("${thread.unreadCount}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                if (!thread.isMainChat) {
                                    IconButton(
                                        onClick = { viewModel.deleteTopicChat(thread.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete",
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CosmicColors.Obsidian)
        ) {
            // Ultra-subtle ambient mood radial glow at top (calm luxury feel, never loud)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(emotion.mood.auraStartHex).copy(alpha = 0.08f),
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
                // ---------- MINIMAL TOP BAR ----------
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                        Icon(
                            Icons.Rounded.Menu,
                            contentDescription = "Chats",
                            tint = CosmicColors.TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Sleek centered identity pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(CosmicColors.SurfaceCard)
                            .border(0.75.dp, CosmicColors.GlassBorder, RoundedCornerShape(50))
                            .clickable { showFeelingsSheet = true }
                            .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp)
                    ) {
                        LivingAvatar(
                            avatarUri = profile.avatarUri,
                            preset = profile.avatarPreset,
                            mood = emotion.mood,
                            assistantName = profile.assistantName,
                            size = 26.dp,
                            isThinking = agentStatus.isBusy
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (currentThread?.isMainChat != false) profile.assistantName else currentThread.title,
                            color = CosmicColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(emotion.mood.auraEndHex))
                        )
                    }

                    IconButton(onClick = { showNewChatSheet = true }) {
                        Icon(
                            Icons.Rounded.EditNote,
                            contentDescription = "New Chat",
                            tint = CosmicColors.TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // ---------- PENDING APPROVAL CARDS (PHONE CONTROL & SENSITIVE TOOLS) ----------
                pendingApprovals.forEach { approval ->
                    RefinedApprovalCard(
                        approval = approval,
                        onApprove = { viewModel.resolveApproval(approval.id, true) },
                        onDeny = { viewModel.resolveApproval(approval.id, false) }
                    )
                }

                // ---------- CONVERSATION AREA OR CALM EMPTY HERO ----------
                if (messages.isEmpty()) {
                    EmptyChatHero(
                        assistantName = profile.assistantName,
                        userName = profile.userName,
                        avatarUri = profile.avatarUri,
                        preset = profile.avatarPreset,
                        mood = emotion.mood,
                        moodLabel = emotion.mood.displayName,
                        hasApiKey = hasApiKey,
                        onOpenApiSetup = { viewModel.selectTab(3) },
                        onPromptClick = { viewModel.sendMessage(it) },
                        modifier = Modifier.weight(1f)
                    )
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
                }

                // ---------- SUBTLE LIVE STATUS PILL ----------
                AnimatedVisibility(visible = agentStatus.isBusy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(CosmicColors.AccentIris)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = agentStatus.stepDescription.ifBlank { "Thinking..." },
                            color = CosmicColors.TextSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // ---------- LIVE VOICE TRANSCRIPT ----------
                AnimatedVisibility(visible = isListening) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .refinedCard(cornerRadius = 14.dp, fillColor = CosmicColors.SurfaceElevated)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = CosmicColors.AccentIris, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = partialVoice.ifBlank { "Listening..." },
                            color = CosmicColors.TextPrimary,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Cancel",
                            tint = CosmicColors.TextSecondary,
                            modifier = Modifier.size(18.dp).clickable { viewModel.stopVoiceInput() }
                        )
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
                                    tint = CosmicColors.TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(up.attachment.name, color = CosmicColors.TextPrimary, fontSize = 12.sp, maxLines = 1)
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Remove",
                                    tint = CosmicColors.TextMuted,
                                    modifier = Modifier.size(14.dp).clickable { viewModel.removeStagedUpload(idx) }
                                )
                            }
                        }
                    }
                }

                // ---------- FLOATING SINGLE-PILL COMPOSER (FLAGSHIP STYLE) ----------
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(CosmicColors.SurfaceCard)
                        .border(0.75.dp, CosmicColors.HairlineStrong, RoundedCornerShape(26.dp))
                        .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                ) {
                    IconButton(
                        onClick = { showAttachSheet = true },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = "Add",
                            tint = CosmicColors.TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = "Message ${profile.assistantName}",
                                color = CosmicColors.TextMuted,
                                fontSize = 15.sp
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            textStyle = TextStyle(
                                color = CosmicColors.TextPrimary,
                                fontSize = 15.sp,
                                lineHeight = 21.sp
                            ),
                            cursorBrush = SolidColor(CosmicColors.Pearl),
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(Modifier.width(6.dp))

                    val hasPayload = inputText.isNotBlank() || stagedUploads.isNotEmpty()
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    agentStatus.isBusy -> CosmicColors.SurfaceInteractive
                                    hasPayload -> CosmicColors.Pearl
                                    isListening -> CosmicColors.AccentIris
                                    else -> CosmicColors.SurfaceElevated
                                }
                            )
                            .clickable {
                                when {
                                    agentStatus.isBusy -> viewModel.stopCurrentGeneration()
                                    hasPayload -> {
                                        val msg = inputText
                                        inputText = ""
                                        viewModel.sendMessage(msg)
                                    }
                                    isListening -> viewModel.stopVoiceInput()
                                    else -> viewModel.startVoiceInput()
                                }
                            }
                    ) {
                        Icon(
                            imageVector = when {
                                agentStatus.isBusy -> Icons.Rounded.Stop
                                hasPayload -> Icons.Rounded.ArrowUpward
                                else -> Icons.Rounded.GraphicEq
                            },
                            contentDescription = "Action",
                            tint = when {
                                agentStatus.isBusy -> CosmicColors.TextPrimary
                                hasPayload -> CosmicColors.Obsidian
                                else -> CosmicColors.TextPrimary
                            },
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }

    // ---------- CLEAN ATTACH & ACTIONS BOTTOM SHEET ----------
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
                Text("Add to message", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                SheetActionRow(Icons.Rounded.Image, "Upload Photo", "Analyze an image with vision") {
                    showAttachSheet = false
                    photoPicker.launch("image/*")
                }
                SheetActionRow(Icons.Rounded.UploadFile, "Upload File or Document", "PDF, code, CSV, JSON, text") {
                    showAttachSheet = false
                    filePicker.launch(arrayOf("*/*"))
                }
                SheetActionRow(Icons.Rounded.AutoAwesome, "Create Image", "Generate artwork with AI") {
                    showAttachSheet = false
                    showImagePromptSheet = true
                }
                SheetActionRow(Icons.Rounded.Language, "Inspect Browser Page", "Let ${profile.assistantName} see the active browser tab") {
                    showAttachSheet = false
                    viewModel.askAiAboutCurrentBrowserPage("Describe what you see and offer helpful next steps.")
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    // ---------- CLEAN FEELINGS & EMOTION SHEET ----------
    if (showFeelingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFeelingsSheet = false },
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)
            ) {
                LivingAvatar(
                    avatarUri = profile.avatarUri,
                    preset = profile.avatarPreset,
                    mood = emotion.mood,
                    assistantName = profile.assistantName,
                    size = 64.dp
                )
                Spacer(Modifier.height(12.dp))
                Text(profile.assistantName, color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
                Text(
                    "${emotion.mood.displayName} • ${profile.personalityStyle.displayName}",
                    color = CosmicColors.TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    emotion.feelingNote,
                    color = CosmicColors.TextPrimary,
                    fontSize = 14.5.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 21.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .refinedCard(cornerRadius = 16.dp)
                        .padding(16.dp)
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Bond warmth", color = CosmicColors.TextSecondary, fontSize = 12.5.sp)
                    Text("${(emotion.warmthBond * 100).toInt()}%", color = CosmicColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { emotion.warmthBond },
                    color = Color(emotion.mood.auraEndHex),
                    trackColor = CosmicColors.SurfaceElevated,
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50))
                )
                Spacer(Modifier.height(28.dp))
            }
        }
    }

    // ---------- NEW TOPIC CHAT SHEET ----------
    if (showNewChatSheet) {
        var newTitle by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { showNewChatSheet = false },
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("New Topic Chat", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text(
                    "Topic chats stay tidy while sharing your Single Memory Pool with Main Chat.",
                    color = CosmicColors.TextSecondary,
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    placeholder = { Text("e.g. Research, Workouts, Coding") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CosmicColors.Pearl,
                        unfocusedBorderColor = CosmicColors.GlassBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        viewModel.createTopicChat(newTitle)
                        showNewChatSheet = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.Pearl, contentColor = CosmicColors.Obsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Create Chat", fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    // ---------- CREATE IMAGE SHEET ----------
    if (showImagePromptSheet) {
        var imgPrompt by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { showImagePromptSheet = false },
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("Create Image", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                OutlinedTextField(
                    value = imgPrompt,
                    onValueChange = { imgPrompt = it },
                    placeholder = { Text("Describe the image you want to create...") },
                    minLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CosmicColors.Pearl,
                        unfocusedBorderColor = CosmicColors.GlassBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (imgPrompt.isNotBlank()) {
                            viewModel.sendMessage("Use the create_image tool right now to generate: $imgPrompt")
                        }
                        showImagePromptSheet = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.Pearl, contentColor = CosmicColors.Obsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Generate Image", fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun EmptyChatHero(
    assistantName: String,
    userName: String,
    avatarUri: String,
    preset: com.aether.ai.data.prefs.AvatarPreset,
    mood: com.aether.ai.domain.emotion.EmotionMood,
    moodLabel: String,
    hasApiKey: Boolean,
    onOpenApiSetup: () -> Unit,
    onPromptClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp)
    ) {
        LivingAvatar(
            avatarUri = avatarUri,
            preset = preset,
            mood = mood,
            assistantName = assistantName,
            size = 82.dp
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = "Hey $userName, I'm $assistantName",
            color = CosmicColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "$moodLabel • Single memory active",
            color = CosmicColors.TextSecondary,
            fontSize = 13.5.sp,
            textAlign = TextAlign.Center
        )

        if (!hasApiKey) {
            Spacer(Modifier.height(18.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(CosmicColors.SurfaceCard)
                    .border(0.75.dp, CosmicColors.AccentIris.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenApiSetup)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = CosmicColors.AccentIris, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add your AI API key in Studio to start", color = CosmicColors.TextPrimary, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(26.dp))

        val suggestions = listOf(
            "Browse a website visually and summarize it" to "Open Hacker News in your browser, see what's trending, and summarize the top 3 stories.",
            "Create an original image for me" to "Create a minimal dark cosmic wallpaper image in 9:16 aspect ratio.",
            "Schedule an automated daily task" to "Schedule a daily morning check-in task for me to summarize my priorities.",
            "Remember something important" to "Remember that I love clean minimalist design and prefer concise, thoughtful replies."
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            suggestions.forEach { (label, prompt) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .refinedCard(cornerRadius = 15.dp)
                        .clickable { onPromptClick(prompt) }
                        .padding(horizontal = 15.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = label,
                        color = CosmicColors.TextSecondary,
                        fontSize = 13.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.Rounded.ArrowUpward,
                        contentDescription = null,
                        tint = CosmicColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RefinedApprovalCard(
    approval: PendingApproval,
    onApprove: () -> Unit,
    onDeny: () -> Unit
) {
    val accent = if (approval.isPhoneControl) CosmicColors.AccentAmber else CosmicColors.AccentIris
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
                text = if (approval.isPhoneControl) "Phone Control Approval" else "Action Approval",
                color = accent,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(approval.title, color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Text(approval.details, color = CosmicColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onDeny,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) { Text("Deny", color = CosmicColors.TextSecondary) }
            Button(
                onClick = onApprove,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = CosmicColors.Obsidian),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) { Text("Approve", fontWeight = FontWeight.SemiBold) }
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
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                    .background(CosmicColors.SurfaceElevated)
                    .border(0.75.dp, CosmicColors.GlassBorder, RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                    .padding(horizontal = 15.dp, vertical = 11.dp)
            ) {
                Text(
                    text = message.content,
                    color = CosmicColors.TextPrimary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                )
                AttachmentList(attachments, onSaveImage, onSetAvatar, onShareFile)
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LivingAvatar(
                    avatarUri = avatarUri,
                    preset = preset,
                    mood = mood,
                    assistantName = profileName,
                    size = 22.dp
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = profileName,
                    color = CosmicColors.TextSecondary,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp
                )
                if (message.isProactive) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Proactive",
                        color = CosmicColors.AccentMint,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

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
                    Icon(Icons.Rounded.Psychology, contentDescription = null, tint = CosmicColors.TextSecondary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Thought process", color = CosmicColors.TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        if (expandThinking) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = CosmicColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(visible = expandThinking) {
                    Text(
                        text = message.thinkingContent,
                        color = CosmicColors.TextMuted,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .refinedCard(cornerRadius = 12.dp)
                            .padding(12.dp)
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
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = CosmicColors.TextSecondary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("${traces.size} action${if (traces.size == 1) "" else "s"}", color = CosmicColors.TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        if (expandTools) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = CosmicColors.TextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }
                AnimatedVisibility(visible = expandTools) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .refinedCard(cornerRadius = 12.dp)
                            .padding(10.dp)
                    ) {
                        traces.forEach { t ->
                            Text("• $t", color = CosmicColors.TextMuted, fontSize = 11.5.sp, lineHeight = 16.sp)
                        }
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
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .refinedCard(cornerRadius = 16.dp)
                            .padding(8.dp)
                    ) {
                        AsyncImage(
                            model = file,
                            contentDescription = att.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        if (att.type == "generated_image") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 6.dp)
                            ) {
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
                            Text(
                                text = "Browser view • ${att.name}",
                                color = CosmicColors.TextMuted,
                                fontSize = 11.5.sp,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            else -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .refinedCard(cornerRadius = 14.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, tint = CosmicColors.TextSecondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(att.name, color = CosmicColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        if (att.subtitle.isNotBlank()) {
                            Text(att.subtitle, color = CosmicColors.TextMuted, fontSize = 11.5.sp)
                        }
                    }
                    IconButton(onClick = { onShareFile(att.localPath, att.mimeType) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", tint = CosmicColors.TextPrimary, modifier = Modifier.size(18.dp))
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
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(CosmicColors.SurfaceElevated)
        ) {
            Icon(icon, contentDescription = null, tint = CosmicColors.TextPrimary, modifier = Modifier.size(19.dp))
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
