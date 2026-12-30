package com.example.stockscanner.parser

/**
 * Plugin interface for broker-specific OCR parsers.
 *
 * Adding a new broker later (DEGIRO, Trade Republic, eToro, IBKR, mBank, DM BOS...)
 * only requires implementing this interface and adding one entry in [BrokerRegistry].
 */
interface BrokerParser {
    /** Matches backend `GLOBAL_BROKERS` code (e.g. REVOLUT, T212, XTB, OTHER). */
    val brokerCode: String
    val displayName: String
    val shortHint: String

    /** Higher score means the raw OCR screen text looks more like this broker UI. */
    fun detectScore(lines: List<String>): Int

    /** Parse OCR text lines from one phone screen into candidate positions. */
    fun parse(lines: List<String>): List<ScannedPosition>
}
