package com.kayai.assistant

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.app.DownloadManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.kayai.assistant.voice.KayAiNeuralVoice
import com.kayai.assistant.voice.LocalVoiceLearningStore

private object KayAiVoiceProfile {
    const val PREFS = "kayai_voice_studio"
    const val MODE = "mode"
    const val LANGUAGE = "language"
    const val PERSONALITY = "personality"
    const val SPEED = "speed"
    const val DEFAULT_PERSONALITY = "Pyaari, chulbuli, thodi shararti aur natural raho. Kabhi-kabhi halki masti karo, lekin serious ya sensitive baaton par samajhdaar, respectful aur shaant raho. User ki baat dhyan se suno; overacting ya forced jokes mat karo."
}

private val voiceModes = listOf(
    "CHULBULI" to "Chulbuli", "SWEET" to "Sweet", "CALM" to "Calm",
    "ENERGETIC" to "Energetic", "PROFESSIONAL" to "Professional", "CUSTOM" to "Custom"
)

@Composable
internal fun VoiceStudioSettings() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(KayAiVoiceProfile.PREFS, android.content.Context.MODE_PRIVATE) }
    var mode by remember { mutableStateOf(prefs.getString(KayAiVoiceProfile.MODE, "CHULBULI") ?: "CHULBULI") }
    var language by remember { mutableStateOf(prefs.getString(KayAiVoiceProfile.LANGUAGE, "hinglish") ?: "hinglish") }
    var personality by remember { mutableStateOf(prefs.getString(KayAiVoiceProfile.PERSONALITY, KayAiVoiceProfile.DEFAULT_PERSONALITY) ?: KayAiVoiceProfile.DEFAULT_PERSONALITY) }
    var speed by remember { mutableStateOf(prefs.getFloat(KayAiVoiceProfile.SPEED, 1f)) }
    var menuOpen by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()
    var modelDownloadId by remember {
        val savedId = prefs.getLong("kokoro_download_id", -1L)
        mutableStateOf(if (savedId > 0L) savedId else null)
    }
    var modelProgress by remember { mutableStateOf(0) }
    var modelVariant by remember { mutableStateOf(KayAiNeuralVoice.selectedVariant(context)) }
    var neuralStatus by remember { mutableStateOf(KayAiNeuralVoice.statusLabel(context, modelVariant)) }
    var neuralPreviewBusy by remember { mutableStateOf(false) }
    val learningStore = remember { LocalVoiceLearningStore(context) }
    var autoLearning by remember { mutableStateOf(learningStore.isAutoLearningEnabled()) }
    var trainingSamples by remember { mutableStateOf(learningStore.listSamples()) }
    var learningStatus by remember { mutableStateOf<String?>(null) }
    val samplePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { learningStore.importSample(uri) }
                .onSuccess { trainingSamples = learningStore.listSamples(); learningStatus = "Sample copied into KayAI's private local training folder." }
                .onFailure { learningStatus = it.message ?: "Could not import this sample." }
        }
    }

    LaunchedEffect(modelDownloadId) {
        val id = modelDownloadId ?: return@LaunchedEffect
        while (true) {
            val state = KayAiNeuralVoice.queryDownload(context, id)
            if (state == null) {
                neuralStatus = KayAiNeuralVoice.statusLabel(context, modelVariant)
                break
            }
            modelProgress = state.percent
            when (state.status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    neuralStatus = if (KayAiNeuralVoice.isModelInstalled(context, modelVariant)) "Neural voice model installed successfully." else "Download finished but model file is incomplete. Please retry."
                    prefs.edit().remove("kokoro_download_id").apply()
                    modelDownloadId = null
                    break
                }
                DownloadManager.STATUS_FAILED -> {
                    neuralStatus = "Model download failed (code " + state.reason + "). Please retry."
                    prefs.edit().remove("kokoro_download_id").apply()
                    modelDownloadId = null
                    break
                }
                else -> {
                    neuralStatus = "Downloading Kokoro neural voice model: " + state.percent + "%"
                    delay(900)
                }
            }
        }
    }


    // Stage the new Hindi/Hinglish model without switching production speech before its driver is verified.
    IndusPocketTtsAssetsCard()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row {
                Icon(Icons.Outlined.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(" KayAI Voice Studio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text("KayAI production voice uses its own on-device neural speech runtime. Android / Google Text-to-Speech is not used as a fallback.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            androidx.compose.material3.HorizontalDivider()
            Text("Legacy Kokoro Engine (temporary)", fontWeight = FontWeight.SemiBold)
            Text("Existing Kokoro engine remains active until Indus ONNX inference is implemented and verified on this phone. Do not remove its runtime yet, or Live Voice would lose speech output.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Text("Processing mode", fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    modelVariant = KayAiNeuralVoice.ModelVariant.GPU
                    KayAiNeuralVoice.setSelectedVariant(context, modelVariant)
                    neuralStatus = KayAiNeuralVoice.statusLabel(context, modelVariant)
                }, enabled = modelVariant != KayAiNeuralVoice.ModelVariant.GPU && modelDownloadId == null) {
                    Text(if (modelVariant == KayAiNeuralVoice.ModelVariant.GPU) "✓ GPU · lower RAM" else "GPU · lower RAM")
                }
                OutlinedButton(onClick = {
                    modelVariant = KayAiNeuralVoice.ModelVariant.CPU
                    KayAiNeuralVoice.setSelectedVariant(context, modelVariant)
                    neuralStatus = KayAiNeuralVoice.statusLabel(context, modelVariant)
                }, enabled = modelVariant != KayAiNeuralVoice.ModelVariant.CPU && modelDownloadId == null) {
                    Text(if (modelVariant == KayAiNeuralVoice.ModelVariant.CPU) "✓ CPU fallback" else "CPU fallback")
                }
            }
            Text(
                if (modelVariant == KayAiNeuralVoice.ModelVariant.GPU)
                    "GPU mode uses about 0.35–0.5 GB peak RAM on tested supported devices. If GPU graph compilation fails, switch to CPU fallback."
                else
                    "CPU-compatible mode avoids GPU delegate compilation but can use about 0.7–0.95 GB peak RAM and may be slower. Close heavy apps before testing.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
            )
            Text(neuralStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            if (modelDownloadId != null) {
                LinearProgressIndicator(progress = modelProgress / 100f, modifier = Modifier.fillMaxWidth())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    runCatching {
                        val id = KayAiNeuralVoice.startModelDownload(context, modelVariant)
                        modelDownloadId = id
                        modelProgress = 0
                        prefs.edit().putLong("kokoro_download_id", id).apply()
                        neuralStatus = "Download queued. Android will show download progress."
                    }.onFailure { neuralStatus = it.message ?: "Could not start model download." }
                }, enabled = modelDownloadId == null && !KayAiNeuralVoice.isModelInstalled(context)) {
                    Text(if (KayAiNeuralVoice.isModelInstalled(context)) "Model installed" else "Download neural model")
                }
                OutlinedButton(onClick = {
                    if (!KayAiNeuralVoice.isModelInstalled(context)) {
                        neuralStatus = "Download the neural model before testing."
                    } else if (!neuralPreviewBusy) {
                        neuralPreviewBusy = true
                        neuralStatus = "Generating neural voice preview on this phone…"
                        coroutineScope.launch {
                            try {
                                val sample = if (language == "hindi") "नमस्ते! मैं KayAI हूँ। बताइए, आज मैं आपकी क्या मदद कर सकती हूँ?" else "Namaste! Main KayAI hoon. Aaj kya help chahiye? Chalo, shuru karte hain!"
                                KayAiNeuralVoice.speakPreview(context, sample, language == "hindi", speed, modelVariant)
                                neuralStatus = "Neural voice preview completed."
                            } catch (failure: Exception) {
                                neuralStatus = "Neural preview error: " + (failure.message ?: "unknown error")
                            } finally {
                                neuralPreviewBusy = false
                            }
                        }
                    }
                }, enabled = KayAiNeuralVoice.isModelInstalled(context) && !neuralPreviewBusy) {
                    Text(if (neuralPreviewBusy) "Playing…" else "Test neural voice")
                }
            }
            androidx.compose.material3.HorizontalDivider()
            Text("KayAI Voice Learning", fontWeight = FontWeight.SemiBold)
            Text("Optional local adaptation: when enabled, KayAI saves your recognized speech transcripts on this phone and uses them to mirror your Hindi-English mix and conversational wording. Raw microphone recordings are not captured automatically.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Learn from my conversations", fontWeight = FontWeight.Medium)
                    Text(if (autoLearning) "On • transcript examples stay on this phone" else "Off • no automatic examples are saved", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
                Switch(checked = autoLearning, onCheckedChange = {
                    autoLearning = it
                    learningStore.setAutoLearningEnabled(it)
                    learningStatus = if (it) "Local transcript learning enabled." else "Automatic learning paused."
                })
            }
            Text("Local examples: " + learningStore.learnedTranscriptCount() + " • Imported audio/video: " + trainingSamples.size, style = MaterialTheme.typography.bodySmall)
            Text("Imported files are kept privately in the app's no-backup folder. Audio/video imports are training material only; they do not change Kokoro model weights yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { samplePicker.launch(arrayOf("audio/*", "video/*")) }) {
                    Text("Import audio / video")
                }
                TextButton(onClick = {
                    learningStore.clearAll()
                    trainingSamples = emptyList()
                    learningStatus = "Local voice-learning data cleared."
                }, enabled = trainingSamples.isNotEmpty() || learningStore.learnedTranscriptCount() > 0) { Text("Clear data") }
            }
            trainingSamples.take(4).forEach { sample ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(sample.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    TextButton(onClick = {
                        runCatching { learningStore.deleteSample(sample.name) }
                            .onSuccess { trainingSamples = learningStore.listSamples(); learningStatus = "Sample deleted." }
                            .onFailure { learningStatus = it.message ?: "Could not delete sample." }
                    }) { Text("Remove") }
                }
            }
            learningStatus?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            androidx.compose.material3.HorizontalDivider()
            Text("Voice character", fontWeight = FontWeight.SemiBold)
            androidx.compose.foundation.layout.Box {
                OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(voiceModes.firstOrNull { it.first == mode }?.second ?: "Chulbuli")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    voiceModes.forEach { item ->
                        DropdownMenuItem(text = { Text(item.second) }, onClick = { mode = item.first; menuOpen = false })
                    }
                }
            }
            Text("Conversation language", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("hinglish" to "Hinglish", "hindi" to "Hindi", "adaptive" to "Auto").forEach { item ->
                    OutlinedButton(onClick = { language = item.first }) {
                        Text(if (language == item.first) "✓ " + item.second else item.second)
                    }
                }
            }
            OutlinedTextField(
                value = personality, onValueChange = { personality = it.take(2000) },
                modifier = Modifier.fillMaxWidth(), label = { Text("Your personality instructions") },
                supportingText = { Text("Used by KayAI's conversation engine.") }, minLines = 3, maxLines = 6
            )
            Text("Speaking speed: ${String.format(Locale.US, "%.2f", speed)}×")
            Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.7f..1.2f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        prefs.edit().putString(KayAiVoiceProfile.MODE, mode)
                            .putString(KayAiVoiceProfile.LANGUAGE, language)
                            .putString(KayAiVoiceProfile.PERSONALITY, personality.trim())
                            .putFloat(KayAiVoiceProfile.SPEED, speed).apply()
                        status = "KayAI voice character saved on this phone."
                    }, enabled = personality.isNotBlank()
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("Save character")
                }

            }
            status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
