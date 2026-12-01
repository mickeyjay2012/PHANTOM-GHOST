package com.phantom.ghost.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceIsolatorTest {
    @Test fun identicalVectorsHaveFullSimilarity() {
        val vector = FloatArray(192) { if (it == 0) 1f else 0f }
        assertEquals(1f, VoiceIsolator().cosineSimilarity(vector, vector)!!, 0.0001f)
    }

    @Test fun orthogonalVectorsHaveZeroSimilarity() {
        val a = FloatArray(192) { if (it == 0) 1f else 0f }
        val b = FloatArray(192) { if (it == 1) 1f else 0f }
        assertEquals(0f, VoiceIsolator().cosineSimilarity(a, b)!!, 0.0001f)
    }

    @Test fun differentDimensionsHaveNoSimilarity() {
        assertNull(VoiceIsolator().cosineSimilarity(FloatArray(3), FloatArray(192)))
    }

    @Test fun zeroVectorHasNoSimilarity() {
        assertNull(VoiceIsolator().cosineSimilarity(FloatArray(192), FloatArray(192)))
    }
}
