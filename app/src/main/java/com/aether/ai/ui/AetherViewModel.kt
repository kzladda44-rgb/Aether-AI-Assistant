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
import com.aether.ai.domain.agent.AgentOrchestrator
import com.aether.ai.domain.emotion.EmotionalState
import com.aether.ai.domain.llm.AttachmentItem
import com.aether.ai.domain.llm.DiscoveredModel
import com.aether.ai.domain.llm.InlineImage
import com.aether.ai.domain.llm.ModelCatalogClient
import com.aether.ai.domain.llm.ModelDiscoveryResult
import com.aether.ai.domain.llm.ThinkingLevel
import com.aether.ai.files.ImportedUpload
import com.aether.ai.phonecontrol.AetherAccessibilityService
import com.aether.ai.phonecontrol.AetherNotificationListenerService
import com.aether.ai.phonecontrol.FloatingOverlayService
import com.aether.ai.triggers.JarvisLiveState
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
    val isSpeakingVoice: StateFlow<Boolean> = container.voiceEngine.isSpeaking
    val partialVoiceText: StateFlow<String> = container.voiceEngine.partialTranscript
    val liveState: StateFlow<JarvisLiveState> = container.liveSessionManager.state

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    private val _activeThreadId = MutableStateFlow(ChatThreadEntity.MAIN_CHAT_ID)
    val activeThreadId: StateFlow<String> = _activeThreadId.asStateFlow()

    private val _stagedUploads = MutableStateFlow<List<ImportedUpload>>(emptyList())
    val stagedUploads: StateFlow<List<ImportedUpload>> = _stagedUploads.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _discoveredModels = MutableStateFlow<ModelDiscoveryResult?>(null)
    val discoveredModels: StateFlow<ModelDiscoveryResult?> = _discoveredModels.asStateFlow()

    private val _isFetchingModels = MutableStateFlow(false)
    val isFetchingModels: StateFlow<Boolean> = _isFetchingModels.asStateFlow()

    private val _telemetry = MutableStateFlow(container.hardwareController.getLiveTelemetry())
    val telemetry: StateFlow<com.aether.ai.phonecontrol.DeviceTelemetry> = _telemetry.asStateFlow()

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

    init {
        viewModelScope.launch {
            val p = profile.value
            val key = container.llmClient.getApiKey(p.activeProvider)
            if (key.isNotBlank() || p.activeProvider == AiProvider.CUSTOM_OPENAI) {
                fetchModelsInternal(p.activeProvider, key, p.customBaseUrl, silent = true)
            }
        }
        // Refresh real live Android device telemetry for the J.A.R.V.I.S. HUD
        viewModelScope.launch {
            while (true) {
                _telemetry.value = container.hardwareController.getLiveTelemetry()
                kotlinx.coroutines.delay(5_000L)
            }
        }
    }

    fun quickToggleFlashlight() {
        val msg = container.hardwareController.toggleFlashlight()
        _telemetry.value = container.hardwareController.getLiveTelemetry()
        showToast(msg)
    }

    fun quickToggleMedia() {
        val msg = container.hardwareController.controlMedia("toggle")
        _telemetry.value = container.hardwareController.getLiveTelemetry()
        showToast(msg)
    }

    fun refreshTelemetry() {
        _telemetry.value = container.hardwareController.getLiveTelemetry()
    }

    fun selectTab(index: Int) {
        _selectedTab.value = index
    }

    fun selectThread(threadId: String) {
        _activeThreadId.value = threadId
        viewModelScope.launch { container.db.chatDao().clearUnread(threadId) }
    }

    fun createTopicChat(title: String) {
        val clean = title.trim().ifBlank { "New Thread" }
        viewModelScope.launch {
            val thread = ChatThreadEntity(title = clean, isMainChat = false)
            container.db.chatDao().upsertThread(thread)
            _activeThreadId.value = thread.id
            showToast("Created \"$clean\"")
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
            _telemetry.value = container.hardwareController.getLiveTelemetry()
            if (speakReply) {
                container.voiceEngine.speak(reply.content, profile.value, emotionState.value)
            }
        }
    }

    fun speakMessageAloud(text: String) {
        if (isSpeakingVoice.value) {
            container.voiceEngine.stopSpeaking()
        } else {
            container.voiceEngine.speak(text, profile.value, emotionState.value)
        }
    }

    fun stopCurrentGeneration() {
        container.orchestrator.requestEmergencyStop()
        activeGenerationJob?.cancel()
        ApprovalQueueManager.denyAll()
        container.voiceEngine.stopSpeaking()
        showToast("Stopped")
    }

    // ---------- J.A.R.V.I.S. FULL-DUPLEX LIVE VOICE ----------

    fun startJarvisLiveCall() {
        val geminiKey = container.vault.getSecret(SecureVault.KEY_GEMINI_API)
        if (geminiKey.isBlank()) {
            showToast("Add your Gemini API key in Core → AI Brain for J.A.R.V.I.S. Live Voice!")
            _selectedTab.value = 3
            return
        }
        container.voiceEngine.stopSpeaking()
        container.voiceEngine.stopListening()
        val threadId = _activeThreadId.value

        viewModelScope.launch {
            val sysPrompt = container.orchestrator.buildLiveVoiceSystemPrompt(threadId)
            val discoveredLive = _discoveredModels.value?.liveVoiceModels?.map { it.id }.orEmpty()
            container.liveSessionManager.startSession(
                apiKey = geminiKey,
                profile = profile.value,
                discoveredLiveModels = discoveredLive,
                systemInstruction = sysPrompt,
                tools = AgentOrchestrator.buildLiveVoiceToolSpecs(),
                executeTool = { toolCall ->
                    val out = container.orchestrator.executeLiveVoiceTool(threadId, toolCall)
                    _telemetry.value = container.hardwareController.getLiveTelemetry()
                    out
                },
                onTurnSaved = { userTxt, aiTxt ->
                    container.orchestrator.recordLiveVoiceTurn(threadId, userTxt, aiTxt)
                }
            )
        }
    }

    fun stopJarvisLiveCall() {
        container.liveSessionManager.stopSession()
    }

    fun toggleLiveMute() {
        container.liveSessionManager.toggleMute()
    }

    fun switchLiveVoice(voiceName: String) {
        updateProfile { it.copy(neuralVoiceName = voiceName) }
        if (liveState.value.isActive) {
            startJarvisLiveCall()
        } else {
            showToast("Voice set to $voiceName")
        }
    }

    // ---------- PUSH-TO-TALK QUICK VOICE ----------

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

    // ---------- LIVE MODEL & THINKING DISCOVERY ----------

    fun saveKeyAndFetchModels(provider: AiProvider, rawApiKey: String, customBaseUrl: String = "") {
        val cleanKey = rawApiKey.trim()
        if (cleanKey.isNotBlank()) {
            saveProviderApiKey(provider, cleanKey)
        }
        val effectiveKey = cleanKey.ifBlank { container.llmClient.getApiKey(provider) }
        val effectiveUrl = customBaseUrl.trim().ifBlank { profile.value.customBaseUrl }

        updateProfile {
            it.copy(
                activeProvider = provider,
                customBaseUrl = effectiveUrl
            )
        }

        viewModelScope.launch {
            fetchModelsInternal(provider, effectiveKey, effectiveUrl, silent = false)
        }
    }

    fun refreshCurrentProviderModels() {
        val p = profile.value
        val key = container.llmClient.getApiKey(p.activeProvider)
        viewModelScope.launch {
            fetchModelsInternal(p.activeProvider, key, p.customBaseUrl, silent = false)
        }
    }

    private suspend fun fetchModelsInternal(
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String,
        silent: Boolean
    ) {
        _isFetchingModels.value = true
        try {
            val result = container.modelCatalogClient.fetchModels(provider, apiKey, customBaseUrl)
            _discoveredModels.value = result
            if (result.errorMessage != null) {
                if (!silent) showToast(result.errorMessage)
            } else {
                // Auto-select valid discovered models if current selection isn't in provider's live catalog
                val current = profile.value
                val chatIds = result.chatModels.map { it.id }.toSet()
                val liveIds = result.liveVoiceModels.map { it.id }.toSet()
                val ttsIds = result.ttsModels.map { it.id }.toSet()
                val imgIds = result.imageModels.map { it.id }.toSet()

                updateProfile { p ->
                    val nextChat = if (chatIds.isNotEmpty() && p.chatModel !in chatIds) {
                        result.chatModels.first().id
                    } else p.chatModel
                    val nextVision = if (chatIds.isNotEmpty() && p.visionModel !in chatIds) {
                        nextChat
                    } else p.visionModel
                    val nextLive = if (liveIds.isNotEmpty() && p.liveVoiceModel !in liveIds) {
                        result.liveVoiceModels.first().id
                    } else p.liveVoiceModel
                    val nextTts = if (ttsIds.isNotEmpty() && p.ttsModel !in ttsIds) {
                        result.ttsModels.first().id
                    } else p.ttsModel
                    val nextImg = if (provider == AiProvider.GEMINI && imgIds.isNotEmpty() && p.imageModel !in imgIds) {
                        result.imageModels.first().id
                    } else p.imageModel

                    p.copy(
                        chatModel = nextChat,
                        visionModel = nextVision,
                        liveVoiceModel = nextLive,
                        ttsModel = nextTts,
                        imageModel = nextImg
                    )
                }

                if (!silent) {
                    val total = result.chatModels.size + result.liveVoiceModels.size + result.ttsModels.size + result.imageModels.size
                    showToast("Fetched $total live ${provider.displayName} models!")
                }
            }
        } finally {
            _isFetchingModels.value = false
        }
    }

    fun getSupportedThinkingLevelsForCurrentModel(): List<ThinkingLevel> {
        val p = profile.value
        val matched: DiscoveredModel? = _discoveredModels.value?.chatModels?.firstOrNull { it.id == p.chatModel }
        return matched?.supportedThinkingLevels
            ?: ModelCatalogClient.inferThinkingLevels(p.activeProvider, p.chatModel, true)
    }

    fun selectChatModel(modelId: String) {
        updateProfile { it.copy(chatModel = modelId, visionModel = modelId) }
        showToast("Model: $modelId")
    }

    fun selectThinkingLevel(level: ThinkingLevel) {
        updateProfile { it.copy(thinkingLevel = level) }
        showToast("Thinking: ${level.label}")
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
        viewModelScope.launch { container.db.memoryDao().updateMemory(entry.copy(pinned = !entry.pinned)) }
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
        viewModelScope.launch { container.scheduler.scheduleOrUpdate(task.copy(enabled = enabled)) }
    }

    fun runScheduledTaskNow(taskId: String) {
        container.scheduler.runTaskNow(taskId)
        showToast("Triggered scheduled task")
    }

    fun deleteScheduledTask(taskId: String) {
        viewModelScope.launch { container.scheduler.deleteTask(taskId) }
    }

    fun triggerProactiveCheckInNow() {
        viewModelScope.launch {
            showToast("Checking in...")
            val reply = runCatching { container.orchestrator.runProactiveCheckIn() }.getOrNull()
            if (!reply.isNullOrBlank() && !reply.contains("NO_MESSAGE_NEEDED", ignoreCase = true)) {
                container.scheduler.notifyProactiveMessage(
                    profile.value.assistantName,
                    "Check-in",
                    reply,
                    ChatThreadEntity.MAIN_CHAT_ID
                )
                showToast("Sent proactive message to Main Chat")
            } else {
                showToast("Nothing urgent right now")
            }
        }
    }

    // ---------- AVATAR & IMAGE ACTIONS ----------

    fun setCustomAvatarFromUri(uri: Uri) {
        viewModelScope.launch {
            val savedPath = container.fileManager.copyAvatarToInternal(uri)
            container.profileStore.update { it.copy(avatarUri = savedPath) }
            showToast("Updated avatar")
        }
    }

    fun setAvatarFromLocalFile(path: String) {
        container.profileStore.update { it.copy(avatarUri = path) }
        showToast("Applied as avatar")
    }

    fun generateAiAvatar(prompt: String) {
        viewModelScope.launch {
            showToast("Generating J.A.R.V.I.S. AI avatar...")
            runCatching {
                container.imageGenerator.generateImage(
                    profile.value,
                    prompt.ifBlank { "Futuristic Iron Man J.A.R.V.I.S. holographic cyan arc reactor AI core emblem on deep midnight space background, sleek aerospace Stark Industries HUD aesthetic" },
                    "1:1"
                )
            }.onSuccess { res ->
                container.profileStore.update { it.copy(avatarUri = res.localPath) }
                showToast("Applied generated AI avatar")
            }.onFailure { err ->
                showToast("Avatar generation failed: ${err.message}")
            }
        }
    }

    fun saveImageToGallery(localPath: String) {
        val ok = container.imageGenerator.saveToGallery(localPath)
        showToast(if (ok) "Saved to Gallery" else "Save failed")
    }

    // ---------- CONNECTORS & OAUTH ----------

    fun saveConnectorSecret(connectorId: String, secretKey: String, secretValue: String, endpointUrl: String = "") {
        viewModelScope.launch {
            if (secretKey.isNotBlank() && secretValue.isNotBlank()) container.vault.setSecret(secretKey, secretValue)
            val existing = container.db.connectorDao().getConnector(connectorId)
            if (existing != null) {
                container.db.connectorDao().upsertConnector(
                    existing.copy(enabled = true, endpointUrl = endpointUrl.ifBlank { existing.endpointUrl }, lastSyncedAt = System.currentTimeMillis())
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
            showToast("Connected Google Workspace")
        }
    }

    fun launchGoogleOAuth(context: Context, clientId: String) {
        if (clientId.isBlank()) {
            showToast("Enter your Google OAuth Client ID first")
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
            showToast("Disconnected")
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
    }

    fun getMaskedKeyHint(provider: AiProvider): String {
        val k = container.llmClient.getApiKey(provider)
        return if (k.length >= 8) "${k.take(4)}••••${k.takeLast(4)}" else if (k.isNotBlank()) "Saved" else "Not set"
    }

    fun setWakeAndGestureServiceRunning(context: Context, enable: Boolean) {
        updateProfile { it.copy(wakeWordEnabled = enable) }
        val intent = Intent(context, WakeWordAndGestureService::class.java)
        if (enable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
            showToast("Wake & Gesture service active")
        } else {
            context.stopService(intent)
            showToast("Wake & Gesture service stopped")
        }
    }

    fun setFloatingOrbRunning(context: Context, enable: Boolean) {
        updateProfile { it.copy(floatingOrbEnabled = enable) }
        val intent = Intent(context, FloatingOverlayService::class.java)
        if (enable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
            showToast("Floating Stark Arc HUD enabled")
        } else {
            context.stopService(intent)
            showToast("Floating Stark Arc HUD disabled")
        }
    }

    fun updateApprovalMode(mode: InAppApprovalMode) {
        updateProfile { it.copy(inAppApprovalMode = mode) }
        showToast("Autonomy: ${mode.label}")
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
        container.liveSessionManager.stopSession()
    }
}
