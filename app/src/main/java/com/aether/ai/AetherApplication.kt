package com.aether.ai

import android.app.Application
import com.aether.ai.browser.AutonomousBrowserEngine
import com.aether.ai.connectors.ExtendedConnectors
import com.aether.ai.connectors.GitHubConnector
import com.aether.ai.connectors.GoogleWorkspaceConnector
import com.aether.ai.core.security.ApprovalQueueManager
import com.aether.ai.core.security.SecureVault
import com.aether.ai.data.db.AetherDatabase
import com.aether.ai.data.db.ChatMessageEntity
import com.aether.ai.data.db.ChatThreadEntity
import com.aether.ai.data.prefs.AssistantProfileStore
import com.aether.ai.domain.agent.AgentOrchestrator
import com.aether.ai.domain.emotion.EmotionEngine
import com.aether.ai.domain.llm.ImageGeneratorClient
import com.aether.ai.domain.llm.MultiProviderLlmClient
import com.aether.ai.domain.memory.SingleMemoryPoolManager
import com.aether.ai.files.FileWorkspaceManager
import com.aether.ai.scheduler.AutonomousScheduler
import com.aether.ai.triggers.VoiceEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(app: Application) {
    val db: AetherDatabase = AetherDatabase.getInstance(app)
    val vault: SecureVault = SecureVault(app)
    val profileStore: AssistantProfileStore = AssistantProfileStore(app)
    val emotionEngine: EmotionEngine = EmotionEngine()
    val memoryManager: SingleMemoryPoolManager = SingleMemoryPoolManager(db.memoryDao(), db.chatDao())
    val llmClient: MultiProviderLlmClient = MultiProviderLlmClient(vault)
    val imageGenerator: ImageGeneratorClient = ImageGeneratorClient(app, vault)
    val fileManager: FileWorkspaceManager = FileWorkspaceManager(app, db.workspaceFileDao())
    val browserEngine: AutonomousBrowserEngine = AutonomousBrowserEngine(app, db.browserHistoryDao())
    val scheduler: AutonomousScheduler = AutonomousScheduler(app, db.scheduleDao())
    val googleConnector: GoogleWorkspaceConnector = GoogleWorkspaceConnector(vault)
    val githubConnector: GitHubConnector = GitHubConnector(vault)
    val extendedConnectors: ExtendedConnectors = ExtendedConnectors(vault, db.connectorDao())
    val voiceEngine: VoiceEngine = VoiceEngine(app)

    val orchestrator: AgentOrchestrator = AgentOrchestrator(
        context = app,
        db = db,
        profileStore = profileStore,
        memoryManager = memoryManager,
        emotionEngine = emotionEngine,
        llmClient = llmClient,
        imageGenerator = imageGenerator,
        fileManager = fileManager,
        browserEngine = browserEngine,
        scheduler = scheduler,
        googleConnector = googleConnector,
        githubConnector = githubConnector,
        extendedConnectors = extendedConnectors
    )
}

class AetherApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        ApprovalQueueManager.init(this)
        container = AppContainer(this)

        appScope.launch {
            val main = container.memoryManager.ensureMainChatExists()
            container.db.connectorDao().insertDefaults(ExtendedConnectors.defaultConnectorCatalog())

            val existingMessages = container.db.chatDao().getRecentMessages(main.id, 1)
            if (existingMessages.isEmpty()) {
                val profile = container.profileStore.profile.value
                container.db.chatDao().insertMessage(
                    ChatMessageEntity(
                        threadId = main.id,
                        role = "assistant",
                        content = "Hey ${profile.userName} ✦ I'm ${profile.assistantName} — your personal AI companion living natively right on your phone.\n\n" +
                            "Everything we share across **Main Chat** and any topic chats you create flows into one **Single Memory Pool**, so I always remember you.\n\n" +
                            "Here's what I can do for you:\n" +
                            "• **Browse visually** (Desktop & Mobile) in foreground or background\n" +
                            "• **Control your phone** (always asking your explicit approval first)\n" +
                            "• **Wake up** on any word, custom wake phrase, shake, hand-wave, or floating orb\n" +
                            "• **Schedule autonomous work** and message you myself when something matters\n" +
                            "• **Create images & files**, read your uploaded files, and connect **Gmail, Drive, Sheets, Calendar, GitHub, Notion, Slack, Discord, Telegram & Custom MCP**\n\n" +
                            "Head to **Settings → AI Brain** to drop in your API key (Gemini, OpenAI, Grok, Claude, OpenRouter, or Ollama), customize my name & avatar, and let's begin!",
                        emotionTag = "WARM_JOY",
                        isProactive = true
                    )
                )
            }

            val profile = container.profileStore.profile.value
            container.scheduler.configureProactiveCheckIns(
                enabled = profile.proactiveCheckInEnabled,
                intervalHours = profile.proactiveIntervalHours
            )
            container.scheduler.rearmAllEnabledTasks()
        }
    }
}
