package com.kayai.assistant

import android.app.DownloadManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import com.kayai.assistant.voice.IndusPocketTtsAssets
import com.kayai.assistant.voice.IndusPocketTtsGraphInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun IndusPocketTtsAssetsCard() {
    val context = LocalContext.current
    var ids by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var status by remember {
        mutableStateOf(
            if (IndusPocketTtsAssets.isComplete(context)) "All seven model assets are present."
            else "${IndusPocketTtsAssets.installedCount(context)} of 7 model assets installed."
        )
    }
    var progress by remember { mutableStateOf(0f) }
    var downloading by remember { mutableStateOf(false) }
    var inspecting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(ids) {
        if (ids.isEmpty()) return@LaunchedEffect
        downloading = true
        while (true) {
            val states = IndusPocketTtsAssets.query(context, ids)
            if (states.isEmpty()) {
                status = "Download status is unavailable. Retry the missing files."
                break
            }
            val downloaded = states.sumOf { it.downloadedBytes }
            val total = states.sumOf { if (it.totalBytes > 0L) it.totalBytes else it.asset.bytes }
            progress = if (total > 0L) downloaded.toFloat() / total.toFloat() else 0f
            val failed = states.firstOrNull { it.status == DownloadManager.STATUS_FAILED }
            if (failed != null) {
                status = "Download failed for ${failed.asset.fileName} (code ${failed.reason}). Retry to continue."
                IndusPocketTtsAssets.removeIncomplete(context)
                break
            }
            val pending = states.any { it.status != DownloadManager.STATUS_SUCCESSFUL }
            if (!pending) {
                val count = IndusPocketTtsAssets.installedCount(context)
                status = if (count == IndusPocketTtsAssets.assets.size) {
                    "All seven assets downloaded and size-checked."
                } else {
                    "Only $count of 7 assets passed checks. Retry missing files."
                }
                break
            }
            delay(1_000L)
        }
        downloading = false
        ids = emptyMap()
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Indus Hindi + Hinglish voice (Inaya)", style = MaterialTheme.typography.titleMedium)
            Text(
                "Stage the four ONNX graphs, voice weights, tokenizer and required bundle manifest (about 177 MB) on this phone. This is the model-assets step only; KayAI will not switch its active speech engine until the Android ONNX inference driver and audio tests are complete.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Text(status, style = MaterialTheme.typography.bodySmall)
            if (downloading) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text("${(progress * 100).toInt()}% downloaded", style = MaterialTheme.typography.labelSmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        runCatching {
                            ids = IndusPocketTtsAssets.enqueueMissing(context)
                            status = if (ids.isEmpty()) "All seven model assets are already present." else "Download queued for ${ids.size} missing asset(s)."
                        }.onFailure {
                            status = it.message ?: "Could not start the Indus model download."
                        }
                    },
                    enabled = !downloading && !IndusPocketTtsAssets.isComplete(context)
                ) {
                    Text(if (IndusPocketTtsAssets.isComplete(context)) "Assets downloaded" else "Download Indus model")
                }
                OutlinedButton(
                    onClick = {
                        status = "${IndusPocketTtsAssets.installedCount(context)} of 7 model assets passed checks."
                    },
                    enabled = !downloading && !inspecting
                ) { Text("Check files") }
                OutlinedButton(
                    onClick = {
                        inspecting = true
                        status = "Opening ONNX graphs one at a time and reading their real tensor metadata…"
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { IndusPocketTtsGraphInspector.inspect(context) }
                            }
                            status = result.fold(
                                onSuccess = { "ONNX graph preflight passed. No speech generated yet.\n" + it },
                                onFailure = { "ONNX graph preflight failed: " + (it.message ?: "unknown error") }
                            )
                            inspecting = false
                        }
                    },
                    enabled = !downloading && !inspecting && IndusPocketTtsAssets.isComplete(context)
                ) { Text(if (inspecting) "Inspecting…" else "Inspect ONNX") }
            }
            Text(
                "Model license: CC BY 4.0. Attribution and upstream responsible-use terms must be retained.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
