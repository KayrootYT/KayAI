package com.kayai.assistant

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.content.pm.PackageManager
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

private enum class AccessKind { RUNTIME, SETTINGS, INFO }

private data class AccessStep(
    val title: String,
    val purpose: String,
    val kind: AccessKind,
    val permission: String? = null,
    val settingsAction: String? = null,
    val status: (Context) -> Boolean
)

@Composable
internal fun KayAiFirstRunTutorial(onFinished: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val steps = remember(context) {
        val launcherApps = runCatching {
            val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(query, PackageManager.MATCH_ALL)
                .mapNotNull { it.activityInfo?.packageName }.distinct()
        }.getOrDefault(emptyList())
        listOf(
            AccessStep(
                "Microphone",
                "KayAI needs microphone permission for Hindi/English voice conversations and wake-word features when enabled.",
                AccessKind.RUNTIME, Manifest.permission.RECORD_AUDIO,
                status = { ContextCompat.checkSelfPermission(it, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
            ),
            AccessStep(
                "Contacts",
                "Allow KayAI to find a contact by name when you ask it to prepare a call. Calls open the phone dialler; KayAI will not silently place a call.",
                AccessKind.RUNTIME, Manifest.permission.READ_CONTACTS,
                status = { ContextCompat.checkSelfPermission(it, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED }
            ),
            AccessStep(
                "Notifications",
                "Required for reminder alerts and visible background-service status on Android 13 and newer.",
                AccessKind.RUNTIME, Manifest.permission.POST_NOTIFICATIONS,
                status = { Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(it, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
            ),
            AccessStep(
                "Notification access",
                "Allows the optional notification assistant to detect notification app, category and time. KayAI does not read message content in this setup.",
                AccessKind.SETTINGS, settingsAction = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS,
                status = { com.kayai.assistant.notifications.NotificationEventStore.isAccessEnabled(it) }
            ),
            AccessStep(
                "Exact alarms",
                "Allows reminders and alarms you create in KayAI to run close to the time you requested.",
                AccessKind.SETTINGS, settingsAction = Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                status = { Build.VERSION.SDK_INT < 31 || (it.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms() }
            ),
            AccessStep(
                "Installed apps scan",
                "KayAI found ${launcherApps.size} launchable apps on this phone. It scans apps Android exposes in the launcher list, then can open supported apps such as WhatsApp, YouTube and music players when you ask.",
                AccessKind.INFO,
                status = { true }
            ),
            AccessStep(
                "Internet connection",
                "AI replies use the provider you choose in Settings. Internet permission is granted by Android at install time; there is no extra approval popup.",
                AccessKind.INFO,
                status = { true }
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
            Text("First-time setup • Please complete each required step before using KayAI.",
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
                        if (granted) "Status: Ready" else "Status: Action required",
                        color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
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
                        Text("Android requires you to enable this switch manually. Return to KayAI after enabling it.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (index > 0) {
                    OutlinedButton(onClick = { index-- }, modifier = Modifier.weight(1f)) { Text("Back") }
                }
                Button(
                    onClick = {
                        if (index == steps.lastIndex) {
                            context.getSharedPreferences("kayai_onboarding", Context.MODE_PRIVATE).edit()
                                .putBoolean("complete", true).putInt("version", 2).apply()
                            onFinished()
                        } else index++
                    },
                    enabled = granted,
                    modifier = Modifier.weight(1f)
                ) { Text(if (index == steps.lastIndex) "Finish setup" else "Continue") }
            }
            Text("No skip button: if a required permission is declined, this setup stays here. You can leave the app and change the permission in Android Settings. KayAI cannot grant protected Android permissions itself.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 18.dp))
        }
    }
}
