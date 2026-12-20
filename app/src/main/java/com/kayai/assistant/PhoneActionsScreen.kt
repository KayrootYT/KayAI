package com.kayai.assistant

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private data class LaunchableApp(val label: String, val packageName: String)

/** Safe, user-triggered Android actions. This does not use Accessibility or perform hidden taps. */
@Composable
internal fun PhoneActionsScreen() {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Choose an installed app or an Android settings page.") }
    var url by remember { mutableStateOf("https://") }
    var command by remember { mutableStateOf("") }
    var commandStatus by remember { mutableStateOf("") }
    var commandMatches by remember { mutableStateOf<List<LaunchableApp>>(emptyList()) }
    var pendingApp by remember { mutableStateOf<LaunchableApp?>(null) }
    val apps = remember {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .mapNotNull { info ->
                val activity = info.activityInfo ?: return@mapNotNull null
                LaunchableApp(info.loadLabel(context.packageManager).toString(), activity.packageName)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }
    fun openApp(app: LaunchableApp) {
        runCatching {
            val launch = context.packageManager.getLaunchIntentForPackage(app.packageName)
                ?: error("Android did not provide a launch action for ${app.label}.")
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            status = "Opened ${app.label}."
        }.onFailure { status = it.message ?: "Could not open the selected app." }
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Phone Actions", style = MaterialTheme.typography.headlineSmall)
        Text("You do not need to open this screen to use phone commands. Just say “WhatsApp kholo” in Chat or Live Voice. This screen is an optional manual app list. KayAI will not silently tap, send messages, delete data or change protected settings.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Card {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ask KayAI to open an app", style = MaterialTheme.typography.titleMedium)
                Text("You can also say “Open WhatsApp”, “WhatsApp kholo” or “YouTube chala do” directly in Chat or Live Voice; matched app-launch commands open immediately.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it.take(120) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("App command") }
                )
                Button(
                    onClick = {
                        val result = PhoneActionCommandRouter.resolve(
                            command,
                            apps.map { InstalledAppTarget(it.label, it.packageName) }
                        )
                        commandStatus = result.message
                        commandMatches = result.targets.map { LaunchableApp(it.label, it.packageName) }
                        pendingApp = commandMatches.singleOrNull()
                    },
                    enabled = command.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Review action") }
                if (commandStatus.isNotBlank()) {
                    Text(commandStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                commandMatches.forEach { candidate ->
                    TextButton(onClick = { pendingApp = candidate }, modifier = Modifier.fillMaxWidth()) {
                        Text("Choose ${candidate.label}")
                    }
                }
            }
        }
        Card {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Android settings", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); status = "Opened Android Settings." }
                        .onFailure { status = it.message ?: "Unable to open Settings." }
                }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Settings, null); Spacer(Modifier.width(8.dp)); Text("Open Settings") }
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); status = "Opened KayAI app settings." }
                        .onFailure { status = it.message ?: "Unable to open app settings." }
                }, modifier = Modifier.fillMaxWidth()) { Text("KayAI app permissions") }
            }
        }
        Card {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Open a website", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(url, { url = it.take(500) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("HTTPS website URL") })
                Button(onClick = {
                    val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull()
                    if (parsed == null || parsed.scheme != "https" || parsed.host.isNullOrBlank()) status = "Enter a valid HTTPS URL."
                    else runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, parsed).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); status = "Opened website in your browser." }
                        .onFailure { status = it.message ?: "No browser could open this URL." }
                }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Language, null); Spacer(Modifier.width(8.dp)); Text("Open website") }
            }
        }
        Text("Installed apps (${apps.size})", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(query, { query = it.take(60) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search apps") })
        Text(status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(apps.filter { it.label.contains(query, true) }.take(100), key = { it.packageName }) { app ->
                ListItem(
                    headlineContent = { Text(app.label) },
                    supportingContent = { Text(app.packageName, style = MaterialTheme.typography.bodySmall) },
                    leadingContent = { Icon(Icons.Outlined.Android, null) },
                    trailingContent = { TextButton(onClick = { openApp(app) }) { Text("Open") } }
                )
                HorizontalDivider()
            }
        }
    }
    pendingApp?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingApp = null },
            title = { Text("Open ${target.label}?") },
            text = { Text("KayAI will launch this app. No message will be sent and no data will be changed.") },
            confirmButton = {
                TextButton(onClick = {
                    openApp(target)
                    pendingApp = null
                    command = ""
                    commandMatches = emptyList()
                }) { Text("Open app") }
            },
            dismissButton = { TextButton(onClick = { pendingApp = null }) { Text("Cancel") } }
        )
    }
}
