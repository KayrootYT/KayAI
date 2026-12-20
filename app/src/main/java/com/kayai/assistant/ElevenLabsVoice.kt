package com.kayai.assistant

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object ElevenLabsVoice {
    const val SECRET_NAME = "elevenlabs.api_key"
    const val VOICE_ID = "u85ZUJcrmMUUrog2JcvZ"
    const val VOICE_NAME = "Shivani – Warm Hinglish Storyteller"
    private const val MODEL_ID = "eleven_multilingual_v2"

    suspend fun testConnection(apiKey: String): String = withContext(Dispatchers.IO) {
        val connection = (URL("https://api.elevenlabs.io/v1/user").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("xi-api-key", apiKey)
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("ElevenLabs rejected the key (HTTP $code). " + detail.take(240))
            }
            "ElevenLabs account connected."
        } finally {
            connection.disconnect()
        }
    }

    suspend fun synthesize(
        apiKey: String,
        text: String,
        voiceId: String = VOICE_ID,
        speed: Double = 1.0,
        style: Double = 0.35,
        stability: Double = 0.38
    ): ByteArray = withContext(Dispatchers.IO) {
        require(voiceId.matches(Regex("[A-Za-z0-9_-]{5,80}"))) { "Enter a valid ElevenLabs voice ID." }
        val connection = (URL("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_44100_128").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("xi-api-key", apiKey)
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "audio/mpeg")
        }
        try {
            val payload = JSONObject()
                .put("text", text.take(2500))
                .put("model_id", MODEL_ID)
                .put("voice_settings", JSONObject()
                    .put("stability", stability.coerceIn(0.0, 1.0))
                    .put("similarity_boost", 0.78)
                    .put("style", style.coerceIn(0.0, 1.0))
                    .put("speed", speed.coerceIn(0.7, 1.2)))
                .toString()
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("ElevenLabs speech request failed (HTTP $code). " + detail.take(240))
            }
            connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                input.copyTo(output)
                output.toByteArray()
            }.also { check(it.isNotEmpty()) { "ElevenLabs returned empty audio." } }
        } finally {
            connection.disconnect()
        }
    }
}
