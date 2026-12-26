package com.example.service

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Lightweight on-device voice feedback for Maya using Android TextToSpeech.
 * Respects mute & kill switch state and degrades silently if TTS is unavailable.
 */
class MayaVoiceSpeaker(context: Context) {

    @Volatile
    private var ready = false

    @Volatile
    var enabled: Boolean = true

    private var tts: TextToSpeech? = null

    init {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts
                    val indianEnglish = Locale.forLanguageTag("en-IN")
                    val res = engine?.setLanguage(indianEnglish)
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine?.setLanguage(Locale.US)
                    }
                    engine?.setSpeechRate(1.03f)
                    engine?.setPitch(1.05f)
                    ready = true
                }
            }
        }
    }

    fun speak(text: String, muted: Boolean, killSwitchActive: Boolean) {
        if (!enabled || !ready || muted || killSwitchActive) return
        val clean = text.trim().take(280)
        if (clean.isBlank()) return
        runCatching {
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "maya_reply_${System.currentTimeMillis()}")
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        ready = false
    }
}
