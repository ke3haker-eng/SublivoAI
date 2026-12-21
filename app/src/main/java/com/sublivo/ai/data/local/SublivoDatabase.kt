package com.sublivo.ai.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SubtitleSessionEntity::class,
        SubtitleCueEntity::class,
        SubtitlePresetEntity::class,
        LanguagePackEntity::class,
        TranslationCacheEntity::class,
        VocabularyEntryEntity::class,
        GlossaryEntryEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class SublivoDatabase : RoomDatabase() {
    abstract fun sessionDao(): SubtitleSessionDao
    abstract fun cueDao(): SubtitleCueDao
    abstract fun presetDao(): SubtitlePresetDao
    abstract fun packDao(): LanguagePackDao
    abstract fun translationCacheDao(): TranslationCacheDao
    abstract fun vocabularyDao(): VocabularyDao
    abstract fun glossaryDao(): GlossaryDao
}
