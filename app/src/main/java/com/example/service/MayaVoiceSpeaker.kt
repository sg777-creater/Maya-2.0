package com.example.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.data.model.MayaVoiceProfile
import com.example.data.model.MayaVoices
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Natural multi-voice Hindi TextToSpeech engine with:
 * - 7 distinct female `hi-IN` voices tuned to warm human prosody
 * - Strict utterance ID tracking so stale callbacks never unlock the mic early
 * - Audio focus ducking (briefly lowers YouTube/music while Maya speaks, then restores)
 * - Recent-speech ring buffer powering the Live Talk self-echo shield
 */
class MayaVoiceSpeaker(context: Context) {

    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private var focusRequest: AudioFocusRequest? = null
    private val utteranceSeq = AtomicLong(0L)
    private val recentSpoken = ArrayDeque<String>()

    @Volatile
    private var activeUtteranceId: String? = null

    @Volatile
    private var ready = false

    @Volatile
    var isSpeaking: Boolean = false
        private set

    @Volatile
    var lastFinishedAtMs: Long = 0L
        private set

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
                    runCatching {
                        tts?.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build(),
                        )
                    }
                    applyProfile(currentProfile)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            if (utteranceId == null || utteranceId == activeUtteranceId) {
                                isSpeaking = true
                                onSpeakingChanged?.invoke(true)
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            handleUtteranceEnded(utteranceId)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            handleUtteranceEnded(utteranceId)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            handleUtteranceEnded(utteranceId)
                        }
                    })
                    ready = true
                }
            }
        }
    }

    private fun handleUtteranceEnded(utteranceId: String?) {
        val current = activeUtteranceId
        if (current != null && utteranceId != null && utteranceId != current) {
            return // Ignore stale callback from an interrupted older utterance.
        }
        activeUtteranceId = null
        isSpeaking = false
        lastFinishedAtMs = System.currentTimeMillis()
        abandonDuckingFocus()
        onSpeakingChanged?.invoke(false)
    }

    private fun requestDuckingFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    .setWillPauseWhenDucked(false)
                    .build()
                    .also { focusRequest = it }
                audioManager?.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager?.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        }
    }

    private fun abandonDuckingFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                audioManager?.abandonAudioFocus(null)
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

    fun speak(text: String, muted: Boolean, killSwitchActive: Boolean): Boolean {
        if (!enabled || !ready || muted || killSwitchActive) return false
        return speakInternal(text, force = false)
    }

    fun isLikelySelfEcho(heardText: String, windowMs: Long = 8_000L): Boolean {
        if (isSpeaking) return true
        val elapsed = System.currentTimeMillis() - lastFinishedAtMs
        if (lastFinishedAtMs > 0L && elapsed > windowMs) return false
        val snapshot = synchronized(recentSpoken) { recentSpoken.toList() }
        return matchesRecentSpeech(heardText, snapshot)
    }

    private fun speakInternal(text: String, force: Boolean): Boolean {
        if (!force && !enabled) return false
        val clean = normalizeForHindiTts(text).take(380)
        if (clean.isBlank()) {
            handleUtteranceEnded(activeUtteranceId)
            return false
        }
        synchronized(recentSpoken) {
            recentSpoken.addLast(clean)
            while (recentSpoken.size > 4) recentSpoken.removeFirst()
        }
        val uid = "maya_reply_${utteranceSeq.incrementAndGet()}"
        activeUtteranceId = uid
        isSpeaking = true
        onSpeakingChanged?.invoke(true)
        requestDuckingFocus()
        return runCatching {
            applyProfile(currentProfile)
            val status = tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, uid)
            if (status == TextToSpeech.ERROR) {
                handleUtteranceEnded(uid)
                false
            } else {
                true
            }
        }.getOrElse {
            handleUtteranceEnded(uid)
            false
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
            engine.setPitch(profile.pitch.coerceIn(0.85f, 1.25f))
            engine.setSpeechRate(profile.speechRate.coerceIn(0.88f, 1.12f))
        }
    }

    private fun discoverFemaleVoices(engine: TextToSpeech?): List<Voice> {
        val allVoices = runCatching { engine?.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        if (allVoices.isEmpty()) return emptyList()

        val femaleHints = listOf(
            "female", "-f-", "#female", "hia", "hic", "hid", "hif",
            "hi-in-x-hia", "hi-in-x-hic", "hi-in-x-hid", "hi-in-x-hif",
            "neural", "wavenet",
        )
        val maleExclusions = listOf("#male", "male_", "-m-", "hib", "hie", "iom", "iod", "end")

        val hindiVoices = allVoices.filter { v -> v.locale.language == "hi" }
        val relevant = hindiVoices.ifEmpty {
            allVoices.filter { v -> v.locale.country == "IN" && v.locale.language == "en" }
        }

        val scored = relevant.mapNotNull { voice ->
            val lower = voice.name.lowercase()
            if (maleExclusions.any { lower.contains(it) }) return@mapNotNull null
            var score = 0
            if (voice.locale.language == "hi" && voice.locale.country == "IN") score += 70
            else if (voice.locale.language == "hi") score += 50
            if (femaleHints.any { lower.contains(it) }) score += 55
            if (voice.quality >= Voice.QUALITY_VERY_HIGH) score += 28
            else if (voice.quality >= Voice.QUALITY_HIGH) score += 18
            else if (voice.quality >= Voice.QUALITY_NORMAL) score += 8
            if (!voice.isNetworkConnectionRequired) score += 6
            score to voice
        }

        return scored
            .sortedByDescending { it.first }
            .map { it.second }
            .distinctBy { it.name }
    }

    fun stop() {
        activeUtteranceId = null
        isSpeaking = false
        lastFinishedAtMs = System.currentTimeMillis()
        runCatching { tts?.stop() }
        abandonDuckingFocus()
        onSpeakingChanged?.invoke(false)
    }

    fun shutdown() {
        activeUtteranceId = null
        isSpeaking = false
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        abandonDuckingFocus()
        ready = false
    }

    companion object {
        private val EMOJI_OR_SYMBOL = Regex("[\\p{So}\\p{Cs}]+")
        private val MARKDOWN = Regex("[*_`#~]")
        private val PUNCTUATION = Regex("[!?,।.\"'()\\[\\]{}:;\\-–—·…]+")
        private val TECH_REPLACEMENTS = listOf(
            Regex("(?i)\\bwhatsapp\\b") to "वॉट्सऐप",
            Regex("(?i)\\byoutube\\b") to "यूट्यूब",
            Regex("(?i)\\binstagram\\b") to "इंस्टाग्राम",
            Regex("(?i)\\bchrome\\b") to "क्रोम",
            Regex("(?i)\\bsettings\\b") to "सेटिंग्स",
            Regex("(?i)\\bcamera\\b") to "कैमरा",
            Regex("(?i)\\bbattery\\b") to "बैटरी",
            Regex("(?i)\\bcharging\\b") to "चार्जिंग",
            Regex("(?i)\\bcharge\\b") to "चार्ज",
            Regex("(?i)\\blive\\s*talk\\b") to "लाइव टॉक",
            Regex("(?i)\\bmic\\b") to "माइक",
            Regex("(?i)\\bmute\\b") to "म्यूट",
            Regex("(?i)\\bfocus\\b") to "फ़ोकस",
            Regex("(?i)\\bdriving\\b") to "ड्राइविंग",
            Regex("(?i)\\bpause\\b") to "पॉज़",
            Regex("(?i)\\bresume\\b") to "रिज़्यूम",
            Regex("(?i)\\bplayback\\b") to "वीडियो",
            Regex("(?i)\\bmessage\\b|\\bmsg\\b") to "मैसेज",
            Regex("(?i)\\breply\\b") to "रिप्लाई",
            Regex("(?i)\\bapprove\\b") to "अप्रूव",
            Regex("(?i)\\bscreen\\b") to "स्क्रीन",
            Regex("(?i)\\bphone\\b") to "फ़ोन",
            Regex("(?i)\\bmaya\\b") to "माया",
            Regex("(?i)\\bmins?\\b") to "मिनट",
            Regex("(?i)\\bai\\b") to "ए आई",
        )

        fun normalizeForHindiTts(raw: String): String {
            var s = raw
                .replace(MARKDOWN, "")
                .replace(EMOJI_OR_SYMBOL, "")
                .replace("—", ", ")
                .replace("·", ", ")
                .replace("…", ", ")
                .replace("%", " प्रतिशत")
                .replace("&", " और ")
            for ((pattern, replacement) in TECH_REPLACEMENTS) {
                s = s.replace(pattern, replacement)
            }
            return s.replace(Regex("\\s{2,}"), " ").trim()
        }

        private fun normalizeForEchoCompare(raw: String): String =
            normalizeForHindiTts(raw)
                .lowercase()
                .replace(PUNCTUATION, " ")
                .replace(Regex("\\s+"), " ")
                .trim()

        /**
         * Detects when SpeechRecognizer accidentally transcribed Maya's own TTS speaker output.
         */
        fun matchesRecentSpeech(candidateRaw: String, recentMayaLines: List<String>): Boolean {
            if (recentMayaLines.isEmpty()) return false
            val cand = normalizeForEchoCompare(candidateRaw)
            if (cand.length < 3) return false
            val candWords = cand.split(" ").filter { it.length >= 2 }
            if (candWords.isEmpty()) return false

            return recentMayaLines.any { spokenRaw ->
                val spoken = normalizeForEchoCompare(spokenRaw)
                if (spoken.isBlank()) return@any false
                if (spoken.contains(cand) && candWords.size >= 2) return@any true
                if (cand.contains(spoken) && spoken.length >= 8) return@any true
                val spokenWords = spoken.split(" ").filter { it.length >= 2 }.toSet()
                val overlap = candWords.count { it in spokenWords }
                val ratio = overlap.toFloat() / candWords.size.toFloat()
                (candWords.size >= 2 && ratio >= 0.55f) || (candWords.size == 1 && candWords[0].length >= 5 && candWords[0] in spokenWords)
            }
        }
    }
}
