package com.kayai.assistant.data

import org.junit.Assert.assertTrue
import org.junit.Test

class MarketDataClientTest {
    @Test
    fun supportedSymbolsAreKnownAndUnique() {
        val symbols = MarketDataClient.supportedSymbols()
        assertTrue(symbols.containsAll(setOf("BTC", "ETH", "SOL", "BNB", "XRP")))
        assertTrue(symbols.size == symbols.toSet().size)
    }
}
