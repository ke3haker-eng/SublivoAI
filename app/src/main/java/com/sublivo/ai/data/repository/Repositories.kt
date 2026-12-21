package com.sublivo.ai.data.repository

import com.sublivo.ai.data.local.LanguagePackDao
import com.sublivo.ai.data.local.LanguagePackEntity
import com.sublivo.ai.data.local.SubtitleCueDao
import com.sublivo.ai.data.local.SubtitleCueEntity
import com.sublivo.ai.data.local.SubtitlePresetDao
import com.sublivo.ai.data.local.SubtitlePresetEntity
import com.sublivo.ai.data.local.SubtitleSessionDao
import com.sublivo.ai.data.local.SubtitleSessionEntity
import com.sublivo.ai.data.model.LanguagePack
import com.sublivo.ai.data.model.PackInstallStatus
import com.sublivo.ai.data.model.SubtitleCue
import com.sublivo.ai.data.model.TranslationStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionRepository @Inject constructor(
    private val sessionDao: SubtitleSessionDao,
    private val cueDao: SubtitleCueDao,
    private val presetDao: SubtitlePresetDao
) {
    fun observeSessions(): Flow<List<SubtitleSessionEntity>> = sessionDao.observeAll()
    fun observePresets(): Flow<List<SubtitlePresetEntity>> = presetDao.observeAll()

    suspend fun createSession(
        title: String,
        videoName: String?,
        sourceLang: String,
        targetLang: String,
        captureMode: String,
        processingMode: String
    ): Long {
        return sessionDao.insert(
            SubtitleSessionEntity(
                title = title,
                videoName = videoName,
                sourceLang = sourceLang,
                targetLang = targetLang,
                captureMode = captureMode,
                processingMode = processingMode,
                createdAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun appendCue(sessionId: Long, cue: SubtitleCue): Long {
        val id = cueDao.insert(
            SubtitleCueEntity(
                sessionId = sessionId,
                startMs = cue.startMs,
                endMs = cue.endMs,
                originalText = cue.originalText,
                translatedText = cue.translatedText,
                sourceLang = cue.sourceLang,
                targetLang = cue.targetLang,
                confidence = cue.confidence,
                translationStatus = cue.translationStatus.name
            )
        )
        sessionDao.getById(sessionId)?.let { s ->
            sessionDao.update(
                s.copy(
                    cueCount = s.cueCount + 1,
                    durationMs = maxOf(s.durationMs, cue.endMs)
                )
            )
        }
        return id
    }

    suspend fun getCuesForSession(sessionId: Long): List<SubtitleCue> =
        cueDao.getBySession(sessionId).map {
            SubtitleCue(
                id = it.id,
                startMs = it.startMs,
                endMs = it.endMs,
                originalText = it.originalText,
                translatedText = it.translatedText,
                sourceLang = it.sourceLang,
                targetLang = it.targetLang,
                isPartial = false,
                confidence = it.confidence,
                translationStatus = runCatching { TranslationStatus.valueOf(it.translationStatus) }.getOrDefault(TranslationStatus.OFFLINE_USED)
            )
        }

    suspend fun searchTranscripts(query: String): List<SubtitleCueEntity> = cueDao.search(query)
    suspend fun deleteSession(sessionId: Long) = sessionDao.deleteById(sessionId)
    suspend fun deleteAllSessions() = sessionDao.deleteAll()
    suspend fun savePreset(name: String, styleJson: String): Long =
        presetDao.upsert(SubtitlePresetEntity(name = name, styleJson = styleJson))
    suspend fun deletePreset(id: Long) = presetDao.deleteById(id)
}

@Singleton
class LanguagePackRepository @Inject constructor(
    private val packDao: LanguagePackDao
) {
    fun observePacks(): Flow<List<LanguagePack>> = packDao.observeAll().map { entities ->
        val map = entities.associateBy { it.id }
        LanguagePackCatalog.defaultPacks.map { base ->
            val saved = map[base.id]
            if (saved != null) {
                base.copy(
                    status = runCatching { PackInstallStatus.valueOf(saved.status) }.getOrDefault(PackInstallStatus.NOT_INSTALLED),
                    progressPercent = saved.progressPercent,
                    errorMessage = saved.lastError
                )
            } else {
                base
            }
        }
    }

    suspend fun updatePackState(
        packId: String,
        status: PackInstallStatus,
        progress: Int,
        localPath: String? = null,
        version: String? = null,
        error: String? = null
    ) {
        packDao.upsert(
            LanguagePackEntity(
                id = packId,
                status = status.name,
                progressPercent = progress,
                localPath = localPath,
                installedVersion = version,
                lastError = error
            )
        )
    }

    suspend fun removePackRecord(packId: String) = packDao.deleteById(packId)
    suspend fun getPackEntity(packId: String): LanguagePackEntity? = packDao.getById(packId)
}
