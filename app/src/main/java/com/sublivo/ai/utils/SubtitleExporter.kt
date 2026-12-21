package com.sublivo.ai.utils

import com.sublivo.ai.data.model.ExportFormat
import com.sublivo.ai.data.model.SubtitleCue
import com.sublivo.ai.data.model.SubtitleDisplayMode
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

object SubtitleExporter {

    fun export(
        cues: List<SubtitleCue>,
        format: ExportFormat,
        mode: SubtitleDisplayMode = SubtitleDisplayMode.BILINGUAL
    ): String = when (format) {
        ExportFormat.SRT -> toSrt(cues, mode)
        ExportFormat.VTT -> toVtt(cues, mode)
        ExportFormat.TXT -> toTxt(cues, mode)
        ExportFormat.JSON -> toJson(cues)
    }

    fun formatTimestampSrt(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000
        val minutes = (safe % 3_600_000) / 60_000
        val seconds = (safe % 60_000) / 1_000
        val millis = safe % 1_000
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    fun formatTimestampVtt(ms: Long): String = formatTimestampSrt(ms).replace(',', '.')

    private fun renderText(cue: SubtitleCue, mode: SubtitleDisplayMode): String = when (mode) {
        SubtitleDisplayMode.BILINGUAL -> {
            val orig = cue.originalText.trim()
            val trans = cue.translatedText.trim()
            when {
                trans.isEmpty() -> orig
                orig.isEmpty() -> trans
                orig == trans -> trans
                else -> "$trans\n$orig"
            }
        }
        SubtitleDisplayMode.TRANSLATION_ONLY -> cue.translatedText.ifBlank { cue.originalText }.trim()
        SubtitleDisplayMode.ORIGINAL_ONLY -> cue.originalText.trim()
    }

    fun toSrt(cues: List<SubtitleCue>, mode: SubtitleDisplayMode): String {
        return cues.filter { !it.isPartial }.mapIndexed { index, cue ->
            val start = formatTimestampSrt(cue.startMs)
            val end = formatTimestampSrt(maxOf(cue.endMs, cue.startMs + 500L))
            "${index + 1}\n$start --> $end\n${renderText(cue, mode)}"
        }.joinToString("\n\n")
    }

    fun toVtt(cues: List<SubtitleCue>, mode: SubtitleDisplayMode): String {
        val body = cues.filter { !it.isPartial }.joinToString("\n\n") { cue ->
            val start = formatTimestampVtt(cue.startMs)
            val end = formatTimestampVtt(maxOf(cue.endMs, cue.startMs + 500L))
            "$start --> $end\n${renderText(cue, mode)}"
        }
        return if (body.isBlank()) "WEBVTT\n" else "WEBVTT\n\n$body"
    }

    fun toTxt(cues: List<SubtitleCue>, mode: SubtitleDisplayMode): String {
        return cues.filter { !it.isPartial }.joinToString("\n") { cue ->
            val stamp = formatTimestampVtt(cue.startMs)
            "[$stamp] ${renderText(cue, mode).replace("\n", " | ")}"
        }
    }

    fun toJson(cues: List<SubtitleCue>): String {
        val arr = JSONArray()
        cues.filter { !it.isPartial }.forEach { cue ->
            arr.put(
                JSONObject().apply {
                    put("startMs", cue.startMs)
                    put("endMs", cue.endMs)
                    put("sourceLang", cue.sourceLang)
                    put("targetLang", cue.targetLang)
                    put("originalText", cue.originalText)
                    put("translatedText", cue.translatedText)
                    put("confidence", cue.confidence)
                    put("translationStatus", cue.translationStatus.name)
                }
            )
        }
        return JSONObject().put("subtitles", arr).toString(2)
    }
}
