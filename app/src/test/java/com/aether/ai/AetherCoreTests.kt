package com.aether.ai

import com.aether.ai.browser.AutonomousBrowserEngine
import com.aether.ai.core.security.ActionDomain
import com.aether.ai.core.security.ApprovalDecision
import com.aether.ai.core.security.ApprovalPolicyEngine
import com.aether.ai.core.security.InAppApprovalMode
import com.aether.ai.data.db.MemoryEntryEntity
import com.aether.ai.data.db.ScheduleFrequency
import com.aether.ai.domain.agent.AgentOrchestrator
import com.aether.ai.domain.emotion.EmotionEngine
import com.aether.ai.domain.emotion.EmotionMood
import com.aether.ai.domain.llm.MultiProviderLlmClient
import com.aether.ai.domain.memory.SingleMemoryPoolManager
import com.aether.ai.scheduler.AutonomousScheduler
import com.aether.ai.triggers.WakeWordAndGestureService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AetherCoreTests {

    @Test
    fun phoneControlAlwaysRequiresApprovalUnderEveryInAppMode() {
        for (mode in InAppApprovalMode.entries) {
            val result = ApprovalPolicyEngine.evaluate(mode, ActionDomain.PHONE_CONTROL)
            assertEquals(
                "Phone control MUST always require approval even in $mode",
                ApprovalDecision.REQUIRE_APPROVAL,
                result.decision
            )
            assertTrue(result.isPhoneControl)
        }
    }

    @Test
    fun allPhoneToolsClassifyAsPhoneControlDomain() {
        val phoneTools = listOf(
            "phone_inspect_screen",
            "phone_open_app",
            "phone_tap",
            "phone_click_text",
            "phone_swipe",
            "phone_type_text",
            "phone_system_action",
            "phone_read_notifications"
        )
        phoneTools.forEach { tool ->
            assertEquals(ActionDomain.PHONE_CONTROL, AgentOrchestrator.classifyToolDomain(tool))
        }
    }

    @Test
    fun inAppPermissionModesBehaveCorrectly() {
        // No Approval auto-approves in-app actions (never phone control)
        assertEquals(
            ApprovalDecision.AUTO_APPROVE,
            ApprovalPolicyEngine.evaluate(InAppApprovalMode.NO_APPROVAL, ActionDomain.IN_APP_EXTERNAL_WRITE).decision
        )
        assertEquals(
            ApprovalDecision.AUTO_APPROVE,
            ApprovalPolicyEngine.evaluate(InAppApprovalMode.NO_APPROVAL, ActionDomain.IN_APP_BROWSER_INTERACT).decision
        )

        // Few Approval auto-approves safe reads/memory/files/scheduling, gates external writes
        assertEquals(
            ApprovalDecision.AUTO_APPROVE,
            ApprovalPolicyEngine.evaluate(InAppApprovalMode.FEW_APPROVAL, ActionDomain.IN_APP_READ).decision
        )
        assertEquals(
            ApprovalDecision.AUTO_APPROVE,
            ApprovalPolicyEngine.evaluate(InAppApprovalMode.FEW_APPROVAL, ActionDomain.IN_APP_FILE_OR_IMAGE).decision
        )
        assertEquals(
            ApprovalDecision.REQUIRE_APPROVAL,
            ApprovalPolicyEngine.evaluate(InAppApprovalMode.FEW_APPROVAL, ActionDomain.IN_APP_EXTERNAL_WRITE).decision
        )
        assertEquals(
            ApprovalDecision.REQUIRE_APPROVAL,
            ApprovalPolicyEngine.evaluate(InAppApprovalMode.FEW_APPROVAL, ActionDomain.IN_APP_BROWSER_INTERACT).decision
        )

        // Always Require Approval gates everything
        assertEquals(
            ApprovalDecision.REQUIRE_APPROVAL,
            ApprovalPolicyEngine.evaluate(InAppApprovalMode.ALWAYS_REQUIRE_APPROVAL, ActionDomain.IN_APP_READ).decision
        )
    }

    @Test
    fun singleMemoryPoolRanksPinnedAndRelevantEntriesHighest() {
        val now = System.currentTimeMillis()
        val m1 = MemoryEntryEntity(content = "User likes dark coffee in the morning", importance = 2, updatedAt = now - 5_000_000)
        val m2 = MemoryEntryEntity(content = "User is building an Android Kotlin AI assistant app", importance = 5, pinned = true, updatedAt = now)
        val m3 = MemoryEntryEntity(content = "User's favorite GitHub repo is Aether-AI-Assistant", importance = 4, updatedAt = now)

        val ranked = SingleMemoryPoolManager.rankMemories(listOf(m1, m2, m3), "help with android kotlin app", now)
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
        assertEquals(EmotionMood.PROUD, engine.state.value.mood)
        assertEquals("Proud of your courage today", engine.state.value.feelingNote)
    }

    @Test
    fun wakeWordMatcherSupportsAnyWordAndCustomPhrases() {
        // Wake on ANY word mode
        assertEquals(
            "check my email",
            WakeWordAndGestureService.extractWakeCommand(
                spoken = "check my email",
                wakeOnAnyWord = true,
                customWakeWordsCsv = "hey aether",
                assistantName = "Aether"
            )
        )

        // Custom wake word mode
        assertEquals(
            "open youtube",
            WakeWordAndGestureService.extractWakeCommand(
                spoken = "Hey Nova, open youtube",
                wakeOnAnyWord = false,
                customWakeWordsCsv = "hey nova, wake up",
                assistantName = "Nova"
            )
        )
        assertNull(
            WakeWordAndGestureService.extractWakeCommand(
                spoken = "just chatting casually",
                wakeOnAnyWord = false,
                customWakeWordsCsv = "hey nova",
                assistantName = "Nova"
            )
        )
    }

    @Test
    fun browserNormalizeUrlAndThinkBlockExtractionWork() {
        assertEquals("https://github.com", AutonomousBrowserEngine.normalizeUrl("github.com"))
        assertTrue(AutonomousBrowserEngine.normalizeUrl("best android phones 2026").startsWith("https://duckduckgo.com/?q="))

        val (clean, thought) = MultiProviderLlmClient.extractThinkBlocks("<think>Plan step 1 and 2</think>\nHere is your answer!")
        assertEquals("Here is your answer!", clean)
        assertEquals("Plan step 1 and 2", thought)
    }

    @Test
    fun schedulerComputesNextRunsProperly() {
        val base = 1_700_000_000_000L
        assertNull(AutonomousScheduler.computeNextRunAt(ScheduleFrequency.ONCE, 0, base))
        assertNotNull(AutonomousScheduler.computeNextRunAt(ScheduleFrequency.DAILY, 0, base))
        assertEquals(base + 3_600_000L, AutonomousScheduler.computeNextRunAt(ScheduleFrequency.HOURLY, 0, base))
    }
}
