package com.kayai.assistant.ai

import android.content.Context
import com.kayai.assistant.security.SecureSecretStore

/** Shared BYOK entry point for non-chat AI tools. */
object FeatureAiService {
    suspend fun generateResponse(context: Context, prompt: String): String {
        require(prompt.isNotBlank()) { "Enter a request first." }
        val appContext = context.applicationContext
        val preferences = appContext.getSharedPreferences("kayai_ai_settings", Context.MODE_PRIVATE)
        val provider = AiProvider.fromId(preferences.getString("provider_id", "gemini"))
        val secretName = if (provider == AiProvider.GEMINI) "gemini.api_key" else "provider.${provider.id}.api_key"
        val key = SecureSecretStore(appContext).get(secretName)
            ?: throw IllegalStateException("No API key is saved for ${provider.title}. Configure it in Settings first.")
        val turns = listOf(GeminiTurn("user", prompt.trim().take(8_000)))
        val result = if (provider == AiProvider.GEMINI) {
            GeminiClient(key).generate(turns)
        } else {
            ProviderApiClient(provider, key).generate(turns)
        }
        return result.trim().takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("The selected AI provider returned an empty response.")
    }

    suspend fun generateConversationResponse(context: Context, history: List<GeminiTurn>): String {
        require(history.isNotEmpty() && history.any { it.role == "user" && it.text.isNotBlank() }) {
            "Voice conversation is empty."
        }
        val appContext = context.applicationContext
        val preferences = appContext.getSharedPreferences("kayai_ai_settings", Context.MODE_PRIVATE)
        val provider = AiProvider.fromId(preferences.getString("provider_id", "gemini"))
        val secretName = if (provider == AiProvider.GEMINI) "gemini.api_key" else "provider.${provider.id}.api_key"
        val key = SecureSecretStore(appContext).get(secretName)
            ?: throw IllegalStateException("No API key is saved for ${provider.title}. Configure it in Settings first.")
        val boundedHistory = history.takeLast(24).map { turn ->
            if (turn.role == "user") turn.copy(text = turn.text.take(8_000))
            else turn.copy(text = turn.text.take(4_000))
        }.toMutableList()
        // Live Voice is a spoken conversation: answer the latest request, not a long essay.
        val latestUserIndex = boundedHistory.indexOfLast { it.role == "user" }
        if (latestUserIndex >= 0) {
            val latestUserText = boundedHistory[latestUserIndex].text
            boundedHistory[latestUserIndex] = boundedHistory[latestUserIndex].copy(
                text = "You are speaking in a natural, concise Hindi/English voice conversation. " +
                    "Listen to the user's latest request and answer it directly. Never repeat or read the user's message back. " +
                    "Keep ordinary replies to 1-3 short sentences; use more detail only when the user explicitly asks. " +
                    "Do not narrate that you are an AI or list unrelated capabilities.\n\nUser said: " + latestUserText
            )
        }
        val result = if (provider == AiProvider.GEMINI) {
            GeminiClient(key).generate(boundedHistory)
        } else {
            ProviderApiClient(provider, key).generate(boundedHistory)
        }
        return result.trim().takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("The selected AI provider returned an empty response.")
    }

    suspend fun generate(context: Context, instruction: String): String {
        require(instruction.isNotBlank()) { "Enter a request first." }
        val appContext = context.applicationContext
        val preferences = appContext.getSharedPreferences("kayai_ai_settings", Context.MODE_PRIVATE)
        val provider = AiProvider.fromId(preferences.getString("provider_id", "gemini"))
        val secretName = if (provider == AiProvider.GEMINI) "gemini.api_key" else "provider.${provider.id}.api_key"
        val key = SecureSecretStore(appContext).get(secretName)
            ?: throw IllegalStateException("No API key is saved for ${provider.title}. Configure it in Settings first.")
        val prompt = "You are KayAI's marketing assistant. Create useful, accurate, non-deceptive marketing material. Do not invent product claims, prices, testimonials, guarantees or statistics. Ask for missing facts instead of making them up.\n\nUser request:\n${instruction.trim().take(8_000)}"
        val turns = listOf(GeminiTurn("user", prompt))
        val result = if (provider == AiProvider.GEMINI) {
            GeminiClient(key).generate(turns)
        } else {
            ProviderApiClient(provider, key).generate(turns)
        }
        return result.trim().takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("The selected AI provider returned an empty response.")
    }
}
