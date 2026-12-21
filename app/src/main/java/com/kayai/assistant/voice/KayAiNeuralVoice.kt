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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File

/**
 * KayAI's on-device neural speech backend.
 *
 * Model weights are downloaded separately (never bundled into the APK).
 * The Kokoro weights and MediaPipe runtime are Apache-2.0; this is not a
 * KayAI-trained voice model. Mixed Hindi/English text is synthesized in
 * script-aware segments with clause-level streaming playback.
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
        val parts = splitByScript(text.take(500), hindi)
        check(parts.isNotEmpty()) { "There is no text to speak." }
        val defaultVoice = if (hindi) "hf_alpha" else "af_heart"
        val options = TextToSpeechOptions(
            baseOptions = BaseOptions.builder()
                .setModelAssetPath(modelFile(context).absolutePath)
                .setDelegate(Delegate.GPU)
                .build(),
            defaultVoiceId = defaultVoice,
            speakingRate = speakingRate.coerceIn(0.75f, 1.25f),
            cacheDir = context.cacheDir.absolutePath
        )
        val synthesizer = TextToSpeech.create(options)
        var player: AudioTrack? = null
        var sampleRate = 0
        var totalSamples = 0L

        try {
            for (part in parts) {
                currentCoroutineContext().ensureActive()
                val voiceId = if (part.hindiScript) "hf_alpha" else "af_heart"
                synthesizer.synthesizeStream(
                    part.text,
                    SynthesisOptions(voiceId = voiceId)
                ).collect { chunk ->
                    currentCoroutineContext().ensureActive()
                    check(chunk.samples.isNotEmpty()) { "Neural voice returned an empty audio chunk." }
                    if (sampleRate == 0) {
                        sampleRate = chunk.sampleRateHz
                        val minBuffer = AudioTrack.getMinBufferSize(
                            sampleRate,
                            AudioFormat.CHANNEL_OUT_MONO,
                            AudioFormat.ENCODING_PCM_FLOAT
                        )
                        check(minBuffer > 0) { "This device does not support neural float audio playback." }
                        player = AudioTrack.Builder()
                            .setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build()
                            )
                            .setAudioFormat(
                                AudioFormat.Builder()
                                    .setSampleRate(sampleRate)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                                    .build()
                            )
                            // A bounded half-second buffer avoids retaining an entire response in RAM.
                            .setBufferSizeInBytes(maxOf(minBuffer, sampleRate * 2))
                            .setTransferMode(AudioTrack.MODE_STREAM)
                            .build()
                        check(player?.state == AudioTrack.STATE_INITIALIZED) {
                            "Audio output could not be initialized."
                        }
                        player?.play()
                    } else {
                        check(chunk.sampleRateHz == sampleRate) {
                            "Neural voice returned inconsistent audio sample rates."
                        }
                    }

                    val audioTrack = checkNotNull(player)
                    var offset = 0
                    while (offset < chunk.samples.size) {
                        currentCoroutineContext().ensureActive()
                        val written = audioTrack.write(
                            chunk.samples,
                            offset,
                            chunk.samples.size - offset,
                            AudioTrack.WRITE_BLOCKING
                        )
                        check(written > 0) { "Audio playback stopped unexpectedly." }
                        offset += written
                    }
                    totalSamples += chunk.samples.size
                }
            }

            check(totalSamples > 0L && sampleRate > 0) { "Neural voice returned no playable audio." }
            val expectedDurationMs = totalSamples * 1_000L / sampleRate
            withTimeout(expectedDurationMs + 5_000L) {
                while ((player?.playbackHeadPosition?.toLong()?.and(0xffffffffL) ?: 0L) < totalSamples) {
                    currentCoroutineContext().ensureActive()
                    delay(20L)
                }
            }
        } catch (cancelled: CancellationException) {
            // MediaPipe documents cancel() as thread-safe and immediate for streaming inference.
            runCatching { synthesizer.cancel() }
            throw cancelled
        } finally {
            runCatching { player?.pause() }
            runCatching { player?.flush() }
            runCatching { player?.release() }
            runCatching { synthesizer.close() }
        }
    }

    internal data class SpeechPart(val text: String, val hindiScript: Boolean)

    /** Keeps contiguous Devanagari and Latin runs intact for voice switching. */
    internal fun splitByScript(text: String, defaultHindi: Boolean): List<SpeechPart> {
        val parts = mutableListOf<SpeechPart>()
        val current = StringBuilder()
        var currentHindi: Boolean? = null
        for (character in text.trim()) {
            val isHindi = character.code in 0x0900..0x097F
            val isLatinLetter = character.isLetter() && !isHindi
            if (isHindi || isLatinLetter) {
                val nextLanguage = isHindi
                if (currentHindi != null && currentHindi != nextLanguage && current.isNotEmpty()) {
                    val value = current.toString().trim()
                    if (value.isNotEmpty()) parts += SpeechPart(value, currentHindi!!)
                    current.clear()
                }
                currentHindi = nextLanguage
            } else if (currentHindi == null) {
                currentHindi = defaultHindi
            }
            current.append(character)
        }
        if (current.isNotEmpty()) {
            val value = current.toString().trim()
            if (value.isNotEmpty()) parts += SpeechPart(value, currentHindi ?: defaultHindi)
        }
        return parts
    }

    fun statusLabel(context: Context): String =
        if (isModelInstalled(context)) "Neural model installed • ready for offline synthesis"
        else "Neural model not installed • download required"
}
