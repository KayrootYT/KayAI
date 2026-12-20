package com.kayai.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kayai.assistant.security.SecureSecretStore
import kotlinx.coroutines.launch

@Composable
internal fun ElevenLabsVoiceSettings(secrets: SecureSecretStore) {
    var apiKey by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(runCatching { secrets.contains(ElevenLabsVoice.SECRET_NAME) }.getOrDefault(false)) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row {
                Icon(Icons.Outlined.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(" ElevenLabs voice", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                Text(if (saved) "Saved" else "Not set", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                "Live Voice uses this voice for spoken replies when the key and voice are available. Voice: " + ElevenLabsVoice.VOICE_NAME +
                    ". Save the key on this phone, then run Test Hindi voice to verify actual Hindi audio generation. The key is encrypted with Android Keystore and stored only on this phone.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(onClick = {
                runCatching {
                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://elevenlabs.io/app/settings/api-keys"))
                    context.startActivity(intent)
                }.onFailure { status = it.message ?: "Unable to open ElevenLabs." }
            }) { Text("Open ElevenLabs API keys") }
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("ElevenLabs API key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        runCatching { secrets.put(ElevenLabsVoice.SECRET_NAME, apiKey.trim()) }
                            .onSuccess { saved = true; apiKey = ""; status = "ElevenLabs key encrypted and saved on this phone." }
                            .onFailure { status = it.message ?: "Could not save ElevenLabs key." }
                    },
                    enabled = apiKey.isNotBlank() && !busy
                ) { Text("Save securely") }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            status = null
                            try {
                                val candidate = apiKey.trim().ifBlank { secrets.get(ElevenLabsVoice.SECRET_NAME).orEmpty() }
                                check(candidate.isNotBlank()) { "Enter or save your ElevenLabs API key first." }
                                status = ElevenLabsVoice.testConnection(candidate)
                            } catch (failure: Exception) {
                                status = failure.message ?: "ElevenLabs connection test failed."
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && (apiKey.isNotBlank() || saved)
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("Test API")
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            status = "Generating a short Hindi voice sample…"
                            try {
                                val candidate = apiKey.trim().ifBlank { secrets.get(ElevenLabsVoice.SECRET_NAME).orEmpty() }
                                check(candidate.isNotBlank()) { "Enter or save your ElevenLabs API key first." }
                                val sample = withContext(Dispatchers.IO) {
                                    ElevenLabsVoice.synthesize(candidate, "नमस्ते! मैं KayAI हूँ। अब मैं आपसे हिंदी में बात कर सकती हूँ।")
                                }
                                check(sample.size > 1024) { "ElevenLabs returned an unexpectedly small audio file." }
                                status = "Hindi voice synthesis successful. ${sample.size / 1024} KB audio generated using ${ElevenLabsVoice.VOICE_NAME}. This confirms the key, voice ID and Hindi synthesis endpoint work."
                            } catch (failure: Exception) {
                                status = failure.message ?: "Hindi voice synthesis failed. Check the key, voice access and ElevenLabs credits."
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && (apiKey.isNotBlank() || saved)
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("Test Hindi voice")
                }
            }
            if (saved) {
                TextButton(onClick = {
                    runCatching { secrets.remove(ElevenLabsVoice.SECRET_NAME) }
                        .onSuccess { saved = false; status = "ElevenLabs key removed from this phone." }
                        .onFailure { status = it.message ?: "Could not remove key." }
                }) { Text("Remove saved key") }
            }
            status?.let {
                Text(it, color = if (it.startsWith("ElevenLabs account connected") || it.startsWith("ElevenLabs key encrypted")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
