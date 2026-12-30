package com.example.stockscanner.parser

/**
 * Parser tuned for XTB / xStation mobile layouts (Polish & English).
 * Handles:
 *  - Standard & OCR-misread suffixes: "AAPL.US", "CDR.PL", "SXR8.DE", "MSFT,US", "SAP·DE", "TSLA US"
 *  - 3-column XTB layout: Wolumen | Wartość rynkowa | Zysk netto (header row or inline " | " cells)
 *  - Exact decimal dots/commas (e.g. "0.1250", "1.2500", "268.75", "+12.50") without merging adjacent columns
 *  - Exact per-share avgCost = (marketValue - netProfit) / shares when open price is not shown directly
 */
class XtbParser : BrokerParser {
    override val brokerCode = "XTB"
    override val displayName = "XTB"
    override val shortHint = "np. AAPL.US · Wolumen · Wartość rynkowa · Zysk"

    private val suffixes = "US|PL|DE|UK|FR|ES|IT|NL|CH|DK|SE|NO|FI|BE|PT|IE|AT|CZ|HU|RO|HK|EU|LU"
    private val xtbTickerRegex = Regex(
        """\b([A-Z0-9]{1,7}(?:-[A-Z])?)[.,·•\s]($suffixes)\b"""
    )
    private val xtbStrictDotRegex = Regex(
        """\b([A-Z0-9]{1,7}(?:-[A-Z])?)\.($suffixes)\b"""
    )
    private val buyVolRegex = Regex(
        """\b(?:BUY|SELL|KUPNO|KUP|SPRZEDA[ŻZ]|SPRZEDAJ)\s*[:=]?\s*(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE,
    )
    private val openPriceRegex = Regex(
        """(?:open(?:\s*price)?|cena\s*otw(?:arcia)?\.?|[śs]r\.?\s*cena|avg(?:\s*price)?)\s*[:=]?\s*(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE,
    )
    private val marketValLabelRegex = Regex(
        """(?:warto[śs][ćc]\s*rynk(?:owa)?|market\s*value)\s*[:=]?\s*(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE,
    )
    private val netProfitLabelRegex = Regex(
        """(?:zysk\s*(?:netto|i\s*strata)?|net\s*profit|p&l)\s*[:=]?\s*([+-]?\s*\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE,
    )
    private val headerLineRegex = Regex(
        """wol(?:umen)?|vol(?:ume)?|warto[śs][ćc]\s*rynk|market\s*value|zysk\s*netto|net\s*profit""",
        RegexOption.IGNORE_CASE,
    )
    private val signedDeltaRegex = Regex(
        """^\s*([+-]\s*\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)(?:\s*(?:USD|EUR|GBP|PLN|CHF|DKK|SEK|NOK|z[lł]|\$|€|£))?(?:\s*\(.*\))?\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val pureCellNumberRegex = Regex(
        """^\s*([+-]?)\s*(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)(?:\s*(USD|EUR|GBP|PLN|CHF|DKK|SEK|NOK|z[lł]|\$|€|£))?\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val pnlDeltaLineRegex = Regex("""^\s*[+-]\s*\d""")

    private val stopBaseTickers = setOf(
        "IN", "ON", "AT", "TO", "BY", "OF", "NO", "OR", "AS", "AN", "IS", "BE",
        "BUY", "SELL", "KUP", "KUPNO", "OPEN", "CLOSE", "HOLD", "MOJE", "AKCJE",
        "AKCJI", "ETF", "CFD", "OMI", "USD", "EUR", "GBP", "PLN", "CHF", "TOTAL",
        "SUMA", "ZYSK", "STRATA", "XTB", "WOL", "QTY", "VOL", "SZT", "PORTFEL",
    )

    private fun extractXtbSuffixedTicker(line: String): Pair<String, String>? {
        val upper = line.uppercase()
        xtbStrictDotRegex.find(upper)?.let { m ->
            val base = m.groupValues[1]
            val suf = m.groupValues[2]
            if (base.isNotEmpty() && base !in stopBaseTickers) return base to suf
        }
        for (m in xtbTickerRegex.findAll(upper)) {
            val base = m.groupValues[1]
            val suf = m.groupValues[2]
            if (base.length < 2 || base in stopBaseTickers) continue
            val origBase = line.substring(m.range.first, m.range.first + base.length)
            if (origBase == origBase.uppercase() && origBase.any { it.isLetter() }) {
                return base to suf
            }
        }
        return null
    }

    private fun defaultCurrencyForSuffix(suf: String?, line: String): String = when (suf) {
        "PL" -> "PLN"
        "DE", "FR", "ES", "IT", "NL", "BE", "PT", "IE", "AT", "FI", "LU", "EU" -> "EUR"
        "UK" -> "GBP"
        "CH" -> "CHF"
        "DK" -> "DKK"
        "SE" -> "SEK"
        "NO" -> "NOK"
        "US" -> "USD"
        else -> OcrTextUtils.detectCurrency(line, fallback = "USD")
    }

    private data class CellValue(
        val value: Double,
        val isSigned: Boolean,
        val currency: String?,
        val raw: String,
    )

    private fun extractCellValues(line: String): List<CellValue> {
        val cells = line.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<CellValue>()
        for (cell in cells) {
            if (cell.contains('%')) continue
            val cleanedCell = xtbTickerRegex.replace(cell.uppercase(), " ").trim()
            if (cleanedCell.isEmpty()) continue
            pureCellNumberRegex.matchEntire(cleanedCell)?.let { m ->
                val sign = m.groupValues[1]
                val numRaw = m.groupValues[2]
                val curRaw = m.groupValues[3]
                val parsed = OcrTextUtils.parseShareNumber(numRaw) ?: return@let
                val signedVal = if (sign == "-") -parsed else parsed
                val cur = if (curRaw.isNotBlank()) OcrTextUtils.detectCurrency(curRaw) else null
                out += CellValue(value = signedVal, isSigned = sign.isNotEmpty(), currency = cur, raw = cell)
            }
        }
        return out
    }

    override fun detectScore(lines: List<String>): Int {
        val joined = lines.joinToString(" ").uppercase()
        var score = 0
        if ("XTB" in joined || "XSTATION" in joined) score += 6
        if ("WOLUMEN" in joined || "WOL." in joined || "CENA OTW" in joined || "KUPNO" in joined) score += 3
        if ("WARTOŚĆ RYNKOWA" in joined || "WARTOSC RYNKOWA" in joined || "ZYSK NETTO" in joined) score += 4
        score += lines.count { extractXtbSuffixedTicker(it) != null }.coerceAtMost(4) * 2
        return score
    }

    override fun parse(lines: List<String>): List<ScannedPosition> {
        val cleaned = OcrTextUtils.cleanLines(lines)
        val hasAnySuffixed = cleaned.any { extractXtbSuffixedTicker(it) != null }
        val results = mutableListOf<ScannedPosition>()

        var i = 0
        while (i < cleaned.size) {
            val line = cleaned[i]
            val xtbPair = extractXtbSuffixedTicker(line)
            val ticker = when {
                xtbPair != null -> xtbPair.first
                !hasAnySuffixed -> OcrTextUtils.extractTicker(line)
                else -> null
            }

            if (ticker == null) {
                i++
                continue
            }

            // Collect card window: current line + up to 5 following lines, stopping at the next ticker
            val cardLines = mutableListOf(line)
            var nextIdx = i + 1
            while (nextIdx < cleaned.size && cardLines.size < 6) {
                val nxt = cleaned[nextIdx]
                val nxtXtb = extractXtbSuffixedTicker(nxt)
                val isNextCard = when {
                    nxtXtb != null && nxtXtb.first != ticker -> true
                    !hasAnySuffixed -> {
                        val plain = OcrTextUtils.extractTicker(nxt)
                        plain != null && plain != ticker &&
                            !nxt.contains("szt", ignoreCase = true) &&
                            !nxt.contains("akcj", ignoreCase = true) &&
                            !headerLineRegex.containsMatchIn(nxt)
                    }
                    else -> false
                }
                if (isNextCard) break
                cardLines += nxt
                nextIdx++
            }

            val allText = cardLines.joinToString(" ")
            var shares: Double? = null
            var marketValue: Double? = null
            var netProfit: Double? = null
            var explicitOpenPrice: Double? = null
            var currency = defaultCurrencyForSuffix(xtbPair?.second, allText)
            var snippet = line

            // 1. Check explicit 3-column XTB row: Wolumen | Wartość rynkowa | Zysk netto
            // Prefer the structured pipe-delimited row right after a header line (or the richest single row)
            // so stray numbers elsewhere in the card window never shift columns!
            val structuredRows = cardLines.mapIndexedNotNull { idx, cl ->
                val cells = extractCellValues(cl)
                if (cells.size >= 2) Triple(idx, cl, cells) else null
            }
            val headerIdx = cardLines.indexOfFirst { headerLineRegex.containsMatchIn(it) && extractCellValues(it).isEmpty() }
            val chosenRow = when {
                headerIdx >= 0 -> structuredRows.firstOrNull { it.first > headerIdx } ?: structuredRows.maxByOrNull { it.third.size }
                else -> structuredRows.maxByOrNull { (_, _, cells) ->
                    cells.size * 10 + (if (cells.any { it.isSigned }) 3 else 0) + (if (cells.any { it.currency != null }) 2 else 0)
                }
            }
            val rowCells = chosenRow?.third ?: emptyList()
            if (chosenRow != null && chosenRow.second != line) {
                snippet += " | ${chosenRow.second}"
            }

            if (rowCells.size >= 2) {
                val unsignedCells = rowCells.filter { !it.isSigned && it.value > 0.0 }
                val signedCells = rowCells.filter { it.isSigned }
                // Column 1: Wolumen (prefer cell without currency symbol if second cell has one)
                if (unsignedCells.isNotEmpty()) {
                    shares = unsignedCells[0].value
                }
                // Column 2: Wartość rynkowa
                if (unsignedCells.size >= 2) {
                    marketValue = unsignedCells[1].value
                    unsignedCells[1].currency?.let { currency = it }
                }
                // Column 3: Zysk netto (signed +/-)
                if (signedCells.isNotEmpty()) {
                    netProfit = signedCells.last().value
                    signedCells.last().currency?.let { currency = it }
                }
            }

            // 2. Explicit labeled share count overrides/fills shares (BUY / KUPNO / Wol. / szt. / akcji)
            for (cl in cardLines) {
                val labeled = buyVolRegex.find(cl)?.let { OcrTextUtils.parseShareNumber(it.groupValues[1]) }
                    ?: OcrTextUtils.extractShareCountWithLabel(cl)
                if (labeled != null && labeled > 0.0) {
                    shares = labeled
                    if (!snippet.contains(cl)) snippet += " | $cl"
                    break
                }
            }

            // 3. Explicit labeled open price, market value, and net profit (useful when zoomed in on 1 position)
            for (cl in cardLines) {
                if (explicitOpenPrice == null) {
                    openPriceRegex.find(cl)?.let { m ->
                        val v = OcrTextUtils.parseNumber(m.groupValues[1]) ?: 0.0
                        if (v > 0.0) {
                            explicitOpenPrice = v
                            currency = OcrTextUtils.detectCurrency(cl, fallback = currency)
                        }
                    }
                }
                if (marketValue == null) {
                    marketValLabelRegex.find(cl)?.let { m ->
                        val v = OcrTextUtils.parseNumber(m.groupValues[1]) ?: 0.0
                        if (v > 0.0) {
                            marketValue = v
                            currency = OcrTextUtils.detectCurrency(cl, fallback = currency)
                        }
                    }
                }
                if (netProfit == null) {
                    netProfitLabelRegex.find(cl)?.let { m ->
                        val v = OcrTextUtils.parseNumber(m.groupValues[1])
                        if (v != null) {
                            netProfit = v
                            currency = OcrTextUtils.detectCurrency(cl, fallback = currency)
                        }
                    }
                }
            }

            // 4. Fallback for signed net profit line when not inside pipe-delimited row
            if (netProfit == null) {
                for (cl in cardLines) {
                    signedDeltaRegex.matchEntire(cl)?.let { m ->
                        netProfit = OcrTextUtils.parseNumber(m.groupValues[1])
                    }
                    if (netProfit != null) break
                }
            }

            // 5. Fallback standalone share count if still missing
            if (shares == null) {
                for (cl in cardLines) {
                    if (pnlDeltaLineRegex.containsMatchIn(cl)) continue
                    if (headerLineRegex.containsMatchIn(cl) && extractCellValues(cl).isEmpty()) continue
                    val strippedTicker = xtbTickerRegex.replace(cl.uppercase(), " ")
                    val candidate = OcrTextUtils.extractStandaloneShareCandidate(strippedTicker)
                    if (candidate != null && candidate > 0.0) {
                        shares = candidate
                        if (!snippet.contains(cl)) snippet += " | $cl"
                        break
                    }
                }
            }

            // 6. Fallback marketValue from money token when not extracted from columns
            if (marketValue == null && explicitOpenPrice == null) {
                for (cl in cardLines) {
                    if (pnlDeltaLineRegex.containsMatchIn(cl)) continue
                    val money = OcrTextUtils.extractMoney(cl).firstOrNull()
                    if (money != null && money.amount > 0.0) {
                        marketValue = money.amount
                        currency = money.currency
                        break
                    }
                }
            }

            // Compute exact per-share avgCost (NEVER store total marketValue as unit price!)
            val finalShares = shares
            if (finalShares != null && finalShares > 0.0) {
                val mv = marketValue ?: 0.0
                val np = netProfit
                val avgCost = when {
                    explicitOpenPrice != null && explicitOpenPrice > 0.0 -> explicitOpenPrice
                    mv > 0.0 && np != null && (mv - np) > 0.0 ->
                        OcrTextUtils.cleanComputedCost((mv - np) / finalShares)
                    mv > 0.0 ->
                        OcrTextUtils.cleanComputedCost(mv / finalShares)
                    else -> 0.0
                }
                val suspiciousRepeatedDigits = Regex("""(\d)\1{4,}""").containsMatchIn(OcrTextUtils.formatExactDecimal(finalShares))
                results += ScannedPosition(
                    symbol = ticker,
                    shares = finalShares,
                    avgCost = avgCost,
                    currency = currency,
                    broker = brokerCode,
                    marketValue = mv,
                    netProfit = np,
                    rawSnippet = snippet,
                    confidence = when {
                        suspiciousRepeatedDigits -> 0.45f
                        xtbPair != null -> 0.92f
                        else -> 0.78f
                    },
                )
                i = nextIdx
            } else {
                i++
            }
        }

        if (results.isEmpty()) {
            return UniversalBrokerParser(brokerCodeOverride = brokerCode).parse(cleaned)
        }
        return BrokerRegistry.mergeDeduplicated(emptyList(), results)
    }

    /** Extract all visible XTB tickers even when volume/price cells are missing or distorted by OCR. */
    fun extractTickers(lines: List<String>): List<ScannedPosition> {
        val cleaned = OcrTextUtils.cleanLines(lines)
        val hasAnySuffixed = cleaned.any { extractXtbSuffixedTicker(it) != null }
        val seen = LinkedHashMap<String, ScannedPosition>()
        for (line in cleaned) {
            val pair = extractXtbSuffixedTicker(line)
            val ticker = when {
                pair != null -> pair.first
                !hasAnySuffixed -> OcrTextUtils.extractTicker(line)
                else -> null
            } ?: continue
            if (ticker !in seen) {
                seen[ticker] = ScannedPosition(
                    symbol = ticker,
                    shares = 0.0,
                    avgCost = 0.0,
                    currency = defaultCurrencyForSuffix(pair?.second, line),
                    broker = brokerCode,
                    rawSnippet = line,
                    confidence = if (pair != null) 0.95f else 0.8f,
                    notes = "Skan (do uzupełnienia)",
                )
            }
        }
        return seen.values.toList()
    }
}
