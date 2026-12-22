package com.sublivo.ai.engine

import android.app.ActivityManager
import android.content.Context
import com.sublivo.ai.data.model.DeviceCapabilityProfile
import com.sublivo.ai.data.model.ProcessingMode
import com.sublivo.ai.data.model.RecognitionEngineType
import com.sublivo.ai.utils.DownloadVerifier
import java.io.File

sealed class RecognitionResult {
    data class Partial(val text: String, val timestampMs: Long, val confidence: Float) : RecognitionResult()
    data class Final(val text: String, val startMs: Long, val endMs: Long, val detectedLang: String, val confidence: Float) : RecognitionResult()
    data class ModelRequired(val engine: RecognitionEngineType, val languageCode: String, val messageAr: String) : RecognitionResult()
    data class Error(val message: String) : RecognitionResult()
}

interface SpeechRecognitionEngine {
    val engineType: RecognitionEngineType
    val isModelLoaded: Boolean
    suspend fun loadModel(modelDirectory: File, languageCode: String): Boolean
    suspend fun acceptAudioFrame(samples: FloatArray, timestampMs: Long, isSpeechLikely: Boolean): RecognitionResult?
    suspend fun flush(timestampMs: Long): RecognitionResult?
    fun release()
}

/**
 * Simple energy + hysteresis Voice Activity Detector working alongside C++ DSP metrics.
 */
class VoiceActivityDetector(
    private val minSpeechFrames: Int = 2,
    private val maxSilenceFrames: Int = 8
) {
    private var speechCount = 0
    private var silenceCount = 0
    private var inSpeech = false

    fun update(isSpeechLikely: Boolean): Boolean {
        if (isSpeechLikely) {
            speechCount++
            silenceCount = 0
            if (speechCount >= minSpeechFrames) {
                inSpeech = true
            }
        } else {
            silenceCount++
            speechCount = 0
            if (silenceCount >= maxSilenceFrames) {
                inSpeech = false
            }
        }
        return inSpeech
    }

    fun reset() {
        speechCount = 0
        silenceCount = 0
        inSpeech = false
    }
}

object DeviceTierSelector {
    fun inspect(context: Context): DeviceCapabilityProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val cores = Runtime.getRuntime().availableProcessors()
        val freeStorageMb = DownloadVerifier.availableStorageMb(context.filesDir)

        val recommendedMode = when {
            totalRamMb >= 7500 && cores >= 8 -> ProcessingMode.HIGH_ACCURACY
            totalRamMb >= 4000 -> ProcessingMode.BALANCED
            else -> ProcessingMode.FAST
        }
        return DeviceCapabilityProfile(
            totalRamMb = totalRamMb,
            cpuCores = cores,
            freeStorageMb = freeStorageMb,
            recommendedMode = recommendedMode,
            recommendedEngine = RecognitionEngineType.SHERPA_ONNX
        )
    }
}

/**
 * Modular Sherpa-ONNX streaming recognizer adapter.
 * Checks honestly for both installed model files and runtime availability; never fabricates transcripts.
 */
class SherpaOnnxEngine : SpeechRecognitionEngine {
    override val engineType: RecognitionEngineType = RecognitionEngineType.SHERPA_ONNX
    private var modelLoaded = false
    private var activeLang = "en"
    private var modelDir: File? = null
    private var runtimeAvailable = false

    override val isModelLoaded: Boolean
        get() = modelLoaded

    init {
        runtimeAvailable = runCatching {
            Class.forName("com.k2fsa.sherpa.onnx.OnlineRecognizer")
            true
        }.getOrDefault(false)
    }

    override suspend fun loadModel(modelDirectory: File, languageCode: String): Boolean {
        activeLang = languageCode
        modelDir = modelDirectory
        val hasFiles = modelDirectory.exists() && modelDirectory.walkTopDown().any {
            it.isFile && (it.name.endsWith(".onnx") || it.name.endsWith(".bin") || it.name.endsWith(".tar.bz2"))
        }
        modelLoaded = hasFiles && runtimeAvailable
        return modelLoaded
    }

    override suspend fun acceptAudioFrame(
        samples: FloatArray,
        timestampMs: Long,
        isSpeechLikely: Boolean
    ): RecognitionResult? {
        if (!modelLoaded) {
            return RecognitionResult.ModelRequired(
                engine = engineType,
                languageCode = activeLang,
                messageAr = if (modelDir?.exists() == true && !runtimeAvailable) {
                    "تم العثور على النموذج لكن مكتبة Sherpa-ONNX الأصلية غير مدمجة بعد في هذه النسخة."
                } else {
                    "يرجى تنزيل نموذج التعرف على الكلام للغة ($activeLang) من تبويب حزم اللغات."
                }
            )
        }
        return null
    }

    override suspend fun flush(timestampMs: Long): RecognitionResult? = null

    override fun release() {
        modelLoaded = false
    }
}

class WhisperEngine : SpeechRecognitionEngine {
    override val engineType: RecognitionEngineType = RecognitionEngineType.WHISPER_CPP
    private var loaded = false
    private var activeLang = "en"
    override val isModelLoaded: Boolean get() = loaded

    override suspend fun loadModel(modelDirectory: File, languageCode: String): Boolean {
        activeLang = languageCode
        loaded = false
        return false
    }

    override suspend fun acceptAudioFrame(samples: FloatArray, timestampMs: Long, isSpeechLikely: Boolean): RecognitionResult =
        RecognitionResult.ModelRequired(
            engine = engineType,
            languageCode = activeLang,
            messageAr = "محرك Whisper.cpp اختياري ويتطلب دمج مكتبة libwhisper.so ونموذج GGML."
        )

    override suspend fun flush(timestampMs: Long): RecognitionResult? = null
    override fun release() { loaded = false }
}

class VoskEngine : SpeechRecognitionEngine {
    override val engineType: RecognitionEngineType = RecognitionEngineType.VOSK
    private var loaded = false
    private var activeLang = "en"
    override val isModelLoaded: Boolean get() = loaded

    override suspend fun loadModel(modelDirectory: File, languageCode: String): Boolean {
        activeLang = languageCode
        loaded = false
        return false
    }

    override suspend fun acceptAudioFrame(samples: FloatArray, timestampMs: Long, isSpeechLikely: Boolean): RecognitionResult =
        RecognitionResult.ModelRequired(
            engine = engineType,
            languageCode = activeLang,
            messageAr = "محرك Vosk اختياري ويتطلب إضافة نموذج خفيف وحزمة libvosk."
        )

    override suspend fun flush(timestampMs: Long): RecognitionResult? = null
    override fun release() { loaded = false }
}
