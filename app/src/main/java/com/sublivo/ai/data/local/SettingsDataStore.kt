package com.sublivo.ai.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.sublivo.ai.data.model.AppLanguage
import com.sublivo.ai.data.model.AppThemeMode
import com.sublivo.ai.data.model.CaptureMode
import com.sublivo.ai.data.model.MascotSettings
import com.sublivo.ai.data.model.MascotSkin
import com.sublivo.ai.data.model.ProcessingMode
import com.sublivo.ai.data.model.RecognitionEngineType
import com.sublivo.ai.data.model.SubtitleStyle
import com.sublivo.ai.data.model.TranslationEngineType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sublivo_settings")

data class UserPreferences(
    val appLanguage: AppLanguage = AppLanguage.ARABIC,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val mascotSkin: MascotSkin = MascotSkin.TEAL,
    val mascotSettings: MascotSettings = MascotSettings(),
    val sourceLang: String = "en",
    val targetLang: String = "ar",
    val arabicDialectTag: String = "ar-SA",
    val preferOfflineSpeech: Boolean = false,
    val cleanDuplicateWords: Boolean = true,
    val captureMode: CaptureMode = CaptureMode.PLAYBACK_CAPTURE,
    val processingMode: ProcessingMode = ProcessingMode.BALANCED,
    val recognitionEngine: RecognitionEngineType = RecognitionEngineType.ANDROID_SPEECH,
    val translationEngine: TranslationEngineType = TranslationEngineType.AUTO,
    val micGain: Float = 1.5f,
    val noiseGateThreshold: Float = 0.008f,
    val highPassEnabled: Boolean = true,
    val syncDelayMs: Long = 0L,
    val onlineProxyUrl: String = "",
    val saveHistoryLocally: Boolean = true,
    val mascotGuideSeen: Boolean = false,
    val overlayLastX: Int? = null,
    val overlayLastY: Int? = null,
    val subtitleStyle: SubtitleStyle = SubtitleStyle()
)

@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gson: Gson
) {
    private object Keys {
        val APP_LANG = stringPreferencesKey("app_language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val MASCOT_SKIN = stringPreferencesKey("mascot_skin")
        val MASCOT_SETTINGS_JSON = stringPreferencesKey("mascot_settings_json")
        val SOURCE_LANG = stringPreferencesKey("source_lang")
        val TARGET_LANG = stringPreferencesKey("target_lang")
        val ARABIC_DIALECT = stringPreferencesKey("arabic_dialect_tag")
        val PREFER_OFFLINE_SPEECH = booleanPreferencesKey("prefer_offline_speech")
        val CLEAN_DUPLICATES = booleanPreferencesKey("clean_duplicate_words")
        val CAPTURE_MODE = stringPreferencesKey("capture_mode")
        val PROCESSING_MODE = stringPreferencesKey("processing_mode")
        val RECOGNITION_ENGINE = stringPreferencesKey("recognition_engine")
        val TRANSLATION_ENGINE = stringPreferencesKey("translation_engine")
        val MIC_GAIN = floatPreferencesKey("mic_gain")
        val NOISE_GATE = floatPreferencesKey("noise_gate")
        val HIGH_PASS = booleanPreferencesKey("high_pass")
        val SYNC_DELAY = longPreferencesKey("sync_delay_ms")
        val ONLINE_PROXY_URL = stringPreferencesKey("online_proxy_url")
        val SAVE_HISTORY = booleanPreferencesKey("save_history")
        val MASCOT_GUIDE_SEEN = booleanPreferencesKey("mascot_guide_seen")
        val OVERLAY_LAST_X = intPreferencesKey("overlay_last_x")
        val OVERLAY_LAST_Y = intPreferencesKey("overlay_last_y")
        val SUBTITLE_STYLE_JSON = stringPreferencesKey("subtitle_style_json")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { p ->
        val style = p[Keys.SUBTITLE_STYLE_JSON]?.let {
            runCatching { gson.fromJson(it, SubtitleStyle::class.java) }.getOrNull()
        } ?: SubtitleStyle()

        val mascotSettings = p[Keys.MASCOT_SETTINGS_JSON]?.let {
            runCatching { gson.fromJson(it, MascotSettings::class.java) }.getOrNull()
        } ?: MascotSettings()

        UserPreferences(
            appLanguage = p[Keys.APP_LANG]?.let { name -> runCatching { AppLanguage.valueOf(name) }.getOrNull() } ?: AppLanguage.ARABIC,
            themeMode = p[Keys.THEME_MODE]?.let { name -> runCatching { AppThemeMode.valueOf(name) }.getOrNull() } ?: AppThemeMode.DARK,
            mascotSkin = p[Keys.MASCOT_SKIN]?.let { name -> runCatching { MascotSkin.valueOf(name) }.getOrNull() } ?: MascotSkin.TEAL,
            mascotSettings = mascotSettings,
            sourceLang = p[Keys.SOURCE_LANG] ?: "en",
            targetLang = p[Keys.TARGET_LANG] ?: "ar",
            arabicDialectTag = p[Keys.ARABIC_DIALECT] ?: "ar-SA",
            preferOfflineSpeech = p[Keys.PREFER_OFFLINE_SPEECH] ?: false,
            cleanDuplicateWords = p[Keys.CLEAN_DUPLICATES] ?: true,
            captureMode = p[Keys.CAPTURE_MODE]?.let { name -> runCatching { CaptureMode.valueOf(name) }.getOrNull() } ?: CaptureMode.PLAYBACK_CAPTURE,
            processingMode = p[Keys.PROCESSING_MODE]?.let { name -> runCatching { ProcessingMode.valueOf(name) }.getOrNull() } ?: ProcessingMode.BALANCED,
            recognitionEngine = p[Keys.RECOGNITION_ENGINE]?.let { name -> runCatching { RecognitionEngineType.valueOf(name) }.getOrNull() } ?: RecognitionEngineType.ANDROID_SPEECH,
            translationEngine = p[Keys.TRANSLATION_ENGINE]?.let { name -> runCatching { TranslationEngineType.valueOf(name) }.getOrNull() } ?: TranslationEngineType.AUTO,
            micGain = p[Keys.MIC_GAIN] ?: 1.5f,
            noiseGateThreshold = p[Keys.NOISE_GATE] ?: 0.008f,
            highPassEnabled = p[Keys.HIGH_PASS] ?: true,
            syncDelayMs = p[Keys.SYNC_DELAY] ?: 0L,
            onlineProxyUrl = p[Keys.ONLINE_PROXY_URL] ?: "",
            saveHistoryLocally = p[Keys.SAVE_HISTORY] ?: true,
            mascotGuideSeen = p[Keys.MASCOT_GUIDE_SEEN] ?: false,
            overlayLastX = p[Keys.OVERLAY_LAST_X],
            overlayLastY = p[Keys.OVERLAY_LAST_Y],
            subtitleStyle = style
        )
    }

    suspend fun updateAppLanguage(lang: AppLanguage) { context.dataStore.edit { it[Keys.APP_LANG] = lang.name } }
    suspend fun updateThemeMode(mode: AppThemeMode) { context.dataStore.edit { it[Keys.THEME_MODE] = mode.name } }
    suspend fun updateMascotSkin(skin: MascotSkin) { context.dataStore.edit { it[Keys.MASCOT_SKIN] = skin.name } }
    suspend fun updateMascotSettings(settings: MascotSettings) {
        val safe = settings.copy(sizeScale = settings.sizeScale.coerceIn(0.75f, 1.5f))
        context.dataStore.edit { it[Keys.MASCOT_SETTINGS_JSON] = gson.toJson(safe) }
    }
    suspend fun updateSourceLang(code: String) { context.dataStore.edit { it[Keys.SOURCE_LANG] = code } }
    suspend fun updateTargetLang(code: String) { context.dataStore.edit { it[Keys.TARGET_LANG] = code } }
    suspend fun updateArabicDialect(tag: String) { context.dataStore.edit { it[Keys.ARABIC_DIALECT] = tag } }
    suspend fun updatePreferOfflineSpeech(enabled: Boolean) { context.dataStore.edit { it[Keys.PREFER_OFFLINE_SPEECH] = enabled } }
    suspend fun updateCleanDuplicateWords(enabled: Boolean) { context.dataStore.edit { it[Keys.CLEAN_DUPLICATES] = enabled } }
    suspend fun updateCaptureMode(mode: CaptureMode) { context.dataStore.edit { it[Keys.CAPTURE_MODE] = mode.name } }
    suspend fun updateProcessingMode(mode: ProcessingMode) { context.dataStore.edit { it[Keys.PROCESSING_MODE] = mode.name } }
    suspend fun updateRecognitionEngine(engine: RecognitionEngineType) { context.dataStore.edit { it[Keys.RECOGNITION_ENGINE] = engine.name } }
    suspend fun updateTranslationEngine(engine: TranslationEngineType) { context.dataStore.edit { it[Keys.TRANSLATION_ENGINE] = engine.name } }
    suspend fun updateMicGain(gain: Float) { context.dataStore.edit { it[Keys.MIC_GAIN] = gain.coerceIn(0.5f, 5.0f) } }
    suspend fun updateNoiseGate(threshold: Float) { context.dataStore.edit { it[Keys.NOISE_GATE] = threshold.coerceIn(0.0f, 0.1f) } }
    suspend fun updateHighPass(enabled: Boolean) { context.dataStore.edit { it[Keys.HIGH_PASS] = enabled } }
    suspend fun updateSyncDelayMs(delayMs: Long) { context.dataStore.edit { it[Keys.SYNC_DELAY] = delayMs.coerceIn(-5000L, 5000L) } }
    suspend fun updateOnlineProxyUrl(url: String) { context.dataStore.edit { it[Keys.ONLINE_PROXY_URL] = url.trim() } }
    suspend fun updateSaveHistory(enabled: Boolean) { context.dataStore.edit { it[Keys.SAVE_HISTORY] = enabled } }
    suspend fun updateMascotGuideSeen(seen: Boolean) { context.dataStore.edit { it[Keys.MASCOT_GUIDE_SEEN] = seen } }
    suspend fun updateOverlayPosition(x: Int, y: Int) { context.dataStore.edit { it[Keys.OVERLAY_LAST_X] = x; it[Keys.OVERLAY_LAST_Y] = y } }
    suspend fun updateSubtitleStyle(style: SubtitleStyle) {
        context.dataStore.edit { it[Keys.SUBTITLE_STYLE_JSON] = gson.toJson(style) }
    }
}
