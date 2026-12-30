package com.example.stockscanner.parser

import java.util.UUID

data class ScannedPosition(
    val id: String = UUID.randomUUID().toString(),
    val symbol: String,
    val shares: Double,
    val avgCost: Double = 0.0,
    val currency: String = "USD",
    val broker: String,
    val marketValue: Double = 0.0,
    val netProfit: Double? = null,
    val rawSnippet: String = "",
    val confidence: Float = 0.8f,
    val notes: String = "Camera scan",
) {
    /** Canonical dedup key across multi-screen scans. */
    val dedupKey: String
        get() = "${symbol.trim().uppercase()}|${broker.trim().uppercase()}"
}
