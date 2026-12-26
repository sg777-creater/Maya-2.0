package com.example.service

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.data.model.MayaVoiceProfile
import com.example.data.model.MayaVoices
import java.util.Locale

/**
 * Enhanced multi-voice TextToSpeech engine supporting 7 distinct female voice profiles.
 * Inspects installed device voices and maps each profile to a distinct female voice +
 * tailored pitch and speech rate so every voice sounds genuinely different.
 */
class MayaVoiceSpeaker(context: Context) {

    @Volatile
    private var ready = false

    @Volatile
    var enabled: Boolean = true

    @Volatile
    private var currentProfile: MayaVoiceProfile = MayaVoices.ALL.first()

    private var tts: TextToSpeech? = null
    private var rankedFemaleVoices: List<Voice> = emptyList()

    @Volatile
    var onSpeakingChanged: ((Boolean) -> Unit)? = null

    init {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    rankedFemaleVoices = discoverFemaleVoices(tts)
                    applyProfile(currentProfile)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            onSpeakingChanged?.invoke(true)
                        }

                        override fun onDone(utteranceId: String?) {
                            onSpeakingChanged?.invoke(false)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            onSpeakingChanged?.invoke(false)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            onSpeakingChanged?.invoke(false)
                        }
                    })
                    ready = true
                }
            }
        }
    }

    fun selectVoiceProfile(profile: MayaVoiceProfile) {
        currentProfile = profile
        if (ready) applyProfile(profile)
    }

    fun previewVoice(profile: MayaVoiceProfile) {
        selectVoiceProfile(profile)
        if (!ready) return
        speakInternal(profile.sampleLine, force = true)
    }

    fun installedFemaleVoiceCount(): Int = rankedFemaleVoices.size

    fun speak(text: String, muted: Boolean, killSwitchActive: Boolean) {
        if (!enabled || !ready || muted || killSwitchActive) return
        speakInternal(text, force = false)
    }

    private fun speakInternal(text: String, force: Boolean) {
        if (!force && !enabled) return
        val clean = text
            .replace(Regex("[*_`#]"), "")
            .trim()
            .take(360)
        if (clean.isBlank()) {
            onSpeakingChanged?.invoke(false)
            return
        }
        runCatching {
            applyProfile(currentProfile)
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "maya_reply_${System.currentTimeMillis()}")
        }.onFailure {
            onSpeakingChanged?.invoke(false)
        }
    }

    private fun applyProfile(profile: MayaVoiceProfile) {
        val engine = tts ?: return
        runCatching {
            val hindiLocale = Locale.forLanguageTag("hi-IN")
            if (rankedFemaleVoices.isNotEmpty()) {
                val chosen = rankedFemaleVoices[profile.voiceSlotIndex % rankedFemaleVoices.size]
                engine.voice = chosen
            } else {
                val res = engine.isLanguageAvailable(hindiLocale)
                if (res == TextToSpeech.LANG_AVAILABLE ||
                    res == TextToSpeech.LANG_COUNTRY_AVAILABLE ||
                    res == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE
                ) {
                    engine.language = hindiLocale
                } else {
                    engine.language = Locale.forLanguageTag("hi")
                }
            }
            engine.setPitch(profile.pitch.coerceIn(0.75f, 1.45f))
            engine.setSpeechRate(profile.speechRate.coerceIn(0.78f, 1.25f))
        }
    }

    private fun discoverFemaleVoices(engine: TextToSpeech?): List<Voice> {
        val allVoices = runCatching { engine?.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        if (allVoices.isEmpty()) return emptyList()

        val femaleHints = listOf(
            "female", "-f-", "#female", "hia", "hic", "hid", "hif", "hi-in-x-hia", "hi-in-x-hic",
            "hi-in-x-hid", "hi-in-x-hif",
        )
        val maleExclusions = listOf("#male", "male_", "-m-", "hib", "hie", "iom", "iod", "end")

        // Strictly prefer offline Hindi voices first, then any Hindi voices.
        val hindiOffline = allVoices.filter { v ->
            v.locale.language == "hi" && !v.isNetworkConnectionRequired
        }
        val hindiAny = hindiOffline.ifEmpty {
            allVoices.filter { v -> v.locale.language == "hi" }
        }
        val relevant = hindiAny.ifEmpty {
            allVoices.filter { v -> v.locale.country == "IN" && v.locale.language == "en" }
        }

        val scored = relevant.mapNotNull { voice ->
            val lower = voice.name.lowercase()
            if (maleExclusions.any { lower.contains(it) }) return@mapNotNull null
            var score = 0
            if (voice.locale.language == "hi" && voice.locale.country == "IN") score += 60
            else if (voice.locale.language == "hi") score += 45
            if (femaleHints.any { lower.contains(it) }) score += 50
            if (voice.quality >= Voice.QUALITY_HIGH) score += 8
            if (!voice.isNetworkConnectionRequired) score += 6
            score to voice
        }

        return scored
            .sortedByDescending { it.first }
            .map { it.second }
            .distinctBy { it.name }
    }

    fun stop() {
        runCatching { tts?.stop() }
        onSpeakingChanged?.invoke(false)
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        ready = false
    }
}
