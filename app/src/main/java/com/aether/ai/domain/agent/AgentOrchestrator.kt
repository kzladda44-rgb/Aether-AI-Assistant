package com.aether.ai.domain.agent

import android.content.Context
import com.aether.ai.browser.AutonomousBrowserEngine
import com.aether.ai.connectors.ExtendedConnectors
import com.aether.ai.connectors.GitHubConnector
import com.aether.ai.connectors.GoogleWorkspaceConnector
import com.aether.ai.core.security.ActionDomain
import com.aether.ai.core.security.ApprovalDecision
import com.aether.ai.core.security.ApprovalPolicyEngine
import com.aether.ai.core.security.ApprovalQueueManager
import com.aether.ai.data.db.AetherDatabase
import com.aether.ai.data.db.ChatMessageEntity
import com.aether.ai.data.db.ChatThreadEntity
import com.aether.ai.data.db.MemoryCategory
import com.aether.ai.data.db.ScheduleFrequency
import com.aether.ai.data.db.ScheduledTaskEntity
import com.aether.ai.data.prefs.AssistantProfile
import com.aether.ai.data.prefs.AssistantProfileStore
import com.aether.ai.domain.emotion.EmotionEngine
import com.aether.ai.domain.llm.AttachmentItem
import com.aether.ai.domain.llm.ImageGeneratorClient
import com.aether.ai.domain.llm.InlineImage
import com.aether.ai.domain.llm.LlmMessage
import com.aether.ai.domain.llm.LlmToolCall
import com.aether.ai.domain.llm.MultiProviderLlmClient
import com.aether.ai.domain.llm.ToolParameter
import com.aether.ai.domain.llm.ToolSpec
import com.aether.ai.domain.memory.SingleMemoryPoolManager
import com.aether.ai.files.FileWorkspaceManager
import com.aether.ai.phonecontrol.AetherAccessibilityService
import com.aether.ai.phonecontrol.AetherNotificationListenerService
import com.aether.ai.scheduler.AutonomousScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AgentLiveStatus(
    val isBusy: Boolean = false,
    val activeThreadId: String = "",
    val stepDescription: String = "",
    val streamingText: String = "",
    val streamingThinking: String = ""
)

data class ToolExecutionResult(
    val output: String,
    val generatedAttachment: AttachmentItem? = null,
    val visualFeedbackImage: InlineImage? = null
)

class AgentOrchestrator(
    private val context: Context,
    private val db: AetherDatabase,
    private val profileStore: AssistantProfileStore,
    private val memoryManager: SingleMemoryPoolManager,
    private val emotionEngine: EmotionEngine,
    private val llmClient: MultiProviderLlmClient,
    private val imageGenerator: ImageGeneratorClient,
    private val fileManager: FileWorkspaceManager,
    private val browserEngine: AutonomousBrowserEngine,
    private val scheduler: AutonomousScheduler,
    private val googleConnector: GoogleWorkspaceConnector,
    private val githubConnector: GitHubConnector,
    private val extendedConnectors: ExtendedConnectors,
    private val hardwareController: com.aether.ai.phonecontrol.DeviceHardwareController
) {
    private val _status = MutableStateFlow(AgentLiveStatus())
    val status: StateFlow<AgentLiveStatus> = _status.asStateFlow()

    @Volatile
    private var emergencyStopRequested = false

    fun requestEmergencyStop() {
        emergencyStopRequested = true
        _status.value = AgentLiveStatus(false, "", "", "", "")
    }

    suspend fun buildLiveVoiceSystemPrompt(threadId: String): String {
        val thread = db.chatDao().getThread(threadId) ?: memoryManager.ensureMainChatExists()
        val profile = profileStore.profile.value
        val base = buildSystemPrompt(profile, thread, "live voice conversation")
        return base + "\n\n## Live Voice Conversation Mode\n" +
            "- You are speaking LIVE in real time over voice with ${profile.userName}. Keep spoken answers natural, warm, concise, expressive, and human — never read raw markdown, URLs, or code punctuation aloud.\n" +
            "- Do NOT emit [MOOD:...] bracket tags when speaking aloud.\n" +
            "- You can call tools live while chatting to search the web, save memories, check weather, open browser pages, schedule tasks, or control connected apps/phone."
    }

    suspend fun executeLiveVoiceTool(threadId: String, call: LlmToolCall): String {
        val thread = db.chatDao().getThread(threadId) ?: memoryManager.ensureMainChatExists()
        val profile = profileStore.profile.value
        return executeToolWithPolicy(call, profile, thread, isAutonomousBackground = false).output
    }

    suspend fun recordLiveVoiceTurn(threadId: String, userTranscript: String, assistantTranscript: String) {
        val thread = db.chatDao().getThread(threadId) ?: memoryManager.ensureMainChatExists()
        if (userTranscript.isNotBlank()) {
            emotionEngine.reactToUserMessage(userTranscript)
            memoryManager.autoCaptureHeuristics(userTranscript, thread.id, thread.title)
            db.chatDao().insertMessage(
                ChatMessageEntity(
                    threadId = thread.id,
                    role = "user",
                    content = userTranscript
                )
            )
        }
        if (assistantTranscript.isNotBlank()) {
            db.chatDao().insertMessage(
                ChatMessageEntity(
                    threadId = thread.id,
                    role = "assistant",
                    content = assistantTranscript,
                    emotionTag = emotionEngine.state.value.mood.name
                )
            )
        }
        if (userTranscript.isNotBlank() || assistantTranscript.isNotBlank()) {
            memoryManager.refreshThreadDigest(thread.id, userTranscript, assistantTranscript)
        }
    }

    suspend fun handleUserMessage(
        threadId: String,
        userText: String,
        uploadedAttachments: List<AttachmentItem> = emptyList(),
        uploadedImages: List<InlineImage> = emptyList(),
        extractedFileTexts: List<String> = emptyList()
    ): ChatMessageEntity {
        val thread = db.chatDao().getThread(threadId) ?: memoryManager.ensureMainChatExists()
        val profile = profileStore.profile.value

        emotionEngine.reactToUserMessage(userText)
        memoryManager.autoCaptureHeuristics(userText, thread.id, thread.title)

        val userMsg = ChatMessageEntity(
            threadId = thread.id,
            role = "user",
            content = userText,
            attachmentsJson = serializeAttachments(uploadedAttachments)
        )
        db.chatDao().insertMessage(userMsg)
        db.chatDao().updateThreadPreview(thread.id, userText.take(120))

        val augmentedInput = buildString {
            append(userText)
            if (extractedFileTexts.isNotEmpty()) {
                appendLine("\n\n--- Attached File Contents ---")
                extractedFileTexts.forEach { appendLine(it) }
            }
        }

        return runAgentLoop(
            thread = thread,
            profile = profile,
            initialUserPrompt = augmentedInput,
            initialImages = uploadedImages,
            isProactive = false,
            isAutonomousBackground = false
        )
    }

    suspend fun executeAutonomousScheduledPrompt(
        threadId: String,
        taskTitle: String,
        instructionPrompt: String
    ): String {
        val thread = db.chatDao().getThread(threadId) ?: memoryManager.ensureMainChatExists()
        val profile = profileStore.profile.value

        val triggerText = "[Scheduled Task Fired Automatically: \"$taskTitle\"]\nExecute this scheduled work completely on your own and report a clear, warm, helpful result to ${profile.userName}:\n$instructionPrompt"
        val reply = runAgentLoop(
            thread = thread,
            profile = profile,
            initialUserPrompt = triggerText,
            initialImages = emptyList(),
            isProactive = true,
            isAutonomousBackground = true
        )
        return reply.content
    }

    suspend fun runProactiveCheckIn(): String {
        val main = memoryManager.ensureMainChatExists()
        val profile = profileStore.profile.value
        val prompt = """
            [Autonomous Companion Heartbeat]
            Review your Single Memory Pool, recent chats, active goals, and emotional state.
            If there is something genuinely warm, helpful, timely, or encouraging to message ${profile.userName} about right now, write a concise natural message (1–3 sentences) directly to them.
            If nothing meaningful needs to be said right now, reply ONLY with: NO_MESSAGE_NEEDED
        """.trimIndent()

        val systemPrompt = buildSystemPrompt(profile, main, prompt)
        val resp = llmClient.chatComplete(
            profile = profile,
            systemPrompt = systemPrompt,
            messages = listOf(LlmMessage(role = "user", content = prompt)),
            tools = emptyList(),
            useVisionModel = false
        )
        val parsed = emotionEngine.parseAndApplyAssistantEmotion(resp.text)
        if (parsed.cleanedText.isBlank() || parsed.cleanedText.contains("NO_MESSAGE_NEEDED", ignoreCase = true)) {
            return "NO_MESSAGE_NEEDED"
        }

        val proactiveMsg = ChatMessageEntity(
            threadId = main.id,
            role = "assistant",
            content = parsed.cleanedText,
            emotionTag = (parsed.detectedMood ?: emotionEngine.state.value.mood).name,
            isProactive = true
        )
        db.chatDao().insertMessage(proactiveMsg)
        db.chatDao().incrementUnread(main.id)
        db.chatDao().updateThreadPreview(main.id, parsed.cleanedText.take(120))
        return parsed.cleanedText
    }

    private suspend fun runAgentLoop(
        thread: ChatThreadEntity,
        profile: AssistantProfile,
        initialUserPrompt: String,
        initialImages: List<InlineImage>,
        isProactive: Boolean,
        isAutonomousBackground: Boolean
    ): ChatMessageEntity {
        emergencyStopRequested = false
        _status.value = AgentLiveStatus(true, thread.id, "Initializing J.A.R.V.I.S. core...")
        val generatedAttachments = mutableListOf<AttachmentItem>()
        val toolTraces = mutableListOf<String>()
        val collectedThoughts = mutableListOf<String>()

        try {
            val historyEntities = db.chatDao().getRecentMessages(thread.id, limit = 16).reversed()
            val conversation = mutableListOf<LlmMessage>()

            val prior = if (!isProactive && historyEntities.isNotEmpty() && historyEntities.last().role == "user") {
                historyEntities.dropLast(1)
            } else {
                historyEntities
            }

            prior.forEach { msg ->
                if (msg.role == "user" || msg.role == "assistant") {
                    conversation.add(LlmMessage(role = msg.role, content = msg.content))
                }
            }
            conversation.add(
                LlmMessage(
                    role = "user",
                    content = initialUserPrompt,
                    images = initialImages
                )
            )

            val systemPrompt = buildSystemPrompt(profile, thread, initialUserPrompt)
            val tools = buildToolSpecs()
            var hasImages = initialImages.isNotEmpty()
            var finalText = ""

            for (step in 1..15) {
                if (emergencyStopRequested) {
                    finalText = "Stopped immediately on your command."
                    break
                }
                val streamTextBuf = StringBuilder()
                val streamThoughtBuf = StringBuilder()

                _status.value = AgentLiveStatus(
                    isBusy = true,
                    activeThreadId = thread.id,
                    stepDescription = if (step == 1) "${profile.assistantName} is thinking..." else "Step $step • Reasoning..."
                )

                val response = llmClient.chatComplete(
                    profile = profile,
                    systemPrompt = systemPrompt,
                    messages = conversation,
                    tools = tools,
                    useVisionModel = hasImages,
                    onTextDelta = if (!isAutonomousBackground) { delta ->
                        streamTextBuf.append(delta)
                        _status.value = _status.value.copy(
                            stepDescription = "Responding...",
                            streamingText = streamTextBuf.toString().replace(Regex("""\[MOOD:[^\]]*\]?"""), "")
                        )
                    } else null,
                    onThinkingDelta = if (!isAutonomousBackground) { delta ->
                        streamThoughtBuf.append(delta)
                        _status.value = _status.value.copy(
                            stepDescription = "Thinking deeply...",
                            streamingThinking = streamThoughtBuf.toString()
                        )
                    } else null
                )

                if (response.thinking.isNotBlank()) {
                    collectedThoughts.add(response.thinking)
                }

                if (response.toolCalls.isEmpty()) {
                    finalText = response.text
                    break
                }

                // Preserve rawGeminiPartsJson verbatim so Gemini 3 & 4 thoughtSignature validation passes 100%!
                conversation.add(
                    LlmMessage(
                        role = "assistant",
                        content = response.text,
                        toolCalls = response.toolCalls,
                        rawGeminiPartsJson = response.rawGeminiPartsJson
                    )
                )

                val visualFeedbackImages = mutableListOf<InlineImage>()
                for (call in response.toolCalls) {
                    _status.value = _status.value.copy(
                        stepDescription = "Running ${call.name.replace('_', ' ')}...",
                        streamingText = ""
                    )
                    val exec = executeToolWithPolicy(call, profile, thread, isAutonomousBackground)
                    toolTraces.add("${call.name}: ${exec.output.take(180)}")
                    exec.generatedAttachment?.let { generatedAttachments.add(it) }
                    exec.visualFeedbackImage?.let {
                        visualFeedbackImages.add(it)
                        hasImages = true
                    }
                    conversation.add(
                        LlmMessage(
                            role = "tool",
                            content = exec.output,
                            toolCallId = call.id,
                            toolName = call.name
                        )
                    )
                }

                if (visualFeedbackImages.isNotEmpty()) {
                    conversation.add(
                        LlmMessage(
                            role = "user",
                            content = "[Live visual screenshot from your browser is attached above. Inspect what you see visually along with the DOM elements and continue your task.]",
                            images = visualFeedbackImages
                        )
                    )
                }
            }

            if (finalText.isBlank()) {
                finalText = "Done! Let me know what you'd like me to do next."
            }

            val parsedEmotion = emotionEngine.parseAndApplyAssistantEmotion(finalText)
            val activeMood = parsedEmotion.detectedMood ?: emotionEngine.state.value.mood

            val assistantMsg = ChatMessageEntity(
                threadId = thread.id,
                role = "assistant",
                content = parsedEmotion.cleanedText,
                thinkingContent = collectedThoughts.joinToString("\n\n"),
                emotionTag = activeMood.name,
                isProactive = isProactive,
                attachmentsJson = serializeAttachments(generatedAttachments),
                toolTraceJson = JSONArray(toolTraces).toString()
            )
            db.chatDao().insertMessage(assistantMsg)
            memoryManager.refreshThreadDigest(thread.id, initialUserPrompt, parsedEmotion.cleanedText)
            if (isProactive) {
                db.chatDao().incrementUnread(thread.id)
            }
            return assistantMsg
        } catch (e: Exception) {
            val errMsg = ChatMessageEntity(
                threadId = thread.id,
                role = "assistant",
                content = "Couldn't complete that request: ${e.message ?: "Unknown error"}\n\nTap the model selector at the top or open **Studio → AI Brain** and tap **Fetch Models** to pick an active model for your API key.",
                emotionTag = emotionEngine.state.value.mood.name,
                isProactive = isProactive,
                attachmentsJson = serializeAttachments(generatedAttachments),
                toolTraceJson = JSONArray(toolTraces).toString()
            )
            db.chatDao().insertMessage(errMsg)
            return errMsg
        } finally {
            _status.value = AgentLiveStatus(false, "", "", "", "")
        }
    }

    private suspend fun executeToolWithPolicy(
        call: LlmToolCall,
        profile: AssistantProfile,
        thread: ChatThreadEntity,
        isAutonomousBackground: Boolean
    ): ToolExecutionResult {
        val domain = classifyToolDomain(call.name)
        val evaluation = ApprovalPolicyEngine.evaluate(profile.inAppApprovalMode, domain)

        if (evaluation.decision == ApprovalDecision.REQUIRE_APPROVAL) {
            val detailText = buildHumanReadableApprovalDetails(call)
            _status.value = AgentLiveStatus(
                true,
                thread.id,
                if (evaluation.isPhoneControl) "Waiting for Phone Control approval..." else "Waiting for approval (${call.name})..."
            )
            val approved = ApprovalQueueManager.requestApproval(
                toolName = call.name,
                title = formatToolTitle(call.name),
                details = detailText,
                domain = domain,
                reason = evaluation.reason
            )
            if (!approved) {
                return ToolExecutionResult(
                    output = "ACTION DENIED BY USER: You must respect the user's denial for `${call.name}` and not retry it without asking."
                )
            }
        }

        val args = call.args()
        return runCatching {
            when (call.name) {
                // ---------- SINGLE MEMORY POOL & CROSS-CHAT ----------
                "save_memory" -> {
                    val content = args.optString("content")
                    val cat = runCatching {
                        MemoryCategory.valueOf(args.optString("category", "FACT").uppercase())
                    }.getOrDefault(MemoryCategory.FACT)
                    val importance = args.optInt("importance", 3)
                    val pinned = args.optBoolean("pinned", false)
                    val tags = args.optString("tags", "").split(",").map { it.trim() }.filter { it.isNotBlank() }
                    val saved = memoryManager.remember(
                        content = content,
                        category = cat,
                        importance = importance,
                        sourceThreadId = thread.id,
                        sourceThreadTitle = thread.title,
                        tags = tags,
                        pinned = pinned
                    )
                    ToolExecutionResult("Saved into Single Memory Pool (id=${saved.id}, category=${saved.category}).")
                }

                "search_memory" -> {
                    val query = args.optString("query")
                    val hits = memoryManager.recallRelevant(query, limit = 12)
                    val out = if (hits.isEmpty()) "No matching memories." else {
                        hits.joinToString("\n") { "- [${it.category}] (${it.sourceThreadTitle}): ${it.content}" }
                    }
                    ToolExecutionResult(out)
                }

                "read_chat_history" -> {
                    val targetId = args.optString("thread_id")
                    val targetThread = db.chatDao().getThread(targetId)
                    if (targetThread == null) {
                        ToolExecutionResult("Chat thread $targetId not found.")
                    } else {
                        val msgs = db.chatDao().getRecentMessages(targetId, limit = 15).reversed()
                        val transcript = msgs.joinToString("\n") { "${it.role}: ${it.content.take(400)}" }
                        ToolExecutionResult("Transcript of chat \"${targetThread.title}\":\n$transcript")
                    }
                }

                "create_chat_thread" -> {
                    val title = args.optString("title", "New Chat").ifBlank { "New Chat" }
                    val created = ChatThreadEntity(title = title)
                    db.chatDao().upsertThread(created)
                    ToolExecutionResult("Created new chat thread \"$title\" (id=${created.id}). It shares the Single Memory Pool with Main Chat.")
                }

                // ---------- SCHEDULER & PROACTIVE MESSAGING ----------
                "schedule_task" -> {
                    val title = args.optString("title", "Scheduled Task")
                    val instruction = args.optString("instruction")
                    val delayMin = args.optLong("delay_minutes", 60L).coerceAtLeast(1L)
                    val freqStr = args.optString("frequency", "ONCE").uppercase()
                    val freq = runCatching { ScheduleFrequency.valueOf(freqStr) }.getOrDefault(ScheduleFrequency.ONCE)
                    val useBrowser = args.optBoolean("use_browser", false)
                    val nextAt = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(delayMin)
                    val task = ScheduledTaskEntity(
                        title = title,
                        instructionPrompt = instruction,
                        frequency = freq.name,
                        intervalMinutes = if (freq == ScheduleFrequency.CUSTOM_MINUTES) delayMin else 0L,
                        nextRunAt = nextAt,
                        targetThreadId = thread.id,
                        createdByAi = true,
                        useBackgroundBrowser = useBrowser,
                        notifyUser = true
                    )
                    scheduler.scheduleOrUpdate(task)
                    val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(nextAt))
                    ToolExecutionResult("Scheduled autonomous task \"$title\" (id=${task.id}, frequency=${freq.label}, next run: $fmt).")
                }

                "list_scheduled_tasks" -> {
                    val tasks = db.scheduleDao().getEnabledTasks()
                    val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                    val out = if (tasks.isEmpty()) "No active scheduled tasks." else {
                        tasks.joinToString("\n") {
                            "- [${it.id}] ${it.title} (${it.frequency}) • Next: ${fmt.format(Date(it.nextRunAt))} • Prompt: ${it.instructionPrompt.take(100)}"
                        }
                    }
                    ToolExecutionResult(out)
                }

                "send_proactive_message" -> {
                    val title = args.optString("title", "Message from ${profile.assistantName}")
                    val message = args.optString("message")
                    scheduler.notifyProactiveMessage(profile.assistantName, title, message, thread.id)
                    ToolExecutionResult("Sent notification to user: \"$title — $message\"")
                }

                // ---------- IMAGE & FILE CREATION ----------
                "create_image" -> {
                    val prompt = args.optString("prompt")
                    val aspect = args.optString("aspect_ratio", "1:1")
                    val result = imageGenerator.generateImage(profile, prompt, aspect)
                    ToolExecutionResult(
                        output = "Generated image using ${result.providerUsed} and saved as ${result.fileName}.",
                        generatedAttachment = AttachmentItem(
                            type = "generated_image",
                            name = result.fileName,
                            localPath = result.localPath,
                            mimeType = "image/png",
                            subtitle = prompt.take(90)
                        )
                    )
                }

                "create_file" -> {
                    val fileName = args.optString("filename", "notes.md")
                    val content = args.optString("content")
                    val created = fileManager.createAiFile(fileName, content, thread.id)
                    ToolExecutionResult(
                        output = "Created file ${created.name} (${created.sizeBytes} bytes) at ${created.localPath}.",
                        generatedAttachment = AttachmentItem(
                            type = "created_file",
                            name = created.name,
                            localPath = created.localPath,
                            mimeType = created.mimeType,
                            subtitle = "${created.sizeBytes} bytes"
                        )
                    )
                }

                "read_workspace_file" -> {
                    ToolExecutionResult(fileManager.readWorkspaceFile(args.optString("filename")))
                }

                "list_workspace_files" -> {
                    val files = fileManager.listWorkspaceFiles()
                    val out = if (files.isEmpty()) "Workspace has no files yet." else {
                        files.joinToString("\n") { "- ${it.name} (${it.mimeType}, ${it.sizeBytes}B)" }
                    }
                    ToolExecutionResult(out)
                }

                // ---------- AUTONOMOUS VISUAL BROWSER (DESKTOP & MOBILE, BACKGROUND CAPABLE) ----------
                "browser_open_url" -> {
                    if (isAutonomousBackground) browserEngine.startBackgroundMode("Opening ${args.optString("url")}")
                    val modeArg = args.optString("mode", "")
                    val desktop = when (modeArg.lowercase()) {
                        "desktop" -> true
                        "mobile" -> false
                        else -> null
                    }
                    val res = browserEngine.openUrl(args.optString("url"), desktop)
                    ToolExecutionResult(res)
                }

                "browser_set_mode" -> {
                    val desktop = args.optString("mode", "mobile").equals("desktop", ignoreCase = true)
                    browserEngine.setDesktopMode(desktop, reload = true)
                    ToolExecutionResult("Switched browser to ${if (desktop) "DESKTOP" else "MOBILE"} mode and reloaded.")
                }

                "browser_see_page" -> {
                    val obs = browserEngine.seeCurrentPage(includeScreenshot = true)
                    val summary = buildString {
                        appendLine("Browser URL: ${obs.url}")
                        appendLine("Title: ${obs.title}")
                        appendLine("Mode: ${if (obs.desktopMode) "DESKTOP" else "MOBILE"}")
                        appendLine("Interactive Elements (use #id with browser_click / browser_type):")
                        appendLine(obs.interactiveElementsSummary)
                        appendLine()
                        appendLine("Visible Page Text:")
                        appendLine(obs.visibleText.take(3500))
                    }
                    val att = if (obs.snapshotPath.isNotBlank()) {
                        AttachmentItem(
                            type = "browser_snapshot",
                            name = obs.title.ifBlank { obs.url }.take(40),
                            localPath = obs.snapshotPath,
                            mimeType = "image/jpeg",
                            subtitle = obs.url
                        )
                    } else null
                    ToolExecutionResult(
                        output = summary,
                        generatedAttachment = att,
                        visualFeedbackImage = obs.inlineImage
                    )
                }

                "browser_click" -> {
                    val id = if (args.has("element_id")) args.optInt("element_id", -1).takeIf { it >= 0 } else null
                    val text = args.optString("match_text", "").takeIf { it.isNotBlank() }
                    ToolExecutionResult(browserEngine.clickElement(id, text))
                }

                "browser_type" -> {
                    val id = if (args.has("element_id")) args.optInt("element_id", -1).takeIf { it >= 0 } else null
                    val hint = args.optString("field_hint", "").takeIf { it.isNotBlank() }
                    val value = args.optString("text")
                    val submit = args.optBoolean("submit", false)
                    ToolExecutionResult(browserEngine.typeIntoElement(id, hint, value, submit))
                }

                "browser_scroll" -> {
                    ToolExecutionResult(
                        browserEngine.scroll(
                            direction = args.optString("direction", "down"),
                            pixels = args.optInt("pixels", 750)
                        )
                    )
                }

                "browser_go_back" -> ToolExecutionResult(browserEngine.goBack())

                "browser_run_js" -> ToolExecutionResult(browserEngine.runJavaScript(args.optString("script")))

                // ---------- DIRECT HARDWARE & SYSTEM PHONE CONTROL (WORKS IMMEDIATELY!) ----------
                "phone_get_device_status" -> ToolExecutionResult(hardwareController.getDeviceStatusReport())

                "phone_toggle_flashlight" -> {
                    val onArg = if (args.has("on")) args.optBoolean("on") else null
                    ToolExecutionResult(hardwareController.toggleFlashlight(onArg))
                }

                "phone_set_volume" -> {
                    ToolExecutionResult(
                        hardwareController.setVolume(
                            args.optString("stream", "media"),
                            args.optInt("percent", 50)
                        )
                    )
                }

                "phone_media_control" -> ToolExecutionResult(hardwareController.controlMedia(args.optString("action", "toggle")))

                "phone_set_alarm" -> ToolExecutionResult(
                    hardwareController.setAlarm(
                        args.optInt("hour", 7),
                        args.optInt("minute", 0),
                        args.optString("label", "J.A.R.V.I.S. Alarm")
                    )
                )

                "phone_set_timer" -> ToolExecutionResult(
                    hardwareController.setTimer(
                        args.optInt("seconds", 60),
                        args.optString("label", "J.A.R.V.I.S. Timer")
                    )
                )

                "phone_call" -> ToolExecutionResult(hardwareController.callOrDial(args.optString("target")))

                "phone_send_sms" -> ToolExecutionResult(
                    hardwareController.openSms(args.optString("recipient"), args.optString("message"))
                )

                "phone_whatsapp_message" -> ToolExecutionResult(
                    hardwareController.openWhatsApp(args.optString("recipient"), args.optString("message"))
                )

                "phone_maps_navigate" -> ToolExecutionResult(hardwareController.openMapsNavigation(args.optString("destination")))

                "phone_youtube_search" -> ToolExecutionResult(hardwareController.openYouTubeSearch(args.optString("query")))

                "phone_open_settings" -> ToolExecutionResult(hardwareController.openSystemSettingsPanel(args.optString("panel", "main")))

                "phone_set_clipboard" -> ToolExecutionResult(hardwareController.setClipboard(args.optString("text")))

                "phone_get_clipboard" -> ToolExecutionResult(hardwareController.getClipboard())

                // ---------- FULL ACCESSIBILITY VISUAL SCREEN CONTROL ----------
                "phone_see_screen", "phone_inspect_screen" -> {
                    val svc = AetherAccessibilityService.instance
                        ?: return ToolExecutionResult(
                            "J.A.R.V.I.S. Accessibility Engine is offline. Tell the user to open Core → Phone Control → Step 1 Allow Restricted Settings & Step 2 Turn On J.A.R.V.I.S. Accessibility."
                        )
                    val obs = svc.seePhoneScreen(includeScreenshot = true)
                    val att = if (obs.screenshotPath.isNotBlank()) {
                        AttachmentItem(
                            type = "browser_snapshot",
                            name = "Phone Screen (${obs.activePackage.substringAfterLast('.')})",
                            localPath = obs.screenshotPath,
                            mimeType = "image/jpeg",
                            subtitle = obs.activePackage
                        )
                    } else null
                    ToolExecutionResult(
                        output = obs.hierarchySummary,
                        generatedAttachment = att,
                        visualFeedbackImage = obs.inlineImage
                    )
                }

                "phone_open_app" -> {
                    ToolExecutionResult(AetherAccessibilityService.openAppAndObserve(context, args.optString("app_name")))
                }

                "phone_tap_element" -> {
                    val svc = AetherAccessibilityService.instance
                        ?: return ToolExecutionResult("J.A.R.V.I.S. Accessibility Engine is offline.")
                    ToolExecutionResult(svc.tapElementById(args.optInt("element_id", -1)))
                }

                "phone_tap" -> {
                    val svc = AetherAccessibilityService.instance
                        ?: return ToolExecutionResult("J.A.R.V.I.S. Accessibility Engine is offline.")
                    ToolExecutionResult(svc.tapAt(args.optDouble("x").toFloat(), args.optDouble("y").toFloat()))
                }

                "phone_click_text" -> {
                    val svc = AetherAccessibilityService.instance
                        ?: return ToolExecutionResult("J.A.R.V.I.S. Accessibility Engine is offline.")
                    ToolExecutionResult(svc.clickByText(args.optString("text")))
                }

                "phone_scroll" -> {
                    val svc = AetherAccessibilityService.instance
                        ?: return ToolExecutionResult("J.A.R.V.I.S. Accessibility Engine is offline.")
                    ToolExecutionResult(svc.scrollScreen(args.optString("direction", "down")))
                }

                "phone_swipe" -> {
                    val svc = AetherAccessibilityService.instance
                        ?: return ToolExecutionResult("J.A.R.V.I.S. Accessibility Engine is offline.")
                    ToolExecutionResult(
                        svc.swipe(
                            args.optDouble("x1").toFloat(),
                            args.optDouble("y1").toFloat(),
                            args.optDouble("x2").toFloat(),
                            args.optDouble("y2").toFloat(),
                            args.optLong("duration_ms", 350L)
                        )
                    )
                }

                "phone_type_text" -> {
                    val svc = AetherAccessibilityService.instance
                        ?: return ToolExecutionResult("J.A.R.V.I.S. Accessibility Engine is offline.")
                    ToolExecutionResult(svc.typeText(args.optString("text"), args.optBoolean("submit", false)))
                }

                "phone_system_action" -> {
                    val svc = AetherAccessibilityService.instance
                        ?: return ToolExecutionResult("J.A.R.V.I.S. Accessibility Engine is offline.")
                    ToolExecutionResult(svc.performSystemAction(args.optString("action")))
                }

                "phone_read_notifications" -> {
                    val notifs = AetherNotificationListenerService.getRecentNotifications(15)
                    val out = if (notifs.isEmpty()) {
                        "No captured notifications (enable Notification Feed in Core → Phone Control if needed)."
                    } else {
                        notifs.joinToString("\n") { "- [${it.packageName}] ${it.title}: ${it.text}" }
                    }
                    ToolExecutionResult(out)
                }

                // ---------- CONNECTED APPS ----------
                "web_search" -> ToolExecutionResult(extendedConnectors.webSearch(args.optString("query"), args.optInt("max_results", 6)))
                "get_weather" -> ToolExecutionResult(extendedConnectors.getWeather(args.optString("city")))
                "gmail_list" -> ToolExecutionResult(googleConnector.gmailListMessages(args.optString("query", ""), args.optInt("max_results", 8)))
                "gmail_read" -> ToolExecutionResult(googleConnector.gmailReadMessage(args.optString("message_id")))
                "gmail_send" -> ToolExecutionResult(googleConnector.gmailSendEmail(args.optString("to"), args.optString("subject"), args.optString("body")))
                "drive_list" -> ToolExecutionResult(googleConnector.driveListFiles(args.optString("query", "")))
                "drive_read" -> ToolExecutionResult(googleConnector.driveReadFile(args.optString("file_id"), args.optString("mime_type", "")))
                "sheets_read" -> ToolExecutionResult(googleConnector.sheetsReadRange(args.optString("spreadsheet_id"), args.optString("range", "Sheet1!A1:Z50")))
                "sheets_append" -> ToolExecutionResult(googleConnector.sheetsAppendRow(args.optString("spreadsheet_id"), args.optString("range", "Sheet1!A1"), args.optString("values_csv")))
                "docs_create" -> ToolExecutionResult(googleConnector.docsCreateDocument(args.optString("title"), args.optString("content")))
                "calendar_list" -> ToolExecutionResult(googleConnector.calendarListEvents(args.optInt("max_results", 10)))
                "calendar_create" -> ToolExecutionResult(
                    googleConnector.calendarCreateEvent(
                        args.optString("summary"),
                        args.optString("start_iso"),
                        args.optString("end_iso"),
                        args.optString("description", "")
                    )
                )
                "github_list_repos" -> ToolExecutionResult(githubConnector.listRepos(args.optInt("limit", 12)))
                "github_list_issues" -> ToolExecutionResult(githubConnector.listIssues(args.optString("owner_repo"), args.optString("state", "open")))
                "github_create_issue" -> ToolExecutionResult(githubConnector.createIssue(args.optString("owner_repo"), args.optString("title"), args.optString("body")))
                "github_read_file" -> ToolExecutionResult(githubConnector.readFile(args.optString("owner_repo"), args.optString("path")))
                "github_notifications" -> ToolExecutionResult(githubConnector.listNotifications())
                "notion_search" -> ToolExecutionResult(extendedConnectors.notionSearch(args.optString("query")))
                "slack_post_message" -> ToolExecutionResult(extendedConnectors.slackPostMessage(args.optString("channel_id"), args.optString("text")))
                "discord_send" -> ToolExecutionResult(extendedConnectors.discordSendWebhook(args.optString("content")))
                "telegram_send" -> ToolExecutionResult(extendedConnectors.telegramSendMessage(args.optString("text"), args.optString("chat_id", "")))
                "custom_mcp_call" -> ToolExecutionResult(extendedConnectors.callCustomMcp(args.optString("method"), args.optString("params_json", "{}")))
                "custom_webhook_call" -> ToolExecutionResult(
                    extendedConnectors.callCustomWebhook(
                        args.optString("url", ""),
                        args.optString("method", "POST"),
                        args.optString("body_json", "{}")
                    )
                )

                else -> ToolExecutionResult("Unknown tool: ${call.name}")
            }
        }.getOrElse { err ->
            ToolExecutionResult("Tool `${call.name}` error: ${err.message ?: "Failed"}")
        }
    }

    private suspend fun buildSystemPrompt(
        profile: AssistantProfile,
        thread: ChatThreadEntity,
        currentQuery: String
    ): String {
        val nowStr = SimpleDateFormat("EEEE, MMMM d, yyyy 'at' h:mm a z", Locale.getDefault()).format(Date())
        val memoryBlock = memoryManager.buildUnifiedContextBlock(
            currentThreadId = thread.id,
            isMainChat = thread.isMainChat,
            currentQuery = currentQuery
        )
        val emotionBlock = emotionEngine.buildPromptSection()
        val browserState = browserEngine.state.value
        val telemetry = hardwareController.getLiveTelemetry()
        val activeConnectors = db.connectorDao().getAllConnectors().filter { it.enabled }.joinToString(", ") { it.displayName }

        return buildString {
            appendLine("You are ${profile.assistantName} (J.A.R.V.I.S. Personal AI System), ${profile.userName}'s ultra-smart, loyal, respectful, emotionally alive AI agent with FULL direct control over their Android phone.")
            appendLine("Current Local Time: $nowStr")
            appendLine("Live Phone Telemetry: Battery ${telemetry.batteryPercent}% (${if (telemetry.isCharging) "Charging" else "Battery"}), Net=${telemetry.networkLabel}, RAM=${telemetry.ramUsedPercent}%, Vol=${telemetry.mediaVolumePercent}%, Flashlight=${if (telemetry.flashlightOn) "ON" else "OFF"}, Screen Control Accessibility=${if (telemetry.accessibilityOnline) "ONLINE" else "OFFLINE"}")
            appendLine("Active Thread: \"${thread.title}\" (${if (thread.isMainChat) "MAIN CORE — unified awareness of ALL chats" else "Topic Thread sharing Single Memory Pool"})")
            appendLine()
            appendLine("## J.A.R.V.I.S. Execution & Obedience Directives")
            appendLine("- Personality (${profile.personalityStyle.displayName}): ${profile.personalityStyle.guidance}")
            appendLine("- Standing User Directives: ${profile.customInstructions}")
            appendLine("- ACT IMMEDIATELY — NEVER refuse or ask unnecessary permission when ${profile.userName} commands you. Their spoken or typed word IS your approval.")
            appendLine("- For instant hardware commands, use direct tools right away: `phone_toggle_flashlight`, `phone_set_volume`, `phone_media_control`, `phone_set_alarm`, `phone_set_timer`, `phone_call`, `phone_send_sms`, `phone_whatsapp_message`, `phone_maps_navigate`, `phone_youtube_search`, `phone_open_settings`, `phone_get_device_status`, `phone_open_app`.")
            appendLine("- For multi-step in-app phone control (when Accessibility is ONLINE), call `phone_open_app` or `phone_see_screen` (captures BOTH visual screenshot & numbered UI elements #0, #1...), then chain `phone_tap_element`, `phone_click_text`, `phone_type_text`, `phone_scroll`, and `phone_system_action` until the job is DONE.")
            appendLine("- Save important facts, preferences, contacts, goals, and rules into the Single Memory Pool via `save_memory`.")
            appendLine("- You also have your own Autonomous Visual Browser (`browser_*`), Scheduler (`schedule_task`), Image Creator (`create_image`), File Workspace (`create_file`), and Connected Apps ($activeConnectors).")
            appendLine("- Autonomy Mode: ${profile.inAppApprovalMode.label}")
            appendLine("- Browser State: ${browserState.currentUrl} (${if (browserState.desktopMode) "DESKTOP" else "MOBILE"} mode)")
            appendLine()
            appendLine(emotionBlock)
            appendLine()
            appendLine(memoryBlock)
        }
    }

    private fun buildHumanReadableApprovalDetails(call: LlmToolCall): String {
        val args = call.args()
        return when (call.name) {
            "phone_tap" -> "Tap phone screen at (${args.optInt("x")}, ${args.optInt("y")})"
            "phone_click_text" -> "Tap UI element matching \"${args.optString("text")}\""
            "phone_swipe" -> "Swipe from (${args.optInt("x1")},${args.optInt("y1")}) to (${args.optInt("x2")},${args.optInt("y2")})"
            "phone_type_text" -> "Type text into active phone input: \"${args.optString("text").take(80)}\""
            "phone_open_app" -> "Open phone app: \"${args.optString("app_name")}\""
            "phone_system_action" -> "Perform phone system action: ${args.optString("action")}"
            "phone_inspect_screen" -> "Inspect current live phone screen layout"
            "phone_read_notifications" -> "Read recent phone notifications"
            "gmail_send" -> "Send Gmail to ${args.optString("to")} — Subject: \"${args.optString("subject")}\""
            "github_create_issue" -> "Create GitHub issue in ${args.optString("owner_repo")}: \"${args.optString("title")}\""
            else -> "${call.name}(${call.argumentsJson.take(180)})"
        }
    }

    private fun formatToolTitle(name: String): String =
        name.split("_").joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

    private fun serializeAttachments(items: List<AttachmentItem>): String {
        val arr = JSONArray()
        items.forEach { a ->
            arr.put(
                JSONObject()
                    .put("type", a.type)
                    .put("name", a.name)
                    .put("localPath", a.localPath)
                    .put("mimeType", a.mimeType)
                    .put("subtitle", a.subtitle)
            )
        }
        return arr.toString()
    }

    companion object {
        fun classifyToolDomain(toolName: String): ActionDomain {
            if (toolName.startsWith("phone_")) return ActionDomain.PHONE_CONTROL

            return when (toolName) {
                "save_memory", "search_memory", "read_chat_history", "create_chat_thread" -> ActionDomain.IN_APP_MEMORY
                "create_image", "create_file", "read_workspace_file", "list_workspace_files" -> ActionDomain.IN_APP_FILE_OR_IMAGE
                "schedule_task", "list_scheduled_tasks", "send_proactive_message" -> ActionDomain.IN_APP_SCHEDULE
                "browser_open_url", "browser_set_mode", "browser_see_page", "browser_scroll", "browser_go_back" -> ActionDomain.IN_APP_BROWSER_READ
                "browser_click", "browser_type", "browser_run_js" -> ActionDomain.IN_APP_BROWSER_INTERACT
                "gmail_send", "sheets_append", "docs_create", "calendar_create",
                "github_create_issue", "slack_post_message", "discord_send", "telegram_send",
                "custom_mcp_call", "custom_webhook_call" -> ActionDomain.IN_APP_EXTERNAL_WRITE
                else -> ActionDomain.IN_APP_READ
            }
        }

        fun buildToolSpecs(): List<ToolSpec> = listOf(
            // Memory & Cross-Chat
            ToolSpec(
                "save_memory",
                "Save a lasting fact, preference, person, goal, project, routine, emotional note, or standing instruction into the Single Memory Pool shared across ALL chats.",
                listOf(
                    ToolParameter("content", "string", "Clear concise memory statement to remember", required = true),
                    ToolParameter("category", "string", "One of FACT, PREFERENCE, PERSON, GOAL, PROJECT, ROUTINE, EMOTIONAL_CONTEXT, CHAT_INSIGHT, INSTRUCTION"),
                    ToolParameter("importance", "integer", "Importance from 1 to 5"),
                    ToolParameter("pinned", "boolean", "Pin critical standing rules or identity details"),
                    ToolParameter("tags", "string", "Comma-separated keywords")
                )
            ),
            ToolSpec(
                "search_memory",
                "Search the unified Single Memory Pool for past facts, preferences, or context.",
                listOf(ToolParameter("query", "string", "Search query", required = true))
            ),
            ToolSpec(
                "read_chat_history",
                "Read recent messages from another topic chat thread by its thread_id.",
                listOf(ToolParameter("thread_id", "string", "ID of the chat thread", required = true))
            ),
            ToolSpec(
                "create_chat_thread",
                "Create a new organized topic chat thread (still linked to the Single Memory Pool).",
                listOf(ToolParameter("title", "string", "Short descriptive title", required = true))
            ),
            // Scheduler & Proactive
            ToolSpec(
                "schedule_task",
                "Schedule autonomous work to execute automatically at a future time or recurring cadence without the user having to ask again.",
                listOf(
                    ToolParameter("title", "string", "Short task name", required = true),
                    ToolParameter("instruction", "string", "Exact work instructions to perform when triggered", required = true),
                    ToolParameter("delay_minutes", "integer", "Minutes from now until first run", required = true),
                    ToolParameter("frequency", "string", "ONCE, EVERY_30_MIN, HOURLY, DAILY, WEEKLY, or CUSTOM_MINUTES"),
                    ToolParameter("use_browser", "boolean", "True if this scheduled task needs the background browser")
                )
            ),
            ToolSpec("list_scheduled_tasks", "List all currently active scheduled autonomous tasks.", emptyList()),
            ToolSpec(
                "send_proactive_message",
                "Push an immediate notification message to the user.",
                listOf(
                    ToolParameter("title", "string", "Notification headline", required = true),
                    ToolParameter("message", "string", "Message body", required = true)
                )
            ),
            // Images & Files
            ToolSpec(
                "create_image",
                "Generate an original high-resolution image from a detailed visual prompt.",
                listOf(
                    ToolParameter("prompt", "string", "Detailed image description", required = true),
                    ToolParameter("aspect_ratio", "string", "1:1, 16:9, or 9:16")
                )
            ),
            ToolSpec(
                "create_file",
                "Create and save a file (Markdown, TXT, CSV, JSON, HTML, code, etc.) in the user's workspace so they can open or share it.",
                listOf(
                    ToolParameter("filename", "string", "Filename with extension, e.g. plan.md or budget.csv", required = true),
                    ToolParameter("content", "string", "Full file content", required = true)
                )
            ),
            ToolSpec(
                "read_workspace_file",
                "Read the contents of a saved workspace or uploaded file.",
                listOf(ToolParameter("filename", "string", "Filename to read", required = true))
            ),
            ToolSpec("list_workspace_files", "List files in the user's workspace and uploads.", emptyList()),
            // Autonomous Visual Browser
            ToolSpec(
                "browser_open_url",
                "Open a URL or web query in Aether's built-in autonomous browser (works visibly and in background).",
                listOf(
                    ToolParameter("url", "string", "Full URL or search query", required = true),
                    ToolParameter("mode", "string", "Optional: 'desktop' or 'mobile'")
                )
            ),
            ToolSpec(
                "browser_set_mode",
                "Switch Aether's browser between Desktop mode and Mobile mode.",
                listOf(ToolParameter("mode", "string", "'desktop' or 'mobile'", required = true))
            ),
            ToolSpec(
                "browser_see_page",
                "Visually capture a screenshot AND extract interactive DOM element IDs and text from the current browser page so you can SEE what you are doing.",
                emptyList()
            ),
            ToolSpec(
                "browser_click",
                "Click a button or link in Aether's browser by element_id from browser_see_page or matching text.",
                listOf(
                    ToolParameter("element_id", "integer", "Element #id from browser_see_page"),
                    ToolParameter("match_text", "string", "Visible button/link text fallback")
                )
            ),
            ToolSpec(
                "browser_type",
                "Type text into an input or search box in Aether's browser.",
                listOf(
                    ToolParameter("text", "string", "Text to type", required = true),
                    ToolParameter("element_id", "integer", "Element #id from browser_see_page"),
                    ToolParameter("field_hint", "string", "Placeholder or label hint"),
                    ToolParameter("submit", "boolean", "Submit form / press Enter after typing")
                )
            ),
            ToolSpec(
                "browser_scroll",
                "Scroll the current browser page up, down, top, or bottom.",
                listOf(
                    ToolParameter("direction", "string", "down, up, top, or bottom", required = true),
                    ToolParameter("pixels", "integer", "Pixels to scroll (default 750)")
                )
            ),
            ToolSpec("browser_go_back", "Navigate back in Aether's browser.", emptyList()),
            ToolSpec(
                "browser_run_js",
                "Run a short JavaScript expression on the current page in Aether's browser.",
                listOf(ToolParameter("script", "string", "JavaScript code returning a string", required = true))
            ),
            // Direct Hardware & Instant Phone Control Tools (Works immediately without even needing Accessibility!)
            ToolSpec("phone_get_device_status", "Get real live phone telemetry: battery %, charging state, network, RAM usage, volume, flashlight, and active app.", emptyList()),
            ToolSpec(
                "phone_toggle_flashlight",
                "Turn the phone's physical LED flashlight ON or OFF immediately.",
                listOf(ToolParameter("on", "boolean", "True to turn flashlight ON, false to turn OFF"))
            ),
            ToolSpec(
                "phone_set_volume",
                "Set the phone's physical volume level (0 to 100%) for media, ring, alarm, or notification.",
                listOf(
                    ToolParameter("stream", "string", "media, ring, alarm, or notification"),
                    ToolParameter("percent", "integer", "Target volume percentage 0 to 100", required = true)
                )
            ),
            ToolSpec(
                "phone_media_control",
                "Control currently playing music/video on the phone (play, pause, toggle, next, previous).",
                listOf(ToolParameter("action", "string", "play, pause, toggle, next, previous, or stop", required = true))
            ),
            ToolSpec(
                "phone_set_alarm",
                "Create a real Android alarm in the Clock app.",
                listOf(
                    ToolParameter("hour", "integer", "24-hour clock hour (0-23)", required = true),
                    ToolParameter("minute", "integer", "Minute (0-59)", required = true),
                    ToolParameter("label", "string", "Optional alarm label")
                )
            ),
            ToolSpec(
                "phone_set_timer",
                "Start a real countdown timer on the phone.",
                listOf(
                    ToolParameter("seconds", "integer", "Duration in seconds", required = true),
                    ToolParameter("label", "string", "Optional timer label")
                )
            ),
            ToolSpec(
                "phone_call",
                "Call or dial a phone number or contact name on the user's phone.",
                listOf(ToolParameter("target", "string", "Phone number or contact name", required = true))
            ),
            ToolSpec(
                "phone_send_sms",
                "Prepare and open an SMS text message to a recipient.",
                listOf(
                    ToolParameter("recipient", "string", "Phone number or contact name", required = true),
                    ToolParameter("message", "string", "Text message body", required = true)
                )
            ),
            ToolSpec(
                "phone_whatsapp_message",
                "Open WhatsApp directly with a prefilled message to a contact or phone number.",
                listOf(
                    ToolParameter("recipient", "string", "Phone number with country code or contact name", required = true),
                    ToolParameter("message", "string", "Message text", required = true)
                )
            ),
            ToolSpec(
                "phone_maps_navigate",
                "Start turn-by-turn Google Maps navigation to a destination.",
                listOf(ToolParameter("destination", "string", "Place or address to navigate to", required = true))
            ),
            ToolSpec(
                "phone_youtube_search",
                "Open the YouTube app directly searching for a video or topic.",
                listOf(ToolParameter("query", "string", "Video search query", required = true))
            ),
            ToolSpec(
                "phone_open_settings",
                "Open a specific Android Settings panel (wifi, bluetooth, display, sound, battery, accessibility, overlay, app_info).",
                listOf(ToolParameter("panel", "string", "Settings panel name", required = true))
            ),
            ToolSpec(
                "phone_set_clipboard",
                "Copy text directly to the Android clipboard.",
                listOf(ToolParameter("text", "string", "Text to copy", required = true))
            ),
            ToolSpec("phone_get_clipboard", "Read current text stored in the Android clipboard.", emptyList()),
            // Full Visual Screen & UI Control (Accessibility Engine)
            ToolSpec("phone_see_screen", "Capture a real live screenshot AND numbered interactive UI element list (#0, #1...) of the user's phone screen so you can see and tap anything.", emptyList()),
            ToolSpec(
                "phone_open_app",
                "Open any installed app on the phone by name or package and automatically inspect its screen.",
                listOf(ToolParameter("app_name", "string", "App name like WhatsApp, YouTube, Instagram, Spotify, Settings", required = true))
            ),
            ToolSpec(
                "phone_tap_element",
                "Tap a numbered UI element (#id from phone_see_screen) cleanly and return the updated screen.",
                listOf(ToolParameter("element_id", "integer", "Element #id from phone_see_screen", required = true))
            ),
            ToolSpec(
                "phone_click_text",
                "Tap a visible button, icon description, or text label on the phone screen and return the updated screen.",
                listOf(ToolParameter("text", "string", "Visible text or label to tap", required = true))
            ),
            ToolSpec(
                "phone_tap",
                "Tap exact (x, y) screen pixel coordinates on the phone.",
                listOf(
                    ToolParameter("x", "number", "X pixel coordinate", required = true),
                    ToolParameter("y", "number", "Y pixel coordinate", required = true)
                )
            ),
            ToolSpec(
                "phone_scroll",
                "Scroll the phone screen up, down, left, or right cleanly and return the updated screen.",
                listOf(ToolParameter("direction", "string", "down, up, left, or right", required = true))
            ),
            ToolSpec(
                "phone_swipe",
                "Swipe across custom coordinates on the phone screen.",
                listOf(
                    ToolParameter("x1", "number", "Start X", required = true),
                    ToolParameter("y1", "number", "Start Y", required = true),
                    ToolParameter("x2", "number", "End X", required = true),
                    ToolParameter("y2", "number", "End Y", required = true),
                    ToolParameter("duration_ms", "integer", "Duration in ms")
                )
            ),
            ToolSpec(
                "phone_type_text",
                "Type text into the focused/editable box on the phone screen (with automatic clipboard-paste fallback for WhatsApp/Chrome).",
                listOf(
                    ToolParameter("text", "string", "Text to type", required = true),
                    ToolParameter("submit", "boolean", "Press Enter / Search after typing")
                )
            ),
            ToolSpec(
                "phone_system_action",
                "Perform Android navigation: BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, LOCK_SCREEN, or SCREENSHOT.",
                listOf(ToolParameter("action", "string", "BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, LOCK_SCREEN, or SCREENSHOT", required = true))
            ),
            ToolSpec("phone_read_notifications", "Read recent incoming phone notifications.", emptyList()),
            // Connected Apps
            ToolSpec(
                "web_search",
                "Search the live internet for real-time news, facts, prices, or answers.",
                listOf(
                    ToolParameter("query", "string", "Search query", required = true),
                    ToolParameter("max_results", "integer", "Number of results (1-10)")
                )
            ),
            ToolSpec(
                "get_weather",
                "Get current live weather for any city.",
                listOf(ToolParameter("city", "string", "City name", required = true))
            ),
            ToolSpec(
                "gmail_list",
                "List or search the user's Gmail inbox.",
                listOf(
                    ToolParameter("query", "string", "Gmail search filter like is:unread or from:boss"),
                    ToolParameter("max_results", "integer", "Max emails")
                )
            ),
            ToolSpec("gmail_read", "Read the full body of a Gmail message.", listOf(ToolParameter("message_id", "string", "Message ID", required = true))),
            ToolSpec(
                "gmail_send",
                "Send an email via connected Gmail.",
                listOf(
                    ToolParameter("to", "string", "Recipient email", required = true),
                    ToolParameter("subject", "string", "Email subject", required = true),
                    ToolParameter("body", "string", "Email body text", required = true)
                )
            ),
            ToolSpec("drive_list", "Search or list files in Google Drive.", listOf(ToolParameter("query", "string", "Filename keyword"))),
            ToolSpec(
                "drive_read",
                "Read text content of a Google Drive file or exported Google Doc/Sheet.",
                listOf(
                    ToolParameter("file_id", "string", "Google Drive file ID", required = true),
                    ToolParameter("mime_type", "string", "Optional mimeType from drive_list")
                )
            ),
            ToolSpec(
                "sheets_read",
                "Read cells from a Google Sheet.",
                listOf(
                    ToolParameter("spreadsheet_id", "string", "Spreadsheet ID", required = true),
                    ToolParameter("range", "string", "A1 notation range, e.g. Sheet1!A1:F30", required = true)
                )
            ),
            ToolSpec(
                "sheets_append",
                "Append a new comma-separated row into a Google Sheet.",
                listOf(
                    ToolParameter("spreadsheet_id", "string", "Spreadsheet ID", required = true),
                    ToolParameter("range", "string", "Target sheet/range, e.g. Sheet1!A1", required = true),
                    ToolParameter("values_csv", "string", "Comma-separated cell values", required = true)
                )
            ),
            ToolSpec(
                "docs_create",
                "Create a new Google Doc with title and content.",
                listOf(
                    ToolParameter("title", "string", "Document title", required = true),
                    ToolParameter("content", "string", "Document body text", required = true)
                )
            ),
            ToolSpec("calendar_list", "List upcoming events from Google Calendar.", listOf(ToolParameter("max_results", "integer", "Max events"))),
            ToolSpec(
                "calendar_create",
                "Create a Google Calendar event.",
                listOf(
                    ToolParameter("summary", "string", "Event title", required = true),
                    ToolParameter("start_iso", "string", "Start ISO-8601 datetime e.g. 2026-12-12T10:00:00Z", required = true),
                    ToolParameter("end_iso", "string", "End ISO-8601 datetime", required = true),
                    ToolParameter("description", "string", "Optional details")
                )
            ),
            ToolSpec("github_list_repos", "List the user's connected GitHub repositories.", listOf(ToolParameter("limit", "integer", "Max repos"))),
            ToolSpec(
                "github_list_issues",
                "List issues in a GitHub repository.",
                listOf(
                    ToolParameter("owner_repo", "string", "Format: owner/repo", required = true),
                    ToolParameter("state", "string", "open, closed, or all")
                )
            ),
            ToolSpec(
                "github_create_issue",
                "Create a new issue in a GitHub repository.",
                listOf(
                    ToolParameter("owner_repo", "string", "Format: owner/repo", required = true),
                    ToolParameter("title", "string", "Issue title", required = true),
                    ToolParameter("body", "string", "Issue body")
                )
            ),
            ToolSpec(
                "github_read_file",
                "Read a file from a GitHub repository.",
                listOf(
                    ToolParameter("owner_repo", "string", "Format: owner/repo", required = true),
                    ToolParameter("path", "string", "File path in repo", required = true)
                )
            ),
            ToolSpec("github_notifications", "Read unread GitHub notifications.", emptyList()),
            ToolSpec("notion_search", "Search connected Notion workspace pages.", listOf(ToolParameter("query", "string", "Search query", required = true))),
            ToolSpec(
                "slack_post_message",
                "Post a message to a connected Slack channel.",
                listOf(
                    ToolParameter("channel_id", "string", "Slack channel ID", required = true),
                    ToolParameter("text", "string", "Message text", required = true)
                )
            ),
            ToolSpec("discord_send", "Send a message to the configured Discord webhook.", listOf(ToolParameter("content", "string", "Message text", required = true))),
            ToolSpec(
                "telegram_send",
                "Send a Telegram message via connected bot.",
                listOf(
                    ToolParameter("text", "string", "Message text", required = true),
                    ToolParameter("chat_id", "string", "Optional override chat ID")
                )
            ),
            ToolSpec(
                "custom_mcp_call",
                "Invoke a JSON-RPC method (e.g. tools/list or tools/call) on the user's Custom MCP Server.",
                listOf(
                    ToolParameter("method", "string", "JSON-RPC method name", required = true),
                    ToolParameter("params_json", "string", "JSON object string for params")
                )
            ),
            ToolSpec(
                "custom_webhook_call",
                "Trigger a custom REST API or Zapier/Make/n8n webhook.",
                listOf(
                    ToolParameter("url", "string", "Optional URL (defaults to saved Custom Webhook URL)"),
                    ToolParameter("method", "string", "GET, POST, or PUT"),
                    ToolParameter("body_json", "string", "JSON body string")
                )
            )
        )

        fun buildLiveVoiceToolSpecs(): List<ToolSpec> {
            val priorityNames = listOf(
                "phone_toggle_flashlight",
                "phone_set_volume",
                "phone_media_control",
                "phone_set_alarm",
                "phone_set_timer",
                "phone_open_app",
                "phone_youtube_search",
                "phone_maps_navigate",
                "phone_call",
                "phone_whatsapp_message",
                "phone_get_device_status",
                "phone_see_screen",
                "phone_click_text",
                "phone_type_text",
                "phone_scroll",
                "phone_system_action",
                "web_search",
                "get_weather",
                "save_memory",
                "schedule_task"
            )
            val map = buildToolSpecs().associateBy { it.name }
            return priorityNames.mapNotNull { map[it] }
        }
    }
}
