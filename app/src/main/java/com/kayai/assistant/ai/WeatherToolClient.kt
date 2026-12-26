package com.kayai.assistant.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

/**
 * Small, keyless live-weather tool backed by Open-Meteo.
 *
 * It deliberately requires an explicit city in the request. It never guesses a
 * location or fabricates weather when the user has not supplied one.
 */
internal object WeatherToolClient {
    private val weatherIntent = Regex(
        """(?i)\b(weather|forecast|temperature|rain|rainfall|mausam|taapmaan|baarish|बारिश|मौसम|तापमान)\b"""
    )

    fun isWeatherRequest(query: String): Boolean = weatherIntent.containsMatchIn(query)

    fun cityClarification(query: String): String? =
        if (isWeatherRequest(query) && cityFrom(query) == null) "Kis shehar ka weather bataun? City ka naam bol do, main live temperature, humidity aur conditions check kar dungi." else null

    fun cityFrom(query: String): String? {
        val english = Regex(
            """(?i)\b(?:weather|forecast|temperature|rain|rainfall)\s+(?:in|for|at)\s+([A-Za-z][A-Za-z .'-]{1,50})"""
        ).find(query)?.groupValues?.getOrNull(1)
        val hindi = Regex("""(?i)^\s*([A-Za-z][A-Za-z .'-]{1,50}?)\s+(?:ka|की|का)\s+(?:mausam|मौसम)""")
            .find(query)?.groupValues?.getOrNull(1)
        val fallback = Regex("""(?i)\b(?:in|for|at)\s+([A-Za-z][A-Za-z .'-]{1,50})""")
            .find(query)?.groupValues?.getOrNull(1)
        return (english ?: hindi ?: fallback)
            ?.trim()
            ?.replace(Regex("""\s+(today|tonight|now|currently|right now|please|batao|बताओ).*$""", RegexOption.IGNORE_CASE), "")
            ?.trim(' ', '.', ',', '?', '!')
            ?.takeIf { it.length in 2..50 && it.any(Char::isLetter) }
    }

    suspend fun liveContext(query: String): String? {
        if (!isWeatherRequest(query)) return null
        val city = cityFrom(query) ?: return null
        return withContext(Dispatchers.IO) {
            val location = getJson(
                "https://geocoding-api.open-meteo.com/v1/search?name=" +
                    URLEncoder.encode(city, Charsets.UTF_8.name()) + "&count=1&language=en&format=json"
            )
            val results = location.optJSONArray("results")
                ?: throw IllegalStateException("I couldn't find $city. Please check the city name.")
            if (results.length() == 0) throw IllegalStateException("I couldn't find $city. Please check the city name.")
            val place = results.getJSONObject(0)
            val latitude = place.getDouble("latitude")
            val longitude = place.getDouble("longitude")
            val displayName = listOfNotNull(
                place.optString("name").takeIf(String::isNotBlank),
                place.optString("admin1").takeIf(String::isNotBlank),
                place.optString("country").takeIf(String::isNotBlank)
            ).distinct().joinToString(", ")
            val forecast = getJson(
                "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude" +
                    "&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m" +
                    "&timezone=auto"
            )
            val current = forecast.optJSONObject("current")
                ?: throw IllegalStateException("The weather provider did not return current conditions for $displayName.")
            val units = forecast.optJSONObject("current_units")
            val code = current.optInt("weather_code", -1)
            buildString {
                appendLine("LIVE WEATHER TOOL RESULT (Open-Meteo; current conditions, not a forecast):")
                appendLine("Location: $displayName")
                appendLine("Observed time: ${current.optString("time", "not supplied")} (${forecast.optString("timezone", "local timezone")})")
                appendLine("Conditions: ${weatherDescription(code)}")
                appendLine("Temperature: ${current.optDouble("temperature_2m")} ${units?.optString("temperature_2m", "°C")}")
                appendLine("Feels like: ${current.optDouble("apparent_temperature")} ${units?.optString("apparent_temperature", "°C")}")
                appendLine("Humidity: ${current.optInt("relative_humidity_2m")} ${units?.optString("relative_humidity_2m", "%")}")
                appendLine("Precipitation: ${current.optDouble("precipitation")} ${units?.optString("precipitation", "mm")}")
                append("Wind: ${current.optDouble("wind_speed_10m")} ${units?.optString("wind_speed_10m", "km/h")}")
                appendLine()
                append("Source: Open-Meteo. State these values as live provider data and do not add unsupported claims.")
            }
        }
    }

    private fun getJson(address: String): JSONObject {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "KayAI-Android")
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw IllegalStateException("Weather service is temporarily unavailable (HTTP $status). Try again shortly.")
            }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun weatherDescription(code: Int): String = when (code) {
        0 -> "Clear sky"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61, 63, 65 -> "Rain"
        66, 67 -> "Freezing rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> "Condition code $code"
    }
}
