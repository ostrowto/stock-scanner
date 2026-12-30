package com.example.stockscanner.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.AccountCircle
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
    lastIdentifier: String,
    hubInfo: HubInfo?,
    authState: AuthState?,
    isBusy: Boolean,
    statusMessage: String?,
    isError: Boolean,
    onConnect: (String) -> Unit,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    onOpenScanner: () -> Unit,
) {
    var urlInput by remember(serverUrl) { mutableStateOf(serverUrl) }
    var identifierInput by remember(lastIdentifier) { mutableStateOf(lastIdentifier) }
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = SmtGreen,
                        )
                        Column {
                            Text(
                                text = "Zalogowano: ${active.displayName}" + if (active.isMaster) " (Master)" else "",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = SmtInk,
                            )
                            Text(
                                text = if (active.email.isNotBlank()) "E-mail: ${active.email} · Profil #${active.slotNo}"
                                else "Brak przypisanego e-maila · Profil #${active.slotNo}",
                                fontSize = 12.sp,
                                color = SmtMuted,
                            )
                        }
                    }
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
        } else if (hubInfo != null) {
            // Private Login by Profile Name or Email (never exposes other users' profiles)
            Card(
                colors = CardDefaults.cardColors(containerColor = SmtCard),
                border = BorderStroke(1.dp, SmtLine),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Logowanie do profilu",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = SmtInk,
                    )
                    Text(
                        text = "Wpisz nazwę swojego profilu lub adres e-mail oraz PIN. Lista pozostałych profili jest ukryta.",
                        fontSize = 12.sp,
                        color = SmtMuted,
                    )

                    OutlinedTextField(
                        value = identifierInput,
                        onValueChange = { identifierInput = it },
                        label = { Text("Nazwa profilu lub e-mail") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 12) pinInput = it.filter(Char::isDigit) },
                        label = { Text("PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Button(
                        onClick = {
                            onLogin(identifierInput.trim(), pinInput)
                            pinInput = ""
                        },
                        enabled = !isBusy && identifierInput.isNotBlank() && pinInput.length >= 4,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Zaloguj się", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
