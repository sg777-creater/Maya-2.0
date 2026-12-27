package com.example

import com.example.data.model.ActionResult
import com.example.data.model.ActionStatus
import com.example.data.model.ActionType
import com.example.data.model.DeviceContextSnapshot
import com.example.data.model.MayaTone
import com.example.data.model.MayaVoices
import com.example.data.model.MemoryCategory
import com.example.data.model.MemoryNote
import com.example.data.model.ScreenSnapshot
import com.example.data.model.UserProfile
import com.example.domain.DefaultActionExecutor
import com.example.domain.InMemoryScreenContextProvider
import com.example.domain.MayaPersonaEngine
import com.example.domain.SafetyPolicyGuard
import com.example.service.MayaVoiceSpeaker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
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

    @Before
    fun reset() {
        MayaPersonaEngine.resetMemoryForTests()
    }

    @Test
    fun `seven distinct female voices are configured in hindi only`() {
        assertEquals(7, MayaVoices.ALL.size)
        assertEquals(7, MayaVoices.ALL.map { it.name }.distinct().size)
        assertEquals(7, MayaVoices.ALL.map { it.pitch }.distinct().size)
        assertTrue(MayaVoices.ALL.all { it.preferredLocales.first() == "hi-IN" })
        assertTrue(MayaVoices.ALL.all { it.pitch in 0.85f..1.25f })
        assertTrue(MayaVoices.ALL.all { it.speechRate in 0.88f..1.12f })
    }

    @Test
    fun `hi tum kaun ho and how are you produce distinct natural non-robotic replies`() {
        val r1 = MayaPersonaEngine.buildProposedAction("hi", profile, memories, emptyList(), null).mayaCommentary
        val r2 = MayaPersonaEngine.buildProposedAction("tum kaun ho", profile, memories, emptyList(), null).mayaCommentary
        val r3 = MayaPersonaEngine.buildProposedAction("how are you", profile, memories, emptyList(), null).mayaCommentary

        assertNotEquals(r1, r2)
        assertNotEquals(r2, r3)
        assertNotEquals(r1, r3)
        assertFalse(r1.contains("Sun rahi hoon dost! Bola:"))
        assertFalse(r2.contains("Sun rahi hoon dost! Bola:"))
        assertFalse(r3.contains("Sun rahi hoon dost! Bola:"))
    }

    @Test
    fun `devanagari hindi live talk commands trigger real intents and battery info`() {
        val device = DeviceContextSnapshot("9:15 PM", "26 December 2026", "Saturday", 21, 18, false)
        val batteryReply = MayaPersonaEngine.buildProposedAction("बैटरी कितनी है", profile, memories, emptyList(), null, device).mayaCommentary
        assertTrue(batteryReply.contains("18 प्रतिशत"))

        val openAction = MayaPersonaEngine.buildProposedAction("वॉट्सऐप खोलो", profile, memories, emptyList(), null)
        assertEquals(ActionType.OPEN_APP, openAction.type)
        assertEquals("com.whatsapp", openAction.targetApp)

        val waAction = MayaPersonaEngine.buildProposedAction("मम्मी को वॉट्सऐप पर रिप्लाई भेजो चाय के लिए", profile, memories, emptyList(), null)
        assertEquals(ActionType.SEND_WHATSAPP_REPLY, waAction.type)
        assertEquals("Mom", waAction.targetRecipient)
        assertTrue(waAction.draftText.contains("चाय"))
    }

    @Test
    fun `hindi tts normalizer converts tech words and strips markdown`() {
        val normalized = MayaVoiceSpeaker.normalizeForHindiTts("Hello **Maya**! WhatsApp battery 18% — YouTube pause?")
        assertTrue(normalized.contains("माया"))
        assertTrue(normalized.contains("वॉट्सऐप"))
        assertTrue(normalized.contains("बैटरी"))
        assertTrue(normalized.contains("18 प्रतिशत"))
        assertTrue(normalized.contains("यूट्यूब"))
        assertFalse(normalized.contains("*"))
    }

    @Test
    fun `self echo detector rejects maya own recent speech and allows fresh user input`() {
        val spoken = listOf("हाँ जी, मैं यहीं हूँ तुम्हारे साथ। बताओ किस बात ने परेशान किया है?")
        assertTrue(MayaVoiceSpeaker.matchesRecentSpeech("बताओ किस बात ने परेशान किया है", spoken))
        assertTrue(MayaVoiceSpeaker.matchesRecentSpeech("मैं यहीं हूँ तुम्हारे साथ", spoken))
        assertFalse(MayaVoiceSpeaker.matchesRecentSpeech("आज ऑफिस में बहुत काम था यार", spoken))
        assertFalse(MayaVoiceSpeaker.matchesRecentSpeech("यूट्यूब खोलो", spoken))
    }

    @Test
    fun `emotional mind senses sadness and continues same thread on follow up`() {
        val first = MayaPersonaEngine.buildProposedAction("आज बहुत उदास हूँ यार दिल टूट गया", profile, memories, emptyList(), null).mayaCommentary
        val followUp = MayaPersonaEngine.buildProposedAction("हाँ यार", profile, memories, emptyList(), null).mayaCommentary
        assertNotEquals(first, followUp)
        assertTrue(first.length > 15)
        assertTrue(followUp.length > 15)
    }

    @Test
    fun `battery question reports real device battery percentage`() {
        val device = DeviceContextSnapshot("9:15 PM", "26 December 2026", "Saturday", 21, 18, false)
        val reply = MayaPersonaEngine.buildProposedAction("battery kitni hai", profile, memories, emptyList(), null, device).mayaCommentary
        assertTrue(reply.contains("18 प्रतिशत") || reply.contains("18%"))
    }

    @Test
    fun `open whatsapp triggers OPEN_APP action`() {
        var openedTarget: String? = null
        val executor = DefaultActionExecutor(onOpenApp = { openedTarget = it; true })
        val action = MayaPersonaEngine.buildProposedAction("WhatsApp kholo", profile, memories, emptyList(), null)
        assertEquals(ActionType.OPEN_APP, action.type)
        val result = executor.execute(action, autonomousMode = false, killSwitchActive = false)
        assertTrue(result is ActionResult.Executed)
        assertEquals("com.whatsapp", openedTarget)
    }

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
        assertTrue(capturedText?.contains("चाय") == true || capturedText?.contains("chai", ignoreCase = true) == true)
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
    fun `screen context provider stores and clears snapshots`() {
        val provider = InMemoryScreenContextProvider()
        val snap = ScreenSnapshot("com.whatsapp", "WhatsApp", "Arjun", "Hey!", "Test")
        provider.updateSnapshot(snap)
        assertEquals("Arjun", provider.latestSnapshot()?.senderName)
        provider.clear()
        assertEquals(null, provider.latestSnapshot())
    }

    @Test
    fun `four distinct gemini ai modes resolve safely with smart_ai fallback`() {
        val modes = com.example.data.model.MayaAiMode.entries
        assertEquals(4, modes.size)
        assertEquals(4, modes.map { it.id }.distinct().size)
        assertEquals(4, modes.map { it.label }.distinct().size)
        assertTrue(modes.all { it.systemBehavior.isNotBlank() })
        assertEquals(com.example.data.model.MayaAiMode.SMART_AI, com.example.data.model.MayaAiMode.fromId("unknown_id"))
        assertEquals(com.example.data.model.MayaAiMode.STUDY_TUTOR, com.example.data.model.MayaAiMode.fromId("study_tutor"))
    }
}
