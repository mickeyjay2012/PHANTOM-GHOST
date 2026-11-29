package com.phantom.ghost.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt
import java.util.concurrent.atomic.AtomicBoolean

/** Mono PCM16, 16 kHz capture; 30-second bounded ring buffer. */
class AudioRecorder(
    private val ring: AudioRingBuffer = AudioRingBuffer(16_000 * 30)
) {
    private var audio: AudioRecord? = null
    private var job: Job? = null
    private val stopping = AtomicBoolean(false)
    private val _rmsAmplitude = MutableStateFlow(0f)
    val rmsAmplitude: StateFlow<Float> = _rmsAmplitude.asStateFlow()

    fun start(scope: CoroutineScope, onFrame: suspend (ShortArray) -> Unit) {
        check(job?.isActive != true) { "Microphone is already active." }
        val minSize = AudioRecord.getMinBufferSize(16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(minSize > 0) { "16 kHz microphone capture is unsupported." }
        val input = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, 16_000,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minSize * 2, 32_000)
        )
        check(input.state == AudioRecord.STATE_INITIALIZED) {
            input.release()
            "Microphone initialization failed."
        }
        ring.clear()
        _rmsAmplitude.value = 0f
        stopping.set(false)
        audio = input
        input.startRecording()
        job = scope.launch(Dispatchers.IO) {
            val frame = ShortArray(320)
            var lastRmsLogAt = 0L
            try {
                while (isActive && !stopping.get()) {
                    val count = input.read(frame, 0, frame.size, AudioRecord.READ_BLOCKING)
                    if (count < 0) {
                        if (stopping.get() || !isActive) break
                        error("AudioRecord read failed: $count")
                    }
                    if (count > 0) {
                        val samples = frame.copyOf(count)
                        ring.append(samples)
                        _rmsAmplitude.value = calculateNormalizedRms(samples)
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastRmsLogAt >= 500L) {
                            Log.d("AudioRecorder", "rmsAmplitude=" + _rmsAmplitude.value)
                            lastRmsLogAt = now
                        }
                        onFrame(samples)
                    }
                }
            } finally {
                runCatching { if (input.recordingState == AudioRecord.RECORDSTATE_RECORDING) input.stop() }
                input.release()
                _rmsAmplitude.value = 0f
                if (audio === input) audio = null
            }
        }
    }

    suspend fun stopAndSnapshot(): ShortArray {
        stopping.set(true)
        runCatching { audio?.stop() }
        job?.cancelAndJoin()
        _rmsAmplitude.value = 0f
        job = null
        audio = null
        return ring.snapshot()
    }

    fun cancel() {
        stopping.set(true)
        runCatching { audio?.stop() }
        job?.cancel()
        audio = null
        _rmsAmplitude.value = 0f
        ring.clear()
    }

    private fun calculateNormalizedRms(samples: ShortArray): Float {
        if (samples.isEmpty()) return 0f
        var sumSquares = 0.0
        for (sample in samples) {
            val normalized = sample / 32768.0
            sumSquares += normalized * normalized
        }
        val rms = sqrt(sumSquares / samples.size)
        val noiseFloor = 0.008
        val fullScaleReference = 0.25
        return ((rms - noiseFloor) / (fullScaleReference - noiseFloor))
            .coerceIn(0.0, 1.0)
            .toFloat()
    }
}
