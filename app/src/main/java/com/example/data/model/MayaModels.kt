package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

enum class MayaTone(val apiValue: String, val label: String, val hint: String) {
    HINGLISH_WARM("hinglish_warm", "Hinglish Warm", "Casual, friendly, quick-witted desi sidekick"),
    CASUAL_ENGLISH("casual_english", "Casual English", "Relaxed, natural, conversational English"),
    CRISP_PRO("crisp_pro", "Crisp Pro", "Short, sharp, polite replies for work chats"),
    ;

    companion object {
        fun fromApi(value: String): MayaTone = entries.firstOrNull { it.apiValue == value } ?: HINGLISH_WARM
    }
}

enum class MayaMode(val apiValue: String, val label: String) {
    SIDEKICK("sidekick", "Sidekick"),
    FOCUS("focus", "Focus"),
    DRIVING("driving", "Driving"),
    CHILL("chill", "Chill"),
    ;

    companion object {
        fun fromApi(value: String): MayaMode = entries.firstOrNull { it.apiValue == value } ?: SIDEKICK
    }
}

enum class ActionStatus(val apiValue: String, val label: String) {
    PENDING("pending", "Awaiting Approval"),
    EXECUTED("executed", "Sent / Done"),
    DISMISSED("dismissed", "Dismissed"),
    BLOCKED_BY_KILLSWITCH("blocked_by_killswitch", "Stopped"),
    FAILED("failed", "Failed"),
    ;

    companion object {
        fun fromApi(value: String): ActionStatus = entries.firstOrNull { it.apiValue == value } ?: PENDING
    }
}

enum class MemoryCategory(val apiValue: String, val label: String) {
    PEOPLE("people", "People"),
    PREFS("prefs", "Prefs"),
    STYLE("style", "Style"),
    ROUTINES("routines", "Routines"),
    OTHER("other", "Other"),
    ;

    companion object {
        fun fromApi(value: String): MemoryCategory = entries.firstOrNull { it.apiValue == value } ?: OTHER
    }
}

@JsonClass(generateAdapter = true)
data class UserProfile(
    val id: String = "local-user",
    @Json(name = "display_name") val displayName: String = "Dost",
    @Json(name = "preferred_tone") val preferredTone: String = MayaTone.HINGLISH_WARM.apiValue,
    @Json(name = "active_mode") val activeMode: String = MayaMode.SIDEKICK.apiValue,
    @Json(name = "wake_word_enabled") val wakeWordEnabled: Boolean = true,
    @Transient val voiceId: String = "aarohi",
)

@JsonClass(generateAdapter = true)
data class AutomationRule(
    val id: String,
    @Json(name = "user_id") val userId: String = "local-user",
    @Json(name = "app_package") val appPackage: String,
    @Json(name = "trigger_keyword") val triggerKeyword: String,
    @Json(name = "auto_reply_enabled") val autoReplyEnabled: Boolean = false,
    @Json(name = "system_prompt") val systemPrompt: String,
)

@JsonClass(generateAdapter = true)
data class ActionLog(
    val id: String,
    @Json(name = "user_id") val userId: String = "local-user",
    @Json(name = "screen_summary") val screenSummary: String,
    @Json(name = "proposed_action") val proposedAction: String,
    @Json(name = "approved_by_user") val approvedByUser: Boolean = false,
    val status: String = ActionStatus.PENDING.apiValue,
    @Json(name = "created_at") val createdAt: String,
)

@JsonClass(generateAdapter = true)
data class MemoryNote(
    val id: String,
    @Json(name = "user_id") val userId: String = "local-user",
    val category: String = MemoryCategory.PREFS.apiValue,
    val content: String,
    @Json(name = "updated_at") val updatedAt: String,
)

enum class WakeState(val badgeLabel: String) {
    IDLE("Ready"),
    LISTENING_FOR_WAKE("Listening"),
    WAKE_TRIGGERED("Awake!"),
    CAPTURING_COMMAND("Hearing you…"),
    THINKING("Thinking…"),
    SPEAKING("Replying"),
    MUTED("Muted"),
    KILLED("Stopped"),
}

enum class ActionType {
    SEND_WHATSAPP_REPLY,
    CONTROL_MEDIA,
    SAVE_MEMORY,
    SUMMARIZE_SCREEN,
    OPEN_APP,
    GENERAL_CHAT,
}

data class ScreenSnapshot(
    val appPackage: String,
    val appLabel: String,
    val senderName: String?,
    val visibleText: String,
    val capturedVia: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class ProposedAction(
    val id: String,
    val type: ActionType,
    val targetApp: String,
    val targetRecipient: String?,
    val screenSummary: String,
    val draftText: String,
    val confidence: Float,
    val requiresConfirmation: Boolean,
    val matchedMemories: List<String> = emptyList(),
    val mayaCommentary: String,
)

sealed class ActionResult {
    data class Executed(val message: String, val logStatus: ActionStatus = ActionStatus.EXECUTED) : ActionResult()
    data class NeedsApproval(val action: ProposedAction) : ActionResult()
    data class Blocked(val reason: String, val logStatus: ActionStatus = ActionStatus.BLOCKED_BY_KILLSWITCH) : ActionResult()
    data class Failed(val error: String) : ActionResult()
}

data class ChatBubble(
    val id: String,
    val fromMaya: Boolean,
    val text: String,
    val tag: String? = null,
    val timestampLabel: String,
    val isError: Boolean = false,
    val hasAttachment: Boolean = false,
)

data class SupabaseStatus(
    val urlConfigured: Boolean,
    val keyConfigured: Boolean,
    val modeLabel: String,
    val lastSyncMessage: String,
    val isChecking: Boolean = false,
)
