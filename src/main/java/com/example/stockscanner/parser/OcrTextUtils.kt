package com.example.stockscanner.parser

/**
 * Shared OCR cleaning & number/ticker extraction utilities supporting both
 * English (1,234.56) and Polish/European (1 234,56) formats.
 */
object OcrTextUtils {
    private val STOP_WORDS = setOf(
        "BUY", "SELL", "HOLD", "OPEN", "CLOSE", "LONG", "SHORT", "ORDER", "ORDERS",
        "USD", "EUR", "GBP", "PLN", "CHF", "JPY", "CAD", "AUD", "SEK", "NOK", "DKK",
        "ETF", "ETFS", "CFD", "CFDS", "OMI", "IPO", "OTC", "ISA", "GIA", "PIE", "PIES",
        "AKCJE", "AKCJI", "SHARES", "SHARE", "UDZIAL", "UDZIALY", "UDZIAŁ", "UDZIAŁY",
        "SZT", "QTY", "VOL", "VOLUME", "WOL", "WOLUMEN", "UNITS", "UNIT", "VALUE",
        "WARTOSC", "WARTOŚĆ", "TOTAL", "RAZEM", "SUMA", "PORTFOLIO", "PORTFEL",
        "INVEST", "INVESTED", "PROFIT", "LOSS", "ZYSK", "STRATA", "RETURN", "TODAY",
        "DZIS", "DZIŚ", "PRICE", "CENA", "AVG", "AVERAGE", "SREDNIA", "ŚREDNIA",
        "COST", "KOSZT", "CASH", "GOTOWKA", "GOTÓWKA", "FREE", "FUNDS", "MARGIN",
        "REVOLUT", "TRADING", "XTB", "XSTATION", "DEGIRO", "ETORO", "IBKR", "MBANK",
        "BOSSA", "HOME", "SEARCH", "MENU", "MORE", "ALL", "TOP", "NEW", "LIVE",
        "MARKET", "RYNEK", "STOCK", "STOCKS", "CRYPTO", "KRYPTO", "SAVE", "EDIT",
        "PLN", "ZLT", "GBX", "PENCE", "CHANGE", "ZMIANA", "CHART", "WYKRES",
        "MY", "POSITIONS", "POZYCJE", "INVESTMENTS", "INWESTYCJE", "ACCOUNT", "KONTO",
        "PERFORMANCE", "BALANCE", "SALDO", "EQUITY", "RESULT", "WYNIK", "RESULTS",
        "FILTER", "SORT", "VIEW", "DETAILS", "BACK", "INFO", "ALERT", "ALERTS",
        "WATCHLIST", "DIVIDEND", "DIVIDENDS", "DYWIDENDA", "FEE", "FEES", "SPREAD",
        "NET", "GROSS", "DAY", "WEEK", "MONTH", "YEAR", "YTD", "MAX", "MIN",
        "INC", "CORP", "LTD", "PLC", "GRP", "HOLDING", "GROUP", "CLASS", "ADR",
        "SAXO", "SAXOTRADER", "SAXOINVESTOR", "EXPOSURE", "EKSPOZYCJA", "LICZBA",
        "QUANTITY", "AMOUNT", "AMT", "XNAS", "XNYS", "ARCX", "XETR", "XWAR",
        "XLON", "XPAR", "XAMS", "XMIL", "XMCE", "XBRU", "XCSE", "XSTO", "XSWX",
        "KUPNO", "KUP", "SPRZEDAJ", "SPRZEDAZ", "SPRZEDAŻ", "OTWARTE", "ZAMKNIETE",
        "OTW", "RYNKOWA", "ILOSC", "ILOŚĆ", "NAZWA", "INSTRUMENT", "DEPOZYT",
        "WALUTA", "MOJE", "SZUKAJ", "WART", "DZISIAJ", "HISTORIA", "PROWIZJA",
        "SWAP", "OBROT", "OBRÓT", "IN", "ON", "AT", "TO", "BY", "OF", "NO", "DE",
        "PL", "US", "UK", "FR", "ES", "IT", "NL", "CH", "DK", "SE", "FI", "BE",
    )

    private val BROKER_SUFFIXES = listOf(
        ".US", ".PL", ".DE", ".F", ".WA", ".L", ".PA", ".AS", ".MI", ".MC", ".SW",
        ".T", ".UK", ".FR", ".ES", ".IT", ".NL", ".CH", ".DK", ".SE", ".NO", ".FI",
        ".BE", ".PT", ".IE", ".AT", ".CZ", ".HU", ".RO", ".HK", ".EU", ".LU",
    )

    private val SUFFIX_TICKER_REGEX = Regex(
        """\b([A-Z0-9]{1,7}\.(?:US|PL|DE|F|WA|L|PA|AS|MI|MC|SW|T|UK|FR|ES|IT|NL|CH|DK|SE|NO|FI|BE|PT|IE|AT|CZ|HU|RO|HK|EU|LU))\b"""
    )
    private val PLAIN_TICKER_REGEX = Regex("""\b([A-Z]{2,5}(?:-[A-Z])?)\b""")
    private val SIGNED_NUMBER_REGEX = Regex("""[+-]\s*\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?""")
    private val NUMBER_TOKEN_REGEX = Regex("""(?<!\w)(\d{1,3}(?:[ \u00A0]\d{3})*(?:[.,]\d+)?|\d+(?:[.,]\d+)?)(?!\s*%)""")
    private val SHARE_WORD_REGEX = Regex(
        """(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)\s*(?:shares?|shs?|szt\.?|udzia[lł](?:y|[oó]w)?|units?|pcs|akcj[iea]|x)\b""",
        RegexOption.IGNORE_CASE
    )
    private val PREFIX_VOL_REGEX = Regex(
        """(?:wol(?:umen)?\.?|vol(?:ume)?\.?|qty|quantity|liczba|ilo[sś][cć]|shares?)\s*[:=]?\s*(\d+(?:[ \u00A0]\d{3})*(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE
    )
    private val CURRENCY_VALUE_REGEX = Regex(
        """(?:(\$|€|£|PLN|USD|EUR|GBP|CHF|DKK|SEK|NOK|z[lł])\s*(\d{1,3}(?:[ \u00A0.,]\d{3})*(?:[.,]\d{1,8})?|\d+(?:[.,]\d{1,8})?)|(\d{1,3}(?:[ \u00A0.,]\d{3})*(?:[.,]\d{1,8})?|\d+(?:[.,]\d{1,8})?)\s*(\$|€|£|PLN|USD|EUR|GBP|CHF|DKK|SEK|NOK|z[lł]))""",
        RegexOption.IGNORE_CASE
    )

    fun normalizeTicker(raw: String): String {
        var s = raw.trim().uppercase()
        if (s.contains(':')) s = s.substringAfter(':')
        for (suf in BROKER_SUFFIXES) {
            if (s.endsWith(suf) && s.length > suf.length) {
                s = s.removeSuffix(suf)
                break
            }
        }
        return s
    }

    fun extractTicker(line: String, preferSuffix: Boolean = false): String? {
        val upper = line.uppercase()
        val suffixed = SUFFIX_TICKER_REGEX.find(upper)?.groupValues?.get(1)
        if (suffixed != null) {
            val base = normalizeTicker(suffixed)
            if (base.isNotEmpty() && base !in STOP_WORDS) return base
        }
        if (preferSuffix && suffixed == null) {
            // Still allow plain uppercase tickers as fallback if clearly standalone
        }
        for (m in PLAIN_TICKER_REGEX.findAll(upper)) {
            val tok = m.groupValues[1]
            if (tok in STOP_WORDS) continue
            if (tok.length < 2 || tok.length > 5) continue
            // Reject common timestamps or chart ranges like "1M", "5D" (already filtered by A-Z only)
            // Avoid matching parts of mixed-case words by checking original line casing
            val origSlice = line.substring(m.range.first, m.range.last + 1)
            if (origSlice == origSlice.uppercase() && origSlice.any { it.isLetter() }) {
                return tok
            }
        }
        return null
    }

    fun parseNumber(raw: String): Double? = parseDecimal(raw, preferCommaAsDecimal = false)

    /**
     * Exact share-count parser: preserves all visible decimal digits and NEVER strips a single
     * comma as a thousands separator (e.g. Polish "0,125" -> 0.125, "1,375" -> 1.375).
     */
    fun parseShareNumber(raw: String): Double? = parseDecimal(raw, preferCommaAsDecimal = true)

    private fun parseDecimal(raw: String, preferCommaAsDecimal: Boolean): Double? {
        var s = raw.trim().replace("\u00A0", "").replace(" ", "")
        if (s.isEmpty()) return null
        val lastComma = s.lastIndexOf(',')
        val lastDot = s.lastIndexOf('.')
        s = when {
            lastComma > -1 && lastDot > -1 -> {
                if (lastComma > lastDot) s.replace(".", "").replace(',', '.')
                else s.replace(",", "")
            }
            lastComma > -1 -> {
                val commaCount = s.count { it == ',' }
                val intPart = s.substring(0, lastComma)
                val fracLen = s.length - lastComma - 1
                when {
                    commaCount >= 2 -> s.replace(",", "")
                    intPart == "0" || intPart == "-0" || intPart == "+0" -> s.replace(',', '.')
                    preferCommaAsDecimal -> s.replace(',', '.')
                    fracLen == 3 && intPart.isNotEmpty() && intPart.all { it.isDigit() } -> s.replace(",", "")
                    else -> s.replace(',', '.')
                }
            }
            else -> s
        }
        return s.toDoubleOrNull()
    }

    /** Clean IEEE-754 division noise (e.g. total / shares) while preserving up to 6 decimals. */
    fun cleanComputedCost(v: Double): Double {
        if (v <= 0.0 || !v.isFinite()) return 0.0
        return java.math.BigDecimal.valueOf(v)
            .setScale(6, java.math.RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toDouble()
    }

    /** Exact plain decimal string without scientific notation (e.g. 0.00001 -> "0.00001"). */
    fun formatExactDecimal(value: Double): String {
        if (!value.isFinite() || value == 0.0) return "0"
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    }

    fun detectCurrency(text: String, fallback: String = "USD"): String {
        val u = text.uppercase()
        return when {
            "$" in u || "USD" in u -> "USD"
            "€" in u || "EUR" in u -> "EUR"
            "£" in u || "GBP" in u -> "GBP"
            "PLN" in u || "ZŁ" in u || "ZL" in u -> "PLN"
            "CHF" in u -> "CHF"
            "DKK" in u -> "DKK"
            "SEK" in u -> "SEK"
            "NOK" in u -> "NOK"
            else -> fallback
        }
    }

    data class MoneyMatch(val amount: Double, val currency: String)

    data class OcrLineBox(
        val text: String,
        val left: Int,
        val top: Int,
        val bottom: Int,
        val right: Int = left,
    ) {
        val centerY: Int get() = (top + bottom) / 2
        val height: Int get() = (bottom - top).coerceAtLeast(1)
    }

    /**
     * Reconstruct visual horizontal rows from ML Kit bounding boxes so multi-column broker cards
     * (e.g. XTB: Wolumen | Wartość rynkowa | Zysk netto) stay on the same logical line while
     * preserving column boundaries with " | " so adjacent numbers never merge into thousands!
     * Also detects sideways (90°-rotated) donor phone text and groups along the orthogonal axis.
     */
    fun groupIntoRows(boxes: List<OcrLineBox>): List<String> {
        val valid = boxes.filter { it.text.isNotBlank() }
        if (valid.isEmpty()) return emptyList()

        val hasWidths = valid.any { it.right > it.left }
        val sortedHeights = valid.map { it.height }.sorted()
        val medianH = sortedHeights[sortedHeights.size / 2]

        val isSideways = if (hasWidths) {
            val sample = valid.filter { it.text.trim().length >= 3 }.ifEmpty { valid }
            val sHeights = sample.map { it.height }.sorted()
            val sWidths = sample.map { (it.right - it.left).coerceAtLeast(1) }.sorted()
            val sMedianH = sHeights[sHeights.size / 2]
            val sMedianW = sWidths[sWidths.size / 2]
            sMedianW < (sMedianH * 0.7) && sMedianH > 20
        } else {
            false
        }

        if (isSideways) {
            val sortedWidths = valid.map { (it.right - it.left).coerceAtLeast(1) }.sorted()
            val medianW = sortedWidths[sortedWidths.size / 2]
            val colTol = (medianW * 0.65).toInt().coerceAtLeast(10)
            val gapThreshold = (medianW * 0.9).toInt().coerceAtLeast(18)

            val cols = mutableListOf<MutableList<OcrLineBox>>()
            for (item in valid.sortedBy { (it.left + it.right) / 2 }) {
                val cx = (item.left + item.right) / 2
                val matchCol = cols.lastOrNull { col ->
                    val colCenter = col.sumOf { (it.left + it.right) / 2 } / col.size
                    kotlin.math.abs(cx - colCenter) <= colTol
                }
                if (matchCol != null) matchCol += item else cols += mutableListOf(item)
            }
            return cols.map { col ->
                val ordered = col.sortedBy { it.top }
                val sb = StringBuilder()
                ordered.forEachIndexed { idx, box ->
                    if (idx > 0) {
                        val gap = box.top - ordered[idx - 1].bottom
                        sb.append(if (gap >= gapThreshold) " | " else " ")
                    }
                    sb.append(box.text.trim())
                }
                sb.toString()
            }
        }

        val rowTolerance = (medianH * 0.65).toInt().coerceAtLeast(10)
        val columnGapThreshold = (medianH * 0.9).toInt().coerceAtLeast(18)

        val rows = mutableListOf<MutableList<OcrLineBox>>()
        for (item in valid.sortedBy { it.centerY }) {
            val matchRow = rows.lastOrNull { row ->
                val rowCenter = row.sumOf { it.centerY } / row.size
                kotlin.math.abs(item.centerY - rowCenter) <= rowTolerance
            }
            if (matchRow != null) {
                matchRow += item
            } else {
                rows += mutableListOf(item)
            }
        }
        return rows.map { row ->
            val ordered = row.sortedBy { it.left }
            val sb = StringBuilder()
            ordered.forEachIndexed { idx, box ->
                val txt = box.text.trim()
                if (idx > 0) {
                    val prev = ordered[idx - 1]
                    val gap = box.left - prev.right
                    val hasRealWidth = prev.right > prev.left
                    sb.append(if (!hasRealWidth || gap >= columnGapThreshold) " | " else " ")
                }
                sb.append(txt)
            }
            sb.toString()
        }
    }

    fun extractMoney(line: String): List<MoneyMatch> {
        val out = mutableListOf<MoneyMatch>()
        for (m in CURRENCY_VALUE_REGEX.findAll(line)) {
            val cur1 = m.groupValues[1]
            val num1 = m.groupValues[2]
            val num2 = m.groupValues[3]
            val cur2 = m.groupValues[4]
            val rawNum = num1.ifEmpty { num2 }
            val rawCur = cur1.ifEmpty { cur2 }
            val amt = parseNumber(rawNum) ?: continue
            if (amt > 0.0) out += MoneyMatch(amt, detectCurrency(rawCur))
        }
        return out
    }

    fun extractShareCountWithLabel(line: String): Double? {
        SHARE_WORD_REGEX.find(line)?.let { m ->
            return parseShareNumber(m.groupValues[1])?.takeIf { it > 0.0 }
        }
        PREFIX_VOL_REGEX.find(line)?.let { m ->
            return parseShareNumber(m.groupValues[1])?.takeIf { it > 0.0 }
        }
        return null
    }

    fun extractStandaloneShareCandidate(line: String): Double? {
        if (line.contains('%')) {
            val cleaned = line.replace(Regex("""[+-]?\d+(?:[.,]\d+)?\s*%"""), " ")
            return extractStandaloneShareCandidate(cleaned)
        }
        // Remove currency tokens and signed P&L deltas (+15,20 / -4,50) so they are never treated as share counts
        val stripped = SIGNED_NUMBER_REGEX.replace(CURRENCY_VALUE_REGEX.replace(line, " "), " ")
        for (m in NUMBER_TOKEN_REGEX.findAll(stripped)) {
            val v = parseShareNumber(m.groupValues[1]) ?: continue
            if (v > 0.0 && v < 1_000_000.0) return v
        }
        return null
    }

    fun isNoiseLine(line: String): Boolean {
        val t = line.trim()
        if (t.isEmpty()) return true
        // Keep standalone numbers like "0.5" or "12" (share counts on the line below a ticker!)
        if (Regex("""^\d+(?:[.,]\d+)?$""").matches(t)) return false
        if (t.length < 2) return true
        // Pure percentage / P&L delta line like "+1.42%"
        if (Regex("""^[+-]?\s*[\$€£]?\s*\d+(?:[.,]\d+)?\s*%$""").matches(t)) return true
        // Pure clock timestamps, dates, or punctuation dividers (e.g. "09:15", "2026-12-30", "---")
        if (Regex("""^\d{1,2}:\d{2}(?::\d{2})?$""").matches(t)) return true
        if (Regex("""^\d{1,4}[/\-.]\d{1,2}[/\-.]\d{1,4}$""").matches(t)) return true
        if (Regex("""^[:./\-\s]+$""").matches(t)) return true
        return false
    }

    fun cleanLines(rawLines: List<String>): List<String> =
        rawLines.map {
            it.trim()
                .replace('\u2212', '-') // Unicode minus −
                .replace('\u2013', '-') // En-dash –
                .replace('\u2014', '-') // Em-dash —
                .replace(Regex("""(?<=\d)[·•](?=\d)"""), ".") // OCR decimal middle-dot between digits
                .replace(Regex("""\s+"""), " ")
        }.filter { !isNoiseLine(it) }
}
