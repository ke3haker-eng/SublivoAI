package com.sublivo.ai.service

import android.app.Activity
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.sublivo.ai.audio.AudioCaptureManager
import com.sublivo.ai.audio.AudioSessionManager
import com.sublivo.ai.audio.NativeAudioProcessor
import com.sublivo.ai.data.local.SettingsDataStore
import com.sublivo.ai.data.model.CaptureMode
import com.sublivo.ai.data.model.RecognitionEngineType
import com.sublivo.ai.data.model.SessionRunState
import com.sublivo.ai.data.model.SubtitleCue
import com.sublivo.ai.data.model.TranslationStatus
import com.sublivo.ai.engine.AndroidSpeechEngine
import com.sublivo.ai.engine.RecognitionResult
import com.sublivo.ai.engine.SherpaOnnxEngine
import com.sublivo.ai.engine.TranslationCoordinator
import com.sublivo.ai.engine.VoiceActivityDetector
import com.sublivo.ai.overlay.OverlayController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class SubtitleForegroundService : LifecycleService() {

    @Inject lateinit var audioCaptureManager: AudioCaptureManager
    @Inject lateinit var audioSessionManager: AudioSessionManager
    @Inject lateinit var notificationManager: SublivoNotificationManager
    @Inject lateinit var overlayController: OverlayController
    @Inject lateinit var settingsDataStore: SettingsDataStore
    @Inject lateinit var translationCoordinator: TranslationCoordinator

    private var captureJob: Job? = null
    private var mediaProjection: MediaProjection? = null
    private val dsp = NativeAudioProcessor(16_000)
    private val vad = VoiceActivityDetector()
    private val asrEngine = SherpaOnnxEngine()
    private var androidSpeechEngine: AndroidSpeechEngine? = null
    private var partialTranslateJob: Job? = null
    private var lastPartialTranslateMs = 0L

    companion object {
        const val ACTION_START_PLAYBACK = "com.sublivo.ai.START_PLAYBACK"
        const val ACTION_START_MIC = "com.sublivo.ai.START_MIC"
        const val ACTION_PAUSE = "com.sublivo.ai.PAUSE"
        const val ACTION_RESUME = "com.sublivo.ai.RESUME"
        const val ACTION_STOP = "com.sublivo.ai.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA_INTENT = "data_intent"

        private val _runState = MutableStateFlow(SessionRunState.IDLE)
        val runState: StateFlow<SessionRunState> = _runState.asStateFlow()

        private val _liveCues = MutableStateFlow<List<SubtitleCue>>(emptyList())
        val liveCues: StateFlow<List<SubtitleCue>> = _liveCues.asStateFlow()

        private val _engineNotice = MutableStateFlow<String?>(null)
        val engineNotice: StateFlow<String?> = _engineNotice.asStateFlow()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START_MIC -> {
                startForegroundCompat(CaptureMode.MICROPHONE_FALLBACK)
                startMicOrAndroidSpeech()
            }
            ACTION_START_PLAYBACK -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val dataIntent = intent.getParcelableExtra<Intent>(EXTRA_DATA_INTENT)
                if (resultCode == Activity.RESULT_OK && dataIntent != null) {
                    startForegroundCompat(CaptureMode.PLAYBACK_CAPTURE)
                    val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    mediaProjection = mpm.getMediaProjection(resultCode, dataIntent)
                    mediaProjection?.let { startPlaybackCapture(it) }
                } else {
                    _runState.value = SessionRunState.ERROR
                    _engineNotice.value = "لم يتم منح صلاحية التقاط صوت التطبيقات."
                    stopSelf()
                }
            }
            ACTION_PAUSE -> {
                captureJob?.cancel()
                androidSpeechEngine?.stop()
                _runState.value = SessionRunState.PAUSED
            }
            ACTION_RESUME -> {
                val mode = audioSessionManager.activeMode.value
                val mp = mediaProjection
                if (mode == CaptureMode.PLAYBACK_CAPTURE && mp != null) startPlaybackCapture(mp)
                else startMicOrAndroidSpeech()
            }
            ACTION_STOP -> stopAll()
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(mode: CaptureMode) {
        val notif = notificationManager.buildLiveNotification(mode, paused = false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (mode == CaptureMode.PLAYBACK_CAPTURE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(SublivoNotificationManager.ID_LIVE, notif, type)
        } else {
            startForeground(SublivoNotificationManager.ID_LIVE, notif)
        }
    }

    private fun startPlaybackCapture(projection: MediaProjection) {
        captureJob?.cancel()
        androidSpeechEngine?.stop()
        _engineNotice.value = null
        overlayController.updateNotice(null)
        _runState.value = SessionRunState.LISTENING
        captureJob = lifecycleScope.launch {
            runPipeline(audioCaptureManager.captureFromPlayback(projection), isPlayback = true)
        }
    }

    private fun startMicOrAndroidSpeech() {
        captureJob?.cancel()
        androidSpeechEngine?.stop()
        _engineNotice.value = null
        overlayController.updateNotice(null)
        _runState.value = SessionRunState.LISTENING
        captureJob = lifecycleScope.launch {
            val prefs = settingsDataStore.preferencesFlow.first()
            if (prefs.recognitionEngine == RecognitionEngineType.ANDROID_SPEECH) {
                startAndroidSpeechRecognizer(prefs)
            } else {
                runPipeline(audioCaptureManager.captureFromMicrophone(), isPlayback = false)
            }
        }
    }

    private var sentenceTurnCounter = 0L
    @Volatile private var cachedPrefs: com.sublivo.ai.data.local.UserPreferences? = null
    private var prefsObserverJob: Job? = null

    private fun cleanStutteredWords(text: String): String {
        val parts = text.trim().split(Regex("\\s+"))
        if (parts.size < 2) return text.trim()
        val out = ArrayList<String>(parts.size)
        for (p in parts) {
            if (out.isEmpty() || !out.last().equals(p, ignoreCase = true)) {
                out.add(p)
            }
        }
        return out.joinToString(" ")
    }

    private fun startAndroidSpeechRecognizer(prefs: com.sublivo.ai.data.local.UserPreferences) {
        cachedPrefs = prefs
        prefsObserverJob?.cancel()
        prefsObserverJob = lifecycleScope.launch {
            settingsDataStore.preferencesFlow.collect { updated ->
                val prev = cachedPrefs
                cachedPrefs = updated
                if (prev != null && (prev.sourceLang != updated.sourceLang || prev.arabicDialectTag != updated.arabicDialectTag || prev.preferOfflineSpeech != updated.preferOfflineSpeech)) {
                    androidSpeechEngine?.updateLanguage(updated.sourceLang, updated.arabicDialectTag, updated.preferOfflineSpeech)
                }
            }
        }
        audioSessionManager.updateMetrics(-48f, false)
        val engine = AndroidSpeechEngine(
            context = applicationContext,
            onPartial = { partialText ->
                _engineNotice.value = null
                overlayController.updateNotice(null)
                val now = System.currentTimeMillis()
                // Never cancel an in-flight ML Kit translation every 135ms; wait until ready (~220ms min)
                val jobActive = partialTranslateJob?.isActive == true
                if (!jobActive && now - lastPartialTranslateMs >= 220L) {
                    lastPartialTranslateMs = now
                    val turnId = sentenceTurnCounter
                    partialTranslateJob = lifecycleScope.launch {
                        val latestPrefs = cachedPrefs ?: settingsDataStore.preferencesFlow.first()
                        val src = if (latestPrefs.sourceLang == "auto") "en" else latestPrefs.sourceLang
                        // Pass FULL sentence context to ML Kit so Arabic accuracy stays crisp & complete
                        val cleanedInput = if (latestPrefs.cleanDuplicateWords) cleanStutteredWords(partialText) else partialText
                        val translated = runCatching {
                            translationCoordinator.translate(
                                text = cleanedInput,
                                sourceLang = src,
                                targetLang = latestPrefs.targetLang,
                                preferredEngine = latestPrefs.translationEngine,
                                proxyUrl = latestPrefs.onlineProxyUrl
                            )
                        }.getOrNull()
                        val cue = SubtitleCue(
                            id = turnId,
                            startMs = now,
                            endMs = now + 2000L,
                            originalText = partialText,
                            translatedText = translated?.text?.ifBlank { partialText } ?: partialText,
                            sourceLang = src,
                            targetLang = latestPrefs.targetLang,
                            isPartial = true,
                            confidence = 0.90f,
                            translationStatus = translated?.status ?: TranslationStatus.OFFLINE_USED
                        )
                        overlayController.updateCue(cue)
                    }
                }
            },
            onFinal = { finalText, detectedLang ->
                partialTranslateJob?.cancel()
                val completedTurnId = ++sentenceTurnCounter
                audioSessionManager.updateMetrics(-20f, true)
                lifecycleScope.launch {
                    val latestPrefs = cachedPrefs ?: settingsDataStore.preferencesFlow.first()
                    val cleanedFinal = if (latestPrefs.cleanDuplicateWords) cleanStutteredWords(finalText) else finalText
                    val translated = translationCoordinator.translate(
                        text = cleanedFinal,
                        sourceLang = if (latestPrefs.sourceLang == "auto") detectedLang else latestPrefs.sourceLang,
                        targetLang = latestPrefs.targetLang,
                        preferredEngine = latestPrefs.translationEngine,
                        proxyUrl = latestPrefs.onlineProxyUrl
                    )
                    val now = System.currentTimeMillis()
                    val cue = SubtitleCue(
                        id = completedTurnId,
                        startMs = now + latestPrefs.syncDelayMs,
                        endMs = now + 3500L + latestPrefs.syncDelayMs,
                        originalText = finalText,
                        translatedText = translated.text,
                        sourceLang = detectedLang,
                        targetLang = latestPrefs.targetLang,
                        isPartial = false,
                        confidence = 0.95f,
                        translationStatus = translated.status
                    )
                    _liveCues.value = (_liveCues.value + cue).takeLast(120)
                    _engineNotice.value = null
                    overlayController.updateNotice(null)
                    overlayController.updateCue(cue)
                }
            },
            onErrorMessage = { msg ->
                _engineNotice.value = msg
                overlayController.updateNotice(msg)
            },
            onAudioLevel = { dbfs ->
                audioSessionManager.updateMetrics(dbfs, dbfs > -46f)
            }
        )
        androidSpeechEngine = engine
        engine.start(prefs.sourceLang, prefs.arabicDialectTag, prefs.preferOfflineSpeech)
    }

    private fun resolveSherpaModelDir(sourceLang: String): File {
        val candidates = listOf(
            if (sourceLang == "ar") File(filesDir, "models/sherpa_whisper_tiny_multi")
            else File(filesDir, "models/sherpa_en_streaming"),
            File(filesDir, "models/sherpa_en_streaming"),
            File(filesDir, "models/sherpa_whisper_tiny_multi"),
            File(filesDir, "models/sherpa/$sourceLang")
        )
        return candidates.firstOrNull { dir ->
            dir.exists() && dir.walkTopDown().any {
                it.isFile && (it.name.endsWith(".onnx") || it.name.endsWith(".bin") || it.name.endsWith(".tar.bz2"))
            }
        } ?: File(filesDir, "models/sherpa/$sourceLang")
    }

    private suspend fun runPipeline(
        stream: kotlinx.coroutines.flow.Flow<com.sublivo.ai.audio.AudioChunk>,
        isPlayback: Boolean
    ) {
        val prefs = settingsDataStore.preferencesFlow.first()
        dsp.configure(prefs.micGain, prefs.noiseGateThreshold, prefs.highPassEnabled)
        vad.reset()

        val modelDir = resolveSherpaModelDir(prefs.sourceLang)
        asrEngine.loadModel(modelDir, prefs.sourceLang)
        var silentFrames = 0

        try {
            stream.collect { chunk ->
                val processed = dsp.processFrame(chunk.pcm16)
                val speech = vad.update(processed.isSpeechLikely)
                audioSessionManager.updateMetrics(processed.dbfs, speech)

                if (isPlayback) {
                    if (processed.dbfs <= -95f) silentFrames++ else silentFrames = 0
                    if (silentFrames > 40) {
                        val msg = "يبدو أن التطبيق الحالي (مثل يوتيوب) يمنع التقاط صوته الداخلي (-96 dBFS). جرّب التبديل إلى الميكروفون (بديل) مع محرك Android مباشر."
                        _engineNotice.value = msg
                        overlayController.updateNotice(msg)
                        return@collect
                    }
                }

                when (val result = asrEngine.acceptAudioFrame(processed.normalizedSamples, chunk.timestampMs, speech)) {
                    is RecognitionResult.ModelRequired -> {
                        _engineNotice.value = result.messageAr
                        overlayController.updateNotice(result.messageAr)
                    }
                    is RecognitionResult.Partial -> {
                        val cue = SubtitleCue(
                            startMs = result.timestampMs,
                            endMs = result.timestampMs + 1200L,
                            originalText = result.text,
                            translatedText = result.text,
                            sourceLang = prefs.sourceLang,
                            targetLang = prefs.targetLang,
                            isPartial = true,
                            confidence = result.confidence,
                            translationStatus = TranslationStatus.OFFLINE_USED
                        )
                        overlayController.updateCue(cue)
                    }
                    is RecognitionResult.Final -> {
                        val translated = translationCoordinator.translate(
                            text = result.text,
                            sourceLang = result.detectedLang,
                            targetLang = prefs.targetLang,
                            preferredEngine = prefs.translationEngine,
                            proxyUrl = prefs.onlineProxyUrl
                        )
                        val cue = SubtitleCue(
                            startMs = result.startMs + prefs.syncDelayMs,
                            endMs = result.endMs + prefs.syncDelayMs,
                            originalText = result.text,
                            translatedText = translated.text,
                            sourceLang = result.detectedLang,
                            targetLang = prefs.targetLang,
                            isPartial = false,
                            confidence = result.confidence,
                            translationStatus = translated.status
                        )
                        _liveCues.value = (_liveCues.value + cue).takeLast(120)
                        overlayController.updateCue(cue)
                        overlayController.updateNotice(null)
                    }
                    is RecognitionResult.Error -> _engineNotice.value = result.message
                    null -> Unit
                }
            }
        } catch (t: Throwable) {
            _runState.value = SessionRunState.ERROR
            _engineNotice.value = t.localizedMessage ?: "توقّف التقاط الصوت."
        }
    }

    private fun stopAll() {
        partialTranslateJob?.cancel()
        captureJob?.cancel()
        androidSpeechEngine?.stop()
        androidSpeechEngine = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        asrEngine.release()
        _runState.value = SessionRunState.IDLE
        overlayController.updateNotice(null)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        partialTranslateJob?.cancel()
        captureJob?.cancel()
        androidSpeechEngine?.stop()
        androidSpeechEngine = null
        runCatching { mediaProjection?.stop() }
        asrEngine.release()
        super.onDestroy()
    }
}
