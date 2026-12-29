package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import androidx.compose.foundation.layout.padding

/** Dictation state shared by the mic button and the status line above the composer row. */
@Stable
internal class DictationStatus {
    var listening by mutableStateOf(false)
        internal set
    var finishing by mutableStateOf(false)
        internal set
    var error by mutableStateOf<String?>(null)
        internal set
    /** LK-109: the microphone's level while listening; drawn only, never stored or sent. */
    var level by mutableFloatStateOf(0f)
        internal set
    internal var stop: () -> Unit = {}
    internal var cancel: () -> Unit = {}
}

/** Owns the recognizer across primary icon changes; the composer supplies the controls. */
@Composable
internal fun DictationControls(
    enabled: Boolean,
    status: DictationStatus,
    onTranscript: (String) -> Unit,
    controls: @Composable (canDictate: Boolean, dictate: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val insertTranscript by rememberUpdatedState(onTranscript)
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var offerFallback by remember { mutableStateOf(false) }

    fun close() {
        val active = recognizer
        recognizer = null
        status.finishing = false
        active?.destroy()
        status.listening = false
        status.level = 0f
    }

    fun start(onDevice: Boolean) {
        status.error = null
        offerFallback = false
        try {
            val active = if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                else SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = active
            status.listening = true
            active.setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    if (recognizer !== active) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    close()
                    if (text.isBlank()) status.error = "No speech was recognized. Try again."
                    else insertTranscript(text)
                }

                override fun onError(code: Int) {
                    if (recognizer !== active) return
                    close()
                    val unavailable = code in setOf(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_SERVER_DISCONNECTED)
                    if (onDevice && unavailable && SpeechRecognizer.isRecognitionAvailable(context)) {
                        offerFallback = true
                    } else {
                        status.error = when (code) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                                "No speech was recognized. Try again."
                            else -> "Dictation is unavailable. Try again or type your message."
                        }
                    }
                }

                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) { if (recognizer === active) status.level = com.piyushdoorwar.ahaarly.ui.components.listeningLevel(rmsdB) }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { if (recognizer === active) status.finishing = true }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            active.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            })
        } catch (_: Exception) {
            close()
            if (onDevice && SpeechRecognizer.isRecognitionAvailable(context)) offerFallback = true
            else status.error = "Dictation is unavailable. Try again or type your message."
        }
    }

    fun chooseService() {
        if (!enabled) return
        status.error = null
        when {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context) -> start(onDevice = true)
            SpeechRecognizer.isRecognitionAvailable(context) -> offerFallback = true
            else -> status.error = "Speech recognition is unavailable on this device."
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) chooseService() else status.error = "Allow microphone access to dictate."
    }
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose { close(); offerFallback = false }
    }

    status.stop = { status.finishing = true; recognizer?.stopListening() }
    status.cancel = ::close
    controls(enabled && recognizer == null) {
        if (enabled && recognizer == null) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                chooseService()
            } else permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    if (offerFallback) AskDialog(
        onDismissRequest = { offerFallback = false },
        title = { Text("Use Android speech recognition?") },
        text = { Text("On-device dictation is unavailable. Android's speech service may process your audio online.") },
        confirmButton = { TextButton(onClick = { start(onDevice = false) }) { Text("Continue") } },
        dismissButton = { TextButton(onClick = { offerFallback = false }) { Text("Cancel") } },
    )
}

/** Spec 14: the listening state and any dictation error sit above the composer row. */
@Composable
internal fun DictationStatusLine(status: DictationStatus, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    if (!status.listening && status.error == null) return
    Column(modifier) {
        // LK-84: listening and errors are read once without moving focus.
        if (status.listening) Row(verticalAlignment = Alignment.CenterVertically) {
            if (!status.finishing) com.piyushdoorwar.ahaarly.ui.components.ListeningMark({ status.level }, Modifier.padding(end = AhaarlySpacing.s))
            Text(if (status.finishing) "Transcribing…" else "Listening…", Modifier.weight(1f)
                .semantics { liveRegion = LiveRegionMode.Polite }, color = colors.muted)
            if (!status.finishing) TextButton(onClick = { status.stop() }) { Text("Stop") }
            TextButton(onClick = { status.cancel() }) { Text("Cancel") }
        }
        status.error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.warning) }
    }
}
