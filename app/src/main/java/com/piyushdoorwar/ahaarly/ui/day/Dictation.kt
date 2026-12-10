package com.piyushdoorwar.ahaarly.ui.day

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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** Dictation state shared by the mic button and the status line above the composer row. */
@Stable
internal class DictationStatus {
    var listening by mutableStateOf(false)
        internal set
    var finishing by mutableStateOf(false)
        internal set
    var error by mutableStateOf<String?>(null)
        internal set
    internal var stop: () -> Unit = {}
    internal var cancel: () -> Unit = {}
}

/** The mic button. While listening it hides; [DictationStatusLine] shows Stop and Cancel. */
@Composable
internal fun DictationControls(
    enabled: Boolean,
    status: DictationStatus,
    onTranscript: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    val insertTranscript by rememberUpdatedState(onTranscript)
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var offerFallback by remember { mutableStateOf(false) }

    fun close() {
        val active = recognizer
        recognizer = null
        status.finishing = false
        active?.destroy()
        status.listening = false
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
                override fun onRmsChanged(rmsdB: Float) = Unit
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
    if (recognizer == null) {
        IconButton(enabled = enabled, modifier = modifier, onClick = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                chooseService()
            } else permission.launch(Manifest.permission.RECORD_AUDIO)
        }) {
            Icon(painterResource(AppIcons.voice), "Dictate", Modifier.size(22.dp), tint = colors.muted)
        }
    }
    if (offerFallback) AlertDialog(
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
        if (status.listening) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (status.finishing) "Transcribing…" else "Listening…", Modifier.weight(1f), color = colors.muted)
            if (!status.finishing) TextButton(onClick = { status.stop() }) { Text("Stop") }
            TextButton(onClick = { status.cancel() }) { Text("Cancel") }
        }
        status.error?.let { Text(it, color = colors.warning) }
    }
}
