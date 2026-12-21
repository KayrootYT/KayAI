package com.kayai.assistant

import com.kayai.assistant.voice.KayAiNeuralVoice

import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kayai.assistant.ai.AiProvider
import com.kayai.assistant.ai.GeminiClient
import com.kayai.assistant.ai.GeminiTurn
import com.kayai.assistant.ai.KayAiAgentPlanner
import com.kayai.assistant.ai.KayAiAgentRuntime
import com.kayai.assistant.ai.ProviderApiClient
import com.kayai.assistant.data.ChatStore
import com.kayai.assistant.data.MemoryStore
import com.kayai.assistant.data.StoredMessage
import com.kayai.assistant.security.SecureSecretStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.speech.RecognizerIntent
import android.widget.Toast
import java.util.Locale

private val Accent = Color(0xFFB8A6FF)
private const val THEME_PREFS = "kayai_appearance"
private const val THEME_KEY = "mode"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Remove any API key left by the retired third-party voice integration.
        runCatching { SecureSecretStore(this).remove("elevenlabs.api_key") }
        getSharedPreferences("kayai_voice_studio", MODE_PRIVATE).edit().remove("elevenlabs_voice_id").apply()
        setContent { KayAiApp() }
    }
}

private fun launchKnownApp(context: android.content.Context, packages: List<String>, label: String) {
    val launch = packages.firstNotNullOfOrNull { packageName ->
        runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
    }
    if (launch == null) {
        Toast.makeText(context, "$label is not installed. Open Phone apps to see available alternatives.", Toast.LENGTH_LONG).show()
        return
    }
    runCatching { launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(launch) }
        .onFailure { Toast.makeText(context, "Could not open $label: ${it.message ?: "unavailable"}", Toast.LENGTH_LONG).show() }
}

private fun launchMusicApp(context: android.content.Context) {
    val packages = listOf("com.spotify.music", "com.google.android.apps.youtube.music", "com.sec.android.app.music", "com.google.android.music")
    val launch = packages.firstNotNullOfOrNull { packageName ->
        runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
    }
    if (launch == null) {
        Toast.makeText(context, "No supported music app found. Open Phone apps to choose another player.", Toast.LENGTH_LONG).show()
        return
    }
    runCatching { launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(launch) }
        .onFailure { Toast.makeText(context, "Could not open music player.", Toast.LENGTH_SHORT).show() }
}

private enum class Destination(val label: String) {
    HOME("Home"), CHAT("Chat"), VOICE("Voice"), MEMORY("Memory"), SETTINGS("Settings")
}

private data class ChatMessage(val id: Long, val text: String, val fromUser: Boolean)

@Composable
private fun KayAiTheme(mode: String, content: @Composable () -> Unit) {
    val scheme = when (mode) {
        "light" -> lightColorScheme(primary = Color(0xFF4269D8), secondary = Color(0xFF557DB8), background = Color(0xFFF3F5FA), surface = Color.White, surfaceVariant = Color(0xFFE8ECF4), onBackground = Color(0xFF151B2B), onSurface = Color(0xFF151B2B), onSurfaceVariant = Color(0xFF68738A))
        "amoled" -> darkColorScheme(primary = Color(0xFFB8A6FF), secondary = Color(0xFF8DD9D0), background = Color.Black, surface = Color(0xFF08090D), surfaceVariant = Color(0xFF11131A), onBackground = Color(0xFFF3F3F8), onSurface = Color(0xFFF3F3F8), onSurfaceVariant = Color(0xFFA7A9B6))
        else -> darkColorScheme(primary = Accent, secondary = Color(0xFF8DD9D0), background = Color(0xFF0C0D14), surface = Color(0xFF171925), surfaceVariant = Color(0xFF222536), onBackground = Color(0xFFF1F0F8), onSurface = Color(0xFFF1F0F8), onSurfaceVariant = Color(0xFFADB0C0))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
private fun KayAiApp() {
    val context = LocalContext.current
    val secrets = remember { SecureSecretStore(context) }
    var onboardingCompleted by remember { mutableStateOf(context.getSharedPreferences("kayai_onboarding", android.content.Context.MODE_PRIVATE).getBoolean("complete", false) && context.getSharedPreferences("kayai_onboarding", android.content.Context.MODE_PRIVATE).getInt("version", 0) >= 2) }
    var themeMode by remember { mutableStateOf(context.getSharedPreferences(THEME_PREFS, android.content.Context.MODE_PRIVATE).getString(THEME_KEY, "dark") ?: "dark") }
    var pendingVoicePrompt by remember { mutableStateOf<String?>(null) }
    var voiceError by remember { mutableStateOf<String?>(null) }
    var destination by remember { mutableStateOf(Destination.HOME) }
    var featureDestination by remember { mutableStateOf<String?>(null) }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
        if (result.resultCode == android.app.Activity.RESULT_OK && spoken.isNotBlank()) { pendingVoicePrompt = spoken; destination = Destination.CHAT; featureDestination = null }
        else if (result.resultCode == android.app.Activity.RESULT_OK) voiceError = "I could not hear that. Tap the mic and try again."
    }
    LaunchedEffect(voiceError) { voiceError?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); voiceError = null } }
    val audioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                if (Build.VERSION.SDK_INT >= 34) { putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true); putStringArrayListExtra("android.speech.extra.LANGUAGE_DETECTION_ALLOWED_LANGUAGES", arrayListOf("en-IN", "hi-IN")) }
            }
            runCatching { speechLauncher.launch(intent) }.onFailure { voiceError = it.message ?: "Speech recognition is unavailable on this device." }
        } else voiceError = "Microphone permission is required for voice input."
    }
    val savedProviderId = context.getSharedPreferences("kayai_ai_settings", android.content.Context.MODE_PRIVATE).getString("provider_id", "gemini") ?: "gemini"
    val initialProvider = AiProvider.fromId(savedProviderId)
    var providerConfigured by remember {
        mutableStateOf(secrets.contains(if (initialProvider == AiProvider.GEMINI) "gemini.api_key" else "provider.${initialProvider.id}.api_key"))
    }
    val drawerState = androidx.compose.material3.rememberDrawerState(androidx.compose.material3.DrawerValue.Closed)
    val navigationScope = rememberCoroutineScope()

    KayAiTheme(themeMode) {
    if (!onboardingCompleted) {
        KayAiFirstRunTutorial { onboardingCompleted = true }
    } else {
    androidx.compose.material3.ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            androidx.compose.material3.ModalDrawerSheet {
                KayAiFeatureDrawer { selected ->
                    navigationScope.launch { drawerState.close() }
                    when (selected) {
                        "Home" -> { featureDestination = null; destination = Destination.HOME }
                        "Settings" -> { featureDestination = null; destination = Destination.SETTINGS }
                        "Memory" -> { featureDestination = null; destination = Destination.MEMORY }
                        "Chat" -> { featureDestination = null; destination = Destination.CHAT }
                        else -> featureDestination = selected
                    }
                }
            }
        }
    ) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).shadow(18.dp, RoundedCornerShape(30.dp)),
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                tonalElevation = 12.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                    BottomDestination(Destination.HOME, destination, Icons.Outlined.Home) { featureDestination = null; destination = Destination.HOME }
                    BottomDestination(Destination.CHAT, destination, Icons.Outlined.Chat) { featureDestination = null; destination = Destination.CHAT }
                    Surface(
                        modifier = Modifier.size(58.dp).shadow(10.dp, CircleShape).clickable {
                            featureDestination = null
                            destination = Destination.VOICE
                        }, shape = CircleShape, color = MaterialTheme.colorScheme.primary
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Mic, contentDescription = "Start live voice input", tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                    }
                    BottomDestination(Destination.MEMORY, destination, Icons.Outlined.Memory) { featureDestination = null; destination = Destination.MEMORY }
                    BottomDestination(Destination.SETTINGS, destination, Icons.Outlined.Settings) { featureDestination = null; destination = Destination.SETTINGS }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            AppHeader(providerConfigured, destination == Destination.HOME && featureDestination == null,
                onMenuClick = { navigationScope.launch { drawerState.open() } },
                onNotificationsClick = { featureDestination = "Notifications" })
            if (featureDestination != null) {
                KayAiFeatureScreen(featureDestination!!) { selected ->
                    when (selected) {
                        "MEMORY" -> { featureDestination = null; destination = Destination.MEMORY }
                        "CHAT" -> { featureDestination = null; destination = Destination.CHAT }
                        "SETTINGS" -> { featureDestination = null; destination = Destination.SETTINGS }
                        else -> featureDestination = selected.lowercase().replaceFirstChar { it.uppercase() }
                    }
                }
            } else when (destination) {
                Destination.HOME -> HomeScreen(
                    providerConfigured = providerConfigured,
                    openChat = { destination = Destination.CHAT },
                    openSettings = { destination = Destination.SETTINGS },
                    openMemory = { destination = Destination.MEMORY },
                    openWeather = { pendingVoicePrompt = "Check the current weather in my location and explain how to get it if location access is unavailable."; destination = Destination.CHAT },
                    openMood = { pendingVoicePrompt = "Ask me one thoughtful question about how I am feeling today, then support me kindly."; destination = Destination.CHAT },
                    openPhoneActions = { featureDestination = "Phone Actions" },
                    openCall = { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL)) }.onFailure { Toast.makeText(context, "Phone dialler unavailable", Toast.LENGTH_SHORT).show() } },
                    openAlarm = { runCatching { context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }.onFailure { Toast.makeText(context, "Alarm app unavailable", Toast.LENGTH_SHORT).show() } },
                    openReminders = { pendingVoicePrompt = null; destination = Destination.CHAT },
                    openWhatsApp = { launchKnownApp(context, listOf("com.whatsapp", "com.whatsapp.w4b"), "WhatsApp") },
                    openYouTube = { launchKnownApp(context, listOf("com.google.android.youtube"), "YouTube") },
                    openMusic = { launchMusicApp(context) }
                )
                Destination.CHAT -> ChatScreen(secrets, initialPrompt = pendingVoicePrompt, onInitialPromptConsumed = { pendingVoicePrompt = null })
                Destination.VOICE -> KayAiLiveVoiceScreen(onClose = { destination = Destination.HOME })
                Destination.MEMORY -> MemoryScreen(MemoryStore(context))
                Destination.SETTINGS -> SettingsScreen(
                    secrets = secrets,
                    onProviderChanged = { providerConfigured = it },
                    themeMode = themeMode,
                    onThemeChanged = { selected -> themeMode = selected; context.getSharedPreferences(THEME_PREFS, android.content.Context.MODE_PRIVATE).edit().putString(THEME_KEY, selected).apply() }
                )
            }
        }
    }
    }
    }
    }
}

@Composable
private fun BottomDestination(item: Destination, current: Destination, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val selected = item == current
    Column(
        modifier = Modifier.width(58.dp).clickable(onClick = onClick).padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(icon, contentDescription = item.label,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp))
        Text(item.label, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun AppHeader(providerConfigured: Boolean, homeStyle: Boolean, onMenuClick: () -> Unit, onNotificationsClick: () -> Unit) {
    val foreground = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surfaceVariant
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.size(48.dp).shadow(12.dp, CircleShape).clickable { onMenuClick() },
            shape = CircleShape, color = surface
        ) {
            Icon(Icons.Outlined.Menu, "Open menu", tint = foreground, modifier = Modifier.padding(13.dp))
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text("KayAI", style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, color = foreground)
            if (!homeStyle) Text(if (providerConfigured) "AI provider key saved • test connection" else "Set up your AI provider",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
        Surface(
            modifier = Modifier.size(48.dp).shadow(12.dp, CircleShape).clickable(onClick = onNotificationsClick),
            shape = CircleShape, color = surface
        ) {
            Icon(Icons.Outlined.NotificationsNone, "Notifications", tint = foreground,
                modifier = Modifier.padding(13.dp))
        }
    }
}

@Composable
private fun HomeScreen(
    providerConfigured: Boolean,
    openChat: () -> Unit,
    openSettings: () -> Unit,
    openMemory: () -> Unit,
    openWeather: () -> Unit,
    openMood: () -> Unit,
    openPhoneActions: () -> Unit,
    openCall: () -> Unit,
    openAlarm: () -> Unit,
    openReminders: () -> Unit,
    openWhatsApp: () -> Unit,
    openYouTube: () -> Unit,
    openMusic: () -> Unit
) {
    val date = java.time.LocalDate.now()
    val dateLabel = date.format(java.time.format.DateTimeFormatter.ofPattern("d"))
    val monthLabel = date.format(java.time.format.DateTimeFormatter.ofPattern("EEE, MMM"))
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).background(MaterialTheme.colorScheme.background).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().shadow(10.dp, RoundedCornerShape(22.dp)),
            shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Bolt, null, tint = Color(0xFF438EDB), modifier = Modifier.size(26.dp))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(if (providerConfigured) "AI key saved • verify connection" else "Free setup • connect your AI",
                        color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    Text(if (providerConfigured) "API key is stored securely. Test it in Settings before use."
                        else "Choose an AI provider and add your API key in Settings",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = openSettings) {
                    Text(if (providerConfigured) "Settings" else "Activate", color = Color(0xFF438EDB))
                }
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Good day,", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold)
                Text("dost", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold)
            }
            Surface(
                shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.shadow(12.dp, RoundedCornerShape(22.dp))
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Bolt, null, tint = Color(0xFFE49B24))
                    Column(Modifier.padding(start = 8.dp)) {
                        Text("AI", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        Text(if (providerConfigured) "Key saved" else "Setup", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(248.dp).padding(vertical = 2.dp),
            contentAlignment = Alignment.Center) {
            KayAiAvatar(KayAiAvatarMood.IDLE, Modifier.size(236.dp))
        }

        Text("Phone controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeQuickAction("Call", Icons.Outlined.Call, Modifier.weight(1f), openCall)
            HomeQuickAction("Reminder", Icons.Outlined.NotificationsNone, Modifier.weight(1f), openReminders)
            HomeQuickAction("WhatsApp", Icons.Outlined.Chat, Modifier.weight(1f), openWhatsApp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeQuickAction("Music", Icons.Outlined.MusicNote, Modifier.weight(1f), openMusic)
            HomeQuickAction("YouTube", Icons.Outlined.PlayArrow, Modifier.weight(1f), openYouTube)
            HomeQuickAction("Alarm", Icons.Outlined.Alarm, Modifier.weight(1f), openAlarm)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeQuickAction("Phone apps", Icons.Outlined.Smartphone, Modifier.weight(1f), openPhoneActions)
            HomeQuickAction("Chat", Icons.Outlined.Chat, Modifier.weight(1f), openChat)
            HomeQuickAction("Settings", Icons.Outlined.Edit, Modifier.weight(1f), openSettings)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeQuickAction("Yaadein", Icons.Outlined.Favorite, Modifier.weight(1f), openMemory)
            HomeQuickAction("Mood", Icons.Outlined.Favorite, Modifier.weight(1f), openMood)
            HomeQuickAction("Weather", Icons.Outlined.CalendarToday, Modifier.weight(1f), openWeather)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeInfoTile("Aaj", dateLabel, monthLabel, Modifier.weight(1f))
            HomeInfoTile("AI", if (providerConfigured) "Ready" else "Setup", "Your assistant", Modifier.weight(1f), openSettings)
        }

        Surface(
            modifier = Modifier.fillMaxWidth().shadow(10.dp, RoundedCornerShape(28.dp)),
            shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AttachFile, "Attachment", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("  KayAI se kuch bhi poochho…", Modifier.weight(1f).clickable { openChat() },
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                Surface(
                    modifier = Modifier.size(44.dp).clickable { openChat() },
                    shape = CircleShape, color = MaterialTheme.colorScheme.surface
                ) {
                    Icon(Icons.Outlined.Send, "Open chat", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(12.dp))
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun OrbArtwork(modifier: Modifier = Modifier) {
    val pulseTransition = rememberInfiniteTransition(label = "KayAIOrbPulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    Box(modifier, contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension * 0.31f * pulse
            drawCircle(Color(0x22E77B9A), radius * 1.42f, center)
            drawCircle(Color(0x44E77B9A), radius * 1.18f, center, style = Stroke(width = 3.dp.toPx()))
            for (i in 0 until 96) {
                val angle = Math.PI * 2.0 * i / 96.0
                val inner = radius * 1.24f
                val outer = radius * if (i % 4 == 0) 1.42f else 1.34f
                drawLine(Color(0x66E77B9A), Offset(center.x + kotlin.math.cos(angle).toFloat() * inner,
                    center.y + kotlin.math.sin(angle).toFloat() * inner),
                    Offset(center.x + kotlin.math.cos(angle).toFloat() * outer,
                        center.y + kotlin.math.sin(angle).toFloat() * outer), strokeWidth = 1.2.dp.toPx())
            }
            drawCircle(Color(0xFF171019), radius, center)
            drawCircle(Color(0xFFFF8DAE), radius, center, style = Stroke(width = 5.dp.toPx()))
            for (i in 0 until 42) {
                val angle = i * 2.399
                val distance = radius * (0.12 + (i % 9) * 0.075)
                val x = center.x + kotlin.math.cos(angle).toFloat() * distance
                val y = center.y + kotlin.math.sin(angle).toFloat() * distance
                drawCircle(Color(0xFFFFC45B), (1.5 + (i % 3) * 0.55).dp.toPx(), Offset(x.toFloat(), y.toFloat()))
                if (i > 0) {
                    val prevAngle = (i - 1) * 2.399
                    val prevDistance = radius * (0.12 + ((i - 1) % 9) * 0.075)
                    drawLine(Color(0x66E8A34A),
                        Offset((center.x + kotlin.math.cos(prevAngle).toFloat() * prevDistance).toFloat(),
                            (center.y + kotlin.math.sin(prevAngle).toFloat() * prevDistance).toFloat()),
                        Offset(x.toFloat(), y.toFloat()), strokeWidth = 0.7.dp.toPx())
                }
            }
        }
        Icon(Icons.Outlined.AutoAwesome, null, tint = Color(0xFFFFD17B),
            modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun HomeQuickAction(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.height(62.dp).shadow(10.dp, RoundedCornerShape(24.dp)).clickable { onClick() },
        shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(icon, null, tint = Color(0xFF2868AE), modifier = Modifier.size(20.dp))
            Text("  $title", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun HomeInfoTile(
    title: String,
    value: String,
    detail: String,
    modifier: Modifier,
    onClick: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.height(124.dp).shadow(8.dp, RoundedCornerShape(25.dp))
            .let { base -> if (onClick != null) base.clickable(onClick = onClick) else base },
        shape = RoundedCornerShape(25.dp), color = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            Text(value, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold, maxLines = 1)
            Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 2)
        }
    }
}

@Composable
private fun ChatScreen(secrets: SecureSecretStore, initialPrompt: String? = null, onInitialPromptConsumed: () -> Unit = {}) {
    val context = LocalContext.current
    val store = remember { ChatStore(context) }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    fun sendPrompt(prompt: String, speakReply: Boolean) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty() || busy) return
        draft = ""
        error = null
        val phoneAction = PhoneActionDispatcher.execute(context, cleanPrompt)
        if (phoneAction.handled) {
            val userMessage = ChatMessage(System.currentTimeMillis(), cleanPrompt, true)
            messages.add(userMessage)
            store.append(StoredMessage(userMessage.id, cleanPrompt, true, userMessage.id))
            val actionReply = ChatMessage(System.currentTimeMillis() + 1, phoneAction.message, false)
            messages.add(actionReply)
            store.append(StoredMessage(actionReply.id, actionReply.text, false, actionReply.id))
            if (speakReply) {
                if (KayAiNeuralVoice.isModelInstalled(context)) {
                    scope.launch {
                        val voicePrefs = context.getSharedPreferences("kayai_voice_studio", android.content.Context.MODE_PRIVATE)
                        val isHindi = voicePrefs.getString("language", "hinglish") == "hindi" || phoneAction.message.any { it.code in 0x0900..0x097F }
                        runCatching { KayAiNeuralVoice.speakPreview(context, phoneAction.message.take(500), isHindi, voicePrefs.getFloat("speed", 1f).coerceIn(0.75f, 1.25f)) }
                            .onFailure { error = "KayAI neural voice failed: " + (it.message ?: "unknown error") }
                    }
                } else error = "Download KayAI neural voice in Voice Studio to hear spoken replies. Google/device TTS is disabled."
            }
            return
        }
        val userMessage = ChatMessage(System.currentTimeMillis(), cleanPrompt, true)
        messages.add(userMessage)
        store.append(StoredMessage(userMessage.id, cleanPrompt, true, userMessage.id))
        activeJob = scope.launch {
            busy = true
            try {
                val prefs = context.getSharedPreferences("kayai_ai_settings", android.content.Context.MODE_PRIVATE)
                val provider = AiProvider.fromId(prefs.getString("provider_id", "gemini"))
                val secretName = if (provider == AiProvider.GEMINI) "gemini.api_key" else "provider.${provider.id}.api_key"
                val key = secrets.get(secretName)
                    ?: throw IllegalStateException("API key for ${provider.title} is missing. Open Settings to add it.")
                val featurePrefs = context.getSharedPreferences("kayai_feature_data", android.content.Context.MODE_PRIVATE)
                val assistantRules = buildString {
                    append(featurePrefs.getString("assistant_rules", "").orEmpty().trim().take(3_000))
                    append("\\n[CHARACTER / RESPONSE STYLE]\\n")
                    append(featurePrefs.getString("character_profile", "Warm, natural, confident Hindi-English assistant.").orEmpty().trim().take(2_000))
                    append("\\n[SOUL / CORE VALUES]\\n")
                    append(featurePrefs.getString("soul_profile", "Be honest, helpful, respect privacy, and ask before sensitive actions.").orEmpty().trim().take(2_000))
                    append("\\n[USER-DEFINED SKILLS]\\n")
                    append(featurePrefs.getString("skills_profile", "").orEmpty().trim().take(3_000))
                }.take(8_000)
                val agentRuntime = KayAiAgentRuntime(context)
                val agentPlan = KayAiAgentPlanner.plan(cleanPrompt)
                val memoryAwarePrompt = agentRuntime.prepareUserText(cleanPrompt, agentPlan)
                val history = messages.takeLast(20).map { message ->
                    val text = if (message.id == userMessage.id) {
                        buildString {
                            if (assistantRules.isNotBlank()) {
                                append("Assistant rules (follow these):\\n")
                                append(assistantRules)
                                append("\\n\\n")
                            }
                            append(memoryAwarePrompt)
                        }
                    } else message.text
                    GeminiTurn(if (message.fromUser) "user" else "model", text)
                }
                val selectedModel = prefs.getString("model_id.${provider.id}", provider.defaultModel)
                    ?.takeIf { it.isNotBlank() } ?: provider.defaultModel
                val agentStartedAt = System.currentTimeMillis()
                val answer = try {
                    val generated = if (provider == AiProvider.GEMINI) {
                        GeminiClient(key, selectedModel).generate(history)
                    } else {
                        ProviderApiClient(provider, key, selectedModel).generate(history)
                    }
                    agentRuntime.record(provider.id, agentPlan, agentStartedAt, success = true)
                    generated
                } catch (failure: Exception) {
                    agentRuntime.record(provider.id, agentPlan, agentStartedAt, success = false)
                    throw failure
                }
                val reply = ChatMessage(System.currentTimeMillis(), answer, false)
                messages.add(reply)
                store.append(StoredMessage(reply.id, reply.text, false, reply.id))
                if (speakReply) {
                    if (KayAiNeuralVoice.isModelInstalled(context)) {
                        val voicePrefs = context.getSharedPreferences("kayai_voice_studio", android.content.Context.MODE_PRIVATE)
                        val isHindi = voicePrefs.getString("language", "hinglish") == "hindi" || answer.any { it.code in 0x0900..0x097F }
                        KayAiNeuralVoice.speakPreview(context, answer.take(500), isHindi, voicePrefs.getFloat("speed", 1f).coerceIn(0.75f, 1.25f))
                    } else error = "Download KayAI neural voice in Voice Studio to hear spoken replies. Google/device TTS is disabled."
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                error = "Response cancelled."
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "Unable to get a response. Check your connection and API key."
            } finally {
                busy = false
                activeJob = null
            }
        }
    }

    LaunchedEffect(initialPrompt) {
        if (!initialPrompt.isNullOrBlank()) {
            sendPrompt(initialPrompt, true)
            onInitialPromptConsumed()
        }
    }

    LaunchedEffect(Unit) {
        messages.clear()
        messages.addAll(store.load().map { ChatMessage(it.id, it.text, it.fromUser) })
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Conversation", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                store.clear()
                messages.clear()
                error = null
            }, enabled = !busy && messages.isNotEmpty()) { Text("Clear") }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (messages.isEmpty()) item {
                Text("Your conversation will appear here. Messages are saved locally on this device.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
            }
            items(messages, key = { it.id }) { message -> MessageBubble(message) }
            if (busy) item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("KayAI is thinking…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        error?.let { Text(it, color = Color(0xFFFF8F8F), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp)) }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft, onValueChange = { draft = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Message KayAI") }, maxLines = 4, enabled = !busy
            )
            if (busy) {
                OutlinedButton(onClick = { activeJob?.cancel() }, modifier = Modifier.padding(start = 6.dp)) {
                    Text("Stop")
                }
            } else {
                Button(
                    onClick = { sendPrompt(draft, false) },
                    enabled = draft.isNotBlank(), modifier = Modifier.padding(start = 6.dp)
                ) { Icon(Icons.Outlined.Send, contentDescription = "Send message") }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start) {
        Surface(
            color = if (message.fromUser) Color(0xFF342D52) else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp)
        ) {
            Text(message.text, Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MemoryScreen(store: MemoryStore) {
    val memories = remember { mutableStateListOf<String>() }
    var draft by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { memories.clear(); memories.addAll(store.all()) }

    Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Your memories", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text("These notes stay on this device. Add only information you want KayAI to retain. You can remove any item or clear all.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(draft, { draft = it }, Modifier.weight(1f), label = { Text("Add a memory") }, maxLines = 3)
            Button(onClick = {
                runCatching { store.add(draft) }.onSuccess { memories.clear(); memories.addAll(store.all()); draft = "" }
            }, enabled = draft.isNotBlank(), modifier = Modifier.padding(start = 6.dp)) { Text("Add") }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${memories.size} saved", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { confirmClear = true }, enabled = memories.isNotEmpty()) { Text("Clear all") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(memories) { memory ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(memory, Modifier.weight(1f))
                        TextButton(onClick = { store.remove(memory); memories.remove(memory) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete memory")
                        }
                    }
                }
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear all memories?") },
        text = { Text("This permanently removes all locally saved memory notes.") },
        confirmButton = { TextButton(onClick = { store.clear(); memories.clear(); confirmClear = false }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
    )
}

@Composable
private fun SettingsScreen(secrets: SecureSecretStore, onProviderChanged: (Boolean) -> Unit, themeMode: String, onThemeChanged: (String) -> Unit) {
    val context = LocalContext.current
    var key by remember { mutableStateOf("") }
    var providerId by remember {
        mutableStateOf(context.getSharedPreferences("kayai_ai_settings", android.content.Context.MODE_PRIVATE)
            .getString("provider_id", "gemini") ?: "gemini")
    }
    val provider = AiProvider.fromId(providerId)
    var providerMenuExpanded by remember { mutableStateOf(false) }
    var modelId by remember { mutableStateOf(provider.defaultModel) }
    val providerIdValid = provider.id == providerId
    val secretName = if (provider == AiProvider.GEMINI) "gemini.api_key" else "provider.${provider.id}.api_key"
    var saved by remember { mutableStateOf(secrets.contains(secretName)) }
    var status by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(providerId) {
        saved = secrets.contains(secretName)
        key = ""
        modelId = context.getSharedPreferences("kayai_ai_settings", android.content.Context.MODE_PRIVATE)
            .getString("model_id.${provider.id}", provider.defaultModel) ?: provider.defaultModel
        status = null
    }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var wakeEnabled by remember { mutableStateOf(context.getSharedPreferences("kayai_voice_state", android.content.Context.MODE_PRIVATE).getBoolean("enabled", false)) }
    var wakeStatus by remember { mutableStateOf<String?>(null) }
    val wakePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val audioGranted = grants[android.Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (audioGranted) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, com.kayai.assistant.voice.WakeWordService::class.java).setAction(com.kayai.assistant.voice.WakeWordService.ACTION_START))
                wakeEnabled = true
                context.getSharedPreferences("kayai_voice_state", android.content.Context.MODE_PRIVATE).edit().putBoolean("enabled", true).apply()
                wakeStatus = "Wake-word service started. Keep its notification visible."
            }.onFailure { wakeStatus = it.message ?: "Could not start voice service." }
        } else wakeStatus = "Microphone permission is required. Enable it in Android Settings to use wake words."
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("iOS-inspired appearance", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("light" to "Light", "dark" to "Dark", "amoled" to "AMOLED").forEach { (mode, label) ->
                        val selected = themeMode == mode
                        Surface(
                            modifier = Modifier.weight(1f).clickable { onThemeChanged(mode) },
                            shape = RoundedCornerShape(15.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
                        ) {
                            Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(label, color = MaterialTheme.colorScheme.onSurface, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                                Text(if (selected) "Selected" else "Tap to apply", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
        Text("AI provider", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose AI provider", fontWeight = FontWeight.SemiBold)
                Box {
                    OutlinedButton(onClick = { providerMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(provider.title + if (provider.freeTierNote != null) " • Free tier" else " • API key")
                    }
                    DropdownMenu(expanded = providerMenuExpanded, onDismissRequest = { providerMenuExpanded = false }) {
                        AiProvider.values().forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(option.title, fontWeight = FontWeight.SemiBold)
                                        Text(if (option.freeTierNote != null) "Free tier / developer access" else "Bring your own API key",
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                onClick = { providerId = option.id; providerMenuExpanded = false }
                            )
                        }
                    }
                }
                provider.freeTierNote?.let {
                    Text(it + " Free quotas and access can change; check your provider dashboard before relying on it.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Text("Model ID", fontWeight = FontWeight.Medium)
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it.trim().take(160) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Model ID") },
                    supportingText = { Text("Default: ${provider.defaultModel}. You can enter another model supported by this provider.") },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { modelId = provider.defaultModel }, enabled = modelId != provider.defaultModel) {
                        Text("Reset model")
                    }
                    Button(onClick = {
                        context.getSharedPreferences("kayai_ai_settings", android.content.Context.MODE_PRIVATE)
                            .edit()
                            .putString("provider_id", provider.id)
                            .putString("model_id.${provider.id}", modelId.ifBlank { provider.defaultModel })
                            .apply()
                        providerId = provider.id
                        onProviderChanged(secrets.contains(secretName))
                        status = "Provider and model saved. API key remains encrypted on this device."
                    }, enabled = providerIdValid && modelId.matches(Regex("[a-zA-Z0-9._:/-]{1,160}")) && !working) { Text("Use provider") }
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Key, contentDescription = null, tint = Accent)
                    Text(" ${provider.title} • ${provider.defaultModel}", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(if (saved) "Saved" else "Not set", color = if (saved) Color(0xFF8DD9D0) else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("Add your own API key. It is encrypted with Android Keystore and stored only on this device; provider usage may incur charges under your account.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                if (provider.keyUrl.isNotBlank()) {
                    OutlinedButton(onClick = {
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(provider.keyUrl))
                        runCatching { context.startActivity(intent) }
                            .onFailure { status = "Unable to open ${provider.title} key page: ${it.message}" }
                    }) { Text("Get ${provider.title} API key") }
                }
                OutlinedTextField(
                    value = key, onValueChange = { key = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("${provider.title} API key") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        runCatching { secrets.put(secretName, key.trim()) }
                            .onSuccess { saved = true; onProviderChanged(secrets.contains(secretName)); key = ""; status = "API key encrypted and saved on this device." }
                            .onFailure { status = it.message ?: "Could not save API key." }
                    }, enabled = key.isNotBlank() && !working) { Text("Save securely") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            working = true
                            status = null
                            try {
                                val candidate = key.trim().ifBlank { secrets.get(secretName).orEmpty() }
                                if (candidate.isBlank()) error("Enter or save an API key first.")
                                val selectedModel = modelId.ifBlank { provider.defaultModel }
                                val result = if (provider == AiProvider.GEMINI) {
                                    GeminiClient(candidate, selectedModel).test()
                                } else {
                                    ProviderApiClient(provider, candidate, selectedModel).test()
                                }
                                status = "Connection successful: $result"
                            } catch (failure: Exception) {
                                status = failure.message ?: "Connection test failed."
                            } finally { working = false }
                        }
                    }, enabled = !working && (key.isNotBlank() || saved)) {
                        if (working) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Test connection")
                    }
                }
                if (saved) TextButton(onClick = {
                    runCatching { secrets.remove(secretName) }
                        .onSuccess { saved = false; onProviderChanged(false); status = "Saved API key removed from this device." }
                        .onFailure { status = it.message ?: "Could not remove API key." }
                }) { Text("Remove saved key") }
                status?.let { Text(it, color = if (it.startsWith("Connection successful") || it.startsWith("API key encrypted")) Color(0xFF8DD9D0) else Color(0xFFFF9B9B), style = MaterialTheme.typography.bodySmall) }
            }
        }
        VoiceStudioSettings()
        HorizontalDivider(color = Color(0xFF292C39))
        Text("Voice assistant", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Mic, contentDescription = null, tint = Accent)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("Hey Kay wake word", fontWeight = FontWeight.SemiBold)
                        Text(if (wakeEnabled) "Listening service is enabled" else "Screen-off listening is disabled", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(if (wakeEnabled) "ON" else "OFF", color = if (wakeEnabled) Color(0xFF8DD9D0) else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("Say “Hey Kay”, “Hello Kay” or “Wake up Kay”. The microphone stays active while this visible service runs and may use extra battery. Speech recognition availability and offline language packs depend on your phone.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val permissions = mutableListOf(android.Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= 33) permissions.add(android.Manifest.permission.POST_NOTIFICATIONS)
                        val missing = permissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
                        if (missing.isEmpty()) {
                            runCatching {
                                ContextCompat.startForegroundService(context, Intent(context, com.kayai.assistant.voice.WakeWordService::class.java).setAction(com.kayai.assistant.voice.WakeWordService.ACTION_START))
                                wakeEnabled = true
                                context.getSharedPreferences("kayai_voice_state", android.content.Context.MODE_PRIVATE).edit().putBoolean("enabled", true).apply()
                                wakeStatus = "Wake-word service started."
                            }.onFailure { wakeStatus = it.message ?: "Could not start voice service." }
                        } else wakePermissionLauncher.launch(missing.toTypedArray())
                    }, enabled = !wakeEnabled) { Text("Enable wake word") }
                    OutlinedButton(onClick = {
                        context.startService(Intent(context, com.kayai.assistant.voice.WakeWordService::class.java).setAction(com.kayai.assistant.voice.WakeWordService.ACTION_STOP))
                        wakeEnabled = false
                        context.getSharedPreferences("kayai_voice_state", android.content.Context.MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
                        wakeStatus = "Wake-word listening stopped."
                    }, enabled = wakeEnabled) { Text("Stop") }
                }
                wakeStatus?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            }
        }
        HorizontalDivider(color = Color(0xFF292C39))
        Text("Privacy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Chat history and manually added memory notes are stored locally. API keys use Android Keystore encryption. Wake-word listening is opt-in, uses a visible microphone foreground-service notification, and can be stopped at any time. KayAI prefers Android's on-device speech recognizer when available; otherwise the device's system speech service may process audio according to its own privacy settings. After a wake phrase, recognized commands are handled locally when supported or sent to your selected AI provider for a reply.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
