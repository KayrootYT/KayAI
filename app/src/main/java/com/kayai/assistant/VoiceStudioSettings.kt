package com.kayai.assistant

import android.media.MediaPlayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kayai.assistant.security.SecureSecretStore
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object KayAiVoiceProfile {
    const val PREFS = "kayai_voice_studio"
    const val MODE = "mode"
    const val LANGUAGE = "language"
    const val PERSONALITY = "personality"
    const val VOICE_ID = "elevenlabs_voice_id"
    const val SPEED = "speed"
    const val DEFAULT_PERSONALITY = "Pyaari, chulbuli, thodi shararti aur natural raho. Kabhi-kabhi halki masti karo, lekin serious ya sensitive baaton par samajhdaar, respectful aur shaant raho. User ki baat dhyan se suno; overacting ya forced jokes mat karo."
}

private val voiceModes = listOf(
    "CHULBULI" to "Chulbuli",
    "SWEET" to "Sweet",
    "CALM" to "Calm",
    "ENERGETIC" to "Energetic",
    "PROFESSIONAL" to "Professional",
    "CUSTOM" to "Custom"
)

@Composable
internal fun VoiceStudioSettings() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(KayAiVoiceProfile.PREFS, android.content.Context.MODE_PRIVATE) }
    val secrets = remember { SecureSecretStore(context) }
    var mode by remember { mutableStateOf(prefs.getString(KayAiVoiceProfile.MODE, "CHULBULI") ?: "CHULBULI") }
    var language by remember { mutableStateOf(prefs.getString(KayAiVoiceProfile.LANGUAGE, "hinglish") ?: "hinglish") }
    var personality by remember { mutableStateOf(prefs.getString(KayAiVoiceProfile.PERSONALITY, KayAiVoiceProfile.DEFAULT_PERSONALITY) ?: KayAiVoiceProfile.DEFAULT_PERSONALITY) }
    var voiceId by remember { mutableStateOf(prefs.getString(KayAiVoiceProfile.VOICE_ID, ElevenLabsVoice.VOICE_ID) ?: ElevenLabsVoice.VOICE_ID) }
    var speed by remember { mutableStateOf(prefs.getFloat(KayAiVoiceProfile.SPEED, 1f)) }
    var menuOpen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var sampleFile by remember { mutableStateOf<File?>(null) }
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        onDispose {
            runCatching { player?.release() }
            player = null
            sampleFile?.delete()
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Icon(Icons.Outlined.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(" KayAI Voice Studio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text("Create KayAI's own speaking style. Character and language settings guide AI replies; the selected ElevenLabs voice controls the actual vocal sound.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)

            Text("Voice character", fontWeight = FontWeight.SemiBold)
            androidx.compose.material3.Box {
                OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(voiceModes.firstOrNull { it.first == mode }?.second ?: "Chulbuli")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    voiceModes.forEach { item ->
                        DropdownMenuItem(text = { Text(item.second) }, onClick = { mode = item.first; menuOpen = false })
                    }
                }
            }
            Text(
                when (mode) {
                    "SWEET" -> "Soft, sweet and caring."
                    "CALM" -> "Peaceful, patient and soothing."
                    "ENERGETIC" -> "Lively, expressive and upbeat."
                    "PROFESSIONAL" -> "Clear, mature and focused."
                    "CUSTOM" -> "Use your own personality instructions."
                    else -> "Natural, cute, playful Hinglish with light teasing; serious when needed."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )

            Text("Conversation language", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("hinglish" to "Hinglish", "hindi" to "Hindi", "adaptive" to "Auto").forEach { item ->
                    OutlinedButton(onClick = { language = item.first }) {
                        Text(if (language == item.first) "✓ " + item.second else item.second)
                    }
                }
            }

            OutlinedTextField(
                value = personality,
                onValueChange = { personality = it.take(2_000) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Your personality instructions") },
                supportingText = { Text("Saved locally and included in Live Voice AI requests.") },
                minLines = 3,
                maxLines = 6
            )

            Text("Actual voice provider: ElevenLabs", fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = voiceId,
                onValueChange = { voiceId = it.trim().take(80) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("ElevenLabs Voice ID") },
                supportingText = { Text("Current default is Shivani candidate. You can replace it with a voice ID from your ElevenLabs account.") },
                singleLine = true
            )
            Text("Speaking speed: ${String.format(java.util.Locale.US, "%.2f", speed)}×")
            Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.7f..1.2f)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        prefs.edit()
                            .putString(KayAiVoiceProfile.MODE, mode)
                            .putString(KayAiVoiceProfile.LANGUAGE, language)
                            .putString(KayAiVoiceProfile.PERSONALITY, personality.trim())
                            .putString(KayAiVoiceProfile.VOICE_ID, voiceId.trim())
                            .putFloat(KayAiVoiceProfile.SPEED, speed)
                            .apply()
                        status = "Voice character saved. Live Voice will use these settings in its next conversation."
                    },
                    enabled = personality.isNotBlank() && voiceId.matches(Regex("[A-Za-z0-9_-]{5,80}"))
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("Save character")
                }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            status = "Generating and playing a Hindi-Hinglish sample…"
                            try {
                                val key = secrets.get(ElevenLabsVoice.SECRET_NAME)
                                    ?: error("Save your ElevenLabs API key in Settings first.")
                                val audio = ElevenLabsVoice.synthesize(
                                    key,
                                    "अरे वाह! Hello ji, main KayAI hoon. बताओ, आज क्या नया और मज़ेदार करना है?",
                                    voiceId.trim(),
                                    speed.toDouble()
                                )
                                val file = withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    File(context.cacheDir, "kayai-voice-preview-${System.currentTimeMillis()}.mp3").apply { writeBytes(audio) }
                                }
                                player?.release()
                                sampleFile?.delete()
                                sampleFile = file
                                player = MediaPlayer().apply {
                                    setDataSource(file.absolutePath)
                                    setOnCompletionListener { mp -> runCatching { mp.release() }; if (player === mp) player = null; sampleFile?.delete(); sampleFile = null }
                                    setOnErrorListener { mp, _, _ -> runCatching { mp.release() }; if (player === mp) player = null; sampleFile?.delete(); sampleFile = null; status = "Audio playback failed on this device."; true }
                                    prepare()
                                    start()
                                }
                                status = "Playing sample using voice ID $voiceId."
                            } catch (failure: Exception) {
                                status = failure.message ?: "Could not generate voice preview."
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && voiceId.matches(Regex("[A-Za-z0-9_-]{5,80}")) && secrets.contains(ElevenLabsVoice.SECRET_NAME)
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                        Text(" Play sample")
                    }
                }
            }
            status?.let { Text(it, color = if (it.startsWith("Voice character saved") || it.startsWith("Playing sample")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
