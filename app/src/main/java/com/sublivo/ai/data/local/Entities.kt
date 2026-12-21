package com.sublivo.ai.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "subtitle_sessions")
data class SubtitleSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val videoName: String?,
    val sourceLang: String,
    val targetLang: String,
    val captureMode: String,
    val processingMode: String,
    val createdAtMs: Long,
    val durationMs: Long = 0L,
    val cueCount: Int = 0
)

@Entity(
    tableName = "subtitle_cues",
    foreignKeys = [
        ForeignKey(
            entity = SubtitleSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class SubtitleCueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val startMs: Long,
    val endMs: Long,
    val originalText: String,
    val translatedText: String,
    val sourceLang: String,
    val targetLang: String,
    val confidence: Float,
    val translationStatus: String
)

@Entity(tableName = "subtitle_presets")
data class SubtitlePresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val styleJson: String,
    val isDefault: Boolean = false
)

@Entity(tableName = "language_packs")
data class LanguagePackEntity(
    @PrimaryKey val id: String,
    val status: String,
    val progressPercent: Int,
    val localPath: String?,
    val installedVersion: String?,
    val lastError: String?
)

@Entity(tableName = "translation_cache")
data class TranslationCacheEntity(
    @PrimaryKey val cacheKey: String,
    val sourceText: String,
    val translatedText: String,
    val sourceLang: String,
    val targetLang: String,
    val engineUsed: String,
    val updatedAtMs: Long
)


@Entity(tableName = "vocabulary_entries")
data class VocabularyEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceWord: String,
    val translatedWord: String,
    val sourceLang: String,
    val targetLang: String,
    val createdAtMs: Long
)

@Entity(tableName = "glossary_entries")
data class GlossaryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceTerm: String,
    val preferredTranslation: String
)
