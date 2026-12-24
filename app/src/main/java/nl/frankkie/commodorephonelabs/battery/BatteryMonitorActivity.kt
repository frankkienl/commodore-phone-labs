package nl.frankkie.commodorephonelabs.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nl.frankkie.commodorephonelabs.R
import nl.frankkie.commodorephonelabs.ui.theme.CommodorePhoneLabsTheme

class BatteryMonitorActivity : ComponentActivity() {

    private lateinit var controller: BatteryMonitorController
    private var receiverRegistered = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                controller.refreshLiveSnapshot(intent)
            }
        }
    }

    private val createCsvDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument(BatteryExportFormat.CSV.mimeType)
    ) { uri ->
        if (uri != null) {
            controller.exportToUri(uri, BatteryExportFormat.CSV)
        }
    }

    private val createJsonDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument(BatteryExportFormat.JSON.mimeType)
    ) { uri ->
        if (uri != null) {
            controller.exportToUri(uri, BatteryExportFormat.JSON)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        controller = BatteryMonitorController(
            context = this,
            scope = lifecycleScope
        )

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                controller.refreshAll()
                while (true) {
                    delay(LIVE_REFRESH_INTERVAL_MS)
                    controller.refreshLiveSnapshot()
                }
            }
        }

        setContent {
            CommodorePhoneLabsTheme {
                BatteryMonitorScreen(
                    state = controller.uiState,
                    onToggleMonitoring = { enabled -> controller.setMonitoringEnabled(enabled) },
                    onSelectInterval = { interval -> controller.setInterval(interval) },
                    onCaptureNow = { controller.captureManualSample() },
                    onExportCsv = {
                        createCsvDocumentLauncher.launch(
                            BatteryDisplayFormatter.formatExportFilename(
                                extension = BatteryExportFormat.CSV.extension,
                                prefix = getString(R.string.battery_export_filename_prefix)
                            )
                        )
                    },
                    onExportJson = {
                        createJsonDocumentLauncher.launch(
                            BatteryDisplayFormatter.formatExportFilename(
                                extension = BatteryExportFormat.JSON.extension,
                                prefix = getString(R.string.battery_export_filename_prefix)
                            )
                        )
                    },
                    onShareCsv = {
                        controller.prepareShareExport(BatteryExportFormat.CSV) { intent ->
                            startActivity(intent)
                        }
                    },
                    onClearAll = { controller.clearAllSamples() },
                    onDismissBanner = { controller.dismissBanner() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                batteryReceiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
    }

    override fun onStop() {
        super.onStop()
        if (receiverRegistered) {
            unregisterReceiver(batteryReceiver)
            receiverRegistered = false
        }
    }

    companion object {
        private const val LIVE_REFRESH_INTERVAL_MS = 5_000L
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BatteryMonitorScreen(
    state: BatteryMonitorUiState,
    onToggleMonitoring: (Boolean) -> Unit,
    onSelectInterval: (MonitorInterval) -> Unit,
    onCaptureNow: () -> Unit,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit,
    onShareCsv: () -> Unit,
    onClearAll: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var showClearConfirmDialog by rememberSaveable { mutableStateOf(false) }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text(stringResource(R.string.battery_clear_all_title)) },
            text = {
                Text(
                    pluralStringResource(
                        R.plurals.battery_clear_all_message,
                        state.summary.totalSamples,
                        state.summary.totalSamples
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearAll()
                    }
                ) {
                    Text(
                        stringResource(R.string.action_clear),
                        color = MaterialTheme.colorScheme.error
                    )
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
                        text = stringResource(R.string.battery_monitor_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    if (state.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        TextButton(onClick = onCaptureNow) {
                            Text(stringResource(R.string.battery_measure_now))
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val cardModifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)

            val bannerError = state.errorMessage
            val bannerStatus = state.statusMessage
            if (bannerError != null || bannerStatus != null) {
                FeedbackBannerCard(
                    message = bannerError ?: bannerStatus.orEmpty(),
                    isError = bannerError != null,
                    onDismiss = onDismissBanner,
                    modifier = cardModifier
                )
            }

            MonitoringControlCard(
                isEnabled = state.isMonitoringEnabled,
                isJobScheduled = state.isJobScheduled,
                interval = state.interval,
                isBusy = state.isBusy,
                onToggleMonitoring = onToggleMonitoring,
                onSelectInterval = onSelectInterval,
                modifier = cardModifier
            )

            LiveBatteryStatusCard(
                snapshot = state.liveSnapshot,
                modifier = cardModifier
            )

            ExportAndStatsCard(
                summary = state.summary,
                isBusy = state.isBusy,
                onExportCsv = onExportCsv,
                onExportJson = onExportJson,
                onShareCsv = onShareCsv,
                onRequestClear = { showClearConfirmDialog = true },
                modifier = cardModifier
            )

            RecentSamplesCard(
                recentSamples = state.recentSamples,
                modifier = cardModifier
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun FeedbackBannerCard(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    ElevatedCard(
        modifier = modifier,
        colors = CardDefaults.elevatedCardColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    painter = painterResource(R.drawable.close_small),
                    contentDescription = stringResource(R.string.action_close)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonitoringControlCard(
    isEnabled: Boolean,
    isJobScheduled: Boolean,
    interval: MonitorInterval,
    isBusy: Boolean,
    onToggleMonitoring: (Boolean) -> Unit,
    onSelectInterval: (MonitorInterval) -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.battery_background_monitoring_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    val intervalLabel = stringResource(
                        R.string.battery_interval_minutes,
                        interval.minutes
                    )
                    Text(
                        text = when {
                            isEnabled && isJobScheduled ->
                                stringResource(
                                    R.string.battery_background_status_active,
                                    intervalLabel
                                )

                            isEnabled ->
                                stringResource(R.string.battery_background_status_scheduling)

                            else ->
                                stringResource(R.string.battery_background_status_disabled)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = isEnabled,
                    enabled = !isBusy,
                    onCheckedChange = onToggleMonitoring
                )
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.battery_interval_title),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (option in MonitorInterval.entries) {
                        val selected = option == interval
                        val optionLabel = stringResource(
                            R.string.battery_interval_minutes,
                            option.minutes
                        )
                        if (selected) {
                            Button(
                                onClick = { onSelectInterval(option) },
                                enabled = !isBusy
                            ) {
                                Text(optionLabel)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onSelectInterval(option) },
                                enabled = !isBusy
                            ) {
                                Text(optionLabel)
                            }
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.battery_power_efficient_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LiveBatteryStatusCard(
    snapshot: BatterySample?,
    modifier: Modifier = Modifier
) {
    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.battery_live_status_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (snapshot != null) {
                            formatChargingLabel(snapshot)
                        } else {
                            stringResource(R.string.battery_loading)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (snapshot?.isCharging == true) {
                            Color(0xFF2E7D32)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                Text(
                    text = if (snapshot != null) "${snapshot.levelPct}%" else "—",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            if (snapshot != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {

                    MetricTile(
                        label = stringResource(R.string.battery_metric_power),
                        value = BatteryDisplayFormatter.formatPowerW(snapshot.powerNowMilliWatts),
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = stringResource(R.string.battery_metric_voltage),
                        value = BatteryDisplayFormatter.formatVoltageV(snapshot.voltageVolts),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MetricTile(
                        label = stringResource(R.string.battery_metric_current_now),
                        value = BatteryDisplayFormatter.formatCurrentMa(snapshot.currentNowMilliAmps),
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = stringResource(R.string.battery_metric_avg_current),
                        value = BatteryDisplayFormatter.formatCurrentMa(snapshot.currentAvgMilliAmps),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MetricTile(
                        label = stringResource(R.string.battery_metric_charge),
                        value = BatteryDisplayFormatter.formatChargeMah(snapshot.chargeCounterMilliAh),
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = stringResource(R.string.battery_metric_temperature),
                        value = BatteryDisplayFormatter.formatTemperatureC(snapshot.temperatureCelsius),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ExportAndStatsCard(
    summary: BatterySummaryStats,
    isBusy: Boolean,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit,
    onShareCsv: () -> Unit,
    onRequestClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasData = summary.totalSamples > 0

    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.battery_data_and_export_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.battery_samples_count,
                        summary.totalSamples,
                        summary.totalSamples
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (hasData) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MetricTile(
                        label = stringResource(R.string.battery_metric_avg_drain_current),
                        value = BatteryDisplayFormatter.formatUnsignedCurrentMa(summary.avgDischargeCurrentMa),
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = stringResource(R.string.battery_metric_avg_power),
                        value = BatteryDisplayFormatter.formatPowerW(summary.avgDischargePowerMw),
                        modifier = Modifier.weight(1f)
                    )
                    val drainNumber =
                        BatteryDisplayFormatter.formatDrainNumber(summary.avgDrainPctPerHour)
                    MetricTile(
                        label = stringResource(R.string.battery_metric_drain_rate),
                        value = if (drainNumber != null) {
                            stringResource(R.string.battery_drain_per_hour_format, drainNumber)
                        } else {
                            "—"
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val firstTs = summary.firstTimestampMillis?.let {
                        BatteryDisplayFormatter.formatDateTime(it)
                    } ?: "—"
                    val lastTs = summary.lastTimestampMillis?.let {
                        BatteryDisplayFormatter.formatDateTime(it)
                    } ?: "—"
                    Text(
                        text = stringResource(
                            R.string.battery_range_summary,
                            summary.minLevelPct ?: 0,
                            summary.maxLevelPct ?: 0,
                            summary.chargingSamples,
                            summary.dischargingSamples
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.battery_period_summary, firstTs, lastTs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.battery_no_samples_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onExportCsv,
                    enabled = hasData && !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.battery_save_csv), maxLines = 1)
                }
                OutlinedButton(
                    onClick = onExportJson,
                    enabled = hasData && !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.battery_save_json), maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onShareCsv,
                    enabled = hasData && !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.battery_share_csv), maxLines = 1)
                }
                TextButton(
                    onClick = onRequestClear,
                    enabled = hasData && !isBusy,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.battery_clear_data), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun RecentSamplesCard(
    recentSamples: List<BatterySample>,
    modifier: Modifier = Modifier
) {
    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.battery_recent_readings_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            if (recentSamples.isEmpty()) {
                Text(
                    text = stringResource(R.string.battery_recent_readings_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }

            if (recentSamples.size >= 2) {
                BatteryLevelSparkline(
                    samplesChronological = recentSamples.asReversed(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                )
            }

            val visibleRows = recentSamples.take(20)
            visibleRows.forEachIndexed { index, sample ->
                SampleRow(sample = sample)
                if (index < visibleRows.lastIndex) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )
                }
            }
        }
    }
}

@Composable
private fun BatteryLevelSparkline(
    samplesChronological: List<BatterySample>,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val chargingColor = Color(0xFF2E7D32)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f))
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            if (width <= 0f || height <= 0f || samplesChronological.size < 2) return@Canvas

            // Reference horizontal grid lines at 0%, 50%, 100%
            for (pct in listOf(0f, 0.5f, 1f)) {
                val y = height * (1f - pct)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(width, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            val minTs = samplesChronological.first().timestampMillis
            val maxTs = samplesChronological.last().timestampMillis
            val timeSpan = (maxTs - minTs).coerceAtLeast(1L)

            val points = samplesChronological.mapIndexed { idx, sample ->
                val xFraction = if (maxTs > minTs) {
                    (sample.timestampMillis - minTs).toFloat() / timeSpan.toFloat()
                } else {
                    idx.toFloat() / (samplesChronological.size - 1).toFloat()
                }
                val yFraction = 1f - (sample.levelPct.coerceIn(0, 100) / 100f)
                Offset(xFraction * width, yFraction * height) to sample.isCharging
            }

            val path = Path().apply {
                moveTo(points.first().first.x, points.first().first.y)
                for (i in 1 until points.size) {
                    lineTo(points[i].first.x, points[i].first.y)
                }
            }

            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            for ((pt, isCharging) in points) {
                drawCircle(
                    color = if (isCharging) chargingColor else lineColor,
                    radius = 3.dp.toPx(),
                    center = pt
                )
            }
        }
    }
}

@Composable
private fun SampleRow(sample: BatterySample) {
    val dotColor = if (sample.isCharging) {
        Color(0xFF2E7D32)
    } else {
        MaterialTheme.colorScheme.primary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = BatteryDisplayFormatter.formatShortDateTime(sample.timestampMillis),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${formatChargingLabel(sample)} • ${stringResource(sample.sampleSource.labelRes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = "${sample.levelPct}%",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            val currentStr = BatteryDisplayFormatter.formatCurrentMa(sample.currentNowMilliAmps)
            val powerStr = BatteryDisplayFormatter.formatPowerW(sample.powerNowMilliWatts)
            Text(
                text = if (sample.powerNowMilliWatts != null) "$currentStr • $powerStr" else currentStr,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun formatChargingLabel(sample: BatterySample): String = when {
    sample.status == BatteryChargeStatus.FULL ->
        if (sample.pluggedSource != BatteryPluggedSource.NONE) {
            stringResource(
                R.string.battery_charging_with_source,
                stringResource(R.string.battery_status_full),
                stringResource(sample.pluggedSource.labelRes)
            )
        } else {
            stringResource(R.string.battery_status_full)
        }

    sample.isCharging ->
        if (sample.pluggedSource != BatteryPluggedSource.NONE &&
            sample.pluggedSource != BatteryPluggedSource.UNKNOWN
        ) {
            stringResource(
                R.string.battery_charging_with_source,
                stringResource(R.string.battery_status_charging),
                stringResource(sample.pluggedSource.labelRes)
            )
        } else {
            stringResource(R.string.battery_status_charging)
        }

    else -> stringResource(R.string.battery_status_discharging)
}
