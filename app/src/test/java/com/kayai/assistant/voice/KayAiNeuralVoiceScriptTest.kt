package com.kayai.assistant.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KayAiNeuralVoiceScriptTest {
    @Test
    fun mixedHindiAndEnglishUsesMatchingVoiceSegments() {
        val parts = KayAiNeuralVoice.splitByScript("नमस्ते KayAI, कैसे हो?", defaultHindi = false)

        assertEquals(3, parts.size)
        assertTrue(parts[0].hindiScript)
        assertEquals("नमस्ते", parts[0].text)
        assertFalse(parts[1].hindiScript)
        assertEquals("KayAI,", parts[1].text)
        assertTrue(parts[2].hindiScript)
        assertEquals("कैसे हो?", parts[2].text)
    }

    @Test
    fun blankInputProducesNoSpeechSegments() {
        assertTrue(KayAiNeuralVoice.splitByScript("   ", defaultHindi = true).isEmpty())
    }

    @Test
    fun latinOnlyInputUsesEnglishVoice() {
        val parts = KayAiNeuralVoice.splitByScript("Hello KayAI!", defaultHindi = true)

        assertEquals(1, parts.size)
        assertFalse(parts.single().hindiScript)
        assertEquals("Hello KayAI!", parts.single().text)
    }
}
