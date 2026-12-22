package com.sublivo.ai.viewmodel

import android.content.Context
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Job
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
import com.sublivo.ai.data.model.MascotSettings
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
import com.sublivo.ai.utils.SubtitleImporter
import com.sublivo.ai.engine.VoiceActivityDetector
import com.sublivo.ai.engine.SherpaOnnxEngine
import com.sublivo.ai.engine.RecognitionResult
import com.sublivo.ai.data.model.TranslationStatus
import com.sublivo.ai.data.model.SubtitleDisplayMode
import com.sublivo.ai.audio.NativeAudioProcessor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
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

    private val _selectedSessionCues = MutableStateFlow<List<SubtitleCue>>(emptyList())
    val selectedSessionCues: StateFlow<List<SubtitleCue>> = _selectedSessionCues.asStateFlow()

    fun loadSessionCues(sessionId: Long) {
        viewModelScope.launch {
            _selectedSessionCues.value = sessionRepository.getCuesForSession(sessionId)
        }
    }

    fun clearSelectedSessionCues() {
        _selectedSessionCues.value = emptyList()
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            sessionRepository.deleteSession(sessionId)
            _selectedSessionCues.value = emptyList()
        }
    }

    fun exportSession(sessionId: Long, format: ExportFormat, onReady: (File) -> Unit) {
        viewModelScope.launch {
            val cues = sessionRepository.getCuesForSession(sessionId)
            val content = SubtitleExporter.export(cues, format, SubtitleDisplayMode.BILINGUAL)
            val file = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                File(dir, "sublivo_session_${sessionId}.${format.extension}").apply {
                    writeText(content, Charsets.UTF_8)
                }
            }
            onReady(file)
        }
    }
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

data class WordCardState(
    val word: String,
    val translation: String = "جاري الترجمة...",
    val sourceLang: String = "en",
    val targetLang: String = "ar",
    val saved: Boolean = false
)

@HiltViewModel
class VideoPlayerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioCaptureManager: AudioCaptureManager,
    private val sessionRepository: SessionRepository,
    private val settingsDataStore: SettingsDataStore,
    private val translationCoordinator: TranslationCoordinator,
    private val vocabularyDao: VocabularyDao
) : ViewModel() {

    private val _selectedVideoUri = MutableStateFlow<Uri?>(null)
    val selectedVideoUri: StateFlow<Uri?> = _selectedVideoUri.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _generatedCues = MutableStateFlow<List<SubtitleCue>>(emptyList())
    val generatedCues: StateFlow<List<SubtitleCue>> = _generatedCues.asStateFlow()

    private val _extractedFrames = MutableStateFlow(0)
    val extractedFrames: StateFlow<Int> = _extractedFrames.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _processProgress = MutableStateFlow(0f)
    val processProgress: StateFlow<Float> = _processProgress.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _syncOffsetMs = MutableStateFlow(0L)
    val syncOffsetMs: StateFlow<Long> = _syncOffsetMs.asStateFlow()

    private val _displayMode = MutableStateFlow(SubtitleDisplayMode.BILINGUAL)
    val displayMode: StateFlow<SubtitleDisplayMode> = _displayMode.asStateFlow()

    fun selectVideo(uri: Uri?) {
        _selectedVideoUri.value = uri
        _extractedFrames.value = 0
        _processProgress.value = 0f
        _statusMessage.value = null
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed.coerceIn(0.5f, 2.0f)
    }

    fun setSyncOffsetMs(offsetMs: Long) {
        _syncOffsetMs.value = offsetMs.coerceIn(-5000L, 5000L)
    }

    fun setDisplayMode(mode: SubtitleDisplayMode) {
        _displayMode.value = mode
    }

    private fun resolveSherpaDir(sourceLang: String): File {
        val candidates = listOf(
            if (sourceLang == "ar") File(context.filesDir, "models/sherpa_whisper_tiny_multi")
            else File(context.filesDir, "models/sherpa_en_streaming"),
            File(context.filesDir, "models/sherpa_en_streaming"),
            File(context.filesDir, "models/sherpa_whisper_tiny_multi"),
            File(context.filesDir, "models/sherpa/$sourceLang")
        )
        return candidates.firstOrNull { dir ->
            dir.exists() && dir.walkTopDown().any {
                it.isFile && (it.name.endsWith(".onnx") || it.name.endsWith(".bin"))
            }
        } ?: File(context.filesDir, "models/sherpa/$sourceLang")
    }

    /**
     * Look-ahead Pre-Translation: extracts audio from the local video, runs offline Sherpa-ONNX
     * + ML Kit translation ahead of playback so every subtitle appears at the exact spoken second.
     */
    private var preTranslateJob: Job? = null

    fun cancelPreTranslation() {
        preTranslateJob?.cancel()
        preTranslateJob = null
        _isProcessing.value = false
        _statusMessage.value = "تم إيقاف الترجمة المسبقة."
    }

    private fun readVideoDurationMs(uri: Uri): Long {
        return runCatching {
            val mmr = MediaMetadataRetriever()
            mmr.setDataSource(context, uri)
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            mmr.release()
            dur
        }.getOrDefault(0L)
    }

    fun preTranslateVideo() {
        val uri = _selectedVideoUri.value ?: return
        if (_isProcessing.value) return
        preTranslateJob = viewModelScope.launch {
            _isProcessing.value = true
            _processProgress.value = 0f
            _extractedFrames.value = 0
            _statusMessage.value = "جاري تحليل صوت الفيديو مسبقاً (المزامنة المسبقة)..."
            val prefs = settingsDataStore.preferencesFlow.first()
            val dsp = NativeAudioProcessor(16_000).apply {
                configure(prefs.micGain, prefs.noiseGateThreshold, prefs.highPassEnabled)
            }
            val vad = VoiceActivityDetector()
            val asr = SherpaOnnxEngine()
            val loaded = withContext(Dispatchers.IO) {
                asr.loadModel(resolveSherpaDir(prefs.sourceLang), prefs.sourceLang)
            }
            if (!loaded) {
                val reason = asr.lastErrorMessage ?: "تأكد من تثبيت نموذج Sherpa-ONNX للغة المختارة."
                _statusMessage.value = "تعذّر بدء الترجمة المسبقة: $reason يمكنك استيراد ملف SRT/VTT وترجمته فوراً أوفلاين."
                _isProcessing.value = false
                return@launch
            }
            val totalDurationMs = withContext(Dispatchers.IO) { readVideoDurationMs(uri) }
            val outCues = mutableListOf<SubtitleCue>()
            runCatching {
                withContext(Dispatchers.Default) {
                    audioCaptureManager.captureFromLocalVideo(context, uri)
                        .flowOn(Dispatchers.IO)
                        .collect { chunk ->
                    _extractedFrames.value += 1
                    if (totalDurationMs > 0L) {
                        _processProgress.value = (chunk.timestampMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 0.99f)
                    }
                    val processed = dsp.processFrame(chunk.pcm16)
                    val speech = vad.update(processed.isSpeechLikely)
                    when (val res = asr.acceptAudioFrame(processed.normalizedSamples, chunk.timestampMs, speech)) {
                        is RecognitionResult.Final -> {
                            val translated = translationCoordinator.translate(
                                text = res.text,
                                sourceLang = if (prefs.sourceLang == "auto") res.detectedLang else prefs.sourceLang,
                                targetLang = prefs.targetLang,
                                preferredEngine = prefs.translationEngine,
                                proxyUrl = prefs.onlineProxyUrl
                            )
                            val cue = SubtitleCue(
                                startMs = res.startMs,
                                endMs = res.endMs.coerceAtLeast(res.startMs + 800L),
                                originalText = res.text,
                                translatedText = translated.text,
                                sourceLang = res.detectedLang,
                                targetLang = prefs.targetLang,
                                isPartial = false,
                                confidence = res.confidence,
                                translationStatus = translated.status
                            )
                            outCues.add(cue)
                            _generatedCues.value = outCues.toList()
                            _statusMessage.value = "جاري الترجمة المسبقة: ${outCues.size} جملة جاهزة..."
                        }
                        else -> Unit
                    }
                }
                }
                _processProgress.value = 1f
                _statusMessage.value = "اكتملت المزامنة المسبقة ✓ (${outCues.size} جملة متزامنة مع توقيت الفيديو بالضبط!)."
            }.onFailure { err ->
                _statusMessage.value = "تعذّرت الترجمة المسبقة: ${err.localizedMessage}"
            }
            withContext(Dispatchers.IO) { asr.release() }
            _isProcessing.value = false
        }
    }

    /**
     * Imports an external .SRT or .VTT subtitle file and translates all cues offline via ML Kit.
     */
    fun importSubtitleFile(uri: Uri) {
        if (_isProcessing.value) return
        viewModelScope.launch {
            _isProcessing.value = true
            _processProgress.value = 0f
            _statusMessage.value = "جاري قراءة ملف الترجمة وترجمته أوفلاين..."
            runCatching {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                } ?: error("تعذر فتح ملف الترجمة.")
                val prefs = settingsDataStore.preferencesFlow.first()
                val src = if (prefs.sourceLang == "auto") "en" else prefs.sourceLang
                val parsed = SubtitleImporter.parse(raw, src, prefs.targetLang)
                if (parsed.isEmpty()) {
                    _statusMessage.value = "لم يتم العثور على جمل صالحة داخل ملف الترجمة."
                    return@runCatching
                }
                val translatedList = mutableListOf<SubtitleCue>()
                parsed.forEachIndexed { idx, cue ->
                    val out = translationCoordinator.translate(
                        text = cue.originalText,
                        sourceLang = src,
                        targetLang = prefs.targetLang,
                        preferredEngine = prefs.translationEngine,
                        proxyUrl = prefs.onlineProxyUrl
                    )
                    translatedList.add(
                        cue.copy(
                            translatedText = out.text,
                            translationStatus = out.status
                        )
                    )
                    _processProgress.value = (idx + 1).toFloat() / parsed.size.toFloat()
                    if ((idx + 1) % 5 == 0 || idx == parsed.lastIndex) {
                        _generatedCues.value = translatedList.toList()
                        _statusMessage.value = "جاري ترجمة الملف: ⁦${idx + 1} / ${parsed.size}⁩"
                    }
                }
                _statusMessage.value = "تم استيراد وترجمة ${translatedList.size} جملة بنجاح ✓"
            }.onFailure { err ->
                _statusMessage.value = "فشل استيراد الملف: ${err.localizedMessage}"
            }
            _isProcessing.value = false
        }
    }

    private val _wordCard = MutableStateFlow<WordCardState?>(null)
    val wordCard: StateFlow<WordCardState?> = _wordCard.asStateFlow()

    fun lookupWord(rawWord: String) {
        val clean = rawWord.trim().trim { !it.isLetterOrDigit() && it != '\'' && it != '-' }
        if (clean.length < 2) return
        _wordCard.value = WordCardState(word = clean)
        viewModelScope.launch {
            val prefs = settingsDataStore.preferencesFlow.first()
            val src = if (prefs.sourceLang == "auto") "en" else prefs.sourceLang
            val out = translationCoordinator.translate(
                text = clean,
                sourceLang = src,
                targetLang = prefs.targetLang,
                preferredEngine = prefs.translationEngine,
                proxyUrl = prefs.onlineProxyUrl
            )
            _wordCard.value = WordCardState(
                word = clean,
                translation = out.text,
                sourceLang = src,
                targetLang = prefs.targetLang,
                saved = false
            )
        }
    }

    fun saveWordCardToVocabulary() {
        val card = _wordCard.value ?: return
        viewModelScope.launch {
            vocabularyDao.insert(
                VocabularyEntryEntity(
                    sourceWord = card.word,
                    translatedWord = card.translation,
                    sourceLang = card.sourceLang,
                    targetLang = card.targetLang,
                    createdAtMs = System.currentTimeMillis()
                )
            )
            _wordCard.value = card.copy(saved = true)
            _statusMessage.value = "تم حفظ الكلمة (${card.word}) في قاموسك ✓"
        }
    }

    fun dismissWordCard() {
        _wordCard.value = null
    }

    fun exportToFile(format: ExportFormat, onReady: (File) -> Unit) {
        viewModelScope.launch {
            val prefs = settingsDataStore.preferencesFlow.first()
            val content = SubtitleExporter.export(_generatedCues.value, format, _displayMode.value)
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
            _statusMessage.value = "تم حفظ الجلسة بنجاح في السجل ✓"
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
    fun setMascotSkin(skin: MascotSkin) {
        viewModelScope.launch {
            settingsDataStore.updateMascotSkin(skin)
            overlayController.updateMascotSkin(skin)
        }
    }
    fun updateMascotSettings(settings: MascotSettings) {
        viewModelScope.launch {
            settingsDataStore.updateMascotSettings(settings)
            overlayController.updateMascotSettings(settings)
        }
    }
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
    fun setArabicDialect(tag: String) { viewModelScope.launch { settingsDataStore.updateArabicDialect(tag) } }
    fun setPreferOfflineSpeech(enabled: Boolean) { viewModelScope.launch { settingsDataStore.updatePreferOfflineSpeech(enabled) } }
    fun setCleanDuplicateWords(enabled: Boolean) { viewModelScope.launch { settingsDataStore.updateCleanDuplicateWords(enabled) } }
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
