package com.example.data.model

/**
 * 7 distinct warm Hindi female voice personas for Maya.
 * All 7 profiles target Hindi (`hi-IN`) exclusively with tailored pitch,
 * speech rate, and distinct installed Hindi female voices whenever available.
 */
data class MayaVoiceProfile(
    val id: String,
    val name: String,
    val roleLabel: String,
    val description: String,
    val pitch: Float,
    val speechRate: Float,
    val voiceSlotIndex: Int,
    val preferredLocales: List<String>,
    val sampleLine: String,
)

object MayaVoices {
    private val HINDI_ONLY = listOf("hi-IN", "hi")

    val ALL: List<MayaVoiceProfile> = listOf(
        MayaVoiceProfile(
            id = "aarohi",
            name = "Aarohi",
            roleLabel = "माया ओरिजिनल",
            description = "मीठी, समझदार और बिल्कुल असली इंसान जैसी हिंदी आवाज़",
            pitch = 1.04f,
            speechRate = 0.99f,
            voiceSlotIndex = 0,
            preferredLocales = HINDI_ONLY,
            sampleLine = "हाँ जी, बोलो! मैं माया हूँ। कोई वॉट्सऐप मैसेज आया है क्या, या आज बस मुझसे बात करनी है?",
        ),
        MayaVoiceProfile(
            id = "zoya",
            name = "Zoya",
            roleLabel = "चुलबुली दोस्त",
            description = "तेज़, खुशमिज़ाज और मस्ती भरी हिंदी आवाज़",
            pitch = 1.15f,
            speechRate = 1.06f,
            voiceSlotIndex = 1,
            preferredLocales = HINDI_ONLY,
            sampleLine = "अरे वाह! तुम आ गए। बताओ, आज क्या कमाल करना है, मैं एकदम रेडी हूँ!",
        ),
        MayaVoiceProfile(
            id = "meera",
            name = "Meera",
            roleLabel = "शांत और प्यारी",
            description = "दिल को सुकून देने वाली कोमल हिंदी आवाज़",
            pitch = 0.97f,
            speechRate = 0.92f,
            voiceSlotIndex = 2,
            preferredLocales = HINDI_ONLY,
            sampleLine = "आराम से बताओ, कोई जल्दी नहीं है। मैं पूरा ध्यान से सुन रही हूँ।",
        ),
        MayaVoiceProfile(
            id = "kavya",
            name = "Kavya",
            roleLabel = "स्मार्ट असिस्टेंट",
            description = "गहरी, साफ़ और आत्मविश्वास भरी हिंदी आवाज़",
            pitch = 0.91f,
            speechRate = 1.01f,
            voiceSlotIndex = 3,
            preferredLocales = HINDI_ONLY,
            sampleLine = "ठीक है, समझ गई। एक सेकंड दो, अभी आपका मैसेज तैयार करके दिखाती हूँ।",
        ),
        MayaVoiceProfile(
            id = "riya",
            name = "Riya",
            roleLabel = "प्यारी बहन",
            description = "हल्की, चंचल और घर जैसी अपनी हिंदी आवाज़",
            pitch = 1.18f,
            speechRate = 1.03f,
            voiceSlotIndex = 4,
            preferredLocales = HINDI_ONLY,
            sampleLine = "ओये सुनो! फ़ोन बहुत चला लिया अब थोड़ा आराम भी कर लो। अच्छा चलो बताओ क्या काम है?",
        ),
        MayaVoiceProfile(
            id = "nandini",
            name = "Nandini",
            roleLabel = "साफ़ और मधुर",
            description = "एकदम स्पष्ट और सौम्य हिंदी उच्चारण",
            pitch = 0.94f,
            speechRate = 0.96f,
            voiceSlotIndex = 5,
            preferredLocales = HINDI_ONLY,
            sampleLine = "नमस्ते! मैं तैयार हूँ। बताइए, वॉट्सऐप देखना है या कोई ऐप खोलूँ?",
        ),
        MayaVoiceProfile(
            id = "ananya",
            name = "Ananya",
            roleLabel = "दिल की सहेली",
            description = "अपनापन और प्यार भरी मीठी हिंदी आवाज़",
            pitch = 1.09f,
            speechRate = 0.94f,
            voiceSlotIndex = 6,
            preferredLocales = HINDI_ONLY,
            sampleLine = "अरे चिंता मत करो यार, मैं हूँ ना। सब काम आराम से संभाल लेंगे।",
        ),
    )

    fun byId(id: String?): MayaVoiceProfile =
        ALL.firstOrNull { it.id == id } ?: ALL.first()
}

data class DeviceContextSnapshot(
    val timeText: String,
    val dateText: String,
    val dayOfWeek: String,
    val hourOfDay: Int,
    val batteryPercent: Int?,
    val isCharging: Boolean,
)

data class LiveTalkState(
    val isActive: Boolean = false,
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val partialTranscript: String = "",
    val statusHint: String = "माया से सीधी बात करने के लिए Live Talk दबाओ",
)
