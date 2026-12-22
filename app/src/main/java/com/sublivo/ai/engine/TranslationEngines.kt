package com.sublivo.ai.engine

import android.util.LruCache
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.sublivo.ai.data.local.GlossaryDao
import com.sublivo.ai.data.local.TranslationCacheDao
import com.sublivo.ai.data.local.TranslationCacheEntity
import com.sublivo.ai.data.model.TranslationEngineType
import com.sublivo.ai.data.model.TranslationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class TranslationOutput(
    val text: String,
    val status: TranslationStatus,
    val engineUsed: String,
    val error: String? = null
)

interface TranslationEngine {
    suspend fun translate(text: String, sourceLang: String, targetLang: String): TranslationOutput
}

@Singleton
class LanguageDetectionEngine @Inject constructor() {
    private val identifier by lazy { LanguageIdentification.getClient() }

    suspend fun detectLanguage(text: String, fallback: String = "en"): String {
        if (text.isBlank()) return fallback
        return runCatching {
            val code = identifier.identifyLanguage(text).await()
            if (code == "und") fallback else code
        }.getOrDefault(fallback)
    }
}

/**
 * Real on-device offline translation powered by Google ML Kit Translation.
 */
@Singleton
class OfflineTranslationEngine @Inject constructor() : TranslationEngine {

    private val modelManager = RemoteModelManager.getInstance()
    private val translators = mutableMapOf<String, Translator>()

    private fun toMlKitCode(code: String): String? = when (code.lowercase()) {
        "ar" -> TranslateLanguage.ARABIC
        "en" -> TranslateLanguage.ENGLISH
        "fr" -> TranslateLanguage.FRENCH
        "de" -> TranslateLanguage.GERMAN
        "tr" -> TranslateLanguage.TURKISH
        "es" -> TranslateLanguage.SPANISH
        "ru" -> TranslateLanguage.RUSSIAN
        "zh" -> TranslateLanguage.CHINESE
        "ja" -> TranslateLanguage.JAPANESE
        "it" -> TranslateLanguage.ITALIAN
        "ko" -> TranslateLanguage.KOREAN
        else -> null
    }

    suspend fun isModelDownloaded(langCode: String): Boolean {
        val mlCode = toMlKitCode(langCode) ?: return false
        return runCatching {
            val model = TranslateRemoteModel.Builder(mlCode).build()
            modelManager.isModelDownloaded(model).await()
        }.getOrDefault(false)
    }

    suspend fun downloadModel(langCode: String, requireWifi: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        val mlCode = toMlKitCode(langCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported ML Kit language: $langCode"))
        runCatching {
            val model = TranslateRemoteModel.Builder(mlCode).build()
            val conditions = DownloadConditions.Builder().apply {
                if (requireWifi) requireWifi()
            }.build()
            modelManager.download(model, conditions).await()
            Unit
        }
    }

    suspend fun deleteModel(langCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        val mlCode = toMlKitCode(langCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported language: $langCode"))
        runCatching {
            val model = TranslateRemoteModel.Builder(mlCode).build()
            modelManager.deleteDownloadedModel(model).await()
            Unit
        }
    }

    override suspend fun translate(text: String, sourceLang: String, targetLang: String): TranslationOutput {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return TranslationOutput("", TranslationStatus.SKIPPED_SAME_LANGUAGE, "MLKit")
        if (sourceLang.equals(targetLang, ignoreCase = true)) {
            return TranslationOutput(cleaned, TranslationStatus.SKIPPED_SAME_LANGUAGE, "None")
        }

        val src = toMlKitCode(sourceLang)
        val tgt = toMlKitCode(targetLang)
        if (src == null || tgt == null) {
            return TranslationOutput(cleaned, TranslationStatus.MODEL_UNAVAILABLE, "MLKit", "اللغة غير مدعومة في الترجمة المحلية.")
        }

        if (!isModelDownloaded(sourceLang) || !isModelDownloaded(targetLang)) {
            return TranslationOutput(
                cleaned,
                TranslationStatus.MODEL_UNAVAILABLE,
                "MLKit",
                "نموذج الترجمة المحلي ($sourceLang → $targetLang) غير منزّل بعد."
            )
        }

        val key = "$src->$tgt"
        val translator = synchronized(translators) {
            translators.getOrPut(key) {
                Translation.getClient(
                    TranslatorOptions.Builder()
                        .setSourceLanguage(src)
                        .setTargetLanguage(tgt)
                        .build()
                )
            }
        }

        return runCatching {
            val result = translator.translate(cleaned).await()
            TranslationOutput(result, TranslationStatus.OFFLINE_USED, "MLKit")
        }.getOrElse { err ->
            TranslationOutput(cleaned, TranslationStatus.FAILED, "MLKit", err.localizedMessage)
        }
    }

    fun closeAll() {
        synchronized(translators) {
            translators.values.forEach { runCatching { it.close() } }
            translators.clear()
        }
    }
}

/**
 * Modular online translation client expecting a user-configured HTTPS backend proxy.
 * Never embeds private API keys inside the APK.
 */
@Singleton
class OnlineTranslationEngine @Inject constructor(
    private val httpClient: OkHttpClient
) {
    suspend fun translateViaProxy(
        proxyUrl: String,
        provider: TranslationEngineType,
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslationOutput = withContext(Dispatchers.IO) {
        if (proxyUrl.isBlank() || !proxyUrl.startsWith("https://")) {
            return@withContext TranslationOutput(
                text,
                TranslationStatus.FAILED,
                provider.name,
                "لم يتم ضبط رابط HTTPS Proxy آمن في الإعدادات."
            )
        }
        val payload = JSONObject().apply {
            put("provider", provider.name)
            put("text", text)
            put("sourceLang", sourceLang)
            put("targetLang", targetLang)
        }.toString()

        val request = Request.Builder()
            .url(proxyUrl)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@runCatching TranslationOutput(
                        text,
                        TranslationStatus.FAILED,
                        provider.name,
                        "HTTP ${resp.code}"
                    )
                }
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val translated = json.optString("translatedText", "").ifBlank { json.optString("translation", "") }
                if (translated.isBlank()) {
                    TranslationOutput(text, TranslationStatus.FAILED, provider.name, "Empty response")
                } else {
                    TranslationOutput(translated, TranslationStatus.ONLINE_USED, provider.name)
                }
            }
        }.getOrElse { err ->
            TranslationOutput(text, TranslationStatus.FAILED, provider.name, err.localizedMessage)
        }
    }
}

/**
 * Coordinates caching, deduplication, online/offline selection, and honest fallback reporting.
 */
@Singleton
class TranslationCoordinator @Inject constructor(
    private val offlineEngine: OfflineTranslationEngine,
    private val onlineEngine: OnlineTranslationEngine,
    private val cacheDao: TranslationCacheDao,
    private val glossaryDao: GlossaryDao
) {
    private val memoryCache = LruCache<String, TranslationOutput>(300)

    suspend fun translate(
        text: String,
        sourceLang: String,
        targetLang: String,
        preferredEngine: TranslationEngineType,
        proxyUrl: String
    ): TranslationOutput {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return TranslationOutput("", TranslationStatus.SKIPPED_SAME_LANGUAGE, "None")
        if (sourceLang.equals(targetLang, ignoreCase = true)) {
            return TranslationOutput(cleaned, TranslationStatus.SKIPPED_SAME_LANGUAGE, "None")
        }

        val glossaryEntries = runCatching { glossaryDao.getAll() }.getOrDefault(emptyList())
        val directGlossary = glossaryEntries.firstOrNull { it.sourceTerm.equals(cleaned, ignoreCase = true) }
        if (directGlossary != null) {
            return TranslationOutput(directGlossary.preferredTranslation, TranslationStatus.OFFLINE_USED, "Glossary")
        }
        // Sort longest glossary terms first so multi-word phrases replace before single words
        val sortedGlossary = glossaryEntries
            .filter { it.sourceTerm.isNotBlank() && it.preferredTranslation.isNotBlank() }
            .sortedByDescending { it.sourceTerm.length }

        // Check if any glossary term appears as a whole word inside the sentence
        val activeTerms = sortedGlossary.filter { entry ->
            val regex = Regex("(?i)(?<![\\p{L}\\p{N}])${Regex.escape(entry.sourceTerm)}(?![\\p{L}\\p{N}])")
            regex.containsMatchIn(cleaned)
        }

        val key = "$sourceLang|$targetLang|${cleaned.lowercase()}"
        if (activeTerms.isEmpty()) {
            memoryCache.get(key)?.let { return it }
            cacheDao.get(key)?.let { cached ->
                val out = TranslationOutput(cached.translatedText, TranslationStatus.OFFLINE_USED, "Cache(${cached.engineUsed})")
                memoryCache.put(key, out)
                return out
            }
        }

        // Pre-protect glossary terms inside longer sentences using clean numeric markers
        var textToTranslate = cleaned
        val placeholderMap = LinkedHashMap<String, String>()
        activeTerms.forEachIndexed { idx, entry ->
            val token = "[[$idx]]"
            val regex = Regex("(?i)(?<![\\p{L}\\p{N}])${Regex.escape(entry.sourceTerm)}(?![\\p{L}\\p{N}])")
            if (regex.containsMatchIn(textToTranslate)) {
                textToTranslate = regex.replace(textToTranslate, token)
                placeholderMap[token] = entry.preferredTranslation
            }
        }

        val result = when (preferredEngine) {
            TranslationEngineType.ML_KIT_OFFLINE -> {
                offlineEngine.translate(textToTranslate, sourceLang, targetLang)
            }
            TranslationEngineType.ONLINE_PROXY,
            TranslationEngineType.ONLINE_DEEPL,
            TranslationEngineType.ONLINE_GOOGLE_CLOUD -> {
                val online = onlineEngine.translateViaProxy(proxyUrl, preferredEngine, textToTranslate, sourceLang, targetLang)
                if (online.status == TranslationStatus.ONLINE_USED) {
                    online
                } else {
                    val fallback = offlineEngine.translate(textToTranslate, sourceLang, targetLang)
                    if (fallback.status == TranslationStatus.OFFLINE_USED) {
                        fallback.copy(status = TranslationStatus.FAILED_OFFLINE_FALLBACK, error = online.error)
                    } else {
                        online
                    }
                }
            }
            TranslationEngineType.AUTO -> {
                if (proxyUrl.startsWith("https://")) {
                    val online = onlineEngine.translateViaProxy(proxyUrl, TranslationEngineType.ONLINE_PROXY, textToTranslate, sourceLang, targetLang)
                    if (online.status == TranslationStatus.ONLINE_USED) online
                    else offlineEngine.translate(textToTranslate, sourceLang, targetLang)
                } else {
                    offlineEngine.translate(textToTranslate, sourceLang, targetLang)
                }
            }
        }

        // Restore protected glossary preferred translations inside the final sentence
        var finalText = result.text
        if (placeholderMap.isNotEmpty()) {
            placeholderMap.forEach { (token, preferred) ->
                finalText = finalText.replace(token, preferred)
                // Handle minor spacing ML Kit sometimes adds around brackets
                val numOnly = token.removeSurrounding("[[", "]]")
                finalText = finalText.replace(Regex("\\[\\s*\\[\\s*$numOnly\\s*\\]\\s*\\]"), preferred)
            }
        }
        val finalResult = if (finalText != result.text) {
            result.copy(text = finalText, engineUsed = "${result.engineUsed}+Glossary")
        } else {
            result
        }

        if (activeTerms.isEmpty() && (
                finalResult.status == TranslationStatus.OFFLINE_USED ||
                finalResult.status == TranslationStatus.ONLINE_USED ||
                finalResult.status == TranslationStatus.FAILED_OFFLINE_FALLBACK
            )
        ) {
            memoryCache.put(key, finalResult)
            runCatching {
                cacheDao.upsert(
                    TranslationCacheEntity(
                        cacheKey = key,
                        sourceText = cleaned,
                        translatedText = result.text,
                        sourceLang = sourceLang,
                        targetLang = targetLang,
                        engineUsed = result.engineUsed,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
            }
        }
        return finalResult
    }
}
