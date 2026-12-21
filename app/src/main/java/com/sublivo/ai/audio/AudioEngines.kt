package com.sublivo.ai.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.media.projection.MediaProjection
import android.net.Uri
import android.os.Build
import com.sublivo.ai.data.model.CaptureMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

const val SUBLIVO_SAMPLE_RATE = 16_000
const val SUBLIVO_FRAME_SAMPLES = 1600 // 100 ms chunks at 16 kHz

data class AudioChunk(
    val pcm16: ShortArray,
    val timestampMs: Long,
    val captureMode: CaptureMode
)

@Singleton
class AudioSessionManager @Inject constructor() {
    private val _activeMode = MutableStateFlow(CaptureMode.PLAYBACK_CAPTURE)
    val activeMode: StateFlow<CaptureMode> = _activeMode.asStateFlow()

    private val _statusMessage = MutableStateFlow("")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val _audioLevelDbfs = MutableStateFlow(-96f)
    val audioLevelDbfs: StateFlow<Float> = _audioLevelDbfs.asStateFlow()

    private val _isSpeechDetected = MutableStateFlow(false)
    val isSpeechDetected: StateFlow<Boolean> = _isSpeechDetected.asStateFlow()

    fun setActiveMode(mode: CaptureMode, message: String = "") {
        _activeMode.value = mode
        _statusMessage.value = message
    }

    fun updateMetrics(dbfs: Float, isSpeech: Boolean) {
        _audioLevelDbfs.value = dbfs
        _isSpeechDetected.value = isSpeech
    }

    fun getOutputDeviceSummary(context: Context): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return when {
            devices.any { it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO } -> "Bluetooth"
            devices.any { it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES } -> "Wired"
            else -> "Speaker"
        }
    }
}

class PlaybackCaptureEngine {
    @SuppressLint("MissingPermission")
    fun captureStream(mediaProjection: MediaProjection): Flow<AudioChunk> = flow {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw UnsupportedOperationException("AudioPlaybackCapture requires Android 10 (API 29) or higher.")
        }

        val config = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()

        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SUBLIVO_SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        val minBuf = AudioRecord.getMinBufferSize(
            SUBLIVO_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(SUBLIVO_FRAME_SAMPLES * 4)

        val record = AudioRecord.Builder()
            .setAudioPlaybackCaptureConfig(config)
            .setAudioFormat(format)
            .setBufferSizeInBytes(minBuf)
            .build()

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("تعذّر تهيئة التقاط صوت التطبيقات على هذا الجهاز/التطبيق. تأكد من منح صلاحية الميكروفون أو جرّب وضع الميكروفون (بديل).")
        }

        val startTime = System.currentTimeMillis()
        val buffer = ShortArray(SUBLIVO_FRAME_SAMPLES)
        try {
            record.startRecording()
            while (currentCoroutineContext().isActive) {
                val read = record.read(buffer, 0, buffer.size)
                if (read > 0) {
                    emit(
                        AudioChunk(
                            pcm16 = buffer.copyOf(read),
                            timestampMs = System.currentTimeMillis() - startTime,
                            captureMode = CaptureMode.PLAYBACK_CAPTURE
                        )
                    )
                } else if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_DEAD_OBJECT) {
                    break
                }
            }
        } finally {
            runCatching {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
            }
            record.release()
        }
    }.flowOn(Dispatchers.IO)
}

class MicrophoneCaptureEngine {
    @SuppressLint("MissingPermission")
    fun captureStream(): Flow<AudioChunk> = flow {
        val minBuf = AudioRecord.getMinBufferSize(
            SUBLIVO_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(SUBLIVO_FRAME_SAMPLES * 4)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            SUBLIVO_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf
        )

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("Failed to initialize microphone AudioRecord.")
        }

        val ns = if (NoiseSuppressor.isAvailable()) runCatching { NoiseSuppressor.create(record.audioSessionId) }.getOrNull() else null
        val aec = if (AcousticEchoCanceler.isAvailable()) runCatching { AcousticEchoCanceler.create(record.audioSessionId) }.getOrNull() else null
        ns?.enabled = true
        aec?.enabled = true

        val startTime = System.currentTimeMillis()
        val buffer = ShortArray(SUBLIVO_FRAME_SAMPLES)
        try {
            record.startRecording()
            while (currentCoroutineContext().isActive) {
                val read = record.read(buffer, 0, buffer.size)
                if (read > 0) {
                    emit(
                        AudioChunk(
                            pcm16 = buffer.copyOf(read),
                            timestampMs = System.currentTimeMillis() - startTime,
                            captureMode = CaptureMode.MICROPHONE_FALLBACK
                        )
                    )
                } else if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_DEAD_OBJECT) {
                    break
                }
            }
        } finally {
            runCatching { ns?.release() }
            runCatching { aec?.release() }
            runCatching {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
            }
            record.release()
        }
    }.flowOn(Dispatchers.IO)
}

/**
 * Extracts and decodes audio track from a local video URI (MP4/MKV/MOV/AVI where supported by Android codecs).
 */
class LocalVideoAudioExtractor {
    fun extractPcmStream(context: Context, videoUri: Uri): Flow<AudioChunk> = flow {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, videoUri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) {
                throw IllegalStateException("No audio track found in selected video.")
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = audioFormat.getString(MediaFormat.KEY_MIME)!!
            val sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            val channels = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone && currentCoroutineContext().isActive) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                    }
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val raw = ShortArray(shortBuf.remaining())
                        shortBuf.get(raw)
                        val mono16k = downmixAndResampleTo16k(raw, channels, sampleRate)
                        if (mono16k.isNotEmpty()) {
                            emit(
                                AudioChunk(
                                    pcm16 = mono16k,
                                    timestampMs = info.presentationTimeUs / 1000L,
                                    captureMode = CaptureMode.LOCAL_VIDEO
                                )
                            )
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }.flowOn(Dispatchers.IO)

    private fun downmixAndResampleTo16k(input: ShortArray, channels: Int, srcRate: Int): ShortArray {
        if (input.isEmpty() || channels <= 0) return ShortArray(0)
        val frames = input.size / channels
        val mono = ShortArray(frames) { f ->
            var sum = 0
            for (c in 0 until channels) {
                sum += input[f * channels + c]
            }
            (sum / channels).toShort()
        }
        if (srcRate == SUBLIVO_SAMPLE_RATE || srcRate <= 0) return mono
        val ratio = srcRate.toDouble() / SUBLIVO_SAMPLE_RATE.toDouble()
        val outLen = (mono.size / ratio).toInt().coerceAtLeast(1)
        return ShortArray(outLen) { i ->
            val srcIdx = (i * ratio).toInt().coerceIn(0, mono.lastIndex)
            mono[srcIdx]
        }
    }
}

@Singleton
class AudioCaptureManager @Inject constructor(
    private val sessionManager: AudioSessionManager
) {
    private val playbackEngine = PlaybackCaptureEngine()
    private val microphoneEngine = MicrophoneCaptureEngine()
    private val localExtractor = LocalVideoAudioExtractor()

    fun captureFromPlayback(mediaProjection: MediaProjection): Flow<AudioChunk> {
        sessionManager.setActiveMode(CaptureMode.PLAYBACK_CAPTURE, "AudioPlaybackCapture active")
        return playbackEngine.captureStream(mediaProjection)
    }

    fun captureFromMicrophone(): Flow<AudioChunk> {
        sessionManager.setActiveMode(CaptureMode.MICROPHONE_FALLBACK, "Microphone fallback active")
        return microphoneEngine.captureStream()
    }

    fun captureFromLocalVideo(context: Context, uri: Uri): Flow<AudioChunk> {
        sessionManager.setActiveMode(CaptureMode.LOCAL_VIDEO, "Local video audio extraction")
        return localExtractor.extractPcmStream(context, uri)
    }
}
