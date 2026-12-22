package com.sublivo.ai.data.repository

import android.content.Context
import com.sublivo.ai.data.model.PackInstallStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies bundled offline models (Sherpa-ONNX streaming English + Silero VAD) from APK assets
 * into app internal storage once, then marks them INSTALLED in Room DB so they work offline
 * immediately without waiting for in-app downloads.
 */
@Singleton
class AssetModelInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    private val languagePackRepository: LanguagePackRepository
) {
    suspend fun installBundledModelsIfPresent() = withContext(Dispatchers.IO) {
        val assetManager = context.assets
        val modelsRoot = File(context.filesDir, "models").apply { mkdirs() }

        // 1. Silero VAD (1.8 MB)
        runCatching {
            val vadDest = File(modelsRoot, "silero_vad/silero_vad.onnx")
            val assetList = assetManager.list("models")?.toSet().orEmpty()
            if ("silero_vad.onnx" in assetList) {
                if (!vadDest.exists() || vadDest.length() < 1024L) {
                    vadDest.parentFile?.mkdirs()
                    assetManager.open("models/silero_vad.onnx").use { input ->
                        FileOutputStream(vadDest).use { output -> input.copyTo(output) }
                    }
                }
                languagePackRepository.updatePackState(
                    "silero_vad",
                    PackInstallStatus.INSTALLED,
                    100,
                    localPath = vadDest.absolutePath,
                    version = "v4",
                    error = null
                )
            }
        }

        // 2. Sherpa-ONNX Streaming English (Zipformer)
        runCatching {
            val sherpaAssetRoot = "models/sherpa_en_streaming"
            val children = assetManager.list(sherpaAssetRoot)
            if (!children.isNullOrEmpty()) {
                val destDir = File(modelsRoot, "sherpa_en_streaming").apply { mkdirs() }
                val alreadyReady = destDir.walkTopDown().any { it.isFile && it.name == "tokens.txt" }
                if (!alreadyReady) {
                    copyAssetFolder(sherpaAssetRoot, destDir)
                }
                if (destDir.walkTopDown().any { it.isFile && it.name.endsWith(".onnx") }) {
                    languagePackRepository.updatePackState(
                        "sherpa_en_streaming",
                        PackInstallStatus.INSTALLED,
                        100,
                        localPath = destDir.absolutePath,
                        version = "2023-06-26",
                        error = null
                    )
                }
            }
        }
    }

    private fun copyAssetFolder(assetPath: String, destDir: File) {
        val assetManager = context.assets
        val entries = assetManager.list(assetPath) ?: return
        if (entries.isEmpty()) {
            // Leaf file
            destDir.parentFile?.mkdirs()
            assetManager.open(assetPath).use { input ->
                FileOutputStream(destDir).use { output -> input.copyTo(output) }
            }
            return
        }
        destDir.mkdirs()
        for (name in entries) {
            val subAsset = "$assetPath/$name"
            val subDest = File(destDir, name)
            val subEntries = assetManager.list(subAsset)
            if (subEntries.isNullOrEmpty()) {
                subDest.parentFile?.mkdirs()
                assetManager.open(subAsset).use { input ->
                    FileOutputStream(subDest).use { output -> input.copyTo(output) }
                }
            } else {
                copyAssetFolder(subAsset, subDest)
            }
        }
    }
}
