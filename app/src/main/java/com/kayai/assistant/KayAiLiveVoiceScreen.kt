package com.kayai.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.kayai.assistant.ai.FeatureAiService
import com.kayai.assistant.ai.GeminiTurn
import com.kayai.assistant.data.ChatStore
import com.kayai.assistant.data.StoredMessage
import com.kayai.assistant.voice.KayAiNeuralVoice
import com.kayai.assistant.voice.LocalVoiceLearningStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private enum class LiveVoicePhase { READY, LISTENING, THINKING, SPEAKING, ERROR }

private data class LiveVoiceUiState(
    val phase: LiveVoicePhase = LiveVoicePhase.READY,
    val transcript: String = "",
    val response: String = "",
    val error: String = ""
)

@Composable
internal fun KayAiLiveVoiceScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    var ui by remember { mutableStateOf(LiveVoiceUiState()) }
    val engine = remember {
        LiveVoiceEngine(context) { next -> ui = next }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) engine.start() else ui = LiveVoiceUiState(
            phase = LiveVoicePhase.ERROR,
            error = "Microphone access is required for Live Voice. You can enable it in Android Settings."
        )
    }

    DisposableEffect(engine) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            engine.start()
        }
        onDispose { engine.release() }
    }

    val pulse = rememberInfiniteTransition(label = "live-voice-pulse")
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (ui.phase == LiveVoicePhase.LISTENING || ui.phase == LiveVoicePhase.SPEAKING) 1.10f else 1.02f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "voice-orb-scale"
    )

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { engine.stop(); onClose() }) { Text("Close") }
            Spacer(Modifier.weight(1f))
            Text("KAYAI LIVE", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            KayAiAvatar(
                mood = when (ui.phase) {
                    LiveVoicePhase.LISTENING -> KayAiAvatarMood.LISTENING
                    LiveVoicePhase.THINKING -> KayAiAvatarMood.THINKING
                    LiveVoicePhase.SPEAKING -> KayAiAvatarMood.SPEAKING
                    LiveVoicePhase.ERROR -> KayAiAvatarMood.ERROR
                    LiveVoicePhase.READY -> KayAiAvatarMood.IDLE
                },
                modifier = Modifier.size(190.dp)
            )
            Text(
                when (ui.phase) {
                    LiveVoicePhase.READY -> "Ready to talk"
                    LiveVoicePhase.LISTENING -> "Listening…"
                    LiveVoicePhase.THINKING -> "KayAI is thinking…"
                    LiveVoicePhase.SPEAKING -> "KayAI is speaking"
                    LiveVoicePhase.ERROR -> "Voice needs attention"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Bolo, main sun rahi hoon. बोलते समय “रुको” या “मेरी बात सुनो” कहकर मुझे बीच में रोक सकते हो.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("YOU", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(ui.transcript.ifBlank { "Your spoken words will appear here." }, style = MaterialTheme.typography.bodyLarge)
                Text("KAYAI", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(ui.response.ifBlank { "Your voice conversation will appear here." }, style = MaterialTheme.typography.bodyLarge)
                if (ui.error.isNotBlank()) Text(ui.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        engine.interruptAndListen()
                    } else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.Mic, contentDescription = null)
                Text(if (ui.phase == LiveVoicePhase.SPEAKING) "Interrupt" else "Talk")
            }
            OutlinedButton(onClick = { engine.stop() }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Stop, contentDescription = null)
                Text("End session")
            }
        }
    }
}

private class LiveVoiceEngine(
    private val context: Context,
    private val onState: (LiveVoiceUiState) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val released = AtomicBoolean(false)
    private val history = mutableListOf<GeminiTurn>()
    private val chatStore = ChatStore(context)
    private var recognizer: SpeechRecognizer? = null
    private var started = false
    private var listening = false
    private var waitingForAnswer = false
    private var isSpeaking = false
    private var latestTranscript = ""
    private var latestResponse = ""
    private var answerJob: Job? = null
    private var neuralSpeechJob: Job? = null
    // Fences off late network/TTS completions after an interrupt or newer user turn.
    private var turnGeneration: Long = 0L

    fun start() {
        if (released.get() || started) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onState(LiveVoiceUiState(phase = LiveVoicePhase.ERROR, error = "Microphone permission is not enabled."))
            return
        }
        started = true
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onState(LiveVoiceUiState(phase = LiveVoicePhase.ERROR, error = "Speech recognition is unavailable on this device."))
            return
        }
        if (!KayAiNeuralVoice.isModelInstalled(context)) {
            onState(LiveVoiceUiState(phase = LiveVoicePhase.ERROR, error = "KayAI neural voice model is not installed. Open Voice Studio and download it; Google/device voice is disabled."))
            return
        }
        ensureRecognizer()
        onState(LiveVoiceUiState(phase = LiveVoicePhase.LISTENING))
        startListening()
    }

    private fun ensureRecognizer() {
        if (recognizer != null) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).also { speech ->
            speech.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    listening = true
                    if (!isSpeaking) onState(LiveVoiceUiState(LiveVoicePhase.LISTENING, latestTranscript, latestResponse))
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { listening = false }
                override fun onError(error: Int) {
                    listening = false
                    if (!started || released.get() || waitingForAnswer) return
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        started = false
                        onState(LiveVoiceUiState(LiveVoicePhase.ERROR, latestTranscript, latestResponse, "Microphone permission was revoked."))
                    } else {
                        handler.postDelayed({ if (started && !waitingForAnswer) startListening() }, 700)
                    }
                }
                override fun onResults(results: Bundle?) {
                    listening = false
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                    if (text.isNotBlank()) {
                        if (isStopCommand(text)) {
                            interruptAndListen()
                        } else {
                            if (isSpeaking) stopCurrentSpeech()
                            answer(text)
                        }
                    } else if (started) handler.postDelayed({ startListening() }, 300)
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (partial.isNotBlank()) {
                        if (isSpeaking && isStopCommand(partial)) {
                            interruptAndListen()
                        } else if (!isSpeaking) {
                            latestTranscript = partial
                            onState(LiveVoiceUiState(LiveVoicePhase.LISTENING, partial, latestResponse))
                        }
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    private fun startListening() {
        if (!started || released.get() || waitingForAnswer || listening) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        ensureRecognizer()
        val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN")
            if (Build.VERSION.SDK_INT >= 34) {
                putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true)
                putStringArrayListExtra("android.speech.extra.LANGUAGE_DETECTION_ALLOWED_LANGUAGES", arrayListOf("en-IN", "hi-IN"))
            }
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        runCatching { recognizer?.startListening(request) }.onFailure {
            onState(LiveVoiceUiState(LiveVoicePhase.ERROR, latestTranscript, latestResponse, it.message ?: "Could not start microphone."))
        }
    }

    private fun answer(text: String) {
        if (!started || waitingForAnswer) return
        // Transcript-based style learning is opt-in and remains in the app-private folder.
        runCatching { LocalVoiceLearningStore(context).recordApprovedTranscript(text) }
        val turnId = ++turnGeneration
        waitingForAnswer = true
        latestTranscript = text
        chatStore.append(StoredMessage(System.currentTimeMillis(), text, true, System.currentTimeMillis()))
        onState(LiveVoiceUiState(LiveVoicePhase.THINKING, text, latestResponse))
        val phoneAction = PhoneActionDispatcher.execute(context, text)
        if (phoneAction.handled) {
            latestResponse = phoneAction.message
            chatStore.append(StoredMessage(System.currentTimeMillis(), phoneAction.message, false, System.currentTimeMillis()))
            history += GeminiTurn("user", text)
            history += GeminiTurn("model", phoneAction.message)
            waitingForAnswer = false
            if (KayAiNeuralVoice.isModelInstalled(context)) {
                speakReply(phoneAction.message, turnId)
            } else {
                onState(LiveVoiceUiState(LiveVoicePhase.LISTENING, latestTranscript, latestResponse))
                startListening()
            }
            return
        }
        history += GeminiTurn("user", text)
        answerJob?.cancel()
        answerJob = scope.launch {
            try {
                val response = FeatureAiService.generateConversationResponse(context, history.toList())
                if (turnId != turnGeneration || !started || released.get()) return@launch
                latestResponse = response
                chatStore.append(StoredMessage(System.currentTimeMillis(), response, false, System.currentTimeMillis()))
                history += GeminiTurn("model", response)
                waitingForAnswer = false
                if (started && KayAiNeuralVoice.isModelInstalled(context)) {
                    speakReply(response, turnId)
                } else if (started) {
                    onState(LiveVoiceUiState(LiveVoicePhase.LISTENING, latestTranscript, latestResponse))
                    startListening()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                waitingForAnswer = false
                onState(LiveVoiceUiState(LiveVoicePhase.ERROR, latestTranscript, latestResponse, failure.message ?: "KayAI could not answer. Check your AI provider in Settings."))
                handler.postDelayed({ if (started) startListening() }, 1600)
            }
        }
    }

    private fun speakReply(message: String, turnId: Long) {
        if (!started || released.get() || turnId != turnGeneration || message.isBlank()) return
        isSpeaking = true
        onState(LiveVoiceUiState(LiveVoicePhase.SPEAKING, latestTranscript, latestResponse))
        if (KayAiNeuralVoice.isModelInstalled(context)) {
            neuralSpeechJob?.cancel()
            neuralSpeechJob = scope.launch {
                try {
                    val prefs = context.getSharedPreferences("kayai_voice_studio", Context.MODE_PRIVATE)
                    val language = prefs.getString("language", "hinglish")
                    val isHindi = language == "hindi" || message.any { it.code in 0x0900..0x097F }
                    KayAiNeuralVoice.speakPreview(
                        context,
                        message.take(500),
                        isHindi,
                        prefs.getFloat("speed", 1f).coerceIn(0.75f, 1.25f)
                    )
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    if (turnId != turnGeneration || released.get()) return@launch
                    isSpeaking = false
                    onState(LiveVoiceUiState(LiveVoicePhase.ERROR, latestTranscript, latestResponse, "Neural voice failed: " + (failure.message ?: "unknown error")))
                    if (started) handler.postDelayed({ startListening() }, 900)
                    return@launch
                }
                if (turnId == turnGeneration && started && !released.get() && isSpeaking) {
                    isSpeaking = false
                    onState(LiveVoiceUiState(LiveVoicePhase.LISTENING, latestTranscript, latestResponse))
                    startListening()
                }
            }
        } else {
            isSpeaking = false
            onState(LiveVoiceUiState(LiveVoicePhase.ERROR, latestTranscript, latestResponse, "KayAI neural voice model is missing. Download it in Voice Studio; device TTS is disabled."))
            if (started) startListening()
        }
    }

    private fun isStopCommand(text: String): Boolean {
        val value = text.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
        val phrases = listOf(
            "stop", "stop talking", "be quiet", "wait", "pause", "hold on",
            "ruko", "ruk jao", "bas karo", "chup", "chup ho jao",
            "meri baat suno", "suno meri baat", "meri suno", "ek minute", "listen to me",
            "रुको", "रुक जाओ", "बस करो", "चुप", "चुप हो जाओ",
            "मेरी बात सुनो", "सुनो मेरी बात", "मेरी सुनो", "एक मिनट", "सुनो"
        )
        return phrases.any { value == it || value.startsWith("$it ") }
    }

    private fun stopCurrentSpeech() {
        isSpeaking = false
        neuralSpeechJob?.cancel()
        neuralSpeechJob = null
    }

    fun interruptAndListen() {
        if (released.get()) return
        turnGeneration += 1
        stopCurrentSpeech()
        answerJob?.cancel()
        answerJob = null
        waitingForAnswer = false
        runCatching { recognizer?.cancel() }
        listening = false
        started = true
        onState(LiveVoiceUiState(LiveVoicePhase.LISTENING, latestTranscript, latestResponse))
        startListening()
    }

    fun stop() {
        turnGeneration += 1
        started = false
        waitingForAnswer = false
        answerJob?.cancel()
        answerJob = null
        runCatching { recognizer?.cancel() }
        stopCurrentSpeech()
        listening = false
        onState(LiveVoiceUiState(phase = LiveVoicePhase.READY, transcript = latestTranscript, response = latestResponse))
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        started = false
        turnGeneration += 1
        handler.removeCallbacksAndMessages(null)
        runCatching { recognizer?.cancel(); recognizer?.destroy() }
        recognizer = null
        stopCurrentSpeech()
        scope.cancel()
    }
}
