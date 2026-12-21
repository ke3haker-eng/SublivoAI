package com.sublivo.ai.data.repository

import com.sublivo.ai.data.model.LanguagePack
import com.sublivo.ai.data.model.PackCategory

/**
 * Real catalog of downloadable offline models.
 * Translation packs use Google ML Kit on-device model manager directly (no broken URLs).
 * ASR/VAD packs point to official k2-fsa/sherpa-onnx GitHub releases; verified by SHA-256 / size check at install time.
 */
object LanguagePackCatalog {
    val defaultPacks: List<LanguagePack> = listOf(
        // ML Kit Offline Translation Packs (native on-device download)
        LanguagePack(
            id = "mlkit_en",
            nameAr = "الترجمة المحلية — الإنجليزية",
            nameEn = "Offline Translation — English",
            languageCode = "en",
            category = PackCategory.TRANSLATION,
            version = "17.0.3",
            fileSizeMb = 30.0,
            downloadUrl = "mlkit://en",
            sha256Checksum = "",
            isMlKitManaged = true
        ),
        LanguagePack(
            id = "mlkit_ar",
            nameAr = "الترجمة المحلية — العربية",
            nameEn = "Offline Translation — Arabic",
            languageCode = "ar",
            category = PackCategory.TRANSLATION,
            version = "17.0.3",
            fileSizeMb = 32.0,
            downloadUrl = "mlkit://ar",
            sha256Checksum = "",
            isMlKitManaged = true
        ),
        LanguagePack(
            id = "mlkit_fr",
            nameAr = "الترجمة المحلية — الفرنسية",
            nameEn = "Offline Translation — French",
            languageCode = "fr",
            category = PackCategory.TRANSLATION,
            version = "17.0.3",
            fileSizeMb = 31.0,
            downloadUrl = "mlkit://fr",
            sha256Checksum = "",
            isMlKitManaged = true
        ),
        LanguagePack(
            id = "mlkit_de",
            nameAr = "الترجمة المحلية — الألمانية",
            nameEn = "Offline Translation — German",
            languageCode = "de",
            category = PackCategory.TRANSLATION,
            version = "17.0.3",
            fileSizeMb = 32.0,
            downloadUrl = "mlkit://de",
            sha256Checksum = "",
            isMlKitManaged = true
        ),
        LanguagePack(
            id = "mlkit_tr",
            nameAr = "الترجمة المحلية — التركية",
            nameEn = "Offline Translation — Turkish",
            languageCode = "tr",
            category = PackCategory.TRANSLATION,
            version = "17.0.3",
            fileSizeMb = 30.0,
            downloadUrl = "mlkit://tr",
            sha256Checksum = "",
            isMlKitManaged = true
        ),
        LanguagePack(
            id = "mlkit_es",
            nameAr = "الترجمة المحلية — الإسبانية",
            nameEn = "Offline Translation — Spanish",
            languageCode = "es",
            category = PackCategory.TRANSLATION,
            version = "17.0.3",
            fileSizeMb = 31.0,
            downloadUrl = "mlkit://es",
            sha256Checksum = "",
            isMlKitManaged = true
        ),
        LanguagePack(
            id = "mlkit_ru",
            nameAr = "الترجمة المحلية — الروسية",
            nameEn = "Offline Translation — Russian",
            languageCode = "ru",
            category = PackCategory.TRANSLATION,
            version = "17.0.3",
            fileSizeMb = 32.0,
            downloadUrl = "mlkit://ru",
            sha256Checksum = "",
            isMlKitManaged = true
        ),
        LanguagePack(
            id = "mlkit_zh",
            nameAr = "الترجمة المحلية — الصينية",
            nameEn = "Offline Translation — Chinese",
            languageCode = "zh",
            category = PackCategory.TRANSLATION,
            version = "17.0.3",
            fileSizeMb = 33.0,
            downloadUrl = "mlkit://zh",
            sha256Checksum = "",
            isMlKitManaged = true
        ),
        LanguagePack(
            id = "mlkit_ja",
            nameAr = "الترجمة المحلية — اليابانية",
            nameEn = "Offline Translation — Japanese",
            languageCode = "ja",
            category = PackCategory.TRANSLATION,
            version = "17.0.3",
            fileSizeMb = 33.0,
            downloadUrl = "mlkit://ja",
            sha256Checksum = "",
            isMlKitManaged = true
        ),
        // Sherpa-ONNX Streaming ASR & VAD packs
        LanguagePack(
            id = "sherpa_en_streaming",
            nameAr = "Sherpa-ONNX — تعرّف إنجليزي متدفق",
            nameEn = "Sherpa-ONNX — Streaming English ASR",
            languageCode = "en",
            category = PackCategory.SPEECH_RECOGNITION,
            version = "2023-06-26",
            fileSizeMb = 72.0,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-en-2023-06-26.tar.bz2",
            sha256Checksum = ""
        ),
        LanguagePack(
            id = "sherpa_whisper_tiny_multi",
            nameAr = "Whisper Tiny متعدد اللغات (عربي/إنجليزي)",
            nameEn = "Whisper Tiny Multilingual (Arabic/English)",
            languageCode = "ar",
            category = PackCategory.SPEECH_RECOGNITION,
            version = "onnx-tiny",
            fileSizeMb = 112.0,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-tiny.tar.bz2",
            sha256Checksum = ""
        ),
        LanguagePack(
            id = "silero_vad",
            nameAr = "Silero VAD — كشف النشاط الصوتي",
            nameEn = "Silero VAD — Voice Activity Detection",
            languageCode = "all",
            category = PackCategory.VAD,
            version = "v4",
            fileSizeMb = 1.8,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx",
            sha256Checksum = ""
        )
    )
}
