package com.example.stockscanner.parser

/**
 * Parser tuned for Saxo Bank (SaxoInvestor / SaxoTraderGO) mobile screen layouts.
 * Typical OCR lines:
 *   "AAPL:xnas"   "Qty 10"        "Open 215.40 USD"
 *   "SAP:xetr"    "Liczba: 4"     "Cena otw. 198,20 EUR"
 *   "CDR:xwar"    "12 szt."       "142,50 PLN"
 *   "NOVOb:xcse"  "5 shares"      "680.00 DKK"
 */
class SaxoBankParser : BrokerParser {
    override val brokerCode = "SAXO"
    override val displayName = "Saxo Bank"
    override val shortHint = "np. AAPL:xnas · SAP:xetr · Qty 5"

    private val saxoTickerRegex = Regex(
        """\b([A-Za-z0-9_.\-]{1,10})\s*:\s*(xnas|xnys|arcx|xetr|xwar|xlon|xpar|xams|xmil|xmce|xbru|xcse|xsto|xswx|xhel|xosl)\b""",
        RegexOption.IGNORE_CASE
    )
    private val qtyRegex = Regex(
        """(?:qty|quantity|liczba|ilo[sś][cć]|amt|amount|units?)\s*[:=]?\s*(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE
    )
    private val openPriceRegex = Regex(
        """(?:open(?:\s*price)?|avg\.?(?:\s*price)?|cena\s*otw\.?|[sś]r(?:ednia)?\.?\s*cena)\s*[:=]?\s*[$€£]?\s*(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE
    )

    override fun detectScore(lines: List<String>): Int {
        val joined = lines.joinToString(" ").uppercase()
        var score = 0
        if ("SAXO" in joined || "SAXOTRADER" in joined || "SAXOINVESTOR" in joined) score += 6
        if ("EXPOSURE" in joined || "EKSPOZYCJA" in joined) score += 2
        score += lines.count { saxoTickerRegex.containsMatchIn(it) }.coerceAtMost(4) * 3
        return score
    }

    override fun parse(lines: List<String>): List<ScannedPosition> {
        val cleaned = OcrTextUtils.cleanLines(lines)
        val results = mutableListOf<ScannedPosition>()

        var i = 0
        while (i < cleaned.size) {
            val line = cleaned[i]
            val saxoMatch = saxoTickerRegex.find(line)
            val ticker = if (saxoMatch != null) {
                saxoMatch.groupValues[1].uppercase().replace('_', '-')
            } else {
                OcrTextUtils.extractTicker(line)
            }

            if (ticker == null) {
                i++
                continue
            }

            val mic = saxoMatch?.groupValues?.get(2)?.lowercase()
            val defaultCur = when (mic) {
                "xnas", "xnys", "arcx" -> "USD"
                "xetr", "xpar", "xams", "xmil", "xmce", "xbru", "xhel" -> "EUR"
                "xwar" -> "PLN"
                "xlon" -> "GBP"
                "xcse" -> "DKK"
                "xsto" -> "SEK"
                "xosl" -> "NOK"
                "xswx" -> "CHF"
                else -> OcrTextUtils.detectCurrency(line, fallback = "USD")
            }

            var shares = qtyRegex.find(line)?.let { OcrTextUtils.parseNumber(it.groupValues[1]) }
                ?: OcrTextUtils.extractShareCountWithLabel(line)
            var avgCost = openPriceRegex.find(line)?.let { OcrTextUtils.parseNumber(it.groupValues[1]) } ?: 0.0
            var currency = defaultCur
            var snippet = line
            var advance = 1

            for (j in (i + 1)..minOf(i + 2, cleaned.lastIndex)) {
                val nxt = cleaned[j]
                val nextSaxo = saxoTickerRegex.find(nxt)
                if (nextSaxo != null && !nextSaxo.groupValues[1].equals(ticker, ignoreCase = true)) break

                if (shares == null) {
                    val found = qtyRegex.find(nxt)?.let { OcrTextUtils.parseNumber(it.groupValues[1]) }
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
                        currency = OcrTextUtils.detectCurrency(nxt, fallback = currency)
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
                    confidence = if (saxoMatch != null) 0.91f else 0.78f,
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
