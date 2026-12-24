package nl.frankkie.commodorephonelabs.battery

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.frankkie.commodorephonelabs.R
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

data class BatteryMonitorUiState(
    val isMonitoringEnabled: Boolean = false,
    val isJobScheduled: Boolean = false,
    val interval: MonitorInterval = MonitorInterval.MIN_15,
    val liveSnapshot: BatterySample? = null,
    val summary: BatterySummaryStats = BatterySummaryStats(),
    val recentSamples: List<BatterySample> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class BatteryMonitorController(
    context: Context,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val prefs = BatteryMonitorPreferences(appContext)
    private val database = BatterySampleDatabase.getInstance(appContext)

    var uiState by mutableStateOf(BatteryMonitorUiState())
        private set

    fun refreshAll() {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                var enabled = prefs.isEnabled
                val interval = prefs.interval
                var scheduled = BatteryMonitorScheduler.isPeriodicJobScheduled(appContext)
                if (enabled && !scheduled) {
                    BatteryMonitorScheduler.rescheduleIfEnabled(appContext)
                    scheduled = BatteryMonitorScheduler.isPeriodicJobScheduled(appContext)
                }

                val live = BatterySampler.captureSnapshot(
                    context = appContext,
                    source = BatterySampleSource.MANUAL
                )
                val allSamples = database.getAllSamplesChronological()
                val summary = BatteryStatsCalculator.calculate(allSamples)
                val recent = allSamples.takeLast(MAX_RECENT_DISPLAY).asReversed()

                LoadedData(
                    enabled = enabled,
                    scheduled = scheduled,
                    interval = interval,
                    live = live,
                    summary = summary,
                    recent = recent
                )
            }

            uiState = uiState.copy(
                isMonitoringEnabled = loaded.enabled,
                isJobScheduled = loaded.scheduled,
                interval = loaded.interval,
                liveSnapshot = loaded.live,
                summary = loaded.summary,
                recentSamples = loaded.recent
            )
        }
    }

    fun refreshLiveSnapshot(batteryChangedIntent: Intent? = null) {
        val snapshot = BatterySampler.captureSnapshot(
            context = appContext,
            source = BatterySampleSource.MANUAL,
            batteryChangedIntent = batteryChangedIntent
        )
        uiState = uiState.copy(liveSnapshot = snapshot)
    }

    fun setMonitoringEnabled(enabled: Boolean) {
        scope.launch {
            uiState = uiState.copy(isBusy = true, errorMessage = null)
            val resultMessage = withContext(Dispatchers.IO) {
                if (enabled) {
                    val interval = prefs.interval
                    val intervalLabel = appContext.getString(
                        R.string.battery_interval_minutes,
                        interval.minutes
                    )
                    val scheduled = BatteryMonitorScheduler.enable(appContext, interval)
                    BatterySampler.captureAndStore(appContext, BatterySampleSource.MONITOR_START)
                    if (scheduled) {
                        appContext.getString(R.string.battery_msg_monitoring_enabled, intervalLabel)
                    } else {
                        appContext.getString(R.string.battery_msg_monitoring_schedule_failed)
                    }
                } else {
                    BatteryMonitorScheduler.disable(appContext)
                    appContext.getString(R.string.battery_msg_monitoring_disabled)
                }
            }
            uiState = uiState.copy(isBusy = false, statusMessage = resultMessage)
            refreshAll()
        }
    }

    fun setInterval(interval: MonitorInterval) {
        if (uiState.interval == interval) return
        scope.launch {
            uiState = uiState.copy(isBusy = true, errorMessage = null)
            withContext(Dispatchers.IO) {
                BatteryMonitorScheduler.updateInterval(appContext, interval)
            }
            val intervalLabel = appContext.getString(
                R.string.battery_interval_minutes,
                interval.minutes
            )
            uiState = uiState.copy(
                isBusy = false,
                interval = interval,
                statusMessage = appContext.getString(
                    R.string.battery_msg_interval_updated,
                    intervalLabel
                )
            )
            refreshAll()
        }
    }

    fun captureManualSample() {
        scope.launch {
            uiState = uiState.copy(isBusy = true, errorMessage = null)
            val sample = withContext(Dispatchers.IO) {
                BatterySampler.captureAndStore(appContext, BatterySampleSource.MANUAL)
            }
            uiState = uiState.copy(
                isBusy = false,
                liveSnapshot = sample,
                statusMessage = appContext.getString(
                    R.string.battery_msg_sample_saved,
                    sample.levelPct
                )
            )
            refreshAll()
        }
    }

    fun exportToUri(uri: Uri, format: BatteryExportFormat) {
        scope.launch {
            uiState = uiState.copy(isBusy = true, errorMessage = null, statusMessage = null)
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val outputStream = appContext.contentResolver.openOutputStream(uri)
                        ?: error(appContext.getString(R.string.battery_error_cannot_open_target))
                    outputStream.use { stream ->
                        BufferedWriter(
                            OutputStreamWriter(
                                stream,
                                StandardCharsets.UTF_8
                            )
                        ).use { writer ->
                            database.useSamplesChronological { samples ->
                                when (format) {
                                    BatteryExportFormat.CSV ->
                                        BatteryExportFormatter.writeCsv(samples, writer)

                                    BatteryExportFormat.JSON ->
                                        BatteryExportFormatter.writeJson(samples, writer)
                                }
                            }
                        }
                    }
                }
            }

            outcome.onSuccess { count ->
                uiState = uiState.copy(
                    isBusy = false,
                    statusMessage = appContext.resources.getQuantityString(
                        R.plurals.battery_msg_exported,
                        count,
                        count,
                        format.label
                    )
                )
            }.onFailure { error ->
                uiState = uiState.copy(
                    isBusy = false,
                    errorMessage = appContext.getString(
                        R.string.battery_error_export_failed,
                        error.localizedMessage ?: appContext.getString(R.string.common_unknown_error)
                    )
                )
            }
        }
    }

    fun prepareShareExport(
        format: BatteryExportFormat,
        onReady: (Intent) -> Unit
    ) {
        scope.launch {
            uiState = uiState.copy(isBusy = true, errorMessage = null, statusMessage = null)
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val exportDir = File(appContext.cacheDir, EXPORT_CACHE_DIR).apply { mkdirs() }
                    exportDir.listFiles()?.forEach { oldFile -> oldFile.delete() }

                    val filename = BatteryDisplayFormatter.formatExportFilename(
                        extension = format.extension,
                        prefix = appContext.getString(R.string.battery_export_filename_prefix)
                    )
                    val targetFile = File(exportDir, filename)
                    val count = targetFile.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                        database.useSamplesChronological { samples ->
                            when (format) {
                                BatteryExportFormat.CSV ->
                                    BatteryExportFormatter.writeCsv(samples, writer)

                                BatteryExportFormat.JSON ->
                                    BatteryExportFormatter.writeJson(samples, writer)
                            }
                        }
                    }

                    val uri = FileProvider.getUriForFile(
                        appContext,
                        "${appContext.packageName}.fileprovider",
                        targetFile
                    )
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = format.mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(
                            Intent.EXTRA_SUBJECT,
                            appContext.resources.getQuantityString(
                                R.plurals.battery_share_subject,
                                count,
                                count
                            )
                        )
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    Intent.createChooser(
                        shareIntent,
                        appContext.getString(R.string.battery_share_chooser_title, format.label)
                    ) to count
                }
            }

            outcome.onSuccess { (chooserIntent, count) ->
                uiState = uiState.copy(
                    isBusy = false,
                    statusMessage = appContext.resources.getQuantityString(
                        R.plurals.battery_msg_ready_to_share,
                        count,
                        count,
                        format.label
                    )
                )
                onReady(chooserIntent)
            }.onFailure { error ->
                uiState = uiState.copy(
                    isBusy = false,
                    errorMessage = appContext.getString(
                        R.string.battery_error_share_failed,
                        error.localizedMessage ?: appContext.getString(R.string.common_unknown_error)
                    )
                )
            }
        }
    }

    fun clearAllSamples() {
        scope.launch {
            uiState = uiState.copy(isBusy = true, errorMessage = null)
            val removed = withContext(Dispatchers.IO) {
                database.clearAll()
            }
            uiState = uiState.copy(
                isBusy = false,
                statusMessage = appContext.resources.getQuantityString(
                    R.plurals.battery_msg_cleared,
                    removed,
                    removed
                )
            )
            refreshAll()
        }
    }

    fun dismissBanner() {
        uiState = uiState.copy(statusMessage = null, errorMessage = null)
    }

    private data class LoadedData(
        val enabled: Boolean,
        val scheduled: Boolean,
        val interval: MonitorInterval,
        val live: BatterySample,
        val summary: BatterySummaryStats,
        val recent: List<BatterySample>
    )

    companion object {
        private const val MAX_RECENT_DISPLAY = 60
        private const val EXPORT_CACHE_DIR = "exports"
    }
}
