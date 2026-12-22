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
 * Sherpa-ONNX streaming recognizer adapter wired to com.k2fsa.sherpa.onnx.OnlineRecognizer
 * via reflection so the app compiles cleanly with or without the AAR present, and runs
 * full offline streaming Zipformer inference whenever the AAR + model files are bundled.
 */
class SherpaOnnxEngine : SpeechRecognitionEngine {
    override val engineType: RecognitionEngineType = RecognitionEngineType.SHERPA_ONNX
    private var modelLoaded = false
    private var activeLang = "en"
    private var modelDir: File? = null
    private var runtimeAvailable = false
    private var initError: String? = null
    val lastErrorMessage: String?
        get() = initError

    private var recognizer: Any? = null
    private var stream: Any? = null
    private var lastPartialText = ""
    private var segmentStartMs = 0L

    override val isModelLoaded: Boolean
        get() = modelLoaded

    init {
        runtimeAvailable = runCatching {
            Class.forName("com.k2fsa.sherpa.onnx.OnlineRecognizer")
            true
        }.getOrDefault(false)
    }

    private fun setFieldOrSetter(target: Any, name: String, value: Any) {
        val cls = target.javaClass
        runCatching {
            val setter = cls.methods.firstOrNull {
                it.name == "set${name.replaceFirstChar { c -> c.uppercaseChar() }}" && it.parameterCount == 1
            }
            if (setter != null) {
                setter.invoke(target, value)
                return
            }
            val field = cls.getDeclaredField(name).apply { isAccessible = true }
            field.set(target, value)
        }
    }

    private fun instantiateConfig(cls: Class<*>): Any {
        return runCatching { cls.getDeclaredConstructor().newInstance() }.getOrElse {
            val ctor = cls.declaredConstructors.first()
            ctor.isAccessible = true
            val args = ctor.parameterTypes.map { t ->
                when (t) {
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Float::class.javaPrimitiveType -> 0f
                    Double::class.javaPrimitiveType -> 0.0
                    Boolean::class.javaPrimitiveType -> false
                    String::class.java -> ""
                    else -> if (t.name.startsWith("com.k2fsa.sherpa.onnx.")) instantiateConfig(t) else null
                }
            }.toTypedArray()
            ctor.newInstance(*args)
        }
    }

    override suspend fun loadModel(modelDirectory: File, languageCode: String): Boolean {
        release()
        activeLang = languageCode
        modelDir = modelDirectory
        initError = null

        val files = if (modelDirectory.exists()) {
            modelDirectory.walkTopDown().filter { it.isFile }.toList()
        } else emptyList()

        fun pickOnnx(keyword: String): File? =
            files.firstOrNull { it.name.contains(keyword) && it.name.endsWith(".int8.onnx") }
                ?: files.firstOrNull { it.name.contains(keyword) && it.name.endsWith(".onnx") }

        val encoder = pickOnnx("encoder")
        val decoder = pickOnnx("decoder")
        val joiner = pickOnnx("joiner")
        val tokens = files.firstOrNull { it.name == "tokens.txt" }

        if (!runtimeAvailable) {
            initError = "مكتبة Sherpa-ONNX (sherpa-onnx.aar) غير مدمجة في هذه النسخة."
            modelLoaded = false
            return false
        }
        if (encoder == null || decoder == null || joiner == null || tokens == null) {
            initError = "ملفات نموذج Zipformer (encoder/decoder/joiner/tokens.txt) غير مكتملة في المجلد."
            modelLoaded = false
            return false
        }

        return runCatching {
            val featCls = Class.forName("com.k2fsa.sherpa.onnx.FeatureConfig")
            val feat = instantiateConfig(featCls).also {
                setFieldOrSetter(it, "sampleRate", 16000)
                setFieldOrSetter(it, "featureDim", 80)
            }

            val transCls = Class.forName("com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig")
            val trans = instantiateConfig(transCls).also {
                setFieldOrSetter(it, "encoder", encoder.absolutePath)
                setFieldOrSetter(it, "decoder", decoder.absolutePath)
                setFieldOrSetter(it, "joiner", joiner.absolutePath)
            }

            val modelCls = Class.forName("com.k2fsa.sherpa.onnx.OnlineModelConfig")
            val modelCfg = instantiateConfig(modelCls).also {
                setFieldOrSetter(it, "transducer", trans)
                setFieldOrSetter(it, "tokens", tokens.absolutePath)
                val cores = Runtime.getRuntime().availableProcessors()
                val optimalThreads = when {
                    cores >= 8 -> 4
                    cores >= 6 -> 3
                    else -> 2
                }
                setFieldOrSetter(it, "numThreads", optimalThreads)
                setFieldOrSetter(it, "provider", "cpu")
            }

            val recCfgCls = Class.forName("com.k2fsa.sherpa.onnx.OnlineRecognizerConfig")
            val recCfg = instantiateConfig(recCfgCls).also {
                setFieldOrSetter(it, "featConfig", feat)
                setFieldOrSetter(it, "modelConfig", modelCfg)
                setFieldOrSetter(it, "enableEndpoint", true)
                setFieldOrSetter(it, "decodingMethod", "greedy_search")
                setFieldOrSetter(it, "rule1MinTrailingSilence", 1.6f)
                setFieldOrSetter(it, "rule2MinTrailingSilence", 0.75f)
                setFieldOrSetter(it, "rule3MinUtteranceLength", 14.0f)
            }

            val recCls = Class.forName("com.k2fsa.sherpa.onnx.OnlineRecognizer")
            val rec = runCatching {
                val c = recCls.constructors.firstOrNull { it.parameterCount == 2 }
                    ?: error("no 2-arg ctor")
                c.newInstance(null, recCfg)
            }.getOrElse {
                val c = recCls.constructors.first { it.parameterCount == 1 }
                c.newInstance(recCfg)
            }

            val createStream0 = recCls.methods.firstOrNull {
                it.name == "createStream" && it.parameterCount == 0
            }
            val createStream1 = recCls.methods.firstOrNull {
                it.name == "createStream" && it.parameterCount == 1 && it.parameterTypes[0] == String::class.java
            }
            val createdStream = when {
                createStream0 != null -> createStream0.invoke(rec)
                createStream1 != null -> createStream1.invoke(rec, "")
                else -> error("لم يُعثر على دالة createStream في Sherpa-ONNX")
            }
            recognizer = rec
            stream = createdStream
            lastPartialText = ""
            segmentStartMs = 0L
            modelLoaded = true
            true
        }.getOrElse { err ->
            initError = "تعذر تشغيل Sherpa-ONNX: ${err.localizedMessage ?: err.javaClass.simpleName}"
            modelLoaded = false
            false
        }
    }

    override suspend fun acceptAudioFrame(
        samples: FloatArray,
        timestampMs: Long,
        isSpeechLikely: Boolean
    ): RecognitionResult? {
        if (!modelLoaded || recognizer == null || stream == null) {
            return RecognitionResult.ModelRequired(
                engine = engineType,
                languageCode = activeLang,
                messageAr = initError ?: if (modelDir?.exists() == true && !runtimeAvailable) {
                    "تم العثور على النموذج لكن مكتبة Sherpa-ONNX الأصلية غير مدمجة بعد في هذه النسخة."
                } else {
                    "يرجى تنزيل نموذج التعرف على الكلام للغة ($activeLang) من تبويب حزم اللغات."
                }
            )
        }
        val rec = recognizer!!
        val st = stream!!
        return runCatching {
            val acceptMethod = st.javaClass.methods.firstOrNull {
                it.name == "acceptWaveform" && it.parameterCount == 2
            } ?: return@runCatching null
            acceptMethod.invoke(st, samples, 16000)

            val isReadyMethod = rec.javaClass.getMethod("isReady", st.javaClass)
            val decodeMethod = rec.javaClass.getMethod("decode", st.javaClass)
            while (isReadyMethod.invoke(rec, st) as Boolean) {
                decodeMethod.invoke(rec, st)
            }

            val resultObj = rec.javaClass.getMethod("getResult", st.javaClass).invoke(rec, st)
            val text = (resultObj.javaClass.getMethod("getText").invoke(resultObj) as? String)?.trim().orEmpty()
            val isEndpoint = rec.javaClass.getMethod("isEndpoint", st.javaClass).invoke(rec, st) as Boolean

            if (text.isNotBlank() && segmentStartMs == 0L) segmentStartMs = timestampMs

            if (isEndpoint && text.isNotBlank()) {
                val start = if (segmentStartMs > 0L) segmentStartMs else timestampMs
                lastPartialText = ""
                segmentStartMs = 0L
                rec.javaClass.getMethod("reset", st.javaClass).invoke(rec, st)
                RecognitionResult.Final(text, start, timestampMs, activeLang, 0.9f)
            } else if (text.isNotBlank() && text != lastPartialText) {
                lastPartialText = text
                RecognitionResult.Partial(text, timestampMs, 0.8f)
            } else {
                null
            }
        }.getOrElse { t ->
            RecognitionResult.Error("خطأ في Sherpa-ONNX: ${t.localizedMessage ?: t.javaClass.simpleName}")
        }
    }

    override suspend fun flush(timestampMs: Long): RecognitionResult? = null

    override fun release() {
        runCatching { stream?.javaClass?.getMethod("release")?.invoke(stream) }
        runCatching { recognizer?.javaClass?.getMethod("release")?.invoke(recognizer) }
        stream = null
        recognizer = null
        lastPartialText = ""
        segmentStartMs = 0L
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
