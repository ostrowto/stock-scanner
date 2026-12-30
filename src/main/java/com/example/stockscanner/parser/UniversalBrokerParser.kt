package com.example.stockscanner.parser

/**
 * Fallback heuristic parser that handles most broker apps (DEGIRO, Trade Republic,
 * eToro, IBKR, mBank eMakler, DM BOS, Robinhood, etc.).
 */
class UniversalBrokerParser(
    private val brokerCodeOverride: String = "OTHER",
) : BrokerParser {
    override val brokerCode = brokerCodeOverride
    override val displayName = if (brokerCodeOverride == "OTHER") "Uniwersalny" else brokerCodeOverride
    override val shortHint = "DEGIRO, TR, eToro, IBKR, mBank…"

    override fun detectScore(lines: List<String>): Int = 0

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

            var shares = OcrTextUtils.extractShareCountWithLabel(line)
                ?: OcrTextUtils.extractStandaloneShareCandidate(line)
            var money = OcrTextUtils.extractMoney(line).firstOrNull()
            var snippet = line
            var advance = 1

            if (shares == null && i + 1 < cleaned.size) {
                val nxt = cleaned[i + 1]
                if (OcrTextUtils.extractTicker(nxt) == null) {
                    shares = OcrTextUtils.extractShareCountWithLabel(nxt)
                        ?: OcrTextUtils.extractStandaloneShareCandidate(nxt)
                    if (money == null) money = OcrTextUtils.extractMoney(nxt).firstOrNull()
                    if (shares != null) {
                        snippet += " | $nxt"
                        advance = 2
                    }
                }
            }

            if (shares != null && shares > 0.0) {
                val avgCost = if (money != null) {
                    kotlin.math.round((money.amount / shares) * 100.0) / 100.0
                } else 0.0
                results += ScannedPosition(
                    symbol = ticker,
                    shares = shares,
                    avgCost = avgCost,
                    currency = money?.currency ?: OcrTextUtils.detectCurrency(line),
                    broker = brokerCode,
                    rawSnippet = snippet,
                    confidence = 0.65f,
                )
            }
            i += advance
        }
        return BrokerRegistry.mergeDeduplicated(emptyList(), results)
    }
}
