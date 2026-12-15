package com.innova.drive.core.navigation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Turkish speech-to-text for the address search (Android SpeechRecognizer, no UI of its own, so it works on the car
 * screen too). Needs RECORD_AUDIO, granted on the phone. Main thread only; one recognition at a time.
 */
class VoiceSearch(private val context: Context) {
    enum class State { IDLE, LISTENING, NO_PERMISSION, UNAVAILABLE, NOT_UNDERSTOOD, FAILED }

    var state by mutableStateOf(State.IDLE)
        private set
    /** Partial text while listening (shown live). */
    var partial by mutableStateOf("")
        private set

    private var recognizer: SpeechRecognizer? = null

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun isAvailable(): Boolean = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    /** Starts listening; [onText] gets the best result once (never for an empty or failed recognition). */
    fun start(onText: (String) -> Unit) {
        if (!hasPermission()) { state = State.NO_PERMISSION; return }
        if (!isAvailable()) { state = State.UNAVAILABLE; return }
        cancel()
        val r = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull() ?: run { state = State.UNAVAILABLE; return }
        recognizer = r
        partial = ""
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { state = State.LISTENING }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onError(error: Int) {
                state = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> State.NOT_UNDERSTOOD
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> State.NO_PERMISSION
                    else -> State.FAILED
                }
                release()
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                release()
                if (text.isEmpty()) {
                    state = State.NOT_UNDERSTOOD
                } else {
                    state = State.IDLE
                    onText(text)
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        state = State.LISTENING
        runCatching { r.startListening(intent) }.onFailure { state = State.FAILED; release() }
    }

    fun cancel() {
        runCatching { recognizer?.cancel() }
        release()
        if (state == State.LISTENING) state = State.IDLE
    }

    /** Clears a shown error/notice. */
    fun dismiss() {
        if (state != State.LISTENING) state = State.IDLE
    }

    private fun release() {
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}

/** A [VoiceSearch] bound to this composition (recognizer released when it leaves). */
@Composable
fun rememberVoiceSearch(): VoiceSearch {
    val context = LocalContext.current.applicationContext
    val v = remember(context) { VoiceSearch(context) }
    DisposableEffect(v) { onDispose { v.cancel() } }
    return v
}
