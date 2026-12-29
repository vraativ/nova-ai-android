package com.novaai.assistant.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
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
 * Jitter-free full-duplex PCM16 audio engine:
 * - Uplink: 16 kHz mono PCM16 with hardware AEC, NoiseSuppressor, and AGC
 * - Downlink: Dedicated queued coroutine writing 24 kHz PCM16 cleanly (zero dropped bursts)
 * - Instant barge-in flush draining queued playback immediately
 * - Proper AudioFocusRequest handling and clean MODE_NORMAL teardown
 */
class AudioEngine(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var recorder: AudioRecord? = null
    private var recordJob: Job? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null

    private var player: AudioTrack? = null
    private var playJob: Job? = null
    private val playQueue = Channel<ByteArray>(capacity = 256)
    private val playerLock = Any()
    private val leadingZeroSkipped = AtomicBoolean(false)
    private var focusRequest: AudioFocusRequest? = null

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
            requestVoiceFocus()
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
                abandonVoiceFocus()
                return false
            }

            val sessionId = record.audioSessionId
            if (AcousticEchoCanceler.isAvailable()) {
                aec = runCatching { AcousticEchoCanceler.create(sessionId)?.apply { enabled = true } }.getOrNull()
            }
            if (NoiseSuppressor.isAvailable()) {
                ns = runCatching { NoiseSuppressor.create(sessionId)?.apply { enabled = true } }.getOrNull()
            }
            if (AutomaticGainControl.isAvailable()) {
                agc = runCatching { AutomaticGainControl.create(sessionId)?.apply { enabled = true } }.getOrNull()
            }

            record.startRecording()
            recorder = record
            startPlaybackWorker()

            recordJob = scope.launch {
                val frame = ByteArray(3200) // ~100 ms at 16 kHz PCM16
                var consecutiveErrors = 0
                while (isActive) {
                    val read = record.read(frame, 0, frame.size)
                    if (read > 0) {
                        consecutiveErrors = 0
                        if (!_muted.value) {
                            val chunk = frame.copyOf(read)
                            updateRms(chunk, isOutput = false)
                            onPcmChunk(chunk)
                        } else {
                            _amplitude.value = _amplitude.value * 0.6f
                        }
                    } else if (read < 0) {
                        consecutiveErrors++
                        if (consecutiveErrors > 10) break
                        delay(40L)
                    }
                }
            }
            true
        } catch (_: Throwable) {
            stopAll()
            false
        }
    }

    private fun startPlaybackWorker() {
        if (playJob?.isActive == true) return
        synchronized(playerLock) { ensurePlayerLocked() }
        playJob = scope.launch {
            for (chunk in playQueue) {
                if (!isActive) break
                updateRms(chunk, isOutput = true)
                synchronized(playerLock) {
                    val track = ensurePlayerLocked() ?: return@synchronized
                    if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        runCatching { track.play() }
                    }
                    runCatching {
                        track.write(chunk, 0, chunk.size, AudioTrack.WRITE_BLOCKING)
                    }
                }
            }
        }
    }

    fun setMuted(muted: Boolean) {
        _muted.value = muted
        if (muted) _amplitude.value = 0f
    }

    fun playPcm24k(chunk: ByteArray) {
        if (chunk.isEmpty()) return
        // Discard tiny leading all-zero chunks per Gemini Live audio hygiene
        if (!leadingZeroSkipped.get()) {
            if (chunk.size <= 4 && chunk.all { it.toInt() == 0 }) return
            leadingZeroSkipped.set(true)
        }
        startPlaybackWorker()
        playQueue.trySend(chunk)
    }

    fun flushPlayback() {
        leadingZeroSkipped.set(false)
        while (playQueue.tryReceive().isSuccess) {
            // Drain queued audio instantly on barge-in
        }
        synchronized(playerLock) {
            player?.let {
                runCatching {
                    it.pause()
                    it.flush()
                    it.play()
                }
            }
        }
        _amplitude.value = 0f
    }

    fun resetTurnAudioFlag() {
        leadingZeroSkipped.set(false)
    }

    private fun ensurePlayerLocked(): AudioTrack? {
        player?.let {
            if (it.state == AudioTrack.STATE_INITIALIZED) return it
            runCatching { it.release() }
            player = null
        }
        val minBuf = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)
        return runCatching {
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
                .setBufferSizeInBytes(minBuf * 3)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also { it.play(); player = it }
        }.getOrNull()
    }

    private fun requestVoiceFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setOnAudioFocusChangeListener { }
            .build()
        focusRequest = req
        runCatching { audioManager.requestAudioFocus(req) }
    }

    private fun abandonVoiceFocus() {
        focusRequest?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        focusRequest = null
    }

    private fun stopCapture() {
        recordJob?.cancel()
        recordJob = null
        recorder?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        recorder = null
        runCatching { aec?.release() }; aec = null
        runCatching { ns?.release() }; ns = null
        runCatching { agc?.release() }; agc = null
    }

    fun stopAll() {
        stopCapture()
        while (playQueue.tryReceive().isSuccess) {
            // Drain pending chunks
        }
        playJob?.cancel()
        playJob = null
        synchronized(playerLock) {
            player?.let {
                runCatching { it.pause() }
                runCatching { it.flush() }
                runCatching { it.stop() }
                runCatching { it.release() }
            }
            player = null
        }
        leadingZeroSkipped.set(false)
        _amplitude.value = 0f
        _muted.value = false
        abandonVoiceFocus()
        runCatching { audioManager.mode = AudioManager.MODE_NORMAL }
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
        _amplitude.value = _amplitude.value * 0.42f + boosted * 0.58f
    }

    companion object {
        const val INPUT_SAMPLE_RATE = 16000
        const val OUTPUT_SAMPLE_RATE = 24000
    }
}
