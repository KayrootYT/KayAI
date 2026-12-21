package com.kayai.assistant.ai

import android.content.Context
import com.kayai.assistant.security.SecureSecretStore
import com.kayai.assistant.voice.LocalVoiceLearningStore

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
        val runtime = KayAiAgentRuntime(appContext)
        val plan = KayAiAgentPlanner.plan(prompt)
        val enrichedPrompt = runtime.prepareUserText(prompt.trim().take(8_000), plan)
        val startedAt = System.currentTimeMillis()
        return try {
            val turns = listOf(GeminiTurn("user", enrichedPrompt))
            val result = if (provider == AiProvider.GEMINI) {
                GeminiClient(key).generate(turns)
            } else {
                ProviderApiClient(provider, key).generate(turns)
            }
            runtime.record(provider.id, plan, startedAt, success = true)
            result.trim().takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("The selected AI provider returned an empty response.")
        } catch (error: Throwable) {
            runtime.record(provider.id, plan, startedAt, success = false)
            throw error
        }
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
        val featurePrefs = appContext.getSharedPreferences("kayai_voice_studio", Context.MODE_PRIVATE)
        val mode = featurePrefs.getString("mode", "CHULBULI") ?: "CHULBULI"
        val customStyle = featurePrefs.getString("personality", "").orEmpty().trim().take(2_000)
        val language = featurePrefs.getString("language", "hinglish") ?: "hinglish"
        val modeStyle = when (mode) {
            "SWEET" -> "Be gentle, affectionate in a respectful way, warm and reassuring. Avoid overdoing emojis."
            "CALM" -> "Speak calmly, patiently and soothingly. Keep a measured pace and avoid exaggerated excitement."
            "ENERGETIC" -> "Be upbeat, lively, optimistic and expressive without shouting or being distracting."
            "PROFESSIONAL" -> "Be composed, precise, mature and helpful. Avoid teasing and unnecessary jokes."
            "CUSTOM" -> "Follow the user's custom personality instructions below."
            else -> "Be naturally bubbly, playful, witty and sweet, with light harmless teasing when appropriate. Be sensible and serious for important topics; never force jokes."
        }
        val languageStyle = when (language) {
            "hindi" -> "Reply in natural Hindi using Devanagari script; keep technical terms, product names and common English phrases in Latin script."
            "adaptive" -> "Mirror the user language mix. Write Hindi words in Devanagari and English words in Latin script so the speech engine can switch voices naturally."
            else -> "Use natural Indian Hinglish, not stiff translation. Write Hindi words in Devanagari and English words in Latin script; keep the sentence conversational and code-switched."
        }
        val learnedStyle = runCatching { LocalVoiceLearningStore(appContext).speakingStyleHints() }.getOrDefault("")
        val voiceProfile = "$modeStyle $languageStyle " +
            (if (customStyle.isNotBlank()) "Additional personality preferences: $customStyle" else "") +
            (if (learnedStyle.isNotBlank()) " Local voice-learning profile: $learnedStyle" else "")
        val boundedHistory = history.takeLast(24).map { turn ->
            if (turn.role == "user") turn.copy(text = turn.text.take(8_000))
            else turn.copy(text = turn.text.take(4_000))
        }.toMutableList()
        val latestUserIndex = boundedHistory.indexOfLast { it.role == "user" }
        val runtime = KayAiAgentRuntime(appContext)
        val latestUserText = if (latestUserIndex >= 0) boundedHistory[latestUserIndex].text else ""
        val plan = KayAiAgentPlanner.plan(latestUserText)
        val memoryAwareRequest = runtime.prepareUserText(latestUserText, plan)
        if (latestUserIndex >= 0) {
            boundedHistory[latestUserIndex] = boundedHistory[latestUserIndex].copy(
                text = "You are KayAI, a consistent assistant with this voice character: $voiceProfile " +
                    "Listen to the user's latest request and answer it directly. Never repeat or read the user's message back. " +
                    "Keep ordinary replies to 1-3 short sentences; use more detail only when the user explicitly asks. " +
                    "Do not narrate that you are an AI or list unrelated capabilities.\n\nUser said: " + memoryAwareRequest
            )
        }
        val startedAt = System.currentTimeMillis()
        return try {
            val result = if (provider == AiProvider.GEMINI) {
                GeminiClient(key).generate(boundedHistory)
            } else {
                ProviderApiClient(provider, key).generate(boundedHistory)
            }
            runtime.record(provider.id, plan, startedAt, success = true)
            result.trim().takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("The selected AI provider returned an empty response.")
        } catch (error: Throwable) {
            runtime.record(provider.id, plan, startedAt, success = false)
            throw error
        }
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
