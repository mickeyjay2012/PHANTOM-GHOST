package com.phantom.ghost.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

enum class VoiceLockState { ENROLLING, ACTIVE, INACTIVE }

/**
 * Local nearest-match helper. It is a convenience signal only, never authentication.
 * The default threshold is provisional and must be calibrated with real devices/users.
 */
class VoiceIsolator(private val threshold: Float = 0.85f) {
    private val mutableState = MutableStateFlow(VoiceLockState.INACTIVE)
    val state: StateFlow<VoiceLockState> = mutableState.asStateFlow()

    init { require(threshold in 0f..1f) }

    suspend fun enroll(
        samples: List<ShortArray>,
        engine: SpeakerEmbeddingEngine,
        store: VoiceProfileStore,
        localProfileId: String
    ): FloatArray {
        require(samples.size == 3) { "Exactly three enrollment samples are required." }
        mutableState.value = VoiceLockState.ENROLLING
        return try {
            val embeddings = samples.map { engine.createEmbedding(it) }
            require(embeddings.all { it.size == SpeakerEmbeddingEngine.EMBEDDING_DIMENSIONS }) {
                "Speaker model dimensions changed. Please re-enroll."
            }
            val average = FloatArray(SpeakerEmbeddingEngine.EMBEDDING_DIMENSIONS) { index ->
                embeddings.sumOf { it[index].toDouble() }.div(embeddings.size).toFloat()
            }
            val master = normalize(average)
            store.save(localProfileId, master)
            mutableState.value = VoiceLockState.ACTIVE
            master
        } catch (error: Throwable) {
            mutableState.value = VoiceLockState.INACTIVE
            throw error
        }
    }

    suspend fun isOwner(
        liveAudio: ShortArray,
        engine: SpeakerEmbeddingEngine,
        store: VoiceProfileStore,
        localProfileId: String
    ): Boolean {
        val master = store.load(localProfileId) ?: run {
            mutableState.value = VoiceLockState.INACTIVE
            return true // No enrollment means no voice gate is configured.
        }
        return try {
            val live = engine.createEmbedding(liveAudio)
            val score = cosineSimilarity(master, live)
            val matched = score != null && score >= threshold
            mutableState.value = if (matched) VoiceLockState.ACTIVE else VoiceLockState.INACTIVE
            matched
        } catch (error: Throwable) {
            mutableState.value = VoiceLockState.INACTIVE
            false
        }
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float? {
        if (a.size != b.size || a.isEmpty()) return null
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val x = a[i].toDouble()
            val y = b[i].toDouble()
            if (!x.isFinite() || !y.isFinite()) return null
            dot += x * y
            normA += x * x
            normB += y * y
        }
        if (normA <= 0.0 || normB <= 0.0) return null
        return (dot / (sqrt(normA) * sqrt(normB))).toFloat()
    }

    private fun normalize(vector: FloatArray): FloatArray {
        val norm = sqrt(vector.sumOf { it.toDouble() * it.toDouble() }).toFloat()
        require(norm.isFinite() && norm > 0f) { "Cannot create a valid master speaker vector." }
        return FloatArray(vector.size) { vector[it] / norm }
    }
}
