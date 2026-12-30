package com.example.stockscanner.parser

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ScanEventKind {
    ADDED,
    UPDATED,
    DUPLICATE,
    WARNING,
    SAVED,
    UNMATCHED,
    ERROR,
}

data class ScanEvent(
    val id: String = UUID.randomUUID().toString(),
    val kind: ScanEventKind,
    val title: String,
    val detail: String = "",
    val positionId: String? = null,
    val timeLabel: String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()),
)
