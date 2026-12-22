package com.sublivo.ai.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.google.gson.Gson
import com.sublivo.ai.audio.AudioCaptureManager
import com.sublivo.ai.audio.AudioSessionManager
import com.sublivo.ai.data.local.SettingsDataStore
import com.sublivo.ai.data.local.SubtitlePresetEntity
import com.sublivo.ai.data.local.SubtitleSessionEntity
import com.sublivo.ai.data.local.UserPreferences
import com.sublivo.ai.data.model.AppLanguage
import com.sublivo.ai.data.model.AppThemeMode
import com.sublivo.ai.data.model.CaptureMode
import com.sublivo.ai.data.model.DeviceCapabilityProfile
import com.sublivo.ai.data.model.ExportFormat
import com.sublivo.ai.data.local.GlossaryDao
import com.sublivo.ai.data.local.GlossaryEntryEntity
import com.sublivo.ai.data.local.VocabularyDao
import com.sublivo.ai.data.local.VocabularyEntryEntity
import com.sublivo.ai.data.model.LanguagePack
import com.sublivo.ai.data.model.MascotSkin
import com.sublivo.ai.data.model.PackCategory
import com.sublivo.ai.data.model.PackInstallStatus
import com.sublivo.ai.data.model.ProcessingMode
import com.sublivo.ai.data.model.RecognitionEngineType
import com.sublivo.ai.data.model.SessionRunState
import com.sublivo.ai.data.model.SubtitleCue
import com.sublivo.ai.data.model.SubtitleStyle
import com.sublivo.ai.data.model.TranslationEngineType
import com.sublivo.ai.data.repository.LanguagePackRepository
import com.sublivo.ai.data.repository.SessionRepository
import com.sublivo.ai.engine.DeviceTierSelector
import com.sublivo.ai.engine.OfflineTranslationEngine
import com.sublivo.ai.engine.TranslationCoordinator
import com.sublivo.ai.overlay.OverlayController
import com.sublivo.ai.overlay.OverlayState
import com.sublivo.ai.service.DownloadWorker
import com.sublivo.ai.service.SubtitleForegroundService
import com.sublivo.ai.utils.DownloadVerifier
import com.sublivo.ai.utils.SubtitleExporter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsDataStore: SettingsDataStore,
    private val sessionRepository: SessionRepository,
    private val packRepository: LanguagePackRepository
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = settingsDataStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val recentSessions: StateFlow<List<SubtitleSessionEntity>> = sessionRepository.observeSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val installedPacksCount: StateFlow<Int> = packRepository.observePacks()
        .combine(MutableStateFlow(0)) { packs, _ -> packs.count { it.status == PackInstallStatus.INSTALLED } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val deviceProfile: DeviceCapabilityProfile = DeviceTierSelector.inspect(context)
    val runState: StateFlow<SessionRunState> = SubtitleForegroundService.runState

    fun updateSourceLang(code: String) { viewModelScope.launch { settingsDataStore.updateSourceLang(code) } }
    fun updateTargetLang(code: String) { viewModelScope.launch { settingsDataStore.updateTargetLang(code) } }
}

@HiltViewModel
class LiveSubtitleViewModel @Inject constructor(
    private val settingsDataStore: SettingsDataStore,
    private val audioSessionManager: AudioSessionManager,
    private val overlayController: OverlayController,
    private val translationCoordinator: TranslationCoordinator
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = settingsDataStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val runState: StateFlow<SessionRunState> = SubtitleForegroundService.runState
    val liveCues: StateFlow<List<SubtitleCue>> = SubtitleForegroundService.liveCues
    val engineNotice: StateFlow<String?> = SubtitleForegroundService.engineNotice
    val activeMode: StateFlow<CaptureMode> = audioSessionManager.activeMode
    val audioLevelDbfs: StateFlow<Float> = audioSessionManager.audioLevelDbfs
    val isSpeechDetected: StateFlow<Boolean> = audioSessionManager.isSpeechDetected
    val overlayState: StateFlow<OverlayState> = overlayController.state

    private val _testTranslationResult = MutableStateFlow<String?>(null)
    val testTranslationResult: StateFlow<String?> = _testTranslationResult.asStateFlow()

    fun setCaptureMode(mode: CaptureMode) { viewModelScope.launch { settingsDataStore.updateCaptureMode(mode) } }
    fun setRecognitionEngine(engine: RecognitionEngineType) { viewModelScope.launch { settingsDataStore.updateRecognitionEngine(engine) } }
    fun setSourceLang(code: String) { viewModelScope.launch { settingsDataStore.updateSourceLang(code) } }
    fun setTargetLang(code: String) { viewModelScope.launch { settingsDataStore.updateTargetLang(code) } }
    fun setTranslationEngine(engine: TranslationEngineType) { viewModelScope.launch { settingsDataStore.updateTranslationEngine(engine) } }
    fun setSyncDelay(ms: Long) { viewModelScope.launch { settingsDataStore.updateSyncDelayMs(ms) } }

    fun testQuickTranslation(sample: String) {
        viewModelScope.launch {
            val prefs = settingsDataStore.preferencesFlow.first()
            val out = translationCoordinator.translate(
                text = sample,
                sourceLang = if (prefs.sourceLang == "auto") "en" else prefs.sourceLang,
                targetLang = prefs.targetLang,
                preferredEngine = prefs.translationEngine,
                proxyUrl = prefs.onlineProxyUrl
            )
            _testTranslationResult.value = if (out.error != null) {
                "${out.text} (${out.status.name}: ${out.error})"
            } else {
                out.text
            }
            overlayController.updateCue(
                SubtitleCue(
                    startMs = 0L,
                    endMs = 3000L,
                    originalText = sample,
                    translatedText = out.text,
                    sourceLang = prefs.sourceLang,
                    targetLang = prefs.targetLang,
                    translationStatus = out.status
                )
            )
        }
    }
}

@HiltViewModel
class VideoPlayerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioCaptureManager: AudioCaptureManager,
    private val sessionRepository: SessionRepository,
    private val settingsDataStore: SettingsDataStore
) : ViewModel() {

    private val _selectedVideoUri = MutableStateFlow<Uri?>(null)
    val selectedVideoUri: StateFlow<Uri?> = _selectedVideoUri.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _generatedCues = MutableStateFlow<List<SubtitleCue>>(emptyList())
    val generatedCues: StateFlow<List<SubtitleCue>> = _generatedCues.asStateFlow()

    private val _extractedFrames = MutableStateFlow(0)
    val extractedFrames: StateFlow<Int> = _extractedFrames.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    fun selectVideo(uri: Uri?) {
        _selectedVideoUri.value = uri
        _extractedFrames.value = 0
        _statusMessage.value = null
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed.coerceIn(0.5f, 2.0f)
    }

    fun extractAudioFromVideo() {
        val uri = _selectedVideoUri.value ?: return
        viewModelScope.launch {
            _statusMessage.value = "جاري استخراج المسار الصوتي من الفيديو..."
            _extractedFrames.value = 0
            runCatching {
                audioCaptureManager.captureFromLocalVideo(context, uri).collect {
                    _extractedFrames.value += 1
                }
                _statusMessage.value = "اكتمل استخراج الصوت (${_extractedFrames.value} مقطع 16kHz جاهز لمحرك التعرّف)."
            }.onFailure { err ->
                _statusMessage.value = "تعذّر استخراج الصوت: ${err.localizedMessage}"
            }
        }
    }

    fun exportToFile(format: ExportFormat, onReady: (File) -> Unit) {
        viewModelScope.launch {
            val prefs = settingsDataStore.preferencesFlow.first()
            val content = SubtitleExporter.export(_generatedCues.value, format, prefs.subtitleStyle.displayMode)
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, "sublivo_export_${System.currentTimeMillis()}.${format.extension}")
            file.writeText(content, Charsets.UTF_8)
            onReady(file)
        }
    }

    fun saveCurrentSession(title: String) {
        if (_generatedCues.value.isEmpty()) {
            _statusMessage.value = "لا توجد ترجمات محفوظة بعد لتصديرها."
            return
        }
        viewModelScope.launch {
            val prefs = settingsDataStore.preferencesFlow.first()
            val sid = sessionRepository.createSession(
                title = title,
                videoName = _selectedVideoUri.value?.lastPathSegment,
                sourceLang = prefs.sourceLang,
                targetLang = prefs.targetLang,
                captureMode = CaptureMode.LOCAL_VIDEO.name,
                processingMode = prefs.processingMode.name
            )
            _generatedCues.value.forEach { sessionRepository.appendCue(sid, it) }
            _statusMessage.value = "تم حفظ الجلسة بنجاح."
        }
    }
}

@HiltViewModel
class LanguagePackViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val packRepository: LanguagePackRepository,
    private val offlineTranslationEngine: OfflineTranslationEngine
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow(PackCategory.ALL)
    val selectedCategory: StateFlow<PackCategory> = _selectedCategory.asStateFlow()

    val packs: StateFlow<List<LanguagePack>> = combine(
        packRepository.observePacks(),
        _searchQuery,
        _selectedCategory
    ) { all, query, cat ->
        all.filter { pack ->
            val matchesCat = cat == PackCategory.ALL || pack.category == cat
            val q = query.trim().lowercase()
            val matchesQ = q.isEmpty() ||
                pack.nameAr.lowercase().contains(q) ||
                pack.nameEn.lowercase().contains(q) ||
                pack.languageCode.lowercase().contains(q)
            matchesCat && matchesQ
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val freeStorageMb: Long
        get() = DownloadVerifier.availableStorageMb(context.filesDir)

    init {
        refreshMlKitStatus()
    }

    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun setCategory(c: PackCategory) { _selectedCategory.value = c }

    fun refreshMlKitStatus() {
        viewModelScope.launch {
            packRepository.observePacks().first().filter { it.isMlKitManaged }.forEach { pack ->
                val downloaded = offlineTranslationEngine.isModelDownloaded(pack.languageCode)
                if (downloaded && pack.status != PackInstallStatus.INSTALLED) {
                    packRepository.updatePackState(pack.id, PackInstallStatus.INSTALLED, 100, version = pack.version)
                }
            }
        }
    }

    fun downloadPack(pack: LanguagePack) {
        if (pack.isMlKitManaged) {
            viewModelScope.launch {
                packRepository.updatePackState(pack.id, PackInstallStatus.DOWNLOADING, 15)
                val res = offlineTranslationEngine.downloadModel(pack.languageCode, requireWifi = false)
                res.onSuccess {
                    packRepository.updatePackState(pack.id, PackInstallStatus.INSTALLED, 100, version = pack.version)
                }.onFailure { err ->
                    packRepository.updatePackState(
                        pack.id,
                        PackInstallStatus.FAILED,
                        0,
                        error = err.localizedMessage ?: "تعذّر تنزيل نموذج ML Kit."
                    )
                }
            }
        } else {
            viewModelScope.launch {
                packRepository.updatePackState(pack.id, PackInstallStatus.DOWNLOADING, 1)
                val req = OneTimeWorkRequestBuilder<DownloadWorker>()
                    .setInputData(workDataOf(DownloadWorker.KEY_PACK_ID to pack.id))
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(
                    "dl_${pack.id}",
                    ExistingWorkPolicy.KEEP,
                    req
                )
            }
        }
    }

    fun cancelDownload(pack: LanguagePack) {
        if (!pack.isMlKitManaged) {
            WorkManager.getInstance(context).cancelUniqueWork("dl_${pack.id}")
        }
        viewModelScope.launch {
            packRepository.updatePackState(pack.id, PackInstallStatus.PAUSED, pack.progressPercent)
        }
    }

    fun removePack(pack: LanguagePack) {
        viewModelScope.launch {
            if (pack.isMlKitManaged) {
                offlineTranslationEngine.deleteModel(pack.languageCode)
            } else {
                File(context.filesDir, "models/${pack.id}").deleteRecursively()
            }
            packRepository.removePackRecord(pack.id)
        }
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsDataStore: SettingsDataStore,
    private val sessionRepository: SessionRepository,
    private val overlayController: OverlayController,
    private val vocabularyDao: VocabularyDao,
    private val glossaryDao: GlossaryDao,
    private val gson: Gson
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = settingsDataStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val presets: StateFlow<List<SubtitlePresetEntity>> = sessionRepository.observePresets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setAppLanguage(lang: AppLanguage) { viewModelScope.launch { settingsDataStore.updateAppLanguage(lang) } }
    fun setThemeMode(mode: AppThemeMode) { viewModelScope.launch { settingsDataStore.updateThemeMode(mode) } }
    fun setMascotSkin(skin: MascotSkin) { viewModelScope.launch { settingsDataStore.updateMascotSkin(skin) } }
    val vocabularyList: StateFlow<List<VocabularyEntryEntity>> = vocabularyDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val glossaryList: StateFlow<List<GlossaryEntryEntity>> = glossaryDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun addVocabulary(src: String, tr: String) { if (src.isBlank() || tr.isBlank()) return; viewModelScope.launch { vocabularyDao.insert(VocabularyEntryEntity(sourceWord = src.trim(), translatedWord = tr.trim(), sourceLang = preferences.value.sourceLang, targetLang = preferences.value.targetLang, createdAtMs = System.currentTimeMillis())) } }
    fun deleteVocabulary(id: Long) { viewModelScope.launch { vocabularyDao.deleteById(id) } }
    fun addGlossary(term: String, pref: String) { if (term.isBlank() || pref.isBlank()) return; viewModelScope.launch { glossaryDao.upsert(GlossaryEntryEntity(sourceTerm = term.trim(), preferredTranslation = pref.trim())) } }
    fun deleteGlossary(id: Long) { viewModelScope.launch { glossaryDao.deleteById(id) } }
    fun setProcessingMode(mode: ProcessingMode) { viewModelScope.launch { settingsDataStore.updateProcessingMode(mode) } }
    fun setRecognitionEngine(engine: RecognitionEngineType) { viewModelScope.launch { settingsDataStore.updateRecognitionEngine(engine) } }
    fun setTranslationEngine(engine: TranslationEngineType) { viewModelScope.launch { settingsDataStore.updateTranslationEngine(engine) } }
    fun setMicGain(gain: Float) { viewModelScope.launch { settingsDataStore.updateMicGain(gain) } }
    fun setHighPass(enabled: Boolean) { viewModelScope.launch { settingsDataStore.updateHighPass(enabled) } }
    fun setOnlineProxyUrl(url: String) { viewModelScope.launch { settingsDataStore.updateOnlineProxyUrl(url) } }
    fun setSaveHistory(enabled: Boolean) { viewModelScope.launch { settingsDataStore.updateSaveHistory(enabled) } }
    fun setMascotGuideSeen(seen: Boolean) { viewModelScope.launch { settingsDataStore.updateMascotGuideSeen(seen) } }

    fun updateStyle(style: SubtitleStyle) {
        viewModelScope.launch {
            settingsDataStore.updateSubtitleStyle(style)
            overlayController.updateStyle(style)
        }
    }

    fun savePreset(name: String, style: SubtitleStyle) {
        if (name.isBlank()) return
        viewModelScope.launch {
            sessionRepository.savePreset(name.trim(), gson.toJson(style))
        }
    }

    fun applyPreset(preset: SubtitlePresetEntity) {
        runCatching {
            gson.fromJson(preset.styleJson, SubtitleStyle::class.java)
        }.getOrNull()?.let { updateStyle(it) }
    }

    fun deletePreset(id: Long) { viewModelScope.launch { sessionRepository.deletePreset(id) } }
    fun clearAllHistory() { viewModelScope.launch { sessionRepository.deleteAllSessions() } }
}
