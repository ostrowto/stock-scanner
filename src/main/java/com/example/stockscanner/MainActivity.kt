package com.example.stockscanner

import android.content.Context
import android.os.Bundle
import android.widget.Toast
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
import com.example.stockscanner.net.BatchImportResult
import com.example.stockscanner.net.HubApiClient
import com.example.stockscanner.net.HubInfo
import com.example.stockscanner.net.SavedConfirmation
import com.example.stockscanner.parser.BrokerRegistry
import com.example.stockscanner.parser.OcrTextUtils
import com.example.stockscanner.parser.ScanEvent
import com.example.stockscanner.parser.ScanEventKind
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
                var lastIdentifier by remember { mutableStateOf(prefs.getString("last_profile_identifier", "") ?: "") }
                var hubInfo by remember { mutableStateOf<HubInfo?>(null) }
                var authState by remember { mutableStateOf<AuthState?>(null) }
                var isBusy by remember { mutableStateOf(false) }
                var hubMsg by remember { mutableStateOf<String?>(null) }
                var hubIsErr by remember { mutableStateOf(false) }

                var selectedBroker by remember { mutableStateOf(prefs.getString("selected_broker", "XTB") ?: "XTB") }
                var tickersOnlyMode by remember { mutableStateOf(prefs.getBoolean("tickers_only_mode", true)) }
                var positions by remember { mutableStateOf<List<ScannedPosition>>(emptyList()) }
                var lockedConfirmations by remember { mutableStateOf<Map<String, SavedConfirmation>>(emptyMap()) }
                var previousPositionsSnapshot by remember { mutableStateOf<List<ScannedPosition>?>(null) }
                var scanEvents by remember { mutableStateOf<List<ScanEvent>>(emptyList()) }
                var lastBatchEvents by remember { mutableStateOf<List<ScanEvent>>(emptyList()) }
                var lastRawLines by remember { mutableStateOf<List<String>>(emptyList()) }
                var reviewMsg by remember { mutableStateOf<String?>(null) }
                var reviewIsErr by remember { mutableStateOf(false) }

                fun appendEvents(newEvents: List<ScanEvent>) {
                    scanEvents = (newEvents + scanEvents).take(120)
                }

                fun handleBatchResult(res: BatchImportResult, sentBatch: List<ScannedPosition>) {
                    val events = mutableListOf<ScanEvent>()
                    val newLocks = lockedConfirmations.toMutableMap()
                    res.savedItems.forEach { conf ->
                        val matchedPos = sentBatch.firstOrNull {
                            it.id !in newLocks &&
                                it.symbol.trim().equals(conf.inputSymbol.trim(), ignoreCase = true) &&
                                it.broker.trim().equals(conf.broker.trim(), ignoreCase = true)
                        } ?: sentBatch.firstOrNull {
                            it.id !in newLocks &&
                                it.symbol.trim().equals(conf.inputSymbol.trim(), ignoreCase = true)
                        }
                        if (matchedPos != null) {
                            newLocks[matchedPos.id] = conf
                        }
                    }
                    lockedConfirmations = newLocks
                    res.savedDetails.forEach { line ->
                        events += ScanEvent(kind = ScanEventKind.SAVED, title = "Zapisano i zablokowano", detail = line)
                    }
                    res.unmatchedSymbols.forEach { sym ->
                        events += ScanEvent(
                            kind = ScanEventKind.UNMATCHED,
                            title = "Brak w bazie: $sym",
                            detail = "Dodaj ten instrument w aplikacji głównej",
                        )
                    }
                    res.errorMessages.forEach { err ->
                        events += ScanEvent(kind = ScanEventKind.ERROR, title = "Błąd zapisu", detail = err)
                    }
                    appendEvents(events)
                    val msg = buildString {
                        if (res.savedCount > 0) append("Wysłano do bazy: ${res.savedCount}")
                        else append("Nic nie zapisano")
                        if (res.unmatchedSymbols.isNotEmpty()) append(" · brak w bazie: ${res.unmatchedSymbols.joinToString()}")
                        if (res.errorMessages.isNotEmpty()) append(" · błędy: ${res.errorMessages.joinToString()}")
                    }
                    reviewMsg = msg
                    reviewIsErr = res.savedCount == 0 && (res.errorMessages.isNotEmpty() || res.unmatchedSymbols.isNotEmpty())
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }

                fun deletePositionById(id: String) {
                    val removed = positions.firstOrNull { it.id == id }
                    positions = positions.filterNot { it.id == id }
                    lockedConfirmations = lockedConfirmations - id
                    lastBatchEvents = lastBatchEvents.filterNot { it.positionId == id }
                    if (removed != null) {
                        appendEvents(
                            listOf(
                                ScanEvent(
                                    kind = ScanEventKind.WARNING,
                                    title = "Usunięto ${removed.symbol}",
                                    detail = "Broker: ${removed.broker}",
                                )
                            )
                        )
                    }
                }

                fun undoLastBatch() {
                    val prev = previousPositionsSnapshot ?: return
                    val diff = (positions.size - prev.size)
                    positions = prev
                    val validIds = prev.map { it.id }.toSet()
                    lockedConfirmations = lockedConfirmations.filterKeys { it in validIds }
                    previousPositionsSnapshot = null
                    lastBatchEvents = listOf(
                        ScanEvent(
                            kind = ScanEventKind.WARNING,
                            title = "Cofnięto ostatni skan",
                            detail = if (diff > 0) "Usunięto $diff pozycji" else "Przywrócono poprzedni stan listy",
                        )
                    )
                    appendEvents(lastBatchEvents)
                }

                fun clearAllScanned() {
                    previousPositionsSnapshot = null
                    positions = emptyList()
                    lockedConfirmations = emptyMap()
                    scanEvents = emptyList()
                    lastBatchEvents = emptyList()
                    reviewMsg = null
                }

                fun sendPositionsNow(openReviewAfter: Boolean) {
                    if (authState?.authenticated != true) {
                        hubMsg = "Zaloguj się PIN-em, aby wysłać pozycje do bazy."
                        hubIsErr = true
                        Toast.makeText(this@MainActivity, "Zaloguj się PIN-em, aby wysłać pozycje.", Toast.LENGTH_LONG).show()
                        tab = 0
                        return
                    }
                    if (authState?.activeProfile?.eduAck == false) {
                        Toast.makeText(this@MainActivity, "Zaakceptuj zastrzeżenie edukacyjne i wyślij.", Toast.LENGTH_LONG).show()
                        tab = 2
                        return
                    }
                    val toSend = positions.filterNot { it.id in lockedConfirmations }
                    if (toSend.isEmpty()) {
                        Toast.makeText(this@MainActivity, "Wszystkie pozycje są już zapisane i zablokowane.", Toast.LENGTH_SHORT).show()
                        return
                    }
                    if (openReviewAfter) tab = 2
                    scope.launch {
                        isBusy = true
                        apiClient.savePositionsBatch(toSend, selectedBroker)
                            .onSuccess { res -> handleBatchResult(res, toSend) }
                            .onFailure {
                                val errTxt = "Błąd wysyłania: ${it.message ?: "brak połączenia"}"
                                reviewMsg = errTxt
                                reviewIsErr = true
                                Toast.makeText(this@MainActivity, errTxt, Toast.LENGTH_LONG).show()
                                appendEvents(listOf(ScanEvent(kind = ScanEventKind.ERROR, title = "Błąd zapisu", detail = it.message ?: "")))
                            }
                        isBusy = false
                    }
                }

                suspend fun syncSavedPortfolioLocked() {
                    apiClient.fetchPortfolioPositions().onSuccess { serverItems ->
                        val unlockedLocal = positions.filterNot { it.id in lockedConfirmations }
                        val unlockedKeys = unlockedLocal.map { "${it.symbol.trim().uppercase()}|${it.broker.trim().uppercase()}" }.toSet()
                        val merged = mutableListOf<ScannedPosition>()
                        val newLocks = mutableMapOf<String, SavedConfirmation>()
                        serverItems.forEach { (pos, conf) ->
                            val key = "${conf.matchedSymbol.trim().uppercase()}|${conf.broker.trim().uppercase()}"
                            if (key !in unlockedKeys) {
                                merged += pos
                                newLocks[pos.id] = conf
                            }
                        }
                        positions = merged + unlockedLocal
                        lockedConfirmations = newLocks
                    }
                }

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
                                if (it.authenticated) {
                                    syncSavedPortfolioLocked()
                                }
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
                                lastIdentifier = lastIdentifier,
                                hubInfo = hubInfo,
                                authState = authState,
                                isBusy = isBusy,
                                statusMessage = hubMsg,
                                isError = hubIsErr,
                                onConnect = { refreshServer(it) },
                                onLogin = { identifier, pin ->
                                    scope.launch {
                                        isBusy = true
                                        apiClient.login(identifier, pin)
                                            .onSuccess {
                                                lastIdentifier = identifier
                                                prefs.edit().putString("last_profile_identifier", identifier).apply()
                                                apiClient.fetchAuthMe().onSuccess { st -> authState = st }
                                                syncSavedPortfolioLocked()
                                                val who = if (it.email.isNotBlank()) "${it.displayName} (${it.email})" else it.displayName
                                                hubMsg = "Zalogowano: $who"
                                                hubIsErr = false
                                                tab = 2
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
                                        positions = positions.filterNot { it.id.startsWith("server_") }
                                        lockedConfirmations = lockedConfirmations.filterKeys { !it.startsWith("server_") }
                                        hubMsg = "Wylogowano."
                                        hubIsErr = false
                                        isBusy = false
                                    }
                                },
                                onOpenScanner = { tab = 1 },
                            )

                            1 -> CameraScannerScreen(
                                selectedBroker = selectedBroker,
                                tickersOnlyMode = tickersOnlyMode,
                                scannedCount = positions.size,
                                canUndoLastBatch = previousPositionsSnapshot != null,
                                isAuthenticated = authState?.authenticated == true,
                                isBusy = isBusy,
                                lastBatchEvents = lastBatchEvents,
                                onBrokerSelected = {
                                    selectedBroker = it
                                    prefs.edit().putString("selected_broker", it).apply()
                                },
                                onToggleTickersOnly = { enabled ->
                                    tickersOnlyMode = enabled
                                    prefs.edit().putBoolean("tickers_only_mode", enabled).apply()
                                },
                                onCaptureLines = { lines, broker ->
                                    lastRawLines = lines
                                    val found = if (tickersOnlyMode) {
                                        BrokerRegistry.extractTickersOnly(broker, lines)
                                    } else {
                                        BrokerRegistry.parseWith(broker, lines)
                                    }
                                    val batchEvents = mutableListOf<ScanEvent>()

                                    if (found.isEmpty()) {
                                        val sample = lines.take(3).joinToString(" | ")
                                        batchEvents += ScanEvent(
                                            kind = ScanEventKind.WARNING,
                                            title = "0 pozycji z ${lines.size} linii ($broker)",
                                            detail = if (sample.isNotBlank()) "OCR widział: $sample" else "Brak tekstu",
                                        )
                                    } else {
                                        previousPositionsSnapshot = positions
                                        val prevByKey = positions.associateBy { it.dedupKey }
                                        val prevBySymbol = positions.associateBy { it.symbol.trim().uppercase() }
                                        found.forEach { item ->
                                            val qtyTxt = if (item.shares <= 0.0) {
                                                "do uzupełnienia"
                                            } else {
                                                val sharesTxt = OcrTextUtils.formatExactDecimal(item.shares)
                                                val priceTxt = if (item.avgCost > 0.0) " @ ${OcrTextUtils.formatExactDecimal(item.avgCost)} ${item.currency}" else ""
                                                "$sharesTxt szt.$priceTxt"
                                            }
                                            val prevKey = prevByKey[item.dedupKey]
                                            val prevSym = prevBySymbol[item.symbol.trim().uppercase()]
                                            when {
                                                prevKey == null && prevSym == null -> {
                                                    batchEvents += ScanEvent(
                                                        kind = ScanEventKind.ADDED,
                                                        title = "+ ${item.symbol}",
                                                        detail = "$qtyTxt [$broker]",
                                                        positionId = item.id,
                                                    )
                                                }
                                                prevKey == null && prevSym != null -> {
                                                    batchEvents += ScanEvent(
                                                        kind = ScanEventKind.WARNING,
                                                        title = "⚠ Duplikat ${item.symbol}",
                                                        detail = "Już na liście pod ${prevSym.broker} (dodano też [$broker])",
                                                        positionId = item.id,
                                                    )
                                                }
                                                prevKey != null && item.shares > 0.0 && prevKey.shares <= 0.0 -> {
                                                    batchEvents += ScanEvent(
                                                        kind = ScanEventKind.UPDATED,
                                                        title = "~ ${item.symbol}",
                                                        detail = "Uzupełniono dane: $qtyTxt",
                                                    )
                                                }
                                                prevKey != null && item.avgCost > 0.0 && prevKey.avgCost <= 0.0 -> {
                                                    batchEvents += ScanEvent(
                                                        kind = ScanEventKind.UPDATED,
                                                        title = "~ ${item.symbol}",
                                                        detail = "Uzupełniono cenę ${OcrTextUtils.formatExactDecimal(item.avgCost)} ${item.currency}",
                                                    )
                                                }
                                                else -> {
                                                    batchEvents += ScanEvent(
                                                        kind = ScanEventKind.DUPLICATE,
                                                        title = "= ${item.symbol}",
                                                        detail = "Pominięto duplikat ($broker)",
                                                    )
                                                }
                                            }
                                        }
                                        positions = BrokerRegistry.mergeDeduplicated(positions, found)
                                    }

                                    lastBatchEvents = batchEvents
                                    appendEvents(batchEvents)
                                },
                                onDeletePosition = { id -> deletePositionById(id) },
                                onUndoLastBatch = { undoLastBatch() },
                                onClearAll = { clearAllScanned() },
                                onQuickSend = { sendPositionsNow(openReviewAfter = true) },
                                onOpenReview = { tab = 2 },
                            )

                            2 -> ReviewAndSaveScreen(
                                positions = positions,
                                lockedConfirmations = lockedConfirmations,
                                scanEvents = scanEvents,
                                lastRawLines = lastRawLines,
                                selectedBroker = selectedBroker,
                                isAuthenticated = authState?.authenticated == true,
                                needsEduAck = authState?.authenticated == true && authState?.activeProfile?.eduAck == false,
                                isBusy = isBusy,
                                resultBanner = reviewMsg,
                                isError = reviewIsErr,
                                onUpdate = { updated ->
                                    if (updated.id !in lockedConfirmations) {
                                        positions = positions.map { if (it.id == updated.id) updated else it }
                                    }
                                },
                                onUnlockPosition = { id ->
                                    val conf = lockedConfirmations[id]
                                    lockedConfirmations = lockedConfirmations - id
                                    if (conf != null) {
                                        appendEvents(
                                            listOf(
                                                ScanEvent(
                                                    kind = ScanEventKind.WARNING,
                                                    title = "Odblokowano edycję ${conf.matchedSymbol}",
                                                    detail = "Wymaga ponownego wysłania, aby nadpisać bazę",
                                                )
                                            )
                                        )
                                    }
                                },
                                onDelete = { id -> deletePositionById(id) },
                                onAddManual = {
                                    positions = positions + ScannedPosition(
                                        symbol = "AAPL",
                                        shares = if (tickersOnlyMode) 0.0 else 1.0,
                                        avgCost = 0.0,
                                        currency = "USD",
                                        broker = selectedBroker,
                                        rawSnippet = "Dodano ręcznie",
                                        notes = if (tickersOnlyMode) "Skan (do uzupełnienia)" else "Dodano ręcznie",
                                    )
                                },
                                onConvertAllToTickersOnly = {
                                    previousPositionsSnapshot = positions
                                    positions = positions.map {
                                        if (it.id in lockedConfirmations) it
                                        else it.copy(
                                            shares = 0.0,
                                            avgCost = 0.0,
                                            marketValue = 0.0,
                                            netProfit = null,
                                            notes = "Skan (do uzupełnienia)",
                                        )
                                    }
                                    appendEvents(
                                        listOf(
                                            ScanEvent(
                                                kind = ScanEventKind.UPDATED,
                                                title = "Wyzerowano liczby (niezablokowane)",
                                                detail = "Gotowe do wysłania samych nazw spółek",
                                            )
                                        )
                                    )
                                },
                                onDeduplicateSymbols = {
                                    val before = positions.size
                                    val bestBySym = LinkedHashMap<String, ScannedPosition>()
                                    positions.forEach { p ->
                                        val key = p.symbol.trim().uppercase()
                                        val prev = bestBySym[key]
                                        val pLocked = p.id in lockedConfirmations
                                        val prevLocked = prev != null && prev.id in lockedConfirmations
                                        if (prev == null || (pLocked && !prevLocked) || (!prevLocked && ((p.avgCost > 0.0 && prev.avgCost <= 0.0) || p.confidence > prev.confidence))) {
                                            bestBySym[key] = p
                                        }
                                    }
                                    positions = bestBySym.values.toList()
                                    val validIds = positions.map { it.id }.toSet()
                                    lockedConfirmations = lockedConfirmations.filterKeys { it in validIds }
                                    val removed = before - positions.size
                                    if (removed > 0) {
                                        appendEvents(
                                            listOf(
                                                ScanEvent(
                                                    kind = ScanEventKind.UPDATED,
                                                    title = "Usunięto duplikaty: $removed",
                                                    detail = "Pozostawiono ${positions.size} unikalnych tickerów",
                                                )
                                            )
                                        )
                                    }
                                },
                                canUndoLastBatch = previousPositionsSnapshot != null,
                                onUndoLastBatch = { undoLastBatch() },
                                onClearAll = { clearAllScanned() },
                                onGoToHub = { tab = 0 },
                                onAcceptEduAndSave = {
                                    val toSend = positions.filterNot { it.id in lockedConfirmations }
                                    if (toSend.isEmpty()) return@ReviewAndSaveScreen
                                    scope.launch {
                                        isBusy = true
                                        apiClient.ackEdu().onSuccess {
                                            apiClient.fetchAuthMe().onSuccess { st -> authState = st }
                                            apiClient.savePositionsBatch(toSend, selectedBroker)
                                                .onSuccess { res -> handleBatchResult(res, toSend) }
                                                .onFailure {
                                                    reviewMsg = it.message
                                                    reviewIsErr = true
                                                    appendEvents(listOf(ScanEvent(kind = ScanEventKind.ERROR, title = "Błąd zapisu", detail = it.message ?: "")))
                                                }
                                        }.onFailure {
                                            reviewMsg = it.message
                                            reviewIsErr = true
                                            appendEvents(listOf(ScanEvent(kind = ScanEventKind.ERROR, title = "Błąd akceptacji", detail = it.message ?: "")))
                                        }
                                        isBusy = false
                                    }
                                },
                                onSaveBatch = { sendPositionsNow(openReviewAfter = false) },
                            )
                        }
                    }
                }
            }
        }
    }
}
