package com.kayai.assistant.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import com.kayai.assistant.MainActivity
import com.kayai.assistant.PhoneActionDispatcher
import com.kayai.assistant.ai.GeminiTurn
import com.kayai.assistant.ai.FeatureAiService
import com.kayai.assistant.security.SecureSecretStore
import com.kayai.assistant.voice.KayAiNeuralVoice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.sqrt
import java.util.concurrent.atomic.AtomicBoolean

/** User-started microphone foreground service. Prefers Android's on-device speech service. */
class WakeWordService : Service(), RecognitionListener, TextToSpeech.OnInitListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var awaitingCommand = false
    private var restarting = false
    private var isSpeaking = false
    private var pausedForResponse = false
    @Volatile private var interruptMonitoring = false
    @Volatile private var interruptRecorder: AudioRecord? = null
    private var interruptEffect: AcousticEchoCanceler? = null
    private var interruptThread: Thread? = null
    private val stopped = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        tts = TextToSpeech(this, this)
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KayAI:WakeWord").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification())
        }
        stopped.set(false)
        getSharedPreferences("kayai_voice_state", Context.MODE_PRIVATE).edit().putBoolean("enabled", true).apply()
        startRecognition()
        return START_NOT_STICKY
    }

    private fun startRecognition() {
        if (stopped.get() || restarting || isSpeaking || pausedForResponse) return
        runCatching {
            recognizer?.destroy()
            recognizer = if (Build.VERSION.SDK_INT >= 34 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this@WakeWordService)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            } else {
                SpeechRecognizer.createSpeechRecognizer(this)
            }
                .also { it.setRecognitionListener(this) }
            val voiceLanguage = getSharedPreferences("kayai_voice_studio", Context.MODE_PRIVATE)
                .getString("language", "hinglish")
            val recognitionTag = if (voiceLanguage == "hindi") "hi-IN" else "en-IN"
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, recognitionTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, recognitionTag)
                if (Build.VERSION.SDK_INT >= 34 && voiceLanguage != "hindi") {
                    putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true)
                    putStringArrayListExtra("android.speech.extra.LANGUAGE_DETECTION_ALLOWED_LANGUAGES", arrayListOf("en-IN", "hi-IN"))
                }
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, Build.VERSION.SDK_INT >= 34 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this@WakeWordService))
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            }
            recognizer?.startListening(request)
        }.onFailure { scheduleRestart() }
    }

    override fun onResults(results: android.os.Bundle?) {
        if (stopped.get() || isSpeaking || pausedForResponse) return
        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
        if (spoken.isNotBlank()) {
            if (!awaitingCommand && isWakePhrase(spoken)) {
                awaitingCommand = true
                speak("Yes, I'm listening. Go ahead.")
            } else if (awaitingCommand && !isWakePhrase(spoken)) {
                awaitingCommand = false
                answer(spoken)
            }
        }
        scheduleRestart()
    }

    private fun answer(prompt: String) {
        pausedForResponse = true
        recognizer?.cancel()
        scope.launch {
            try {
                val action = PhoneActionDispatcher.execute(this@WakeWordService, prompt)
                val response = if (action.handled) {
                    action.message
                } else {
                    FeatureAiService.generateConversationResponse(
                        this@WakeWordService,
                        listOf(GeminiTurn("user", prompt))
                    )
                }
                speak(response)
            } catch (failure: Exception) {
                speak(failure.message ?: "I couldn't get a response. Please try again.")
            }
        }
    }

    private fun isWakePhrase(value: String): Boolean {
        val normalized = value.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim()
        return listOf("hey kay", "hello kay", "wake up kay", "hey k", "hello k").any { normalized.contains(it) }
    }

    private fun speak(message: String) {
        if (message.isBlank()) {
            pausedForResponse = false
            scheduleRestart()
            return
        }
        isSpeaking = true
        pausedForResponse = true
        recognizer?.cancel()
        speakWithAndroidTts(message)
    }

    private fun speakWithAndroidTts(message: String) {
        val prefs = getSharedPreferences("kayai_voice_studio", Context.MODE_PRIVATE)
        val language = prefs.getString("language", "hinglish")
        val isHindi = language == "hindi" || message.any { it in '\u0900'..'\u097F' }
        val speed = prefs.getFloat("speed", 1f).coerceIn(0.75f, 1.25f)
        if (KayAiNeuralVoice.isModelInstalled(this)) {
            scope.launch {
                try {
                    KayAiNeuralVoice.speakPreview(this@WakeWordService, message.take(500), isHindi, speed)
                    finishSpeech()
                } catch (failure: Exception) {
                    if (ttsReady) {
                        val locale = if (isHindi) Locale("hi", "IN") else Locale("en", "IN")
                        tts?.language = locale
                        tts?.setSpeechRate(speed.coerceIn(0.7f, 1.2f))
                        tts?.speak(message.take(1800), TextToSpeech.QUEUE_FLUSH, null, "kayai-fallback-" + System.currentTimeMillis())
                    } else {
                        finishSpeech()
                    }
                }
            }
            return
        }
        if (!ttsReady) {
            isSpeaking = false
            pausedForResponse = false
            scheduleRestart()
            return
        }
        val speechLocale = if (isHindi) Locale("hi", "IN") else Locale("en", "IN")
        tts?.language = speechLocale
        tts?.setSpeechRate(speed.coerceIn(0.7f, 1.2f))
        tts?.speak(message.take(1800), TextToSpeech.QUEUE_FLUSH, null, "kayai-" + System.currentTimeMillis())
    }

    /**
     * Hardware-AEC-gated voice activity monitor for barge-in. It deliberately stays
     * disabled on devices without echo cancellation to avoid reacting to KayAI's
     * own speaker output as if it were the user.
     */
    private fun startBargeInMonitor() {
        if (stopped.get() || !isSpeaking || interruptMonitoring || !AcousticEchoCanceler.isAvailable()) return
        val sampleRate = 16_000
        val minimum = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minimum <= 0) return
        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimum, sampleRate / 5)
            )
        }.getOrNull() ?: return
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return
        }
        val echoCanceler = runCatching { AcousticEchoCanceler.create(recorder.audioSessionId) }.getOrNull()
        if (echoCanceler == null || runCatching { echoCanceler.enabled = true; echoCanceler.enabled }.getOrDefault(false).not()) {
            runCatching { echoCanceler?.release() }
            recorder.release()
            return
        }
        interruptRecorder = recorder
        interruptEffect = echoCanceler
        interruptMonitoring = true
        runCatching { recorder.startRecording() }.onFailure {
            interruptMonitoring = false
            runCatching { echoCanceler.release() }
            runCatching { recorder.release() }
            interruptRecorder = null
            interruptEffect = null
            return
        }
        interruptThread = Thread({
            val samples = ShortArray(320)
            var voiceFrames = 0
            try {
                while (interruptMonitoring && !stopped.get()) {
                    val count = recorder.read(samples, 0, samples.size)
                    if (count <= 0) continue
                    var energy = 0.0
                    for (index in 0 until count) {
                        val value = samples[index].toDouble()
                        energy += value * value
                    }
                    val rms = sqrt(energy / count)
                    voiceFrames = if (rms >= 1_250.0) voiceFrames + 1 else maxOf(0, voiceFrames - 1)
                    if (voiceFrames >= 4) {
                        interruptMonitoring = false
                        android.os.Handler(mainLooper).post {
                            if (isSpeaking && !stopped.get()) interruptForBargeIn()
                        }
                        break
                    }
                }
            } finally {
                runCatching {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
                }
                runCatching { echoCanceler.release() }
                runCatching { recorder.release() }
                if (interruptRecorder === recorder) interruptRecorder = null
                if (interruptEffect === echoCanceler) interruptEffect = null
            }
        }, "KayAI-BargeIn-VAD").apply { isDaemon = true; start() }
    }

    private fun stopBargeInMonitor() {
        interruptMonitoring = false
        val recorder = interruptRecorder
        runCatching {
            if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
        }
    }

    private fun interruptForBargeIn() {
        stopBargeInMonitor()
        runCatching { tts?.stop() }
        isSpeaking = false
        pausedForResponse = false
        awaitingCommand = true
        startRecognition()
    }

    private fun finishSpeech() {
        stopBargeInMonitor()
        android.os.Handler(mainLooper).post {
            if (!stopped.get()) {
                isSpeaking = false
                pausedForResponse = false
                scheduleRestart()
            }
        }
    }

    private fun scheduleRestart() {
        if (stopped.get() || restarting) return
        restarting = true
        android.os.Handler(mainLooper).postDelayed({
            restarting = false
            startRecognition()
        }, 500)
    }

    override fun onError(error: Int) {
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) stopSelf() else scheduleRestart()
    }
    override fun onReadyForSpeech(params: android.os.Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onPartialResults(partialResults: android.os.Bundle?) {
        if (stopped.get() || awaitingCommand || isSpeaking || pausedForResponse) return
        val partial = partialResults
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            .orEmpty()
            .trim()
        if (partial.isNotBlank() && isWakePhrase(partial)) {
            // Trigger as soon as the recognizer detects the wake phrase instead of
            // waiting for the complete utterance timeout.
            awaitingCommand = true
            pausedForResponse = true
            recognizer?.cancel()
            speak("Yes, I'm listening. Go ahead.")
        }
    }
    override fun onEvent(eventType: Int, params: android.os.Bundle?) {}

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            tts?.language = Locale("en", "IN")
            tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    android.os.Handler(mainLooper).post { startBargeInMonitor() }
                }
                override fun onDone(utteranceId: String?) {
                    android.os.Handler(mainLooper).post {
                        stopBargeInMonitor()
                        isSpeaking = false
                        pausedForResponse = false
                        scheduleRestart()
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    android.os.Handler(mainLooper).post {
                        stopBargeInMonitor()
                        isSpeaking = false
                        pausedForResponse = false
                        scheduleRestart()
                    }
                }
            })
        }
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2,
            Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("KayAI voice assistant")
            .setContentText("Listening for Hey Kay • tap Stop to disable")
            .setContentIntent(open)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_media_pause, "Stop listening", stop)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "KayAI voice listening", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Visible status while KayAI listens for its wake phrase"
            channel.setShowBadge(false)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopped.set(true)
        getSharedPreferences("kayai_voice_state", Context.MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        stopBargeInMonitor()
        tts?.stop()
        tts?.shutdown()
        tts = null
        if (wakeLock?.isHeld == true) wakeLock?.release()
        wakeLock = null
        scope.cancel()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.kayai.assistant.voice.START"
        const val ACTION_STOP = "com.kayai.assistant.voice.STOP"
        private const val CHANNEL_ID = "kayai_voice"
        private const val NOTIFICATION_ID = 4201
    }
}
