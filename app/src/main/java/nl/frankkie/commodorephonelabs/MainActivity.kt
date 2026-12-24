package nl.frankkie.commodorephonelabs

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import nl.frankkie.commodorephonelabs.battery.BatteryMonitorActivity
import nl.frankkie.commodorephonelabs.leds.LedsActivity
import nl.frankkie.commodorephonelabs.qr.QrScannerActivity
import nl.frankkie.commodorephonelabs.ui.theme.CommodorePhoneLabsTheme
import nl.frankkie.commodorephonelabs.updater.AppUpdateController
import nl.frankkie.commodorephonelabs.updater.AppVersion
import nl.frankkie.commodorephonelabs.updater.UpdateUiState
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private lateinit var updateController: AppUpdateController

    private val installPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        updateController.onInstallPermissionResult()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        updateController = AppUpdateController(
            context = this,
            scope = lifecycleScope,
            onRequestInstallPermission = { intent ->
                installPermissionLauncher.launch(intent)
            },
            onLaunchInstaller = { intent ->
                startActivity(intent)
            }
        )
        updateController.checkForUpdates()

        setContent {
            CommodorePhoneLabsTheme {
                MainScreen(
                    updateState = updateController.uiState,
                    onOpenBrowser = {
                        val browserIntent = Intent(this@MainActivity, BrowserActivity::class.java)
                        startActivity(browserIntent)
                    },
                    onOpenLeds = {
                        val ledsIntent = Intent(this@MainActivity, LedsActivity::class.java)
                        startActivity(ledsIntent)
                    },
                    onOpenQrScanner = {
                        val qrIntent = Intent(this@MainActivity, QrScannerActivity::class.java)
                        startActivity(qrIntent)
                    },
                    onOpenBatteryMonitor = {
                        val batteryIntent =
                            Intent(this@MainActivity, BatteryMonitorActivity::class.java)
                        startActivity(batteryIntent)
                    },
                    onCheckForUpdates = { updateController.checkForUpdates() },
                    onDownloadAndInstall = { updateController.startDownloadAndInstall() },
                    onCancelDownload = { updateController.cancelDownload() },
                    onInstallApk = { updateController.installDownloadedApk() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(
    updateState: UpdateUiState,
    onOpenBrowser: () -> Unit,
    onOpenLeds: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenBatteryMonitor: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: () -> Unit
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                })
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(onClick = onOpenBrowser) {
                Text(stringResource(R.string.main_open_browser))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onOpenLeds) {
                Text(stringResource(R.string.main_open_leds))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onOpenQrScanner) {
                Text(stringResource(R.string.main_open_qr_scanner))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onOpenBatteryMonitor) {
                Text(stringResource(R.string.main_open_battery_monitor))
            }

            Spacer(modifier = Modifier.height(24.dp))

            UpdateSection(
                state = updateState,
                onCheckForUpdates = onCheckForUpdates,
                onDownloadAndInstall = onDownloadAndInstall,
                onCancelDownload = onCancelDownload,
                onInstallApk = onInstallApk,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
            )
        }
    }
}

@Composable
private fun UpdateSection(
    state: UpdateUiState,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (state) {
        is UpdateUiState.Checking -> {
            Column(
                modifier = modifier,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = stringResource(R.string.update_checking),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(R.string.update_version, state.currentVersion),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        is UpdateUiState.UpToDate -> {
            Column(
                modifier = modifier,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.update_up_to_date, state.currentVersion),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onCheckForUpdates) {
                    Text(stringResource(R.string.update_check_button))
                }
            }
        }

        is UpdateUiState.UpdateAvailable -> {
            val sizeLabel = AppVersion.formatFileSize(state.release.apkAsset.sizeBytes)
            val versionDetail = if (sizeLabel.isNotEmpty()) {
                stringResource(
                    R.string.update_new_version_with_size,
                    state.release.tagName,
                    sizeLabel
                )
            } else {
                stringResource(R.string.update_new_version, state.release.tagName)
            }

            ElevatedCard(modifier = modifier) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.update_available_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = versionDetail,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.update_current_version, state.currentVersion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.release.notes.isNotBlank()) {
                        Text(
                            text = state.release.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onDownloadAndInstall,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.update_download_and_install))
                    }
                }
            }
        }

        is UpdateUiState.Downloading -> {
            val progress = state.progress
            val progressText = if (progress != null) {
                val percent = (progress * 100f).roundToInt()
                val downloaded = AppVersion.formatFileSize(state.downloadedBytes)
                val total = AppVersion.formatFileSize(state.totalBytes)
                stringResource(R.string.update_downloading_progress, percent, downloaded, total)
            } else {
                val downloaded = AppVersion.formatFileSize(state.downloadedBytes)
                if (downloaded.isNotEmpty()) {
                    stringResource(R.string.update_downloaded_amount, downloaded)
                } else {
                    stringResource(R.string.update_downloading_generic)
                }
            }

            ElevatedCard(modifier = modifier) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(
                            R.string.update_downloading_title,
                            state.release.tagName
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        text = progressText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onCancelDownload,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        }

        is UpdateUiState.ReadyToInstall -> {
            ElevatedCard(modifier = modifier) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.update_ready_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (state.needsInstallPermission) {
                            stringResource(R.string.update_permission_prompt)
                        } else {
                            stringResource(
                                R.string.update_downloaded_version,
                                state.release.tagName
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onInstallApk,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (state.needsInstallPermission) {
                                stringResource(R.string.action_grant_permission)
                            } else {
                                stringResource(R.string.update_install_button)
                            }
                        )
                    }
                }
            }
        }

        is UpdateUiState.Error -> {
            ElevatedCard(
                modifier = modifier,
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.update_error_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.release != null) {
                            Button(
                                onClick = onDownloadAndInstall,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.update_download_again))
                            }
                        } else {
                            Button(
                                onClick = onCheckForUpdates,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                }
            }
        }
    }
}
