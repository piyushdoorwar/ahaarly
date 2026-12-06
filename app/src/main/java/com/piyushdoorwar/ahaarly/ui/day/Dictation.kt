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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
internal fun DictationControls(
    enabled: Boolean,
    onTranscript: (String) -> Unit,
    onListening: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    val insertTranscript by rememberUpdatedState(onTranscript)
    val listeningChanged by rememberUpdatedState(onListening)
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var finishing by remember { mutableStateOf(false) }
    var offerFallback by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun close() {
        val active = recognizer
        recognizer = null
        finishing = false
        active?.destroy()
        listeningChanged(false)
    }

    fun start(onDevice: Boolean) {
        error = null
        offerFallback = false
        try {
            val active = if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                else SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = active
            listeningChanged(true)
            active.setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    if (recognizer !== active) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    close()
                    if (text.isBlank()) error = "No speech was recognized. Try again."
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
                        error = when (code) {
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
                override fun onEndOfSpeech() { if (recognizer === active) finishing = true }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            active.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            })
        } catch (_: Exception) {
            close()
            if (onDevice && SpeechRecognizer.isRecognitionAvailable(context)) offerFallback = true
            else error = "Dictation is unavailable. Try again or type your message."
        }
    }

    fun chooseService() {
        if (!enabled) return
        error = null
        when {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context) -> start(onDevice = true)
            SpeechRecognizer.isRecognitionAvailable(context) -> offerFallback = true
            else -> error = "Speech recognition is unavailable on this device."
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) chooseService() else error = "Allow microphone access to dictate."
    }
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose { close(); offerFallback = false }
    }

    Column(modifier) {
        if (recognizer == null) {
            IconButton(enabled = enabled, onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    chooseService()
                } else permission.launch(Manifest.permission.RECORD_AUDIO)
            }) {
                Icon(painterResource(R.drawable.ic_mic), "Dictate", Modifier.size(22.dp), tint = colors.muted)
            }
        } else {
            Text(if (finishing) "Transcribing…" else "Listening…", color = colors.muted)
            Row {
                if (!finishing) TextButton(onClick = { finishing = true; recognizer?.stopListening() }) { Text("Stop") }
                TextButton(onClick = ::close) { Text("Cancel") }
            }
        }
        error?.let { Text(it, color = colors.warning) }
    }
    if (offerFallback) AlertDialog(
        onDismissRequest = { offerFallback = false },
        title = { Text("Use Android speech recognition?") },
        text = { Text("On-device dictation is unavailable. Android's speech service may process your audio online.") },
        confirmButton = { TextButton(onClick = { start(onDevice = false) }) { Text("Continue") } },
        dismissButton = { TextButton(onClick = { offerFallback = false }) { Text("Cancel") } },
    )
}
