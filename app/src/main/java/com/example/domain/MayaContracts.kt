package com.example.domain

import com.example.data.model.ActionResult
import com.example.data.model.ActionStatus
import com.example.data.model.ActionType
import com.example.data.model.AutomationRule
import com.example.data.model.MayaMode
import com.example.data.model.MayaTone
import com.example.data.model.MemoryNote
import com.example.data.model.ProposedAction
import com.example.data.model.ScreenSnapshot
import com.example.data.model.UserProfile
import java.util.UUID

/**
 * Unit-testable contract for executing approved (or safely autonomous) actions.
 */
interface ActionExecutor {
    fun execute(action: ProposedAction, autonomousMode: Boolean, killSwitchActive: Boolean): ActionResult
}

/**
 * Unit-testable contract for reading the current screen context from NotificationListener,
 * AccessibilityService, or user-consented MediaProjection.
 */
interface ScreenContextProvider {
    fun latestSnapshot(): ScreenSnapshot?
    fun updateSnapshot(snapshot: ScreenSnapshot)
    fun clear()
}

/**
 * Unit-testable contract for the lightweight hands-free wake-word detector.
 */
interface WakeWordEngine {
    val isRunning: Boolean
    val isMuted: Boolean
    fun start()
    fun stop()
    fun setMuted(muted: Boolean)
    fun evaluateFrameEnergy(rmsNormalized: Float, zeroCrossingRate: Float): Boolean
}

/**
 * Central safety boundary enforcing kill-switch and human-in-the-loop confirmation rules.
 */
class SafetyPolicyGuard {
    fun evaluate(
        action: ProposedAction,
        autonomousMode: Boolean,
        killSwitchActive: Boolean,
        userApproved: Boolean,
    ): Boolean {
        if (killSwitchActive) return false
        if (userApproved) return true
        // External messaging always needs approval unless user explicitly turned on Autonomous mode.
        return when (action.type) {
            ActionType.GENERAL_CHAT,
            ActionType.SUMMARIZE_SCREEN,
            ActionType.SAVE_MEMORY,
            -> true
            ActionType.SEND_WHATSAPP_REPLY,
            ActionType.CONTROL_MEDIA,
            -> autonomousMode && !action.requiresConfirmation
        }
    }

    fun shouldShowConfirmationSheet(
        action: ProposedAction,
        autonomousMode: Boolean,
        killSwitchActive: Boolean,
    ): Boolean {
        if (killSwitchActive) return false
        return action.requiresConfirmation && !autonomousMode
    }
}

class DefaultActionExecutor(
    private val safetyGuard: SafetyPolicyGuard = SafetyPolicyGuard(),
    private val onSendWhatsAppReply: (recipient: String?, text: String) -> Boolean = { _, _ -> true },
    private val onControlMedia: (command: String) -> Boolean = { true },
    private val onSaveMemory: (content: String) -> Boolean = { true },
) : ActionExecutor {

    override fun execute(
        action: ProposedAction,
        autonomousMode: Boolean,
        killSwitchActive: Boolean,
    ): ActionResult {
        if (killSwitchActive) {
            return ActionResult.Blocked(
                reason = "Kill switch is ON — Maya stopped immediately before touching anything.",
                logStatus = ActionStatus.BLOCKED_BY_KILLSWITCH,
            )
        }
        if (safetyGuard.shouldShowConfirmationSheet(action, autonomousMode, killSwitchActive)) {
            return ActionResult.NeedsApproval(action)
        }
        return runApproved(action)
    }

    fun runApproved(action: ProposedAction, killSwitchActive: Boolean = false): ActionResult {
        if (killSwitchActive) {
            return ActionResult.Blocked("Action cancelled because Kill Switch is active.")
        }
        return when (action.type) {
            ActionType.SEND_WHATSAPP_REPLY -> {
                val ok = onSendWhatsAppReply(action.targetRecipient, action.draftText)
                if (ok) {
                    val who = action.targetRecipient ?: "chat"
                    ActionResult.Executed("Sent to $who: \"${action.draftText}\"")
                } else {
                    ActionResult.Failed("Reply bridge unavailable — enable Notification or Accessibility bridge in Rules.")
                }
            }
            ActionType.CONTROL_MEDIA -> {
                val ok = onControlMedia(action.draftText)
                if (ok) ActionResult.Executed("Done! Media action: ${action.draftText}")
                else ActionResult.Failed("Couldn't send media command.")
            }
            ActionType.SAVE_MEMORY -> {
                val ok = onSaveMemory(action.draftText)
                if (ok) ActionResult.Executed("Yaad rakh liya! Saved to Memory.")
                else ActionResult.Failed("Couldn't save memory note.")
            }
            ActionType.SUMMARIZE_SCREEN,
            ActionType.GENERAL_CHAT,
            -> ActionResult.Executed(action.mayaCommentary)
        }
    }
}

class InMemoryScreenContextProvider : ScreenContextProvider {
    @Volatile
    private var current: ScreenSnapshot? = null

    override fun latestSnapshot(): ScreenSnapshot? = current

    override fun updateSnapshot(snapshot: ScreenSnapshot) {
        current = snapshot
    }

    override fun clear() {
        current = null
    }
}

/**
 * Crafts Maya's warm, natural Hinglish / English replies using saved memory_notes,
 * active_mode, preferred_tone, automation rules, and screen context.
 */
object MayaPersonaEngine {

    fun greeting(profile: UserProfile, wakeActive: Boolean, muted: Boolean, killed: Boolean): String {
        val tone = MayaTone.fromApi(profile.preferredTone)
        val mode = MayaMode.fromApi(profile.activeMode)
        val name = profile.displayName.ifBlank { "Dost" }
        return when {
            killed -> when (tone) {
                MayaTone.HINGLISH_WARM -> "Hey $name, sab kuch pause hai. Tap Resume jab chahiye."
                MayaTone.CASUAL_ENGLISH -> "Everything is paused, $name. Tap Resume whenever you're ready."
                MayaTone.CRISP_PRO -> "Paused. Tap Resume to re-enable Maya."
            }
            muted -> when (tone) {
                MayaTone.HINGLISH_WARM -> "Mic mute hai $name — bas type kar ya unmute daba."
                MayaTone.CASUAL_ENGLISH -> "Mic is muted, $name — type anytime or unmute to talk."
                MayaTone.CRISP_PRO -> "Mic muted. Type a command or unmute."
            }
            wakeActive && mode == MayaMode.DRIVING -> when (tone) {
                MayaTone.HINGLISH_WARM -> "Eyes on the road $name! \"Maya\" bol, main handle kar loongi."
                MayaTone.CASUAL_ENGLISH -> "Eyes on the road, $name. Just say \"Maya\" hands-free."
                MayaTone.CRISP_PRO -> "Driving mode active. Hands-free wake enabled."
            }
            wakeActive && mode == MayaMode.FOCUS -> when (tone) {
                MayaTone.HINGLISH_WARM -> "Focus mode on hai $name. Sirf zaroori pings dikhaungi."
                MayaTone.CASUAL_ENGLISH -> "Focus mode is on, $name. I'll filter the noise."
                MayaTone.CRISP_PRO -> "Focus mode active. Priority messages only."
            }
            wakeActive -> when (tone) {
                MayaTone.HINGLISH_WARM -> "Haan $name, boliye! \"Maya\" bolo ya screen samjhao."
                MayaTone.CASUAL_ENGLISH -> "Hey $name! Say \"Maya\" anytime — I'm right here."
                MayaTone.CRISP_PRO -> "Ready, $name. Speak or enter a command."
            }
            else -> when (tone) {
                MayaTone.HINGLISH_WARM -> "Ready hoon $name! Wake word toggle karke hands-free bano."
                MayaTone.CASUAL_ENGLISH -> "Hey $name — enable wake word to go hands-free."
                MayaTone.CRISP_PRO -> "Standby. Enable wake word or send a command."
            }
        }
    }

    fun buildProposedAction(
        utterance: String,
        profile: UserProfile,
        memories: List<MemoryNote>,
        rules: List<AutomationRule>,
        screenContext: ScreenSnapshot?,
    ): ProposedAction {
        val tone = MayaTone.fromApi(profile.preferredTone)
        val clean = utterance.trim()
        val lower = clean.lowercase()

        val matchedMemoryNotes = memories
            .filter { note ->
                val keywords = note.content.lowercase().split(" ", ",", ".").filter { it.length > 3 }
                keywords.any { lower.contains(it) || (screenContext?.visibleText?.lowercase()?.contains(it) == true) }
            }
            .ifEmpty { memories.take(2) }
            .take(3)
        val memoryHints = matchedMemoryNotes.map { it.content }

        val matchedRule = rules.firstOrNull { rule ->
            rule.autoReplyEnabled && (
                (screenContext?.appPackage == rule.appPackage) ||
                    lower.contains(rule.triggerKeyword.lowercase())
                )
        }

        // 1. WhatsApp / messaging reply workflow
        if (lower.contains("whatsapp") || lower.contains("reply") || lower.contains("bhej") || lower.contains("msg") || lower.contains("message")) {
            val sender = screenContext?.senderName
                ?: extractNameHint(clean)
                ?: "Arjun"
            val incomingPreview = screenContext?.visibleText?.take(140)
                ?: "Hey bro, aaj shaam coffee ya match ke liye aa raha hai kya?"

            val draft = when {
                lower.contains("10 min") || lower.contains("late") -> when (tone) {
                    MayaTone.HINGLISH_WARM -> "Arre bhai bas 10 min mein pahunch raha hoon, traffic thoda tight hai!"
                    MayaTone.CASUAL_ENGLISH -> "Hey! Running about 10 mins late, traffic's a bit slow. Be right there!"
                    MayaTone.CRISP_PRO -> "Running 10 minutes late due to traffic. Will arrive shortly."
                }
                lower.contains("mom") || lower.contains("chai") || lower.contains("ghar") -> when (tone) {
                    MayaTone.HINGLISH_WARM -> "Haan Mom, ghar aa raha hoon thodi der mein — adrak wali chai ready rakhna please!"
                    MayaTone.CASUAL_ENGLISH -> "Yes Mom, heading home soon! Would love some ginger tea when I get back."
                    MayaTone.CRISP_PRO -> "Heading home shortly, Mom. Thanks!"
                }
                tone == MayaTone.CASUAL_ENGLISH ->
                    "Hey $sender! Just saw your message — sounds good, I'll ping you in a few mins with details."
                tone == MayaTone.CRISP_PRO ->
                    "Hi $sender, thanks for the message. I'll follow up shortly."
                else ->
                    "Arre haan $sender, dekh liya message! Bas 5 min do, abhi detail mein batata hoon — chill kar."
            }

            val commentary = when (tone) {
                MayaTone.HINGLISH_WARM -> "Maine $sender ka chat context dekh ke yeh draft banaya hai. Ek baar check kar lo, bhej doon?"
                MayaTone.CASUAL_ENGLISH -> "Drafted a quick reply for $sender using your context. Want me to send it?"
                MayaTone.CRISP_PRO -> "Reply drafted for $sender. Confirm to send."
            }

            return ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.SEND_WHATSAPP_REPLY,
                targetApp = matchedRule?.appPackage ?: screenContext?.appPackage ?: "com.whatsapp",
                targetRecipient = sender,
                screenSummary = "WhatsApp · $sender: \"$incomingPreview\"",
                draftText = draft,
                confidence = 0.92f,
                requiresConfirmation = true,
                matchedMemories = memoryHints,
                mayaCommentary = commentary,
            )
        }

        // 2. YouTube / Media control workflow
        if (lower.contains("youtube") || lower.contains("pause") || lower.contains("resume") || lower.contains("video") || lower.contains("music")) {
            val isPause = lower.contains("pause") || lower.contains("stop") || lower.contains("rok")
            val commandLabel = if (isPause) "Pause playback" else "Resume playback"
            val commentary = when (tone) {
                MayaTone.HINGLISH_WARM -> if (isPause) "Sure! YouTube pause kar doon?" else "Chalo, playback resume kar deti hoon?"
                MayaTone.CASUAL_ENGLISH -> if (isPause) "Ready to pause YouTube for you." else "Ready to resume playback."
                MayaTone.CRISP_PRO -> "Confirm media action: $commandLabel."
            }
            return ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.CONTROL_MEDIA,
                targetApp = "com.google.android.youtube",
                targetRecipient = null,
                screenSummary = screenContext?.let { "${it.appLabel}: ${it.visibleText.take(100)}" } ?: "Active media session detected",
                draftText = commandLabel,
                confidence = 0.95f,
                requiresConfirmation = true,
                matchedMemories = memoryHints,
                mayaCommentary = commentary,
            )
        }

        // 3. Save memory workflow
        if (lower.contains("remember") || lower.contains("yaad") || lower.contains("save note") || lower.contains("note this")) {
            val cleanedNote = clean
                .replace(Regex("(?i)(maya,?\\s*)?(remember|yaad rakhna|yaad rakh|save note|note this)\\s*(that|ki)?\\s*"), "")
                .trim()
                .ifBlank { clean }
            val commentary = when (tone) {
                MayaTone.HINGLISH_WARM -> "Done yaar! Memory mein save kar diya: \"$cleanedNote\""
                MayaTone.CASUAL_ENGLISH -> "Got it! Saved to your memory: \"$cleanedNote\""
                MayaTone.CRISP_PRO -> "Saved to memory: \"$cleanedNote\""
            }
            return ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.SAVE_MEMORY,
                targetApp = "maya.memory",
                targetRecipient = null,
                screenSummary = "Voice note captured from user",
                draftText = cleanedNote,
                confidence = 0.96f,
                requiresConfirmation = false,
                matchedMemories = memoryHints,
                mayaCommentary = commentary,
            )
        }

        // 4. Screen summary workflow
        if (lower.contains("screen") || lower.contains("kya chal") || lower.contains("summarize") || lower.contains("read this")) {
            val summary = screenContext?.let {
                "${it.appLabel} khula hai (${it.capturedVia}): \"${it.visibleText.take(180)}\""
            } ?: when (tone) {
                MayaTone.HINGLISH_WARM -> "Abhi koi screen frame shared nahi hai! Rules tab se Screen Context enable karo aur main sab samjha doongi."
                MayaTone.CASUAL_ENGLISH -> "No screen context shared yet. Enable Screen Context in Rules and I'll summarize what you're seeing."
                MayaTone.CRISP_PRO -> "Screen context unavailable. Enable capture in Rules."
            }
            return ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.SUMMARIZE_SCREEN,
                targetApp = screenContext?.appPackage ?: "system",
                targetRecipient = null,
                screenSummary = summary,
                draftText = summary,
                confidence = 0.85f,
                requiresConfirmation = false,
                matchedMemories = memoryHints,
                mayaCommentary = summary,
            )
        }

        // 5. Friendly Hinglish / English conversation
        val reply = when (tone) {
            MayaTone.HINGLISH_WARM -> "Sun rahi hoon dost! Bola: \"$clean\" — agar WhatsApp reply bhejna ho, YouTube pause karna ho, ya koi cheez yaad rakhwani ho toh bas bol do."
            MayaTone.CASUAL_ENGLISH -> "I'm with you! You said \"$clean\" — want me to draft a WhatsApp reply, pause media, or save a quick memory note?"
            MayaTone.CRISP_PRO -> "Understood: \"$clean\". Try asking to draft a reply, control media, summarize the screen, or save a note."
        }
        return ProposedAction(
            id = UUID.randomUUID().toString(),
            type = ActionType.GENERAL_CHAT,
            targetApp = "maya",
            targetRecipient = null,
            screenSummary = screenContext?.visibleText?.take(100) ?: "Direct voice/chat command",
            draftText = reply,
            confidence = 0.80f,
            requiresConfirmation = false,
            matchedMemories = memoryHints,
            mayaCommentary = reply,
        )
    }

    private fun extractNameHint(text: String): String? {
        val ignored = setOf("whatsapp", "youtube", "maya", "message", "reply", "this", "that")
        val knownMatch = Regex("(?i)\\b(mom|dad|arjun|priya|rohit|neha|boss)\\b").find(text)?.groupValues?.getOrNull(1)
        if (!knownMatch.isNullOrBlank()) {
            return knownMatch.replaceFirstChar { it.uppercase() }
        }
        val patterns = listOf(
            Regex("(?i)(?:to|for)\\s+([A-Za-z]{2,18})"),
            Regex("(?i)([A-Za-z]{2,18})\\s+ko\\b"),
        )
        for (regex in patterns) {
            val match = regex.find(text)?.groupValues?.getOrNull(1)
            if (!match.isNullOrBlank() && match.lowercase() !in ignored) {
                return match.replaceFirstChar { it.uppercase() }
            }
        }
        return null
    }
}
