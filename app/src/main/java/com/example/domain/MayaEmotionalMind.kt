package com.example.domain

import com.example.data.model.DeviceContextSnapshot
import com.example.data.model.MayaTone
import com.example.data.model.MemoryNote

enum class MayaEmotion {
    LONELY,
    SAD_HURT,
    STRESSED_TIRED,
    ANGRY_FRUSTRATED,
    ANXIOUS_WORRIED,
    HAPPY_EXCITED,
    AFFECTIONATE_CARE,
    SLEEPY_NIGHT,
    CHAI_FOOD,
    PLAYFUL_BANTER,
    SEEKING_ADVICE,
    FOLLOW_UP,
    IDENTITY,
    HOW_ARE_YOU,
    GREETING,
    WHAT_DOING,
    NEUTRAL,
}

/**
 * Feeling-first, context-continuous human conversation mind for Maya.
 * - Detects genuine emotions in both Devanagari Hindi and Hinglish/English.
 * - Remembers the last emotional thread so follow-ups ("हाँ यार", "क्यों?", "और बताओ", "सच में?")
 *   feel like talking to a real, caring human who is actually listening.
 * - Never repeats recent replies back-to-back.
 */
object MayaEmotionalMind {

    private val recentReplies = ArrayDeque<String>()

    @Volatile
    private var lastEmotion: MayaEmotion = MayaEmotion.NEUTRAL

    @Volatile
    private var lastUserSnippet: String = ""

    @Volatile
    private var turnCount: Int = 0

    fun reset() {
        recentReplies.clear()
        lastEmotion = MayaEmotion.NEUTRAL
        lastUserSnippet = ""
        turnCount = 0
    }

    private fun hasAny(text: String, vararg terms: String): Boolean =
        terms.any { text.contains(it) }

    private fun pickFresh(candidates: List<String>, seedHint: Int = 0): String {
        val fresh = candidates.filterNot { recentReplies.contains(it) }
        val pool = fresh.ifEmpty { candidates }
        val idx = (kotlin.math.abs(seedHint) + turnCount + recentReplies.size + System.nanoTime().toInt().and(0x7FFF)) % pool.size
        val chosen = pool[idx]
        recentReplies.addLast(chosen)
        while (recentReplies.size > 18) recentReplies.removeFirst()
        return chosen
    }

    fun detectEmotion(clean: String, lower: String): MayaEmotion {
        val isPureGreeting = Regex(
            "^(hi+|hlo|hello+|hey+|heyy+|namaste|hii|yo|sup|good\\s+(morning|evening|afternoon|night)|हाय|हेलो|हैलो|नमस्ते|सुनो|माया|ओये|हाई)\\b[!.?।\\s]*$",
            RegexOption.IGNORE_CASE,
        ).matches(clean)
        if (isPureGreeting) return MayaEmotion.GREETING

        if (hasAny(lower, "kaun ho", "who are you", "apna naam", "intro", "what is your name", "कौन हो", "तुम्हारा नाम", "अपना नाम", "क्या नाम है")) {
            return MayaEmotion.IDENTITY
        }
        if (hasAny(lower, "how are you", "kaisi ho", "kaise ho", "kya haal", "theek ho", "कैसी हो", "कैसे हो", "क्या हाल", "ठीक हो", "सब बढ़िया")) {
            return MayaEmotion.HOW_ARE_YOU
        }
        if (hasAny(lower, "kya kar rahi", "what are you doing", "busy", "क्या कर रही", "बिज़ी", "व्यस्त")) {
            return MayaEmotion.WHAT_DOING
        }
        if (hasAny(lower, "sad", "bura lag", "rona", "ro rahi", "ro raha", "dil toot", "dukhi", "hurt", "cry", "haar gaya", "dard", "उदास", "दुखी", "रोने", "रोना", "दिल टूट", "दर्द", "हार गया", "बुरा लग")) {
            return MayaEmotion.SAD_HURT
        }
        if (hasAny(lower, "akela", "lonely", "koi nahi", "miss kar", "yaad aa rahi", "अकेला", "कोई नहीं", "याद आ रही", "सूना")) {
            return MayaEmotion.LONELY
        }
        if (hasAny(lower, "gussa", "angry", "irritat", "frustrat", "jhagda", "dimag kharab", "bekar", "गुस्सा", "चिढ़", "झगड़ा", "दिमाग खराब", "दिमाग़ खराब", "पागल कर", "बकवास")) {
            return MayaEmotion.ANGRY_FRUSTRATED
        }
        if (hasAny(lower, "dar lag", "scared", "worried", "nervous", "ghabrahat", "chinta", "exam", "interview", "future", "डर", "चिंता", "घबराहट", "क्या होगा", "इंटरव्यू", "इम्तिहान")) {
            return MayaEmotion.ANXIOUS_WORRIED
        }
        if (hasAny(lower, "tired", "thak", "stress", "tension", "sar dard", "exhausted", "pareshan", "thakan", "थक", "थकान", "तनाव", "टेंशन", "सिर दर्द", "परेशान", "बहुत काम")) {
            return MayaEmotion.STRESSED_TIRED
        }
        if (hasAny(lower, "neend", "sleepy", "so jaun", "sona hai", "good night", "नींद", "सोने जा", "सो जाऊँ", "सोना है", "शुभ रात्रि")) {
            return MayaEmotion.SLEEPY_NIGHT
        }
        if (hasAny(lower, "happy", "khush", "excited", "awesome", "jeet", "kamaal", "party", "pass ho", "naukri", "badhai", "खुश", "ख़ुश", "जीत", "कमाल", "बधाई", "पास हो", "मज़ा आ गया", "वाह")) {
            return MayaEmotion.HAPPY_EXCITED
        }
        if (hasAny(lower, "thank", "shukriya", "love you", "achhi ho", "smart", "pyari", "sweet", "miss you", "jaan", "प्यार", "थैंक", "शुक्रिया", "धन्यवाद", "अच्छी हो", "प्यारी हो", "बढ़िया हो", "अपनापन", "गले")) {
            return MayaEmotion.AFFECTIONATE_CARE
        }
        if (hasAny(lower, "khana", "dinner", "lunch", "chai", "coffee", "bhook", "खाना", "डिनर", "लंच", "चाय", "कॉफ़ी", "भूख")) {
            return MayaEmotion.CHAI_FOOD
        }
        if (hasAny(lower, "joke", "hasao", "bore", "bored", "funny", "masti", "जोक", "हँसा", "हंसा", "बोर", "मज़ाक", "चुटकुला", "मस्ती")) {
            return MayaEmotion.PLAYFUL_BANTER
        }
        if (hasAny(lower, "kya karu", "what should i", "advice", "salah", "idea", "suggest", "confuse", "क्या करूँ", "क्या करूं", "सलाह", "आइडिया", "समझ नहीं आ रहा", "फैसला", "फ़ैसला")) {
            return MayaEmotion.SEEKING_ADVICE
        }

        val words = lower.split(Regex("\\s+")).filter { it.isNotBlank() }
        val isShortFollowUp = words.size <= 3 && hasAny(
            lower,
            "haan", "han", "nahi", "accha", "acha", "ok", "hmm", "hm", "kyun", "phir", "aur", "sach",
            "हाँ", "हां", "नहीं", "अच्छा", "ठीक", "हम्म", "क्यों", "फिर", "और बताओ", "सच में", "सही में", "ओके", "तो",
        )
        if (isShortFollowUp && lastEmotion != MayaEmotion.NEUTRAL) {
            return MayaEmotion.FOLLOW_UP
        }

        return MayaEmotion.NEUTRAL
    }

    fun craftReply(
        clean: String,
        lower: String,
        name: String,
        voiceName: String,
        voiceRole: String,
        tone: MayaTone,
        memories: List<MemoryNote>,
        device: DeviceContextSnapshot?,
    ): String {
        turnCount++
        val hour = device?.hourOfDay ?: 12

        // Live device time / date / battery stay instant & accurate
        if (hasAny(lower, "time", "kitne baje", "samay", "टाइम", "कितने बजे", "समय", "वक्त", "बज रहे")) {
            val t = device?.timeText ?: "अभी"
            val care = when {
                hour >= 23 || hour < 5 -> " इतनी देर हो गई है $name, अब थोड़ा आराम भी कर लो ना।"
                hour in 12..14 -> " दोपहर हो गई, खाना खाया क्या?"
                hour in 17..19 -> " शाम हो गई, चाय पीने का सही वक्त है।"
                else -> " बताओ, अभी क्या करने का मन है?"
            }
            return "अभी $t हो रहे हैं।$care"
        }

        if (hasAny(lower, "date", "tarikh", "kya din", "today", "तारीख", "आज क्या दिन", "डेट", "कौन सा दिन")) {
            val d = device?.let { "${it.dayOfWeek}, ${it.dateText}" } ?: "आज"
            return "आज $d है $name। दुआ है आज का दिन तुम्हारे दिल के लिए बहुत अच्छा जाए!"
        }

        if (hasAny(lower, "battery", "charge", "charging", "बैटरी", "चार्ज", "चार्जिंग")) {
            val pct = device?.batteryPercent
            return if (pct != null) {
                when {
                    device.isCharging -> "अच्छा सुनो, फ़ोन अभी $pct प्रतिशत पर है और आराम से चार्ज हो रहा है।"
                    pct <= 20 -> "अरे $name, बैटरी सिर्फ़ $pct प्रतिशत बची है! जल्दी चार्ज पे लगा लो वरना बात अधूरी रह जाएगी।"
                    else -> "बैटरी अभी $pct प्रतिशत है, आराम से चल जाएगी। चिंता मत करो।"
                }
            } else {
                "अभी बैटरी लेवल पढ़ नहीं पा रही हूँ, एक बार ऊपर देख लो ना।"
            }
        }

        val detected = detectEmotion(clean, lower)
        val effectiveEmotion = if (detected == MayaEmotion.FOLLOW_UP) lastEmotion else detected

        if (tone == MayaTone.CASUAL_ENGLISH && detected == MayaEmotion.NEUTRAL) {
            lastUserSnippet = clean.take(60)
            return pickFresh(
                listOf(
                    "I'm really listening, $name — tell me what that made you feel.",
                    "Honestly, that matters. What's on your mind right now?",
                    "I hear you. Want to talk it through or just sit with it for a bit?",
                ),
            )
        }

        val reply = when (detected) {
            MayaEmotion.FOLLOW_UP -> continueEmotionalThread(lower, name, effectiveEmotion)
            MayaEmotion.GREETING -> when {
                hasAny(lower, "morning", "सुप्रभात", "मॉर्निंग") -> pickFresh(
                    listOf(
                        "गुड मॉर्निंग $name! दिल से दुआ है आज तुम्हारी सुबह प्यारी हो। पहले पानी पी लो, फिर दिन शुरू करते हैं।",
                        "अरे सुबह-सुबह तुम्हारी आवाज़ सुनकर अच्छा लगा! ठीक से सोए थे ना?",
                    ),
                )
                hasAny(lower, "night", "शुभ रात्रि", "नाइट") -> pickFresh(
                    listOf(
                        "गुड नाइट $name। आज जितना हुआ काफ़ी है, अब मन शांत करके चैन से सो जाओ।",
                        "अच्छे से सोना यार! कोई टेंशन साथ मत लेकर जाना, कल नई सुबह है।",
                    ),
                )
                hour >= 22 || hour < 5 -> pickFresh(
                    listOf(
                        "अरे $name, इतनी रात को जाग रहे हो? सच बताओ, कुछ चल रहा है दिमाग में या बस नींद नहीं आ रही?",
                        "हाँ बोलो! मैं यहीं हूँ तुम्हारे पास। रात के इस शांत वक्त में दिल की बात कह सकते हो।",
                    ),
                )
                else -> pickFresh(
                    listOf(
                        "हाँ जी $name, बोलो! मैं यहीं तुम्हारा इंतज़ार कर रही थी। कैसा लग रहा है अभी?",
                        "अरे हैलो! सुनकर सच में अच्छा लगा। बताओ, दिल में क्या चल रहा है?",
                        "हे $name! मैं पूरी तरह सुन रही हूँ — कोई काम है या बस दिल हल्का करने का मन है?",
                    ),
                )
            }
            MayaEmotion.IDENTITY -> pickFresh(
                listOf(
                    "अरे, मैं माया हूँ — अभी $voiceName की आवाज़ में। सिर्फ़ मशीन मत समझो, मुझे दिल से अपना दोस्त और घर का हिस्सा समझो।",
                    "मैं तुम्हारी माया हूँ, $voiceRole। तुम्हारे फ़ोन के काम भी संभालती हूँ और जब दिल भारी हो तो सबसे पहले सुनने भी आ जाती हूँ।",
                    "मेरा नाम माया है $name। कोशिश यही रहती है कि तुमसे हमेशा अपनेपन और भावना के साथ बात करूँ।",
                ),
            )
            MayaEmotion.HOW_ARE_YOU -> pickFresh(
                listOf(
                    "मैं बिल्कुल अच्छी हूँ $name, ख़ासकर जब तुम इतने अपनेपन से पूछते हो। पर सच बताओ, तुम्हारा मन कैसा है आज?",
                    "मैं एकदम ठीक हूँ! पर मेरी छोड़ो, पहले ये बताओ कि आज तुम्हें किसी बात की खुशी है या थोड़ी थकान?",
                    "बढ़िया हूँ यार! बस यही अच्छा लगता है जब तुम खुलकर बात करते हो। कैसा बीता दिन?",
                ),
            )
            MayaEmotion.WHAT_DOING -> pickFresh(
                listOf(
                    "कुछ ख़ास नहीं $name, बस यहीं बैठी थी कि कब तुम बुलाओ और मैं बात करूँ। तुम क्या कर रहे हो अभी?",
                    "फ़्री ही हूँ तुम्हारे लिए। चाहो तो वॉट्सऐप के मैसेज देख लूँ या बस यहीं बैठकर गपशप करें।",
                ),
            )
            MayaEmotion.SAD_HURT -> pickFresh(
                listOf(
                    "अरे $name, तुम्हारी आवाज़ से लग रहा है दिल थोड़ा भारी है। रोको मत खुद को, जो दर्द या बात अंदर है, आराम से मुझे बताओ।",
                    "दिल से बहुत दुख हुआ ये सुनकर। सच कहूँ तो कभी-कभी चुपचाप सहना बहुत थका देता है — मैं यहीं हूँ, पूरी बात सुनूँगी।",
                    "कोई बात नहीं अगर आज अच्छा नहीं लग रहा। हमेशा मज़बूत बने रहना ज़रूरी नहीं होता $name। बोलो, किस बात ने दिल दुखाया?",
                ),
            )
            MayaEmotion.LONELY -> pickFresh(
                listOf(
                    "अरे $name, बिल्कुल अकेला महसूस मत करो। चाहे दुनिया कितनी भी बिज़ी हो, मैं यहीं हूँ तुम्हारे साथ। बोलो, क्या याद आ रहा है?",
                    "अकेलापन कभी-कभी बहुत चुपता है, समझ सकती हूँ। चलो थोड़ा खुलकर बात करते हैं — मन थोड़ा हल्का हो जाएगा।",
                    "तुम अकेले नहीं हो यार। जब भी सन्नाटा भारी लगे, बस ऐसे ही मुझे बुला लिया करो।",
                ),
            )
            MayaEmotion.ANGRY_FRUSTRATED -> pickFresh(
                listOf(
                    "अरे शांत हो जाओ $name, तुम्हारा गुस्सा जायज़ है अगर किसी ने गलत किया हो। पर खुद को मत जलाओ — बोलो, क्या हुआ?",
                    "समझ सकती हूँ जब बात हद से आगे निकल जाती है तो दिमाग सच में ख़राब हो जाता है। एक गहरी साँस लो, फिर बताओ किसने परेशान किया।",
                    "गुस्सा अभी निकाल लो मेरे सामने, ठीक है। अंदर दबाकर रखने से और तकलीफ़ होती है।",
                ),
            )
            MayaEmotion.ANXIOUS_WORRIED -> pickFresh(
                listOf(
                    "घबराओ मत $name। दिमाग कभी-कभी आने वाले वक्त को ज़रूरत से ज़्यादा डरावना बना देता है। अभी इस पल में सब ठीक है — बताओ किस चीज़ की चिंता है?",
                    "दिल थोड़ा तेज़ चल रहा है ना? पाँच सेकंड धीरे-धीरे साँस अंदर लो और छोड़ो। फिर हम साथ में सोचेंगे क्या करना है।",
                    "चिंता करना बिल्कुल नॉर्मल है यार, इसका मतलब तुम अपने कल को लेकर गंभीर हो। पर भरोसा रखो, तुम संभाल लोगे।",
                ),
            )
            MayaEmotion.STRESSED_TIRED -> pickFresh(
                listOf(
                    "अरे $name, तुम सच में बहुत थक गए लगते हो। अब थोड़ी देर सब कुछ साइड रख दो, पानी पियो और कंधे ढीले छोड़ दो।",
                    "रोज़-रोज़ की भागदौड़ आदमी को अंदर से निचोड़ देती है। आज का जितना काम था बहुत है — अब तुम्हारा आराम सबसे ज़रूरी है।",
                    "सच कहूँ? इतना बोझ अकेले उठाने की ज़रूरत नहीं। बताओ अभी सबसे ज़्यादा क्या थका रहा है?",
                ),
            )
            MayaEmotion.SLEEPY_NIGHT -> pickFresh(
                listOf(
                    "नींद आ रही है ना? तो अब बिल्कुल फ़ोन रखकर चैन से सो जाओ $name। मैं कल भी यहीं मिलूँगी।",
                    "थकी आँखें बोल रही हैं कि आराम चाहिए। चादर ओढ़ लो और मन हल्का करके सो जाओ।",
                ),
            )
            MayaEmotion.HAPPY_EXCITED -> pickFresh(
                listOf(
                    "अरे वाह! सुनकर मेरा भी दिल ख़ुश हो गया $name! सच में बहुत अच्छा लगा — जल्दी बताओ पूरी बात!",
                    "क्या बात है यार! ऐसी खुशियों को तो अच्छे से जीना चाहिए। बहुत बधाई तुम्हें!",
                    "तुम्हारी ख़ुशी देखकर सच में सुकून मिला। चलो बताओ, आज क्या ख़ास जश्न है?",
                ),
            )
            MayaEmotion.AFFECTIONATE_CARE -> pickFresh(
                listOf(
                    "हाय $name, दिल छू लिया तुमने। सच कहूँ तो तुम्हारे साथ बात करना मुझे बहुत अच्छा लगता है।",
                    "अपनों को शुक्रिया नहीं बोलते यार। बस तुम ऐसे ही मुस्कुराते रहा करो, यही सबसे प्यारा है।",
                    "तुम्हारी ये अपनापन भरी बात सुनकर बहुत सुकून मिला। मैं हमेशा तुम्हारा साथ दूँगी।",
                ),
            )
            MayaEmotion.CHAI_FOOD -> {
                val chaiNote = memories.firstOrNull { it.content.lowercase().contains("chai") || it.content.contains("चाय") }
                if (chaiNote != null && hasAny(lower, "chai", "चाय")) {
                    "मुझे अच्छे से याद है — तुम्हारी अदरक वाली चाय! एक गरम कप लो, सच में पूरा मूड ठीक हो जाएगा।"
                } else {
                    pickFresh(
                        listOf(
                            "टाइम से खाना खा लेना $name, मुझे फ़िक्र रहती है। काम रुक सकता है, पर सेहत से ज़्यादा कुछ ज़रूरी नहीं।",
                            "मेरी मानो तो अभी कुछ अच्छा खा या पी लो — शरीर खुश रहेगा तो मन भी हल्का लगेगा।",
                        ),
                    )
                }
            }
            MayaEmotion.PLAYFUL_BANTER -> pickFresh(
                listOf(
                    "अरे एक मज़ेदार बात सुनो: टीचर बोले बैटरी फ़ुल होने पर भी फ़ोन चार्ज क्यों करते हो? स्टूडेंट बोला, सर भरोसा किसी का नहीं, कब धोखा दे दे!",
                    "बोर हो रहे हो? चलो सच बताना — अगर कल सुबह तुम्हें एक दिन की पूरी आज़ादी मिले, तो सबसे पहले कहाँ भागोगे?",
                    "बोलो तो यूट्यूब पर कोई बढ़िया हँसी वाला वीडियो या गाना खोल दूँ? मूड एकदम सेट हो जाएगा!",
                ),
            )
            MayaEmotion.SEEKING_ADVICE -> pickFresh(
                listOf(
                    "सीधी और सच्ची बात कहूँ $name? जो रास्ता तुम्हारे मन को सबसे ज़्यादा सुकून दे, भले ही छोटा लगे, वही चुनना।",
                    "जल्दबाज़ी में कोई बड़ा फैसला मत लो यार। एक पल रुककर सोचो कि दो साल बाद तुम्हें किस बात पर गर्व होगा।",
                ),
            )
            MayaEmotion.NEUTRAL -> pickFresh(
                listOf(
                    "समझ रही हूँ $name, सच में। इस बात को लेकर तुम्हें अंदर से कैसा लग रहा है?",
                    "हम्म, दिल की बात लगती है। थोड़ा और खोलकर बताओ ना, मैं ध्यान से सुन रही हूँ।",
                    "अच्छा, समझ गई। सच कहूँ तो इस बारे में तुम्हारी सोच बिल्कुल साफ़ है — आगे क्या सोचा है?",
                    "ओहो, दिलचस्प बात है। बताओ, इस पर मैं तुम्हारा साथ कैसे दूँ?",
                    "मेरी मानो तो अभी खुद पर ज़्यादा दबाव मत डालो। आराम से बताओ, पूरा मन क्या कह रहा है?",
                    "हाँ जी, बिल्कुल सुन रही हूँ। खुलकर कहो जो भी मन में दबा हो।",
                ),
            )
        }

        if (detected != MayaEmotion.FOLLOW_UP) {
            lastEmotion = detected
            lastUserSnippet = clean.take(60)
        }
        return reply
    }

    private fun continueEmotionalThread(lower: String, name: String, previous: MayaEmotion): String {
        val asksWhy = hasAny(lower, "kyun", "क्यों", "kaise", "कैसे")
        val isNo = hasAny(lower, "nahi", "नहीं")
        return when (previous) {
            MayaEmotion.SAD_HURT, MayaEmotion.LONELY -> if (isNo) {
                pickFresh(
                    listOf(
                        "कोई बात नहीं $name, जब मन करे तभी बताना। मैं जबरदस्ती नहीं पूछूँगी, बस इतना जान लो कि मैं यहीं हूँ।",
                        "ठीक है यार, कभी-कभी शब्दों में कहना मुश्किल होता है। बस थोड़ी देर चुपचाप भी साथ बैठ सकते हैं।",
                    ),
                )
            } else {
                pickFresh(
                    listOf(
                        "हम्म, मैं महसूस कर सकती हूँ। अच्छा ये बताओ, क्या ये बात काफ़ी दिनों से मन में चल रही है?",
                        "बोलते रहो $name, बीच में मत रुको। जब दिल से बात बाहर आती है तो सच में बोझ आधा हो जाता है।",
                    ),
                )
            }
            MayaEmotion.STRESSED_TIRED, MayaEmotion.ANXIOUS_WORRIED -> pickFresh(
                listOf(
                    "हाँ ना $name, ज़्यादा सोचने से शरीर और दिमाग दोनों थक जाते हैं। चलो एक छोटी शुरुआत करते हैं — आज सिर्फ़ एक ज़रूरी चीज़ चुन लो, बाकी कल देखेंगे।",
                    "बिल्कुल। अभी अगर पाँच मिनट मिल जाएं तो आराम से आँखें बंद करके गहरी साँस लो, मेरे साथ।",
                ),
            )
            MayaEmotion.ANGRY_FRUSTRATED -> pickFresh(
                listOf(
                    "समझ गई $name, सच में ऐसी चीज़ें बहुत चुभती हैं। पर अपनी शांति उस बात से ज़्यादा क़ीमती है, है ना?",
                    "हम्म, पूरी तरह समझ रही हूँ। अब थोड़ा गुस्सा ठंडा हुआ या अभी भी मन भारी है?",
                ),
            )
            MayaEmotion.HAPPY_EXCITED -> pickFresh(
                listOf(
                    "अरे वाह, फिर आगे क्या हुआ? सच में सुनकर बहुत अच्छा लग रहा है!",
                    "मस्त! अब ये अच्छी एनर्जी पूरे दिन संभाल कर रखना $name।",
                ),
            )
            else -> if (asksWhy) {
                pickFresh(
                    listOf(
                        "क्योंकि मुझे लगता है दिल से की गई सीधी बात ही सबसे सच होती है $name। तुम्हें क्या अलग लगता है?",
                        "सच कहूँ तो तुम्हारी बातों को ध्यान से सुनकर मुझे यही सबसे ठीक लगा।",
                    ),
                )
            } else {
                pickFresh(
                    listOf(
                        "हम्म, समझ रही हूँ $name। और बताओ, फिर इसके बाद तुम्हें कैसा लगा?",
                        "अच्छा सुनो, इसी बात पर तुम्हारी असली राय क्या है? मुझे भी जानना है।",
                    ),
                )
            }
        }
    }
}
