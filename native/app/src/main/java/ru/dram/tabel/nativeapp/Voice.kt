package ru.dram.tabel.nativeapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

private class Listener(val finish: (String?) -> Unit) : RecognitionListener {
    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit
    override fun onPartialResults(partialResults: Bundle?) = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
    override fun onError(error: Int) = finish(null)
    override fun onResults(results: Bundle?) =
        finish(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
}

private fun Context.voiceError() {
    Toast.makeText(this, "Голосовой поиск недоступен. Введите название вручную.", Toast.LENGTH_LONG).show()
}

@Composable
internal fun Voice(result: (String) -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val context = LocalContext.current
    var voice by remember { mutableStateOf<SpeechRecognizer?>(null) }
    DisposableEffect(context) { onDispose { voice?.destroy() } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) {
            runCatching {
                voice = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                voice?.setRecognitionListener(
                    Listener {
                        voice?.destroy()
                        voice = null
                        if (it == null) context.voiceError() else result(it)
                    }
                )
                voice?.startListening(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                )
            }.onFailure {
                voice?.destroy()
                voice = null
                context.voiceError()
            }
        } else {
            context.voiceError()
        }
    }
    TextButton(onClick = {
        if (voice != null) {
            voice?.destroy()
            voice = null
        } else if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            context.voiceError()
        }
    }) { Text(if (voice == null) "Голос" else "Стоп") }
}
