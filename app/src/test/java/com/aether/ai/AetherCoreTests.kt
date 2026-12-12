package com.aether.ai

import com.aether.ai.browser.AutonomousBrowserEngine
import com.aether.ai.core.security.ActionDomain
import com.aether.ai.core.security.ApprovalDecision
import com.aether.ai.core.security.ApprovalPolicyEngine
import com.aether.ai.core.security.InAppApprovalMode
import com.aether.ai.data.db.MemoryEntryEntity
import com.aether.ai.data.db.ScheduleFrequency
import com.aether.ai.data.prefs.AiProvider
import com.aether.ai.domain.agent.AgentOrchestrator
import com.aether.ai.domain.emotion.EmotionEngine
import com.aether.ai.domain.emotion.EmotionMood
import com.aether.ai.domain.llm.LlmMessage
import com.aether.ai.domain.llm.LlmToolCall
import com.aether.ai.domain.llm.ModelCatalogClient
import com.aether.ai.domain.llm.MultiProviderLlmClient
import com.aether.ai.domain.llm.ThinkingLevel
import com.aether.ai.domain.llm.ToolSpec
import com.aether.ai.domain.memory.SingleMemoryPoolManager
import com.aether.ai.scheduler.AutonomousScheduler
import com.aether.ai.triggers.GeminiLiveSessionManager
import com.aether.ai.triggers.VoiceEngine
import com.aether.ai.triggers.WakeWordAndGestureService
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AetherCoreTests {

    @Test
    fun fullAutonomyApprovesPhoneControlAndAlwaysAskGatesIt() {
        val noApproval = ApprovalPolicyEngine.evaluate(InAppApprovalMode.NO_APPROVAL, ActionDomain.PHONE_CONTROL)
        assertEquals(ApprovalDecision.AUTO_APPROVE, noApproval.decision)
        assertTrue(noApproval.isPhoneControl)

        val balanced = ApprovalPolicyEngine.evaluate(InAppApprovalMode.FEW_APPROVAL, ActionDomain.PHONE_CONTROL)
        assertEquals(ApprovalDecision.AUTO_APPROVE, balanced.decision)
        assertTrue(balanced.isPhoneControl)

        val alwaysAsk = ApprovalPolicyEngine.evaluate(InAppApprovalMode.ALWAYS_REQUIRE_APPROVAL, ActionDomain.PHONE_CONTROL)
        assertEquals(ApprovalDecision.REQUIRE_APPROVAL, alwaysAsk.decision)
        assertTrue(alwaysAsk.isPhoneControl)
    }

    @Test
    fun allPhoneToolsClassifyAsPhoneControlDomain() {
        val phoneTools = listOf(
            "phone_get_device_status", "phone_toggle_flashlight", "phone_set_volume",
            "phone_media_control", "phone_set_alarm", "phone_set_timer", "phone_call",
            "phone_send_sms", "phone_whatsapp_message", "phone_maps_navigate",
            "phone_youtube_search", "phone_open_settings", "phone_set_clipboard",
            "phone_get_clipboard", "phone_see_screen", "phone_inspect_screen",
            "phone_open_app", "phone_tap_element", "phone_tap", "phone_click_text",
            "phone_scroll", "phone_swipe", "phone_type_text", "phone_system_action",
            "phone_read_notifications"
        )
        phoneTools.forEach { tool ->
            assertEquals(ActionDomain.PHONE_CONTROL, AgentOrchestrator.classifyToolDomain(tool))
        }
    }

    @Test
    fun liveVoiceToolsPrioritizeInstantPhoneControlAndVision() {
        val names = AgentOrchestrator.buildLiveVoiceToolSpecs().map { it.name }.toSet()
        assertTrue("phone_toggle_flashlight" in names)
        assertTrue("phone_set_volume" in names)
        assertTrue("phone_open_app" in names)
        assertTrue("phone_see_screen" in names)
        assertTrue("phone_youtube_search" in names)
        assertTrue("phone_maps_navigate" in names)
        assertTrue("web_search" in names)
        assertTrue("save_memory" in names)
    }

    @Test
    fun inAppPermissionModesBehaveCorrectly() {
        assertEquals(ApprovalDecision.AUTO_APPROVE, ApprovalPolicyEngine.evaluate(InAppApprovalMode.NO_APPROVAL, ActionDomain.IN_APP_EXTERNAL_WRITE).decision)
        assertEquals(ApprovalDecision.AUTO_APPROVE, ApprovalPolicyEngine.evaluate(InAppApprovalMode.FEW_APPROVAL, ActionDomain.IN_APP_READ).decision)
        assertEquals(ApprovalDecision.REQUIRE_APPROVAL, ApprovalPolicyEngine.evaluate(InAppApprovalMode.FEW_APPROVAL, ActionDomain.IN_APP_EXTERNAL_WRITE).decision)
        assertEquals(ApprovalDecision.REQUIRE_APPROVAL, ApprovalPolicyEngine.evaluate(InAppApprovalMode.ALWAYS_REQUIRE_APPROVAL, ActionDomain.IN_APP_READ).decision)
    }

    @Test
    fun geminiPreservesThoughtSignatureAndMergesConsecutiveToolTurns() {
        val rawModelParts = JSONArray().put(
            JSONObject()
                .put("functionCall", JSONObject().put("name", "web_search").put("args", JSONObject().put("query", "weather")))
                .put("thoughtSignature", "SIG_GEMINI_3_XYZ")
        ).put(
            JSONObject()
                .put("functionCall", JSONObject().put("name", "list_scheduled_tasks").put("args", JSONObject()))
        ).toString()

        val messages = listOf(
            LlmMessage(role = "user", content = "Search weather and list my tasks"),
            LlmMessage(
                role = "assistant",
                content = "",
                toolCalls = listOf(
                    LlmToolCall("c1", "web_search", """{"query":"weather"}""", "SIG_GEMINI_3_XYZ"),
                    LlmToolCall("c2", "list_scheduled_tasks", "{}")
                ),
                rawGeminiPartsJson = rawModelParts
            ),
            LlmMessage(role = "tool", content = "Sunny 25C", toolCallId = "c1", toolName = "web_search"),
            LlmMessage(role = "tool", content = "No tasks", toolCallId = "c2", toolName = "list_scheduled_tasks")
        )

        val contents = MultiProviderLlmClient.buildGeminiContents(messages)
        // Must be strictly 3 alternating turns: user -> model -> user (both functionResponses merged!)
        assertEquals(3, contents.length())
        assertEquals("user", contents.getJSONObject(0).getString("role"))
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        assertEquals("SIG_GEMINI_3_XYZ", contents.getJSONObject(1).getJSONArray("parts").getJSONObject(0).getString("thoughtSignature"))
        assertEquals("user", contents.getJSONObject(2).getString("role"))
        assertEquals(2, contents.getJSONObject(2).getJSONArray("parts").length())
    }

    @Test
    fun geminiThinkingConfigMatches2026ModelFamilies() {
        val g4 = MultiProviderLlmClient.buildGeminiThinkingConfig("gemini-4-carbon", ThinkingLevel.XHIGH)
        assertNotNull(g4)
        assertEquals("XHIGH", g4!!.getString("thinkingLevel"))

        val g3 = MultiProviderLlmClient.buildGeminiThinkingConfig("gemini-3.8-flash", ThinkingLevel.XHIGH)
        assertNotNull(g3)
        assertEquals("HIGH", g3!!.getString("thinkingLevel"))

        val g25 = MultiProviderLlmClient.buildGeminiThinkingConfig("gemini-2.5-pro", ThinkingLevel.LOW)
        assertNotNull(g25)
        assertEquals(1024, g25!!.getInt("thinkingBudget"))
    }

    @Test
    fun geminiLiveSetupPayloadOmitsEmptyToolParamsAndEnablesAudioAndTranscription() {
        val zeroParamTool = ToolSpec("list_scheduled_tasks", "List active tasks", emptyList())
        val setup = GeminiLiveSessionManager.buildSetupJson(
            modelId = "gemini-4-live",
            voiceName = "Charon",
            thinkingLevel = ThinkingLevel.MEDIUM,
            systemInstruction = "You are Jarvis.",
            tools = listOf(zeroParamTool)
        ).getJSONObject("setup")

        assertEquals("models/gemini-4-live", setup.getString("model"))
        val genCfg = setup.getJSONObject("generationConfig")
        assertEquals("AUDIO", genCfg.getJSONArray("responseModalities").getString(0))
        assertEquals("Charon", genCfg.getJSONObject("speechConfig").getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName"))
        assertEquals("MEDIUM", genCfg.getJSONObject("thinkingConfig").getString("thinkingLevel"))
        assertTrue(setup.has("inputAudioTranscription"))
        assertTrue(setup.has("outputAudioTranscription"))

        val decl = setup.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations").getJSONObject(0)
        assertFalse("0-param tool must NOT send empty parameters object", decl.has("parameters"))
        assertEquals("NON_BLOCKING", decl.getString("behavior"))
    }

    @Test
    fun modelCatalogInfersThinkingLevelsProperly() {
        val g4Levels = ModelCatalogClient.inferThinkingLevels(AiProvider.GEMINI, "gemini-4-neon", true)
        assertTrue(ThinkingLevel.XHIGH in g4Levels)
        val g3Levels = ModelCatalogClient.inferThinkingLevels(AiProvider.GEMINI, "gemini-3.8-flash", true)
        assertTrue(ThinkingLevel.HIGH in g3Levels)
        assertFalse(ThinkingLevel.XHIGH in g3Levels)
    }

    @Test
    fun neuralTtsStripsRiffWavHeaderCleanly() {
        val fakeWav = ByteArray(64)
        fakeWav[0] = 'R'.code.toByte()
        fakeWav[1] = 'I'.code.toByte()
        fakeWav[2] = 'F'.code.toByte()
        fakeWav[3] = 'F'.code.toByte()
        val stripped = VoiceEngine.stripWavHeaderIfPresent(fakeWav)
        assertEquals(20, stripped.size)
    }

    @Test
    fun singleMemoryPoolRanksPinnedAndRelevantEntriesHighest() {
        val now = System.currentTimeMillis()
        val m1 = MemoryEntryEntity(content = "User likes dark coffee in the morning", importance = 2, updatedAt = now - 5_000_000)
        val m2 = MemoryEntryEntity(content = "User is building an Android Kotlin AI assistant app", importance = 5, pinned = true, updatedAt = now)
        val ranked = SingleMemoryPoolManager.rankMemories(listOf(m1, m2), "help with android kotlin app", now)
        assertEquals(m2.id, ranked.first().id)
    }

    @Test
    fun emotionEngineReactsEmpatheticallyAndParsesMoodTags() {
        val engine = EmotionEngine()
        engine.reactToUserMessage("I had a really hard day and feel overwhelmed")
        assertEquals(EmotionMood.CARING, engine.state.value.mood)

        val parsed = engine.parseAndApplyAssistantEmotion("I'm right here with you! [MOOD:PROUD|Proud of your courage today]")
        assertEquals("I'm right here with you!", parsed.cleanedText)
        assertEquals(EmotionMood.PROUD, parsed.detectedMood)
    }

    @Test
    fun wakeWordMatcherSupportsAnyWordAndCustomPhrases() {
        assertEquals("check my email", WakeWordAndGestureService.extractWakeCommand("check my email", true, "hey aether", "Aether"))
        assertEquals("open youtube", WakeWordAndGestureService.extractWakeCommand("Hey Jarvis, open youtube", false, "hey jarvis", "Jarvis"))
        assertNull(WakeWordAndGestureService.extractWakeCommand("just talking casually", false, "hey jarvis", "Jarvis"))
    }

    @Test
    fun browserNormalizeUrlAndSchedulerWork() {
        assertEquals("https://github.com", AutonomousBrowserEngine.normalizeUrl("github.com"))
        val base = 1_700_000_000_000L
        assertNull(AutonomousScheduler.computeNextRunAt(ScheduleFrequency.ONCE, 0, base))
        assertEquals(base + 3_600_000L, AutonomousScheduler.computeNextRunAt(ScheduleFrequency.HOURLY, 0, base))
    }
}
