package com.sublivo.ai.engine

import com.sublivo.ai.data.model.SubtitleCue

/**
 * Prevents overlapping cues, applies positive/negative sync delays, and smooths display durations.
 */
class SubtitleSynchronizer(
    private val minDisplayDurationMs: Long = 1200L,
    private val maxCharsPerLine: Int = 42
) {
    fun applyDelay(cue: SubtitleCue, delayMs: Long): SubtitleCue {
        val shiftedStart = (cue.startMs + delayMs).coerceAtLeast(0L)
        val rawEnd = (cue.endMs + delayMs).coerceAtLeast(shiftedStart + minDisplayDurationMs)
        return cue.copy(startMs = shiftedStart, endMs = rawEnd)
    }

    fun normalizeTimeline(cues: List<SubtitleCue>): List<SubtitleCue> {
        if (cues.isEmpty()) return emptyList()
        val sorted = cues.sortedBy { it.startMs }
        val result = ArrayList<SubtitleCue>(sorted.size)
        for (i in sorted.indices) {
            val current = sorted[i]
            val minEnd = current.startMs + minDisplayDurationMs
            var adjustedEnd = maxOf(current.endMs, minEnd)
            if (i + 1 < sorted.size) {
                val nextStart = sorted[i + 1].startMs
                if (adjustedEnd > nextStart) {
                    adjustedEnd = maxOf(current.startMs + 250L, nextStart - 20L)
                }
            }
            result.add(current.copy(endMs = adjustedEnd))
        }
        return result
    }

    fun dedupeRepeatedPhrase(previousText: String, nextText: String): String {
        val prev = previousText.trim()
        val next = nextText.trim()
        if (prev.isEmpty() || next.isEmpty()) return next
        if (next.equals(prev, ignoreCase = true)) return ""
        return next
    }

    fun wrapText(text: String): String {
        val words = text.trim().split(Regex("\\s+"))
        if (words.isEmpty()) return ""
        val lines = mutableListOf<String>()
        val current = StringBuilder()
        for (word in words) {
            if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= maxCharsPerLine) {
                current.append(' ').append(word)
            } else {
                lines.add(current.toString())
                current.clear().append(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines.joinToString("\n")
    }
}
