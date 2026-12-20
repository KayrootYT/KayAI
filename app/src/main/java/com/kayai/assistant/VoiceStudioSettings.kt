package com.kayai.assistant

import android.speech.tts.TextToSpeech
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    val coroutineScope = rememberCoroutineScope()
    var modelDownloadId by remember {
        val savedId = prefs.getLong("kokoro_download_id", -1L)
        mutableStateOf(if (savedId > 0L) savedId else null)
    }
    var modelProgress by remember { mutableStateOf(0) }
    var neuralStatus by remember { mutableStateOf(KayAiNeuralVoice.statusLabel(context)) }
    var neuralPreviewBusy by remember { mutableStateOf(false) }

    LaunchedEffect(modelDownloadId) {
        val id = modelDownloadId ?: return@LaunchedEffect
        while (true) {
            val state = KayAiNeuralVoice.queryDownload(context, id)
            if (state == null) {
                neuralStatus = KayAiNeuralVoice.statusLabel(context)
                break
            }
            modelProgress = state.percent
            when (state.status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    neuralStatus = if (KayAiNeuralVoice.isModelInstalled(context)) "Neural voice model installed successfully." else "Download finished but model file is incomplete. Please retry."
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

    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { result ->
            status = if (result == TextToSpeech.SUCCESS) "KayAI device voice is ready."
            else "Android speech engine is unavailable on this device."
        }
        tts = engine
        onDispose { runCatching { engine.stop(); engine.shutdown() }; tts = null }
    }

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
            Text("KayAI uses Android's installed speech engine for voice output. No third-party voice API or external voice key is used.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            androidx.compose.material3.HorizontalDivider()
            Text("KayAI Neural Voice Engine", fontWeight = FontWeight.SemiBold)
            Text("Kokoro multilingual neural TTS • Hindi + English • on-device after model download. Model size is about 295 MB; first download needs internet. The model is separate from the APK.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Text(neuralStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            if (modelDownloadId != null) {
                LinearProgressIndicator(progress = modelProgress / 100f, modifier = Modifier.fillMaxWidth())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    runCatching {
                        val id = KayAiNeuralVoice.startModelDownload(context)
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
                                KayAiNeuralVoice.speakPreview(context, sample, language == "hindi", speed)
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
                OutlinedButton(onClick = {
                    val engine = tts
                    if (engine == null) {
                        status = "Device speech engine is still starting."
                    } else {
                        val locale = if (language == "hindi") Locale("hi", "IN") else Locale("en", "IN")
                        val languageResult = engine.setLanguage(locale)
                        if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                            status = "Selected language voice data is not installed. Install it in Android Text-to-speech settings."
                        } else {
                            engine.setSpeechRate(speed)
                            val sample = if (language == "hindi") "नमस्ते! मैं KayAI हूँ। बताइए, आज मैं आपकी क्या मदद करूँ?" else "Namaste! Main KayAI hoon. Bataiye, aaj main aapki kya madad karoon?"
                            engine.speak(sample, TextToSpeech.QUEUE_FLUSH, null, "kayai-voice-preview")
                            status = "Playing preview with the voice installed on this device."
                        }
                    }
                }) { Text("Preview device voice") }
            }
            status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
