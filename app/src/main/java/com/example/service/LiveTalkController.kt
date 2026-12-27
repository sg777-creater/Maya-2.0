package com.example.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.data.model.LiveTalkState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Background-persistent, ultra-responsive, echo-proof Live Talk loop.
 *
 * Self-echo defenses:
 * 1. Destroys SpeechRecognizer synchronously BEFORE Maya speaks so zero buffered TTS leaks back.
 * 2. Hard-gates all callbacks while [isPausedForSpeech] is true or inside [ECHO_COOLDOWN_MS].
 * 3. Checks up to 3 recognition alternatives against [isSelfEcho] and silently drops echoes.
 * 4. Keeps running across Home screen, YouTube, WhatsApp, etc. until user explicitly stops.
 */
class LiveTalkController(
    private val context: Context,
    private val onTranscriptReady: (String) -> Unit,
    private val isSelfEcho: (String) -> Boolean = { false },
    private val isMayaStillSpeaking: () -> Boolean = { false },
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var restartRunnable: Runnable? = null

    @Volatile
    private var sessionActive = false

    @Volatile
    private var isPausedForSpeech = false

    @Volatile
    private var echoGuardUntilMs = 0L

    private var consecutiveFailures = 0

    private val _state = MutableStateFlow(LiveTalkState())
    val state: StateFlow<LiveTalkState> = _state.asStateFlow()

    val isSessionActive: Boolean
        get() = sessionActive

    fun isAvailable(): Boolean = runCatching {
        SpeechRecognizer.isRecognitionAvailable(context)
    }.getOrDefault(false)

    fun hasMicPermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        android.Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    fun startLiveTalk() {
        mainHandler.post {
            if (!hasMicPermission()) {
                sessionActive = false
                _state.update {
                    it.copy(
                        isActive = false,
                        isListening = false,
                        statusHint = "माइक की परमिशन दो, फिर सीधी बात शुरू करते हैं!",
                    )
                }
                return@post
            }
            if (!isAvailable()) {
                sessionActive = false
                _state.update {
                    it.copy(
                        isActive = false,
                        isListening = false,
                        statusHint = "स्पीच सर्विस अभी उपलब्ध नहीं है — चैट बॉक्स में लिखकर बात कर लो!",
                    )
                }
                return@post
            }
            sessionActive = true
            consecutiveFailures = 0
            isPausedForSpeech = isMayaStillSpeaking()
            _state.update {
                it.copy(
                    isActive = true,
                    isSpeaking = isPausedForSpeech,
                    partialTranscript = "",
                    statusHint = "लाइव टॉक चालू है — किसी भी ऐप में रहो, मैं सुनती रहूँगी",
                )
            }
            if (!isPausedForSpeech) {
                beginListeningInternal()
            }
        }
    }

    fun stopLiveTalk() {
        sessionActive = false
        isPausedForSpeech = false
        mainHandler.post {
            cancelScheduledRestart()
            destroyRecognizer()
            _state.value = LiveTalkState(
                isActive = false,
                isListening = false,
                isSpeaking = false,
                partialTranscript = "",
                statusHint = "माया से सीधी बात करने के लिए Live Talk दबाओ",
            )
        }
    }

    /**
     * Called synchronously right before Maya starts thinking/speaking.
     * Immediately destroys SpeechRecognizer so Maya CANNOT hear her own TTS audio.
     */
    fun pauseForMayaSpeech(statusLabel: String = "माया बोल रही है…") {
        isPausedForSpeech = true
        mainHandler.post {
            cancelScheduledRestart()
            destroyRecognizer()
            if (sessionActive) {
                _state.update {
                    it.copy(
                        isListening = false,
                        isSpeaking = true,
                        partialTranscript = "",
                        statusHint = statusLabel,
                    )
                }
            }
        }
    }

    /**
     * Called only after Maya's TTS utterance fully finishes (or errors/times out).
     * Waits [ECHO_COOLDOWN_MS] so room/speaker reverb tail vanishes before reopening the mic.
     */
    fun resumeAfterMayaSpeech(extraCooldownMs: Long = ECHO_COOLDOWN_MS) {
        mainHandler.post {
            if (!sessionActive) return@post
            if (isMayaStillSpeaking()) {
                scheduleResumeCheck(300L)
                return@post
            }
            isPausedForSpeech = false
            echoGuardUntilMs = System.currentTimeMillis() + 1_200L
            _state.update {
                it.copy(isSpeaking = false, partialTranscript = "", statusHint = "बोलो, मैं सुन रही हूँ…")
            }
            scheduleRestart(delayMs = extraCooldownMs)
        }
    }

    private fun scheduleResumeCheck(delayMs: Long) {
        cancelScheduledRestart()
        val runnable = Runnable {
            if (sessionActive) {
                if (isMayaStillSpeaking()) scheduleResumeCheck(300L)
                else resumeAfterMayaSpeech(ECHO_COOLDOWN_MS)
            }
        }
        restartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun beginListeningInternal() {
        if (!sessionActive || isPausedForSpeech) return
        if (isMayaStillSpeaking()) {
            pauseForMayaSpeech()
            return
        }
        cancelScheduledRestart()

        runCatching {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext).apply {
                    setRecognitionListener(listener)
                }
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                // Snappier turn-taking for fast human-like live conversation
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 850L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 600L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 250L)
            }
            _state.update { it.copy(isListening = true, partialTranscript = "", statusHint = "सुन रही हूँ…") }
            recognizer?.startListening(intent)
        }.onFailure {
            destroyRecognizer()
            if (sessionActive) scheduleRestart(delayMs = 550L)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        cancelScheduledRestart()
        val runnable = Runnable {
            if (sessionActive && !isPausedForSpeech) {
                beginListeningInternal()
            }
        }
        restartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelScheduledRestart() {
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        restartRunnable = null
    }

    private fun destroyRecognizer() {
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    fun release() {
        stopLiveTalk()
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (!sessionActive || isPausedForSpeech || isMayaStillSpeaking()) return
            consecutiveFailures = 0
            _state.update { it.copy(isListening = true, statusHint = "सुन रही हूँ…") }
        }

        override fun onBeginningOfSpeech() {
            if (!sessionActive || isPausedForSpeech || isMayaStillSpeaking()) return
            _state.update { it.copy(isListening = true, statusHint = "हाँ, सुन रही हूँ…") }
        }

        override fun onRmsChanged(rmsdB: Float) = Unit

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            if (!sessionActive || isPausedForSpeech) return
            _state.update { it.copy(isListening = false, statusHint = "समझ रही हूँ…") }
        }

        override fun onError(error: Int) {
            // Never kill an active background Live Talk session on transient errors.
            if (!sessionActive || isPausedForSpeech) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                -> {
                    _state.update { it.copy(isListening = false, partialTranscript = "", statusHint = "बोलो, मैं यहीं हूँ…") }
                    scheduleRestart(delayMs = 280L)
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT,
                SpeechRecognizer.ERROR_AUDIO,
                -> {
                    destroyRecognizer()
                    scheduleRestart(delayMs = 600L)
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    stopLiveTalk()
                }
                else -> {
                    consecutiveFailures++
                    destroyRecognizer()
                    val delayMs = (500L * consecutiveFailures.coerceAtMost(4))
                    _state.update { it.copy(isListening = false, statusHint = "एक सेकंड, दोबारा जुड़ रही हूँ…") }
                    scheduleRestart(delayMs = delayMs)
                }
            }
        }

        override fun onResults(results: Bundle?) {
            if (!sessionActive || isPausedForSpeech || isMayaStillSpeaking()) {
                return
            }
            val alternatives = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                .orEmpty()

            if (alternatives.isEmpty()) {
                scheduleRestart(delayMs = 220L)
                return
            }

            // Pick the first candidate that is NOT Maya's own voice echo.
            val accepted = alternatives.firstOrNull { !isSelfEcho(it) }
            if (accepted == null) {
                // Silent drop of self-echo — keep listening seamlessly with zero self-reply!
                _state.update { it.copy(isListening = false, partialTranscript = "", statusHint = "बोलो, मैं सुन रही हूँ…") }
                scheduleRestart(delayMs = 300L)
                return
            }

            consecutiveFailures = 0
            // Immediately destroy recognizer BEFORE Maya begins thinking/speaking.
            isPausedForSpeech = true
            destroyRecognizer()
            _state.update { it.copy(isListening = false, partialTranscript = "", statusHint = "सोच रही हूँ…") }
            onTranscriptReady(accepted)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!sessionActive || isPausedForSpeech || isMayaStillSpeaking()) return
            if (System.currentTimeMillis() < echoGuardUntilMs) return
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotBlank() && !isSelfEcho(partial)) {
                _state.update { it.copy(partialTranscript = partial) }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    companion object {
        const val ECHO_COOLDOWN_MS = 680L
    }
}
