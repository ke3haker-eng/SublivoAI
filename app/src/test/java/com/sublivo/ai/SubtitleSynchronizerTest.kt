package com.sublivo.ai

import com.sublivo.ai.data.model.SubtitleCue
import com.sublivo.ai.engine.SubtitleSynchronizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleSynchronizerTest {
    private val sync = SubtitleSynchronizer(minDisplayDurationMs = 1000L, maxCharsPerLine = 30)

    @Test
    fun applyDelay_shiftsAndClampsToZero() {
        val cue = SubtitleCue(startMs = 500, endMs = 1800, originalText = "Hi", translatedText = "مرحبا", sourceLang = "en", targetLang = "ar")
        val neg = sync.applyDelay(cue, -1000)
        assertEquals(0L, neg.startMs)
        assertTrue(neg.endMs >= 1000L)

        val pos = sync.applyDelay(cue, 500)
        assertEquals(1000L, pos.startMs)
        assertEquals(2300L, pos.endMs)
    }

    @Test
    fun normalizeTimeline_preventsOverlap() {
        val c1 = SubtitleCue(startMs = 0, endMs = 3000, originalText = "One", translatedText = "واحد", sourceLang = "en", targetLang = "ar")
        val c2 = SubtitleCue(startMs = 2000, endMs = 3500, originalText = "Two", translatedText = "اثنان", sourceLang = "en", targetLang = "ar")
        val out = sync.normalizeTimeline(listOf(c2, c1))
        assertTrue(out[0].endMs < out[1].startMs)
    }

    @Test
    fun dedupeRepeatedPhrase_dropsExactDuplicate() {
        assertEquals("", sync.dedupeRepeatedPhrase("Hello world", "hello world"))
        assertEquals("New line", sync.dedupeRepeatedPhrase("Hello", "New line"))
    }
}
