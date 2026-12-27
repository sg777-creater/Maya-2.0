package com.example.service

import android.content.Context
import android.graphics.Bitmap
import com.example.ai.MayaAiEngine
import com.example.ai.MayaAiResult
import com.example.data.model.ActionResult
import com.example.data.model.ActionType
import com.example.data.model.AutomationRule
import com.example.data.model.ChatBubble
import com.example.data.model.LiveTalkState
import com.example.data.model.MayaAiMode
import com.example.data.model.MayaVoices
import com.example.data.model.MemoryCategory
import com.example.data.model.MemoryNote
import com.example.data.model.ProposedAction
import com.example.data.model.UserProfile
import com.example.data.model.WakeState
import com.example.data.repository.MayaRepository
import com.example.data.supabase.SupabaseConfig
import com.example.domain.DefaultActionExecutor
import com.example.domain.MayaPersonaEngine
import com.example.domain.ScreenContextProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Application-scoped AI & Live Talk session coordinator.
 *
 * Lives inside [com.example.AppContainer] (NOT inside ViewModel) so Live Talk and
 * Gemini AI replies survive Home screen switches and YouTube playback until stopped.
 */
class MayaLiveSessionCoordinator(
    private val appContext: Context,
    private val repository: MayaRepository,
    private val wakeController: WakeWordController,
    private val screenProvider: ScreenContextProvider,
    private val speaker: MayaVoiceSpeaker,
    private val executor: DefaultActionExecutor,
    private val aiEngine: MayaAiEngine,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    var voiceRepliesEnabled: Boolean = true

    @Volatile
    private var waitingForTtsResume = false

    private var watchdogJob: Job? = null
    private var activeGenerationJob: Job? = null

    val liveTalkController: LiveTalkController = LiveTalkController(
        context = appContext,
        onTranscriptReady = { spoken ->
            processUtterance(rawText = spoken, sourceTag = "Live Talk")
        },
        isSelfEcho = { heard -> speaker.isLikelySelfEcho(heard) },
        isMayaStillSpeaking = { speaker.isSpeaking },
    )

    val liveTalkState: StateFlow<LiveTalkState> = liveTalkController.state

    private val _activeAiMode = MutableStateFlow(MayaAiMode.SMART_AI)
    val activeAiMode: StateFlow<MayaAiMode> = _activeAiMode.asStateFlow()

    private val _streamingText = MutableStateFlow<String?>(null)
    val streamingText: StateFlow<String?> = _streamingText.asStateFlow()

    private val _chat = MutableStateFlow(listOf(welcomeBubble()))
    val chat: StateFlow<List<ChatBubble>> = _chat.asStateFlow()

    private val _pendingAction = MutableStateFlow<ProposedAction?>(null)
    val pendingAction: StateFlow<ProposedAction?> = _pendingAction.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    init {
        scope.launch {
            repository.aiModeIdFlow.collect { modeId ->
                _activeAiMode.value = MayaAiMode.fromId(modeId)
            }
        }

        speaker.onSpeakingChanged = { isSpeaking ->
            if (isSpeaking) {
                if (liveTalkController.isSessionActive) {
                    waitingForTtsResume = true
                    liveTalkController.pauseForMayaSpeech("माया बोल रही है…")
                }
            } else {
                watchdogJob?.cancel()
                watchdogJob = null
                if (waitingForTtsResume &&
                    liveTalkController.isSessionActive &&
                    !wakeController.isMuted &&
                    !wakeController.isKilledFlow.value
                ) {
                    waitingForTtsResume = false
                    liveTalkController.resumeAfterMayaSpeech()
                }
            }
        }
    }

    fun setAiMode(mode: MayaAiMode) {
        _activeAiMode.value = mode
        scope.launch { repository.saveAiModeId(mode.id) }
    }

    fun clearChat() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _streamingText.value = null
        _chat.value = listOf(welcomeBubble())
    }

    fun startLiveTalk() {
        if (wakeController.isKilledFlow.value) {
            _bannerMessage.value = "पहले Resume दबाओ (Stop चालू है)।"
            return
        }
        if (wakeController.isMuted) {
            wakeController.setMuted(false)
        }
        wakeController.suspendForLiveTalk()
        liveTalkController.startLiveTalk()
    }

    fun stopLiveTalk() {
        waitingForTtsResume = false
        watchdogJob?.cancel()
        watchdogJob = null
        liveTalkController.stopLiveTalk()
        wakeController.resumeFromLiveTalk()
    }

    fun pauseForMute() {
        waitingForTtsResume = false
        watchdogJob?.cancel()
        watchdogJob = null
        speaker.stop()
        liveTalkController.pauseForMayaSpeech("माइक म्यूट है")
    }

    fun resumeFromMute() {
        if (liveTalkController.isSessionActive && !wakeController.isKilledFlow.value) {
            liveTalkController.resumeAfterMayaSpeech(extraCooldownMs = 300L)
        }
    }

    fun setPendingAction(action: ProposedAction?) {
        _pendingAction.value = action
    }

    fun postBanner(message: String?) {
        _bannerMessage.value = message
    }

    fun addBubble(
        fromMaya: Boolean,
        text: String,
        tag: String? = null,
        isError: Boolean = false,
        hasAttachment: Boolean = false,
    ) {
        val bubble = ChatBubble(
            id = UUID.randomUUID().toString(),
            fromMaya = fromMaya,
            text = text,
            tag = tag,
            timestampLabel = timeLabel(),
            isError = isError,
            hasAttachment = hasAttachment,
        )
        _chat.update { (it + bubble).takeLast(80) }
    }

    fun processUtterance(
        rawText: String,
        sourceTag: String? = null,
        attachedImage: Bitmap? = null,
    ) {
        val text = rawText.trim()
        if (text.isBlank() && attachedImage == null) return
        val effectiveText = text.ifBlank { "इस फ़ोटो में क्या है? आसान हिंदी में विस्तार से समझाओ।" }

        if (sourceTag == "Live Talk" && attachedImage == null && speaker.isLikelySelfEcho(effectiveText)) {
            liveTalkController.resumeAfterMayaSpeech(300L)
            return
        }

        // Destroy mic immediately before thinking/speaking so Maya never hears herself
        if (liveTalkController.isSessionActive) {
            liveTalkController.pauseForMayaSpeech("Gemini से पूछ रही हूँ…")
        }

        val priorHistory = _chat.value
        addBubble(
            fromMaya = false,
            text = effectiveText,
            tag = sourceTag ?: if (attachedImage != null) "फ़ोटो प्रश्न" else null,
            hasAttachment = attachedImage != null,
        )

        activeGenerationJob?.cancel()
        activeGenerationJob = scope.launch {
            val killed = wakeController.isKilledFlow.value
            val muted = wakeController.isMuted
            if (killed) {
                addBubble(
                    fromMaya = true,
                    text = "स्टॉप मोड चालू है — पहले Resume दबाओ, फिर मैं जवाब दूँगी।",
                    tag = "Stopped",
                )
                return@launch
            }

            wakeController.setTransientState(WakeState.THINKING)

            val profile: UserProfile = runCatching { repository.profileFlow.first() }.getOrDefault(UserProfile())
            val voiceId: String = runCatching { repository.voiceIdFlow.first() }.getOrDefault("aarohi")
            val memories: List<MemoryNote> = runCatching { repository.memoriesFlow.first() }.getOrDefault(emptyList())
            val rules: List<AutomationRule> = runCatching { repository.rulesFlow.first() }.getOrDefault(emptyList())
            val autonomousMode: Boolean = runCatching { repository.autonomousModeFlow.first() }.getOrDefault(false)
            val aiMode = _activeAiMode.value
            val voice = MayaVoices.byId(voiceId)
            val snapshot = screenProvider.latestSnapshot()
            val deviceCtx = DeviceContextHelper.snapshot(appContext)
            val isLiveVoice = sourceTag == "Live Talk" || liveTalkController.isSessionActive

            var proposed = MayaPersonaEngine.buildProposedAction(
                utterance = effectiveText,
                profile = profile.copy(voiceId = voice.id),
                memories = memories,
                rules = rules,
                screenContext = snapshot,
                deviceContext = deviceCtx,
            )

            // Route to local device automation ONLY for explicit phone commands without an image.
            // Every Q&A, chat, vision photo, summary, translation, draft, and coding question goes to real Gemini AI.
            val handleLocally = attachedImage == null && shouldExecuteLocally(effectiveText, proposed)

            if (handleLocally) {
                // Optional fast Supabase Edge draft enrichment for WhatsApp replies when signed in
                val signedIn = repository.authSessionFlow.value.isSignedIn
                if (signedIn && SupabaseConfig.isLiveReady && proposed.type == ActionType.SEND_WHATSAPP_REPLY) {
                    val edgeDraft = withTimeoutOrNull(2_200L) {
                        repository.draftReplyViaEdge(
                            incomingMessage = snapshot?.visibleText ?: effectiveText,
                            preferredTone = profile.preferredTone,
                        )
                    }
                    if (edgeDraft != null) {
                        proposed = proposed.copy(
                            draftText = edgeDraft.draftText,
                            mayaCommentary = "एक सेकंड, मैंने तुम्हारे लिए ये रिप्लाई तैयार किया है। भेज दूँ?",
                        )
                    }
                }

                if (proposed.type == ActionType.SAVE_MEMORY) {
                    repository.addMemory(MemoryCategory.OTHER, proposed.draftText)
                }

                val result = executor.execute(
                    action = proposed,
                    autonomousMode = autonomousMode,
                    killSwitchActive = wakeController.isKilledFlow.value,
                )

                val shouldSpeakText = handleActionResult(
                    proposed = proposed,
                    result = result,
                    voiceName = voice.name,
                    autonomousMode = autonomousMode,
                )
                speakAndResume(shouldSpeakText, muted, profile.wakeWordEnabled)
                return@launch
            }

            // Real Gemini AI streaming path (text, Q&A, Live Talk, translation, coding, screen summary, Vision Q&A)
            _streamingText.value = ""
            val screenSummaryForAi = snapshot?.let { "${it.appLabel}: ${it.visibleText.take(400)}" }

            val aiResult = try {
                aiEngine.askGemini(
                    userPrompt = effectiveText,
                    aiMode = aiMode,
                    voiceName = voice.name,
                    displayName = profile.displayName.ifBlank { "दोस्त" },
                    isLiveVoice = isLiveVoice,
                    chatHistory = priorHistory,
                    memories = memories,
                    device = deviceCtx,
                    screenSummary = screenSummaryForAi,
                    attachedImage = attachedImage,
                    onDelta = { partial ->
                        _streamingText.value = partial
                    },
                )
            } catch (e: CancellationException) {
                _streamingText.value = null
                throw e
            } finally {
                _streamingText.value = null
            }

            when (aiResult) {
                is MayaAiResult.Success -> {
                    val modelTag = if (aiResult.modelUsed.contains("hydrogen")) {
                        "Gemini · ${aiMode.label}"
                    } else {
                        "Gemini Fast · ${aiMode.label}"
                    }
                    addBubble(fromMaya = true, text = aiResult.text, tag = modelTag)
                    wakeController.setTransientState(WakeState.SPEAKING)
                    speakAndResume(aiResult.text, muted, profile.wakeWordEnabled)
                }
                is MayaAiResult.Error -> {
                    // Transparent error propagation — never substitute canned/mock text for AI errors.
                    addBubble(
                        fromMaya = true,
                        text = aiResult.message,
                        tag = "AI Error",
                        isError = true,
                    )
                    if (liveTalkController.isSessionActive && !muted && !wakeController.isKilledFlow.value) {
                        waitingForTtsResume = false
                        liveTalkController.resumeAfterMayaSpeech(400L)
                    }
                    if (!wakeController.isKilledFlow.value && !wakeController.isMuted) {
                        wakeController.setTransientState(
                            if (profile.wakeWordEnabled) WakeState.LISTENING_FOR_WAKE else WakeState.IDLE,
                        )
                    }
                }
            }
        }
    }

    private suspend fun handleActionResult(
        proposed: ProposedAction,
        result: ActionResult,
        voiceName: String,
        autonomousMode: Boolean,
    ): String? {
        return when (result) {
            is ActionResult.NeedsApproval -> {
                _pendingAction.value = proposed
                addBubble(fromMaya = true, text = proposed.mayaCommentary, tag = "Approval Needed")
                wakeController.setTransientState(WakeState.SPEAKING)
                proposed.mayaCommentary
            }
            is ActionResult.Executed -> {
                val replyTag = when (proposed.type) {
                    ActionType.OPEN_APP -> "Opened App"
                    ActionType.SAVE_MEMORY -> "Remembered"
                    else -> voiceName
                }
                addBubble(fromMaya = true, text = proposed.mayaCommentary, tag = replyTag)
                repository.appendLog(
                    screenSummary = proposed.screenSummary,
                    proposedAction = proposed.draftText,
                    approved = autonomousMode || !proposed.requiresConfirmation,
                    status = result.logStatus,
                )
                wakeController.setTransientState(WakeState.SPEAKING)
                proposed.mayaCommentary
            }
            is ActionResult.Blocked -> {
                addBubble(fromMaya = true, text = result.reason, tag = "Stopped")
                repository.appendLog(
                    screenSummary = proposed.screenSummary,
                    proposedAction = proposed.draftText,
                    approved = false,
                    status = result.logStatus,
                )
                null
            }
            is ActionResult.Failed -> {
                addBubble(fromMaya = true, text = result.error, tag = "Heads Up", isError = true)
                result.error
            }
        }
    }

    private fun speakAndResume(textToSpeak: String?, muted: Boolean, wakeWordEnabled: Boolean) {
        if (!textToSpeak.isNullOrBlank() && voiceRepliesEnabled && !muted && !wakeController.isKilledFlow.value) {
            waitingForTtsResume = liveTalkController.isSessionActive
            val started = speaker.speak(textToSpeak, muted, wakeController.isKilledFlow.value)
            if (started && liveTalkController.isSessionActive) {
                watchdogJob?.cancel()
                watchdogJob = scope.launch {
                    delay(20_000L)
                    if (waitingForTtsResume && !speaker.isSpeaking && liveTalkController.isSessionActive) {
                        waitingForTtsResume = false
                        liveTalkController.resumeAfterMayaSpeech()
                    }
                }
            } else if (!started && liveTalkController.isSessionActive) {
                waitingForTtsResume = false
                liveTalkController.resumeAfterMayaSpeech(300L)
            }
        } else if (liveTalkController.isSessionActive && !muted && !wakeController.isKilledFlow.value) {
            waitingForTtsResume = false
            liveTalkController.resumeAfterMayaSpeech(280L)
        }

        if (!speaker.isSpeaking && !wakeController.isKilledFlow.value && !wakeController.isMuted) {
            wakeController.setTransientState(
                if (wakeWordEnabled) WakeState.LISTENING_FOR_WAKE else WakeState.IDLE,
            )
        }
    }

    private fun shouldExecuteLocally(rawText: String, proposed: ProposedAction): Boolean {
        val lower = rawText.lowercase()
        return when (proposed.type) {
            ActionType.OPEN_APP,
            ActionType.SAVE_MEMORY,
            -> true
            ActionType.SEND_WHATSAPP_REPLY -> {
                // Only treat as an automation action when user genuinely asks to send/reply
                val isAction = listOf("reply", "send", "bhej", "रिप्लाई", "भेज", "msg", "message", "मैसेज").any { it in lower }
                val isQuestion = listOf("what is", "how to", "kaise", "kya hota", "क्या है", "क्या होता").any { it in lower }
                isAction && !isQuestion
            }
            ActionType.CONTROL_MEDIA -> {
                // Only treat as playback command, not questions like "how to make a YouTube video?"
                val isPlaybackCmd = listOf("pause", "resume", "play", "stop", "rok", "पॉज़", "रोक", "चला", "बंद कर").any { it in lower }
                val isQuestion = listOf("what is", "how to", "why", "explain", "क्या है", "कैसे बनाएं", "क्यों").any { it in lower }
                isPlaybackCmd && !isQuestion
            }
            ActionType.SUMMARIZE_SCREEN -> false // Send screen context to Gemini AI for smart summarization
            ActionType.GENERAL_CHAT -> isPureDeviceStatusQuery(lower)
        }
    }

    private fun isPureDeviceStatusQuery(lower: String): Boolean {
        val wordCount = lower.split(Regex("\\s+")).count { it.isNotBlank() }
        if (wordCount > 10) return false
        val analyticalTerms = listOf(
            "how does", "why", "explain", "difference", "history", "work", "science",
            "kaise kaam", "kya hota", "kyun", "क्यों", "कैसे काम", "क्या होता", "समझाओ",
        )
        if (analyticalTerms.any { it in lower }) return false
        val batteryTerms = listOf("battery kitni", "battery percent", "charge kitna", "बैटरी कितनी", "बैटरी प्रतिशत", "चार्ज कितना")
        val timeTerms = listOf("time kya", "kitne baje", "samay kya", "aaj ki date", "tareekh", "समय क्या", "कितने बजे", "तारीख", "आज कौन सा दिन")
        return batteryTerms.any { it in lower } || timeTerms.any { it in lower }
    }

    private fun welcomeBubble(): ChatBubble = ChatBubble(
        id = "welcome-1",
        fromMaya = true,
        text = "नमस्ते! अब मैं Gemini AI से जुड़ी हूँ — कोई भी सवाल, पढ़ाई, कोडिंग, अनुवाद, सारांश या फ़ोटो पूछो, सीधा सटीक जवाब मिलेगा। ऊपर से अपना मूड बदल सकते हो और वॉट्सऐप/यूट्यूब जैसे फ़ोन काम भी बोलकर करवा सकते हो।",
        tag = "Gemini AI · तैयार",
        timestampLabel = timeLabel(),
    )

    private fun timeLabel(): String = SimpleDateFormat("h:mm a", Locale.US).format(Date())
}
