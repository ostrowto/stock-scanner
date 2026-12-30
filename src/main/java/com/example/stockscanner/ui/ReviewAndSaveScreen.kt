package com.example.stockscanner.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stockscanner.parser.ScannedPosition

@Composable
fun ReviewAndSaveScreen(
    positions: List<ScannedPosition>,
    lastRawLines: List<String>,
    selectedBroker: String,
    isAuthenticated: Boolean,
    needsEduAck: Boolean,
    isBusy: Boolean,
    resultBanner: String?,
    isError: Boolean,
    onUpdate: (ScannedPosition) -> Unit,
    onDelete: (String) -> Unit,
    onAddManual: () -> Unit,
    onClearAll: () -> Unit,
    onAcceptEduAndSave: () -> Unit,
    onSaveBatch: () -> Unit,
) {
    var showRawOcr by remember { mutableStateOf(false) }
    var showEduDialog by remember { mutableStateOf(false) }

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

    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Weryfikacja pozycji (${positions.size})", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = SmtInk)
                Text("Sprawdź kropki/przecinki w ilościach przed zapisem.", fontSize = 12.sp, color = SmtMuted)
            }
            OutlinedButton(onClick = onAddManual) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Text("Dodaj")
            }
        }

        if (!resultBanner.isNullOrBlank()) {
            Surface(
                color = if (isError) SmtRed.copy(alpha = 0.1f) else SmtGreenBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = resultBanner,
                    color = if (isError) SmtRed else SmtGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                EditablePositionCard(pos = pos, onUpdate = onUpdate, onDelete = { onDelete(pos.id) })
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

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClearAll, enabled = positions.isNotEmpty() && !isBusy) {
                Text("Wyczyść")
            }
            Button(
                onClick = {
                    if (needsEduAck) showEduDialog = true else onSaveBatch()
                },
                enabled = positions.isNotEmpty() && !isBusy && isAuthenticated,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                Spacer(Modifier.padding(horizontal = 4.dp))
                Text(
                    text = if (isAuthenticated) "Zapisz do portfela ($selectedBroker)" else "Zaloguj się w zakładce Hub",
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun EditablePositionCard(
    pos: ScannedPosition,
    onUpdate: (ScannedPosition) -> Unit,
    onDelete: () -> Unit,
) {
    var sharesText by remember(pos.id) { mutableStateOf(pos.shares.toString()) }
    var avgText by remember(pos.id) { mutableStateOf(if (pos.avgCost > 0.0) pos.avgCost.toString() else "") }

    Card(
        colors = CardDefaults.cardColors(containerColor = SmtCard),
        border = BorderStroke(1.dp, SmtLine),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                        val parsed = raw.replace(',', '.').toDoubleOrNull()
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
                        val parsed = raw.replace(',', '.').toDoubleOrNull() ?: 0.0
                        onUpdate(pos.copy(avgCost = parsed.coerceAtLeast(0.0)))
                    },
                    label = { Text("Śr. cena (${pos.currency})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            if (pos.rawSnippet.isNotBlank()) {
                Text("OCR: ${pos.rawSnippet}", fontSize = 10.sp, color = SmtMuted, maxLines = 1)
            }
        }
    }
}
