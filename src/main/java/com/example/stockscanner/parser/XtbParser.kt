package com.example.stockscanner.parser

/**
 * Parser tuned for XTB / xStation mobile layouts (Polish & English).
 * Handles:
 *  - Standard & OCR-misread suffixes: "AAPL.US", "CDR.PL", "SXR8.DE", "MSFT,US", "SAP·DE", "TSLA US"
 *  - Both 1-row spatially-grouped cards and 3–5 line stacked cards
 *  - Polish & English labels: "BUY 1.5", "KUPNO 2", "Wolumen: 5", "Wol. 0,75", "12 szt.", "0.58 akcji"
 *  - Two-pass extraction so P&L deltas (+45,10 PLN / +4,2%) never override real share counts
 */
class XtbParser : BrokerParser {
    override val brokerCode = "XTB"
    override val displayName = "XTB"
    override val shortHint = "np. AAPL.US · Wol. 5 · CDR.PL · SXR8.DE"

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
        """(?:open(?:\s*price)?|cena\s*otw\.?|[śs]r\.?\s*cena|avg(?:\s*price)?)\s*[:=]?\s*(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)""",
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
        // Prefer exact dotted ticker first (e.g. "AAPL.US", "SXR8.DE")
        xtbStrictDotRegex.find(upper)?.let { m ->
            val base = m.groupValues[1]
            val suf = m.groupValues[2]
            if (base.isNotEmpty() && base !in stopBaseTickers) {
                return base to suf
            }
        }
        // Fallback: OCR turned "." into ",", "·", "•", or space
        for (m in xtbTickerRegex.findAll(upper)) {
            val base = m.groupValues[1]
            val suf = m.groupValues[2]
            if (base.length < 2 || base in stopBaseTickers) continue
            // Ensure the base token itself was uppercase in original line (avoids matching "in US" / "to DE")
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

    override fun detectScore(lines: List<String>): Int {
        val joined = lines.joinToString(" ").uppercase()
        var score = 0
        if ("XTB" in joined || "XSTATION" in joined) score += 6
        if ("WOLUMEN" in joined || "WOL." in joined || "CENA OTW" in joined || "KUPNO" in joined) score += 3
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

            // Collect card window: current line + up to 4 following lines, stopping at the next ticker
            val cardLines = mutableListOf(line)
            var nextIdx = i + 1
            while (nextIdx < cleaned.size && cardLines.size < 5) {
                val nxt = cleaned[nextIdx]
                val nxtXtb = extractXtbSuffixedTicker(nxt)
                val isNextCard = when {
                    nxtXtb != null && nxtXtb.first != ticker -> true
                    !hasAnySuffixed -> {
                        val plain = OcrTextUtils.extractTicker(nxt)
                        plain != null && plain != ticker && !nxt.contains("szt", ignoreCase = true) && !nxt.contains("akcj", ignoreCase = true)
                    }
                    else -> false
                }
                if (isNextCard) break
                cardLines += nxt
                nextIdx++
            }

            // Pass 1: explicitly labeled share count across the entire card
            var shares: Double? = null
            var snippet = line
            for (cl in cardLines) {
                val labeled = buyVolRegex.find(cl)?.let { OcrTextUtils.parseNumber(it.groupValues[1]) }
                    ?: OcrTextUtils.extractShareCountWithLabel(cl)
                if (labeled != null && labeled > 0.0) {
                    shares = labeled
                    if (cl != line) snippet += " | $cl"
                    break
                }
            }

            // Pass 2: unlabeled standalone number fallback (skip P&L lines and currency values)
            if (shares == null) {
                for (cl in cardLines) {
                    if (pnlDeltaLineRegex.containsMatchIn(cl)) continue
                    val strippedTicker = xtbTickerRegex.replace(cl.uppercase(), " ")
                    val candidate = OcrTextUtils.extractStandaloneShareCandidate(strippedTicker)
                    if (candidate != null && candidate > 0.0) {
                        shares = candidate
                        if (cl != line) snippet += " | $cl"
                        break
                    }
                }
            }

            // Extract open price / avg cost and currency (avoid signed P&L deltas!)
            var avgCost = 0.0
            var currency = defaultCurrencyForSuffix(xtbPair?.second, cardLines.joinToString(" "))
            for (cl in cardLines) {
                openPriceRegex.find(cl)?.let { m ->
                    val v = OcrTextUtils.parseNumber(m.groupValues[1]) ?: 0.0
                    if (v > 0.0) {
                        avgCost = v
                        currency = OcrTextUtils.detectCurrency(cl, fallback = currency)
                    }
                }
                if (avgCost > 0.0) break
            }
            if (avgCost <= 0.0) {
                for (cl in cardLines) {
                    if (pnlDeltaLineRegex.containsMatchIn(cl)) continue
                    val money = OcrTextUtils.extractMoney(cl).firstOrNull()
                    if (money != null && money.amount > 0.0) {
                        currency = money.currency
                        // On single-line card where money is likely total position value, compute per-share only when clearly larger than price
                        avgCost = money.amount
                        break
                    }
                }
            }

            if (shares != null && shares > 0.0) {
                results += ScannedPosition(
                    symbol = ticker,
                    shares = shares,
                    avgCost = kotlin.math.round(avgCost * 100.0) / 100.0,
                    currency = currency,
                    broker = brokerCode,
                    rawSnippet = snippet,
                    confidence = if (xtbPair != null) 0.90f else 0.78f,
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
}
