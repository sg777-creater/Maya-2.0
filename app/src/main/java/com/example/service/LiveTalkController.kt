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
 * Error-resilient in-app Live Talk loop built on Android SpeechRecognizer.
 * Handles ERROR_NO_MATCH, ERROR_SPEECH_TIMEOUT, ERROR_RECOGNIZER_BUSY, and transient
 * network hiccups silently with clean cooldown restarts so natural conversation never crashes
 * or shows jarring error dialogs.
 */
class LiveTalkController(
    private val context: Context,
    private val onTranscriptReady: (String) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var restartRunnable: Runnable? = null
    private var isPausedForSpeech = false
    private var consecutiveFailures = 0

    private val _state = MutableStateFlow(LiveTalkState())
    val state: StateFlow<LiveTalkState> = _state.asStateFlow()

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
                _state.update {
                    it.copy(
                        isActive = false,
                        isListening = false,
                        statusHint = "Mic permission do, phir live baat shuru karte hain!",
                    )
                }
                return@post
            }
            if (!isAvailable()) {
                _state.update {
                    it.copy(
                        isActive = false,
                        isListening = false,
                        statusHint = "Speech service unavailable — chat box se baat kar sakte ho!",
                    )
                }
                return@post
            }
            consecutiveFailures = 0
            isPausedForSpeech = false
            _state.update {
                it.copy(
                    isActive = true,
                    isSpeaking = false,
                    partialTranscript = "",
                    statusHint = "Live talk ON — khul ke bolo, main sun rahi hoon",
                )
            }
            beginListeningInternal()
        }
    }

    fun stopLiveTalk() {
        mainHandler.post {
            cancelScheduledRestart()
            isPausedForSpeech = false
            destroyRecognizer()
            _state.value = LiveTalkState(
                isActive = false,
                isListening = false,
                isSpeaking = false,
                partialTranscript = "",
                statusHint = "Tap Live Talk to speak hands-free",
            )
        }
    }

    fun pauseForMayaSpeech() {
        mainHandler.post {
            if (!_state.value.isActive) return@post
            isPausedForSpeech = true
            cancelScheduledRestart()
            runCatching { recognizer?.stopListening() }
            runCatching { recognizer?.cancel() }
            _state.update {
                it.copy(isListening = false, isSpeaking = true, partialTranscript = "", statusHint = "Maya bol rahi hai…")
            }
        }
    }

    fun resumeAfterMayaSpeech() {
        mainHandler.post {
            if (!_state.value.isActive) return@post
            isPausedForSpeech = false
            _state.update {
                it.copy(isSpeaking = false, partialTranscript = "", statusHint = "Bolo, main sun rahi hoon…")
            }
            scheduleRestart(delayMs = 350L)
        }
    }

    private fun beginListeningInternal() {
        if (!_state.value.isActive || isPausedForSpeech) return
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
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            }
            _state.update { it.copy(isListening = true, partialTranscript = "", statusHint = "Sun rahi hoon…") }
            recognizer?.startListening(intent)
        }.onFailure {
            destroyRecognizer()
            scheduleRestart(delayMs = 700L)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        cancelScheduledRestart()
        val runnable = Runnable {
            if (_state.value.isActive && !isPausedForSpeech) {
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
        mainHandler.post {
            cancelScheduledRestart()
            destroyRecognizer()
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            consecutiveFailures = 0
            _state.update { it.copy(isListening = true, statusHint = "Sun rahi hoon…") }
        }

        override fun onBeginningOfSpeech() {
            _state.update { it.copy(isListening = true, statusHint = "Haan, sun rahi hoon…") }
        }

        override fun onRmsChanged(rmsdB: Float) = Unit

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _state.update { it.copy(isListening = false, statusHint = "Soch rahi hoon…") }
        }

        override fun onError(error: Int) {
            if (!_state.value.isActive || isPausedForSpeech) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                -> {
                    // Normal silence during live conversation — quietly listen again, zero error spam.
                    _state.update { it.copy(isListening = false, partialTranscript = "", statusHint = "Bolo, main yahin hoon…") }
                    scheduleRestart(delayMs = 420L)
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT,
                -> {
                    destroyRecognizer()
                    scheduleRestart(delayMs = 700L)
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    stopLiveTalk()
                }
                else -> {
                    // Transient network / audio hiccup — smooth retry with bounded backoff.
                    consecutiveFailures++
                    destroyRecognizer()
                    val delayMs = (600L * consecutiveFailures.coerceAtMost(4))
                    _state.update { it.copy(isListening = false, statusHint = "Ek second, dobara sun rahi hoon…") }
                    scheduleRestart(delayMs = delayMs)
                }
            }
        }

        override fun onResults(results: Bundle?) {
            val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
            if (!_state.value.isActive) return
            if (!spoken.isNullOrBlank()) {
                consecutiveFailures = 0
                isPausedForSpeech = true
                _state.update { it.copy(isListening = false, partialTranscript = "") }
                onTranscriptReady(spoken)
            } else {
                scheduleRestart(delayMs = 350L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotBlank()) {
                _state.update { it.copy(partialTranscript = partial) }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
