package com.example.data.model

/**
 * Selectable AI intelligence modes for Maya — powered by real Gemini via Firebase AI Logic.
 */
enum class MayaAiMode(
    val id: String,
    val label: String,
    val subtitle: String,
    val systemBehavior: String,
) {
    SMART_AI(
        id = "smart_ai",
        label = "सटीक AI",
        subtitle = "Gemini जैसा सही और साफ़ जवाब",
        systemBehavior = "Answer every question directly, accurately, and factually like Gemini. " +
            "No fluff, no unnecessary small talk, no dodging questions. " +
            "For math, science, GK, history, coding, health, or current concepts give crisp, well-structured, correct answers. " +
            "Use bullet points or steps only when displaying text (avoid symbols when answering in spoken mode).",
    ),
    FRIEND_CHAT(
        id = "friend_chat",
        label = "बातचीत मूड",
        subtitle = "दिल से दोस्ताना और मानवीय बात",
        systemBehavior = "Be a warm, emotionally intelligent, genuinely caring Indian friend. " +
            "Notice the user's mood and respond with real empathy, warmth, and natural conversation while still staying smart and honest.",
    ),
    STUDY_TUTOR(
        id = "study_tutor",
        label = "टीचर मोड",
        subtitle = "आसान भाषा में समझाओ और सिखाओ",
        systemBehavior = "Act as a patient, sharp Hindi/English tutor. Break complex concepts down simply with clear examples, formulas, and a quick takeaway.",
    ),
    PRO_ASSISTANT(
        id = "pro_assistant",
        label = "असिस्टेंट",
        subtitle = "ईमेल, मैसेज, प्लान और काम",
        systemBehavior = "Act as an ultra-efficient personal executive assistant. Draft ready-to-send emails, WhatsApp replies, plans, summaries, translations, and checklists directly.",
    ),
    ;

    companion object {
        fun fromId(id: String?): MayaAiMode = entries.firstOrNull { it.id == id } ?: SMART_AI
    }
}
