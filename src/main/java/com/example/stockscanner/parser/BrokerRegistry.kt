package com.example.stockscanner.parser

/**
 * Central registry for all broker OCR parsers.
 * To support a new broker in the future, append its parser instance to [parsers].
 */
object BrokerRegistry {
    val parsers: List<BrokerParser> = listOf(
        RevolutParser(),
        Trading212Parser(),
        XtbParser(),
        SaxoBankParser(),
        UniversalBrokerParser(),
    )

    fun byCode(code: String): BrokerParser =
        parsers.firstOrNull { it.brokerCode.equals(code, ignoreCase = true) } ?: parsers.last()

    /** Auto-detect the most likely broker from OCR lines, returning null when inconclusive. */
    fun autoDetect(lines: List<String>): BrokerParser? {
        var best: BrokerParser? = null
        var bestScore = 1 // require at least score 2 to suggest automatically
        for (p in parsers) {
            val s = p.detectScore(lines)
            if (s > bestScore) {
                bestScore = s
                best = p
            }
        }
        return best
    }

    fun parseWith(brokerCode: String, lines: List<String>): List<ScannedPosition> =
        byCode(brokerCode).parse(lines)

    /**
     * Tickers-only extraction mode: collects all recognizable tickers from OCR lines without
     * trusting OCR numbers (shares = 0, avgCost = 0), so exact quantities can be typed on screen.
     */
    fun extractTickersOnly(brokerCode: String, lines: List<String>): List<ScannedPosition> {
        val parser = byCode(brokerCode)
        val fromParser = if (parser is XtbParser) {
            parser.extractTickers(lines)
        } else {
            val cleaned = OcrTextUtils.cleanLines(lines)
            val seen = LinkedHashMap<String, ScannedPosition>()
            for (line in cleaned) {
                val ticker = OcrTextUtils.extractTicker(line) ?: continue
                if (ticker !in seen) {
                    seen[ticker] = ScannedPosition(
                        symbol = ticker,
                        shares = 0.0,
                        avgCost = 0.0,
                        currency = OcrTextUtils.detectCurrency(line, fallback = "USD"),
                        broker = parser.brokerCode,
                        rawSnippet = line,
                        confidence = 0.85f,
                        notes = "Skan (do uzupełnienia)",
                    )
                }
            }
            seen.values.toList()
        }
        if (fromParser.isNotEmpty()) return fromParser
        // Fallback: reuse full parser output but zero out numeric values
        return parser.parse(lines).map {
            it.copy(shares = 0.0, avgCost = 0.0, marketValue = 0.0, netProfit = null, notes = "Skan (do uzupełnienia)")
        }
    }

    /**
     * Merge newly scanned positions into an existing list with deduplication by `symbol|broker`.
     * Prefers the entry with higher confidence (or non-zero shares/avgCost) when the same holding is
     * scanned again while scrolling another screen.
     */
    fun mergeDeduplicated(
        existing: List<ScannedPosition>,
        incoming: List<ScannedPosition>,
    ): List<ScannedPosition> {
        val map = LinkedHashMap<String, ScannedPosition>()
        for (p in existing) {
            map[p.dedupKey] = p
        }
        for (p in incoming) {
            val prev = map[p.dedupKey]
            if (prev == null) {
                map[p.dedupKey] = p
            } else if (p.shares > 0.0 && prev.shares <= 0.0) {
                map[p.dedupKey] = p
            } else if (p.shares <= 0.0 && prev.shares > 0.0) {
                // Keep existing entry that already has share count
            } else if (p.avgCost > 0.0 && prev.avgCost <= 0.0) {
                map[p.dedupKey] = prev.copy(avgCost = p.avgCost, currency = p.currency, shares = p.shares)
            } else if (p.confidence > prev.confidence) {
                map[p.dedupKey] = p
            }
        }
        return map.values.toList()
    }
}
