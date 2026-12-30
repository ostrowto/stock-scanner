package com.example.stockscanner

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.stockscanner.net.AuthState
import com.example.stockscanner.net.HubApiClient
import com.example.stockscanner.net.HubInfo
import com.example.stockscanner.parser.BrokerRegistry
import com.example.stockscanner.parser.ScannedPosition
import com.example.stockscanner.ui.CameraScannerScreen
import com.example.stockscanner.ui.HubProfileScreen
import com.example.stockscanner.ui.ReviewAndSaveScreen
import com.example.stockscanner.ui.SmtCream
import com.example.stockscanner.ui.SmtSoft
import com.example.stockscanner.ui.StockScannerTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = getSharedPreferences("stock_scanner_prefs", Context.MODE_PRIVATE)
        val initialUrl = prefs.getString("server_url", HubApiClient.DEFAULT_BASE_URL)
            ?: HubApiClient.DEFAULT_BASE_URL
        val apiClient = HubApiClient(initialUrl)

        setContent {
            StockScannerTheme {
                val scope = rememberCoroutineScope()
                var tab by remember { mutableIntStateOf(0) } // 0 = Hub/Profil, 1 = Skaner, 2 = Lista
                var serverUrl by remember { mutableStateOf(apiClient.baseUrl) }
                var hubInfo by remember { mutableStateOf<HubInfo?>(null) }
                var authState by remember { mutableStateOf<AuthState?>(null) }
                var isBusy by remember { mutableStateOf(false) }
                var hubMsg by remember { mutableStateOf<String?>(null) }
                var hubIsErr by remember { mutableStateOf(false) }

                var selectedBroker by remember { mutableStateOf("REVOLUT") }
                var positions by remember { mutableStateOf<List<ScannedPosition>>(emptyList()) }
                var lastRawLines by remember { mutableStateOf<List<String>>(emptyList()) }
                var scanFeedback by remember { mutableStateOf<String?>(null) }
                var reviewMsg by remember { mutableStateOf<String?>(null) }
                var reviewIsErr by remember { mutableStateOf(false) }

                fun refreshServer(targetUrl: String) {
                    scope.launch {
                        isBusy = true
                        hubMsg = null
                        apiClient.updateBaseUrl(targetUrl)
                        serverUrl = apiClient.baseUrl
                        prefs.edit().putString("server_url", serverUrl).apply()

                        val infoRes = apiClient.fetchHubInfo()
                        infoRes.onSuccess { hubInfo = it }.onFailure {
                            hubInfo = null
                            hubMsg = "Brak połączenia z $serverUrl (${it.message}). Możesz użyć trybu lokalnego."
                            hubIsErr = true
                        }
                        if (infoRes.isSuccess) {
                            apiClient.fetchAuthMe().onSuccess {
                                authState = it
                                hubMsg = "Połączono z ${infoRes.getOrNull()?.service} ${infoRes.getOrNull()?.appVersion}"
                                hubIsErr = false
                            }
                        }
                        isBusy = false
                    }
                }

                LaunchedEffect(Unit) {
                    refreshServer(serverUrl)
                }

                Scaffold(
                    containerColor = SmtCream,
                    bottomBar = {
                        NavigationBar(containerColor = SmtSoft) {
                            NavigationBarItem(
                                selected = tab == 0,
                                onClick = { tab = 0 },
                                icon = { Icon(Icons.Rounded.Hub, contentDescription = null) },
                                label = { Text("Hub / Profil") },
                            )
                            NavigationBarItem(
                                selected = tab == 1,
                                onClick = { tab = 1 },
                                icon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
                                label = { Text("Skaner") },
                            )
                            NavigationBarItem(
                                selected = tab == 2,
                                onClick = { tab = 2 },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (positions.isNotEmpty()) Badge { Text("${positions.size}") }
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Checklist, contentDescription = null)
                                    }
                                },
                                label = { Text("Pozycje") },
                            )
                        }
                    },
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        when (tab) {
                            0 -> HubProfileScreen(
                                serverUrl = serverUrl,
                                hubInfo = hubInfo,
                                authState = authState,
                                isBusy = isBusy,
                                statusMessage = hubMsg,
                                isError = hubIsErr,
                                onConnect = { refreshServer(it) },
                                onLogin = { slotNo, pin ->
                                    scope.launch {
                                        isBusy = true
                                        apiClient.login(slotNo, pin)
                                            .onSuccess {
                                                apiClient.fetchAuthMe().onSuccess { st -> authState = st }
                                                hubMsg = "Odblokowano profil #$slotNo (${it.displayName})"
                                                hubIsErr = false
                                                tab = 1
                                            }
                                            .onFailure {
                                                hubMsg = it.message ?: "Błąd logowania"
                                                hubIsErr = true
                                            }
                                        isBusy = false
                                    }
                                },
                                onLogout = {
                                    scope.launch {
                                        isBusy = true
                                        apiClient.logout()
                                        apiClient.fetchAuthMe().onSuccess { authState = it }
                                        hubMsg = "Wylogowano."
                                        hubIsErr = false
                                        isBusy = false
                                    }
                                },
                                onOpenScanner = { tab = 1 },
                            )

                            1 -> CameraScannerScreen(
                                selectedBroker = selectedBroker,
                                scannedCount = positions.size,
                                lastFeedback = scanFeedback,
                                onBrokerSelected = { selectedBroker = it },
                                onCaptureLines = { lines, broker ->
                                    lastRawLines = lines
                                    val found = BrokerRegistry.parseWith(broker, lines)
                                    val before = positions.size
                                    positions = BrokerRegistry.mergeDeduplicated(positions, found)
                                    val added = positions.size - before
                                    scanFeedback = if (found.isEmpty()) {
                                        "Nie wykryto pozycji (${lines.size} linii OCR). Zbliż aparat lub zmień brokera."
                                    } else {
                                        "Wykryto ${found.size} (${if (added > 0) "+$added nowych" else "duplikaty pominięte"}). Możesz przewinąć drugi telefon."
                                    }
                                },
                                onOpenReview = { tab = 2 },
                            )

                            2 -> ReviewAndSaveScreen(
                                positions = positions,
                                lastRawLines = lastRawLines,
                                selectedBroker = selectedBroker,
                                isAuthenticated = authState?.authenticated == true,
                                needsEduAck = authState?.authenticated == true && authState?.activeProfile?.eduAck == false,
                                isBusy = isBusy,
                                resultBanner = reviewMsg,
                                isError = reviewIsErr,
                                onUpdate = { updated ->
                                    positions = positions.map { if (it.id == updated.id) updated else it }
                                },
                                onDelete = { id ->
                                    positions = positions.filterNot { it.id == id }
                                },
                                onAddManual = {
                                    positions = positions + ScannedPosition(
                                        symbol = "AAPL",
                                        shares = 1.0,
                                        avgCost = 0.0,
                                        currency = "USD",
                                        broker = selectedBroker,
                                        rawSnippet = "Dodano ręcznie",
                                    )
                                },
                                onClearAll = {
                                    positions = emptyList()
                                    reviewMsg = null
                                },
                                onAcceptEduAndSave = {
                                    scope.launch {
                                        isBusy = true
                                        apiClient.ackEdu().onSuccess {
                                            apiClient.fetchAuthMe().onSuccess { st -> authState = st }
                                            apiClient.savePositionsBatch(positions, selectedBroker)
                                                .onSuccess { res ->
                                                    reviewMsg = res.rawMessage +
                                                        if (res.unmatchedSymbols.isNotEmpty())
                                                            " Brak w bazie: ${res.unmatchedSymbols.joinToString()}"
                                                        else ""
                                                    reviewIsErr = false
                                                }
                                                .onFailure {
                                                    reviewMsg = it.message
                                                    reviewIsErr = true
                                                }
                                        }.onFailure {
                                            reviewMsg = it.message
                                            reviewIsErr = true
                                        }
                                        isBusy = false
                                    }
                                },
                                onSaveBatch = {
                                    scope.launch {
                                        isBusy = true
                                        apiClient.savePositionsBatch(positions, selectedBroker)
                                            .onSuccess { res ->
                                                reviewMsg = res.rawMessage +
                                                    if (res.unmatchedSymbols.isNotEmpty())
                                                        " Brak w bazie: ${res.unmatchedSymbols.joinToString()}"
                                                    else ""
                                                reviewIsErr = res.savedCount == 0 && res.errorMessages.isNotEmpty()
                                            }
                                            .onFailure {
                                                reviewMsg = it.message ?: "Błąd zapisu"
                                                reviewIsErr = true
                                            }
                                        isBusy = false
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
