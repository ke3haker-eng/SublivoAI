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

    private var partialSegmentOffset = 0
    private var sentenceTurnCounter = 0L

    /**
     * Extracts only the active sentence from a long continuous recognizer stream so
     * finished sentences close cleanly and the next sentence starts fresh immediately.
     */
    private fun extractActiveSentence(rawPartial: String): String {
        val clean = rawPartial.trim()
        if (clean.length < partialSegmentOffset) {
            partialSegmentOffset = 0
        }
        var active = clean.substring(partialSegmentOffset.coerceAtMost(clean.length)).trim()
        // If recognizer inserted sentence-ending punctuation followed by new speech, advance cleanly
        val punctIdx = active.lastIndexOfAny(charArrayOf('.', '?', '!', '؟'))
        if (punctIdx in 4 until (active.length - 4)) {
            val nextPart = active.substring(punctIdx + 1).trim()
            if (nextPart.isNotEmpty()) {
                partialSegmentOffset = clean.length - nextPart.length
                sentenceTurnCounter++
                active = nextPart
            }
        }
        // Keep fast continuous speech crisp: start a new sentence after ~14 words at a word boundary
        val words = active.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size > 14) {
            val keep = words.takeLast(8).joinToString(" ")
            val idx = clean.lastIndexOf(keep)
            if (idx >= 0) {
                partialSegmentOffset = idx
                sentenceTurnCounter++
                active = keep
            }
        }
        return active.ifBlank { clean }
    }

    private fun startAndroidSpeechRecognizer(prefs: com.sublivo.ai.data.local.UserPreferences) {
        partialSegmentOffset = 0
        audioSessionManager.updateMetrics(-48f, false)
        val engine = AndroidSpeechEngine(
            context = applicationContext,
            onPartial = { partialText ->
                audioSessionManager.updateMetrics(-24f, true)
                _engineNotice.value = null
                overlayController.updateNotice(null)
                val activeText = extractActiveSentence(partialText)
                val now = System.currentTimeMillis()
                // Fast ~135ms live partial throttle for moment-by-moment Arabic subtitles
                if (now - lastPartialTranslateMs >= 135L) {
                    lastPartialTranslateMs = now
                    partialTranslateJob?.cancel()
                    val turnId = sentenceTurnCounter
                    partialTranslateJob = lifecycleScope.launch {
                        val latestPrefs = settingsDataStore.preferencesFlow.first()
                        val src = if (latestPrefs.sourceLang == "auto") "en" else latestPrefs.sourceLang
                        val translated = runCatching {
                            translationCoordinator.translate(
                                text = activeText,
                                sourceLang = src,
                                targetLang = latestPrefs.targetLang,
                                preferredEngine = latestPrefs.translationEngine,
                                proxyUrl = latestPrefs.onlineProxyUrl
                            )
                        }.getOrNull()
                        val cue = SubtitleCue(
                            id = turnId,
                            startMs = now,
                            endMs = now + 1800L,
                            originalText = activeText,
                            translatedText = translated?.text?.ifBlank { activeText } ?: activeText,
                            sourceLang = src,
                            targetLang = latestPrefs.targetLang,
                            isPartial = true,
                            confidence = 0.86f,
                            translationStatus = translated?.status ?: TranslationStatus.OFFLINE_USED
                        )
                        overlayController.updateCue(cue)
                    }
                }
            },
            onFinal = { finalText, detectedLang ->
                partialTranslateJob?.cancel()
                val tailText = if (partialSegmentOffset > 0 && partialSegmentOffset < finalText.length) {
                    finalText.substring(partialSegmentOffset).trim().ifBlank { finalText }
                } else finalText
                partialSegmentOffset = 0
                val completedTurnId = ++sentenceTurnCounter
                audioSessionManager.updateMetrics(-20f, true)
                lifecycleScope.launch {
                    val latestPrefs = settingsDataStore.preferencesFlow.first()
                    val translated = translationCoordinator.translate(
                        text = tailText,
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
                        originalText = tailText,
                        translatedText = translated.text,
                        sourceLang = detectedLang,
                        targetLang = latestPrefs.targetLang,
                        isPartial = false,
                        confidence = 0.92f,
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
            }
        )
        androidSpeechEngine = engine
        engine.start(prefs.sourceLang)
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
