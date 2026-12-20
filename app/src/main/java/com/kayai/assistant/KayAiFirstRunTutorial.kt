package com.kayai.assistant

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.content.pm.PackageManager

private enum class AccessKind { RUNTIME, SETTINGS, INFO }

private data class AccessStep(
    val title: String,
    val purpose: String,
    val kind: AccessKind,
    val permission: String? = null,
    val settingsAction: String? = null,
    val status: (Context) -> Boolean,
    val notNeededText: String? = null
)

@Composable
internal fun KayAiFirstRunTutorial(onFinished: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val steps = remember(context) {
        listOf(
            AccessStep(
                title = "Microphone",
                purpose = "Live Voice and the optional “Hello Kay / Hey Kay / Wake up Kay” voice assistant need microphone access while you use those features.",
                kind = AccessKind.RUNTIME,
                permission = Manifest.permission.RECORD_AUDIO,
                status = { ContextCompat.checkSelfPermission(it, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
            ),
            AccessStep(
                title = "Notifications",
                purpose = "Show voice-service status, reminder alerts and background task updates. You can still use KayAI if you decline.",
                kind = AccessKind.RUNTIME,
                permission = Manifest.permission.POST_NOTIFICATIONS,
                status = { Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(it, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
            ),
            AccessStep(
                title = "Cross-app assistance (Accessibility)",
                purpose = "Optional. Enables KayAI to help with user-requested actions inside other apps. You must enable it manually in Android Settings. KayAI will disclose each action and require confirmation before sending or changing anything.",
                kind = AccessKind.SETTINGS,
                settingsAction = Settings.ACTION_ACCESSIBILITY_SETTINGS,
                status = {
                    val expected = android.content.ComponentName(it, com.kayai.assistant.accessibility.KayAiAccessibilityService::class.java).flattenToString()
                    Settings.Secure.getString(it.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                        .orEmpty().split(':').any { service -> service.equals(expected, ignoreCase = true) }
                },
                notNeededText = "Optional — cross-app automation remains unavailable until enabled"
            ),
            AccessStep(
                title = "Notification access",
                purpose = "Optional notification awareness. Android asks you to enable KayAI manually; KayAI stores app/category/time only, not notification message text.",
                kind = AccessKind.SETTINGS,
                settingsAction = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS,
                status = { com.kayai.assistant.notifications.NotificationEventStore.isAccessEnabled(it) }
            ),
            AccessStep(
                title = "Exact alarms",
                purpose = "Allow time-critical reminders to trigger at the requested time. If you do not grant this, Android may deliver some reminders later.",
                kind = AccessKind.SETTINGS,
                settingsAction = Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                status = {
                    Build.VERSION.SDK_INT < 31 ||
                        (it.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
                }
            ),
            AccessStep(
                title = "Internet connection",
                purpose = "AI replies use the provider you select in Settings. Android grants normal Internet access at install time; there is no permission popup to approve.",
                kind = AccessKind.INFO,
                status = { true },
                notNeededText = "Granted automatically by Android"
            )
        )
    }
    var index by remember { mutableIntStateOf(0) }
    var granted by remember { mutableStateOf(false) }
    val step = steps[index]
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = step.status(context)
    }

    LaunchedEffect(index) { granted = step.status(context) }
    DisposableEffect(lifecycleOwner, index) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = step.status(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text("Welcome to KayAI", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text("Let's set up your assistant safely. Each access is explained separately and remains under your control.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 22.dp))
            LinearProgressIndicator(
                progress = { (index + 1).toFloat() / steps.size },
                modifier = Modifier.fillMaxWidth().height(5.dp)
            )
            Text("STEP ${index + 1} OF ${steps.size}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 20.dp, bottom = 10.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(step.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text(step.purpose, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        when {
                            granted -> "Status: Enabled"
                            step.kind == AccessKind.INFO -> step.notNeededText ?: "No action required"
                            else -> "Status: Not enabled"
                        },
                        color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge
                    )
                    if (step.kind == AccessKind.RUNTIME && !granted) {
                        Button(onClick = { step.permission?.let(permissionLauncher::launch) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Allow ${step.title}")
                        }
                    } else if (step.kind == AccessKind.SETTINGS && !granted) {
                        Button(onClick = {
                            val intent = Intent(step.settingsAction).apply {
                                if (step.settingsAction == Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM) {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                            }
                            runCatching { context.startActivity(intent) }
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text("Open Android settings")
                        }
                        Text("Return to KayAI after changing the setting, then continue.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    if (index == steps.lastIndex) {
                        context.getSharedPreferences("kayai_onboarding", Context.MODE_PRIVATE).edit().putBoolean("complete", true).apply()
                        onFinished()
                    } else index++
                }, modifier = Modifier.weight(1f)) {
                    Text(if (index == steps.lastIndex) "Finish setup" else "Skip for now")
                }
                Button(onClick = {
                    if (index == steps.lastIndex) {
                        context.getSharedPreferences("kayai_onboarding", Context.MODE_PRIVATE).edit().putBoolean("complete", true).apply()
                        onFinished()
                    } else index++
                }, modifier = Modifier.weight(1f)) {
                    Text(if (index == steps.lastIndex) "Start KayAI" else "Continue")
                }
            }
            Text("Other permissions are requested only when you open the feature that needs them. KayAI will not ask for unrelated access during setup.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 18.dp))
        }
    }
}
