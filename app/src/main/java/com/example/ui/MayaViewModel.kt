package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.bridge.MayaAccessibilityService
import com.example.bridge.MayaNotificationListenerService
import com.example.data.model.ActionLog
import com.example.data.model.ActionResult
import com.example.data.model.ActionStatus
import com.example.data.model.ActionType
import com.example.data.model.AuthSessionState
import com.example.data.model.AutomationRule
import com.example.data.model.ChatBubble
import com.example.data.model.LiveTalkState
import com.example.data.model.MayaVoiceProfile
import com.example.data.model.MayaVoices
import com.example.data.model.MemoryCategory
import com.example.data.model.MemoryNote
import com.example.data.model.ProposedAction
import com.example.data.model.ScreenSnapshot
import com.example.data.model.SupabaseStatus
import com.example.data.model.UserProfile
import com.example.data.model.WakeState
import com.example.data.supabase.SupabaseConfig
import com.example.domain.DefaultActionExecutor
import com.example.domain.MayaPersonaEngine
import com.example.service.DeviceContextHelper
import com.example.service.LiveTalkController
import com.example.service.MayaMediaProjectionService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class MayaUiState(
    val profile: UserProfile = UserProfile(),
    val selectedVoiceId: String = "aarohi",
    val rules: List<AutomationRule> = emptyList(),
    val logs: List<ActionLog> = emptyList(),
    val memories: List<MemoryNote> = emptyList(),
    val chat: List<ChatBubble> = emptyList(),
    val wakeState: WakeState = WakeState.IDLE,
    val liveTalk: LiveTalkState = LiveTalkState(),
    val audioLevel: Float = 0f,
    val isMuted: Boolean = false,
    val voiceRepliesEnabled: Boolean = true,
    val killSwitchActive: Boolean = false,
    val autonomousMode: Boolean = false,
    val mediaProjectionActive: Boolean = false,
    val notificationBridgeConnected: Boolean = false,
    val accessibilityBridgeConnected: Boolean = false,
    val pendingAction: ProposedAction? = null,
    val draftTextEdit: String = "",
    val commandInput: String = "",
    val authSession: AuthSessionState = AuthSessionState(),
    val supabaseStatus: SupabaseStatus = SupabaseStatus(
        urlConfigured = SupabaseConfig.isUrlValid,
        keyConfigured = SupabaseConfig.isKeyConfigured,
        modeLabel = if (SupabaseConfig.isLiveReady) "Supabase Ready" else "Local Vault",
        lastSyncMessage = if (SupabaseConfig.isLiveReady) {
            "Sign in below to sync PostgREST tables & Edge Functions."
        } else {
            "Add SUPABASE_PUBLISHABLE_KEY in AI Studio Secrets."
        },
    ),
    val bannerMessage: String? = null,
    val darkTheme: Boolean = true,
)

class MayaViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val repository = container.repository
    private val wakeController = container.wakeWordController
    private val screenProvider = container.screenContextProvider
    private val speaker = container.voiceSpeaker
    private val executor = container.actionExecutor as? DefaultActionExecutor
        ?: DefaultActionExecutor(safetyGuard = container.safetyPolicyGuard)

    private val liveTalkController = LiveTalkController(
        context = container.appContext,
        onTranscriptReady = { spoken ->
            submitCommand(rawText = spoken, sourceTag = "Live Talk")
        },
    )

    private var waitingForTtsResume = false

    private val _uiState = MutableStateFlow(
        MayaUiState(
            chat = listOf(
                ChatBubble(
                    id = "welcome-1",
                    fromMaya = true,
                    text = "Arre hello! Main Maya hoon — ab ghar jaise khul ke baat karo. Live Talk dabao ya seedha likho, main apna dimaag lagake jawab doongi aur mobile ke kaam bhi sambhal loongi.",
                    tag = "Aarohi · Warm Didi",
                    timestampLabel = timeLabel(),
                ),
            ),
        ),
    )
    val uiState: StateFlow<MayaUiState> = _uiState.asStateFlow()

    init {
        speaker.onSpeakingChanged = { isSpeaking ->
            if (isSpeaking) {
                if (_uiState.value.liveTalk.isActive) {
                    waitingForTtsResume = true
                    liveTalkController.pauseForMayaSpeech()
                }
            } else {
                if (waitingForTtsResume && _uiState.value.liveTalk.isActive && !_uiState.value.isMuted && !_uiState.value.killSwitchActive) {
                    waitingForTtsResume = false
                    liveTalkController.resumeAfterMayaSpeech()
                }
            }
        }

        viewModelScope.launch {
            combine(
                repository.profileFlow,
                repository.rulesFlow,
                repository.logsFlow,
                repository.memoriesFlow,
                repository.autonomousModeFlow,
            ) { profile, rules, logs, memories, auto ->
                Tuple5(profile, rules, logs, memories, auto)
            }.collect { (profile, rules, logs, memories, auto) ->
                _uiState.update { state ->
                    state.copy(
                        profile = profile.copy(voiceId = state.selectedVoiceId),
                        rules = rules,
                        logs = logs,
                        memories = memories,
                        autonomousMode = auto,
                    )
                }
            }
        }

        viewModelScope.launch {
            repository.voiceIdFlow.collect { voiceId ->
                val voice = MayaVoices.byId(voiceId)
                speaker.selectVoiceProfile(voice)
                _uiState.update { state ->
                    state.copy(
                        selectedVoiceId = voice.id,
                        profile = state.profile.copy(voiceId = voice.id),
                    )
                }
            }
        }

        viewModelScope.launch { liveTalkController.state.collect { lt -> _uiState.update { it.copy(liveTalk = lt) } } }
        viewModelScope.launch { repository.authSessionFlow.collect { session -> _uiState.update { it.copy(authSession = session) } } }

        viewModelScope.launch {
            repository.killSwitchFlow.collect { killed ->
                if (killed) {
                    wakeController.engageKillSwitch()
                    liveTalkController.stopLiveTalk()
                    speaker.stop()
                }
                _uiState.update { it.copy(killSwitchActive = killed) }
            }
        }

        viewModelScope.launch { wakeController.wakeState.collect { st -> _uiState.update { it.copy(wakeState = st) } } }
        viewModelScope.launch { wakeController.audioLevel.collect { lvl -> _uiState.update { it.copy(audioLevel = lvl) } } }
        viewModelScope.launch { wakeController.isMutedFlow.collect { muted -> _uiState.update { it.copy(isMuted = muted) } } }
        viewModelScope.launch { MayaMediaProjectionService.isActive.collect { active -> _uiState.update { it.copy(mediaProjectionActive = active) } } }
        viewModelScope.launch { MayaNotificationListenerService.isConnected.collect { active -> _uiState.update { it.copy(notificationBridgeConnected = active) } } }
        viewModelScope.launch { MayaAccessibilityService.isConnected.collect { active -> _uiState.update { it.copy(accessibilityBridgeConnected = active) } } }
        viewModelScope.launch { wakeController.wakeEvents.collect { source -> handleWakeDetected(source) } }
    }

    fun selectVoice(profile: MayaVoiceProfile, preview: Boolean = true) {
        viewModelScope.launch {
            repository.saveVoiceId(profile.id)
        }
        speaker.selectVoiceProfile(profile)
        _uiState.update {
            it.copy(
                selectedVoiceId = profile.id,
                profile = it.profile.copy(voiceId = profile.id),
                bannerMessage = "Voice switched to ${profile.name} (${profile.roleLabel})",
            )
        }
        if (preview) {
            speaker.previewVoice(profile)
        }
    }

    fun previewVoice(profile: MayaVoiceProfile) {
        speaker.previewVoice(profile)
    }

    fun toggleLiveTalk() {
        if (_uiState.value.liveTalk.isActive) {
            waitingForTtsResume = false
            liveTalkController.stopLiveTalk()
            _uiState.update { it.copy(bannerMessage = "Live Talk band kar diya. Jab chahe wapas chala lena!") }
        } else {
            if (_uiState.value.killSwitchActive) {
                _uiState.update { it.copy(bannerMessage = "Pehle Resume tap karo (Stop active hai).") }
                return
            }
            if (_uiState.value.isMuted) {
                wakeController.setMuted(false)
            }
            liveTalkController.startLiveTalk()
        }
    }

    fun startLiveTalkAfterPermission() {
        if (_uiState.value.killSwitchActive) return
        if (_uiState.value.isMuted) wakeController.setMuted(false)
        liveTalkController.startLiveTalk()
    }

    fun updateCommandInput(value: String) {
        _uiState.update { it.copy(commandInput = value) }
    }

    fun toggleTheme() {
        _uiState.update { it.copy(darkTheme = !it.darkTheme) }
    }

    fun toggleVoiceReplies(enabled: Boolean) {
        speaker.enabled = enabled
        if (!enabled) speaker.stop()
        _uiState.update { it.copy(voiceRepliesEnabled = enabled) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun toggleMute() {
        val next = !_uiState.value.isMuted
        wakeController.setMuted(next)
        if (next) {
            speaker.stop()
            liveTalkController.stopLiveTalk()
        }
        _uiState.update {
            it.copy(bannerMessage = if (next) "Mic mute kar diya." else "Mic wapas ON hai!")
        }
    }

    fun toggleKillSwitch() {
        val next = !_uiState.value.killSwitchActive
        viewModelScope.launch {
            repository.setKillSwitch(next)
            if (next) {
                wakeController.engageKillSwitch()
                liveTalkController.stopLiveTalk()
                speaker.stop()
                _uiState.update {
                    it.copy(
                        pendingAction = null,
                        bannerMessage = "Sab kuch turant rok diya gaya hai.",
                    )
                }
                repository.appendLog(
                    screenSummary = "Safety Kill Switch triggered by user",
                    proposedAction = "Halted Live Talk, wake service, and pending queue",
                    approved = true,
                    status = ActionStatus.BLOCKED_BY_KILLSWITCH,
                )
            } else {
                wakeController.releaseKillSwitch(resumeListening = _uiState.value.profile.wakeWordEnabled)
                _uiState.update { it.copy(bannerMessage = "Main wapas ready hoon!") }
            }
        }
    }

    fun toggleAutonomousMode(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutonomousMode(enabled)
            _uiState.update {
                it.copy(
                    bannerMessage = if (enabled) {
                        "Autonomous mode ON — main seedha help karungi; Stop dabate hi ruk jaungi."
                    } else {
                        "Confirm mode ON — send karne se pehle tumse poochhungi."
                    },
                )
            }
        }
    }

    fun triggerSimulatedWake() {
        if (_uiState.value.killSwitchActive) {
            _uiState.update { it.copy(bannerMessage = "Pehle Resume dabao.") }
            return
        }
        wakeController.triggerManualWake("test_button")
    }

    private fun handleWakeDetected(source: String) {
        viewModelScope.launch {
            val voice = MayaVoices.byId(_uiState.value.selectedVoiceId)
            wakeController.setTransientState(WakeState.WAKE_TRIGGERED)
            val prompt = "Haan bolo! Main (${voice.name}) sun rahi hoon — kya kaam hai?"
            addBubble(
                fromMaya = true,
                text = prompt,
                tag = if (source == "voice_energy") "Wake: \"Maya\"" else voice.name,
            )
            speaker.speak(prompt, _uiState.value.isMuted, _uiState.value.killSwitchActive)
            delay(500)
            wakeController.setTransientState(WakeState.CAPTURING_COMMAND)
            delay(900)
            if (!_uiState.value.killSwitchActive && !_uiState.value.isMuted) {
                wakeController.setTransientState(
                    if (_uiState.value.profile.wakeWordEnabled) WakeState.LISTENING_FOR_WAKE else WakeState.IDLE,
                )
            }
        }
    }

    fun sendQuickScenario(label: String, command: String, mockContext: ScreenSnapshot?) {
        if (mockContext != null) {
            screenProvider.updateSnapshot(mockContext)
        }
        submitCommand(command, sourceTag = label)
    }

    fun submitCommand(rawText: String = _uiState.value.commandInput, sourceTag: String? = null) {
        val text = rawText.trim()
        if (text.isBlank()) return
        _uiState.update { it.copy(commandInput = "") }
        addBubble(fromMaya = false, text = text, tag = sourceTag)

        viewModelScope.launch {
            if (_uiState.value.killSwitchActive) {
                val blocked = "Stop mode ON hai — pehle Resume tap karo, phir main jawab doongi."
                addBubble(fromMaya = true, text = blocked, tag = "Stopped")
                return@launch
            }

            wakeController.setTransientState(WakeState.THINKING)

            val snapshot = screenProvider.latestSnapshot()
            val deviceCtx = DeviceContextHelper.snapshot(container.appContext)
            val state = _uiState.value
            val voice = MayaVoices.byId(state.selectedVoiceId)

            var proposed = MayaPersonaEngine.buildProposedAction(
                utterance = text,
                profile = state.profile.copy(voiceId = voice.id),
                memories = state.memories,
                rules = state.rules,
                screenContext = snapshot,
                deviceContext = deviceCtx,
            )

            // Upgrade open-ended chat & reply drafts via live Supabase Edge Functions when signed in.
            if (state.authSession.isSignedIn && SupabaseConfig.isLiveReady) {
                when (proposed.type) {
                    ActionType.SEND_WHATSAPP_REPLY -> {
                        val edgeDraft = repository.draftReplyViaEdge(
                            incomingMessage = snapshot?.visibleText ?: text,
                            preferredTone = state.profile.preferredTone,
                        )
                        if (edgeDraft != null) {
                            proposed = proposed.copy(
                                draftText = edgeDraft.draftText,
                                mayaCommentary = "Edge draft ready (${edgeDraft.memoriesReferenced} memories). Dekh lo, bhej doon?",
                            )
                        }
                    }
                    ActionType.SUMMARIZE_SCREEN -> if (snapshot != null) {
                        val edgeSummary = repository.understandScreenViaEdge(snapshot.appPackage, snapshot.visibleText)
                        if (!edgeSummary.isNullOrBlank()) {
                            proposed = proposed.copy(screenSummary = edgeSummary, draftText = edgeSummary, mayaCommentary = edgeSummary)
                        }
                    }
                    ActionType.GENERAL_CHAT -> {
                        val liveReply = repository.chatViaEdge(
                            message = text,
                            voiceName = voice.name,
                            displayName = state.profile.displayName,
                            deviceTime = "${deviceCtx.dayOfWeek}, ${deviceCtx.timeText}",
                            batteryPercent = deviceCtx.batteryPercent,
                            history = state.chat.map { it.fromMaya to it.text },
                        )
                        if (!liveReply.isNullOrBlank()) {
                            proposed = proposed.copy(draftText = liveReply, mayaCommentary = liveReply)
                        }
                    }
                    else -> Unit
                }
            } else {
                delay(220)
            }

            if (proposed.type == ActionType.SAVE_MEMORY) {
                repository.addMemory(MemoryCategory.OTHER, proposed.draftText)
            }

            val result = executor.execute(
                action = proposed,
                autonomousMode = state.autonomousMode,
                killSwitchActive = state.killSwitchActive,
            )

            var shouldSpeakText: String? = null
            when (result) {
                is ActionResult.NeedsApproval -> {
                    _uiState.update {
                        it.copy(
                            pendingAction = proposed,
                            draftTextEdit = proposed.draftText,
                        )
                    }
                    addBubble(fromMaya = true, text = proposed.mayaCommentary, tag = "Approval Needed")
                    shouldSpeakText = proposed.mayaCommentary
                    wakeController.setTransientState(WakeState.SPEAKING)
                }
                is ActionResult.Executed -> {
                    val replyTag = when (proposed.type) {
                        ActionType.OPEN_APP -> "Opened App"
                        ActionType.SAVE_MEMORY -> "Remembered"
                        else -> voice.name
                    }
                    addBubble(fromMaya = true, text = proposed.mayaCommentary, tag = replyTag)
                    shouldSpeakText = proposed.mayaCommentary
                    repository.appendLog(
                        screenSummary = proposed.screenSummary,
                        proposedAction = proposed.draftText,
                        approved = state.autonomousMode || !proposed.requiresConfirmation,
                        status = result.logStatus,
                    )
                    wakeController.setTransientState(WakeState.SPEAKING)
                }
                is ActionResult.Blocked -> {
                    addBubble(fromMaya = true, text = result.reason, tag = "Stopped")
                    repository.appendLog(
                        screenSummary = proposed.screenSummary,
                        proposedAction = proposed.draftText,
                        approved = false,
                        status = result.logStatus,
                    )
                }
                is ActionResult.Failed -> {
                    addBubble(fromMaya = true, text = result.error, tag = "Heads Up")
                    shouldSpeakText = result.error
                }
            }

            if (!shouldSpeakText.isNullOrBlank() && state.voiceRepliesEnabled && !state.isMuted && !state.killSwitchActive) {
                speaker.speak(shouldSpeakText, state.isMuted, state.killSwitchActive)
                // Safety fallback: resume Live Talk if TTS callback doesn't fire within 3.2s
                if (state.liveTalk.isActive) {
                    delay(2800)
                    if (waitingForTtsResume) {
                        waitingForTtsResume = false
                        liveTalkController.resumeAfterMayaSpeech()
                    }
                }
            } else if (state.liveTalk.isActive && !state.isMuted && !state.killSwitchActive) {
                delay(450)
                liveTalkController.resumeAfterMayaSpeech()
            }

            delay(400)
            if (!_uiState.value.killSwitchActive && !_uiState.value.isMuted) {
                wakeController.setTransientState(
                    if (_uiState.value.profile.wakeWordEnabled) WakeState.LISTENING_FOR_WAKE else WakeState.IDLE,
                )
            }
        }
    }

    fun updateDraftEdit(value: String) {
        _uiState.update { it.copy(draftTextEdit = value) }
    }

    fun approvePendingAction() {
        val action = _uiState.value.pendingAction ?: return
        val edited = action.copy(draftText = _uiState.value.draftTextEdit.trim().ifBlank { action.draftText })
        _uiState.update { it.copy(pendingAction = null) }

        viewModelScope.launch {
            val result = executor.runApproved(edited, killSwitchActive = _uiState.value.killSwitchActive)
            when (result) {
                is ActionResult.Executed -> {
                    addBubble(fromMaya = true, text = "Bhej diya! ${result.message}", tag = "Sent")
                    speaker.speak("Done, bhej diya!", _uiState.value.isMuted, _uiState.value.killSwitchActive)
                    repository.appendLog(edited.screenSummary, edited.draftText, true, ActionStatus.EXECUTED)
                }
                is ActionResult.Blocked -> {
                    addBubble(fromMaya = true, text = result.reason, tag = "Stopped")
                    repository.appendLog(edited.screenSummary, edited.draftText, false, ActionStatus.BLOCKED_BY_KILLSWITCH)
                }
                is ActionResult.Failed -> {
                    addBubble(fromMaya = true, text = result.error, tag = "Heads Up")
                    repository.appendLog(edited.screenSummary, edited.draftText, true, ActionStatus.FAILED)
                }
                is ActionResult.NeedsApproval -> Unit
            }
        }
    }

    fun dismissPendingAction() {
        val action = _uiState.value.pendingAction ?: return
        _uiState.update { it.copy(pendingAction = null) }
        viewModelScope.launch {
            addBubble(fromMaya = true, text = "Theek hai, cancel kar diya! Jab bole tab bhejenge.", tag = "Skipped")
            repository.appendLog(action.screenSummary, action.draftText, false, ActionStatus.DISMISSED)
        }
    }

    fun saveProfile(profile: UserProfile) {
        viewModelScope.launch {
            repository.saveProfile(profile.copy(voiceId = _uiState.value.selectedVoiceId))
            if (profile.wakeWordEnabled && !_uiState.value.killSwitchActive && !_uiState.value.isMuted) {
                wakeController.start()
            } else if (!profile.wakeWordEnabled) {
                wakeController.stop()
            }
            _uiState.update { it.copy(bannerMessage = "Maya profile updated!") }
        }
    }

    fun toggleRule(rule: AutomationRule, enabled: Boolean) {
        viewModelScope.launch { repository.upsertRule(rule.copy(autoReplyEnabled = enabled)) }
    }

    fun saveNewRule(appPackage: String, triggerKeyword: String, systemPrompt: String, autoReply: Boolean) {
        if (appPackage.isBlank() || triggerKeyword.isBlank()) return
        viewModelScope.launch {
            repository.upsertRule(
                AutomationRule(
                    id = UUID.randomUUID().toString(),
                    userId = _uiState.value.authSession.userId ?: _uiState.value.profile.id,
                    appPackage = appPackage.trim(),
                    triggerKeyword = triggerKeyword.trim(),
                    autoReplyEnabled = autoReply,
                    systemPrompt = systemPrompt.trim().ifBlank { "Warm, brief reply requiring user confirmation." },
                ),
            )
            _uiState.update { it.copy(bannerMessage = "Automation rule saved.") }
        }
    }

    fun deleteRule(id: String) {
        viewModelScope.launch { repository.deleteRule(id) }
    }

    fun addMemory(category: MemoryCategory, content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            repository.addMemory(category, content)
            _uiState.update { it.copy(bannerMessage = "Pakka yaad rakh liya!") }
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch { repository.deleteMemory(id) }
    }

    fun testSupabase() {
        viewModelScope.launch {
            _uiState.update { it.copy(supabaseStatus = it.supabaseStatus.copy(isChecking = true)) }
            val result = repository.testSupabaseConnection()
            _uiState.update { it.copy(supabaseStatus = result) }
        }
    }

    fun syncSupabaseNow() {
        viewModelScope.launch {
            _uiState.update { it.copy(supabaseStatus = it.supabaseStatus.copy(isChecking = true)) }
            val result = repository.syncWithSupabase()
            _uiState.update {
                it.copy(
                    supabaseStatus = result,
                    bannerMessage = result.lastSyncMessage,
                )
            }
        }
    }

    fun signInSupabase(email: String, password: String) {
        viewModelScope.launch {
            val session = repository.signIn(email, password)
            if (session.isSignedIn) {
                _uiState.update { it.copy(bannerMessage = "Signed in as ${session.email}! Syncing…") }
                syncSupabaseNow()
            }
        }
    }

    fun signUpSupabase(email: String, password: String) {
        viewModelScope.launch {
            val session = repository.signUp(email, password)
            if (session.isSignedIn) {
                _uiState.update { it.copy(bannerMessage = "Account created & signed in! Syncing…") }
                syncSupabaseNow()
            }
        }
    }

    fun signOutSupabase() {
        viewModelScope.launch {
            repository.signOut()
            _uiState.update { it.copy(bannerMessage = "Signed out of Supabase. Local Vault active.") }
        }
    }

    override fun onCleared() {
        liveTalkController.release()
        speaker.shutdown()
        super.onCleared()
    }

    private fun addBubble(fromMaya: Boolean, text: String, tag: String? = null) {
        val bubble = ChatBubble(
            id = UUID.randomUUID().toString(),
            fromMaya = fromMaya,
            text = text,
            tag = tag,
            timestampLabel = timeLabel(),
        )
        _uiState.update { state -> state.copy(chat = (state.chat + bubble).takeLast(60)) }
    }

    private fun timeLabel(): String = SimpleDateFormat("h:mm a", Locale.US).format(Date())

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MayaViewModel(container) as T
                }
            }
    }
}
