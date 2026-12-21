package com.sublivo.ai.di

import android.content.Context
import androidx.room.Room
import com.google.gson.Gson
import com.sublivo.ai.data.local.LanguagePackDao
import com.sublivo.ai.data.local.SublivoDatabase
import com.sublivo.ai.data.local.SubtitleCueDao
import com.sublivo.ai.data.local.SubtitlePresetDao
import com.sublivo.ai.data.local.SubtitleSessionDao
import com.sublivo.ai.data.local.GlossaryDao
import com.sublivo.ai.data.local.TranslationCacheDao
import com.sublivo.ai.data.local.VocabularyDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideGson(): Gson = Gson()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): SublivoDatabase =
        Room.databaseBuilder(context, SublivoDatabase::class.java, "sublivo_ai.db")
            .fallbackToDestructiveMigration()
            .build()

    @Provides fun provideSessionDao(db: SublivoDatabase): SubtitleSessionDao = db.sessionDao()
    @Provides fun provideCueDao(db: SublivoDatabase): SubtitleCueDao = db.cueDao()
    @Provides fun providePresetDao(db: SublivoDatabase): SubtitlePresetDao = db.presetDao()
    @Provides fun providePackDao(db: SublivoDatabase): LanguagePackDao = db.packDao()
    @Provides fun provideTranslationCacheDao(db: SublivoDatabase): TranslationCacheDao = db.translationCacheDao()
    @Provides fun provideVocabularyDao(db: SublivoDatabase): VocabularyDao = db.vocabularyDao()
    @Provides fun provideGlossaryDao(db: SublivoDatabase): GlossaryDao = db.glossaryDao()
}
