package com.kayai.assistant.voice

import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Environment
import com.google.mediapipe.tasks.audio.texttospeech.SynthesisOptions
import com.google.mediapipe.tasks.audio.texttospeech.TextToSpeech
import com.google.mediapipe.tasks.audio.texttospeech.TextToSpeechOptions
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * KayAI's first on-device neural speech backend.
 *
 * Model weights are downloaded separately (never bundled into the APK).
 * The Kokoro weights and MediaPipe runtime are Apache-2.0; this is not a
 * KayAI-trained voice model. A later phase will add Hinglish text routing
 * and connect the streaming path to Live Voice and WakeWordService.
 */
object KayAiNeuralVoice {
    const val MODEL_FILE = "kokoro_int8_gpu_fp16.litertlm"
    const val MODEL_BYTES_MIN = 200L * 1024L * 1024L
    private const val MODEL_URL =
        "https://huggingface.co/litert-community/Kokoro-82M/resolve/main/kokoro_int8_gpu_fp16.litertlm"

    data class DownloadState(
        val status: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val reason: Int = 0
    ) {
        val percent: Int
            get() = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
    }

    fun modelFile(context: Context): File =
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, MODEL_FILE)

    fun isModelInstalled(context: Context): Boolean {
        val file = modelFile(context)
        return file.isFile && file.length() >= MODEL_BYTES_MIN
    }

    fun startModelDownload(context: Context): Long {
        val destination = modelFile(context)
        destination.parentFile?.mkdirs()
        if (destination.exists()) destination.delete()
        val request = DownloadManager.Request(Uri.parse(MODEL_URL))
            .setTitle("KayAI Hindi + English Neural Voice")
            .setDescription("Downloading Kokoro voice model (~295 MB). You can continue using KayAI.")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setDestinationUri(Uri.fromFile(destination))
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return manager.enqueue(request)
    }

    fun queryDownload(context: Context, downloadId: Long): DownloadState? {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        var cursor: Cursor? = null
        return try {
            cursor = manager.query(DownloadManager.Query().setFilterById(downloadId))
            if (cursor == null || !cursor.moveToFirst()) return null
            DownloadState(
                status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                downloadedBytes = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                totalBytes = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            )
        } finally {
            cursor?.close()
        }
    }

    suspend fun speakPreview(
        context: Context,
        text: String,
        hindi: Boolean,
        speakingRate: Float
    ) = withContext(Dispatchers.IO) {
        check(isModelInstalled(context)) { "Neural voice model is not installed. Download it first." }
        val voiceId = if (hindi) "hf_alpha" else "af_heart"
        val options = TextToSpeechOptions(
            baseOptions = BaseOptions.builder()
                .setModelAssetPath(modelFile(context).absolutePath)
                .setDelegate(Delegate.GPU)
                .build(),
            defaultVoiceId = voiceId,
            speakingRate = speakingRate.coerceIn(0.75f, 1.25f),
            cacheDir = context.cacheDir.absolutePath
        )
        val synthesizer = TextToSpeech.create(options)
        var player: AudioTrack? = null
        try {
            currentCoroutineContext().ensureActive()
            val result = synthesizer.synthesizeAsync(text.take(500), SynthesisOptions(voiceId = voiceId))
            currentCoroutineContext().ensureActive()
            check(result.samples.isNotEmpty()) { "Neural voice returned empty audio." }
            val minBuffer = AudioTrack.getMinBufferSize(
                result.sampleRateHz,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_FLOAT
            )
            check(minBuffer > 0) { "This device does not support 24 kHz float audio playback." }
            player = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(result.sampleRateHz)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuffer, result.samples.size * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            check(player.state == AudioTrack.STATE_INITIALIZED) { "Audio output could not be initialized." }
            player.play()
            var offset = 0
            while (offset < result.samples.size) {
                currentCoroutineContext().ensureActive()
                val count = minOf(4096, result.samples.size - offset)
                val written = player.write(result.samples, offset, count, AudioTrack.WRITE_BLOCKING)
                check(written > 0) { "Audio playback stopped unexpectedly." }
                offset += written
            }
            // Allow the final PCM buffer to drain before releasing AudioTrack.
            val durationMs = (result.durationSeconds * 1000f).toLong().coerceIn(0L, 30_000L)
            kotlinx.coroutines.delay(durationMs)
        } finally {
            runCatching { player?.pause() }
            runCatching { player?.flush() }
            runCatching { player?.release() }
            runCatching { synthesizer.close() }
        }
    }

    fun statusLabel(context: Context): String =
        if (isModelInstalled(context)) "Neural model installed • ready for offline synthesis"
        else "Neural model not installed • download required"
}
