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
            roleLabel = "प्यारी दीदी",
            description = "बड़ी बहन जैसा अपनापन और शांत हिंदी आवाज़",
            pitch = 1.06f,
            speechRate = 0.96f,
            voiceSlotIndex = 0,
            preferredLocales = HINDI_ONLY,
            sampleLine = "अरे घर आ गए? पहले चाय पियोगे या थोड़ा आराम करोगे?",
        ),
        MayaVoiceProfile(
            id = "zoya",
            name = "Zoya",
            roleLabel = "चंचल दोस्त",
            description = "खुशमिज़ाज, तेज़ और मस्ती भरी हिंदी आवाज़",
            pitch = 1.25f,
            speechRate = 1.12f,
            voiceSlotIndex = 1,
            preferredLocales = HINDI_ONLY,
            sampleLine = "अरे वाह! आज का दिन बहुत मस्त होने वाला है, बताओ क्या प्लान है!",
        ),
        MayaVoiceProfile(
            id = "meera",
            name = "Meera",
            roleLabel = "सुकून भरी",
            description = "रात की सुकून भरी बातों के लिए कोमल हिंदी आवाज़",
            pitch = 0.95f,
            speechRate = 0.87f,
            voiceSlotIndex = 2,
            preferredLocales = HINDI_ONLY,
            sampleLine = "शांत हो जाओ, दिन भर बहुत मेहनत की है। मैं ध्यान से सुन रही हूँ।",
        ),
        MayaVoiceProfile(
            id = "kavya",
            name = "Kavya",
            roleLabel = "समझदार आवाज़",
            description = "गहरी, सुलझी हुई और सीधी बात करने वाली हिंदी आवाज़",
            pitch = 0.83f,
            speechRate = 0.93f,
            voiceSlotIndex = 3,
            preferredLocales = HINDI_ONLY,
            sampleLine = "सीधी बात कहूँ तो पहले चिंता कम करो, बाकी सब अपने आप ठीक हो जाएगा।",
        ),
        MayaVoiceProfile(
            id = "riya",
            name = "Riya",
            roleLabel = "नटखट बहन",
            description = "प्यारी और छेड़छाड़ वाली छोटी बहन जैसी हिंदी आवाज़",
            pitch = 1.33f,
            speechRate = 1.07f,
            voiceSlotIndex = 4,
            preferredLocales = HINDI_ONLY,
            sampleLine = "ओये! फिर से देर तक जाग रहे हो? चलो जल्दी बताओ आज क्या काम है!",
        ),
        MayaVoiceProfile(
            id = "nandini",
            name = "Nandini",
            roleLabel = "साफ़ और मधुर",
            description = "एकदम स्पष्ट और सौम्य हिंदी उच्चारण",
            pitch = 0.92f,
            speechRate = 1.03f,
            voiceSlotIndex = 5,
            preferredLocales = HINDI_ONLY,
            sampleLine = "मैं तैयार हूँ। बताओ कौन-सा काम पहले पूरा करना है?",
        ),
        MayaVoiceProfile(
            id = "ananya",
            name = "Ananya",
            roleLabel = "मीठी सहेली",
            description = "दिल के करीब लगने वाली मीठी और भावुक हिंदी आवाज़",
            pitch = 1.14f,
            speechRate = 0.91f,
            voiceSlotIndex = 6,
            preferredLocales = HINDI_ONLY,
            sampleLine = "कोई टेंशन मत लो यार, मैं हूँ ना हमेशा तुम्हारे साथ।",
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
    val statusHint: String = "Tap Live Talk to speak hands-free",
)
