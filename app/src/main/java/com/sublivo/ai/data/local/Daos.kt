package com.sublivo.ai.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SubtitleSessionDao {
    @Query("SELECT * FROM subtitle_sessions ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<SubtitleSessionEntity>>

    @Query("SELECT * FROM subtitle_sessions WHERE id = :id")
    suspend fun getById(id: Long): SubtitleSessionEntity?

    @Insert
    suspend fun insert(session: SubtitleSessionEntity): Long

    @Update
    suspend fun update(session: SubtitleSessionEntity)

    @Query("DELETE FROM subtitle_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM subtitle_sessions")
    suspend fun deleteAll()
}

@Dao
interface SubtitleCueDao {
    @Query("SELECT * FROM subtitle_cues WHERE sessionId = :sessionId ORDER BY startMs ASC")
    fun observeBySession(sessionId: Long): Flow<List<SubtitleCueEntity>>

    @Query("SELECT * FROM subtitle_cues WHERE sessionId = :sessionId ORDER BY startMs ASC")
    suspend fun getBySession(sessionId: Long): List<SubtitleCueEntity>

    @Query("SELECT * FROM subtitle_cues WHERE originalText LIKE '%' || :q || '%' OR translatedText LIKE '%' || :q || '%' ORDER BY id DESC LIMIT 100")
    suspend fun search(q: String): List<SubtitleCueEntity>

    @Insert
    suspend fun insert(cue: SubtitleCueEntity): Long

    @Update
    suspend fun update(cue: SubtitleCueEntity)
}

@Dao
interface SubtitlePresetDao {
    @Query("SELECT * FROM subtitle_presets ORDER BY isDefault DESC, id DESC")
    fun observeAll(): Flow<List<SubtitlePresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(preset: SubtitlePresetEntity): Long

    @Query("DELETE FROM subtitle_presets WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface LanguagePackDao {
    @Query("SELECT * FROM language_packs")
    fun observeAll(): Flow<List<LanguagePackEntity>>

    @Query("SELECT * FROM language_packs WHERE id = :id")
    suspend fun getById(id: String): LanguagePackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LanguagePackEntity)

    @Query("DELETE FROM language_packs WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface TranslationCacheDao {
    @Query("SELECT * FROM translation_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): TranslationCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: TranslationCacheEntity)

    @Query("DELETE FROM translation_cache")
    suspend fun clearAll()
}


@Dao
interface VocabularyDao {
    @Query("SELECT * FROM vocabulary_entries ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<VocabularyEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: VocabularyEntryEntity): Long

    @Query("DELETE FROM vocabulary_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM vocabulary_entries")
    suspend fun deleteAll()
}

@Dao
interface GlossaryDao {
    @Query("SELECT * FROM glossary_entries ORDER BY sourceTerm ASC")
    fun observeAll(): Flow<List<GlossaryEntryEntity>>

    @Query("SELECT * FROM glossary_entries")
    suspend fun getAll(): List<GlossaryEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: GlossaryEntryEntity): Long

    @Query("DELETE FROM glossary_entries WHERE id = :id")
    suspend fun deleteById(id: Long)
}
