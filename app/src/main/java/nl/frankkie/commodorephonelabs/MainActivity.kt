package nl.frankkie.commodorephonelabs

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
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
                val tools = remember {
                    listOf(
                        LabTool(
                            id = "browser",
                            titleRes = R.string.main_tool_browser_title,
                            subtitleRes = R.string.main_tool_browser_subtitle,
                            icon = MainIcons.Browser,
                            onClick = {
                                startActivity(Intent(this@MainActivity, BrowserActivity::class.java))
                            }
                        ),
                        LabTool(
                            id = "leds",
                            titleRes = R.string.main_tool_leds_title,
                            subtitleRes = R.string.main_tool_leds_subtitle,
                            icon = MainIcons.Leds,
                            onClick = {
                                startActivity(Intent(this@MainActivity, LedsActivity::class.java))
                            }
                        ),
                        LabTool(
                            id = "qr_scanner",
                            titleRes = R.string.main_tool_qr_scanner_title,
                            subtitleRes = R.string.main_tool_qr_scanner_subtitle,
                            icon = MainIcons.QrCode,
                            onClick = {
                                startActivity(
                                    Intent(this@MainActivity, QrScannerActivity::class.java)
                                )
                            }
                        ),
                        LabTool(
                            id = "battery_monitor",
                            titleRes = R.string.main_tool_battery_monitor_title,
                            subtitleRes = R.string.main_tool_battery_monitor_subtitle,
                            icon = MainIcons.Battery,
                            onClick = {
                                startActivity(
                                    Intent(this@MainActivity, BatteryMonitorActivity::class.java)
                                )
                            }
                        )
                    )
                }

                MainScreen(
                    tools = tools,
                    updateState = updateController.uiState,
                    onCheckForUpdates = { updateController.checkForUpdates() },
                    onDownloadAndInstall = { updateController.startDownloadAndInstall() },
                    onCancelDownload = { updateController.cancelDownload() },
                    onInstallApk = { updateController.installDownloadedApk() }
                )
            }
        }
    }
}

private data class LabTool(
    val id: String,
    @get:StringRes val titleRes: Int,
    @get:StringRes val subtitleRes: Int,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(
    tools: List<LabTool>,
    updateState: UpdateUiState,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: () -> Unit
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val layoutDirection = LocalLayoutDirection.current
    val hasActionableUpdate = updateState is UpdateUiState.UpdateAvailable ||
        updateState is UpdateUiState.Downloading ||
        updateState is UpdateUiState.ReadyToInstall ||
        updateState is UpdateUiState.Error

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.main_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        val contentPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
            end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
            top = innerPadding.calculateTopPadding() + 12.dp,
            bottom = innerPadding.calculateBottomPadding() + 24.dp
        )
        val itemModifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (hasActionableUpdate) {
                item(key = "update_banner") {
                    UpdateSection(
                        state = updateState,
                        onCheckForUpdates = onCheckForUpdates,
                        onDownloadAndInstall = onDownloadAndInstall,
                        onCancelDownload = onCancelDownload,
                        onInstallApk = onInstallApk,
                        modifier = itemModifier
                    )
                }
            }

            item(key = "tools_header") {
                Row(
                    modifier = itemModifier.padding(
                        top = if (hasActionableUpdate) 4.dp else 0.dp,
                        start = 4.dp,
                        end = 4.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.main_tools_section_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "${tools.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            items(
                items = tools,
                key = { it.id }
            ) { tool ->
                LabToolCard(
                    tool = tool,
                    modifier = itemModifier
                )
            }

            if (!hasActionableUpdate) {
                item(key = "update_footer") {
                    Spacer(modifier = Modifier.height(4.dp))
                    UpdateSection(
                        state = updateState,
                        onCheckForUpdates = onCheckForUpdates,
                        onDownloadAndInstall = onDownloadAndInstall,
                        onCancelDownload = onCancelDownload,
                        onInstallApk = onInstallApk,
                        modifier = itemModifier
                    )
                }
            }
        }
    }
}

@Composable
private fun LabToolCard(
    tool: LabTool,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        onClick = tool.onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(tool.titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(tool.subtitleRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = MainIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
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
            OutlinedCard(
                modifier = modifier,
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.update_checking),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.update_version, state.currentVersion),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        is UpdateUiState.UpToDate -> {
            OutlinedCard(
                modifier = modifier,
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.update_up_to_date),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.update_version, state.currentVersion),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onCheckForUpdates) {
                        Icon(
                            imageVector = MainIcons.Refresh,
                            contentDescription = stringResource(R.string.update_check_button),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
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

            ElevatedCard(
                modifier = modifier,
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.update_available_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = versionDetail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = stringResource(R.string.update_current_version, state.currentVersion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                    )
                    if (state.release.notes.isNotBlank()) {
                        Text(
                            text = state.release.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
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

            ElevatedCard(
                modifier = modifier,
                shape = RoundedCornerShape(16.dp)
            ) {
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
            ElevatedCard(
                modifier = modifier,
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.update_ready_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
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
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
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
                shape = RoundedCornerShape(16.dp),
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

@Preview(showBackground = true)
@Composable
private fun MainScreenPreview() {
    CommodorePhoneLabsTheme {
        MainScreen(
            tools = listOf(
                LabTool(
                    id = "browser",
                    titleRes = R.string.main_tool_browser_title,
                    subtitleRes = R.string.main_tool_browser_subtitle,
                    icon = MainIcons.Browser,
                    onClick = {}
                ),
                LabTool(
                    id = "leds",
                    titleRes = R.string.main_tool_leds_title,
                    subtitleRes = R.string.main_tool_leds_subtitle,
                    icon = MainIcons.Leds,
                    onClick = {}
                ),
                LabTool(
                    id = "qr_scanner",
                    titleRes = R.string.main_tool_qr_scanner_title,
                    subtitleRes = R.string.main_tool_qr_scanner_subtitle,
                    icon = MainIcons.QrCode,
                    onClick = {}
                ),
                LabTool(
                    id = "battery_monitor",
                    titleRes = R.string.main_tool_battery_monitor_title,
                    subtitleRes = R.string.main_tool_battery_monitor_subtitle,
                    icon = MainIcons.Battery,
                    onClick = {}
                )
            ),
            updateState = UpdateUiState.UpToDate(currentVersion = "1.0"),
            onCheckForUpdates = {},
            onDownloadAndInstall = {},
            onCancelDownload = {},
            onInstallApk = {}
        )
    }
}
