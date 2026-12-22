#include "audio_processor.h"

#include <jni.h>
#include <algorithm>
#include <cmath>
#include <memory>

namespace sublivo {

namespace {
constexpr float kPcm16Inv = 1.0f / 32768.0f;
constexpr float kMinRms = 1e-7f;
constexpr float kHpfAlpha = 0.965f; // ~90 Hz DC/rumble removal at 16 kHz
constexpr float kAgcTarget = 0.12f;
constexpr float kAgcAttack = 0.05f;
constexpr float kAgcRelease = 0.002f;
} // namespace

NativeAudioDsp::NativeAudioDsp(int sampleRate)
    : sampleRate_(sampleRate > 0 ? sampleRate : 16000),
      gain_(1.0f),
      noiseGateThreshold_(0.008f),
      highPassEnabled_(true),
      prevInput_(0.0f),
      prevOutput_(0.0f),
      agcEnvelope_(kAgcTarget) {}

void NativeAudioDsp::reset() {
    prevInput_ = 0.0f;
    prevOutput_ = 0.0f;
    agcEnvelope_ = kAgcTarget;
}

void NativeAudioDsp::setGain(float gain) {
    gain_ = std::clamp(gain, 0.1f, 8.0f);
}

void NativeAudioDsp::setNoiseGateThreshold(float threshold) {
    noiseGateThreshold_ = std::clamp(threshold, 0.0f, 0.25f);
}

void NativeAudioDsp::setHighPassEnabled(bool enabled) {
    highPassEnabled_ = enabled;
}

AudioFrameMetrics NativeAudioDsp::processPcm16(
    const int16_t* input,
    float* outputNormalized,
    std::size_t length
) {
    AudioFrameMetrics metrics{0.0f, -96.0f, 0.0f, 0.0f, false};
    if (!input || !outputNormalized || length == 0) {
        return metrics;
    }

    double sumSq = 0.0;
    float peak = 0.0f;
    std::size_t zeroCrossings = 0;
    float lastSample = 0.0f;

    for (std::size_t i = 0; i < length; ++i) {
        float x = static_cast<float>(input[i]) * kPcm16Inv;

        // 1-pole high-pass filter to remove DC offset and low-frequency hum
        float y = x;
        if (highPassEnabled_) {
            y = kHpfAlpha * (prevOutput_ + x - prevInput_);
            prevInput_ = x;
            prevOutput_ = y;
        }

        // Update AGC envelope slowly on raw filtered signal
        float rawAbs = std::fabs(y);
        if (rawAbs > agcEnvelope_) {
            agcEnvelope_ += kAgcAttack * (rawAbs - agcEnvelope_);
        } else {
            agcEnvelope_ += kAgcRelease * (rawAbs - agcEnvelope_);
        }
        const float agcGain = std::clamp(kAgcTarget / std::max(agcEnvelope_, 0.02f), 0.65f, 3.2f);

        // Apply user-configured sensitivity gain + adaptive AGC
        y *= (gain_ * agcGain);

        // Gentle soft limiter to avoid clipping
        y = std::tanh(y);
        float absY = std::fabs(y);

        if (absY > peak) {
            peak = absY;
        }

        sumSq += static_cast<double>(y) * static_cast<double>(y);
        if (i > 0 && ((lastSample >= 0.0f && y < 0.0f) || (lastSample < 0.0f && y >= 0.0f))) {
            ++zeroCrossings;
        }
        lastSample = y;

        outputNormalized[i] = y;
    }

    const float rms = static_cast<float>(std::sqrt(sumSq / static_cast<double>(length)));
    const float dbfs = 20.0f * std::log10(std::max(rms, kMinRms));
    const float zcr = static_cast<float>(zeroCrossings) / static_cast<float>(length);

    // Apply noise gate attenuation if frame is below threshold
    if (rms < noiseGateThreshold_) {
        for (std::size_t i = 0; i < length; ++i) {
            outputNormalized[i] *= 0.15f;
        }
    }

    // Speech tends to have moderate ZCR (0.02..0.45) and energy above noise gate
    const bool isSpeech = (rms >= noiseGateThreshold_) && (zcr >= 0.015f && zcr <= 0.55f);

    metrics.rms = rms;
    metrics.dbfs = std::max(dbfs, -96.0f);
    metrics.peak = peak;
    metrics.zeroCrossingRate = zcr;
    metrics.isSpeechLikely = isSpeech;
    return metrics;
}

} // namespace sublivo

static std::unique_ptr<sublivo::NativeAudioDsp> g_dsp;

extern "C" {

JNIEXPORT void JNICALL
Java_com_sublivo_ai_audio_NativeAudioProcessor_nativeInit(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint sampleRate
) {
    g_dsp = std::make_unique<sublivo::NativeAudioDsp>(sampleRate);
}

JNIEXPORT void JNICALL
Java_com_sublivo_ai_audio_NativeAudioProcessor_nativeConfigure(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jfloat gain,
    jfloat noiseGateThreshold,
    jboolean highPassEnabled
) {
    if (!g_dsp) {
        g_dsp = std::make_unique<sublivo::NativeAudioDsp>(16000);
    }
    g_dsp->setGain(gain);
    g_dsp->setNoiseGateThreshold(noiseGateThreshold);
    g_dsp->setHighPassEnabled(highPassEnabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_sublivo_ai_audio_NativeAudioProcessor_nativeReset(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    if (g_dsp) {
        g_dsp->reset();
    }
}

/**
 * Processes PCM16 samples into normalized Float32 samples and returns a 5-element float array:
 * [rms, dbfs, peak, zcr, isSpeechLikely(1.0 or 0.0)]
 */
JNIEXPORT jfloatArray JNICALL
Java_com_sublivo_ai_audio_NativeAudioProcessor_nativeProcessFrame(
    JNIEnv* env,
    jobject /*thiz*/,
    jshortArray pcmInput,
    jfloatArray normalizedOutput
) {
    if (!g_dsp) {
        g_dsp = std::make_unique<sublivo::NativeAudioDsp>(16000);
    }

    const jsize length = env->GetArrayLength(pcmInput);
    const jsize outLength = env->GetArrayLength(normalizedOutput);
    const std::size_t n = static_cast<std::size_t>(std::min(length, outLength));

    jshort* inPtr = env->GetShortArrayElements(pcmInput, nullptr);
    jfloat* outPtr = env->GetFloatArrayElements(normalizedOutput, nullptr);

    sublivo::AudioFrameMetrics metrics = g_dsp->processPcm16(
        reinterpret_cast<const int16_t*>(inPtr),
        reinterpret_cast<float*>(outPtr),
        n
    );

    env->ReleaseShortArrayElements(pcmInput, inPtr, JNI_ABORT);
    env->ReleaseFloatArrayElements(normalizedOutput, outPtr, 0);

    jfloatArray result = env->NewFloatArray(5);
    if (result) {
        jfloat values[5] = {
            metrics.rms,
            metrics.dbfs,
            metrics.peak,
            metrics.zeroCrossingRate,
            metrics.isSpeechLikely ? 1.0f : 0.0f
        };
        env->SetFloatArrayRegion(result, 0, 5, values);
    }
    return result;
}

} // extern "C"
