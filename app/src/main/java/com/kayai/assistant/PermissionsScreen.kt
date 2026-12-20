package com.kayai.assistant

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private data class PermissionRow(
    val title: String,
    val purpose: String,
    val state: () -> Boolean,
    val actionLabel: String? = null,
    val note: String? = null,
    val action: (() -> Unit)? = null
)

@Composable
internal fun KayAiPermissionsScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refresh by remember { mutableStateOf(0) }
    var requestPermission by remember { mutableStateOf(Manifest.permission.RECORD_AUDIO) }
    val runtimeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh++
    }
    fun openSettings(action: String, packageUri: Boolean = false) {
        runCatching {
            val intent = Intent(action)
            if (packageUri) intent.data = Uri.parse("package:${context.packageName}")
            context.startActivity(intent)
        }
    }
    fun accessibilityEnabled(): Boolean {
        val expected = android.content.ComponentName(context, com.kayai.assistant.accessibility.KayAiAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }
    fun notificationAccessEnabled(): Boolean = com.kayai.assistant.notifications.NotificationEventStore.isAccessEnabled(context)
    fun exactAlarmAllowed(): Boolean = Build.VERSION.SDK_INT < 31 ||
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    val rows = listOf(
        PermissionRow("Microphone", "Used for Live Voice and optional wake-word listening.",
            { ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED },
            "Grant microphone") { requestPermission = Manifest.permission.RECORD_AUDIO; runtimeLauncher.launch(requestPermission) },
        PermissionRow("Notifications", "Reminder alerts and visible background-service status.",
            { Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED },
            if (Build.VERSION.SDK_INT >= 33) "Grant notifications" else null) {
            if (Build.VERSION.SDK_INT >= 33) { requestPermission = Manifest.permission.POST_NOTIFICATIONS; runtimeLauncher.launch(requestPermission) }
        },
        PermissionRow("Accessibility service", "Universal cross-app automation is planned. This build registers the opt-in service, but the screen-action engine is not active yet.",
            { accessibilityEnabled() }, note = "Do not enable until the automation feature is available"),
        PermissionRow("Notification access", "Optional notification awareness. Android requires a separate manual approval.",
            { notificationAccessEnabled() }, "Open notification access") { openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
        PermissionRow("Exact alarms", "Helps scheduled reminders fire at the requested time.",
            { exactAlarmAllowed() }, if (Build.VERSION.SDK_INT >= 31) "Open alarm settings" else null) {
            if (Build.VERSION.SDK_INT >= 31) openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, true)
        },
        PermissionRow("Internet", "Used for selected AI provider requests. Android grants this normal install-time permission.",
            { true }, note = "Automatically available"),
        PermissionRow("Camera", "Will be requested when the in-app Scan/camera feature is implemented.",
            { false }, note = "Not requested yet — no camera feature is active"),
        PermissionRow("Contacts / Phone / Location / Photos", "These are not silently enabled. Each will be requested only when a feature genuinely needs it.",
            { false }, note = "Not requested — feature-specific access is not active")
    )
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(refresh) { /* Refresh statuses after returning from Android Settings. */ }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Permissions & access", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Every access is optional where possible. KayAI cannot grant special Android access by itself; you approve it in system Settings.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        rows.forEach { row ->
            val enabled = row.state()
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(row.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        Text(if (enabled) "Enabled" else "Not enabled",
                            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium)
                    }
                    Text(row.purpose, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                    row.note?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
                    if (!enabled && row.action != null && row.actionLabel != null) {
                        Button(onClick = { row.action.invoke() }) { Text(row.actionLabel) }
                    }
                }
            }
        }
        OutlinedButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) { Text("Refresh permission status") }
        Text("Privacy: enabling Accessibility does not mean KayAI can bypass Android security. Protected settings, secure screens and some app actions remain restricted by Android or the target app.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}
