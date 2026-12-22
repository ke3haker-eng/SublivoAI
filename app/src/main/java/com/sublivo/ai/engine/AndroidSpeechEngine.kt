package com.sublivo.ai.engine

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * Real-time Speech-to-Text engine powered by Android's built-in SpeechRecognizer.
 * Streams live partial and final transcripts with zero extra APK bloat and automatic
 * continuous listening restart.
 */
class AndroidSpeechEngine(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String, String) -> Unit,
    private val onErrorMessage: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isRunning = false
    private var currentLang = "en"
    private var consecutiveErrors = 0

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(languageCode: String) {
        currentLang = if (languageCode == "auto" || languageCode.isBlank()) "en" else languageCode
        isRunning = true
        consecutiveErrors = 0
        mainHandler.post {
            if (!isAvailable()) {
                onErrorMessage("محرك التعرف الصوتي المدمج في Android غير متاح على هذا الجهاز — جرّب Sherpa-ONNX.")
                isRunning = false
                return@post
            }
            createAndStartRecognizer()
        }
    }

    fun stop() {
        isRunning = false
        mainHandler.post {
            mainHandler.removeCallbacksAndMessages(null)
            runCatching { recognizer?.stopListening() }
            runCatching { recognizer?.cancel() }
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }

    private fun toLocaleTag(code: String): String = when (code.lowercase(Locale.ROOT)) {
        "ar" -> "ar-EG"
        "en" -> "en-US"
        "fr" -> "fr-FR"
        "de" -> "de-DE"
        "tr" -> "tr-TR"
        "es" -> "es-ES"
        "ru" -> "ru-RU"
        "zh" -> "zh-CN"
        "ja" -> "ja-JP"
        else -> code
    }

    private fun createAndStartRecognizer() {
        if (!isRunning) return
        runCatching {
            recognizer?.destroy()
            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    consecutiveErrors = 0
                }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit

                override fun onPartialResults(partialResults: Bundle?) {
                    val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = list?.firstOrNull()?.trim().orEmpty()
                    if (text.isNotBlank()) {
                        onPartial(text)
                    }
                }

                override fun onResults(results: Bundle?) {
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = list?.firstOrNull()?.trim().orEmpty()
                    if (text.isNotBlank()) {
                        onFinal(text, currentLang)
                    }
                    scheduleRestart(180L)
                }

                override fun onError(error: Int) {
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            scheduleRestart(220L)
                        }
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                            scheduleRestart(600L)
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            onErrorMessage("يرجى منح صلاحية الميكروفون لتشغيل التعرف الصوتي المباشر.")
                            isRunning = false
                        }
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                            consecutiveErrors++
                            onErrorMessage("محرك Android يحتاج اتصال إنترنت (أو نزّل حزمة الكلام محلياً في إعدادات الهاتف).")
                            if (consecutiveErrors < 5) scheduleRestart(1500L)
                        }
                        SpeechRecognizer.ERROR_AUDIO -> {
                            onErrorMessage("تعذر قراءة الصوت من الميكروفون — أغلق أي تطبيق آخر يستخدمه.")
                            scheduleRestart(1200L)
                        }
                        else -> {
                            consecutiveErrors++
                            if (consecutiveErrors < 6) scheduleRestart(800L)
                        }
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, toLocaleTag(currentLang))
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, toLocaleTag(currentLang))
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
            }
            sr.startListening(intent)
        }.onFailure { t ->
            onErrorMessage(t.localizedMessage ?: "تعذر بدء محرك Android للتعرف الصوتي.")
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!isRunning) return
        mainHandler.postDelayed({
            if (isRunning) {
                createAndStartRecognizer()
            }
        }, delayMs)
    }
}
