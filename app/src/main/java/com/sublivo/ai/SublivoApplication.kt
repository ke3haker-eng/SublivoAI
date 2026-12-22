package com.sublivo.ai

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.sublivo.ai.data.model.PackInstallStatus
import com.sublivo.ai.data.repository.AssetModelInstaller
import com.sublivo.ai.data.repository.LanguagePackRepository
import com.sublivo.ai.engine.OfflineTranslationEngine
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class SublivoApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var offlineTranslationEngine: OfflineTranslationEngine

    @Inject
    lateinit var languagePackRepository: LanguagePackRepository

    @Inject
    lateinit var assetModelInstaller: AssetModelInstaller

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Auto-fetch English & Arabic ML Kit offline translation packs on startup
        appScope.launch {
            runCatching { assetModelInstaller.installBundledModelsIfPresent() }
            listOf("en" to "mlkit_en", "ar" to "mlkit_ar").forEach { (lang, packId) ->
                runCatching {
                    if (offlineTranslationEngine.isModelDownloaded(lang)) {
                        languagePackRepository.updatePackState(
                            packId, PackInstallStatus.INSTALLED, 100,
                            localPath = "mlkit://$lang", version = "17.0.3", error = null
                        )
                    } else {
                        languagePackRepository.updatePackState(packId, PackInstallStatus.DOWNLOADING, 15)
                        val res = offlineTranslationEngine.downloadModel(lang, requireWifi = false)
                        if (res.isSuccess) {
                            languagePackRepository.updatePackState(
                                packId, PackInstallStatus.INSTALLED, 100,
                                localPath = "mlkit://$lang", version = "17.0.3", error = null
                            )
                        } else {
                            languagePackRepository.updatePackState(
                                packId, PackInstallStatus.FAILED, 0,
                                error = res.exceptionOrNull()?.localizedMessage ?: "تعذر تنزيل حزمة ($lang) تلقائياً."
                            )
                        }
                    }
                }
            }
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
