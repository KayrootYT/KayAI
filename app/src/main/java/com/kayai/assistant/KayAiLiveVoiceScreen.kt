package com.kayai.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.kayai.assistant.voice.KayAiSttEngine
import com.kayai.assistant.voice.KayAiSttModel
import com.kayai.assistant.voice.KayAiSttModelManager
import com.kayai.assistant.voice.LocalVoiceLearningStore
import com.kayai.assistant.voice.SttSampleRecorder
import java.util.concurrent.Executors

private data class LiveVoiceUiState(
    val transcript: String = "",
    val status: String = "Choose and download an offline speech model to begin.",
    val error: String = "",
)

/**
 * Offline STT validation screen. The selected model is downloaded once and inference
 * runs locally through sherpa-onnx; captured audio and transcripts are not uploaded.
 */
@Composable
internal fun KayAiLiveVoiceScreen(onClose: () -> Unit, onSendToChat: (String) -> Unit) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("kayai_stt_runtime", android.content.Context.MODE_PRIVATE) }
    var selectedId by remember {
        mutableStateOf(preferences.getString("selected_model", KayAiSttModel.HINGLISH_SWIFT.id) ?: KayAiSttModel.HINGLISH_SWIFT.id)
    }
    val selectedModel = KayAiSttModel.values().firstOrNull { it.id == selectedId } ?: KayAiSttModel.HINGLISH_SWIFT
    val manager = remember { KayAiSttModelManager(context) }
    val learningStore = remember { LocalVoiceLearningStore(context) }
    val recorder = remember { SttSampleRecorder(context) }
    val worker = remember { Executors.newSingleThreadExecutor() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var modelMenuOpen by remember { mutableStateOf(false) }
    var installed by remember(selectedModel) { mutableStateOf(manager.isInstalled(selectedModel)) }
    var busy by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var progressKnown by remember { mutableStateOf(false) }
    var ui by remember { mutableStateOf(LiveVoiceUiState()) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            runCatching { recorder.start(); recording = true; ui = ui.copy(error = "", status = "Listening… speak clearly, then tap Stop to transcribe on-device.") }
                .onFailure { ui = ui.copy(error = it.message ?: "Could not start microphone capture.") }
        } else ui = ui.copy(error = "Microphone permission is required for offline KayAI STT.")
    }

    DisposableEffect(recorder, worker) {
        onDispose {
            recorder.cancel()
            worker.shutdownNow()
        }
    }

    fun downloadSelectedModel() {
        if (busy || installed) return
        busy = true
        progress = 0f
        progressKnown = false
        ui = ui.copy(error = "", status = "Downloading ${selectedModel.title} (${selectedModel.estimatedSizeLabel})…")
        val modelToDownload = selectedModel
        worker.execute {
            try {
                manager.download(modelToDownload) { done, total ->
                    mainHandler.post {
                        if (total > 0L) {
                            progressKnown = true
                            progress = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            ui = ui.copy(status = "Downloading ${modelToDownload.title}: ${done / (1024 * 1024)} MB")
                        } else {
                            ui = ui.copy(status = "Downloading ${modelToDownload.title}: ${done / (1024 * 1024)} MB")
                        }
                    }
                }
                mainHandler.post {
                    installed = manager.isInstalled(modelToDownload)
                    busy = false
                    progress = 1f
                    ui = ui.copy(status = if (installed) "Model installed. Offline inference is ready." else "Model download did not complete.")
                }
            } catch (t: Throwable) {
                mainHandler.post {
                    busy = false
                    ui = ui.copy(error = t.message ?: "Model download failed.", status = "Download stopped. You can retry when connected.")
                }
            }
        }
    }

    fun startRecording() {
        if (busy || !installed || recording) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            runCatching {
                recorder.start()
                recording = true
                ui = ui.copy(error = "", status = "Listening… audio stays on this phone. Tap Stop to run STT.")
            }.onFailure { ui = ui.copy(error = it.message ?: "Could not start microphone capture.") }
        } else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun stopAndTranscribe() {
        if (!recording || busy) return
        recording = false
        busy = true
        ui = ui.copy(error = "", status = "Preparing audio for local transcription…")
        val wav = runCatching { recorder.stop() }.getOrElse {
            busy = false
            ui = ui.copy(error = it.message ?: "Could not finish microphone recording.")
            return
        }
        val modelToUse = selectedModel
        worker.execute {
            try {
                val text = KayAiSttEngine(manager, modelToUse).transcribeWav(wav)
                val cleanTranscript = text.trim()
                val autoSaved = cleanTranscript.isNotBlank() && learningStore.isAutoLearningEnabled()
                if (autoSaved) learningStore.recordApprovedTranscript(cleanTranscript)
                mainHandler.post {
                    busy = false
                    ui = ui.copy(
                        transcript = cleanTranscript.ifBlank { "(No speech detected. Try speaking closer to the microphone.)" },
                        status = if (autoSaved) "Transcription complete • saved to your local opt-in learning examples" else "Transcription complete • on-device • auto-learning ${if (learningStore.isAutoLearningEnabled()) "enabled but no transcript was detected" else "off"}",
                    )
                }
            } catch (t: Throwable) {
                mainHandler.post {
                    busy = false
                    ui = ui.copy(error = t.message ?: "Offline STT inference failed.", status = "Transcription failed.")
                }
            } finally {
                wav.delete()
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { recorder.cancel(); onClose() }) { Text("Close") }
            Spacer(Modifier.weight(1f))
            Text("KAYAI OFFLINE STT", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            KayAiAvatar(mood = if (recording) KayAiAvatarMood.THINKING else KayAiAvatarMood.IDLE, modifier = Modifier.size(150.dp))
            Text("KayAI Hindi + Hinglish STT", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("Speech is processed locally on your phone. First download the model; after that transcription works offline.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SELECT SPEECH MODEL", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                androidx.compose.foundation.layout.Box {
                    OutlinedButton(onClick = { if (!busy && !recording) modelMenuOpen = true }, modifier = Modifier.fillMaxWidth(), enabled = !busy && !recording) {
                        Text("${selectedModel.title} · ${selectedModel.estimatedSizeLabel}")
                    }
                    DropdownMenu(expanded = modelMenuOpen, onDismissRequest = { modelMenuOpen = false }) {
                        KayAiSttModel.values().forEach { model ->
                            DropdownMenuItem(
                                text = { Text("${model.title} · ${model.estimatedSizeLabel}") },
                                onClick = {
                                    selectedId = model.id
                                    preferences.edit().putString("selected_model", model.id).apply()
                                    modelMenuOpen = false
                                    installed = manager.isInstalled(model)
                                    progress = 0f
                                    ui = ui.copy(error = "", status = if (installed) "Selected model is installed and ready." else "Download the selected model before recording.")
                                },
                            )
                        }
                    }
                }
                Text(
                    if (installed) "Model files verified in private app storage." else "Model not installed • one-time download required • no model included in APK",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (busy && progressKnown) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                if (!installed) {
                    Button(onClick = { downloadSelectedModel() }, enabled = !busy && !recording, modifier = Modifier.fillMaxWidth()) {
                        Text(if (busy) "Downloading…" else "Download selected model")
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { startRecording() }, enabled = !busy && !recording, modifier = Modifier.weight(1f)) {
                            androidx.compose.material3.Icon(Icons.Outlined.Mic, contentDescription = null)
                            Text("Record")
                        }
                        OutlinedButton(onClick = { stopAndTranscribe() }, enabled = recording && !busy, modifier = Modifier.weight(1f)) {
                            androidx.compose.material3.Icon(Icons.Outlined.Stop, contentDescription = null)
                            Text("Stop + STT")
                        }
                    }
                    TextButton(
                        onClick = {
                            if (!busy && !recording) {
                                manager.delete(selectedModel)
                                installed = false
                                ui = ui.copy(status = "Selected model removed from this phone.")
                            }
                        },
                        enabled = !busy && !recording,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Delete downloaded model") }
                }
                Text(ui.status, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                if (ui.error.isNotBlank()) Text(ui.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("TRANSCRIPT", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(ui.transcript.ifBlank { "Your recognized Hindi / Hinglish / English words will appear here." }, style = MaterialTheme.typography.bodyLarge)
                if (ui.transcript.isNotBlank() && !ui.transcript.startsWith("(No speech detected")) {
                    Button(onClick = { onSendToChat(ui.transcript) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Ask KayAI about this transcript")
                    }
                }
                Text("Auto-learning is controlled in Settings → Voice Studio. When enabled, recognized transcripts are saved locally on this device; audio is not added by this switch.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(
            "Model credits: AI4Bharat IndicConformer (MIT), NVIDIA NeMo FastConformer (CC-BY-4.0), Oriserve Hinglish Swift (Apache-2.0), sherpa-onnx runtime (Apache-2.0).",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "Current stage: offline utterance transcription after Stop. Continuous streaming, VAD, interruption and wake-word handling are later voice-engine phases.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
