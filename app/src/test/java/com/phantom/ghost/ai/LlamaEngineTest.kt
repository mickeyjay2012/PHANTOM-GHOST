package com.phantom.ghost.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LlamaEngineTest {
    private class RecordingNative : LlamaNative {
        val prompts = mutableListOf<String>()
        private var loaded = false

        override fun loadModel(path: String): Boolean {
            loaded = true
            return true
        }

        override fun generate(prompt: String, config: GenerationConfig): Flow<String> = flow {
            prompts += prompt
            emit("response")
        }

        override fun isModelLoaded(path: String): Boolean = loaded

        override fun unloadModel() {
            loaded = false
        }
    }

    @Test
    fun resetClearsConversationContextBetweenAccounts() = runBlocking {
        val native = RecordingNative()
        val engine = LlamaEngine(
            native = native,
            tokenCounter = TokenCounter { (it.length / 4).coerceAtLeast(1) },
            summarizer = ConversationSummarizer { turns ->
                turns.joinToString(" ") { "${it.role}: ${it.content}" }
            }
        )
        engine.load("test-model")

        engine.generateResponse("private detail from account one", PersonaMode.STANDARD).toList()
        engine.reset()
        engine.generateResponse("new request from account two", PersonaMode.STANDARD).toList()

        val secondPrompt = native.prompts.last()
        assertTrue(secondPrompt.contains("new request from account two"))
        assertFalse(secondPrompt.contains("private detail from account one"))
    }
}
