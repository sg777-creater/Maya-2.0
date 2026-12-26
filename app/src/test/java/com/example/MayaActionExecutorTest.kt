package com.example

import com.example.data.model.ActionResult
import com.example.data.model.ActionStatus
import com.example.data.model.ActionType
import com.example.data.model.MayaTone
import com.example.data.model.MemoryCategory
import com.example.data.model.MemoryNote
import com.example.data.model.ScreenSnapshot
import com.example.data.model.UserProfile
import com.example.domain.DefaultActionExecutor
import com.example.domain.InMemoryScreenContextProvider
import com.example.domain.MayaPersonaEngine
import com.example.domain.SafetyPolicyGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MayaActionExecutorTest {

    private val profile = UserProfile(
        id = "user-1",
        displayName = "Angad",
        preferredTone = MayaTone.HINGLISH_WARM.apiValue,
    )

    private val memories = listOf(
        MemoryNote(
            id = "m1",
            category = MemoryCategory.PEOPLE.apiValue,
            content = "Mom loves adrak chai when I get home.",
            updatedAt = "2026-12-25T10:00:00Z",
        ),
    )

    @Test
    fun `kill switch blocks whatsapp reply before execution`() {
        var sent = false
        val executor = DefaultActionExecutor(
            safetyGuard = SafetyPolicyGuard(),
            onSendWhatsAppReply = { _, _ -> sent = true; true },
        )
        val action = MayaPersonaEngine.buildProposedAction(
            utterance = "Maya reply to Arjun on WhatsApp saying 10 min late",
            profile = profile,
            memories = memories,
            rules = emptyList(),
            screenContext = null,
        )

        val result = executor.execute(action, autonomousMode = true, killSwitchActive = true)
        assertTrue(result is ActionResult.Blocked)
        assertEquals(ActionStatus.BLOCKED_BY_KILLSWITCH, (result as ActionResult.Blocked).logStatus)
        assertFalse("WhatsApp callback must not run when kill switch is on", sent)
    }

    @Test
    fun `whatsapp reply requires confirmation sheet when autonomous mode is off`() {
        val executor = DefaultActionExecutor(SafetyPolicyGuard())
        val action = MayaPersonaEngine.buildProposedAction(
            utterance = "Maya send WhatsApp message to Arjun saying I'm late",
            profile = profile,
            memories = memories,
            rules = emptyList(),
            screenContext = ScreenSnapshot(
                appPackage = "com.whatsapp",
                appLabel = "WhatsApp",
                senderName = "Arjun",
                visibleText = "Where are you bro?",
                capturedVia = "NotificationListener",
            ),
        )

        assertEquals(ActionType.SEND_WHATSAPP_REPLY, action.type)
        val result = executor.execute(action, autonomousMode = false, killSwitchActive = false)
        assertTrue(result is ActionResult.NeedsApproval)
    }

    @Test
    fun `autonomous mode allows whatsapp action without confirmation dialog`() {
        var sent = false
        val executor = DefaultActionExecutor(
            safetyGuard = SafetyPolicyGuard(),
            onSendWhatsAppReply = { _, _ -> sent = true; true },
        )
        val action = MayaPersonaEngine.buildProposedAction(
            utterance = "Maya reply to Arjun on WhatsApp saying 10 min late",
            profile = profile,
            memories = memories,
            rules = emptyList(),
            screenContext = null,
        )
        val result = executor.execute(action, autonomousMode = true, killSwitchActive = false)
        assertTrue(result is ActionResult.Executed)
        assertTrue(sent)
    }

    @Test
    fun `approved whatsapp action invokes send callback`() {
        var capturedRecipient: String? = null
        var capturedText: String? = null
        val executor = DefaultActionExecutor(
            onSendWhatsAppReply = { r, t ->
                capturedRecipient = r
                capturedText = t
                true
            },
        )
        val action = MayaPersonaEngine.buildProposedAction(
            utterance = "Maya Mom ko WhatsApp reply karo about chai",
            profile = profile,
            memories = memories,
            rules = emptyList(),
            screenContext = null,
        )

        val result = executor.runApproved(action, killSwitchActive = false)
        assertTrue(result is ActionResult.Executed)
        assertEquals("Mom", capturedRecipient)
        assertTrue(capturedText?.contains("chai", ignoreCase = true) == true)
    }

    @Test
    fun `save memory executes directly without confirmation dialog`() {
        val executor = DefaultActionExecutor(SafetyPolicyGuard())
        val action = MayaPersonaEngine.buildProposedAction(
            utterance = "Maya remember that I prefer black coffee in mornings",
            profile = profile,
            memories = memories,
            rules = emptyList(),
            screenContext = null,
        )
        assertEquals(ActionType.SAVE_MEMORY, action.type)
        val result = executor.execute(action, autonomousMode = false, killSwitchActive = false)
        assertTrue(result is ActionResult.Executed)
    }

    @Test
    fun `safety policy guard blocks external send when kill switch active even if approved`() {
        val guard = SafetyPolicyGuard()
        val action = MayaPersonaEngine.buildProposedAction(
            utterance = "Maya reply to Arjun on WhatsApp",
            profile = profile,
            memories = memories,
            rules = emptyList(),
            screenContext = null,
        )
        assertFalse(guard.evaluate(action, autonomousMode = true, killSwitchActive = true, userApproved = true))
        assertTrue(guard.evaluate(action, autonomousMode = false, killSwitchActive = false, userApproved = true))
    }

    @Test
    fun `screen context provider stores and clears snapshots`() {
        val provider = InMemoryScreenContextProvider()
        val snap = ScreenSnapshot("com.whatsapp", "WhatsApp", "Arjun", "Hey!", "Test")
        provider.updateSnapshot(snap)
        assertEquals("Arjun", provider.latestSnapshot()?.senderName)
        provider.clear()
        assertEquals(null, provider.latestSnapshot())
    }
}
