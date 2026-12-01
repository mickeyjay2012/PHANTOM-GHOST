package com.phantom.ghost.voice

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.math.pow

/**
 * Local 3D-Speaker ECAPA-TDNN ONNX adapter.
 * Model card: 16 kHz mono, 80-bin Kaldi-style FBank, [1,360,80] input,
 * 192-dimensional output. Voice similarity is a convenience signal only.
 */
class SpeakerEmbeddingEngine(context: Context) {
    private val modelFile = File(context.applicationContext.filesDir, "speaker/ecapa-tdnn.onnx")
    private val environment by lazy { OrtEnvironment.getEnvironment() }
    @Volatile private var session: OrtSession? = null

    suspend fun createEmbedding(audio: ShortArray): FloatArray = withContext(Dispatchers.Default) {
        require(audio.size >= SAMPLE_RATE / 2) { "Please provide at least half a second of speech." }
        val activeSession = getSession()
        val features = extractFbank(audio)
        val tensor = OnnxTensor.createTensor(
            environment, FloatBuffer.wrap(features), longArrayOf(1L, FRAME_COUNT.toLong(), MEL_BINS.toLong())
        )
        tensor.use { input ->
            activeSession.run(mapOf("feature" to input)).use { result ->
                val raw = result.get(0).value
                val vector = when (raw) {
                    is Array<*> -> {
                        val first = raw.firstOrNull()
                        when (first) {
                            is FloatArray -> first
                            is Array<*> -> (first as Array<Number>).map { it.toFloat() }.toFloatArray()
                            else -> error("Unexpected speaker model output.")
                        }
                    }
                    is FloatArray -> raw
                    else -> error("Unexpected speaker model output.")
                }
                require(vector.size == EMBEDDING_DIMENSIONS) {
                    "Speaker model returned ${vector.size} values; expected $EMBEDDING_DIMENSIONS. Re-enrollment is required after model changes."
                }
                normalize(vector)
            }
        }
    }

    private suspend fun getSession(): OrtSession {
        session?.let { return it }
        return withContext(Dispatchers.IO) {
            synchronized(this@SpeakerEmbeddingEngine) {
                session ?: run {
                    downloadModel()
                    environment.createSession(modelFile.absolutePath, OrtSession.SessionOptions()).also { session = it }
                }
            }
        }
    }

    private fun downloadModel() {
        if (modelFile.exists() && sha256(modelFile) == MODEL_SHA256) return
        modelFile.parentFile?.mkdirs()
        val partial = File(modelFile.parentFile, "ecapa-tdnn.onnx.part")
        val connection = URL(MODEL_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000
        connection.readTimeout = 120_000
        connection.instanceFollowRedirects = true
        try {
            check(connection.responseCode == 200) { "Could not download the local speaker model (HTTP ${connection.responseCode})." }
            connection.inputStream.use { input -> partial.outputStream().use { input.copyTo(it) } }
            check(sha256(partial) == MODEL_SHA256) { "Speaker model checksum failed; the downloaded file was discarded." }
            check(partial.renameTo(modelFile)) { "Could not install the speaker model." }
        } finally {
            connection.disconnect()
            if (partial.exists()) partial.delete()
        }
    }

    private fun extractFbank(pcm: ShortArray): FloatArray {
        val needed = (FRAME_COUNT - 1) * HOP + WINDOW
        val signal = DoubleArray(needed)
        val mean = pcm.take(minOf(pcm.size, needed)).map { it.toDouble() }.average()
        var previous = 0.0
        for (i in signal.indices) {
            val current = if (i < pcm.size) (pcm[i].toDouble() - mean) / 32768.0 else 0.0
            signal[i] = current - PRE_EMPHASIS * previous
            previous = current
        }
        val window = DoubleArray(WINDOW) { i ->
            (0.5 - 0.5 * cos(2.0 * PI * i / (WINDOW - 1))).coerceAtLeast(0.0).pow(0.85)
        }
        val filters = melFilters()
        val output = FloatArray(FRAME_COUNT * MEL_BINS)
        val spectrum = DoubleArray(FFT_SIZE)
        for (frame in 0 until FRAME_COUNT) {
            spectrum.fill(0.0)
            val offset = frame * HOP
            for (i in 0 until WINDOW) spectrum[i] = signal[offset + i] * window[i]
            fftPower(spectrum)
            for (mel in 0 until MEL_BINS) {
                var energy = 0.0
                for (bin in 0..FFT_SIZE / 2) energy += spectrum[bin] * filters[mel][bin]
                output[frame * MEL_BINS + mel] = ln(energy.coerceAtLeast(1e-10)).toFloat()
            }
        }
        // Per-utterance mean normalization, independently for each mel bin.
        for (mel in 0 until MEL_BINS) {
            var meanValue = 0.0
            for (frame in 0 until FRAME_COUNT) meanValue += output[frame * MEL_BINS + mel]
            meanValue /= FRAME_COUNT
            for (frame in 0 until FRAME_COUNT) {
                val index = frame * MEL_BINS + mel
                output[index] = (output[index] - meanValue).toFloat()
            }
        }
        return output
    }

    private fun melFilters(): Array<DoubleArray> {
        fun mel(hz: Double) = 1127.0 * ln(1.0 + hz / 700.0)
        fun hz(value: Double) = 700.0 * (kotlin.math.exp(value / 1127.0) - 1.0)
        val low = mel(20.0)
        val high = mel(7600.0)
        val points = DoubleArray(MEL_BINS + 2) { i -> hz(low + (high - low) * i / (MEL_BINS + 1)) }
        return Array(MEL_BINS) { m ->
            DoubleArray(FFT_SIZE / 2 + 1) { k ->
                val frequency = k.toDouble() * SAMPLE_RATE / FFT_SIZE
                when {
                    frequency < points[m] || frequency > points[m + 2] -> 0.0
                    frequency <= points[m + 1] -> (frequency - points[m]) / (points[m + 1] - points[m])
                    else -> (points[m + 2] - frequency) / (points[m + 2] - points[m + 1])
                }.coerceAtLeast(0.0)
            }
        }
    }

    private fun fftPower(data: DoubleArray) {
        val n = data.size
        val real = data.copyOf()
        val imaginary = DoubleArray(n)
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                var temp = real[i]; real[i] = real[j]; real[j] = temp
                temp = imaginary[i]; imaginary[i] = imaginary[j]; imaginary[j] = temp
            }
        }
        var length = 2
        while (length <= n) {
            val angle = -2.0 * PI / length
            val wrStep = cos(angle)
            val wiStep = kotlin.math.sin(angle)
            for (start in 0 until n step length) {
                var wr = 1.0
                var wi = 0.0
                for (k in 0 until length / 2) {
                    val evenIndex = start + k
                    val oddIndex = evenIndex + length / 2
                    val oddReal = real[oddIndex] * wr - imaginary[oddIndex] * wi
                    val oddImag = real[oddIndex] * wi + imaginary[oddIndex] * wr
                    val evenReal = real[evenIndex]
                    val evenImag = imaginary[evenIndex]
                    real[evenIndex] = evenReal + oddReal
                    imaginary[evenIndex] = evenImag + oddImag
                    real[oddIndex] = evenReal - oddReal
                    imaginary[oddIndex] = evenImag - oddImag
                    val nextWr = wr * wrStep - wi * wiStep
                    wi = wr * wiStep + wi * wrStep
                    wr = nextWr
                }
            }
            length = length shl 1
        }
        for (i in 0 until n / 2 + 1) data[i] = real[i] * real[i] + imaginary[i] * imaginary[i]
        for (i in n / 2 + 1 until n) data[i] = 0.0
    }

    private fun normalize(values: FloatArray): FloatArray {
        val norm = sqrt(values.sumOf { it.toDouble() * it.toDouble() }).toFloat()
        require(norm.isFinite() && norm > 0f) { "Speaker model returned an invalid embedding." }
        return FloatArray(values.size) { values[it] / norm }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val EMBEDDING_DIMENSIONS = 192
        private const val FRAME_COUNT = 360
        private const val MEL_BINS = 80
        private const val WINDOW = 400
        private const val HOP = 160
        private const val FFT_SIZE = 512
        private const val PRE_EMPHASIS = 0.97
        private const val MODEL_URL = "https://huggingface.co/mpai-community/ecapa-tdnn-3dspeaker-onnx/resolve/main/ecapa-tdnn.onnx"
        private const val MODEL_SHA256 = "38fdfc7d2bc9e2925349baab9639fcaf4b4c755be83ee7d616b6e3fbc9d5eab3"
    }
}
