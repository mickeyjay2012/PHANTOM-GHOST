package com.phantom.ghost.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phantom.ghost.ai.ChatMessage
import com.phantom.ghost.ai.LlamaEngine
import com.phantom.ghost.ai.GenerationConfig
import com.phantom.ghost.ai.PersonaMode
import com.phantom.ghost.audio.AudioRecorder
import com.phantom.ghost.audio.PiperEngine
import com.phantom.ghost.audio.PiperVoiceProvenance
import com.phantom.ghost.audio.VadEvent
import com.phantom.ghost.audio.VoiceActivityDetector
import com.phantom.ghost.audio.WhisperEngine
import com.phantom.ghost.audio.WhisperModelManager
import com.phantom.ghost.memory.LocalMemoryManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class VoiceUiState(
    val preparing: Boolean = false,
    val listening: Boolean = false,
    val transcribing: Boolean = false,
    val transcript: String = "",
    val response: String = "",
    val error: String? = null,
    val activeWhisperModel: String = "Not loaded",
    val thoughtEvents: List<String> = emptyList(),
    val ttsProvenance: String = "LJSpeech voice not loaded",
    val snackbarMessage: String? = null,
    val audioLevel: Float = 0f,
    val voiceGenerating: Boolean = false
)

class MainAssistantViewModel(
    private val llama: LlamaEngine,
    private val whisper: WhisperEngine,
    private val models: WhisperModelManager,
    private val recorder: AudioRecorder,
    private val piper: PiperEngine,
    private val voiceModelDirectory: File,
    private val memoryManager: LocalMemoryManager? = null
) : ViewModel() {
    private val vad = VoiceActivityDetector()
    private val finishing = AtomicBoolean(false)
    @Volatile private var contextTokens: Int = 1024
    private var captureJob: Job? = null
    private var processingJob: Job? = null
    private var persona = PersonaMode.STANDARD
    private val mutableState = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            llama.memoryEvents.collect { event ->
                addThoughtEvent("${event.type} · ${event.facts.joinToString(" | ")}")
            }
        }
        // Throttle UI state updates while keeping raw microphone capture independent.
        viewModelScope.launch {
            var lastUiUpdateNanos = 0L
            recorder.rmsAmplitude.collect { level ->
                val now = System.nanoTime()
                if (now - lastUiUpdateNanos >= 50_000_000L || level == 0f) {
                    mutableState.value = mutableState.value.copy(audioLevel = level.coerceIn(0f, 1f))
                    lastUiUpdateNanos = now
                }
            }
        }
    }

    fun setContextTokens(value: Int) {
        contextTokens = value.coerceIn(512, 2048)
    }

    fun pinMessage(message: ChatMessage) {
        viewModelScope.launch {
            val manager = memoryManager
            if (manager == null) {
                mutableState.value = mutableState.value.copy(snackbarMessage = "Memory system is not ready.")
                return@launch
            }
            runCatching { manager.pin(message.content) }
                .onSuccess { mutableState.value = mutableState.value.copy(snackbarMessage = "Memory Pinned") }
                .onFailure { error ->
                    mutableState.value = mutableState.value.copy(
                        snackbarMessage = error.message ?: "Could not pin this message."
                    )
                }
        }
    }

    fun consumeSnackbar() { mutableState.value = mutableState.value.copy(snackbarMessage = null) }

    private fun addThoughtEvent(event: String) {
        val events = (mutableState.value.thoughtEvents + event).takeLast(40)
        mutableState.value = mutableState.value.copy(thoughtEvents = events)
    }

    private fun onVoiceLoaded(provenance: PiperVoiceProvenance) {
        mutableState.value = mutableState.value.copy(
            ttsProvenance = "${provenance.modelName} · revision ${provenance.revision} · ${provenance.datasetStatus}"
        )
        addThoughtEvent("TTS_MODEL_LOADED · ${provenance.modelName}")
    }

    fun startListening(mode: PersonaMode) {
        if (mutableState.value.preparing || mutableState.value.listening || mutableState.value.transcribing) return
        persona = mode
        finishing.set(false)
        mutableState.value = mutableState.value.copy(
            preparing = true, transcript = "", response = "", error = null,
            listening = false, transcribing = false, voiceGenerating = false, thoughtEvents = emptyList()
        )
        captureJob = viewModelScope.launch {
            try {
                val version = models.ensureModelLoaded(whisper)
                mutableState.value = mutableState.value.copy(activeWhisperModel = version)
                vad.reset()
                recorder.start(viewModelScope) { frame ->
                    when (vad.accept(frame)) {
                        VadEvent.SPEECH_STARTED -> mutableState.value = mutableState.value.copy(listening = true)
                        VadEvent.SPEECH_ENDED -> finishSpeech()
                        VadEvent.NO_SPEECH_TIMEOUT -> finishSilence()
                        VadEvent.NONE -> Unit
                    }
                }
                mutableState.value = mutableState.value.copy(preparing = false, listening = true)
            } catch (cancelled: CancellationException) {
                recorder.cancel()
                throw cancelled
            } catch (error: Throwable) {
                recorder.cancel()
                mutableState.value = mutableState.value.copy(
                    preparing = false, listening = false,
                    error = error.message ?: "Could not start microphone."
                )
            }
        }
    }

    fun stopListening() { if (mutableState.value.listening) finishSpeech() }

    private fun finishSpeech() {
        if (!finishing.compareAndSet(false, true)) return
        processingJob = viewModelScope.launch {
            try {
                val pcm = recorder.stopAndSnapshot()
                mutableState.value = mutableState.value.copy(listening = false, transcribing = true)
                check(pcm.isNotEmpty()) { "No audio was captured." }
                val text = withContext(Dispatchers.IO) { whisper.transcribeSamples(pcm) }.trim()
                check(text.isNotBlank()) { "No speech was recognized. Try again closer to the microphone." }
                mutableState.value = mutableState.value.copy(transcribing = false, transcript = text, voiceGenerating = true)
                val speechChannel = Channel<String>(capacity = 64)
                val speechFlow = speechChannel.receiveAsFlow()
                val speechJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        piper.speakResponse(
                            tokens = speechFlow, modelDirectory = voiceModelDirectory,
                            onLowConfidence = { word -> addThoughtEvent("LOW_CONFIDENCE_PHONEME · $word") },
                            onVoiceLoaded = ::onVoiceLoaded
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (ttsError: Throwable) {
                        addThoughtEvent("TTS_UNAVAILABLE · ${ttsError.message ?: "voice model error"}")
                        speechFlow.collect { }
                    }
                }
                val response = StringBuilder()
                try {
                    llama.generateResponse(text, persona, GenerationConfig(contextTokens = contextTokens)).collect { token ->
                        speechChannel.send(token)
                        response.append(token)
                        mutableState.value = mutableState.value.copy(response = response.toString())
                    }
                } finally {
                    speechChannel.close()
                }
                speechJob.join()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                mutableState.value = mutableState.value.copy(
                    listening = false, transcribing = false, voiceGenerating = false,
                    error = error.message ?: "Voice processing failed."
                )
            } finally {
                mutableState.value = mutableState.value.copy(voiceGenerating = false)
                finishing.set(false)
                vad.reset()
            }
        }
    }

    private fun finishSilence() {
        if (!finishing.compareAndSet(false, true)) return
        processingJob = viewModelScope.launch {
            try {
                recorder.stopAndSnapshot()
                mutableState.value = mutableState.value.copy(
                    preparing = false, listening = false, voiceGenerating = false,
                    error = "No speech detected after 5 seconds. Tap the microphone to try again."
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                mutableState.value = mutableState.value.copy(
                    preparing = false, listening = false,
                    error = error.message ?: "Could not stop microphone capture."
                )
            } finally {
                finishing.set(false)
                vad.reset()
            }
        }
    }

    /** Cancels capture/transcription/response when the user leaves the assistant interface. */
    fun cancelVoiceInteraction() {
        val wasActive = mutableState.value.preparing || mutableState.value.listening ||
            mutableState.value.transcribing || mutableState.value.voiceGenerating
        captureJob?.cancel()
        processingJob?.cancel()
        captureJob = null
        processingJob = null
        recorder.cancel()
        finishing.set(false)
        vad.reset()
        mutableState.value = mutableState.value.copy(
            preparing = false,
            listening = false,
            transcribing = false,
            voiceGenerating = false,
            transcript = "",
            response = "",
            error = if (wasActive) "Voice interaction cancelled." else null,
            audioLevel = 0f,
            thoughtEvents = emptyList()
        )
    }

    override fun onCleared() {
        cancelVoiceInteraction()
        piper.close()
        super.onCleared()
    }
}
