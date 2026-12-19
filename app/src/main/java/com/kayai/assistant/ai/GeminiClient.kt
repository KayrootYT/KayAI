package com.kayai.assistant.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GeminiTurn(val role: String, val text: String)

class GeminiClient(
    private val apiKey: String,
    private val model: String = "gemini-2.5-flash"
) {
    init { require(apiKey.isNotBlank()) { "Gemini API key is required" } }

    suspend fun generate(prompt: String): String =
        generate(listOf(GeminiTurn("user", prompt)))

    suspend fun generate(history: List<GeminiTurn>): String = withContext(Dispatchers.IO) {
        require(history.isNotEmpty() && history.any { it.role == "user" && it.text.isNotBlank() }) {
            "Conversation cannot be empty"
        }
        val encodedKey = URLEncoder.encode(apiKey, Charsets.UTF_8.name())
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$encodedKey"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val contents = org.json.JSONArray()
            history.filter { it.role == "user" || it.role == "model" }.forEach { turn ->
                if (turn.text.isNotBlank()) {
                    contents.put(JSONObject().put("role", turn.role).put(
                        "parts", org.json.JSONArray().put(JSONObject().put("text", turn.text))
                    ))
                }
            }
            val payload = JSONObject()
                .put("contents", contents)
                .put("generationConfig", JSONObject().put("temperature", 0.7).put("maxOutputTokens", 2048))
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            val json = runCatching { JSONObject(response) }.getOrNull()
                ?: throw GeminiException("AI provider returned an unreadable response (HTTP $status)")
            if (status !in 200..299) {
                val message = json.optJSONObject("error")?.optString("message")
                    ?.takeIf { it.isNotBlank() } ?: "Gemini request failed (HTTP $status)"
                throw GeminiException(message)
            }
            val candidates = json.optJSONArray("candidates")
            val parts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            val answer = buildString {
                if (parts != null) for (index in 0 until parts.length()) {
                    val text = parts.optJSONObject(index)?.optString("text").orEmpty()
                    if (text.isNotBlank()) {
                        if (isNotEmpty()) append('\n')
                        append(text)
                    }
                }
            }.trim()
            if (answer.isBlank()) throw GeminiException("Gemini returned no text. Try again.")
            answer
        } finally {
            connection.disconnect()
        }
    }

    suspend fun test(): String = generate("Reply with exactly: KayAI connection successful.")
}

class GeminiException(message: String) : Exception(message)
