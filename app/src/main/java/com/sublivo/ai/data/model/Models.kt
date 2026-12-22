package com.sublivo.ai.data.model

import androidx.compose.runtime.Immutable

enum class AppLanguage(val code: String, val displayNameAr: String, val displayNameEn: String, val isRtl: Boolean) {
    ARABIC("ar", "العربية", "Arabic", true),
    ENGLISH("en", "English", "English", false)
}

enum class CaptureMode(val labelAr: String, val labelEn: String) {
    PLAYBACK_CAPTURE("التقاط صوت التطبيقات", "App Audio Capture"),
    MICROPHONE_FALLBACK("الميكروفون (وضع بديل)", "Microphone (Fallback)"),
    LOCAL_VIDEO("فيديو محلي", "Local Video")
}

enum class ProcessingMode(val labelAr: String, val labelEn: String, val descriptionAr: String) {
    FAST("سريع", "Fast", "أقل تأخير واستهلاك بطارية"),
    BALANCED("متوازن", "Balanced", "توازن مثالي بين السرعة والدقة"),
    HIGH_ACCURACY("دقة عالية", "High Accuracy", "أفضل دقة تعرّف وترجمة")
}

enum class RecognitionEngineType(val labelAr: String, val labelEn: String) {
    ANDROID_SPEECH("Android مباشر (فوري)", "Android Live (Instant)"),
    SHERPA_ONNX("Sherpa-ONNX (أوفلاين)", "Sherpa-ONNX (Offline)"),
    WHISPER_CPP("Whisper.cpp (اختياري)", "Whisper.cpp (Optional)"),
    VOSK("Vosk خفيف (اختياري)", "Vosk Lightweight (Optional)")
}

enum class TranslationEngineType(val labelAr: String, val labelEn: String) {
    AUTO("تلقائي (ذكي)", "Auto (Smart)"),
    ML_KIT_OFFLINE("ML Kit (بدون إنترنت)", "ML Kit (Offline)"),
    ONLINE_PROXY("ترجمة سحابية عبر Proxy", "Online Proxy API"),
    ONLINE_DEEPL("DeepL (يتطلب Proxy/مفتاح)", "DeepL (Proxy/Key)"),
    ONLINE_GOOGLE_CLOUD("Google Cloud (يتطلب Proxy/مفتاح)", "Google Cloud (Proxy/Key)")
}

enum class TranslationStatus {
    OFFLINE_USED,
    ONLINE_USED,
    MODEL_UNAVAILABLE,
    FAILED_OFFLINE_FALLBACK,
    FAILED,
    SKIPPED_SAME_LANGUAGE
}

enum class SubtitleDisplayMode(val labelAr: String, val labelEn: String) {
    BILINGUAL("أصلي + مترجم", "Original + Translated"),
    TRANSLATION_ONLY("الترجمة فقط", "Translation Only"),
    ORIGINAL_ONLY("النص الأصلي فقط", "Original Only")
}

enum class SubtitlePositionPreset(val labelAr: String, val labelEn: String, val biasY: Float) {
    TOP("أعلى الشاشة", "Top", 0.08f),
    CENTER("منتصف الشاشة", "Center", 0.45f),
    BOTTOM("أسفل الشاشة", "Bottom", 0.80f),
    CUSTOM("مخصص", "Custom", 0.72f)
}

enum class PackCategory(val labelAr: String, val labelEn: String) {
    ALL("الكل", "All"),
    SPEECH_RECOGNITION("التعرف على الكلام", "Speech Recognition"),
    TRANSLATION("الترجمة", "Translation"),
    LANGUAGE_DETECTION("كشف اللغة", "Language Detection"),
    VAD("كشف النشاط الصوتي", "VAD")
}

enum class PackInstallStatus {
    NOT_INSTALLED,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    INSTALLED,
    FAILED
}

enum class ExportFormat(val extension: String, val mimeType: String, val label: String) {
    SRT("srt", "application/x-subrip", "SRT"),
    VTT("vtt", "text/vtt", "VTT"),
    TXT("txt", "text/plain", "TXT"),
    JSON("json", "application/json", "JSON")
}

enum class MascotSkin(val labelAr: String, val labelEn: String, val glowColorHex: Long) {
    TEAL("فيروزي", "Teal", 0xFF00D4AA),
    NEON_PURPLE("نيون بنفسجي", "Neon Purple", 0xFFA855F7),
    GOLD("ذهبي هادئ", "Calm Gold", 0xFFF59E0B)
}

enum class MascotDoubleTapAction(val labelAr: String, val labelEn: String) {
    TOGGLE_MIC("تبديل المايك", "Toggle Mic"),
    TOGGLE_TEXT_ONLY("النص فقط", "Text Only"),
    NONE("بدون", "Off")
}

@Immutable
data class MascotSettings(
    val sizeScale: Float = 1.0f,
    val edgeSnapEnabled: Boolean = true,
    val idleBreathingEnabled: Boolean = true,
    val liftEffectEnabled: Boolean = true,
    val doubleTapAction: MascotDoubleTapAction = MascotDoubleTapAction.TOGGLE_MIC,
    val bubbleTipsEnabled: Boolean = true,
    val sleepModeEnabled: Boolean = true,
    val rollingTextEnabled: Boolean = true
)

enum class AppThemeMode(val labelAr: String, val labelEn: String) {
    DARK("داكن", "Dark"),
    LIGHT("فاتح", "Light"),
    SYSTEM("النظام", "System")
}

enum class SessionRunState {
    IDLE,
    LISTENING,
    PAUSED,
    ERROR
}

@Immutable
data class SupportedLanguage(
    val code: String,
    val nameAr: String,
    val nameEn: String,
    val mlKitCode: String? = code
)

object LanguageCatalog {
    val ALL = listOf(
        SupportedLanguage("auto", "كشف تلقائي", "Auto Detect", null),
        SupportedLanguage("en", "الإنجليزية", "English", "en"),
        SupportedLanguage("ar", "العربية", "Arabic", "ar"),
        SupportedLanguage("fr", "الفرنسية", "French", "fr"),
        SupportedLanguage("de", "الألمانية", "German", "de"),
        SupportedLanguage("tr", "التركية", "Turkish", "tr"),
        SupportedLanguage("es", "الإسبانية", "Spanish", "es"),
        SupportedLanguage("ru", "الروسية", "Russian", "ru"),
        SupportedLanguage("zh", "الصينية", "Chinese", "zh"),
        SupportedLanguage("ja", "اليابانية", "Japanese", "ja"),
        SupportedLanguage("it", "الإيطالية", "Italian", "it"),
        SupportedLanguage("ko", "الكورية", "Korean", "ko")
    )

    val TARGET_LANGUAGES = ALL.filter { it.code != "auto" }

    fun findByCode(code: String): SupportedLanguage =
        ALL.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SupportedLanguage(code, code, code, code)
}

@Immutable
data class SubtitleCue(
    val id: Long = 0,
    val startMs: Long,
    val endMs: Long,
    val originalText: String,
    val translatedText: String,
    val sourceLang: String,
    val targetLang: String,
    val isPartial: Boolean = false,
    val confidence: Float = 1.0f,
    val translationStatus: TranslationStatus = TranslationStatus.OFFLINE_USED
)

@Immutable
data class SubtitleStyle(
    val fontSizeSp: Float = 18f,
    val originalFontSizeSp: Float = 13f,
    val textColorHex: Long = 0xFFFFFFFF,
    val originalTextColorHex: Long = 0xFFCBD5E1,
    val backgroundColorHex: Long = 0xFF0B0F19,
    val backgroundOpacity: Float = 0.78f,
    val cornerRadiusDp: Float = 14f,
    val paddingDp: Float = 12f,
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val textOutlineEnabled: Boolean = true,
    val textShadowEnabled: Boolean = true,
    val maxLines: Int = 3,
    val lineSpacingMultiplier: Float = 1.25f,
    val displayMode: SubtitleDisplayMode = SubtitleDisplayMode.BILINGUAL,
    val positionPreset: SubtitlePositionPreset = SubtitlePositionPreset.BOTTOM,
    val customYBias: Float = 0.80f,
    val customXBias: Float = 0.50f,
    val widthFraction: Float = 0.92f,
    val syncDelayMs: Long = 0L,
    val minDisplayDurationMs: Long = 1200L,
    val fontFamilyName: String = "sans-serif"
)

@Immutable
data class LanguagePack(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val languageCode: String,
    val category: PackCategory,
    val version: String,
    val fileSizeMb: Double,
    val downloadUrl: String,
    val sha256Checksum: String,
    val isMlKitManaged: Boolean = false,
    val status: PackInstallStatus = PackInstallStatus.NOT_INSTALLED,
    val progressPercent: Int = 0,
    val errorMessage: String? = null
)

@Immutable
data class DeviceCapabilityProfile(
    val totalRamMb: Long,
    val cpuCores: Int,
    val freeStorageMb: Long,
    val recommendedMode: ProcessingMode,
    val recommendedEngine: RecognitionEngineType
)
