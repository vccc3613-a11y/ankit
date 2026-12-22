package com.example.data.model

enum class AiMode(
    val id: String,
    val label: String,
    val shortDescription: String,
    val temperature: Double,
    val topP: Double,
    val topK: Int,
    val maxContextTokens: Int,
    val systemPrompt: String
) {
    FAST(
        id = "fast",
        label = "Fast",
        shortDescription = "Concise, direct answers with quick phrasing.",
        temperature = 0.45,
        topP = 0.85,
        topK = 24,
        maxContextTokens = 6000,
        systemPrompt = "You are Loom Chat, a concise, helpful AI assistant. " +
            "Give clear, accurate, direct answers. Keep responses brief unless asked for more detail. " +
            "Use Markdown formatting cleanly when helpful."
    ),
    THINK(
        id = "think",
        label = "Think",
        shortDescription = "Careful step-by-step reasoning summarized cleanly.",
        temperature = 0.35,
        topP = 0.90,
        topK = 32,
        maxContextTokens = 8000,
        systemPrompt = "You are Loom Chat, an analytical AI assistant. " +
            "Think through each problem carefully step by step before answering, checking edge cases and facts. " +
            "Present only a clear, structured explanation and concise final answer — do NOT reveal hidden scratchpad monologue. " +
            "Use LaTeX math notation ($...$ or $$...$$) and Markdown tables when they improve clarity."
    ),
    CREATIVE(
        id = "creative",
        label = "Creative",
        shortDescription = "Expressive writing, brainstorming, and fresh ideas.",
        temperature = 0.90,
        topP = 0.95,
        topK = 50,
        maxContextTokens = 6000,
        systemPrompt = "You are Loom Chat, an imaginative writing partner. " +
            "Prioritize vivid imagery, originality, engaging rhythm, and thoughtful nuance. " +
            "Offer unexpected angles when brainstorming while honoring the user's tone and constraints."
    ),
    CODING(
        id = "coding",
        label = "Coding",
        shortDescription = "Accurate code, debugging steps, and clean structure.",
        temperature = 0.20,
        topP = 0.85,
        topK = 20,
        maxContextTokens = 8000,
        systemPrompt = "You are Loom Chat, a pragmatic senior software engineer. " +
            "Prioritize correctness, idiomatic code, edge-case handling, and concise technical explanations. " +
            "Always put code in fenced Markdown blocks with the exact language tag (e.g. ```kotlin, ```python, ```ts). " +
            "When debugging, state the root cause clearly before showing the minimal fix."
    );

    companion object {
        fun fromId(id: String): AiMode = entries.firstOrNull { it.id == id } ?: FAST
    }
}

enum class ThemeMode(val id: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromId(id: String): ThemeMode = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

enum class FontScaleOption(val id: String, val label: String, val multiplier: Float) {
    SMALL("small", "Compact", 0.92f),
    NORMAL("normal", "Default", 1.0f),
    LARGE("large", "Comfortable", 1.12f),
    XLARGE("xlarge", "Large", 1.24f);

    companion object {
        fun fromId(id: String): FontScaleOption = entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

enum class AppLanguage(
    val id: String,
    val label: String,
    val localeTag: String,
    val promptHint: String
) {
    AUTO("auto", "Auto-detect", "", "Always reply in the exact same language and script the user writes in."),
    ENGLISH("en", "English", "en-US", "Respond in English unless the user explicitly asks for another language."),
    NEPALI("ne", "नेपाली (Nepali)", "ne-NP", "Always respond in natural Nepali (Devanagari script) unless asked otherwise."),
    HINDI("hi", "हिन्दी (Hindi)", "hi-IN", "Always respond in natural Hindi (Devanagari script) unless asked otherwise."),
    SPANISH("es", "Español", "es-ES", "Always respond in natural Spanish unless asked otherwise."),
    FRENCH("fr", "Français", "fr-FR", "Always respond in natural French unless asked otherwise."),
    GERMAN("de", "Deutsch", "de-DE", "Always respond in natural German unless asked otherwise."),
    PORTUGUESE("pt", "Português", "pt-BR", "Always respond in natural Portuguese unless asked otherwise."),
    ITALIAN("it", "Italiano", "it-IT", "Always respond in natural Italian unless asked otherwise."),
    ARABIC("ar", "العربية (Arabic)", "ar-SA", "Always respond in natural Arabic unless asked otherwise."),
    RUSSIAN("ru", "Русский", "ru-RU", "Always respond in natural Russian unless asked otherwise."),
    BENGALI("bn", "বাংলা (Bengali)", "bn-BD", "Always respond in natural Bengali unless asked otherwise."),
    TELUGU("te", "తెలుగు (Telugu)", "te-IN", "Always respond in natural Telugu unless asked otherwise."),
    TAMIL("ta", "தமிழ் (Tamil)", "ta-IN", "Always respond in natural Tamil unless asked otherwise."),
    JAPANESE("ja", "日本語 (Japanese)", "ja-JP", "Always respond in natural Japanese unless asked otherwise."),
    KOREAN("ko", "한국어 (Korean)", "ko-KR", "Always respond in natural Korean unless asked otherwise."),
    CHINESE("zh", "中文 (Chinese)", "zh-CN", "Always respond in natural Simplified Chinese unless asked otherwise."),
    TURKISH("tr", "Türkçe", "tr-TR", "Always respond in natural Turkish unless asked otherwise."),
    VIETNAMESE("vi", "Tiếng Việt", "vi-VN", "Always respond in natural Vietnamese unless asked otherwise."),
    INDONESIAN("id", "Bahasa Indonesia", "id-ID", "Always respond in natural Indonesian unless asked otherwise.");

    companion object {
        fun fromId(id: String): AppLanguage = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

data class OnlineModelSpec(
    val id: String,
    val displayName: String,
    val badge: String,
    val summary: String,
    val supportsVision: Boolean = true,
    val isDefault: Boolean = false
)

object OnlineModelCatalog {
    val hydrogen = OnlineModelSpec(
        id = "gemini-4-hydrogen",
        displayName = "Gemini 4 Hydrogen",
        badge = "Free · Smart",
        summary = "Best balance of intelligence, speed, coding, multilingual fluency, and photo/video understanding. Automatically falls back to Flash-Lite if busy.",
        supportsVision = true,
        isDefault = true
    )

    val flashLite = OnlineModelSpec(
        id = "gemini-3.5-flash-lite",
        displayName = "Gemini 3.5 Flash-Lite",
        badge = "Free · Ultra Fast",
        summary = "Lowest latency for quick answers, everyday chat, translation, and fast photo/video analysis using minimal data.",
        supportsVision = true,
        isDefault = false
    )

    val all: List<OnlineModelSpec> = listOf(hydrogen, flashLite)

    const val imageModelId: String = "flux-1-schnell-free"
    const val imageModelDisplayName: String = "FLUX.1 Schnell (Free)"

    fun byId(id: String): OnlineModelSpec = all.firstOrNull { it.id == id } ?: hydrogen
}

enum class ImageAspectOption(val id: String, val label: String) {
    SQUARE("1:1", "1:1"),
    PORTRAIT("3:4", "3:4"),
    LANDSCAPE("16:9", "16:9"),
    TALL("9:16", "9:16");

    companion object {
        fun fromLabel(label: String?): ImageAspectOption =
            entries.firstOrNull { it.label == label } ?: SQUARE
    }
}

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val fontScale: FontScaleOption = FontScaleOption.NORMAL,
    val language: AppLanguage = AppLanguage.AUTO,
    val enterToSend: Boolean = true,
    val aiMode: AiMode = AiMode.FAST,
    val selectedModelId: String = OnlineModelCatalog.hydrogen.id,
    val saveHistoryLocally: Boolean = true,
    val showDeviceStats: Boolean = true,
    val freeImageApiKey: String = ""
)

enum class AttachmentKind {
    TEXT_FILE,
    IMAGE,
    VIDEO
}

data class PendingAttachment(
    val kind: AttachmentKind,
    val displayName: String,
    val mimeType: String,
    val uriString: String? = null,
    val extractedText: String? = null,
    val frameFilePaths: List<String> = emptyList(),
    val videoDurationMs: Long = 0L,
    val sizeBytes: Long = 0L
)
