package com.kayai.assistant.voice

import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.net.Uri
import java.io.File

/**
 * Download and integrity-by-size checks for the public Indus Pocket TTS
 * ONNX candidate. This class only stages assets; it deliberately does not
 * claim that ONNX inference is ready until the graph driver is integrated.
 */
object IndusPocketTtsAssets {
    const val REPOSITORY = "sanjuoo7/indus-pocket-tts-hindi-onnx-inaya-weight8"
    const val TOTAL_BYTES = 176_870_325L

    data class Asset(val fileName: String, val bytes: Long) {
        val url: String
            get() = "https://huggingface.co/$REPOSITORY/resolve/main/$fileName"
    }

    data class DownloadProgress(
        val asset: Asset,
        val status: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val reason: Int
    ) {
        val percent: Int
            get() = if (totalBytes > 0L) {
                ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
            } else 0
    }

    val assets = listOf(
        Asset("text_conditioner.onnx", 16_388_300L),
        Asset("flow_main_weight_int8.onnx", 76_298_980L),
        Asset("flow_one_step.onnx", 39_093_640L),
        Asset("mimi_decoder.onnx", 41_330_795L),
        Asset("inaya.safetensors", 3_442_480L),
        Asset("tokenizer.model", 316_130L)
    )

    fun directory(context: Context): File =
        File(context.filesDir, "indus-pocket-tts").apply { mkdirs() }

    fun file(context: Context, asset: Asset): File = File(directory(context), asset.fileName)

    fun installedCount(context: Context): Int =
        assets.count { asset -> file(context, asset).let { it.isFile && it.length() == asset.bytes } }

    fun isComplete(context: Context): Boolean = installedCount(context) == assets.size

    /** Enqueues only missing or size-mismatched assets and returns DownloadManager IDs. */
    fun enqueueMissing(context: Context): Map<String, Long> {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val ids = linkedMapOf<String, Long>()
        assets.forEach { asset ->
            val destination = file(context, asset)
            if (destination.isFile && destination.length() == asset.bytes) return@forEach
            if (destination.exists()) destination.delete()
            val request = DownloadManager.Request(Uri.parse(asset.url))
                .setTitle("KayAI · Indus Hindi Voice")
                .setDescription("Downloading ${asset.fileName}")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setDestinationUri(Uri.fromFile(destination))
            ids[asset.fileName] = manager.enqueue(request)
        }
        return ids
    }

    fun query(context: Context, ids: Map<String, Long>): List<DownloadProgress> {
        if (ids.isEmpty()) return emptyList()
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return ids.mapNotNull { (name, id) ->
            val asset = assets.firstOrNull { it.fileName == name } ?: return@mapNotNull null
            var cursor: Cursor? = null
            try {
                cursor = manager.query(DownloadManager.Query().setFilterById(id))
                if (cursor == null || !cursor.moveToFirst()) return@mapNotNull null
                DownloadProgress(
                    asset = asset,
                    status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                    downloadedBytes = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    totalBytes = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                )
            } finally {
                cursor?.close()
            }
        }
    }

    fun removeIncomplete(context: Context) {
        assets.forEach { asset ->
            val destination = file(context, asset)
            if (destination.exists() && destination.length() != asset.bytes) destination.delete()
        }
    }
}
