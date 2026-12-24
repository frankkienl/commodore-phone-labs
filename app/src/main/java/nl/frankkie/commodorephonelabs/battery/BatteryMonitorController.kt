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
                    val scheduled = BatteryMonitorScheduler.enable(appContext, interval)
                    BatterySampler.captureAndStore(appContext, BatterySampleSource.MONITOR_START)
                    if (scheduled) {
                        "Achtergrondmonitoring ingeschakeld (${interval.labelNl})."
                    } else {
                        "Monitoring aangezet, maar Android kon de achtergrondtaak niet inplannen."
                    }
                } else {
                    BatteryMonitorScheduler.disable(appContext)
                    "Achtergrondmonitoring uitgeschakeld."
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
            uiState = uiState.copy(
                isBusy = false,
                interval = interval,
                statusMessage = "Meetinterval ingesteld op ${interval.labelNl}."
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
                statusMessage = "Meting opgeslagen (${sample.levelPct}%)."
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
                        ?: error("Kan doelbestand niet openen.")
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
                    statusMessage = "$count metingen geëxporteerd als ${format.label}."
                )
            }.onFailure { error ->
                uiState = uiState.copy(
                    isBusy = false,
                    errorMessage = "Exporteren mislukt: ${error.localizedMessage ?: "onbekende fout"}"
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

                    val filename = BatteryDisplayFormatter.formatExportFilename(format.extension)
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
                        putExtra(Intent.EXTRA_SUBJECT, "Batterijdata ($count metingen)")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    Intent.createChooser(
                        shareIntent,
                        "Deel batterijdata (${format.label})"
                    ) to count
                }
            }

            outcome.onSuccess { (chooserIntent, count) ->
                uiState = uiState.copy(
                    isBusy = false,
                    statusMessage = "$count metingen klaargezet om te delen (${format.label})."
                )
                onReady(chooserIntent)
            }.onFailure { error ->
                uiState = uiState.copy(
                    isBusy = false,
                    errorMessage = "Delen mislukt: ${error.localizedMessage ?: "onbekende fout"}"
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
                statusMessage = "$removed opgeslagen metingen gewist."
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
