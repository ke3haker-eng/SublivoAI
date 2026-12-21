package com.sublivo.ai

import com.sublivo.ai.data.model.ExportFormat
import com.sublivo.ai.data.model.SubtitleCue
import com.sublivo.ai.data.model.SubtitleDisplayMode
import com.sublivo.ai.utils.SubtitleExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleExporterTest {
    private val sample = listOf(
        SubtitleCue(
            startMs = 1500,
            endMs = 4250,
            originalText = "Hello everyone",
            translatedText = "مرحباً بالجميع",
            sourceLang = "en",
            targetLang = "ar"
        )
    )

    @Test
    fun formatTimestamps_matchSpec() {
        assertEquals("00:00:01,500", SubtitleExporter.formatTimestampSrt(1500))
        assertEquals("00:00:04.250", SubtitleExporter.formatTimestampVtt(4250))
    }

    @Test
    fun exportSrt_containsArabicAndTimestamps() {
        val srt = SubtitleExporter.export(sample, ExportFormat.SRT, SubtitleDisplayMode.BILINGUAL)
        assertTrue(srt.contains("00:00:01,500 --> 00:00:04,250"))
        assertTrue(srt.contains("مرحباً بالجميع"))
        assertTrue(srt.contains("Hello everyone"))
    }

    @Test
    fun exportVtt_startsWithHeader() {
        val vtt = SubtitleExporter.export(sample, ExportFormat.VTT, SubtitleDisplayMode.TRANSLATION_ONLY)
        assertTrue(vtt.startsWith("WEBVTT"))
        assertTrue(vtt.contains("مرحباً بالجميع"))
    }

    @Test
    fun exportJson_isValidStructure() {
        val json = SubtitleExporter.export(sample, ExportFormat.JSON)
        assertTrue(json.contains("\"subtitles\""))
        assertTrue(json.contains("مرحباً بالجميع"))
    }
}
