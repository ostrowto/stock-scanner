package com.example.stockscanner.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrokerParsersTest {

    @Test
    fun revolutParser_extractsFractionalSharesAndPolishDecimals() {
        val lines = listOf(
            "Revolut Invest",
            "Apple",
            "0,54321 AAPL",
            "$120.00",
            "NVIDIA",
            "1.25 szt. NVDA",
            "$165.00",
            "+$4.12 (+2.5%)",
        )
        assertEquals("REVOLUT", BrokerRegistry.autoDetect(lines)?.brokerCode)
        val parsed = BrokerRegistry.parseWith("REVOLUT", lines)
        assertEquals(2, parsed.size)
        assertEquals("AAPL", parsed[0].symbol)
        assertEquals(0.54321, parsed[0].shares, 1e-6)
        assertEquals("USD", parsed[0].currency)
        assertEquals("NVDA", parsed[1].symbol)
        assertEquals(1.25, parsed[1].shares, 1e-6)
    }

    @Test
    fun trading212Parser_extractsSharesAndAvgPrice() {
        val lines = listOf(
            "Trading 212",
            "AAPL",
            "1.250000 shares",
            "Avg $214.48",
            "MSFT",
            "2,5 udziałów",
            "Śr. cena 410,20 EUR",
        )
        assertEquals("T212", BrokerRegistry.autoDetect(lines)?.brokerCode)
        val parsed = BrokerRegistry.parseWith("T212", lines)
        assertEquals(2, parsed.size)
        assertEquals("AAPL", parsed[0].symbol)
        assertEquals(1.25, parsed[0].shares, 1e-6)
        assertEquals(214.48, parsed[0].avgCost, 0.01)
        assertEquals("MSFT", parsed[1].symbol)
        assertEquals(2.5, parsed[1].shares, 1e-6)
        assertEquals("EUR", parsed[1].currency)
    }

    @Test
    fun xtbParser_normalizesExchangeSuffixes() {
        val lines = listOf(
            "xStation",
            "AAPL.US",
            "BUY 1.5000",
            "Open price 220.10",
            "CDR.PL",
            "Wolumen: 12",
            "Cena otw. 142,50",
            "SAP.DE",
            "0.75 szt.",
            "198.20 EUR",
        )
        assertEquals("XTB", BrokerRegistry.autoDetect(lines)?.brokerCode)
        val parsed = BrokerRegistry.parseWith("XTB", lines)
        assertEquals(3, parsed.size)
        assertEquals("AAPL", parsed[0].symbol)
        assertEquals(1.5, parsed[0].shares, 1e-6)
        assertEquals("USD", parsed[0].currency)
        assertEquals("CDR", parsed[1].symbol)
        assertEquals(12.0, parsed[1].shares, 1e-6)
        assertEquals("PLN", parsed[1].currency)
        assertEquals("SAP", parsed[2].symbol)
        assertEquals(0.75, parsed[2].shares, 1e-6)
        assertEquals("EUR", parsed[2].currency)
    }

    @Test
    fun universalParser_handlesGenericBrokerAndFiltersNoise() {
        val lines = listOf(
            "PORTFOLIO",
            "TOTAL VALUE",
            "GOOGL 3 shares $510.00",
            "+2.4%",
            "TSLA",
            "0.5",
        )
        val parsed = BrokerRegistry.parseWith("OTHER", lines)
        assertTrue(parsed.any { it.symbol == "GOOGL" && it.shares == 3.0 })
        assertTrue(parsed.any { it.symbol == "TSLA" && it.shares == 0.5 })
        assertTrue(parsed.none { it.symbol == "TOTAL" || it.symbol == "VALUE" })
    }

    @Test
    fun mergeDeduplicated_combinesMultiScreenScans() {
        val first = listOf(
            ScannedPosition(symbol = "AAPL", shares = 1.0, avgCost = 0.0, broker = "REVOLUT", confidence = 0.7f),
            ScannedPosition(symbol = "NVDA", shares = 0.5, avgCost = 120.0, broker = "REVOLUT", confidence = 0.85f),
        )
        val second = listOf(
            ScannedPosition(symbol = "AAPL", shares = 1.0, avgCost = 215.5, broker = "REVOLUT", confidence = 0.8f),
            ScannedPosition(symbol = "MSFT", shares = 2.0, avgCost = 410.0, broker = "REVOLUT", confidence = 0.88f),
        )
        val merged = BrokerRegistry.mergeDeduplicated(first, second)
        assertEquals(3, merged.size)
        val aapl = merged.firstOrNull { it.symbol == "AAPL" }
        assertNotNull(aapl)
        assertEquals(215.5, aapl!!.avgCost, 0.01)
    }

    @Test
    fun saxoBankParser_extractsExchangeMicFormatAndCurrencies() {
        val lines = listOf(
            "SaxoInvestor",
            "AAPL:xnas",
            "Qty 10",
            "Open 215.40 USD",
            "SAP:xetr",
            "Liczba: 4",
            "Cena otw. 198,20 EUR",
            "CDR:xwar",
            "12 szt.",
            "142,50 PLN",
        )
        assertEquals("SAXO", BrokerRegistry.autoDetect(lines)?.brokerCode)
        val parsed = BrokerRegistry.parseWith("SAXO", lines)
        assertEquals(3, parsed.size)
        assertEquals("AAPL", parsed[0].symbol)
        assertEquals(10.0, parsed[0].shares, 1e-6)
        assertEquals(215.40, parsed[0].avgCost, 0.01)
        assertEquals("USD", parsed[0].currency)
        assertEquals("SAP", parsed[1].symbol)
        assertEquals(4.0, parsed[1].shares, 1e-6)
        assertEquals("EUR", parsed[1].currency)
        assertEquals("CDR", parsed[2].symbol)
        assertEquals(12.0, parsed[2].shares, 1e-6)
        assertEquals("PLN", parsed[2].currency)
    }
}
