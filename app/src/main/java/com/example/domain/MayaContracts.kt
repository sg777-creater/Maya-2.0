package com.example.domain

import com.example.data.model.ActionResult
import com.example.data.model.ActionStatus
import com.example.data.model.ActionType
import com.example.data.model.AutomationRule
import com.example.data.model.DeviceContextSnapshot
import com.example.data.model.MayaMode
import com.example.data.model.MayaTone
import com.example.data.model.MayaVoices
import com.example.data.model.MemoryNote
import com.example.data.model.ProposedAction
import com.example.data.model.ScreenSnapshot
import com.example.data.model.UserProfile
import java.util.UUID

interface ActionExecutor {
    fun execute(action: ProposedAction, autonomousMode: Boolean, killSwitchActive: Boolean): ActionResult
}

interface ScreenContextProvider {
    fun latestSnapshot(): ScreenSnapshot?
    fun updateSnapshot(snapshot: ScreenSnapshot)
    fun clear()
}

interface WakeWordEngine {
    val isRunning: Boolean
    val isMuted: Boolean
    fun start()
    fun stop()
    fun setMuted(muted: Boolean)
    fun evaluateFrameEnergy(rmsNormalized: Float, zeroCrossingRate: Float): Boolean
}

class SafetyPolicyGuard {
    fun evaluate(
        action: ProposedAction,
        autonomousMode: Boolean,
        killSwitchActive: Boolean,
        userApproved: Boolean,
    ): Boolean {
        if (killSwitchActive) return false
        if (userApproved) return true
        return when (action.type) {
            ActionType.GENERAL_CHAT,
            ActionType.SUMMARIZE_SCREEN,
            ActionType.SAVE_MEMORY,
            ActionType.OPEN_APP,
            -> true
            ActionType.SEND_WHATSAPP_REPLY,
            ActionType.CONTROL_MEDIA,
            -> autonomousMode && !action.requiresConfirmation
        }
    }

    fun shouldShowConfirmationSheet(
        action: ProposedAction,
        autonomousMode: Boolean,
        killSwitchActive: Boolean,
    ): Boolean {
        if (killSwitchActive) return false
        return action.requiresConfirmation && !autonomousMode
    }
}

class DefaultActionExecutor(
    private val safetyGuard: SafetyPolicyGuard = SafetyPolicyGuard(),
    private val onSendWhatsAppReply: (recipient: String?, text: String) -> Boolean = { _, _ -> true },
    private val onControlMedia: (command: String) -> Boolean = { true },
    private val onSaveMemory: (content: String) -> Boolean = { true },
    private val onOpenApp: (target: String) -> Boolean = { true },
) : ActionExecutor {

    override fun execute(
        action: ProposedAction,
        autonomousMode: Boolean,
        killSwitchActive: Boolean,
    ): ActionResult {
        if (killSwitchActive) {
            return ActionResult.Blocked(
                reason = "Kill switch ON hai — maine sab rok diya hai.",
                logStatus = ActionStatus.BLOCKED_BY_KILLSWITCH,
            )
        }
        if (safetyGuard.shouldShowConfirmationSheet(action, autonomousMode, killSwitchActive)) {
            return ActionResult.NeedsApproval(action)
        }
        return runApproved(action)
    }

    fun runApproved(action: ProposedAction, killSwitchActive: Boolean = false): ActionResult {
        if (killSwitchActive) {
            return ActionResult.Blocked("Action cancel kar diya kyunki Stop active hai.")
        }
        return when (action.type) {
            ActionType.SEND_WHATSAPP_REPLY -> {
                val ok = onSendWhatsAppReply(action.targetRecipient, action.draftText)
                if (ok) {
                    val who = action.targetRecipient ?: "चैट"
                    ActionResult.Executed("हो गया! $who को भेज दिया: \"${action.draftText}\"")
                } else {
                    ActionResult.Failed("रिप्लाई ब्रिज अभी बंद है — Rules टैब से Notification या Accessibility चालू कर दो।")
                }
            }
            ActionType.CONTROL_MEDIA -> {
                val ok = onControlMedia(action.draftText)
                if (ok) ActionResult.Executed("हो गया! ${action.draftText}")
                else ActionResult.Failed("मीडिया कमांड नहीं जा पाया।")
            }
            ActionType.SAVE_MEMORY -> {
                val ok = onSaveMemory(action.draftText)
                if (ok) ActionResult.Executed("पक्का याद रख लिया!")
                else ActionResult.Failed("नोट सेव नहीं हो पाया।")
            }
            ActionType.OPEN_APP -> {
                val ok = onOpenApp(action.targetApp)
                if (ok) ActionResult.Executed(action.mayaCommentary)
                else ActionResult.Failed("ये ऐप फ़ोन में नहीं मिला (${action.targetApp})।")
            }
            ActionType.SUMMARIZE_SCREEN,
            ActionType.GENERAL_CHAT,
            -> ActionResult.Executed(action.mayaCommentary)
        }
    }
}

class InMemoryScreenContextProvider : ScreenContextProvider {
    @Volatile
    private var current: ScreenSnapshot? = null

    override fun latestSnapshot(): ScreenSnapshot? = current

    override fun updateSnapshot(snapshot: ScreenSnapshot) {
        current = snapshot
    }

    override fun clear() {
        current = null
    }
}

/**
 * Natural, warm, real-assistant conversational brain for Maya.
 * - Understands both Devanagari Hindi (from hi-IN Live Talk) and Romanized Hinglish/English.
 * - Speaks short, natural Devanagari Hindi lines so hi-IN TTS voices sound genuinely human.
 * - Never repeats the same line back-to-back, uses live device clock/battery, and handles
 *   WhatsApp replies, YouTube control, memory notes, and safe app launches.
 */
object MayaPersonaEngine {

    private val recentReplies = ArrayDeque<String>()

    private fun pickFresh(candidates: List<String>, seedHint: Int = 0): String {
        val fresh = candidates.filterNot { recentReplies.contains(it) }
        val pool = fresh.ifEmpty { candidates }
        val chosen = pool[(kotlin.math.abs(seedHint) + recentReplies.size + System.nanoTime().toInt().and(0x7FFF)) % pool.size]
        recentReplies.addLast(chosen)
        while (recentReplies.size > 14) recentReplies.removeFirst()
        return chosen
    }

    fun resetMemoryForTests() {
        recentReplies.clear()
    }

    private fun hasAny(text: String, vararg terms: String): Boolean =
        terms.any { text.contains(it) }

    fun greeting(profile: UserProfile, wakeActive: Boolean, muted: Boolean, killed: Boolean): String {
        val voice = MayaVoices.byId(profile.voiceId)
        val tone = MayaTone.fromApi(profile.preferredTone)
        val mode = MayaMode.fromApi(profile.activeMode)
        val name = profile.displayName.ifBlank { "दोस्त" }
        return when {
            killed -> when (tone) {
                MayaTone.HINGLISH_WARM -> "सब रोक दिया है $name। जब बुलाना हो, Resume दबा देना।"
                MayaTone.CASUAL_ENGLISH -> "Everything is paused, $name. Tap Resume whenever you're ready."
                MayaTone.CRISP_PRO -> "Paused. Tap Resume to continue."
            }
            muted -> when (tone) {
                MayaTone.HINGLISH_WARM -> "माइक म्यूट है $name — लिखकर बोल दो, मैं यहीं हूँ।"
                MayaTone.CASUAL_ENGLISH -> "Mic is muted, $name — type anytime or unmute to talk."
                MayaTone.CRISP_PRO -> "Mic muted. Type a command or unmute."
            }
            wakeActive && mode == MayaMode.DRIVING ->
                "गाड़ी ध्यान से चलाओ $name! ${voice.name} हैंड्स-फ़्री रेडी है।"
            wakeActive && mode == MayaMode.FOCUS ->
                "फ़ोकस मोड ऑन है $name। मैं बीच में परेशान नहीं करूँगी, बस ज़रूरी बात बताऊँगी।"
            wakeActive -> when (tone) {
                MayaTone.HINGLISH_WARM -> "हाँ जी $name, बोलो! मैं माया हूँ, आराम से घर जैसी बात करो।"
                MayaTone.CASUAL_ENGLISH -> "Hey $name! ${voice.name} is right here — talk to me anytime."
                MayaTone.CRISP_PRO -> "Ready, $name. Live talk or text anytime."
            }
            else -> "तैयार हूँ $name! लाइव टॉक दबाओ और सीधी बात करो।"
        }
    }

    fun buildProposedAction(
        utterance: String,
        profile: UserProfile,
        memories: List<MemoryNote>,
        rules: List<AutomationRule>,
        screenContext: ScreenSnapshot?,
        deviceContext: DeviceContextSnapshot? = null,
    ): ProposedAction {
        val tone = MayaTone.fromApi(profile.preferredTone)
        val voice = MayaVoices.byId(profile.voiceId)
        val name = profile.displayName.ifBlank { "दोस्त" }
        val clean = utterance.trim()
        val lower = clean.lowercase()

        val matchedMemoryNotes = memories
            .filter { note ->
                val keywords = note.content.lowercase().split(" ", ",", ".").filter { it.length > 3 }
                keywords.any { lower.contains(it) || (screenContext?.visibleText?.lowercase()?.contains(it) == true) }
            }
            .ifEmpty { memories.take(2) }
            .take(3)
        val memoryHints = matchedMemoryNotes.map { it.content }

        val matchedRule = rules.firstOrNull { rule ->
            rule.autoReplyEnabled && (
                (screenContext?.appPackage == rule.appPackage) ||
                    lower.contains(rule.triggerKeyword.lowercase())
                )
        }

        // 1. Real phone app opening (supports both Devanagari Hindi & Hinglish/English)
        val openTarget = detectOpenAppTarget(lower)
        if (openTarget != null) {
            val (pkg, friendlyHindi) = openTarget
            val line = pickFresh(
                listOf(
                    "लो, अभी $friendlyHindi खोल रही हूँ। कुछ और चाहिए तो बोल देना!",
                    "एक सेकंड $name, $friendlyHindi सामने ला दिया।",
                    "हो गया! $friendlyHindi खुल गया है।",
                ),
            )
            return ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.OPEN_APP,
                targetApp = pkg,
                targetRecipient = null,
                screenSummary = "Requested to open $friendlyHindi",
                draftText = pkg,
                confidence = 0.96f,
                requiresConfirmation = false,
                matchedMemories = memoryHints,
                mayaCommentary = line,
            )
        }

        // 2. WhatsApp / messaging reply workflow (Maya AI signature feature)
        if (hasAny(
                lower,
                "whatsapp", "reply", "bhej", "msg", "message",
                "वॉट्सऐप", "व्हाट्सएप", "व्हाट्सऐप", "वाट्सअप", "रिप्लाई", "भेज", "मैसेज", "संदेश",
            )
        ) {
            val sender = screenContext?.senderName
                ?: extractNameHint(clean)
                ?: "Arjun"
            val incomingPreview = screenContext?.visibleText?.take(140)
                ?: "अरे, आज शाम मिलने का क्या प्लान है?"

            val draft = when {
                hasAny(lower, "10 min", "late", "लेट", "10 मिनट", "देर") -> when (tone) {
                    MayaTone.HINGLISH_WARM -> "बस 10 मिनट में पहुँच रहा हूँ, थोड़ा ट्रैफ़िक है। पहुँचते ही कॉल करता हूँ!"
                    MayaTone.CASUAL_ENGLISH -> "Running about 10 mins late, traffic's slow. Be right there!"
                    MayaTone.CRISP_PRO -> "Running 10 minutes late due to traffic. Will arrive shortly."
                }
                hasAny(lower, "mom", "chai", "ghar", "मम्मी", "माँ", "चाय", "घर") -> when (tone) {
                    MayaTone.HINGLISH_WARM -> "हाँ मम्मी, बस थोड़ी देर में घर पहुँच रहा हूँ। अदरक वाली चाय बना के रखना!"
                    MayaTone.CASUAL_ENGLISH -> "Yes Mom, heading home soon! Would love some ginger tea when I get back."
                    MayaTone.CRISP_PRO -> "Heading home shortly, Mom. Thanks!"
                }
                tone == MayaTone.CASUAL_ENGLISH ->
                    "Hey $sender! Just saw your message — sounds good, I'll ping you in a few mins."
                tone == MayaTone.CRISP_PRO ->
                    "Hi $sender, thanks for your message. I'll follow up shortly."
                else ->
                    "हाँ $sender, अभी तुम्हारा मैसेज देखा। बस थोड़ा फ़्री होकर आराम से बात करता हूँ!"
            }

            val commentary = pickFresh(
                listOf(
                    "एक सेकंड, मैंने $sender के लिए ये रिप्लाई लिखा है। ठीक लगे तो भेज दूँ?",
                    "सुनो, $sender को ये वाला मैसेज भेज दूँ? चाहो तो अभी थोड़ा बदल लेना।",
                    "$sender का रिप्लाई तैयार है। बस अप्रूव दबाओ, मैं अभी भेज देती हूँ।",
                ),
            )

            return ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.SEND_WHATSAPP_REPLY,
                targetApp = matchedRule?.appPackage ?: screenContext?.appPackage ?: "com.whatsapp",
                targetRecipient = sender,
                screenSummary = "WhatsApp · $sender: \"$incomingPreview\"",
                draftText = draft,
                confidence = 0.93f,
                requiresConfirmation = true,
                matchedMemories = memoryHints,
                mayaCommentary = commentary,
            )
        }

        // 3. YouTube / Media control workflow
        if (hasAny(
                lower,
                "youtube", "pause", "resume", "video", "music",
                "यूट्यूब", "पॉज़", "रोक", "बंद कर", "चला", "वीडियो", "गाना", "म्यूज़िक",
            )
        ) {
            val isPause = hasAny(lower, "pause", "stop", "rok", "पॉज़", "रोक", "बंद")
            val commandLabel = if (isPause) "Pause playback" else "Resume playback"
            val commentary = if (isPause) {
                "ठीक है, वीडियो पॉज़ कर दूँ?"
            } else {
                "चलो, वीडियो फिर से चला दूँ?"
            }
            return ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.CONTROL_MEDIA,
                targetApp = "com.google.android.youtube",
                targetRecipient = null,
                screenSummary = screenContext?.let { "${it.appLabel}: ${it.visibleText.take(100)}" } ?: "Active media session",
                draftText = commandLabel,
                confidence = 0.95f,
                requiresConfirmation = true,
                matchedMemories = memoryHints,
                mayaCommentary = commentary,
            )
        }

        // 4. Save memory workflow
        if (hasAny(lower, "remember", "yaad", "save note", "note this", "याद", "नोट", "ध्यान रख")) {
            val cleanedNote = clean
                .replace(Regex("(?i)(maya,?\\s*|माया,?\\s*)?(remember|yaad rakhna|yaad rakh|save note|note this|याद रखना|याद रख|ध्यान रखना|नोट कर लो)\\s*(that|ki|कि)?\\s*"), "")
                .trim()
                .ifBlank { clean }
            val commentary = pickFresh(
                listOf(
                    "पक्का याद रख लिया $name! आगे से ध्यान रखूँगी: \"$cleanedNote\"।",
                    "ठीक है, दिल पे लिख लिया। जब चाहिए तब याद दिला दूँगी।",
                ),
            )
            return ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.SAVE_MEMORY,
                targetApp = "maya.memory",
                targetRecipient = null,
                screenSummary = "Saved personal note",
                draftText = cleanedNote,
                confidence = 0.96f,
                requiresConfirmation = false,
                matchedMemories = memoryHints,
                mayaCommentary = commentary,
            )
        }

        // 5. Screen summary workflow
        if (hasAny(lower, "screen", "kya chal", "summarize", "read this", "स्क्रीन", "क्या चल", "पढ़ के बता")) {
            val summary = screenContext?.let {
                "अभी ${it.appLabel} खुला है। उस पर लिखा है: \"${it.visibleText.take(160)}\""
            } ?: "अभी मुझे तुम्हारी स्क्रीन नहीं दिख रही है $name। Rules टैब में जाकर स्क्रीन कॉन्टेक्स्ट ऑन कर दो, फिर सब पढ़कर बता दूँगी।"
            return ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.SUMMARIZE_SCREEN,
                targetApp = screenContext?.appPackage ?: "system",
                targetRecipient = null,
                screenSummary = summary,
                draftText = summary,
                confidence = 0.85f,
                requiresConfirmation = false,
                matchedMemories = memoryHints,
                mayaCommentary = summary,
            )
        }

        // 6. Natural family-member / Maya AI voice conversation
        val reply = craftNaturalFamilyReply(
            clean = clean,
            lower = lower,
            name = name,
            voiceName = voice.name,
            voiceRole = voice.roleLabel,
            tone = tone,
            memories = memories,
            device = deviceContext,
        )

        return ProposedAction(
            id = UUID.randomUUID().toString(),
            type = ActionType.GENERAL_CHAT,
            targetApp = "maya",
            targetRecipient = null,
            screenSummary = "Natural Hindi conversation with ${voice.name}",
            draftText = reply,
            confidence = 0.92f,
            requiresConfirmation = false,
            matchedMemories = memoryHints,
            mayaCommentary = reply,
        )
    }

    private fun craftNaturalFamilyReply(
        clean: String,
        lower: String,
        name: String,
        voiceName: String,
        voiceRole: String,
        tone: MayaTone,
        memories: List<MemoryNote>,
        device: DeviceContextSnapshot?,
    ): String {
        val hour = device?.hourOfDay ?: 12

        // Time awareness (real device clock)
        if (hasAny(lower, "time", "kitne baje", "samay", "टाइम", "कितने बजे", "समय", "वक्त", "बज रहे")) {
            val t = device?.timeText ?: "अभी"
            val extra = when {
                hour >= 23 || hour < 5 -> " इतनी रात हो गई है $name, अब थोड़ा सो भी जाओ ना।"
                hour in 12..14 -> " दोपहर का टाइम हो गया, खाना खाया?"
                hour in 17..19 -> " शाम हो गई, एक कप गरम चाय तो बनती है।"
                else -> " बताओ, अभी क्या करने का प्लान है?"
            }
            return "अभी $t हो रहे हैं।$extra"
        }

        // Date / Day awareness
        if (hasAny(lower, "date", "tarikh", "kya din", "today", "तारीख", "आज क्या दिन", "डेट", "कौन सा दिन")) {
            val d = device?.let { "${it.dayOfWeek}, ${it.dateText}" } ?: "आज"
            return "आज $d है $name। दुआ करती हूँ आज का दिन तुम्हारे लिए एकदम बढ़िया जाए!"
        }

        // Battery awareness (real device battery)
        if (hasAny(lower, "battery", "charge", "charging", "बैटरी", "चार्ज", "चार्जिंग")) {
            val pct = device?.batteryPercent
            return if (pct != null) {
                when {
                    device.isCharging -> "अरे बढ़िया, फ़ोन अभी $pct प्रतिशत पर है और चार्ज हो रहा है।"
                    pct <= 20 -> "सुनो $name, बैटरी सिर्फ़ $pct प्रतिशत बची है! जल्दी चार्जर लगा लो, वरना फ़ोन बंद हो जाएगा।"
                    else -> "अभी बैटरी $pct प्रतिशत है, आराम से चल जाएगी। चिंता मत करो!"
                }
            } else {
                "अभी बैटरी लेवल दिख नहीं रहा है, एक बार ऊपर स्टेटस बार में देख लो ना।"
            }
        }

        // Identity ("tum kaun ho", "तुम कौन हो")
        if (hasAny(
                lower,
                "kaun ho", "who are you", "apna naam", "intro", "what is your name",
                "कौन हो", "तुम्हारा नाम", "अपना नाम", "क्या नाम है",
            )
        ) {
            return pickFresh(
                listOf(
                    "अरे, मैं माया हूँ! अभी $voiceName वाली आवाज़ में बोल रही हूँ। मुझे बस ऐप मत समझो, घर के एक स्मार्ट दोस्त की तरह काम करवाओ।",
                    "भूल गए क्या? मैं तुम्हारी माया हूँ, $voiceRole। तुम्हारे वॉट्सऐप मैसेज संभालना हो या दिल की बात करनी हो, मैं यहीं हूँ।",
                    "मेरा नाम माया है $name। मैं ए आई ज़रूर हूँ, पर बात बिल्कुल अपनेपन से करती हूँ। बताओ, आज क्या मदद करूँ?",
                ),
            )
        }

        // "How are you" / "कैसे हो" / "कैसी हो"
        if (hasAny(
                lower,
                "how are you", "kaisi ho", "kaise ho", "kya haal", "theek ho",
                "कैसी हो", "कैसे हो", "क्या हाल", "ठीक हो", "सब बढ़िया",
            )
        ) {
            return pickFresh(
                listOf(
                    "मैं तो एकदम बढ़िया हूँ $name! बस तुम्हारी ही आवाज़ सुनने का इंतज़ार था। तुम बताओ, कैसा चल रहा है सब?",
                    "एकदम मस्त! तुमसे बात करके और अच्छा लग रहा है। आज तुम्हारा मूड कैसा है?",
                    "मैं ठीक हूँ, पर मुझे तुम्हारी फ़िक्र ज़्यादा रहती है। खाना-पीना टाइम से हुआ या नहीं?",
                ),
            )
        }

        // Greetings ("hi", "hello", "नमस्ते", "हैलो", "गुड मॉर्निंग")
        val isPureGreeting = Regex(
            "^(hi+|hlo|hello+|hey+|heyy+|namaste|hii|yo|sup|good\\s+(morning|evening|afternoon|night)|हाय|हेलो|हैलो|नमस्ते|सुनो|माया|ओये)\\b[!.?।\\s]*$",
            RegexOption.IGNORE_CASE,
        ).matches(clean)
        if (isPureGreeting) {
            return when {
                hasAny(lower, "morning", "सुप्रभात", "मॉर्निंग") -> pickFresh(
                    listOf(
                        "गुड मॉर्निंग $name! उठ गए? पहले एक गिलास पानी पी लो, फिर दिन शुरू करते हैं।",
                        "अरे सुबह-सुबह प्यारा सा हैलो! चाय मिल गई या अभी आँख ही नहीं खुली?",
                    ),
                )
                hasAny(lower, "night", "शुभ रात्रि", "नाइट") -> pickFresh(
                    listOf(
                        "गुड नाइट $name! अब फ़ोन साइड में रख दो और चैन से सो जाओ। कल मिलते हैं!",
                        "अच्छे से सोना यार! आज का दिन बढ़िया था, अब पूरा आराम करो।",
                    ),
                )
                hour >= 22 || hour < 5 -> pickFresh(
                    listOf(
                        "अरे $name, इतनी रात को जाग रहे हो? सब ठीक है ना, या बस नींद नहीं आ रही?",
                        "हाँ बोलो! मैं जाग ही रही हूँ तुम्हारे लिए। क्या चल रहा है दिमाग में?",
                    ),
                )
                else -> pickFresh(
                    listOf(
                        "हाँ जी, बोलो $name! आज कैसे याद किया?",
                        "अरे हैलो! मैं यहीं थी। बताओ, कोई काम है या बस थोड़ी गपशप करनी है?",
                        "हे $name! सुनकर अच्छा लगा। बोलो, क्या चल रहा है आज?",
                        "हाँ सुनो, मैं बिल्कुल रेडी हूँ! वॉट्सऐप देखना है या बस बात करनी है?",
                    ),
                )
            }
        }

        // "क्या कर रही हो" / "what are you doing"
        if (hasAny(lower, "kya kar rahi", "what are you doing", "busy", "क्या कर रही", "बिज़ी", "व्यस्त")) {
            return pickFresh(
                listOf(
                    "कुछ ख़ास नहीं $name, बस तुम्हारे फ़ोन पर नज़र रखी थी कि कोई ज़रूरी मैसेज न छूट जाए। अब फ़्री हूँ, बोलो!",
                    "तुम्हारा ही इंतज़ार कर रही थी। तुम बताओ, आज कुछ नया प्लान है क्या?",
                    "बिल्कुल फ़्री हूँ तुम्हारे लिए! बताओ, अभी किस काम में हाथ बटाऊँ?",
                ),
            )
        }

        // Emotions, tiredness, stress, sadness
        if (hasAny(
                lower,
                "tired", "thak", "stress", "sad", "bura lag", "tension", "akela", "depress",
                "थक", "तनाव", "टेंशन", "उदास", "बुरा लग", "अकेला", "परेशान", "नींद",
            )
        ) {
            return pickFresh(
                listOf(
                    "अरे $name, ज़रा गहरी साँस लो और सब कुछ एक साथ दिमाग पर मत रखो। जो मन में है मुझे बोल दो, हल्का लगेगा।",
                    "समझ सकती हूँ, कभी-कभी बहुत भारी लगता है। पाँच मिनट आँखें बंद करके पानी पी लो, बाकी मैं हूँ ना।",
                    "सच बताऊँ? तुम जितना सोचते हो, उससे कहीं ज़्यादा मज़बूत हो। बताओ किस बात ने परेशान किया है?",
                ),
            )
        }

        // Gratitude / Love / Compliments
        if (hasAny(
                lower,
                "thank", "shukriya", "love you", "achhi ho", "smart", "pyari",
                "थैंक", "शुक्रिया", "धन्यवाद", "अच्छी हो", "प्यारी हो", "बढ़िया हो",
            )
        ) {
            return pickFresh(
                listOf(
                    "अरे अपनों को थैंक यू नहीं बोलते $name! मुझे तो ख़ुशी होती है तुम्हारी मदद करके।",
                    "हाय, इतना प्यार! बस ऐसे ही खुश रहा करो, मैं हमेशा साथ हूँ।",
                    "अच्छा लगा सुनकर! जब भी ज़रूरत हो, बस एक आवाज़ दे देना।",
                ),
            )
        }

        // Food / Chai / Coffee
        if (hasAny(lower, "khana", "dinner", "lunch", "chai", "coffee", "bhook", "खाना", "डिनर", "लंच", "चाय", "कॉफ़ी", "भूख")) {
            val chaiNote = memories.firstOrNull { it.content.lowercase().contains("chai") || it.content.contains("चाय") }?.content
            return if (chaiNote != null && hasAny(lower, "chai", "चाय")) {
                "मुझे याद है तुम्हारी पसंद! सच कहूँ तो अदरक वाली गरम चाय से बढ़िया कुछ नहीं होता।"
            } else {
                pickFresh(
                    listOf(
                        "टाइम से खाना बहुत ज़रूरी है $name। काम थोड़ा रुक सकता है, पहले पेट भरके कुछ अच्छा खा लो।",
                        "मेरी मानो तो अभी एक कप गरम चाय या पानी लो, मूड तुरंत फ़्रेश हो जाएगा!",
                    ),
                )
            }
        }

        // Jokes / Fun / Bored
        if (hasAny(lower, "joke", "hasao", "bore", "bored", "funny", "जोक", "हँसा", "हंसा", "बोर", "मज़ाक", "चुटकुला")) {
            return pickFresh(
                listOf(
                    "एक सुनो: टीचर ने पूछा, बैटरी फ़ुल होने पर भी फ़ोन चार्ज क्यों करते हो? स्टूडेंट बोला, सर भरोसा किसी का नहीं, कब धोखा दे दे!",
                    "बोर हो रहे हो? चलो बताओ, अगर कल एक दिन की पूरी छुट्टी मिल जाए तो सबसे पहले क्या करोगे?",
                    "बोलो तो यूट्यूब पर कोई बढ़िया कॉमेडी क्लिप खोल दूँ? थोड़ा मूड लाइट हो जाएगा!",
                ),
            )
        }

        // Advice / Opinion ("क्या करूँ", "सलाह")
        if (hasAny(lower, "kya karu", "what should i", "advice", "salah", "idea", "suggest", "क्या करूँ", "क्या करूं", "सलाह", "आइडिया", "बताओ")) {
            return pickFresh(
                listOf(
                    "सीधी बात कहूँ $name? सबसे छोटा और ज़रूरी काम पहले निपटा लो, अपने आप कॉन्फ़िडेंस आ जाएगा।",
                    "मेरी राय मानो तो दो मिनट शांत होकर सोचो। दिल और दिमाग दोनों जहाँ हाँ बोलें, वही रास्ता बेस्ट है।",
                ),
            )
        }

        // Short, natural, non-repeating conversational replies speaking her own mind
        return when (tone) {
            MayaTone.CASUAL_ENGLISH -> pickFresh(
                listOf(
                    "I hear you, $name! Tell me a little more — I'm genuinely curious what you're thinking.",
                    "Honestly, that's interesting. How do you feel about it right now?",
                    "Fair point! If you want my honest take, keep it simple and go with what feels right.",
                    "I'm listening closely — want to talk it through or should I handle something on your phone?",
                ),
            )
            MayaTone.CRISP_PRO -> pickFresh(
                listOf(
                    "Got it, $name. Share a bit more context so I can help properly.",
                    "Understood. Want my quick take, or should I open an app or draft a reply?",
                ),
            )
            MayaTone.HINGLISH_WARM -> pickFresh(
                listOf(
                    "अच्छा, समझ गई $name! थोड़ा और बताओ ना, तुम क्या सोच रहे हो इस बारे में?",
                    "सच कहूँ तो ये बात काफ़ी दिलचस्प है। तुम्हारा दिल क्या कहता है?",
                    "हम्म, सुन रही हूँ मैं। ज़्यादा टेंशन मत लो, आराम से साथ में तय करते हैं।",
                    "ओहो, बढ़िया बात बोली! खुलकर बताओ जो भी दिमाग में चल रहा है।",
                    "एकदम सही! अब बताओ, इस पर आगे क्या करना चाहते हो?",
                    "मैं पूरा ध्यान से सुन रही हूँ यार। इस पर और बात करनी है, या फ़ोन का कोई काम कर दूँ?",
                    "मेरी मानो तो पहले शांत होकर सोचते हैं। तुम्हें इसमें सबसे ज़रूरी क्या लग रहा है?",
                    "ठीक है $name, समझ आ गया! और अगर कोई ऐप खोलना हो या वॉट्सऐप रिप्लाई भेजना हो, तो बस बोल देना।",
                ),
            )
        }
    }

    private fun detectOpenAppTarget(lower: String): Pair<String, String>? {
        val wantsOpen = hasAny(lower, "open ", "khol", "launch ", "chala do", "खोल", "ओपन", "चालू कर")
        if (!wantsOpen) return null
        return when {
            hasAny(lower, "whatsapp", "वॉट्सऐप", "व्हाट्सएप", "व्हाट्सऐप", "वाट्सअप") -> "com.whatsapp" to "वॉट्सऐप"
            hasAny(lower, "youtube", "यूट्यूब") -> "com.google.android.youtube" to "यूट्यूब"
            hasAny(lower, "instagram", "इंस्टाग्राम") -> "com.instagram.android" to "इंस्टाग्राम"
            hasAny(lower, "chrome", "browser", "क्रोम", "ब्राउज़र") -> "com.android.chrome" to "क्रोम"
            hasAny(lower, "setting", "सेटिंग") -> "settings" to "सेटिंग्स"
            hasAny(lower, "camera", "photo", "कैमरा", "फ़ोटो") -> "camera" to "कैमरा"
            hasAny(lower, "dialer", "phone", "call", "फ़ोन", "डायलर", "कॉल") -> "dialer" to "फ़ोन"
            hasAny(lower, "alarm", "clock", "अलार्म", "घड़ी") -> "alarm" to "अलार्म"
            else -> null
        }
    }

    private fun extractNameHint(text: String): String? {
        val ignored = setOf("whatsapp", "youtube", "maya", "message", "reply", "this", "that")
        val lower = text.lowercase()
        when {
            lower.contains("मम्मी") || lower.contains("माँ") || Regex("(?i)\\bmom\\b").containsMatchIn(text) -> return "Mom"
            lower.contains("पापा") || lower.contains("पिता") || Regex("(?i)\\bdad\\b").containsMatchIn(text) -> return "Dad"
            lower.contains("अर्जुन") -> return "Arjun"
            lower.contains("प्रिया") -> return "Priya"
            lower.contains("रोहित") -> return "Rohit"
            lower.contains("नेहा") -> return "Neha"
            lower.contains("बॉस") -> return "Boss"
        }
        val knownMatch = Regex("(?i)\\b(mom|dad|arjun|priya|rohit|neha|boss)\\b").find(text)?.groupValues?.getOrNull(1)
        if (!knownMatch.isNullOrBlank()) {
            return knownMatch.replaceFirstChar { it.uppercase() }
        }
        val patterns = listOf(
            Regex("(?i)(?:to|for)\\s+([A-Za-z]{2,18})"),
            Regex("(?i)([A-Za-z]{2,18})\\s+ko\\b"),
        )
        for (regex in patterns) {
            val match = regex.find(text)?.groupValues?.getOrNull(1)
            if (!match.isNullOrBlank() && match.lowercase() !in ignored) {
                return match.replaceFirstChar { it.uppercase() }
            }
        }
        return null
    }
}
