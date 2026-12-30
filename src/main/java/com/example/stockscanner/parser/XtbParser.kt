package com.example.stockscanner.parser

/**
 * Parser tuned for XTB / xStation mobile layouts.
 * Typical OCR lines:
 *   "AAPL.US"  "BUY 1.5000"  or  "Wolumen: 5"
 *   "CDR.PL"   "12 szt."     "Cena otw. 142.50"
 *   "SAP.DE"   "0.75"        "198.20 EUR"
 */
class XtbParser : BrokerParser {
    override val brokerCode = "XTB"
    override val displayName = "XTB"
    override val shortHint = "np. AAPL.US · Wol. 5 · CDR.PL"

    private val xtbTickerRegex = Regex("""\b([A-Z0-9]{1,6}\.(?:US|PL|DE|UK|FR|ES|IT|NL|CH))\b""")
    private val buyVolRegex = Regex("""(?:BUY|SELL|KUP|SPRZEDAJ)\s+(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)""", RegexOption.IGNORE_CASE)
    private val openPriceRegex = Regex(
        """(?:open(?:\s*price)?|cena\s*otw\.?)\s*[:=]?\s*(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE
    )

    override fun detectScore(lines: List<String>): Int {
        val joined = lines.joinToString(" ").uppercase()
        var score = 0
        if ("XTB" in joined || "XSTATION" in joined) score += 6
        if ("WOLUMEN" in joined || "WOL." in joined || "CENA OTW" in joined) score += 3
        score += lines.count { xtbTickerRegex.containsMatchIn(it.uppercase()) }.coerceAtMost(4) * 2
        return score
    }

    override fun parse(lines: List<String>): List<ScannedPosition> {
        val cleaned = OcrTextUtils.cleanLines(lines)
        val results = mutableListOf<ScannedPosition>()

        var i = 0
        while (i < cleaned.size) {
            val line = cleaned[i]
            val upper = line.uppercase()
            val xtbMatch = xtbTickerRegex.find(upper)?.groupValues?.get(1)
            val ticker = if (xtbMatch != null) OcrTextUtils.normalizeTicker(xtbMatch)
            else OcrTextUtils.extractTicker(line)

            if (ticker == null) {
                i++
                continue
            }

            val defaultCur = when {
                xtbMatch?.endsWith(".PL") == true -> "PLN"
                xtbMatch?.endsWith(".DE") == true || xtbMatch?.endsWith(".FR") == true -> "EUR"
                xtbMatch?.endsWith(".UK") == true -> "GBP"
                else -> OcrTextUtils.detectCurrency(line, fallback = "USD")
            }

            var shares = buyVolRegex.find(line)?.let { OcrTextUtils.parseNumber(it.groupValues[1]) }
                ?: OcrTextUtils.extractShareCountWithLabel(line)
            var avgCost = openPriceRegex.find(line)?.let { OcrTextUtils.parseNumber(it.groupValues[1]) } ?: 0.0
            var currency = defaultCur
            var snippet = line
            var advance = 1

            for (j in (i + 1)..minOf(i + 2, cleaned.lastIndex)) {
                val nxt = cleaned[j]
                if (xtbTickerRegex.containsMatchIn(nxt.uppercase()) && !nxt.uppercase().contains(ticker)) break
                if (shares == null) {
                    val found = buyVolRegex.find(nxt)?.let { OcrTextUtils.parseNumber(it.groupValues[1]) }
                        ?: OcrTextUtils.extractShareCountWithLabel(nxt)
                        ?: OcrTextUtils.extractStandaloneShareCandidate(nxt)
                    if (found != null && found > 0.0) {
                        shares = found
                        snippet += " | $nxt"
                        advance = maxOf(advance, j - i + 1)
                    }
                }
                if (avgCost <= 0.0) {
                    openPriceRegex.find(nxt)?.let { m ->
                        avgCost = OcrTextUtils.parseNumber(m.groupValues[1]) ?: 0.0
                    } ?: OcrTextUtils.extractMoney(nxt).firstOrNull()?.let { m ->
                        currency = m.currency
                        avgCost = m.amount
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
                    confidence = if (xtbMatch != null) 0.90f else 0.78f,
                )
            }
            i += advance
        }

        if (results.isEmpty()) {
            return UniversalBrokerParser(brokerCodeOverride = brokerCode).parse(cleaned)
        }
        return BrokerRegistry.mergeDeduplicated(emptyList(), results)
    }
}
