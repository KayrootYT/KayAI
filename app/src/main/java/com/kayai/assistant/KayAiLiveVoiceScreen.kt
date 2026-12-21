package com.kayai.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import java.util.concurrent.atomic.AtomicBoolean

private enum class LiveVoicePhase { READY, LISTENING, THINKING, SPEAKING, ERROR }
private data class LiveVoiceUiState(val phase: LiveVoicePhase = LiveVoicePhase.READY, val transcript: String = "", val response: String = "", val error: String = "")

/** Live Voice intentionally uses neither Android/Google SpeechRecognizer nor any TTS. */
@Composable
internal fun KayAiLiveVoiceScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    var ui by remember { mutableStateOf(LiveVoiceUiState()) }
    val engine = remember { LiveVoiceEngine(context) { ui = it } }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) engine.start() else ui = LiveVoiceUiState(phase = LiveVoicePhase.ERROR, error = "Microphone permission is required for KayAI STT.")
    }
    DisposableEffect(engine) { onDispose { engine.release() } }
    val pulse = rememberInfiniteTransition(label = "live-voice-pulse")
    val pulseScale by pulse.animateFloat(initialValue = 1f, targetValue = if (ui.phase == LiveVoicePhase.LISTENING) 1.10f else 1.02f, animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "voice-orb-scale")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { engine.stop(); onClose() }) { Text("Close") }
            Spacer(Modifier.weight(1f))
            Text("KAYAI STT LAB", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            KayAiAvatar(mood = KayAiAvatarMood.ERROR, modifier = Modifier.size(190.dp))
            Text("KayAI STT is under development", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("Abhi Android/Google SpeechRecognizer aur Kokoro/Indus TTS use nahi ho rahe. Hum KayAI ke apne Hindi-English STT model par focus kar rahe hain.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("STT STATUS", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text("Model: not installed / inference not integrated", style = MaterialTheme.typography.bodyLarge)
                Text("Transcript: " + ui.transcript.ifBlank { "Waiting for KayAI's own STT model." }, style = MaterialTheme.typography.bodyMedium)
                Text("Assistant voice output is disabled during this STT-first phase.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                if (ui.error.isNotBlank()) Text(ui.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) engine.start()
                else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }, modifier = Modifier.weight(1f)) {
                androidx.compose.material3.Icon(Icons.Outlined.Mic, contentDescription = null)
                Text("Check STT")
            }
            OutlinedButton(onClick = { engine.stop() }, modifier = Modifier.weight(1f)) {
                androidx.compose.material3.Icon(Icons.Outlined.Stop, contentDescription = null)
                Text("Stop")
            }
        }
    }
}

private class LiveVoiceEngine(private val context: Context, private val onState: (LiveVoiceUiState) -> Unit) {
    private val released = AtomicBoolean(false)
    fun start() {
        if (released.get()) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onState(LiveVoiceUiState(phase = LiveVoicePhase.ERROR, error = "Microphone permission is not enabled."))
            return
        }
        onState(LiveVoiceUiState(phase = LiveVoicePhase.ERROR, error = "KayAI's own STT model is not ready yet. No system speech-recognition fallback is enabled."))
    }
    fun stop() { if (!released.get()) onState(LiveVoiceUiState(phase = LiveVoicePhase.READY)) }
    fun release() { released.set(true) }
}
