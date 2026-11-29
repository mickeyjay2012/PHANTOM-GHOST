package com.phantom.ghost.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Converts the local speaker vector to a compact Room BLOB. */
class VoiceProfileStore(private val dao: VoiceProfileDao, private val crypto: VoiceProfileCrypto = VoiceProfileCrypto()) {
    suspend fun save(profileId: String, vector: FloatArray) {
        require(profileId.isNotBlank())
        require(vector.isNotEmpty() && vector.all { it.isFinite() })
        val bytes = ByteBuffer.allocate(vector.size * Float.SIZE_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)
            .also { buffer -> vector.forEach(buffer::putFloat) }
            .array()
        dao.upsert(
            VoiceProfileEntity(
                localProfileId = profileId,
                embedding = crypto.encrypt(bytes),
                dimensions = vector.size,
                modelVersion = MODEL_VERSION,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun load(profileId: String): FloatArray? {
        val row = dao.find(profileId) ?: return null
        if (row.modelVersion != MODEL_VERSION || row.dimensions != SpeakerEmbeddingEngine.EMBEDDING_DIMENSIONS) {
            dao.delete(profileId)
            return null // Model changes require fresh enrollment.
        }
        if (row.embedding.size != row.dimensions * Float.SIZE_BYTES) return null
        val decrypted = runCatching { crypto.decrypt(row.embedding) }.getOrNull() ?: return null
        if (decrypted.size != row.dimensions * Float.SIZE_BYTES) return null
        val buffer = ByteBuffer.wrap(decrypted).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(row.dimensions) { buffer.float }
    }

    suspend fun delete(profileId: String) = dao.delete(profileId)

    companion object {
        const val MODEL_VERSION = "3dspeaker-ecapa-192-v1"
    }
}
