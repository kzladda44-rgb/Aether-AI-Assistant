package com.aether.ai.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aether.ai.AetherApplication
import com.aether.ai.browser.BrowserUiState
import com.aether.ai.core.security.ApprovalQueueManager
import com.aether.ai.core.security.InAppApprovalMode
import com.aether.ai.core.security.PendingApproval
import com.aether.ai.core.security.SecureVault
import com.aether.ai.data.db.ChatMessageEntity
import com.aether.ai.data.db.ChatThreadEntity
import com.aether.ai.data.db.ConnectorConfigEntity
import com.aether.ai.data.db.MemoryCategory
import com.aether.ai.data.db.MemoryEntryEntity
import com.aether.ai.data.db.ScheduleFrequency
import com.aether.ai.data.db.ScheduledTaskEntity
import com.aether.ai.data.db.WorkspaceFileEntity
import com.aether.ai.data.prefs.AiProvider
import com.aether.ai.data.prefs.AssistantProfile
import com.aether.ai.data.prefs.AvatarPreset
import com.aether.ai.data.prefs.ImageProvider
import com.aether.ai.data.prefs.PersonalityStyle
import com.aether.ai.domain.agent.AgentLiveStatus
import com.aether.ai.domain.emotion.EmotionalState
import com.aether.ai.domain.llm.AttachmentItem
import com.aether.ai.domain.llm.InlineImage
import com.aether.ai.files.ImportedUpload
import com.aether.ai.phonecontrol.AetherAccessibilityService
import com.aether.ai.phonecontrol.AetherNotificationListenerService
import com.aether.ai.phonecontrol.FloatingOverlayService
import com.aether.ai.triggers.WakeWordAndGestureService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class AetherViewModel(application: Application) : AndroidViewModel(application) {

    val container = (application as AetherApplication).container

    val profile: StateFlow<AssistantProfile> = container.profileStore.profile
    val emotionState: StateFlow<EmotionalState> = container.emotionEngine.state
    val agentStatus: StateFlow<AgentLiveStatus> = container.orchestrator.status
    val browserState: StateFlow<BrowserUiState> = container.browserEngine.state
    val pendingApprovals: StateFlow<List<PendingApproval>> = ApprovalQueueManager.pendingApprovals
    val accessibilityConnected: StateFlow<Boolean> = AetherAccessibilityService.isConnected
    val notificationListenerConnected: StateFlow<Boolean> = AetherNotificationListenerService.isConnected
    val wakeServiceRunning: StateFlow<Boolean> = WakeWordAndGestureService.isRunning
    val lastHeardText: StateFlow<String> = WakeWordAndGestureService.lastHeardText
    val isListeningVoice: StateFlow<Boolean> = container.voiceEngine.isListening
    val partialVoiceText: StateFlow<String> = container.voiceEngine.partialTranscript

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    private val _activeThreadId = MutableStateFlow(ChatThreadEntity.MAIN_CHAT_ID)
    val activeThreadId: StateFlow<String> = _activeThreadId.asStateFlow()

    private val _stagedUploads = MutableStateFlow<List<ImportedUpload>>(emptyList())
    val stagedUploads: StateFlow<List<ImportedUpload>> = _stagedUploads.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    val threads: StateFlow<List<ChatThreadEntity>> = container.db.chatDao()
        .observeThreads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeMessages: StateFlow<List<ChatMessageEntity>> = _activeThreadId
        .flatMapLatest { tid -> container.db.chatDao().observeMessages(tid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memories: StateFlow<List<MemoryEntryEntity>> = container.db.memoryDao()
        .observeAllMemories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scheduledTasks: StateFlow<List<ScheduledTaskEntity>> = container.db.scheduleDao()
        .observeTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val connectors: StateFlow<List<ConnectorConfigEntity>> = container.db.connectorDao()
        .observeConnectors()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val workspaceFiles: StateFlow<List<WorkspaceFileEntity>> = container.db.workspaceFileDao()
        .observeFiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var activeGenerationJob: Job? = null

    fun selectTab(index: Int) {
        _selectedTab.value = index
    }

    fun selectThread(threadId: String) {
        _activeThreadId.value = threadId
        viewModelScope.launch { container.db.chatDao().clearUnread(threadId) }
    }

    fun createTopicChat(title: String) {
        val clean = title.trim().ifBlank { "New Chat" }
        viewModelScope.launch {
            val thread = ChatThreadEntity(title = clean, isMainChat = false)
            container.db.chatDao().upsertThread(thread)
            _activeThreadId.value = thread.id
            showToast("Created chat \"$clean\" (linked to Single Memory Pool)")
        }
    }

    fun deleteTopicChat(threadId: String) {
        if (threadId == ChatThreadEntity.MAIN_CHAT_ID) return
        viewModelScope.launch {
            container.db.chatDao().deleteTopicThread(threadId)
            if (_activeThreadId.value == threadId) {
                _activeThreadId.value = ChatThreadEntity.MAIN_CHAT_ID
            }
        }
    }

    fun stageUpload(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                container.fileManager.importUserUri(uri, _activeThreadId.value)
            }.onSuccess { imported ->
                _stagedUploads.value = _stagedUploads.value + imported
                showToast("Attached ${imported.attachment.name}")
            }.onFailure { err ->
                showToast("Upload failed: ${err.message}")
            }
        }
    }

    fun removeStagedUpload(index: Int) {
        val list = _stagedUploads.value.toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            _stagedUploads.value = list
        }
    }

    fun sendMessage(text: String, speakReply: Boolean = false) {
        val clean = text.trim()
        val uploads = _stagedUploads.value
        if (clean.isBlank() && uploads.isEmpty()) return

        val threadId = _activeThreadId.value
        _stagedUploads.value = emptyList()

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val attachments: List<AttachmentItem> = uploads.map { it.attachment }
            val images: List<InlineImage> = uploads.mapNotNull { it.inlineImage }
            val texts: List<String> = uploads.mapNotNull { it.extractedText }
            val promptText = clean.ifBlank { "Please analyze the attached file(s)." }

            val reply = container.orchestrator.handleUserMessage(
                threadId = threadId,
                userText = promptText,
                uploadedAttachments = attachments,
                uploadedImages = images,
                extractedFileTexts = texts
            )
            if (speakReply || profile.value.voiceReplyEnabled) {
                container.voiceEngine.speak(reply.content, profile.value, emotionState.value)
            }
        }
    }

    fun stopCurrentGeneration() {
        activeGenerationJob?.cancel()
        ApprovalQueueManager.denyAll()
        container.voiceEngine.stopSpeaking()
        showToast("Stopped current action")
    }

    fun startVoiceInput() {
        container.voiceEngine.startSingleShotListening(
            onResult = { spoken ->
                _selectedTab.value = 0
                sendMessage(spoken, speakReply = true)
            },
            onError = { msg -> showToast(msg) }
        )
    }

    fun stopVoiceInput() {
        container.voiceEngine.stopListening()
    }

    fun resolveApproval(id: String, approved: Boolean) {
        ApprovalQueueManager.resolve(id, approved)
    }

    // ---------- BROWSER CONTROLS ----------

    fun browserOpenUrl(url: String) {
        viewModelScope.launch { container.browserEngine.openUrl(url) }
    }

    fun browserToggleDesktop(desktop: Boolean) {
        viewModelScope.launch { container.browserEngine.setDesktopMode(desktop, reload = true) }
    }

    fun browserGoBack() {
        viewModelScope.launch { container.browserEngine.goBack() }
    }

    fun browserGoForward() {
        viewModelScope.launch { container.browserEngine.goForward() }
    }

    fun browserReload() {
        viewModelScope.launch { container.browserEngine.reload() }
    }

    fun askAiAboutCurrentBrowserPage(instruction: String) {
        val currentUrl = browserState.value.currentUrl
        _selectedTab.value = 0
        sendMessage("Look at the current page open in your browser ($currentUrl) using browser_see_page, see what's on it, and: $instruction")
    }

    // ---------- MEMORY VAULT ----------

    fun addManualMemory(content: String, category: MemoryCategory, importance: Int, pinned: Boolean) {
        if (content.isBlank()) return
        viewModelScope.launch {
            container.memoryManager.remember(
                content = content,
                category = category,
                importance = importance,
                sourceThreadId = _activeThreadId.value,
                sourceThreadTitle = "Memory Vault",
                pinned = pinned
            )
            showToast("Saved into Single Memory Pool")
        }
    }

    fun toggleMemoryPin(entry: MemoryEntryEntity) {
        viewModelScope.launch {
            container.db.memoryDao().updateMemory(entry.copy(pinned = !entry.pinned))
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch { container.db.memoryDao().deleteById(id) }
    }

    // ---------- SCHEDULER & PROACTIVE ----------

    fun createScheduledTask(
        title: String,
        instructionPrompt: String,
        delayMinutes: Long,
        frequency: ScheduleFrequency,
        useBackgroundBrowser: Boolean
    ) {
        viewModelScope.launch {
            val nextAt = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(delayMinutes.coerceAtLeast(1L))
            val task = ScheduledTaskEntity(
                title = title.trim().ifBlank { "Scheduled Work" },
                instructionPrompt = instructionPrompt.trim(),
                frequency = frequency.name,
                intervalMinutes = if (frequency == ScheduleFrequency.CUSTOM_MINUTES) delayMinutes else 0L,
                nextRunAt = nextAt,
                targetThreadId = ChatThreadEntity.MAIN_CHAT_ID,
                createdByAi = false,
                useBackgroundBrowser = useBackgroundBrowser,
                notifyUser = true
            )
            container.scheduler.scheduleOrUpdate(task)
            showToast("Scheduled \"${task.title}\"")
        }
    }

    fun toggleScheduledTask(task: ScheduledTaskEntity, enabled: Boolean) {
        viewModelScope.launch {
            container.scheduler.scheduleOrUpdate(task.copy(enabled = enabled))
        }
    }

    fun runScheduledTaskNow(taskId: String) {
        container.scheduler.runTaskNow(taskId)
        showToast("Triggered scheduled task in background")
    }

    fun deleteScheduledTask(taskId: String) {
        viewModelScope.launch { container.scheduler.deleteTask(taskId) }
    }

    fun triggerProactiveCheckInNow() {
        viewModelScope.launch {
            showToast("Asking ${profile.value.assistantName} to check in...")
            val reply = runCatching { container.orchestrator.runProactiveCheckIn() }.getOrNull()
            if (!reply.isNullOrBlank() && !reply.contains("NO_MESSAGE_NEEDED", ignoreCase = true)) {
                container.scheduler.notifyProactiveMessage(
                    profile.value.assistantName,
                    "Check-in",
                    reply,
                    ChatThreadEntity.MAIN_CHAT_ID
                )
                showToast("Sent proactive message to Main Chat!")
            } else {
                showToast("${profile.value.assistantName} checked in — nothing urgent right now.")
            }
        }
    }

    // ---------- AVATAR & IMAGE ACTIONS ----------

    fun setCustomAvatarFromUri(uri: Uri) {
        viewModelScope.launch {
            val savedPath = container.fileManager.copyAvatarToInternal(uri)
            container.profileStore.update { it.copy(avatarUri = savedPath) }
            showToast("Updated assistant avatar!")
        }
    }

    fun setAvatarFromLocalFile(path: String) {
        container.profileStore.update { it.copy(avatarUri = path) }
        showToast("Set image as ${profile.value.assistantName}'s avatar!")
    }

    fun generateAiAvatar(prompt: String) {
        viewModelScope.launch {
            showToast("Generating AI avatar...")
            runCatching {
                container.imageGenerator.generateImage(
                    profile.value,
                    prompt.ifBlank { "Ethereal luminous cosmic AI companion portrait, dark obsidian glass aesthetic, iridescent violet cyan glow, ultra detailed digital art" },
                    "1:1"
                )
            }.onSuccess { res ->
                container.profileStore.update { it.copy(avatarUri = res.localPath) }
                showToast("Generated & applied new AI avatar!")
            }.onFailure { err ->
                showToast("Avatar generation failed: ${err.message}")
            }
        }
    }

    fun saveImageToGallery(localPath: String) {
        val ok = container.imageGenerator.saveToGallery(localPath)
        showToast(if (ok) "Saved to Pictures/AetherAI" else "Failed to save image")
    }

    // ---------- CONNECTORS & OAUTH ----------

    fun saveConnectorSecret(connectorId: String, secretKey: String, secretValue: String, endpointUrl: String = "") {
        viewModelScope.launch {
            if (secretKey.isNotBlank() && secretValue.isNotBlank()) {
                container.vault.setSecret(secretKey, secretValue)
            }
            val existing = container.db.connectorDao().getConnector(connectorId)
            if (existing != null) {
                container.db.connectorDao().upsertConnector(
                    existing.copy(
                        enabled = true,
                        endpointUrl = endpointUrl.ifBlank { existing.endpointUrl },
                        lastSyncedAt = System.currentTimeMillis()
                    )
                )
            }
            showToast("Connected ${existing?.displayName ?: connectorId}")
        }
    }

    fun saveGoogleWorkspaceTokens(accessToken: String, clientId: String = "") {
        viewModelScope.launch {
            if (clientId.isNotBlank()) container.vault.setSecret(SecureVault.KEY_GOOGLE_CLIENT_ID, clientId)
            if (accessToken.isNotBlank()) container.vault.setSecret(SecureVault.KEY_GOOGLE_ACCESS_TOKEN, accessToken)
            listOf("gmail", "google_drive", "google_sheets", "google_docs", "google_calendar").forEach { id ->
                container.db.connectorDao().getConnector(id)?.let { c ->
                    container.db.connectorDao().upsertConnector(c.copy(enabled = true, lastSyncedAt = System.currentTimeMillis()))
                }
            }
            showToast("Connected Google Workspace (Gmail, Drive, Sheets, Docs, Calendar)!")
        }
    }

    fun launchGoogleOAuth(context: Context, clientId: String) {
        if (clientId.isBlank()) {
            showToast("Enter your Google Android/Web OAuth Client ID first")
            return
        }
        container.googleConnector.launchOAuthPkce(context, clientId)
    }

    fun handleOAuthCallback(uri: Uri) {
        viewModelScope.launch {
            val result = container.googleConnector.handleOAuthRedirect(uri)
            if (container.googleConnector.isConnected()) {
                listOf("gmail", "google_drive", "google_sheets", "google_docs", "google_calendar").forEach { id ->
                    container.db.connectorDao().getConnector(id)?.let { c ->
                        container.db.connectorDao().upsertConnector(c.copy(enabled = true, lastSyncedAt = System.currentTimeMillis()))
                    }
                }
            }
            showToast(result)
        }
    }

    fun disconnectConnector(connectorId: String) {
        viewModelScope.launch {
            container.db.connectorDao().getConnector(connectorId)?.let { c ->
                container.db.connectorDao().upsertConnector(c.copy(enabled = false))
            }
            showToast("Disconnected $connectorId")
        }
    }

    // ---------- PROFILE, PROVIDERS, SERVICES ----------

    fun updateProfile(transform: (AssistantProfile) -> AssistantProfile) {
        container.profileStore.update(transform)
        val p = container.profileStore.profile.value
        container.scheduler.configureProactiveCheckIns(p.proactiveCheckInEnabled, p.proactiveIntervalHours)
    }

    fun saveProviderApiKey(provider: AiProvider, key: String) {
        val secretKey = when (provider) {
            AiProvider.GEMINI -> SecureVault.KEY_GEMINI_API
            AiProvider.OPENAI -> SecureVault.KEY_OPENAI_API
            AiProvider.XAI_GROK -> SecureVault.KEY_XAI_API
            AiProvider.ANTHROPIC -> SecureVault.KEY_ANTHROPIC_API
            AiProvider.OPENROUTER -> SecureVault.KEY_OPENROUTER_API
            AiProvider.CUSTOM_OPENAI -> SecureVault.KEY_CUSTOM_LLM_API
        }
        container.vault.setSecret(secretKey, key)
        showToast("Saved encrypted key for ${provider.displayName}")
    }

    fun getMaskedKeyHint(provider: AiProvider): String {
        val k = container.llmClient.getApiKey(provider)
        return if (k.length >= 8) "${k.take(4)}••••${k.takeLast(4)}" else if (k.isNotBlank()) "Saved" else "Not set"
    }

    fun setWakeAndGestureServiceRunning(context: Context, enable: Boolean) {
        updateProfile { it.copy(wakeWordEnabled = enable) }
        val intent = Intent(context, WakeWordAndGestureService::class.java)
        if (enable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            showToast("Wake Word & Gesture Listener started")
        } else {
            context.stopService(intent)
            showToast("Wake Word & Gesture Listener stopped")
        }
    }

    fun setFloatingOrbRunning(context: Context, enable: Boolean) {
        updateProfile { it.copy(floatingOrbEnabled = enable) }
        val intent = Intent(context, FloatingOverlayService::class.java)
        if (enable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            showToast("Floating Cosmic Orb enabled")
        } else {
            context.stopService(intent)
            showToast("Floating Cosmic Orb disabled")
        }
    }

    fun updateApprovalMode(mode: InAppApprovalMode) {
        updateProfile { it.copy(inAppApprovalMode = mode) }
        showToast("In-App Mode: ${mode.label} (Phone Control remains ALWAYS gated)")
    }

    fun updateAvatarPreset(preset: AvatarPreset) {
        updateProfile { it.copy(avatarPreset = preset, avatarUri = "") }
    }

    fun updatePersonality(style: PersonalityStyle) {
        updateProfile { it.copy(personalityStyle = style) }
    }

    fun updateImageProvider(provider: ImageProvider) {
        updateProfile { it.copy(imageProvider = provider, imageModel = provider.defaultModel) }
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    override fun onCleared() {
        super.onCleared()
        container.voiceEngine.stopListening()
    }
}
