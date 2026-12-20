package com.kayai.assistant

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun WhatsAppDraftScreen() {
    val context = LocalContext.current
    var phone by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var showReview by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val digits = phone.filter(Char::isDigit)
    val validPhone = digits.length in 8..15
    val canReview = validPhone && message.isNotBlank()

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("WhatsApp", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Prepare a message and review it before opening WhatsApp. KayAI never sends the message automatically.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Recipient", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' || ch == '-' || ch == '(' || ch == ')' }.take(24) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Phone with country code") },
                    placeholder = { Text("e.g. +91 9876543210") },
                    supportingText = { Text("Enter country code; spaces and symbols are ignored.") },
                    singleLine = true
                )
                Text("Message draft", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it.take(4000) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Write your message") },
                    placeholder = { Text("Type a WhatsApp message…") },
                    minLines = 5,
                    maxLines = 10
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text("${message.length}/4000", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
                Button(onClick = { showReview = true; status = null }, enabled = canReview, modifier = Modifier.fillMaxWidth()) {
                    Text("Review and continue")
                }
                if (!validPhone && phone.isNotBlank()) {
                    Text("Enter a valid international number with 8–15 digits.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            }
        }
        Text(
            "Privacy: the number and draft are used to create a WhatsApp click-to-chat link. KayAI does not read your WhatsApp chats or request SMS/contact permissions.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
    }

    if (showReview) {
        AlertDialog(
            onDismissRequest = { showReview = false },
            title = { Text("Review WhatsApp message") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("To: +${digits}")
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Text(message.trim(), Modifier.padding(12.dp))
                    }
                    Text("WhatsApp will open with this draft. You must press Send there.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showReview = false
                    val link = Uri.parse("https://wa.me/$digits?text=${Uri.encode(message.trim())}")
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, link))
                        status = "WhatsApp link opened. Review the chat and press Send yourself."
                    }.onFailure {
                        status = "Could not open WhatsApp or a browser: ${it.message ?: "unknown error"}"
                    }
                }) { Text("Open WhatsApp") }
            },
            dismissButton = { TextButton(onClick = { showReview = false }) { Text("Edit") } }
        )
    }
}
