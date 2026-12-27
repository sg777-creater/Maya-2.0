package com.example.ui

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.bridge.MayaAccessibilityService
import com.example.bridge.MayaNotificationListenerService
import com.example.data.model.ActionLog
import com.example.data.model.ActionResult
import com.example.data.model.ActionStatus
import com.example.data.model.AuthSessionState
import com.example.data.model.AutomationRule
import com.example.data.model.ChatBubble
import com.example.data.model.LiveTalkState
import com.example.data.model.MayaAiMode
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
import com.example.service.MayaMediaProjectionService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class MayaUiState(
    val profile: UserProfile = UserProfile(),
    val selectedVoiceId: String = "aarohi",
    val selectedAiMode: MayaAiMode = MayaAiMode.SMART_AI,
    val streamingText: String? = null,
    val attachedImage: Bitmap? = null,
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
    private val liveSession = container.liveSession
    private val executor = container.actionExecutor as? DefaultActionExecutor
        ?: DefaultActionExecutor(safetyGuard = container.safetyPolicyGuard)

    private val _uiState = MutableStateFlow(
        MayaUiState(
            chat = liveSession.chat.value,
            selectedAiMode = liveSession.activeAiMode.value,
            streamingText = liveSession.streamingText.value,
        ),
    )
    val uiState: StateFlow<MayaUiState> = _uiState.asStateFlow()

    init {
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

        viewModelScope.launch {
            liveSession.activeAiMode.collect { mode ->
                _uiState.update { it.copy(selectedAiMode = mode) }
            }
        }
        viewModelScope.launch {
            liveSession.streamingText.collect { text ->
                _uiState.update { it.copy(streamingText = text) }
            }
        }
        viewModelScope.launch { liveSession.chat.collect { bubbles -> _uiState.update { it.copy(chat = bubbles) } } }
        viewModelScope.launch { liveSession.liveTalkState.collect { lt -> _uiState.update { it.copy(liveTalk = lt) } } }
        viewModelScope.launch {
            liveSession.pendingAction.collect { action ->
                _uiState.update { it.copy(pendingAction = action, draftTextEdit = action?.draftText ?: it.draftTextEdit) }
            }
        }
        viewModelScope.launch {
            liveSession.bannerMessage.collect { msg ->
                if (msg != null) {
                    _uiState.update { it.copy(bannerMessage = msg) }
                    liveSession.postBanner(null)
                }
            }
        }
        viewModelScope.launch { repository.authSessionFlow.collect { session -> _uiState.update { it.copy(authSession = session) } } }

        viewModelScope.launch {
            repository.killSwitchFlow.collect { killed ->
                if (killed) {
                    wakeController.engageKillSwitch()
                    liveSession.stopLiveTalk()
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

    fun selectAiMode(mode: MayaAiMode) {
        liveSession.setAiMode(mode)
        _uiState.update {
            it.copy(
                selectedAiMode = mode,
                bannerMessage = "मोड बदला: ${mode.label} — ${mode.subtitle}",
            )
        }
    }

    fun clearChat() {
        liveSession.clearChat()
        _uiState.update {
            it.copy(
                attachedImage = null,
                bannerMessage = "नई चैट शुरू हो गई। कोई भी सवाल पूछो!",
            )
        }
    }

    fun attachImage(bitmap: Bitmap?) {
        _uiState.update {
            it.copy(
                attachedImage = bitmap,
                bannerMessage = if (bitmap != null) "फ़ोटो जुड़ गई! अब इसके बारे में कुछ भी पूछो या सीधा Send दबाओ।" else null,
            )
        }
    }

    fun clearAttachedImage() {
        _uiState.update { it.copy(attachedImage = null) }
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
                bannerMessage = "आवाज़ बदल गई: ${profile.name} (${profile.roleLabel})",
            )
        }
        if (preview) {
            if (liveSession.liveTalkController.isSessionActive) {
                liveSession.liveTalkController.pauseForMayaSpeech("आवाज़ सुना रही हूँ…")
            }
            speaker.previewVoice(profile)
        }
    }

    fun previewVoice(profile: MayaVoiceProfile) {
        if (liveSession.liveTalkController.isSessionActive) {
            liveSession.liveTalkController.pauseForMayaSpeech("आवाज़ सुना रही हूँ…")
        }
        speaker.previewVoice(profile)
    }

    fun toggleLiveTalk() {
        if (_uiState.value.liveTalk.isActive) {
            liveSession.stopLiveTalk()
            _uiState.update { it.copy(bannerMessage = "लाइव टॉक बंद कर दिया। जब मन करे फिर बुला लेना!") }
        } else {
            liveSession.startLiveTalk()
        }
    }

    fun startLiveTalkAfterPermission() {
        liveSession.startLiveTalk()
    }

    fun updateCommandInput(value: String) {
        _uiState.update { it.copy(commandInput = value) }
    }

    fun toggleTheme() {
        _uiState.update { it.copy(darkTheme = !it.darkTheme) }
    }

    fun toggleVoiceReplies(enabled: Boolean) {
        speaker.enabled = enabled
        liveSession.voiceRepliesEnabled = enabled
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
            liveSession.pauseForMute()
        } else {
            liveSession.resumeFromMute()
        }
        _uiState.update {
            it.copy(bannerMessage = if (next) "माइक म्यूट कर दिया।" else "माइक वापस चालू है!")
        }
    }

    fun toggleKillSwitch() {
        val next = !_uiState.value.killSwitchActive
        viewModelScope.launch {
            repository.setKillSwitch(next)
            if (next) {
                wakeController.engageKillSwitch()
                liveSession.stopLiveTalk()
                liveSession.setPendingAction(null)
                speaker.stop()
                _uiState.update { it.copy(bannerMessage = "सब कुछ तुरंत रोक दिया गया है।") }
                repository.appendLog(
                    screenSummary = "Safety Kill Switch triggered by user",
                    proposedAction = "Halted Live Talk, wake service, and pending queue",
                    approved = true,
                    status = ActionStatus.BLOCKED_BY_KILLSWITCH,
                )
            } else {
                wakeController.releaseKillSwitch(resumeListening = _uiState.value.profile.wakeWordEnabled)
                _uiState.update { it.copy(bannerMessage = "मैं वापस रेडी हूँ!") }
            }
        }
    }

    fun toggleAutonomousMode(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutonomousMode(enabled)
            _uiState.update {
                it.copy(
                    bannerMessage = if (enabled) {
                        "Autonomous मोड चालू — अब मैं सीधा मदद करूँगी; Stop दबाते ही रुक जाऊँगी।"
                    } else {
                        "Confirm मोड चालू — मैसेज भेजने से पहले तुमसे पूछूँगी।"
                    },
                )
            }
        }
    }

    fun triggerSimulatedWake() {
        if (_uiState.value.killSwitchActive) {
            _uiState.update { it.copy(bannerMessage = "पहले Resume दबाओ।") }
            return
        }
        wakeController.triggerManualWake("test_button")
    }

    private fun handleWakeDetected(source: String) {
        if (liveSession.liveTalkController.isSessionActive) return
        viewModelScope.launch {
            val voice = MayaVoices.byId(_uiState.value.selectedVoiceId)
            wakeController.setTransientState(WakeState.WAKE_TRIGGERED)
            val prompt = "हाँ बोलो! मैं सुन रही हूँ — क्या पूछना या करवाना है?"
            liveSession.addBubble(
                fromMaya = true,
                text = prompt,
                tag = if (source == "voice_energy") "Wake: \"Maya\"" else voice.name,
            )
            speaker.speak(prompt, _uiState.value.isMuted, _uiState.value.killSwitchActive)
            delay(450)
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

    fun submitCommand(
        rawText: String = _uiState.value.commandInput,
        sourceTag: String? = null,
    ) {
        val text = rawText.trim()
        val image = _uiState.value.attachedImage
        if (text.isBlank() && image == null) return
        _uiState.update { it.copy(commandInput = "", attachedImage = null) }
        liveSession.processUtterance(rawText = text, sourceTag = sourceTag, attachedImage = image)
    }

    fun updateDraftEdit(value: String) {
        _uiState.update { it.copy(draftTextEdit = value) }
    }

    fun approvePendingAction() {
        val action = _uiState.value.pendingAction ?: return
        val edited = action.copy(draftText = _uiState.value.draftTextEdit.trim().ifBlank { action.draftText })
        liveSession.setPendingAction(null)

        viewModelScope.launch {
            val result = executor.runApproved(edited, killSwitchActive = _uiState.value.killSwitchActive)
            when (result) {
                is ActionResult.Executed -> {
                    liveSession.addBubble(fromMaya = true, text = result.message, tag = "Sent")
                    if (liveSession.liveTalkController.isSessionActive) {
                        liveSession.liveTalkController.pauseForMayaSpeech("माया बोल रही है…")
                    }
                    speaker.speak("हो गया, भेज दिया!", _uiState.value.isMuted, _uiState.value.killSwitchActive)
                    repository.appendLog(edited.screenSummary, edited.draftText, true, ActionStatus.EXECUTED)
                }
                is ActionResult.Blocked -> {
                    liveSession.addBubble(fromMaya = true, text = result.reason, tag = "Stopped")
                    repository.appendLog(edited.screenSummary, edited.draftText, false, ActionStatus.BLOCKED_BY_KILLSWITCH)
                }
                is ActionResult.Failed -> {
                    liveSession.addBubble(fromMaya = true, text = result.error, tag = "Heads Up", isError = true)
                    repository.appendLog(edited.screenSummary, edited.draftText, true, ActionStatus.FAILED)
                }
                is ActionResult.NeedsApproval -> Unit
            }
        }
    }

    fun dismissPendingAction() {
        val action = _uiState.value.pendingAction ?: return
        liveSession.setPendingAction(null)
        viewModelScope.launch {
            liveSession.addBubble(fromMaya = true, text = "ठीक है, अभी कैंसल कर दिया। जब बोलोगे तब भेज दूँगी।", tag = "Skipped")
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
            _uiState.update { it.copy(bannerMessage = "माया प्रोफ़ाइल अपडेट हो गई!") }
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
            _uiState.update { it.copy(bannerMessage = "पक्का याद रख लिया!") }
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
