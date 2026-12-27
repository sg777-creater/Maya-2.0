package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.example.data.model.WakeState
import com.example.domain.WakeWordEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Lightweight on-device wake-word audio pipeline ("Maya").
 *
 * Uses AudioRecord PCM frame energy + zero-crossing heuristics with cooldown debounce
 * so there is zero cloud audio streaming while idle. A dedicated DSP hotword engine
 * (e.g., Porcupine/openWakeWord TFLite) can plug into [evaluateFrameEnergy] seamlessly.
 */
class WakeWordController(
    private val context: Context,
) : WakeWordEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var audioJob: Job? = null
    private var lastTriggerMs: Long = 0L

    private val _wakeState = MutableStateFlow(WakeState.IDLE)
    val wakeState: StateFlow<WakeState> = _wakeState.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMutedFlow: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isKilled = MutableStateFlow(false)
    val isKilledFlow: StateFlow<Boolean> = _isKilled.asStateFlow()

    private val _wakeEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val wakeEvents: SharedFlow<String> = _wakeEvents.asSharedFlow()

    @Volatile
    private var running = false

    @Volatile
    private var suspendedForLiveTalk = false

    override val isRunning: Boolean
        get() = running

    override val isMuted: Boolean
        get() = _isMuted.value

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun start() {
        if (_isKilled.value) return
        running = true
        if (_isMuted.value) {
            _wakeState.value = WakeState.MUTED
            return
        }
        _wakeState.value = WakeState.LISTENING_FOR_WAKE
        if (suspendedForLiveTalk || !hasRecordAudioPermission() || audioJob?.isActive == true) return
        startAudioLoop()
    }

    override fun stop() {
        running = false
        audioJob?.cancel()
        audioJob = null
        _audioLevel.value = 0f
        if (!_isKilled.value) {
            _wakeState.value = if (_isMuted.value) WakeState.MUTED else WakeState.IDLE
        }
    }

    fun suspendForLiveTalk() {
        suspendedForLiveTalk = true
        audioJob?.cancel()
        audioJob = null
        _audioLevel.value = 0f
    }

    fun resumeFromLiveTalk() {
        suspendedForLiveTalk = false
        if (running && !_isMuted.value && !_isKilled.value && hasRecordAudioPermission() && audioJob?.isActive != true) {
            _wakeState.value = WakeState.LISTENING_FOR_WAKE
            startAudioLoop()
        }
    }

    override fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        if (muted) {
            audioJob?.cancel()
            audioJob = null
            _audioLevel.value = 0f
            if (!_isKilled.value) _wakeState.value = WakeState.MUTED
        } else if (!_isKilled.value && running) {
            _wakeState.value = WakeState.LISTENING_FOR_WAKE
            if (!suspendedForLiveTalk && hasRecordAudioPermission()) startAudioLoop()
        } else if (!_isKilled.value) {
            _wakeState.value = WakeState.IDLE
        }
    }

    fun engageKillSwitch() {
        _isKilled.value = true
        running = false
        suspendedForLiveTalk = false
        audioJob?.cancel()
        audioJob = null
        _audioLevel.value = 0f
        _wakeState.value = WakeState.KILLED
    }

    fun releaseKillSwitch(resumeListening: Boolean) {
        _isKilled.value = false
        if (resumeListening && !_isMuted.value) {
            start()
        } else {
            _wakeState.value = if (_isMuted.value) WakeState.MUTED else WakeState.IDLE
        }
    }

    fun triggerManualWake(source: String = "manual") {
        if (_isKilled.value) return
        lastTriggerMs = System.currentTimeMillis()
        _wakeState.value = WakeState.WAKE_TRIGGERED
        _wakeEvents.tryEmit(source)
    }

    fun setTransientState(state: WakeState) {
        if (_isKilled.value && state != WakeState.KILLED) return
        _wakeState.value = state
    }

    /**
     * Pure unit-testable frame evaluator approximating a voiced "Ma-ya" energy spike
     * in speech-band zero-crossing rate.
     */
    override fun evaluateFrameEnergy(rmsNormalized: Float, zeroCrossingRate: Float): Boolean {
        val now = System.currentTimeMillis()
        val inCooldown = (now - lastTriggerMs) < 3_500L
        if (inCooldown || _isMuted.value || _isKilled.value) return false
        val speechEnergy = rmsNormalized > 0.24f
        val speechZcr = zeroCrossingRate in 0.04f..0.38f
        return speechEnergy && speechZcr
    }

    @SuppressLint("MissingPermission")
    private fun startAudioLoop() {
        audioJob = scope.launch {
            val sampleRate = 16_000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuf <= 0) {
                _wakeState.value = WakeState.LISTENING_FOR_WAKE
                return@launch
            }

            val bufferSize = maxOf(minBuf, 2048)
            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize,
                )
            }.getOrNull() ?: return@launch

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                return@launch
            }

            val pcm = ShortArray(1024)
            var sustainedVoiceFrames = 0
            try {
                recorder.startRecording()
                while (isActive && running && !_isMuted.value && !_isKilled.value) {
                    val read = recorder.read(pcm, 0, pcm.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        var zeroCrossings = 0
                        for (i in 0 until read) {
                            val norm = pcm[i] / 32768.0
                            sumSq += norm * norm
                            if (i > 0 && ((pcm[i] >= 0 && pcm[i - 1] < 0) || (pcm[i] < 0 && pcm[i - 1] >= 0))) {
                                zeroCrossings++
                            }
                        }
                        val rms = sqrt(sumSq / read).toFloat().coerceIn(0f, 1f)
                        val zcr = zeroCrossings.toFloat() / read
                        _audioLevel.value = (rms * 3.5f).coerceIn(0f, 1f)

                        if (evaluateFrameEnergy(rms, zcr)) {
                            sustainedVoiceFrames++
                            if (sustainedVoiceFrames >= 3) {
                                sustainedVoiceFrames = 0
                                triggerManualWake("voice_energy")
                            }
                        } else {
                            sustainedVoiceFrames = (sustainedVoiceFrames - 1).coerceAtLeast(0)
                        }
                    }
                    delay(40)
                }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                _audioLevel.value = 0f
            }
        }
    }
}
