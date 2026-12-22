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
 * High-speed continuous Speech-to-Text engine powered by Android's built-in SpeechRecognizer.
 * Reuses a single SpeechRecognizer instance across utterances (no slow destroy/recreate lag)
 * so the microphone stays responsive and captures sentences cleanly without missing words.
 */
class AndroidSpeechEngine(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String, String) -> Unit,
    private val onErrorMessage: (String) -> Unit,
    private val onAudioLevel: ((Float) -> Unit)? = null
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listenIntent: Intent? = null
    private var isRunning = false
    private var currentLang = "en"
    private var arabicDialectTag = "ar-SA"
    private var preferOfflineSpeech = false
    private var consecutiveErrors = 0
    private var lastPartialFallback = ""

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(languageCode: String, arDialect: String = "ar-SA", preferOffline: Boolean = false) {
        arabicDialectTag = arDialect.ifBlank { "ar-SA" }
        preferOfflineSpeech = preferOffline
        currentLang = if (languageCode == "auto" || languageCode.isBlank()) "en" else languageCode
        isRunning = true
        consecutiveErrors = 0
        lastPartialFallback = ""
        listenIntent = buildIntent(currentLang)
        mainHandler.post {
            if (!isAvailable()) {
                onErrorMessage("محرك التعرف الصوتي المدمج في Android غير متاح على هذا الجهاز — جرّب Sherpa-ONNX.")
                isRunning = false
                return@post
            }
            ensureRecognizerAndListen(recreate = recognizer == null)
        }
    }

    fun updateLanguage(languageCode: String, arDialect: String = arabicDialectTag, preferOffline: Boolean = preferOfflineSpeech) {
        val normalized = if (languageCode == "auto" || languageCode.isBlank()) "en" else languageCode
        val safeDialect = arDialect.ifBlank { "ar-SA" }
        if (normalized == currentLang && safeDialect == arabicDialectTag && preferOffline == preferOfflineSpeech) return
        currentLang = normalized
        arabicDialectTag = safeDialect
        preferOfflineSpeech = preferOffline
        listenIntent = buildIntent(currentLang)
        if (isRunning) {
            mainHandler.post {
                runCatching { recognizer?.cancel() }
                ensureRecognizerAndListen(recreate = false)
            }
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
            listenIntent = null
            lastPartialFallback = ""
        }
    }

    private fun toLocaleTag(code: String): String = when (code.lowercase(Locale.ROOT)) {
        "ar" -> arabicDialectTag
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

    private fun buildIntent(langCode: String): Intent {
        val localeTag = toLocaleTag(langCode)
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOfflineSpeech)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 850L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 650L)
        }
    }

    private fun ensureRecognizerAndListen(recreate: Boolean) {
        if (!isRunning) return
        runCatching {
            if (recreate || recognizer == null) {
                runCatching { recognizer?.destroy() }
                val sr = SpeechRecognizer.createSpeechRecognizer(context)
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        consecutiveErrors = 0
                    }

                    override fun onBeginningOfSpeech() = Unit

                    override fun onRmsChanged(rmsdB: Float) {
                        // Convert Android RMS (-2..10 dB) into rough UI dBFS meter (-60..-12)
                        val mapped = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) * 48f - 60f
                        onAudioLevel?.invoke(mapped)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit

                    override fun onPartialResults(partialResults: Bundle?) {
                        val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = list?.firstOrNull()?.trim().orEmpty()
                        if (text.isNotBlank()) {
                            lastPartialFallback = text
                            onPartial(text)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = list?.firstOrNull()?.trim().orEmpty().ifBlank { lastPartialFallback }
                        lastPartialFallback = ""
                        if (text.isNotBlank()) {
                            onFinal(text, currentLang)
                        }
                        // Fast seamless restart reusing the warm recognizer instance
                        scheduleRestart(delayMs = 45L, recreate = false)
                    }

                    override fun onError(error: Int) {
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                                if (lastPartialFallback.isNotBlank()) {
                                    val saved = lastPartialFallback
                                    lastPartialFallback = ""
                                    onFinal(saved, currentLang)
                                }
                                scheduleRestart(delayMs = 90L, recreate = false)
                            }
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                                scheduleRestart(delayMs = 350L, recreate = true)
                            }
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                                onErrorMessage("يرجى منح صلاحية الميكروفون لتشغيل التعرف الصوتي المباشر.")
                                isRunning = false
                            }
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                                consecutiveErrors++
                                onErrorMessage("محرك Android يحتاج اتصال إنترنت (أو نزّل حزمة الكلام محلياً في إعدادات الهاتف).")
                                if (consecutiveErrors < 6) scheduleRestart(delayMs = 1200L, recreate = false)
                            }
                            SpeechRecognizer.ERROR_AUDIO -> {
                                onErrorMessage("تعذر قراءة الصوت من الميكروفون — أغلق أي تطبيق آخر يستخدمه.")
                                scheduleRestart(delayMs = 900L, recreate = true)
                            }
                            else -> {
                                consecutiveErrors++
                                if (consecutiveErrors < 6) scheduleRestart(delayMs = 450L, recreate = true)
                            }
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                recognizer = sr
            }
            val intent = listenIntent ?: buildIntent(currentLang).also { listenIntent = it }
            recognizer?.startListening(intent)
        }.onFailure { t ->
            onErrorMessage(t.localizedMessage ?: "تعذر بدء محرك Android للتعرف الصوتي.")
            scheduleRestart(delayMs = 500L, recreate = true)
        }
    }

    private fun scheduleRestart(delayMs: Long, recreate: Boolean) {
        if (!isRunning) return
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (isRunning) {
                ensureRecognizerAndListen(recreate = recreate)
            }
        }, delayMs)
    }
}
