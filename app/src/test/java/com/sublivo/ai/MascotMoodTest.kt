package com.sublivo.ai

import com.sublivo.ai.ui.components.MascotMood
import org.junit.Assert.assertTrue
import org.junit.Test

class MascotMoodTest {
    @Test
    fun allMoods_haveArabicAndEnglishLines() {
        MascotMood.entries.forEach { mood ->
            assertTrue(mood.defaultLineAr.isNotBlank())
            assertTrue(mood.defaultLineEn.isNotBlank())
        }
    }
}
