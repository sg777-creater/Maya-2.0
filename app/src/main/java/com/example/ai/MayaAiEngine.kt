package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.ChatBubble
import com.example.data.model.DeviceContextSnapshot
import com.example.data.model.MayaAiMode
import com.example.data.model.MemoryNote
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "MayaAiEngine"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface MayaAiResult {
    data class Success(val text: String, val modelUsed: String) : MayaAiResult
    data class Error(val message: String) : MayaAiResult
}

/**
 * Real Gemini inference engine backed by Firebase AI Logic (`Firebase.ai`) and App Check.
 * - Requires NO API key on client.
 * - Guarantees `FirebaseApp` initialization before calling `Firebase.ai(...)`.
 * - Lazy-initializes `gemini-4-hydrogen` (`ThinkingLevel.LOW`) with automatic transient failover
 *   to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`).
 * - Supports streaming multi-turn chat, factual Q&A, translation, summarization, writing,
 *   and multimodal image vision analysis.
 * - Never swallows errors into fake/mock responses; surfaces authentic error states.
 */
class MayaAiEngine(
    private val appContext: Context,
) {

    private fun buildModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String,
    ): GenerativeModel {
        val firebaseApp = ensureFirebaseApp(appContext)
            ?: throw IllegalStateException(
                "इस APK में google-services.json नहीं मिला, इसलिए Gemini AI शुरू नहीं हो सका। " +
                    "GitHub repo में app/google-services.json (या Secret: GOOGLE_SERVICES_JSON) जोड़कर नया APK बिल्ड करें।",
            )
        return Firebase.ai(
            app = firebaseApp,
            backend = GenerativeBackend.googleAI(),
        ).generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(systemPrompt) },
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private fun buildSystemPrompt(
        aiMode: MayaAiMode,
        voiceName: String,
        displayName: String,
        isLiveVoice: Boolean,
        memories: List<MemoryNote>,
        device: DeviceContextSnapshot?,
        screenSummary: String?,
    ): String = buildString {
        appendLine("You are Maya (active voice persona: $voiceName), a highly capable, intelligent AI assistant for $displayName.")
        appendLine("Primary language: Natural, clear Devanagari Hindi (देवनागरी हिंदी) — unless the user explicitly writes in English or asks for another language/translation, in which case match their requested language accurately.")
        appendLine("Write common tech words clearly in Devanagari when speaking Hindi (e.g., वॉट्सऐप, यूट्यूब, बैटरी, फ़ोन, कोड, पायथन) so Hindi TTS pronounces them cleanly.")
        appendLine("Mode instruction: ${aiMode.systemBehavior}")
        if (isLiveVoice) {
            appendLine("Live Voice Output: Keep the answer crisp, direct, accurate, and natural to listen to (usually 2–4 clean spoken sentences unless the user asks for full detail). Avoid emojis, markdown stars, or raw symbols.")
        } else {
            appendLine("Accuracy first: Give exact, truthful, complete answers like Gemini. Never invent facts, never reply with filler chatter when asked a real question. Avoid unnecessary emojis.")
        }
        if (device != null) {
            val bat = device.batteryPercent?.let { "$it%${if (device.isCharging) " (charging)" else ""}" } ?: "unknown"
            appendLine("Live device context: ${device.dayOfWeek}, ${device.dateText}, ${device.timeText}, battery: $bat.")
        }
        if (!screenSummary.isNullOrBlank()) {
            appendLine("Current visible screen context: $screenSummary")
        }
        if (memories.isNotEmpty()) {
            appendLine("User's saved memory notes (use only when genuinely relevant):")
            memories.take(8).forEach { note ->
                appendLine("- (${note.category}) ${note.content}")
            }
        }
    }

    private suspend fun runStreamingWithFallback(
        systemPrompt: String,
        history: List<Content>,
        userPrompt: String,
        image: Bitmap?,
        onDelta: (accumulated: String) -> Unit,
    ): MayaAiResult {
        val primary by lazy {
            buildModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, systemPrompt)
        }
        val fallback by lazy {
            buildModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, systemPrompt)
        }

        suspend fun invoke(model: GenerativeModel): String {
            val buffer = StringBuilder()
            val flow = if (image != null) {
                val multimodal = content {
                    image(image)
                    text(userPrompt)
                }
                model.generateContentStream(multimodal)
            } else {
                val chat = model.startChat(history = history)
                chat.sendMessageStream(userPrompt)
            }
            flow.collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onDelta(buffer.toString())
                }
            }
            return buffer.toString().trim()
        }

        return try {
            val text = try {
                withTimeout(PRIMARY_TIMEOUT_MS) { invoke(primary) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to $FALLBACK_MODEL_NAME", e)
                val fbText = withTimeout(FALLBACK_TIMEOUT_MS) { invoke(fallback) }
                return if (fbText.isNotBlank()) MayaAiResult.Success(fbText, FALLBACK_MODEL_NAME)
                else MayaAiResult.Error("Gemini ने खाली जवाब दिया। कृपया दोबारा पूछें।")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientFailure(e)) throw e
                Log.w(TAG, "Primary model hit transient error; falling back to $FALLBACK_MODEL_NAME", e)
                val fbText = withTimeout(FALLBACK_TIMEOUT_MS) { invoke(fallback) }
                return if (fbText.isNotBlank()) MayaAiResult.Success(fbText, FALLBACK_MODEL_NAME)
                else MayaAiResult.Error("Gemini ने खाली जवाब दिया। कृपया दोबारा पूछें।")
            }

            if (text.isNotBlank()) MayaAiResult.Success(text, PRIMARY_MODEL_NAME)
            else MayaAiResult.Error("Gemini ने खाली जवाब दिया। कृपया दोबारा पूछें।")
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI generation timed out after fallback attempt", e)
            MayaAiResult.Error("जवाब आने में ज़्यादा समय लग गया (Timeout)। नेटवर्क जाँचें और दोबारा कोशिश करें।")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI generation failed", e)
            MayaAiResult.Error(formatActionableError(e))
        }
    }

    private fun formatActionableError(e: Exception): String {
        val raw = e.localizedMessage ?: e.message ?: "AI request failed."
        val lower = raw.lowercase()
        return when {
            "default firebaseapp is not initialized" in lower ->
                "Firebase इस APK में शुरू नहीं हो सका (google-services.json संसाधन नहीं मिले)। कृपया नवीनतम बिल्ड किया हुआ APK इंस्टॉल करें।"
            "app check" in lower || "403" in lower ->
                "AI App Check error (403): $raw"
            "429" in lower || "quota" in lower ->
                "Gemini कोटा लिमिट अभी पूरी हो गई है (429)। थोड़ी देर बाद फिर पूछें।"
            "network" in lower || "unable to resolve" in lower || "failed to connect" in lower ->
                "इंटरनेट कनेक्शन नहीं मिल रहा है। नेटवर्क चालू करके दोबारा पूछें।"
            else -> raw
        }
    }

    suspend fun askGemini(
        userPrompt: String,
        aiMode: MayaAiMode,
        voiceName: String,
        displayName: String,
        isLiveVoice: Boolean,
        chatHistory: List<ChatBubble>,
        memories: List<MemoryNote>,
        device: DeviceContextSnapshot?,
        screenSummary: String?,
        attachedImage: Bitmap? = null,
        onDelta: (String) -> Unit,
    ): MayaAiResult {
        val systemPrompt = buildSystemPrompt(
            aiMode = aiMode,
            voiceName = voiceName,
            displayName = displayName,
            isLiveVoice = isLiveVoice,
            memories = memories,
            device = device,
            screenSummary = screenSummary,
        )

        // Build clean alternating multi-turn history starting with a user turn (last 12 messages)
        val rawTurns = chatHistory
            .filter { it.id != "welcome-1" && !it.isError && it.text.isNotBlank() }
            .takeLast(12)
        val alternating = mutableListOf<Pair<String, String>>()
        for (bubble in rawTurns) {
            val role = if (bubble.fromMaya) "model" else "user"
            if (alternating.isEmpty() && role == "model") continue
            if (alternating.isNotEmpty() && alternating.last().first == role) {
                val prev = alternating.removeAt(alternating.lastIndex)
                alternating.add(role to "${prev.second}\n${bubble.text}")
            } else {
                alternating.add(role to bubble.text)
            }
        }
        // Drop trailing user turn if present so sendMessageStream(userPrompt) alternates cleanly
        if (alternating.isNotEmpty() && alternating.last().first == "user") {
            alternating.removeAt(alternating.lastIndex)
        }
        val filteredHistory = alternating.map { (role, text) ->
            content(role) { text(text) }
        }

        return runStreamingWithFallback(
            systemPrompt = systemPrompt,
            history = filteredHistory,
            userPrompt = userPrompt,
            image = attachedImage,
            onDelta = onDelta,
        )
    }
}
