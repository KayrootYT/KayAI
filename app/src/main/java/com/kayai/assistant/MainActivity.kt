package com.kayai.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Chat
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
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
import com.kayai.assistant.ai.GeminiClient
import com.kayai.assistant.ai.GeminiTurn
import com.kayai.assistant.data.ChatStore
import com.kayai.assistant.data.MemoryStore
import com.kayai.assistant.data.StoredMessage
import com.kayai.assistant.security.SecureSecretStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val Ink = Color(0xFF090A10)
private val Panel = Color(0xFF171925)
private val Muted = Color(0xFFADB0C0)
private val Accent = Color(0xFFB8A6FF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { KayAiTheme { KayAiApp() } }
    }
}

private enum class Destination(val label: String) {
    HOME("Home"), CHAT("Chat"), MEMORY("Memory"), SETTINGS("Settings")
}

private data class ChatMessage(val id: Long, val text: String, val fromUser: Boolean)

@Composable
private fun KayAiTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Accent, secondary = Color(0xFF8DD9D0),
        background = Ink, surface = Panel
    ), content = content)
}

@Composable
private fun KayAiApp() {
    val context = LocalContext.current
    val secrets = remember { SecureSecretStore(context) }
    var destination by remember { mutableStateOf(Destination.HOME) }
    var providerConfigured by remember { mutableStateOf(secrets.contains("gemini.api_key")) }

    Scaffold(
        containerColor = Ink,
        bottomBar = {
            NavigationBar(containerColor = Panel) {
                Destination.values().forEach { item ->
                    val icon = when (item) {
                        Destination.HOME -> Icons.Outlined.Home
                        Destination.CHAT -> Icons.Outlined.Chat
                        Destination.MEMORY -> Icons.Outlined.Memory
                        Destination.SETTINGS -> Icons.Outlined.Settings
                    }
                    NavigationBarItem(
                        selected = destination == item,
                        onClick = { destination = item },
                        icon = { Icon(icon, contentDescription = item.label) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            AppHeader(providerConfigured)
            when (destination) {
                Destination.HOME -> HomeScreen(
                    providerConfigured = providerConfigured,
                    openChat = { destination = Destination.CHAT },
                    openSettings = { destination = Destination.SETTINGS },
                    openMemory = { destination = Destination.MEMORY }
                )
                Destination.CHAT -> ChatScreen(secrets)
                Destination.MEMORY -> MemoryScreen(MemoryStore(context))
                Destination.SETTINGS -> SettingsScreen(
                    secrets = secrets,
                    onProviderChanged = { providerConfigured = it }
                )
            }
        }
    }
}

@Composable
private fun AppHeader(providerConfigured: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(Modifier.size(42.dp), shape = CircleShape, color = Color(0xFF28233D)) {
            Icon(Icons.Outlined.AutoAwesome, "KayAI", tint = Accent, modifier = Modifier.padding(10.dp))
        }
        Column(Modifier.padding(start = 12.dp)) {
            Text("KayAI", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(if (providerConfigured) "AI provider connected" else "Set up your AI provider",
                style = MaterialTheme.typography.labelMedium, color = Muted)
        }
        Spacer(Modifier.weight(1f))
        Surface(shape = RoundedCornerShape(20.dp), color = if (providerConfigured) Color(0xFF19352F) else Color(0xFF342B1C)) {
            Text(if (providerConfigured) "READY" else "SETUP", Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                color = if (providerConfigured) Color(0xFF8DD9D0) else Color(0xFFFFD38A),
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun HomeScreen(providerConfigured: Boolean, openChat: () -> Unit, openSettings: () -> Unit, openMemory: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Your assistant space", color = Muted, style = MaterialTheme.typography.labelLarge)
                Text("What can I help you with?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (providerConfigured) "KayAI is ready to answer using your configured Gemini account."
                    else "Connect your Gemini API key to enable real AI responses. Your key is encrypted on this device.",
                    color = Muted
                )
                Button(onClick = if (providerConfigured) openChat else openSettings) {
                    Text(if (providerConfigured) "Start a conversation" else "Connect AI provider")
                }
            }
        }
        Text("Workspace", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        HomeAction("Chat with KayAI", "Ask questions and continue saved conversations", openChat)
        HomeAction("AI provider", "Configure and test your Gemini API key", openSettings)
        HomeAction("Privacy-first memory", "Review and remove saved notes on this device", openMemory)
    }
}

@Composable
private fun HomeAction(title: String, description: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(description, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ChatScreen(secrets: SecureSecretStore) {
    val context = LocalContext.current
    val store = remember { ChatStore(context) }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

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
                    color = Muted, modifier = Modifier.padding(vertical = 24.dp))
            }
            items(messages, key = { it.id }) { message -> MessageBubble(message) }
            if (busy) item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("KayAI is thinking…", color = Muted)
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
                    onClick = {
                        val prompt = draft.trim()
                        if (prompt.isNotEmpty()) {
                            draft = ""
                            error = null
                            val userMessage = ChatMessage(System.currentTimeMillis(), prompt, true)
                            messages.add(userMessage)
                            store.append(StoredMessage(userMessage.id, prompt, true, userMessage.id))
                            activeJob = scope.launch {
                                busy = true
                                try {
                                    val key = secrets.get("gemini.api_key")
                                        ?: throw IllegalStateException("Gemini API key missing. Open Settings to add it.")
                                    val history = messages.takeLast(20).map { message ->
                                        GeminiTurn(if (message.fromUser) "user" else "model", message.text)
                                    }
                                    val answer = GeminiClient(key).generate(history)
                                    val reply = ChatMessage(System.currentTimeMillis(), answer, false)
                                    messages.add(reply)
                                    store.append(StoredMessage(reply.id, reply.text, false, reply.id))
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
                    },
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
            color = if (message.fromUser) Color(0xFF342D52) else Panel,
            shape = RoundedCornerShape(18.dp)
        ) {
            Text(message.text, Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                color = Color(0xFFF1F0F8), style = MaterialTheme.typography.bodyMedium)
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
        Text("These notes stay on this device. Add only information you want KayAI to retain. You can remove any item or clear all.", color = Muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(draft, { draft = it }, Modifier.weight(1f), label = { Text("Add a memory") }, maxLines = 3)
            Button(onClick = {
                runCatching { store.add(draft) }.onSuccess { memories.clear(); memories.addAll(store.all()); draft = "" }
            }, enabled = draft.isNotBlank(), modifier = Modifier.padding(start = 6.dp)) { Text("Add") }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${memories.size} saved", color = Muted)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { confirmClear = true }, enabled = memories.isNotEmpty()) { Text("Clear all") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(memories) { memory ->
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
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
private fun SettingsScreen(secrets: SecureSecretStore, onProviderChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    var key by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(secrets.contains("gemini.api_key")) }
    var status by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text("AI provider", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Key, contentDescription = null, tint = Accent)
                    Text(" Gemini 3.5 Flash-Lite", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(if (saved) "Saved" else "Not set", color = if (saved) Color(0xFF8DD9D0) else Muted)
                }
                Text("Create a key in Google AI Studio. KayAI stores it encrypted with Android Keystore and does not include it in chat backups.", color = Muted, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://aistudio.google.com/app/apikey"))
                    runCatching { context.startActivity(intent) }
                        .onFailure { status = "Unable to open Google AI Studio: ${it.message}" }
                }) { Text("Google AI Studio: aistudio.google.com/app/apikey") }
                OutlinedTextField(
                    value = key, onValueChange = { key = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Gemini API key") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        runCatching { secrets.put("gemini.api_key", key.trim()) }
                            .onSuccess { saved = true; onProviderChanged(true); key = ""; status = "API key encrypted and saved on this device." }
                            .onFailure { status = it.message ?: "Could not save API key." }
                    }, enabled = key.isNotBlank() && !working) { Text("Save securely") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            working = true
                            status = null
                            try {
                                val candidate = key.trim().ifBlank { secrets.get("gemini.api_key").orEmpty() }
                                if (candidate.isBlank()) error("Enter or save an API key first.")
                                val result = GeminiClient(candidate).test()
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
                    runCatching { secrets.remove("gemini.api_key") }
                        .onSuccess { saved = false; onProviderChanged(false); status = "Saved API key removed from this device." }
                        .onFailure { status = it.message ?: "Could not remove API key." }
                }) { Text("Remove saved key") }
                status?.let { Text(it, color = if (it.startsWith("Connection successful") || it.startsWith("API key encrypted")) Color(0xFF8DD9D0) else Color(0xFFFF9B9B), style = MaterialTheme.typography.bodySmall) }
            }
        }
        HorizontalDivider(color = Color(0xFF292C39))
        Text("Privacy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Chat history and manually added memory notes are stored locally. API keys use Android Keystore encryption. No background microphone, accessibility, notification, or contact access is enabled by this foundation.", color = Muted)
    }
}
