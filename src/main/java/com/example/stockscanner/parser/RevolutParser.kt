package com.example.stockscanner.parser

/**
 * Parser tuned for Revolut Investments / Stocks screen layouts.
 * Typical OCR lines:
 *   "Apple"
 *   "0.54321 AAPL"  or  "1.25 szt. NVDA"  or  "2 shares MSFT"
 *   "$189.40" / "+$4.20 (+2.27%)"
 */
class RevolutParser : BrokerParser {
    override val brokerCode = "REVOLUT"
    override val displayName = "Revolut"
    override val shortHint = "np. 0.54321 AAPL · $189.40"

    private val qtyThenTicker = Regex(
        """(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)\s*(?:shares?|szt\.?|akcj[iea])?\s+([A-Z]{1,5})\b""",
        RegexOption.IGNORE_CASE
    )
    private val tickerThenQty = Regex(
        """\b([A-Z]{2,5})\s*[·•|]\s*(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)\s*(?:shares?|szt\.?|akcj[iea])?""",
        RegexOption.IGNORE_CASE
    )

    override fun detectScore(lines: List<String>): Int {
        val joined = lines.joinToString(" ").uppercase()
        var score = 0
        if ("REVOLUT" in joined) score += 6
        if ("INVEST" in joined && "SZT" in joined) score += 2
        if (lines.any { qtyThenTicker.containsMatchIn(it) }) score += 3
        return score
    }

    override fun parse(lines: List<String>): List<ScannedPosition> {
        val cleaned = OcrTextUtils.cleanLines(lines)
        val results = mutableListOf<ScannedPosition>()
        val used = mutableSetOf<Int>()

        for (i in cleaned.indices) {
            val line = cleaned[i]
            val nearby = cleaned.subList(i, minOf(i + 2, cleaned.size)).joinToString(" | ")
            val money = (if (i + 1 < cleaned.size) OcrTextUtils.extractMoney(cleaned[i]) + OcrTextUtils.extractMoney(cleaned[i + 1])
            else OcrTextUtils.extractMoney(cleaned[i])).firstOrNull()
            // OCR sometimes reads "€" at end of a price token as lowercase "e"
            val eurMisread = Regex("""\s+[e€]\s*$""").containsMatchIn(line)

            // Pattern 1: "0.54321 AAPL" or "1.25 szt. NVDA"
            qtyThenTicker.find(line)?.let { m ->
                val qty = OcrTextUtils.parseNumber(m.groupValues[1])
                val rawTok = m.groupValues[2]
                val sym = if (rawTok == rawTok.uppercase() || rawTok.length >= 2) OcrTextUtils.normalizeTicker(rawTok) else null
                if (qty != null && qty > 0.0 && sym != null && OcrTextUtils.extractTicker(sym) != null) {
                    val avgCost = money?.let { if (qty > 0.0) (it.amount / qty) else 0.0 } ?: 0.0
                    val cur = money?.currency ?: if (eurMisread) "EUR" else OcrTextUtils.detectCurrency(nearby)
                    results += ScannedPosition(
                        symbol = sym,
                        shares = qty,
                        avgCost = roundCost(avgCost),
                        currency = cur,
                        broker = brokerCode,
                        rawSnippet = line,
                        confidence = 0.88f,
                    )
                    used += i
                    return@let
                }
            }
            if (i in used) continue

            // Pattern 2: "AAPL · 0.54321 shares"
            tickerThenQty.find(line)?.let { m ->
                val sym = OcrTextUtils.extractTicker(m.groupValues[1].uppercase())
                val qty = OcrTextUtils.parseNumber(m.groupValues[2])
                if (sym != null && qty != null && qty > 0.0) {
                    val avgCost = money?.let { it.amount / qty } ?: 0.0
                    results += ScannedPosition(
                        symbol = sym,
                        shares = qty,
                        avgCost = roundCost(avgCost),
                        currency = money?.currency ?: OcrTextUtils.detectCurrency(nearby),
                        broker = brokerCode,
                        rawSnippet = line,
                        confidence = 0.86f,
                    )
                    used += i
                }
            }
        }

        // Fallback to universal parser for any remaining layout lines
        if (results.isEmpty()) {
            return UniversalBrokerParser(brokerCodeOverride = brokerCode).parse(cleaned)
        }
        return BrokerRegistry.mergeDeduplicated(emptyList(), results)
    }

    private fun roundCost(v: Double): Double =
        if (v <= 0.0 || !v.isFinite()) 0.0 else kotlin.math.round(v * 100.0) / 100.0
}
