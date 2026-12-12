package com.aether.ai

import android.app.Application
import com.aether.ai.browser.AutonomousBrowserEngine
import com.aether.ai.connectors.ExtendedConnectors
import com.aether.ai.connectors.GitHubConnector
import com.aether.ai.connectors.GoogleWorkspaceConnector
import com.aether.ai.core.security.ApprovalQueueManager
import com.aether.ai.core.security.SecureVault
import com.aether.ai.data.db.AetherDatabase
import com.aether.ai.data.prefs.AssistantProfileStore
import com.aether.ai.domain.agent.AgentOrchestrator
import com.aether.ai.domain.emotion.EmotionEngine
import com.aether.ai.domain.llm.ImageGeneratorClient
import com.aether.ai.domain.llm.ModelCatalogClient
import com.aether.ai.domain.llm.MultiProviderLlmClient
import com.aether.ai.domain.memory.SingleMemoryPoolManager
import com.aether.ai.files.FileWorkspaceManager
import com.aether.ai.scheduler.AutonomousScheduler
import com.aether.ai.triggers.GeminiLiveSessionManager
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
    val modelCatalogClient: ModelCatalogClient = ModelCatalogClient()
    val llmClient: MultiProviderLlmClient = MultiProviderLlmClient(vault)
    val imageGenerator: ImageGeneratorClient = ImageGeneratorClient(app, vault)
    val fileManager: FileWorkspaceManager = FileWorkspaceManager(app, db.workspaceFileDao())
    val browserEngine: AutonomousBrowserEngine = AutonomousBrowserEngine(app, db.browserHistoryDao())
    val scheduler: AutonomousScheduler = AutonomousScheduler(app, db.scheduleDao())
    val googleConnector: GoogleWorkspaceConnector = GoogleWorkspaceConnector(vault)
    val githubConnector: GitHubConnector = GitHubConnector(vault)
    val extendedConnectors: ExtendedConnectors = ExtendedConnectors(vault, db.connectorDao())
    val voiceEngine: VoiceEngine = VoiceEngine(app, vault)
    val liveSessionManager: GeminiLiveSessionManager = GeminiLiveSessionManager(app)
    val hardwareController: com.aether.ai.phonecontrol.DeviceHardwareController =
        com.aether.ai.phonecontrol.DeviceHardwareController(app)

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
        extendedConnectors = extendedConnectors,
        hardwareController = hardwareController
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
            container.memoryManager.ensureMainChatExists()
            container.db.connectorDao().insertDefaults(ExtendedConnectors.defaultConnectorCatalog())

            val profile = container.profileStore.profile.value
            container.scheduler.configureProactiveCheckIns(
                enabled = profile.proactiveCheckInEnabled,
                intervalHours = profile.proactiveIntervalHours
            )
            container.scheduler.rearmAllEnabledTasks()
        }
    }
}
