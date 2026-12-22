package com.sublivo.ai.service

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.sublivo.ai.data.model.PackInstallStatus
import com.sublivo.ai.data.repository.LanguagePackCatalog
import com.sublivo.ai.data.repository.LanguagePackRepository
import com.sublivo.ai.utils.DownloadVerifier
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Resumable HTTP Range downloader with temporary file, storage check, integrity validation,
 * and atomic rename before marking any model pack as INSTALLED.
 */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val packRepository: LanguagePackRepository,
    private val httpClient: OkHttpClient
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        const val KEY_PACK_ID = "pack_id"
    }

    override suspend fun doWork(): Result {
        val packId = inputData.getString(KEY_PACK_ID) ?: return Result.failure()
        val pack = LanguagePackCatalog.defaultPacks.firstOrNull { it.id == packId } ?: return Result.failure()

        val modelsRoot = File(applicationContext.filesDir, "models").apply { mkdirs() }
        if (!DownloadVerifier.hasEnoughSpace(modelsRoot, pack.fileSizeMb)) {
            packRepository.updatePackState(
                packId, PackInstallStatus.FAILED, 0,
                error = "المساحة التخزينية غير كافية لتنزيل هذه الحزمة."
            )
            return Result.failure()
        }

        val targetDir = File(modelsRoot, pack.id).apply { mkdirs() }
        val fileName = pack.downloadUrl.substringAfterLast('/').ifBlank { "${pack.id}.bin" }
        val tempFile = File(targetDir, "$fileName.part")
        val finalFile = File(targetDir, fileName)

        return try {
            val existingBytes = if (tempFile.exists()) tempFile.length() else 0L
            val reqBuilder = Request.Builder().url(pack.downloadUrl)
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) {
                    packRepository.updatePackState(
                        packId, PackInstallStatus.FAILED, 0,
                        error = "فشل التنزيل (HTTP ${resp.code})."
                    )
                    return Result.failure()
                }
                val isResume = resp.code == 206 && existingBytes > 0L
                val body = resp.body ?: return Result.failure()
                val totalBytes = (if (isResume) existingBytes else 0L) + body.contentLength().coerceAtLeast(0L)
                var downloaded = if (isResume) existingBytes else 0L
                var lastPct = -1

                FileOutputStream(tempFile, isResume).use { fos ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        var read = input.read(buf)
                        while (read >= 0) {
                            if (isStopped) {
                                packRepository.updatePackState(packId, PackInstallStatus.PAUSED, lastPct.coerceAtLeast(0))
                                return Result.retry()
                            }
                            fos.write(buf, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 99)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    packRepository.updatePackState(packId, PackInstallStatus.DOWNLOADING, pct)
                                }
                            }
                            read = input.read(buf)
                        }
                    }
                }
            }

            packRepository.updatePackState(packId, PackInstallStatus.VERIFYING, 99)
            val minBytes = ((pack.fileSizeMb * 1024 * 1024) * 0.25).toLong().coerceAtLeast(1024L)
            if (!DownloadVerifier.verifyFile(tempFile, minBytes, pack.sha256Checksum.ifBlank { null })) {
                tempFile.delete()
                packRepository.updatePackState(
                    packId, PackInstallStatus.FAILED, 0,
                    error = "فشل التحقق من سلامة الملف المنزّل."
                )
                return Result.failure()
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            val installPath = if (finalFile.name.endsWith(".tar.bz2")) {
                packRepository.updatePackState(packId, PackInstallStatus.VERIFYING, 99, error = "جاري فك ضغط الحزمة وتجهيزها...")
                val extracted = runCatching { extractTarBz2(finalFile, targetDir) }
                if (extracted.isFailure) {
                    packRepository.updatePackState(
                        packId,
                        PackInstallStatus.FAILED,
                        0,
                        error = "فشل فك ضغط الحزمة: ${extracted.exceptionOrNull()?.localizedMessage ?: "خطأ غير معروف"}"
                    )
                    return Result.failure()
                }
                // Free storage space after successful extraction
                runCatching { finalFile.delete() }
                targetDir.absolutePath
            } else {
                finalFile.absolutePath
            }

            packRepository.updatePackState(
                packId,
                PackInstallStatus.INSTALLED,
                100,
                localPath = installPath,
                version = pack.version,
                error = null
            )
            Result.success()
        } catch (t: Throwable) {
            packRepository.updatePackState(
                packId, PackInstallStatus.FAILED, 0,
                error = t.localizedMessage ?: "حدث خطأ أثناء التنزيل."
            )
            Result.retry()
        }
    }

    private fun extractTarBz2(archive: File, destDir: File) {
        val canonicalDest = destDir.canonicalPath + File.separator
        BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archive))).use { bzIn ->
            TarArchiveInputStream(bzIn).use { tarIn ->
                var entry = tarIn.nextEntry
                while (entry != null) {
                    val outFile = File(destDir, entry.name)
                    if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                        entry = tarIn.nextEntry
                        continue
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            tarIn.copyTo(fos)
                        }
                    }
                    entry = tarIn.nextEntry
                }
            }
        }
    }
}
