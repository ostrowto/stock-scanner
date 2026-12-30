package com.example.stockscanner.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SmtCream = Color(0xFFFCF7EC)
val SmtSoft = Color(0xFFF3EBD8)
val SmtCard = Color(0xFFFFFDF8)
val SmtLine = Color(0xFFD5C4A1)
val SmtInk = Color(0xFF3F3528)
val SmtMuted = Color(0xFF6E604A)
val SmtAccent = Color(0xFF9B6B43)
val SmtGreen = Color(0xFF2E7D32)
val SmtGreenBg = Color(0xFFE3F2E5)
val SmtRed = Color(0xFFB3261E)
val SmtAmberBg = Color(0xFFF7EBD1)
val SmtAmberInk = Color(0xFF7A4F00)

private val ScannerColors = lightColorScheme(
    primary = SmtAccent,
    onPrimary = Color(0xFFFFFBF2),
    secondary = SmtGreen,
    onSecondary = Color.White,
    background = SmtCream,
    onBackground = SmtInk,
    surface = SmtSoft,
    onSurface = SmtInk,
    surfaceVariant = SmtCard,
    onSurfaceVariant = SmtMuted,
    outline = SmtLine,
    error = SmtRed,
)

@Composable
fun StockScannerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ScannerColors,
        content = content,
    )
}
