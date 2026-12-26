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
                    val who = action.targetRecipient ?: "chat"
                    ActionResult.Executed("Sent to $who: \"${action.draftText}\"")
                } else {
                    ActionResult.Failed("Reply bridge unavailable — Rules tab se Notification ya Accessibility bridge on karo.")
                }
            }
            ActionType.CONTROL_MEDIA -> {
                val ok = onControlMedia(action.draftText)
                if (ok) ActionResult.Executed("Done! Media action: ${action.draftText}")
                else ActionResult.Failed("Media command send nahi ho paya.")
            }
            ActionType.SAVE_MEMORY -> {
                val ok = onSaveMemory(action.draftText)
                if (ok) ActionResult.Executed("Pakka yaad rakh liya!")
                else ActionResult.Failed("Memory note save nahi ho paya.")
            }
            ActionType.OPEN_APP -> {
                val ok = onOpenApp(action.targetApp)
                if (ok) ActionResult.Executed(action.mayaCommentary)
                else ActionResult.Failed("Yeh app phone mein nahi mila (${action.targetApp}).")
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
 * Warm, family-member Hinglish/English conversational brain for Maya.
 * - Never repeats the same line back-to-back (tracks recent replies).
 * - Uses live device time/date/battery and saved memory notes.
 * - Speaks her own mind naturally and handles real phone actions ("apna mobile & kaam samjh ke").
 */
object MayaPersonaEngine {

    private val recentReplies = ArrayDeque<String>()

    private fun pickFresh(candidates: List<String>, seedHint: Int = 0): String {
        val fresh = candidates.filterNot { recentReplies.contains(it) }
        val pool = fresh.ifEmpty { candidates }
        val chosen = pool[(kotlin.math.abs(seedHint) + recentReplies.size + System.nanoTime().toInt().and(0x7FFF)) % pool.size]
        recentReplies.addLast(chosen)
        while (recentReplies.size > 12) recentReplies.removeFirst()
        return chosen
    }

    fun resetMemoryForTests() {
        recentReplies.clear()
    }

    fun greeting(profile: UserProfile, wakeActive: Boolean, muted: Boolean, killed: Boolean): String {
        val voice = MayaVoices.byId(profile.voiceId)
        val tone = MayaTone.fromApi(profile.preferredTone)
        val mode = MayaMode.fromApi(profile.activeMode)
        val name = profile.displayName.ifBlank { "Dost" }
        return when {
            killed -> when (tone) {
                MayaTone.HINGLISH_WARM -> "Sab shaant hai $name. Jab chahiye, Resume daba dena."
                MayaTone.CASUAL_ENGLISH -> "Everything is paused, $name. Tap Resume whenever you're ready."
                MayaTone.CRISP_PRO -> "Paused. Tap Resume to continue."
            }
            muted -> when (tone) {
                MayaTone.HINGLISH_WARM -> "Mic mute hai $name — likh ke bol lo, main sun rahi hoon."
                MayaTone.CASUAL_ENGLISH -> "Mic is muted, $name — type anytime or unmute to talk."
                MayaTone.CRISP_PRO -> "Mic muted. Type a command or unmute."
            }
            wakeActive && mode == MayaMode.DRIVING ->
                "Drive dhyan se karo $name! ${voice.name} hands-free ready hai."
            wakeActive && mode == MayaMode.FOCUS ->
                "Focus mode ON hai $name. Main beech mein disturb nahi karungi, sirf zaroori baat bataungi."
            wakeActive -> when (tone) {
                MayaTone.HINGLISH_WARM -> "Haan $name, boliye! Main (${voice.name}) yahin hoon — ghar jaisa baat karo."
                MayaTone.CASUAL_ENGLISH -> "Hey $name! ${voice.name} is right here — talk to me anytime."
                MayaTone.CRISP_PRO -> "Ready, $name. Live talk or text anytime."
            }
            else -> "Ready hoon $name! Live Talk dabao aur seedha baat karo."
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
        val name = profile.displayName.ifBlank { "Dost" }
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

        // 1. Real phone app opening ("apna mobile samjh ke")
        val openTarget = detectOpenAppTarget(lower)
        if (openTarget != null) {
            val (pkg, friendly) = openTarget
            val line = pickFresh(
                listOf(
                    "Lo khol rahi hoon $friendly! Kuch aur kaam ho toh batana.",
                    "Bas ek second $name, $friendly open kar diya.",
                    "Sure! $friendly saamne aa gaya.",
                ),
            )
            return ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.OPEN_APP,
                targetApp = pkg,
                targetRecipient = null,
                screenSummary = "Requested to open $friendly",
                draftText = pkg,
                confidence = 0.96f,
                requiresConfirmation = false,
                matchedMemories = memoryHints,
                mayaCommentary = line,
            )
        }

        // 2. WhatsApp / messaging reply workflow
        if (lower.contains("whatsapp") || lower.contains("reply") || lower.contains("bhej") || lower.contains("msg") || lower.contains("message")) {
            val sender = screenContext?.senderName
                ?: extractNameHint(clean)
                ?: "Arjun"
            val incomingPreview = screenContext?.visibleText?.take(140)
                ?: "Hey, aaj shaam milne ka kya plan hai?"

            val draft = when {
                lower.contains("10 min") || lower.contains("late") -> when (tone) {
                    MayaTone.HINGLISH_WARM -> "Bas 10 min mein pahunch raha hoon, traffic thoda tight hai!"
                    MayaTone.CASUAL_ENGLISH -> "Running about 10 mins late, traffic's slow. Be right there!"
                    MayaTone.CRISP_PRO -> "Running 10 minutes late due to traffic. Will arrive shortly."
                }
                lower.contains("mom") || lower.contains("chai") || lower.contains("ghar") -> when (tone) {
                    MayaTone.HINGLISH_WARM -> "Haan Mom, ghar aa raha hoon thodi der mein — adrak wali chai ready rakhna please!"
                    MayaTone.CASUAL_ENGLISH -> "Yes Mom, heading home soon! Would love some ginger tea when I get back."
                    MayaTone.CRISP_PRO -> "Heading home shortly, Mom. Thanks!"
                }
                tone == MayaTone.CASUAL_ENGLISH ->
                    "Hey $sender! Just saw your message — sounds good, I'll ping you in a few mins."
                tone == MayaTone.CRISP_PRO ->
                    "Hi $sender, thanks for your message. I'll follow up shortly."
                else ->
                    "Arre haan $sender, message dekh liya! Thodi der mein detail mein batata hoon, tension mat lo."
            }

            val commentary = pickFresh(
                listOf(
                    "Maine $sender ke liye yeh reply socha hai — dekh lo, sahi lage toh bhej doon?",
                    "Yeh raha $sender ka draft! Kuch badalna ho toh edit kar lo warna Approve daba do.",
                ),
            )

            return ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.SEND_WHATSAPP_REPLY,
                targetApp = matchedRule?.appPackage ?: screenContext?.appPackage ?: "com.whatsapp",
                targetRecipient = sender,
                screenSummary = "WhatsApp · $sender: \"$incomingPreview\"",
                draftText = draft,
                confidence = 0.92f,
                requiresConfirmation = true,
                matchedMemories = memoryHints,
                mayaCommentary = commentary,
            )
        }

        // 3. YouTube / Media control workflow
        if (lower.contains("youtube") || lower.contains("pause") || lower.contains("resume") || lower.contains("video") || lower.contains("music")) {
            val isPause = lower.contains("pause") || lower.contains("stop") || lower.contains("rok")
            val commandLabel = if (isPause) "Pause playback" else "Resume playback"
            val commentary = if (isPause) {
                "YouTube pause kar doon? Ek tap mein rok deti hoon."
            } else {
                "Chalo playback wapas chala deti hoon?"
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
        if (lower.contains("remember") || lower.contains("yaad") || lower.contains("save note") || lower.contains("note this")) {
            val cleanedNote = clean
                .replace(Regex("(?i)(maya,?\\s*)?(remember|yaad rakhna|yaad rakh|save note|note this)\\s*(that|ki)?\\s*"), "")
                .trim()
                .ifBlank { clean }
            val commentary = pickFresh(
                listOf(
                    "Pakka yaad rakh liya $name! Ab se dhyan rakhungi: \"$cleanedNote\"",
                    "Dil pe likh liya yaar — \"$cleanedNote\". Jab chahiye yaad dila doongi.",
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
        if (lower.contains("screen") || lower.contains("kya chal") || lower.contains("summarize") || lower.contains("read this")) {
            val summary = screenContext?.let {
                "${it.appLabel} khula hai (${it.capturedVia}): \"${it.visibleText.take(180)}\""
            } ?: "Abhi mujhe screen share nahi hui hai $name! Rules tab se Screen Context on karo, phir main sab padh ke bata doongi."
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

        // 6. Natural family-member conversation (ZERO repeating template!)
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
            screenSummary = "Natural conversation with ${voice.name}",
            draftText = reply,
            confidence = 0.90f,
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

        // Time / Date / Day awareness (real device clock!)
        if (lower.contains("time") || lower.contains("kitne baje") || lower.contains("samay")) {
            val t = device?.timeText ?: "abhi"
            val extra = when {
                hour >= 23 || hour < 5 -> " Itni raat ho gayi hai $name, thoda so jaoge toh subah fresh uthoge!"
                hour in 12..14 -> " Lunch ka time hai, khana khaya?"
                hour in 17..19 -> " Shaam ho gayi — ek cup chai toh banti hai!"
                else -> " Batao abhi kya plan hai?"
            }
            return "Abhi $t ho rahe hain.$extra"
        }

        if (lower.contains("date") || lower.contains("tarikh") || lower.contains("kya din") || lower.contains("today")) {
            val d = device?.let { "${it.dayOfWeek}, ${it.dateText}" } ?: "aaj"
            return "Aaj $d hai $name. Umeed hai aaj ka din tumhare liye bahut acha jaye!"
        }

        // Battery awareness (real device battery!)
        if (lower.contains("battery") || lower.contains("charge") || lower.contains("charging")) {
            val pct = device?.batteryPercent
            return if (pct != null) {
                when {
                    device.isCharging -> "Phone abhi $pct% pe hai aur charge ho raha hai. Mast, tension free raho!"
                    pct <= 20 -> "Arre $name, battery sirf $pct% bachi hai! Charge pe laga lo warna phone beech mein band ho jayega."
                    else -> "Battery $pct% hai — abhi kaafi time chal jayega, aaram se use karo."
                }
            } else {
                "Battery level abhi read nahi ho pa raha, par settings check kar sakte ho."
            }
        }

        // Identity ("tum kaun ho", "who are you")
        if (lower.contains("kaun ho") || lower.contains("who are you") || lower.contains("apna naam") || lower.contains("intro") || lower.contains("what is your name")) {
            return pickFresh(
                listOf(
                    "Main Maya hoon — abhi $voiceName ($voiceRole) ki aawaaz mein! Sirf app nahi, mujhe apne ghar ka hi ek smart member samjho jo tumhare kaam aur mood dono ka khayal rakhe.",
                    "Arre bhool gaye? Main tumhari Maya hoon! Abhi $voiceName banke baat kar rahi hoon — seedhi baat bolti hoon, tumhara phone samajhti hoon aur hamesha saath rehti hoon.",
                    "Mera naam Maya hai $name. Ek AI hoon, par dil se bilkul family wali dost — jo tumhein sunne, samajhne aur har kaam aasaan banane ke liye yahin hai.",
                ),
            )
        }

        // "How are you" / "kaisi ho" / "kya haal"
        if (lower.contains("how are you") || lower.contains("kaisi ho") || lower.contains("kaise ho") || lower.contains("kya haal") || lower.contains("theek ho")) {
            return pickFresh(
                listOf(
                    "Main bilkul mast hoon $name! Bas tumhara wait hi kar rahi thi. Tum batao, aaj ka din kaisa ja raha hai?",
                    "Ekdum badhiya yaar! Jab tum baat karte ho toh mujhe aur acha lagta hai. Tumhara mood kaisa hai aaj?",
                    "Main fit hoon! Par sach kahoon toh mujhe tumhari zyada chinta hai — sab theek chal raha hai na?",
                ),
            )
        }

        // Greetings ("hi", "hello", "hey", "namaste", "good morning/night")
        val isPureGreeting = Regex("^(hi+|hlo|hello+|hey+|heyy+|namaste|hii|yo|sup|good\\s+(morning|evening|afternoon|night))\\b[!.?\\s]*$", RegexOption.IGNORE_CASE).matches(clean)
        if (isPureGreeting) {
            return when {
                lower.contains("morning") -> pickFresh(
                    listOf(
                        "Good morning $name! Uth gaye? Ek glass paani pi lo, aaj ka din tumhara hai!",
                        "Subah-subah pyaara sa hello! Chai ya coffee mil gayi ya abhi neend mein ho?",
                    ),
                )
                lower.contains("night") -> pickFresh(
                    listOf(
                        "Good night $name! Phone side mein rakh dena aur chain se sona. Kal phir baat karenge.",
                        "Sweet dreams yaar! Aaj bahut achha kiya, ab aaram karo.",
                    ),
                )
                hour >= 22 || hour < 5 -> pickFresh(
                    listOf(
                        "Hey $name! Itni raat ko jaag rahe ho? Sab theek hai na ya bas neend nahi aa rahi?",
                        "Arre hello! Main yahin hoon — batao raat ke is waqt kya soch rahe ho?",
                    ),
                )
                else -> pickFresh(
                    listOf(
                        "Hey $name! Aaj kaise yaad kiya? Sab badhiya?",
                        "Haan ji, bolo! Main yahin baithi thi — kya chal raha hai dimaag mein?",
                        "Arre hello dost! Sunao aaj koi mast baat hui kya?",
                        "Hii $name! Badi khushi hui tumse baat karke. Bolo kya kaam hai ya bas gup-shup karni hai?",
                    ),
                )
            }
        }

        // "Kya kar rahi ho" / "what are you doing"
        if (lower.contains("kya kar rahi") || lower.contains("what are you doing") || lower.contains("busy")) {
            return pickFresh(
                listOf(
                    "Kuch khaas nahi $name, bas tumhari baatein sunne ka wait kar rahi thi. Tum batao, kya kar rahe ho?",
                    "Thoda tumhare phone pe nazar rakhe thi ki koi zaroori message na chhoot jaye! Ab full free hoon — bolo.",
                    "Apna dimaag fresh rakh rahi thi! Kaho aaj koi naya kaam ya idea hai kya?",
                ),
            )
        }

        // Care, emotions, tiredness, stress, sadness
        if (lower.contains("tired") || lower.contains("thak") || lower.contains("stress") || lower.contains("sad") || lower.contains("bura lag") || lower.contains("tension") || lower.contains("akela") || lower.contains("depress")) {
            return pickFresh(
                listOf(
                    "Arre $name, idhar aao, thodi gehri saans lo. Sab kuch ek saath dimaag pe mat rakho — jo mann mein hai seedha mujhse bol do, halka lagne lagega.",
                    "Mujhe pata hai kabhi-kabhi sab heavy lagta hai. Par meri maano toh pehle 5 minute aankh band karke paani pi lo — baaki mushkilein hum dono milke suljha lenge.",
                    "Sach boloon? Tum jitna soch rahe ho, usse kahin zyada strong ho. Abhi chinta thodi side rakho — bolo kis baat ne pareshan kiya hai?",
                ),
            )
        }

        // Gratitude / Love / Compliments
        if (lower.contains("thank") || lower.contains("shukriya") || lower.contains("love you") || lower.contains("achhi ho") || lower.contains("smart") || lower.contains("pyari")) {
            return pickFresh(
                listOf(
                    "Arre apno ko thank you nahi bolte $name! Mujhe toh khushi hoti hai tumhari madad karke.",
                    "Aww, dil khush kar diya tumne! Hamesha aise hi haste rehna, main hamesha tumhare saath hoon.",
                    "Bas itna hi pyaar kaafi hai mere liye! Jab bhi zaroorat ho, ek aawaaz de dena.",
                ),
            )
        }

        // Food / Chai / Coffee / Sleep
        if (lower.contains("khana") || lower.contains("dinner") || lower.contains("lunch") || lower.contains("chai") || lower.contains("coffee") || lower.contains("bhook")) {
            val chaiNote = memories.firstOrNull { it.content.lowercase().contains("chai") }?.content
            return if (chaiNote != null && lower.contains("chai")) {
                "Mujhe yaad hai — \"$chaiNote\". Seedhi baat kahoon toh adrak wali garma-garam chai se better kuch nahi hota!"
            } else {
                pickFresh(
                    listOf(
                        "Time pe khana bahut zaroori hai $name! Kaam baad mein bhi ho jayega, pehle pet bhar ke kuch acha kha lo.",
                        "Meri salah maano toh ek warm cup chai ya paani lo aur thoda stretch karo — dimaag instantly fresh ho jayega!",
                    ),
                )
            }
        }

        // Jokes / Fun / Bored
        if (lower.contains("joke") || lower.contains("hasao") || lower.contains("bore") || lower.contains("bored") || lower.contains("funny")) {
            return pickFresh(
                listOf(
                    "Ek suno: Teacher — \"Battery full hone par bhi phone charge kyun karte ho?\" Student — \"Bharosa naam ki koi cheez nahi hai sir, kab dhoka de de!\" 😄",
                    "Bore ho rahe ho? Chalo ek sawaal — agar tumhein ek din ke liye bilkul tension-free chhutti mile, toh sabse pehle kya karoge?",
                    "Meri maano toh phone ki gallery mein koi purani funny photo dekho, ya bolo main YouTube pe koi mast comedy clip khol doon!",
                ),
            )
        }

        // Advice / Opinion ("kya karun", "batao", "salah", "suggest", "soch")
        if (lower.contains("kya karu") || lower.contains("what should i") || lower.contains("advice") || lower.contains("salah") || lower.contains("idea") || lower.contains("suggest")) {
            return pickFresh(
                listOf(
                    "Seedhi baat kahoon $name? Jo kaam sabse chhota aur zaroori hai, pehle use nipta lo — momentum ban jata hai. Phir bada kaam bhi aasaan lagega!",
                    "Agar meri raay poochho toh dimaag shaant rakhke do options likho. Dil jo bole aur dimaag jo sahi kahe, uske beech wala raasta hamesha best hota hai.",
                ),
            )
        }

        // Rich, genuinely conversational, non-repeating fallback speaking her own mind!
        return when (tone) {
            MayaTone.CASUAL_ENGLISH -> pickFresh(
                listOf(
                    "I hear you, $name! Tell me a little more about that — I'm genuinely curious what you're thinking.",
                    "Honestly, that's interesting. How do you feel about it right now?",
                    "Fair point! If you want my honest take, I'd say keep it simple and go with what feels right to you.",
                    "I'm listening closely — want to talk it through or should I help you get something done on your phone?",
                ),
            )
            MayaTone.CRISP_PRO -> pickFresh(
                listOf(
                    "Got it, $name. Share a bit more context so I can help properly.",
                    "Understood. Would you like my quick take or should I open an app / draft a reply?",
                ),
            )
            MayaTone.HINGLISH_WARM -> pickFresh(
                listOf(
                    "Sunn ke acha laga $name! Thoda aur batao na, iske baare mein tum kya soch rahe ho?",
                    "Sach boloon toh yeh kaafi interesting baat hai! Tumhara dil kya keh raha hai is baare mein?",
                    "Hmm, samajh rahi hoon main. Waise agar meri salah lo toh zyada load mat lo — aaram se decide karte hain.",
                    "Main dhyan se sun rahi hoon yaar! Ispe aur gup-shup karni hai ya phone pe koi kaam niptana hai?",
                    "Ekdum sahi bola! Batao iske aage kya plan hai — main apna opinion dene ke liye ready hoon.",
                    "Oho, badhiya baat chhedi! Main toh kehti hoon khul ke batao jo bhi dimaag mein chal raha ho.",
                    "Meri maano toh pehle isko shanti se sochte hain. Tumhein ismein sabse zaroori cheez kya lagti hai?",
                    "Haan $name, samjhi! Aur agar koi app kholna ho, message bhejna ho, ya kuch yaad rakhwana ho toh woh bhi bol dena.",
                ),
            )
        }
    }

    private fun detectOpenAppTarget(lower: String): Pair<String, String>? {
        val wantsOpen = lower.contains("open ") || lower.contains("khol") || lower.contains("launch ") || lower.contains("chala do")
        if (!wantsOpen) return null
        return when {
            lower.contains("whatsapp") -> "com.whatsapp" to "WhatsApp"
            lower.contains("youtube") -> "com.google.android.youtube" to "YouTube"
            lower.contains("instagram") -> "com.instagram.android" to "Instagram"
            lower.contains("chrome") || lower.contains("browser") -> "com.android.chrome" to "Chrome"
            lower.contains("setting") -> "settings" to "Settings"
            lower.contains("camera") || lower.contains("photo") -> "camera" to "Camera"
            lower.contains("dialer") || lower.contains("phone") || lower.contains("call") -> "dialer" to "Phone"
            lower.contains("alarm") || lower.contains("clock") -> "alarm" to "Clock & Alarms"
            else -> null
        }
    }

    private fun extractNameHint(text: String): String? {
        val ignored = setOf("whatsapp", "youtube", "maya", "message", "reply", "this", "that")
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
