package com.novaai.assistant.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Full-duplex PCM16 audio engine:
 * - Uplink: 16 kHz mono PCM16 with hardware AEC, NoiseSuppressor, and AGC
 * - Downlink: 24 kHz mono PCM16 AudioTrack with instant barge-in flush
 * - Leading tiny zero-byte PCM filtering per Gemini Live best practices
 * - Clean AudioManager.mode restoration to MODE_NORMAL on stop
 */
class AudioEngine(private val context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(Dispatchers.IO)

    private var recorder: AudioRecord? = null
    private var recordJob: Job? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null

    private var player: AudioTrack? = null
    private val playerLock = Any()
    private val leadingZeroSkipped = AtomicBoolean(false)

    private val _muted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    @SuppressLint("MissingPermission")
    fun startCapture(onPcmChunk: (ByteArray) -> Unit): Boolean {
        stopCapture()
        val minBuf = AudioRecord.getMinBufferSize(
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)
        val bufferSize = minBuf * 2

        return try {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            val record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return false
            }

            val sessionId = record.audioSessionId
            if (AcousticEchoCanceler.isAvailable()) {
                aec = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }
            if (NoiseSuppressor.isAvailable()) {
                ns = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
            if (AutomaticGainControl.isAvailable()) {
                agc = AutomaticGainControl.create(sessionId)?.apply { enabled = true }
            }

            record.startRecording()
            recorder = record
            ensurePlayer()

            recordJob = scope.launch {
                val frame = ByteArray(3200) // ~100 ms at 16 kHz PCM16
                while (isActive) {
                    val read = record.read(frame, 0, frame.size)
                    if (read > 0) {
                        if (!_muted.value) {
                            val chunk = frame.copyOf(read)
                            updateRms(chunk, isOutput = false)
                            onPcmChunk(chunk)
                        } else {
                            _amplitude.value = 0f
                        }
                    }
                }
            }
            true
        } catch (_: Throwable) {
            stopAll()
            false
        }
    }

    fun setMuted(muted: Boolean) {
        _muted.value = muted
        if (muted) _amplitude.value = 0f
    }

    fun playPcm24k(chunk: ByteArray) {
        if (chunk.isEmpty()) return
        // Discard tiny leading all-zero chunks (Gemini Live TTFA / resampling hygiene)
        if (!leadingZeroSkipped.get()) {
            if (chunk.size <= 4 && chunk.all { it.toInt() == 0 }) return
            leadingZeroSkipped.set(true)
        }
        updateRms(chunk, isOutput = true)
        synchronized(playerLock) {
            val track = ensurePlayerLocked() ?: return
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
            }
            track.write(chunk, 0, chunk.size, AudioTrack.WRITE_NON_BLOCKING)
        }
    }

    fun flushPlayback() {
        leadingZeroSkipped.set(false)
        synchronized(playerLock) {
            player?.let {
                try {
                    it.pause()
                    it.flush()
                    it.play()
                } catch (_: Throwable) {
                }
            }
        }
        _amplitude.value = 0f
    }

    fun resetTurnAudioFlag() {
        leadingZeroSkipped.set(false)
    }

    private fun ensurePlayer(): AudioTrack? = synchronized(playerLock) { ensurePlayerLocked() }

    private fun ensurePlayerLocked(): AudioTrack? {
        player?.let {
            if (it.state == AudioTrack.STATE_INITIALIZED) return it
            it.release()
            player = null
        }
        val minBuf = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)
        return try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(OUTPUT_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also {
                    it.play()
                    player = it
                }
        } catch (_: Throwable) {
            null
        }
    }

    private fun stopCapture() {
        recordJob?.cancel()
        recordJob = null
        try {
            recorder?.stop()
        } catch (_: Throwable) {
        }
        recorder?.release()
        recorder = null
        aec?.release(); aec = null
        ns?.release(); ns = null
        agc?.release(); agc = null
    }

    fun stopAll() {
        stopCapture()
        synchronized(playerLock) {
            try {
                player?.pause()
                player?.flush()
                player?.stop()
            } catch (_: Throwable) {
            }
            player?.release()
            player = null
        }
        leadingZeroSkipped.set(false)
        _amplitude.value = 0f
        _muted.value = false
        try {
            audioManager.mode = AudioManager.MODE_NORMAL
        } catch (_: Throwable) {
        }
    }

    private fun updateRms(pcm16Le: ByteArray, isOutput: Boolean) {
        val sampleCount = pcm16Le.size / 2
        if (sampleCount <= 0) return
        val bb = ByteBuffer.wrap(pcm16Le).order(ByteOrder.LITTLE_ENDIAN)
        var sumSq = 0.0
        for (i in 0 until sampleCount) {
            val s = bb.short.toDouble() / 32768.0
            sumSq += s * s
        }
        val rms = sqrt(sumSq / sampleCount).toFloat()
        val boosted = (rms * if (isOutput) 4.2f else 5.0f).coerceIn(0f, 1f)
        _amplitude.value = _amplitude.value * 0.45f + boosted * 0.55f
    }

    companion object {
        const val INPUT_SAMPLE_RATE = 16000
        const val OUTPUT_SAMPLE_RATE = 24000
    }
}
