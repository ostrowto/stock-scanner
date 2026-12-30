package com.example.stockscanner.parser

/**
 * Parser tuned for Trading 212 Investments screen layouts.
 * Typical OCR lines:
 *   "AAPL" / "Apple"
 *   "1.250000 shares"  or  "2,5 udziałów"
 *   "$268.10" / "Avg $214.48"
 */
class Trading212Parser : BrokerParser {
    override val brokerCode = "T212"
    override val displayName = "Trading 212"
    override val shortHint = "np. AAPL · 1.25 shares"

    private val avgPriceRegex = Regex(
        """(?:avg\.?|[sś]r(?:ednia)?\.?(?:\s*cena)?)\s*[:=]?\s*[\$€£]?\s*(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE
    )

    override fun detectScore(lines: List<String>): Int {
        val joined = lines.joinToString(" ").uppercase()
        var score = 0
        if ("TRADING 212" in joined || "TRADING212" in joined || "T212" in joined) score += 6
        if ("SHARES" in joined || "UDZIAŁ" in joined || "UDZIAL" in joined) score += 2
        if ("PIE" in joined || "PIES" in joined) score += 1
        return score
    }

    override fun parse(lines: List<String>): List<ScannedPosition> {
        val cleaned = OcrTextUtils.cleanLines(lines)
        val results = mutableListOf<ScannedPosition>()

        var i = 0
        while (i < cleaned.size) {
            val line = cleaned[i]
            val ticker = OcrTextUtils.extractTicker(line)
            if (ticker == null) {
                i++
                continue
            }

            // Look ahead up to 2 lines for share count & avg price
            var shares = OcrTextUtils.extractShareCountWithLabel(line)
            var avgCost = 0.0
            var currency = OcrTextUtils.detectCurrency(line, fallback = "USD")
            var snippet = line
            var advance = 1

            for (j in (i + 1)..minOf(i + 2, cleaned.lastIndex)) {
                val nxt = cleaned[j]
                if (shares == null) {
                    val labeled = OcrTextUtils.extractShareCountWithLabel(nxt)
                    if (labeled != null) {
                        shares = labeled
                        snippet += " | $nxt"
                        advance = maxOf(advance, j - i + 1)
                    }
                }
                if (avgCost <= 0.0) {
                    avgPriceRegex.find(nxt)?.let { m ->
                        avgCost = OcrTextUtils.parseNumber(m.groupValues[1]) ?: 0.0
                        currency = OcrTextUtils.detectCurrency(nxt, fallback = currency)
                    } ?: run {
                        val money = OcrTextUtils.extractMoney(nxt).firstOrNull()
                        if (money != null && !nxt.startsWith("+") && !nxt.startsWith("-")) {
                            currency = money.currency
                            if (shares != null && shares!! > 0.0) {
                                avgCost = money.amount / shares!!
                            }
                        }
                    }
                }
                // Stop lookahead early if next line clearly starts a different ticker
                if (j > i && shares != null && OcrTextUtils.extractTicker(nxt) != null && OcrTextUtils.extractTicker(nxt) != ticker) {
                    break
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
                    confidence = 0.87f,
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
