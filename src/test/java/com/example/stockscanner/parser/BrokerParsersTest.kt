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

    @Test
    fun xtbParser_handlesPolishStackedCardsPnlAndOcrDotMisreads() {
        val lines = listOf(
            "XTB · Moje pozycje",
            "KGHM",
            "KGH.PL",
            "+45,10 (+4,2%)",
            "1 240,50 PLN",
            "Kupno 3,5",
            "iShares Core",
            "SXR8,DE",
            "+12,00",
            "0,2541 akcji",
            "Cena otw. 512,30 EUR",
            "MSFT US",
            "Wol. 2",
        )
        assertEquals("XTB", BrokerRegistry.autoDetect(lines)?.brokerCode)
        val parsed = BrokerRegistry.parseWith("XTB", lines)
        assertEquals(3, parsed.size)
        val kgh = parsed.first { it.symbol == "KGH" }
        assertEquals(3.5, kgh.shares, 1e-6)
        assertEquals("PLN", kgh.currency)
        val sxr8 = parsed.first { it.symbol == "SXR8" }
        assertEquals(0.2541, sxr8.shares, 1e-6)
        assertEquals(512.30, sxr8.avgCost, 0.01)
        assertEquals("EUR", sxr8.currency)
        val msft = parsed.first { it.symbol == "MSFT" }
        assertEquals(2.0, msft.shares, 1e-6)
        assertEquals("USD", msft.currency)
    }

    @Test
    fun groupIntoRows_mergesTwoColumnBrokerCard() {
        val boxes = listOf(
            // Left column (tickers)
            OcrTextUtils.OcrLineBox("AAPL.US", left = 20, top = 100, bottom = 140),
            OcrTextUtils.OcrLineBox("CDR.PL", left = 20, top = 220, bottom = 260),
            // Right column (share counts arriving later in textBlocks order!)
            OcrTextUtils.OcrLineBox("Wol. 1.5", left = 600, top = 104, bottom = 142),
            OcrTextUtils.OcrLineBox("12 szt.", left = 600, top = 224, bottom = 262),
        )
        val rows = OcrTextUtils.groupIntoRows(boxes)
        assertEquals(2, rows.size)
        val parsed = BrokerRegistry.parseWith("XTB", rows)
        assertEquals(2, parsed.size)
        assertEquals("AAPL", parsed[0].symbol)
        assertEquals(1.5, parsed[0].shares, 1e-6)
        assertEquals("CDR", parsed[1].symbol)
        assertEquals(12.0, parsed[1].shares, 1e-6)
    }

    @Test
    fun exactSharePrecision_preservesAllDecimalsWithoutRounding() {
        assertEquals(0.125, OcrTextUtils.parseShareNumber("0,125")!!, 1e-12)
        assertEquals(1.375, OcrTextUtils.parseShareNumber("1,375")!!, 1e-12)
        assertEquals(0.00001234, OcrTextUtils.parseShareNumber("0,00001234")!!, 1e-12)
        assertEquals("0.00001234", OcrTextUtils.formatExactDecimal(0.00001234))
        assertEquals("0.125", OcrTextUtils.formatExactDecimal(0.125))
        assertEquals(1234.0, OcrTextUtils.parseNumber("1,234")!!, 1e-6)

        val xtbLines = listOf(
            "XTB",
            "AAPL.US",
            "0,125 akcji",
            "Cena otw. 214,3456 USD",
            "SXR8.DE",
            "0.00451234 szt.",
            "Cena otw. 512,9875 EUR",
        )
        val parsed = BrokerRegistry.parseWith("XTB", xtbLines)
        assertEquals(2, parsed.size)
        val aapl = parsed.first { it.symbol == "AAPL" }
        assertEquals(0.125, aapl.shares, 1e-12)
        assertEquals(214.3456, aapl.avgCost, 1e-12)
        val sxr8 = parsed.first { it.symbol == "SXR8" }
        assertEquals(0.00451234, sxr8.shares, 1e-12)
        assertEquals(512.9875, sxr8.avgCost, 1e-12)
    }

    @Test
    fun xtbParser_parsesThreeColumnMarketValueAndNetProfitWithoutMerging() {
        val boxes = listOf(
            // Header row
            OcrTextUtils.OcrLineBox("Wolumen", left = 20, top = 80, bottom = 110, right = 170),
            OcrTextUtils.OcrLineBox("Wartość rynkowa", left = 340, top = 80, bottom = 110, right = 620),
            OcrTextUtils.OcrLineBox("Zysk netto", left = 720, top = 80, bottom = 110, right = 900),
            // Card 1: AAPL.US with integer volume "1" next to market value "268.75 USD" (MUST NOT merge into 1268.75!)
            OcrTextUtils.OcrLineBox("AAPL.US", left = 20, top = 140, bottom = 175, right = 200),
            OcrTextUtils.OcrLineBox("1", left = 20, top = 190, bottom = 225, right = 45),
            OcrTextUtils.OcrLineBox("268.75", left = 340, top = 190, bottom = 225, right = 460),
            OcrTextUtils.OcrLineBox("USD", left = 470, top = 190, bottom = 225, right = 540),
            OcrTextUtils.OcrLineBox("+18.75 USD", left = 720, top = 190, bottom = 225, right = 920),
            // Card 2: SXR8.DE fractional volume with dot & negative net profit
            OcrTextUtils.OcrLineBox("SXR8.DE", left = 20, top = 280, bottom = 315, right = 200),
            OcrTextUtils.OcrLineBox("0.5000", left = 20, top = 330, bottom = 365, right = 140),
            OcrTextUtils.OcrLineBox("125.50 EUR", left = 340, top = 330, bottom = 365, right = 560),
            OcrTextUtils.OcrLineBox("-4.50 EUR", left = 720, top = 330, bottom = 365, right = 900),
        )
        val rows = OcrTextUtils.groupIntoRows(boxes)
        val parsed = BrokerRegistry.parseWith("XTB", rows)
        assertEquals(2, parsed.size)

        val aapl = parsed.first { it.symbol == "AAPL" }
        assertEquals(1.0, aapl.shares, 1e-12)
        // Exact cost basis per share: (268.75 - 18.75) / 1 = 250.00
        assertEquals(250.0, aapl.avgCost, 1e-6)
        assertEquals("USD", aapl.currency)

        val sxr8 = parsed.first { it.symbol == "SXR8" }
        assertEquals(0.5, sxr8.shares, 1e-12)
        // Exact cost basis per share: (125.50 - (-4.50)) / 0.5 = 260.00
        assertEquals(260.0, sxr8.avgCost, 1e-6)
        assertEquals(125.50, sxr8.marketValue, 1e-6)
        assertEquals(-4.50, sxr8.netProfit!!, 1e-6)
        assertEquals("EUR", sxr8.currency)
    }

    @Test
    fun xtbParser_handlesUnicodeMinusAndLabeledDetailScreen() {
        val lines = listOf(
            "XTB",
            "CDR.PL",
            "Wolumen: 2.5000",
            "Wartość rynkowa: 425.00 PLN",
            "Zysk netto: −25.00 PLN",
        )
        val parsed = BrokerRegistry.parseWith("XTB", lines)
        assertEquals(1, parsed.size)
        val cdr = parsed.first()
        assertEquals("CDR", cdr.symbol)
        assertEquals(2.5, cdr.shares, 1e-12)
        assertEquals(425.0, cdr.marketValue, 1e-6)
        assertEquals(-25.0, cdr.netProfit!!, 1e-6)
        // (425 - (-25)) / 2.5 = 180.0
        assertEquals(180.0, cdr.avgCost, 1e-6)
        assertEquals("PLN", cdr.currency)
    }

    @Test
    fun groupIntoRows_handlesSidewaysRotatedDonorScreen() {
        // Simulated 90-degree rotated bounding boxes (narrow width, tall height)
        val boxes = listOf(
            OcrTextUtils.OcrLineBox("AAPL.US", left = 100, top = 20, bottom = 220, right = 135),
            OcrTextUtils.OcrLineBox("1.5000", left = 102, top = 300, bottom = 460, right = 136),
            OcrTextUtils.OcrLineBox("330.00 USD", left = 100, top = 560, bottom = 800, right = 135),
            OcrTextUtils.OcrLineBox("+30.00 USD", left = 101, top = 880, bottom = 1100, right = 136),
        )
        val rows = OcrTextUtils.groupIntoRows(boxes)
        assertEquals(1, rows.size)
        val parsed = BrokerRegistry.parseWith("XTB", rows)
        assertEquals(1, parsed.size)
        assertEquals("AAPL", parsed[0].symbol)
        assertEquals(1.5, parsed[0].shares, 1e-12)
        // (330 - 30) / 1.5 = 200.0
        assertEquals(200.0, parsed[0].avgCost, 1e-6)
    }

    @Test
    fun xtbParser_prefersStructuredRowAfterHeaderAndNormalizesMiddleDot() {
        val lines = listOf(
            "AAPL.US",
            "123.45", // stray reference price before header should NOT shift volume column
            "Wolumen | Wartość rynkowa | Zysk netto",
            "12·50 | 2 750.00 USD | +250.00 USD",
        )
        val parsed = BrokerRegistry.parseWith("XTB", lines)
        assertEquals(1, parsed.size)
        val p = parsed.first()
        assertEquals("AAPL", p.symbol)
        assertEquals(12.5, p.shares, 1e-12)
        assertEquals(2750.0, p.marketValue, 1e-6)
        assertEquals(250.0, p.netProfit!!, 1e-6)
        // (2750 - 250) / 12.5 = 200.0
        assertEquals(200.0, p.avgCost, 1e-6)
    }

    @Test
    fun tickersOnly_extractsMultipleTickersWithoutNumericValues() {
        val lines = listOf(
            "AAPL.US",
            "CDR.PL",
            "SXR8.DE",
            "Wolumen | Wartość rynkowa | Zysk netto",
        )
        val found = BrokerRegistry.extractTickersOnly("XTB", lines)
        assertEquals(listOf("AAPL", "CDR", "SXR8"), found.map { it.symbol })
        assertEquals(listOf("USD", "PLN", "EUR"), found.map { it.currency })
        assertTrue(found.all { it.shares == 0.0 && it.avgCost == 0.0 })
        assertTrue(found.all { it.notes.contains("uzupe", ignoreCase = true) })
    }
}
