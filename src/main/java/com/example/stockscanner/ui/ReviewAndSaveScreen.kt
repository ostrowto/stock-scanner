package com.example.stockscanner.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stockscanner.net.SavedConfirmation
import com.example.stockscanner.parser.OcrTextUtils
import com.example.stockscanner.parser.ScanEvent
import com.example.stockscanner.parser.ScanEventKind
import com.example.stockscanner.parser.ScannedPosition

@Composable
fun ReviewAndSaveScreen(
    positions: List<ScannedPosition>,
    lockedConfirmations: Map<String, SavedConfirmation>,
    scanEvents: List<ScanEvent>,
    lastRawLines: List<String>,
    selectedBroker: String,
    isAuthenticated: Boolean,
    needsEduAck: Boolean,
    isBusy: Boolean,
    resultBanner: String?,
    isError: Boolean,
    onUpdate: (ScannedPosition) -> Unit,
    onUnlockPosition: (String) -> Unit,
    onDelete: (String) -> Unit,
    onAddManual: () -> Unit,
    onConvertAllToTickersOnly: () -> Unit,
    onDeduplicateSymbols: () -> Unit,
    canUndoLastBatch: Boolean,
    onUndoLastBatch: () -> Unit,
    onClearAll: () -> Unit,
    onGoToHub: () -> Unit,
    onAcceptEduAndSave: () -> Unit,
    onSaveBatch: () -> Unit,
) {
    var showRawOcr by remember { mutableStateOf(false) }
    var showEduDialog by remember { mutableStateOf(false) }
    var pendingUnlockTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showLog by remember { mutableStateOf(true) }
    var resetEpoch by remember { mutableStateOf(0) }
    val unlockedCount = remember(positions, lockedConfirmations) {
        positions.count { it.id !in lockedConfirmations }
    }

    val symbolCounts = remember(positions) {
        positions.groupingBy { it.symbol.trim().uppercase() }.eachCount()
    }
    val duplicateCount = remember(symbolCounts) {
        symbolCounts.values.sumOf { (it - 1).coerceAtLeast(0) }
    }

    if (showEduDialog) {
        AlertDialog(
            onDismissRequest = { showEduDialog = false },
            title = { Text("Zastrzeżenie edukacyjne") },
            text = {
                Text("Stock Market Tracker służy wyłącznie do celów edukacyjnych, symulacji i prywatnego śledzenia portfela. Nie stanowi doradztwa finansowego. Zaakceptować i zapisać pozycje?")
            },
            confirmButton = {
                Button(onClick = {
                    showEduDialog = false
                    onAcceptEduAndSave()
                }) { Text("Akceptuję i zapisz") }
            },
            dismissButton = {
                TextButton(onClick = { showEduDialog = false }) { Text("Anuluj") }
            },
        )
    }

    val unlockTarget = pendingUnlockTarget
    if (unlockTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingUnlockTarget = null },
            title = { Text("Odblokować pozycję ${unlockTarget.second}?") },
            text = {
                Text("Zapisane wartości w bazie pozostają bez zmian, dopóki nie poprawisz pól i nie wyślesz ich ponownie.")
            },
            confirmButton = {
                Button(onClick = {
                    onUnlockPosition(unlockTarget.first)
                    pendingUnlockTarget = null
                }) { Text("Odblokuj") }
            },
            dismissButton = {
                TextButton(onClick = { pendingUnlockTarget = null }) { Text("Anuluj") }
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Header row (weight prevents "+ Dodaj" from squishing on 360dp screens)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Weryfikacja pozycji (${positions.size})",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = SmtInk,
                    maxLines = 1,
                )
                Text(
                    text = "Broker: $selectedBroker · popraw wartości lub przelicz z XTB.",
                    fontSize = 12.sp,
                    color = SmtMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                onClick = onAddManual,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Text("Dodaj", maxLines = 1)
            }
        }

        if (positions.any { it.id !in lockedConfirmations && it.shares > 0.0 }) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = {
                        onConvertAllToTickersOnly()
                        resetEpoch++
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("Wyślij tylko nazwy (wyzeruj liczby)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Duplicate warning banner
        if (duplicateCount > 0) {
            Surface(
                color = SmtAmberBg,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, SmtAmberInk.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = SmtAmberInk)
                    Text(
                        text = "Wykryto duplikaty tickerów: $duplicateCount",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmtAmberInk,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDeduplicateSymbols) {
                        Text("Usuń duplikaty", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }

        // Auth status warning so user always knows why Save is local-only vs synced
        if (!isAuthenticated && positions.isNotEmpty()) {
            Surface(
                color = SmtAmberBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Zapisane tylko lokalnie. Zaloguj się w Hub / Profil, aby wysłać do bazy.",
                        fontSize = 11.5.sp,
                        color = SmtAmberInk,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onGoToHub) {
                        Text("Zaloguj", maxLines = 1)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Activity log (every position read, duplicate, error, or saved item)
            if (scanEvents.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SmtCard),
                        border = BorderStroke(1.dp, SmtLine),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Dziennik skanowania i zapisu (${scanEvents.size})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = SmtInk,
                                )
                                TextButton(onClick = { showLog = !showLog }) {
                                    Text(if (showLog) "Zwiń" else "Pokaż")
                                }
                            }
                            if (showLog) {
                                scanEvents.take(25).forEach { ev ->
                                    val color = when (ev.kind) {
                                        ScanEventKind.ADDED, ScanEventKind.SAVED -> SmtGreen
                                        ScanEventKind.UPDATED -> SmtAccent
                                        ScanEventKind.DUPLICATE, ScanEventKind.WARNING, ScanEventKind.UNMATCHED -> SmtAmberInk
                                        ScanEventKind.ERROR -> SmtRed
                                    }
                                    Text(
                                        text = "[${ev.timeLabel}] ${ev.title}" +
                                            if (ev.detail.isNotBlank()) " — ${ev.detail}" else "",
                                        fontSize = 11.sp,
                                        color = color,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (positions.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SmtCard),
                        border = BorderStroke(1.dp, SmtLine),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Brak zeskanowanych pozycji", fontWeight = FontWeight.Bold, color = SmtInk)
                            Text(
                                "Przejdź do zakładki Skaner i wyceluj w ekran portfela (lub dodaj pozycję ręcznie).",
                                fontSize = 12.sp,
                                color = SmtMuted,
                            )
                        }
                    }
                }
            }

            items(positions, key = { it.id }) { pos ->
                val lockInfo = lockedConfirmations[pos.id]
                if (lockInfo != null) {
                    LockedSavedPositionCard(
                        confirmation = lockInfo,
                        onRequestUnlock = { pendingUnlockTarget = pos.id to lockInfo.matchedSymbol },
                    )
                } else {
                    val symCount = symbolCounts[pos.symbol.trim().uppercase()] ?: 1
                    EditablePositionCard(
                        pos = pos,
                        resetEpoch = resetEpoch,
                        isDuplicateTicker = symCount > 1,
                        onUpdate = onUpdate,
                        onDelete = { onDelete(pos.id) },
                    )
                }
            }

            if (lastRawLines.isNotEmpty()) {
                item {
                    TextButton(onClick = { showRawOcr = !showRawOcr }) {
                        Text(if (showRawOcr) "Ukryj surowy tekst OCR" else "Pokaż surowy tekst OCR (${lastRawLines.size} linii)")
                    }
                    if (showRawOcr) {
                        Surface(
                            color = SmtCard,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, SmtLine),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = lastRawLines.joinToString("\n"),
                                fontSize = 11.sp,
                                color = SmtMuted,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }
        }

        if (!resultBanner.isNullOrBlank()) {
            Surface(
                color = if (isError) SmtRed.copy(alpha = 0.14f) else SmtGreenBg,
                border = BorderStroke(1.dp, if (isError) SmtRed.copy(alpha = 0.5f) else SmtGreen.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = resultBanner,
                    color = if (isError) SmtRed else SmtGreen,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canUndoLastBatch) {
                OutlinedButton(
                    onClick = onUndoLastBatch,
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Cofnij ostatni skan")
                }
            }
            OutlinedButton(
                onClick = onClearAll,
                enabled = (positions.isNotEmpty() || scanEvents.isNotEmpty()) && !isBusy,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text("Wyczyść", maxLines = 1, color = SmtRed)
            }
            Button(
                onClick = {
                    if (!isAuthenticated) {
                        onGoToHub()
                    } else if (needsEduAck) {
                        showEduDialog = true
                    } else {
                        onSaveBatch()
                    }
                },
                enabled = unlockedCount > 0 && !isBusy,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = if (positions.isNotEmpty() && unlockedCount == 0) Icons.Rounded.Lock else Icons.Rounded.CloudUpload,
                    contentDescription = null,
                )
                Spacer(Modifier.padding(horizontal = 3.dp))
                Text(
                    text = when {
                        isBusy -> "Wysyłanie..."
                        positions.isNotEmpty() && unlockedCount == 0 -> "Zapisane i zablokowane (${positions.size})"
                        isAuthenticated -> "Wyślij do bazy ($unlockedCount)"
                        else -> "Zaloguj i wyślij"
                    },
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun LockedSavedPositionCard(
    confirmation: SavedConfirmation,
    onRequestUnlock: () -> Unit,
) {
    val actionLabel = when (confirmation.action) {
        "created" -> "Utworzono"
        "created_new" -> "Utworzono (nowy symbol)"
        "created_empty", "created_empty_new" -> "Zapisano nazwę (do uzupełnienia)"
        "updated" -> "Zaktualizowano"
        "kept" -> "Zachowano istniejącą ilość"
        else -> confirmation.action
    }
    val sharesTxt = if (confirmation.shares > 0.0) {
        "${OcrTextUtils.formatExactDecimal(confirmation.shares)} szt."
    } else {
        "do uzupełnienia"
    }
    val priceTxt = if (confirmation.avgCost > 0.0) {
        "${OcrTextUtils.formatExactDecimal(confirmation.avgCost)} ${confirmation.currency}"
    } else {
        "brak (do uzupełnienia)"
    }
    val symbolLabel = if (confirmation.inputSymbol.equals(confirmation.matchedSymbol, ignoreCase = true)) {
        confirmation.matchedSymbol
    } else {
        "${confirmation.inputSymbol} → ${confirmation.matchedSymbol}"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SmtGreenBg),
        border = BorderStroke(1.5.dp, SmtGreen.copy(alpha = 0.65f)),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = SmtGreen)
                    Column {
                        Text(
                            text = "$symbolLabel · ${confirmation.broker}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = SmtInk,
                        )
                        Text(
                            text = "Zapisano na sztywno · $actionLabel" +
                                if (confirmation.savedAtLabel.isNotBlank()) " (${confirmation.savedAtLabel})" else "",
                            fontSize = 11.sp,
                            color = SmtGreen,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                OutlinedButton(
                    onClick = onRequestUnlock,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = null)
                    Spacer(Modifier.padding(horizontal = 2.dp))
                    Text("Odblokuj", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Ilość zapisana", fontSize = 10.5.sp, color = SmtMuted)
                    Text(sharesTxt, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SmtInk)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Śr. cena zapisana", fontSize = 10.5.sp, color = SmtMuted)
                    Text(priceTxt, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SmtInk)
                }
            }

            when (confirmation.autoTracked) {
                true -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SmtGreen)
                    Text(
                        text = "Śledzenie kursów na żywo aktywne (auto-aktualizacja)",
                        fontSize = 11.sp,
                        color = SmtGreen,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                false -> Text(
                    text = "⚠ Nowy symbol (manual_scanner) — nie jest jeszcze śledzony automatycznie; podepnij ticker Yahoo/DB w aplikacji głównej.",
                    fontSize = 11.sp,
                    color = SmtAmberInk,
                    fontWeight = FontWeight.SemiBold,
                )
                null -> Unit
            }
        }
    }
}

@Composable
private fun EditablePositionCard(
    pos: ScannedPosition,
    resetEpoch: Int,
    isDuplicateTicker: Boolean,
    onUpdate: (ScannedPosition) -> Unit,
    onDelete: () -> Unit,
) {
    // Key ONLY by (pos.id, resetEpoch) so typing decimals like "33,73" or "33.05" never resets or strips characters!
    var sharesText by remember(pos.id, resetEpoch) { mutableStateOf(if (pos.shares > 0.0) OcrTextUtils.formatExactDecimal(pos.shares) else "") }
    var avgText by remember(pos.id, resetEpoch) { mutableStateOf(if (pos.avgCost > 0.0) OcrTextUtils.formatExactDecimal(pos.avgCost) else "") }
    var mvText by remember(pos.id, resetEpoch) { mutableStateOf(if (pos.marketValue > 0.0) OcrTextUtils.formatExactDecimal(pos.marketValue) else "") }
    var npText by remember(pos.id, resetEpoch) { mutableStateOf(pos.netProfit?.let { OcrTextUtils.formatExactDecimal(it) } ?: "") }
    var showCalc by remember(pos.id) { mutableStateOf(pos.marketValue > 0.0) }
    val needsFill = pos.shares <= 0.0

    Card(
        colors = CardDefaults.cardColors(containerColor = if (isDuplicateTicker) SmtAmberBg else SmtCard),
        border = BorderStroke(if (isDuplicateTicker) 1.5.dp else 1.dp, if (isDuplicateTicker) SmtAmberInk else SmtLine),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isDuplicateTicker) {
                Text(
                    text = "⚠ Duplikat tickera ${pos.symbol} — sprawdź, czy nie zeskanowano go dwa razy",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SmtAmberInk,
                )
            } else if (needsFill) {
                Text(
                    text = "Do uzupełnienia — możesz wysłać samą nazwę albo wpisać ilość poniżej",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SmtAmberInk,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = pos.symbol,
                    onValueChange = { onUpdate(pos.copy(symbol = it.uppercase().take(16))) },
                    label = { Text("Ticker") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = pos.broker,
                    onValueChange = { onUpdate(pos.copy(broker = it.uppercase().take(16))) },
                    label = { Text("Broker") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Usuń", tint = SmtRed)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = sharesText,
                    onValueChange = { raw ->
                        sharesText = raw
                        val parsed = if (raw.isBlank()) 0.0 else OcrTextUtils.parseShareNumber(raw)
                        if (parsed != null && parsed >= 0.0) onUpdate(pos.copy(shares = parsed))
                    },
                    label = { Text("Ilość akcji") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = avgText,
                    onValueChange = { raw ->
                        avgText = raw
                        val parsed = OcrTextUtils.parseShareNumber(raw) ?: 0.0
                        onUpdate(pos.copy(avgCost = parsed.coerceAtLeast(0.0)))
                    },
                    label = { Text("Śr. cena (${pos.currency})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }

            // Quick currency selector + toggle for XTB manual price calculator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("USD", "EUR", "PLN", "GBP", "CHF").forEach { cur ->
                        FilterChip(
                            selected = pos.currency.equals(cur, ignoreCase = true),
                            onClick = { onUpdate(pos.copy(currency = cur)) },
                            label = { Text(cur, fontSize = 11.sp) },
                        )
                    }
                }
                TextButton(onClick = { showCalc = !showCalc }) {
                    Icon(Icons.Rounded.Calculate, contentDescription = null)
                    Text(if (showCalc) "Ukryj" else "Przelicz", fontSize = 11.sp, maxLines = 1)
                }
            }

            // Manual XTB helper: compute exact avgCost = (Wartość rynkowa - Zysk netto) / Ilość
            if (showCalc) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = mvText,
                        onValueChange = { raw ->
                            mvText = raw
                            val parsed = OcrTextUtils.parseShareNumber(raw) ?: 0.0
                            onUpdate(pos.copy(marketValue = parsed.coerceAtLeast(0.0)))
                        },
                        label = { Text("Wartość rynk.") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = npText,
                        onValueChange = { raw ->
                            npText = raw
                            val parsed = if (raw.isBlank()) null else OcrTextUtils.parseShareNumber(raw)
                            onUpdate(pos.copy(netProfit = parsed))
                        },
                        label = { Text("Zysk (+/-)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = {
                            val sh = OcrTextUtils.parseShareNumber(sharesText) ?: pos.shares
                            val mv = OcrTextUtils.parseShareNumber(mvText) ?: 0.0
                            val np = if (npText.isBlank()) 0.0 else (OcrTextUtils.parseShareNumber(npText) ?: 0.0)
                            if (sh > 0.0 && mv > 0.0 && (mv - np) > 0.0) {
                                val computed = OcrTextUtils.cleanComputedCost((mv - np) / sh)
                                avgText = OcrTextUtils.formatExactDecimal(computed)
                                onUpdate(pos.copy(shares = sh, marketValue = mv, netProfit = if (npText.isBlank()) null else np, avgCost = computed))
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) {
                        Text("=", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    }
                }
            }

            if (pos.rawSnippet.isNotBlank()) {
                Text(
                    text = "OCR: ${pos.rawSnippet}",
                    fontSize = 10.5.sp,
                    color = SmtMuted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
