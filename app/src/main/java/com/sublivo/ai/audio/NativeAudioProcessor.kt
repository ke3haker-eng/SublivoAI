package com.sublivo.ai.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.math.tanh

data class AudioFrameResult(
    val normalizedSamples: FloatArray,
    val rms: Float,
    val dbfs: Float,
    val peak: Float,
    val zeroCrossingRate: Float,
    val isSpeechLikely: Boolean
)

/**
 * JNI bridge to C++ `libsublivo_audio.so` with a pure-Kotlin fallback if native load fails (e.g. unit tests).
 */
class NativeAudioProcessor(sampleRate: Int = 16000) {

    private var nativeLoaded = false
    private var prevInput = 0f
    private var prevOutput = 0f
    private var gain = 1.5f
    private var noiseGateThreshold = 0.008f
    private var highPassEnabled = true

    init {
        nativeLoaded = runCatching {
            System.loadLibrary("sublivo_audio")
            nativeInit(sampleRate)
            true
        }.getOrDefault(false)
    }

    fun configure(gain: Float, noiseGateThreshold: Float, highPassEnabled: Boolean) {
        this.gain = gain.coerceIn(0.1f, 8.0f)
        this.noiseGateThreshold = noiseGateThreshold.coerceIn(0.0f, 0.25f)
        this.highPassEnabled = highPassEnabled
        if (nativeLoaded) {
            nativeConfigure(this.gain, this.noiseGateThreshold, this.highPassEnabled)
        }
    }

    fun reset() {
        prevInput = 0f
        prevOutput = 0f
        if (nativeLoaded) {
            nativeReset()
        }
    }

    fun processFrame(pcm16: ShortArray): AudioFrameResult {
        val out = FloatArray(pcm16.size)
        if (nativeLoaded) {
            val m = nativeProcessFrame(pcm16, out)
            if (m != null && m.size >= 5) {
                return AudioFrameResult(
                    normalizedSamples = out,
                    rms = m[0],
                    dbfs = m[1],
                    peak = m[2],
                    zeroCrossingRate = m[3],
                    isSpeechLikely = m[4] > 0.5f
                )
            }
        }
        return processKotlinFallback(pcm16, out)
    }

    private fun processKotlinFallback(input: ShortArray, output: FloatArray): AudioFrameResult {
        if (input.isEmpty()) {
            return AudioFrameResult(output, 0f, -96f, 0f, 0f, false)
        }
        var sumSq = 0.0
        var peak = 0f
        var zeroCrossings = 0
        var lastSample = 0f
        val inv = 1.0f / 32768.0f
        val hpfAlpha = 0.965f

        for (i in input.indices) {
            val x = input[i] * inv
            var y = x
            if (highPassEnabled) {
                y = hpfAlpha * (prevOutput + x - prevInput)
                prevInput = x
                prevOutput = y
            }
            y = tanh((y * gain).toDouble()).toFloat()
            val absY = abs(y)
            if (absY > peak) peak = absY
            sumSq += (y * y).toDouble()
            if (i > 0 && ((lastSample >= 0f && y < 0f) || (lastSample < 0f && y >= 0f))) {
                zeroCrossings++
            }
            lastSample = y
            output[i] = y
        }

        val rms = sqrt(sumSq / input.size).toFloat()
        val dbfs = max(20.0 * log10(max(rms, 1e-7f).toDouble()), -96.0).toFloat()
        val zcr = zeroCrossings.toFloat() / input.size
        if (rms < noiseGateThreshold) {
            for (i in output.indices) output[i] *= 0.15f
        }
        val speech = rms >= noiseGateThreshold && zcr in 0.015f..0.55f
        return AudioFrameResult(output, rms, dbfs, peak, zcr, speech)
    }

    private external fun nativeInit(sampleRate: Int)
    private external fun nativeConfigure(gain: Float, noiseGateThreshold: Float, highPassEnabled: Boolean)
    private external fun nativeReset()
    private external fun nativeProcessFrame(pcmInput: ShortArray, normalizedOutput: FloatArray): FloatArray?
}
