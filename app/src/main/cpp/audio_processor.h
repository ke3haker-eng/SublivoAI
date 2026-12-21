#pragma once

#include <cstdint>
#include <cstddef>

namespace sublivo {

struct AudioFrameMetrics {
    float rms;
    float dbfs;
    float peak;
    float zeroCrossingRate;
    bool isSpeechLikely;
};

class NativeAudioDsp {
public:
    explicit NativeAudioDsp(int sampleRate = 16000);

    void reset();
    void setGain(float gain);
    void setNoiseGateThreshold(float threshold);
    void setHighPassEnabled(bool enabled);

    AudioFrameMetrics processPcm16(
        const int16_t* input,
        float* outputNormalized,
        std::size_t length
    );

private:
    int sampleRate_;
    float gain_;
    float noiseGateThreshold_;
    bool highPassEnabled_;
    float prevInput_;
    float prevOutput_;
    float agcEnvelope_;
};

} // namespace sublivo
