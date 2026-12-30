package com.example.stockscanner.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.stockscanner.parser.BrokerRegistry
import com.example.stockscanner.parser.OcrTextUtils
import com.example.stockscanner.parser.ScanEvent
import com.example.stockscanner.parser.ScanEventKind
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors

@Composable
fun CameraScannerScreen(
    selectedBroker: String,
    tickersOnlyMode: Boolean,
    scannedCount: Int,
    canUndoLastBatch: Boolean,
    isAuthenticated: Boolean,
    isBusy: Boolean,
    lastBatchEvents: List<ScanEvent>,
    onBrokerSelected: (String) -> Unit,
    onToggleTickersOnly: (Boolean) -> Unit,
    onCaptureLines: (List<String>, String) -> Unit,
    onDeletePosition: (String) -> Unit,
    onUndoLastBatch: () -> Unit,
    onClearAll: () -> Unit,
    onQuickSend: () -> Unit,
    onOpenReview: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var torchEnabled by remember { mutableStateOf(false) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var liveLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var liveLineCount by remember { mutableIntStateOf(0) }
    var suggestedBroker by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { hasPermission = it },
    )

    val textRecognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            runCatching { InputImage.fromFilePath(context, uri) }.onSuccess { image ->
                textRecognizer.process(image).addOnSuccessListener { result ->
                    val lines = extractSpatialRows(result)
                    val brokerToUse = BrokerRegistry.autoDetect(lines)?.brokerCode ?: selectedBroker
                    onCaptureLines(lines, brokerToUse)
                }
            }
        }
    }

    val cameraController = remember(context) {
        LifecycleCameraController(context).apply {
            isPinchToZoomEnabled = true
            isTapToFocusEnabled = true
            setImageAnalysisAnalyzer(
                analysisExecutor,
                MlKitAnalyzer(
                    listOf(textRecognizer),
                    ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL,
                    mainExecutor,
                ) { result ->
                    val text = result?.getValue(textRecognizer)
                    if (text != null) {
                        val lines = extractSpatialRows(text)
                        liveLines = lines
                        liveLineCount = lines.size
                        suggestedBroker = BrokerRegistry.autoDetect(lines)?.brokerCode
                    }
                },
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraController.clearImageAnalysisAnalyzer()
            cameraController.unbind()
            analysisExecutor.shutdown()
            textRecognizer.close()
        }
    }

    val toggleRotation: () -> Unit = {
        activity?.let { act ->
            act.requestedOrientation = if (isLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }

    val previewBlock: @Composable (Modifier) -> Unit = { mod ->
        Box(modifier = mod.background(Color(0xFF1A1611))) {
            if (hasPermission) {
                AndroidView(
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            // FIT_CENTER guarantees the full donor phone width/height is visible without edge cropping
                            scaleType = PreviewView.ScaleType.FIT_CENTER
                            controller = cameraController
                            cameraController.bindToLifecycle(lifecycleOwner)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                // Wide adaptive framing guide that covers the whole donor phone screen
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = if (isLandscape) 10.dp else 8.dp,
                            vertical = if (isLandscape) 8.dp else 10.dp,
                        )
                        .border(BorderStroke(1.5.dp, Color(0xCCFCF7EC)), RoundedCornerShape(14.dp)),
                )

                // Zoom buttons (1x / 2x / 3x)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .background(Color(0xAA1E1914), RoundedCornerShape(999.dp))
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(1f to "1×", 2f to "2×", 3f to "3×").forEach { (ratio, label) ->
                        val active = zoomRatio == ratio
                        TextButton(
                            onClick = {
                                zoomRatio = ratio
                                runCatching { cameraController.setZoomRatio(ratio) }
                            },
                            contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color(0xFFFFD166) else Color.White,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium,
                            )
                        }
                    }
                }

                // Live OCR badge (always BottomCenter so it never overlaps Zoom or Rotate/Torch buttons)
                Surface(
                    color = Color(0xCC1E1914),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(12.dp),
                ) {
                    Text(
                        text = if (liveLineCount > 0) "OCR: $liveLineCount linii" +
                            (suggestedBroker?.let { " · $it" } ?: "")
                        else if (isLandscape) "Tryb poziomy — obejmij cały ekran dawcy"
                        else "Obejmij cały ekran dawcy lub obróć ↻",
                        color = Color(0xFFFCF7EC),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }

                // Top-right: Rotate & Torch buttons
                Row(
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IconButton(
                        onClick = toggleRotation,
                        modifier = Modifier.background(Color(0xAA1E1914), RoundedCornerShape(999.dp)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ScreenRotation,
                            contentDescription = "Obróć ekran skanera",
                            tint = Color.White,
                        )
                    }
                    IconButton(
                        onClick = {
                            torchEnabled = !torchEnabled
                            cameraController.enableTorch(torchEnabled)
                        },
                        modifier = Modifier.background(Color(0xAA1E1914), RoundedCornerShape(999.dp)),
                    ) {
                        Icon(
                            imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                            contentDescription = "Latarka",
                            tint = Color.White,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Wymagane uprawnienie do kamery",
                        color = Color(0xFFFCF7EC),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "OCR działa 100% lokalnie na Twoim telefonie (ML Kit). Żadne zdjęcia nie są wysyłane do internetu.",
                        color = Color(0xFFD5C4A1),
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Przyznaj dostęp do kamery")
                    }
                }
            }
        }
    }

    val brokerChipsBlock: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BrokerRegistry.parsers.forEach { parser ->
                    FilterChip(
                        selected = selectedBroker == parser.brokerCode,
                        onClick = { onBrokerSelected(parser.brokerCode) },
                        label = {
                            Text(
                                text = parser.displayName +
                                    if (suggestedBroker == parser.brokerCode && selectedBroker != parser.brokerCode) " ★" else "",
                                fontSize = 12.sp,
                                fontWeight = if (selectedBroker == parser.brokerCode) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = tickersOnlyMode,
                    onClick = { onToggleTickersOnly(true) },
                    label = { Text("Tylko nazwy", fontSize = 11.5.sp, fontWeight = if (tickersOnlyMode) FontWeight.Bold else FontWeight.Normal) },
                )
                FilterChip(
                    selected = !tickersOnlyMode,
                    onClick = { onToggleTickersOnly(false) },
                    label = { Text("Pełne dane", fontSize = 11.5.sp, fontWeight = if (!tickersOnlyMode) FontWeight.Bold else FontWeight.Normal) },
                )
            }
            Text(
                text = if (tickersOnlyMode) {
                    "Tryb: tylko nazwy spółek — liczby wpiszesz łatwo w aplikacji lub na Liście."
                } else {
                    "Wskazówka: ${BrokerRegistry.byCode(selectedBroker).shortHint}"
                },
                fontSize = 10.5.sp,
                color = SmtMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    val controlsBlock: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (lastBatchEvents.isNotEmpty()) {
                val hasWarning = lastBatchEvents.any { it.kind == ScanEventKind.WARNING || it.kind == ScanEventKind.ERROR }
                val hasAdded = lastBatchEvents.any { it.kind == ScanEventKind.ADDED || it.kind == ScanEventKind.UPDATED }
                val bgColor = when {
                    hasAdded -> SmtGreenBg
                    hasWarning -> SmtAmberBg
                    else -> SmtCard
                }
                val borderColor = when {
                    hasAdded -> SmtGreen.copy(alpha = 0.5f)
                    hasWarning -> SmtAmberInk.copy(alpha = 0.45f)
                    else -> SmtLine
                }
                Surface(
                    color = bgColor,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val preview = lastBatchEvents.take(if (isLandscape) 3 else 5)
                        preview.forEach { ev ->
                            val tint = when (ev.kind) {
                                ScanEventKind.ADDED, ScanEventKind.SAVED -> SmtGreen
                                ScanEventKind.UPDATED -> SmtAccent
                                ScanEventKind.DUPLICATE, ScanEventKind.WARNING, ScanEventKind.UNMATCHED -> SmtAmberInk
                                ScanEventKind.ERROR -> SmtRed
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (ev.detail.isNotBlank()) "${ev.title} — ${ev.detail}" else ev.title,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tint,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                val pid = ev.positionId
                                if (pid != null) {
                                    IconButton(onClick = { onDeletePosition(pid) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Usuń tę pozycję",
                                            tint = SmtRed,
                                        )
                                    }
                                }
                            }
                        }
                        if (lastBatchEvents.size > preview.size) {
                            Text(
                                text = "+ ${lastBatchEvents.size - preview.size} więcej — kliknij Lista ($scannedCount).",
                                fontSize = 10.5.sp,
                                color = SmtMuted,
                            )
                        }
                    }
                }
            }

            // Primary scan controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                    modifier = Modifier.semantics(mergeDescendants = true) {},
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                    if (!isLandscape) {
                        Spacer(Modifier.padding(horizontal = 2.dp))
                        Text("Zrzut", maxLines = 1)
                    }
                }
                Button(
                    onClick = { onCaptureLines(liveLines, selectedBroker) },
                    enabled = hasPermission && liveLines.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                    modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {},
                ) {
                    Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                    Spacer(Modifier.padding(horizontal = 2.dp))
                    Text("Skanuj", fontWeight = FontWeight.Bold, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenReview,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                ) {
                    Text(if (isLandscape) "($scannedCount)" else "Lista ($scannedCount)", maxLines = 1)
                }
            }

            // Undo / Clear / Send bar
            if (scannedCount > 0 || canUndoLastBatch) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onUndoLastBatch,
                        enabled = canUndoLastBatch && !isBusy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Cofnij")
                        if (!isLandscape) {
                            Spacer(Modifier.padding(horizontal = 2.dp))
                            Text("Cofnij", maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = onClearAll,
                        enabled = scannedCount > 0 && !isBusy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Wyczyść", tint = SmtRed)
                        if (!isLandscape) {
                            Spacer(Modifier.padding(horizontal = 2.dp))
                            Text("Wyczyść", maxLines = 1, color = SmtRed)
                        }
                    }
                    Button(
                        onClick = onQuickSend,
                        enabled = scannedCount > 0 && !isBusy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                        Spacer(Modifier.padding(horizontal = 2.dp))
                        Text(
                            text = if (isAuthenticated) "Wyślij ($scannedCount)" else "Zaloguj",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    if (isLandscape) {
        Row(modifier = Modifier.fillMaxSize().background(Color(0xFF1A1611))) {
            previewBlock(Modifier.weight(1f).fillMaxHeight())
            Surface(color = SmtSoft, modifier = Modifier.width(265.dp).fillMaxHeight()) {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    brokerChipsBlock()
                    controlsBlock()
                }
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize().background(Color(0xFF1A1611))) {
            Surface(color = SmtSoft) { brokerChipsBlock() }
            previewBlock(Modifier.weight(1f).fillMaxWidth())
            Surface(color = SmtSoft) { controlsBlock() }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun extractSpatialRows(text: Text): List<String> {
    val boxes = text.textBlocks.flatMap { block ->
        block.lines.map { line ->
            val box = line.boundingBox
            OcrTextUtils.OcrLineBox(
                text = line.text,
                left = box?.left ?: 0,
                top = box?.top ?: 0,
                bottom = box?.bottom ?: 0,
                right = box?.right ?: 0,
            )
        }
    }
    return if (boxes.any { it.bottom > it.top }) {
        OcrTextUtils.groupIntoRows(boxes)
    } else {
        boxes.map { it.text }
    }
}
