package com.kayai.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProviderTest {
    @Test
    fun providerIdsAreUniqueAndStable() {
        val ids = AiProvider.values().map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.containsAll(listOf(
            "gemini", "openai", "openrouter", "deepseek", "groq",
            "together", "mistral", "xai", "nvidia", "deepinfra"
        )))
    }

    @Test
    fun unknownProviderFallsBackToGeminiInsteadOfAnInvalidEndpoint() {
        assertEquals(AiProvider.GEMINI, AiProvider.fromId("not-a-provider"))
        assertEquals(AiProvider.OPENAI, AiProvider.fromId("OPENAI"))
    }

    @Test
    fun everyOpenAiCompatibleProviderUsesHttpsAndHasDefaultModel() {
        AiProvider.values().filter { it != AiProvider.GEMINI }.forEach { provider ->
            assertTrue(provider.baseUrl.startsWith("https://"))
            assertTrue(provider.defaultModel.isNotBlank())
            assertNotEquals("", provider.title)
        }
    }
}
