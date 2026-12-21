package com.sublivo.ai

import com.sublivo.ai.audio.NativeAudioProcessor
import com.sublivo.ai.overlay.OverlayController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AudioAndOverlayTest {

    @Test
    fun audioProcessor_handlesSilenceAndSpeechLikeTone() {
        val proc = NativeAudioProcessor(16000)
        proc.configure(gain = 1.5f, noiseGateThreshold = 0.008f, highPassEnabled = true)

        val silence = ShortArray(1600) { 0 }
        val resSilence = proc.processFrame(silence)
        assertFalse(resSilence.isSpeechLikely)
        assertEquals(0f, resSilence.rms, 0.0001f)

        val tone = ShortArray(1600) { i ->
            (sin(2.0 * PI * 440.0 * i / 16000.0) * 12000.0).toInt().toShort()
        }
        val resTone = proc.processFrame(tone)
        assertTrue(resTone.rms > 0.1f)
        assertTrue(resTone.isSpeechLikely)
    }

    @Test
    fun overlayController_togglesStatesProperly() {
        val ctrl = OverlayController()
        assertFalse(ctrl.state.value.isVisible)
        ctrl.setVisible(true)
        ctrl.toggleMinimized()
        ctrl.toggleLocked()
        ctrl.toggleTouchThrough()
        assertTrue(ctrl.state.value.isVisible)
        assertTrue(ctrl.state.value.isMinimized)
        assertTrue(ctrl.state.value.isLocked)
        assertTrue(ctrl.state.value.isTouchThrough)
    }
}
