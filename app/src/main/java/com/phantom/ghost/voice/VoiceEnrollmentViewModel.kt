package com.phantom.ghost.voice

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phantom.ghost.audio.AudioRecorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class VoiceEnrollmentUiState(
    val isRecording: Boolean = false,
    val completedSamples: Int = 0,
    val isActive: Boolean = false,
    val error: String? = null
)

/** Captures three 10-second samples and stores only the encrypted local speaker vector. */
class VoiceEnrollmentViewModel(
    context: Context,
    private val localProfileId: String
) : ViewModel() {
    private val recorder = AudioRecorder()
    private val engine = SpeakerEmbeddingEngine(context.applicationContext)
    private val dao = VoiceProfileDatabase.get(context).voiceProfileDao()
    private val store = VoiceProfileStore(dao)
    private val isolator = VoiceIsolator(threshold = 0.85f)

    private val mutableUi = MutableStateFlow(VoiceEnrollmentUiState())
    val ui: StateFlow<VoiceEnrollmentUiState> = mutableUi.asStateFlow()
    /** Live microphone level from the same recorder used for enrollment. */
    val rmsAmplitude: StateFlow<Float> = recorder.rmsAmplitude
    val voiceLockState: StateFlow<VoiceLockState> = isolator.state

    fun startEnrollment() {
        if (mutableUi.value.isRecording || mutableUi.value.isActive) return
        viewModelScope.launch {
            mutableUi.value = VoiceEnrollmentUiState(isRecording = true)
            val samples = mutableListOf<ShortArray>()
            try {
                repeat(3) { index ->
                    recorder.start(viewModelScope) { /* PCM is retained in AudioRecorder's bounded ring. */ }
                    delay(SAMPLE_DURATION_MS)
                    val pcm = recorder.stopAndSnapshot()
                    check(pcm.size >= MIN_SAMPLE_SAMPLES) {
                        "Sample ${index + 1} was too short. Keep speaking for the full 10 seconds and try again."
                    }
                    samples += pcm
                    mutableUi.value = mutableUi.value.copy(completedSamples = index + 1)
                }
                isolator.enroll(samples, engine, store, localProfileId)
                mutableUi.value = VoiceEnrollmentUiState(completedSamples = 3, isActive = true)
            } catch (error: Throwable) {
                recorder.cancel()
                mutableUi.value = VoiceEnrollmentUiState(
                    completedSamples = samples.size,
                    error = error.message ?: "Voice enrollment could not be completed."
                )
            } finally {
                samples.clear()
            }
        }
    }

    fun removeEnrollment() {
        viewModelScope.launch {
            store.delete(localProfileId)
            mutableUi.value = VoiceEnrollmentUiState()
        }
    }

    override fun onCleared() {
        recorder.cancel()
        super.onCleared()
    }

    companion object {
        private const val SAMPLE_DURATION_MS = 10_000L
        private const val MIN_SAMPLE_SAMPLES = 16_000 * 3
    }
}
