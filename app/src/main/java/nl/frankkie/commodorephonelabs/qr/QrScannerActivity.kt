package nl.frankkie.commodorephonelabs.qr

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import nl.frankkie.commodorephonelabs.BrowserActivity
import nl.frankkie.commodorephonelabs.R
import nl.frankkie.commodorephonelabs.ui.theme.CommodorePhoneLabsTheme
import java.util.concurrent.Executors

class QrScannerActivity : ComponentActivity() {

    private lateinit var historyStorage: QrHistoryStorage

    private var hasCameraPermission by mutableStateOf(false)
    private var permissionRequested by mutableStateOf(false)
    private var scanHistory by mutableStateOf<List<QrHistoryEntry>>(emptyList())

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        permissionRequested = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        historyStorage = QrHistoryStorage(this)
        scanHistory = historyStorage.loadHistory()

        hasCameraPermission = checkCameraPermission()
        if (!hasCameraPermission) {
            permissionRequested = true
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        setContent {
            CommodorePhoneLabsTheme {
                QrScannerScreen(
                    hasCameraPermission = hasCameraPermission,
                    permissionRequested = permissionRequested,
                    scanHistory = scanHistory,
                    onNavigateBack = { finish() },
                    onRequestPermission = {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onOpenAppSettings = { openAppSettings() },
                    onRecordScan = { rawText ->
                        val timestamp = System.currentTimeMillis()
                        val updated = historyStorage.addScan(rawText, timestamp)
                        scanHistory = updated
                        updated.first()
                    },
                    onDeleteHistoryEntry = { entryId ->
                        scanHistory = historyStorage.removeEntry(entryId)
                    },
                    onClearHistory = {
                        scanHistory = historyStorage.clearHistory()
                    },
                    onOpenUrlExternal = { url -> openUrlExternally(url) },
                    onOpenUrlInLabsBrowser = { url -> openUrlInLabsBrowser(url) },
                    onCopyText = { text -> copyToClipboard(text) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasCameraPermission = checkCameraPermission()
    }

    private fun checkCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        )
        startActivity(intent)
    }

    private fun openUrlExternally(url: String) {
        val uri = try {
            Uri.parse(url)
        } catch (_: Exception) {
            Toast.makeText(this, getString(R.string.qr_invalid_url), Toast.LENGTH_SHORT).show()
            return
        }

        val viewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }

        try {
            startActivity(viewIntent)
        } catch (_: ActivityNotFoundException) {
            // Fallback to built-in Labs Browser if no external browser is available.
            openUrlInLabsBrowser(url)
        } catch (_: Exception) {
            openUrlInLabsBrowser(url)
        }
    }

    private fun openUrlInLabsBrowser(url: String) {
        startActivity(BrowserActivity.createIntent(this, url))
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(getString(R.string.qr_clipboard_label), text))
        Toast.makeText(this, getString(R.string.qr_copied_to_clipboard), Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QrScannerScreen(
    hasCameraPermission: Boolean,
    permissionRequested: Boolean,
    scanHistory: List<QrHistoryEntry>,
    onNavigateBack: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRecordScan: (String) -> QrHistoryEntry,
    onDeleteHistoryEntry: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenUrlExternal: (String) -> Unit,
    onOpenUrlInLabsBrowser: (String) -> Unit,
    onCopyText: (String) -> Unit
) {
    val view = LocalView.current

    var scannedEntry by remember { mutableStateOf<QrHistoryEntry?>(null) }
    var showHistory by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var cameraRetryTrigger by remember { mutableIntStateOf(0) }

    val isScanningPaused = scannedEntry != null || showHistory

    BackHandler(enabled = showHistory) {
        showHistory = false
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text(stringResource(R.string.qr_clear_history_title)) },
            text = {
                Text(
                    pluralStringResource(
                        R.plurals.qr_clear_history_message,
                        scanHistory.size,
                        scanHistory.size
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearHistory()
                    }
                ) {
                    Text(stringResource(R.string.action_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (showHistory) {
                            stringResource(R.string.qr_history_count, scanHistory.size)
                        } else {
                            stringResource(R.string.qr_scanner_title)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (showHistory) {
                                showHistory = false
                            } else {
                                onNavigateBack()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = QrIcons.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (showHistory) {
                        if (scanHistory.isNotEmpty()) {
                            TextButton(onClick = { showClearConfirmDialog = true }) {
                                Text(stringResource(R.string.qr_clear_all))
                            }
                        }
                    } else {
                        if (hasCameraPermission && hasFlashUnit) {
                            IconButton(onClick = { torchEnabled = !torchEnabled }) {
                                Icon(
                                    imageVector = if (torchEnabled) QrIcons.FlashOn else QrIcons.FlashOff,
                                    contentDescription = stringResource(
                                        if (torchEnabled) R.string.qr_torch_off else R.string.qr_torch_on
                                    )
                                )
                            }
                        }
                        TextButton(
                            onClick = {
                                torchEnabled = false
                                showHistory = true
                            }
                        ) {
                            Text(
                                text = if (scanHistory.isEmpty()) {
                                    stringResource(R.string.qr_history)
                                } else {
                                    stringResource(R.string.qr_history_count, scanHistory.size)
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (showHistory) {
                QrHistoryView(
                    entries = scanHistory,
                    onOpenUrlExternal = onOpenUrlExternal,
                    onOpenUrlInLabsBrowser = onOpenUrlInLabsBrowser,
                    onCopyText = onCopyText,
                    onDeleteEntry = onDeleteHistoryEntry
                )
            } else if (!hasCameraPermission) {
                PermissionRequiredContent(
                    permissionRequested = permissionRequested,
                    onRequestPermission = onRequestPermission,
                    onOpenAppSettings = onOpenAppSettings
                )
            } else {
                CameraPreviewWithAnalyzer(
                    isPaused = isScanningPaused,
                    torchEnabled = torchEnabled,
                    retryTrigger = cameraRetryTrigger,
                    onFlashAvailabilityChanged = { available ->
                        hasFlashUnit = available
                        if (!available) torchEnabled = false
                    },
                    onCameraError = { error ->
                        cameraError = error
                    },
                    onQrCodeDetected = { rawText ->
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        scannedEntry = onRecordScan(rawText)
                    },
                    modifier = Modifier.fillMaxSize()
                )

                if (cameraError != null) {
                    CameraErrorOverlay(
                        message = cameraError!!,
                        onRetry = {
                            cameraError = null
                            cameraRetryTrigger++
                        }
                    )
                } else if (scannedEntry == null) {
                    ScannerViewfinderOverlay(modifier = Modifier.fillMaxSize())
                }

                val entry = scannedEntry
                if (entry != null) {
                    QrResultOverlay(
                        entry = entry,
                        onOpenUrlExternal = onOpenUrlExternal,
                        onOpenUrlInLabsBrowser = onOpenUrlInLabsBrowser,
                        onCopyText = { onCopyText(entry.content) },
                        onScanAgain = { scannedEntry = null },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(16.dp)
                    )
                }
            }
        }
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun CameraPreviewWithAnalyzer(
    isPaused: Boolean,
    torchEnabled: Boolean,
    retryTrigger: Int,
    onFlashAvailabilityChanged: (Boolean) -> Unit,
    onCameraError: (String?) -> Unit,
    onQrCodeDetected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val noCameraFoundMessage = stringResource(R.string.qr_no_camera_found)
    val cameraStartFailedMessage = stringResource(R.string.qr_camera_start_failed)

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember {
        QrImageAnalyzer { text ->
            ContextCompat.getMainExecutor(context).execute {
                onQrCodeDetected(text)
            }
        }
    }

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

    LaunchedEffect(isPaused) {
        analyzer.setPaused(isPaused)
    }

    LaunchedEffect(boundCamera, torchEnabled) {
        val camera = boundCamera ?: return@LaunchedEffect
        if (camera.cameraInfo.hasFlashUnit()) {
            camera.cameraControl.enableTorch(torchEnabled)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
        }
    }

    DisposableEffect(lifecycleOwner, previewViewRef, retryTrigger) {
        val previewView = previewViewRef
        if (previewView == null) {
            return@DisposableEffect onDispose {}
        }

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        var activeProvider: ProcessCameraProvider? = null
        var disposed = false

        cameraProviderFuture.addListener({
            if (disposed) return@addListener
            try {
                val cameraProvider = cameraProviderFuture.get()
                activeProvider = cameraProvider

                val preview = Preview.Builder().build().apply {
                    surfaceProvider = previewView.surfaceProvider
                }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 720),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val imageAnalysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .apply {
                        setAnalyzer(analysisExecutor, analyzer)
                    }

                val selector = when {
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) ->
                        CameraSelector.DEFAULT_BACK_CAMERA

                    cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) ->
                        CameraSelector.DEFAULT_FRONT_CAMERA

                    else -> throw IllegalStateException(noCameraFoundMessage)
                }

                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    imageAnalysis
                )

                boundCamera = camera
                onFlashAvailabilityChanged(camera.cameraInfo.hasFlashUnit())
                onCameraError(null)
            } catch (e: Exception) {
                boundCamera = null
                onFlashAvailabilityChanged(false)
                onCameraError(e.localizedMessage ?: cameraStartFailedMessage)
            }
        }, mainExecutor)

        onDispose {
            disposed = true
            boundCamera?.let { cam ->
                if (cam.cameraInfo.hasFlashUnit()) {
                    cam.cameraControl.enableTorch(false)
                }
            }
            boundCamera = null
            activeProvider?.unbindAll()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PreviewView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = PreviewView.ScaleType.FILL_CENTER
                setOnTouchListener { v, event ->
                    if (event.action == MotionEvent.ACTION_UP) {
                        val camera = boundCamera
                        if (camera != null) {
                            val point = meteringPointFactory.createPoint(event.x, event.y)
                            val action = FocusMeteringAction.Builder(point).build()
                            camera.cameraControl.startFocusAndMetering(action)
                        }
                        v.performClick()
                        true
                    } else {
                        true
                    }
                }
            }.also { created ->
                previewViewRef = created
            }
        }
    )
}

@Composable
private fun ScannerViewfinderOverlay(
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val frameSize = (size.minDimension * 0.68f).coerceIn(180.dp.toPx(), 320.dp.toPx())
            val left = (size.width - frameSize) / 2f
            val top = (size.height - frameSize) / 2f - 24.dp.toPx()
            val frameRect = Rect(left, top, left + frameSize, top + frameSize)
            val cornerRadius = 20.dp.toPx()

            val cutoutPath = Path().apply {
                addRoundRect(
                    RoundRect(
                        rect = frameRect,
                        cornerRadius = CornerRadius(cornerRadius, cornerRadius)
                    )
                )
            }

            clipPath(cutoutPath, clipOp = ClipOp.Difference) {
                drawRect(Color.Black.copy(alpha = 0.52f))
            }

            drawRoundRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(frameRect.left, frameRect.top),
                size = frameRect.size,
                cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        Surface(
            color = Color.Black.copy(alpha = 0.65f),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp, start = 24.dp, end = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.qr_viewfinder_hint),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun QrResultOverlay(
    entry: QrHistoryEntry,
    onOpenUrlExternal: (String) -> Unit,
    onOpenUrlInLabsBrowser: (String) -> Unit,
    onCopyText: () -> Unit,
    onScanAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val content = remember(entry.content) { entry.parsedContent }
    val timestampText = remember(entry.scannedAtMillis) {
        QrHistoryFormatter.formatTimestamp(entry.scannedAtMillis)
    }

    ElevatedCard(
        modifier = modifier.widthIn(max = 520.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.qr_scanned_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = timestampText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (content.hasUrl) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = if (content.urls.size == 1) {
                                stringResource(R.string.qr_url_found)
                            } else {
                                stringResource(R.string.qr_urls_count, content.urls.size)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            QrContentBox(
                rawText = content.rawText,
                hasUrl = content.hasUrl
            )

            if (content.hasUrl) {
                QrUrlActionsList(
                    rawText = content.rawText,
                    urls = content.urls,
                    onOpenUrlExternal = onOpenUrlExternal,
                    onOpenUrlInLabsBrowser = onOpenUrlInLabsBrowser
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCopyText,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_copy), maxLines = 1)
                }
                if (content.hasUrl) {
                    OutlinedButton(
                        onClick = onScanAgain,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.qr_scan_again), maxLines = 1)
                    }
                } else {
                    Button(
                        onClick = onScanAgain,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.qr_scan_again), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun QrHistoryView(
    entries: List<QrHistoryEntry>,
    onOpenUrlExternal: (String) -> Unit,
    onOpenUrlInLabsBrowser: (String) -> Unit,
    onCopyText: (String) -> Unit,
    onDeleteEntry: (String) -> Unit
) {
    if (entries.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = QrIcons.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = stringResource(R.string.qr_history_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = stringResource(R.string.qr_history_empty_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        items(items = entries, key = { it.id }) { entry ->
            QrHistoryCard(
                entry = entry,
                onOpenUrlExternal = onOpenUrlExternal,
                onOpenUrlInLabsBrowser = onOpenUrlInLabsBrowser,
                onCopyText = { onCopyText(entry.content) },
                onDelete = { onDeleteEntry(entry.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
            )
        }
    }
}

@Composable
private fun QrHistoryCard(
    entry: QrHistoryEntry,
    onOpenUrlExternal: (String) -> Unit,
    onOpenUrlInLabsBrowser: (String) -> Unit,
    onCopyText: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val parsed = remember(entry.content) { entry.parsedContent }
    val timestampText = remember(entry.scannedAtMillis) {
        QrHistoryFormatter.formatTimestamp(entry.scannedAtMillis)
    }

    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = timestampText,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (parsed.hasUrl) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "URL",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = QrIcons.Delete,
                        contentDescription = stringResource(R.string.qr_delete_from_history),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            QrContentBox(
                rawText = parsed.rawText,
                hasUrl = parsed.hasUrl
            )

            if (parsed.hasUrl) {
                QrUrlActionsList(
                    rawText = parsed.rawText,
                    urls = parsed.urls,
                    onOpenUrlExternal = onOpenUrlExternal,
                    onOpenUrlInLabsBrowser = onOpenUrlInLabsBrowser
                )
            }

            OutlinedButton(
                onClick = onCopyText,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.qr_copy_content), maxLines = 1)
            }
        }
    }
}

@Composable
private fun QrContentBox(
    rawText: String,
    hasUrl: Boolean
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SelectionContainer {
            Text(
                text = rawText,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = if (hasUrl) FontFamily.Monospace else FontFamily.Default,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp)
            )
        }
    }
}

@Composable
private fun QrUrlActionsList(
    rawText: String,
    urls: List<String>,
    onOpenUrlExternal: (String) -> Unit,
    onOpenUrlInLabsBrowser: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        urls.forEachIndexed { index, url ->
            if (urls.size > 1 || url != rawText.trim()) {
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onOpenUrlExternal(url) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (urls.size > 1) {
                            stringResource(R.string.qr_open_url_numbered, index + 1)
                        } else {
                            stringResource(R.string.qr_open_url)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = { onOpenUrlInLabsBrowser(url) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.qr_labs_browser),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (index < urls.lastIndex) {
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun PermissionRequiredContent(
    permissionRequested: Boolean,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        ElevatedCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.qr_camera_permission_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.qr_camera_permission_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.action_grant_permission))
                }
                if (permissionRequested) {
                    OutlinedButton(
                        onClick = onOpenAppSettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.qr_open_app_settings))
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraErrorOverlay(
    message: String,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        ElevatedCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp),
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
            )
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.qr_camera_unavailable_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Button(
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.action_retry))
                }
            }
        }
    }
}
