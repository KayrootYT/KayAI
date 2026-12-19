package com.kayai.assistant.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class MarketQuote(
    val symbol: String,
    val name: String,
    val usd: Double,
    val inr: Double,
    val change24h: Double?
)

/** Public CoinGecko market data. No account/key is required; upstream rate limits apply. */
object MarketDataClient {
    private val supported = linkedMapOf(
        "BTC" to ("bitcoin" to "Bitcoin"),
        "ETH" to ("ethereum" to "Ethereum"),
        "SOL" to ("solana" to "Solana"),
        "BNB" to ("binancecoin" to "BNB"),
        "XRP" to ("ripple" to "XRP"),
        "ADA" to ("cardano" to "Cardano"),
        "DOGE" to ("dogecoin" to "Dogecoin"),
        "TRX" to ("tron" to "TRON"),
        "TON" to ("the-open-network" to "Toncoin"),
        "LINK" to ("chainlink" to "Chainlink")
    )

    fun supportedSymbols(): Set<String> = supported.keys

    suspend fun fetch(symbols: Collection<String>): List<MarketQuote> = withContext(Dispatchers.IO) {
        val selected = symbols.map { it.trim().uppercase() }.distinct()
        require(selected.isNotEmpty()) { "Add at least one supported crypto symbol." }
        val unknown = selected.filterNot(supported::containsKey)
        require(unknown.isEmpty()) { "Unsupported symbol(s): ${unknown.joinToString()}. Supported: ${supported.keys.joinToString()}." }
        val ids = selected.joinToString(",") { supported.getValue(it).first }
        val url = URL("https://api.coingecko.com/api/v3/simple/price?ids=$ids&vs_currencies=usd,inr&include_24hr_change=true")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 18_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "KayAI-Android/0.1")
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw IllegalStateException(
                    when (status) {
                        429 -> "Market provider rate limit reached. Wait and retry."
                        else -> "Market provider request failed (HTTP $status)."
                    }
                )
            }
            val json = JSONObject(body)
            selected.mapNotNull { symbol ->
                val (id, name) = supported.getValue(symbol)
                val item = json.optJSONObject(id) ?: return@mapNotNull null
                val usd = item.optDouble("usd", Double.NaN)
                val inr = item.optDouble("inr", Double.NaN)
                if (!usd.isFinite() || !inr.isFinite()) return@mapNotNull null
                val change = item.optDouble("usd_24h_change", Double.NaN).let { if (it.isFinite()) it else null }
                MarketQuote(symbol, name, usd, inr, change)
            }.also { if (it.isEmpty()) throw IllegalStateException("Market provider returned no quotes. Try again later.") }
        } finally {
            connection.disconnect()
        }
    }
}
