package com.example.stockscanner.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stockscanner.net.AuthState
import com.example.stockscanner.net.HubInfo

@Composable
fun HubProfileScreen(
    serverUrl: String,
    hubInfo: HubInfo?,
    authState: AuthState?,
    isBusy: Boolean,
    statusMessage: String?,
    isError: Boolean,
    onConnect: (String) -> Unit,
    onLogin: (Int, String) -> Unit,
    onLogout: () -> Unit,
    onOpenScanner: () -> Unit,
) {
    var urlInput by remember(serverUrl) { mutableStateOf(serverUrl) }
    var selectedSlot by remember { mutableIntStateOf(1) }
    var pinInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Stock Scanner · Hub v1",
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            color = SmtInk,
        )
        Text(
            text = "Skanuj akcje z ekranu drugiego telefonu kamerą (OCR 100% lokalnie na urządzeniu). Adres serwera możesz zmienić w dowolnym momencie, gdy ruszy publiczny hub.",
            fontSize = 13.sp,
            color = SmtMuted,
        )

        // Server / Hub Card
        Card(
            colors = CardDefaults.cardColors(containerColor = SmtCard),
            border = BorderStroke(1.dp, SmtLine),
            shape = RoundedCornerShape(14.dp),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = if (hubInfo != null) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = if (hubInfo != null) SmtGreen else SmtMuted,
                    )
                    Text(
                        text = if (hubInfo != null) "Połączono z Hub (${hubInfo.appVersion} · API ${hubInfo.apiVersion})"
                        else "Serwer Hub (opcjonalnie do zapisu)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = SmtInk,
                    )
                }

                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("Adres serwera (LAN lub publiczny)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { onConnect(urlInput) },
                        enabled = !isBusy,
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(Modifier.padding(horizontal = 3.dp))
                        Text("Połącz / Odśwież")
                    }
                    if (isBusy) CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.height(22.dp))
                }

                if (hubInfo != null) {
                    Text(
                        text = "Instrumenty: ${hubInfo.activeInstruments} · Brokerzy: ${hubInfo.brokersCount} · Newsy: ${hubInfo.newsFeedStatus}",
                        fontSize = 12.sp,
                        color = SmtGreen,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Quick Offline / Direct Camera CTA
        Button(
            onClick = onOpenScanner,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Rounded.CameraAlt, contentDescription = null)
            Spacer(Modifier.padding(horizontal = 4.dp))
            Text(
                text = if (authState?.authenticated == true) "Otwórz skaner kamerą" else "Przetestuj skaner kamerą (tryb lokalny)",
                fontWeight = FontWeight.Bold,
            )
        }

        if (!statusMessage.isNullOrBlank()) {
            Surface(
                color = if (isError) SmtRed.copy(alpha = 0.1f) else SmtGreenBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = statusMessage,
                    color = if (isError) SmtRed else SmtGreen,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        // Logged-in Profile Card
        val active = authState?.activeProfile
        if (authState?.authenticated == true && active != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SmtGreenBg),
                border = BorderStroke(1.dp, SmtGreen.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Zalogowano: #${active.slotNo} ${active.displayName}" + if (active.isMaster) " (Master)" else "",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = SmtInk,
                    )
                    Text(
                        text = if (active.eduAck) "Zastrzeżenie edukacyjne zaakceptowane — możesz zapisywać skany."
                        else "Przy zapisie pierwszej pozycji aplikacja poprosi o akceptację zastrzeżenia edukacyjnego.",
                        fontSize = 12.sp,
                        color = SmtMuted,
                    )
                    OutlinedButton(onClick = onLogout, enabled = !isBusy) {
                        Icon(Icons.Rounded.Logout, contentDescription = null)
                        Spacer(Modifier.padding(horizontal = 3.dp))
                        Text("Wyloguj")
                    }
                }
            }
        } else if (authState != null && authState.profiles.isNotEmpty()) {
            // Slot Selector + PIN Login
            Card(
                colors = CardDefaults.cardColors(containerColor = SmtCard),
                border = BorderStroke(1.dp, SmtLine),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Zaloguj profil inwestora (Slot 1–10)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SmtInk)

                    authState.profiles.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { slot ->
                                val isSelected = selectedSlot == slot.slotNo
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { selectedSlot = slot.slotNo },
                                    color = if (isSelected) SmtAmberBg else SmtSoft,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) SmtAccent else SmtLine),
                                ) {
                                    Column(modifier = Modifier.padding(9.dp)) {
                                        Text(
                                            text = "#${slot.slotNo} ${if (slot.isMaster) "Master" else "Profil"}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SmtMuted,
                                        )
                                        Text(
                                            text = slot.displayName,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SmtInk,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = if (slot.pinConfigured) "PIN ustawiony" else "Brak PIN-u",
                                            fontSize = 10.sp,
                                            color = if (slot.pinConfigured) SmtGreen else SmtAmberInk,
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }

                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 12) pinInput = it.filter(Char::isDigit) },
                        label = { Text("PIN dla slotu #$selectedSlot") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onLogin(selectedSlot, pinInput)
                            pinInput = ""
                        },
                        enabled = !isBusy && pinInput.length >= 4,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Odblokuj profil #$selectedSlot", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
