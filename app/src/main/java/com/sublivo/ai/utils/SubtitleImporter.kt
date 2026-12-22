package com.sublivo.ai.utils

import com.sublivo.ai.data.model.SubtitleCue
import com.sublivo.ai.data.model.TranslationStatus

/**
 * Lightweight parser for importing external .SRT and .VTT subtitle files
 * into the local Video Player timeline.
 */
object SubtitleImporter {
    private val timeRegex = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{3})"""
    )

    fun parse(content: String, sourceLang: String = "en", targetLang: String = "ar"): List<SubtitleCue> {
        val cleaned = content.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        val blocks = cleaned.split(Regex("\n{2,}"))
        val cues = mutableListOf<SubtitleCue>()

        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            if (lines.first().startsWith("WEBVTT") || lines.first().startsWith("NOTE")) continue

            val timeLineIndex = lines.indexOfFirst { timeRegex.containsMatchIn(it) }
            if (timeLineIndex < 0) continue

            val match = timeRegex.find(lines[timeLineIndex]) ?: continue
            val startMs = toMs(
                match.groupValues[1].toLong(),
                match.groupValues[2].toLong(),
                match.groupValues[3].toLong(),
                match.groupValues[4].toLong()
            )
            val endMs = toMs(
                match.groupValues[5].toLong(),
                match.groupValues[6].toLong(),
                match.groupValues[7].toLong(),
                match.groupValues[8].toLong()
            )
            val textLines = lines.drop(timeLineIndex + 1)
                .map { it.replace(Regex("<[^>]+>"), "").trim() }
                .filter { it.isNotBlank() }
            if (textLines.isEmpty()) continue

            val joined = textLines.joinToString(" ")
            cues.add(
                SubtitleCue(
                    startMs = startMs,
                    endMs = endMs.coerceAtLeast(startMs + 500L),
                    originalText = joined,
                    translatedText = "",
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    isPartial = false,
                    confidence = 1.0f,
                    translationStatus = TranslationStatus.MODEL_UNAVAILABLE
                )
            )
        }
        return cues.sortedBy { it.startMs }
    }

    private fun toMs(h: Long, m: Long, s: Long, ms: Long): Long =
        (((h * 60L) + m) * 60L + s) * 1000L + ms
}
