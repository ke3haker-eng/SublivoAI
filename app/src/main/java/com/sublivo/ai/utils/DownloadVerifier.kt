package com.sublivo.ai.utils

import android.os.StatFs
import java.io.File
import java.security.MessageDigest

object DownloadVerifier {

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(16 * 1024)
            var read = input.read(buffer)
            while (read >= 0) {
                digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyFile(file: File, expectedMinBytes: Long, expectedSha256: String? = null): Boolean {
        if (!file.exists() || !file.isFile) return false
        if (file.length() < expectedMinBytes) return false
        if (!expectedSha256.isNullOrBlank()) {
            return computeSha256(file).equals(expectedSha256.trim(), ignoreCase = true)
        }
        return true
    }

    fun availableStorageMb(directory: File): Long {
        return runCatching {
            val stat = StatFs(directory.absolutePath)
            stat.availableBytes / (1024L * 1024L)
        }.getOrDefault(0L)
    }

    fun hasEnoughSpace(directory: File, requiredMb: Double, safetyMultiplier: Double = 1.5): Boolean {
        val needed = (requiredMb * safetyMultiplier).toLong().coerceAtLeast(10L)
        return availableStorageMb(directory) >= needed
    }
}
