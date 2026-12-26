package com.kayai.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherToolClientTest {
    @Test
    fun recognizesEnglishAndHindiWeatherRequests() {
        assertTrue(WeatherToolClient.isWeatherRequest("What's the weather today?"))
        assertTrue(WeatherToolClient.isWeatherRequest("आज मौसम कैसा है?"))
        assertFalse(WeatherToolClient.isWeatherRequest("Tell me a funny story"))
    }

    @Test
    fun extractsCityFromEnglishWeatherQuestions() {
        assertEquals("Haldwani", WeatherToolClient.cityFrom("Tell me the weather in Haldwani today"))
        assertEquals("New Delhi", WeatherToolClient.cityFrom("temperature for New Delhi now"))
    }

    @Test
    fun extractsCityFromHindiTransliteration() {
        assertEquals("Haldwani", WeatherToolClient.cityFrom("Haldwani ka mausam batao"))
    }

    @Test
    fun doesNotGuessCityWhenNoneWasProvided() {
        assertEquals(null, WeatherToolClient.cityFrom("आज मौसम कैसा है?"))
    }
}
