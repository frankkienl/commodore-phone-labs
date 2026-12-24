package nl.frankkie.commodorephonelabs.updater

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.frankkie.commodorephonelabs.R
import java.net.UnknownHostException

class AppUpdateController(
    context: Context,
    private val scope: CoroutineScope,
    private val updateManager: GitHubUpdateManager = GitHubUpdateManager(),
    private val onRequestInstallPermission: (Intent) -> Unit,
    private val onLaunchInstaller: (Intent) -> Unit
) {
    private val appContext = context.applicationContext
    private val installedVersion = updateManager.getInstalledVersion(appContext)
    val currentVersionName: String = installedVersion.first
    val currentVersionCode: Long = installedVersion.second

    var uiState by mutableStateOf<UpdateUiState>(UpdateUiState.Checking(currentVersionName))
        private set

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    fun checkForUpdates() {
        if (downloadJob?.isActive == true) return
        checkJob?.cancel()
        uiState = UpdateUiState.Checking(currentVersionName)

        checkJob = scope.launch {
            try {
                val release = withContext(Dispatchers.IO) {
                    updateManager.fetchLatestRelease(currentVersionName)
                }

                if (release != null && AppVersion.isNewer(
                        remoteTag = release.tagName,
                        currentVersionName = currentVersionName,
                        currentVersionCode = currentVersionCode
                    )
                ) {
                    uiState = UpdateUiState.UpdateAvailable(
                        currentVersion = currentVersionName,
                        release = release
                    )
                } else {
                    withContext(Dispatchers.IO) {
                        updateManager.cleanupOldApks(updateManager.updatesDirectory(appContext))
                    }
                    uiState = UpdateUiState.UpToDate(currentVersionName)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = UpdateUiState.Error(
                    currentVersion = currentVersionName,
                    message = friendlyErrorMessage(
                        e,
                        fallbackRes = R.string.update_error_check_failed
                    )
                )
            }
        }
    }

    fun startDownloadAndInstall() {
        val release = when (val state = uiState) {
            is UpdateUiState.UpdateAvailable -> state.release
            is UpdateUiState.Error -> state.release
            else -> null
        } ?: return

        downloadJob?.cancel()
        uiState = UpdateUiState.Downloading(
            currentVersion = currentVersionName,
            release = release,
            downloadedBytes = 0L,
            totalBytes = release.apkAsset.sizeBytes
        )

        downloadJob = scope.launch {
            try {
                val apkFile = withContext(Dispatchers.IO) {
                    updateManager.downloadApk(
                        release = release,
                        updatesDir = updateManager.updatesDirectory(appContext),
                        currentVersionName = currentVersionName
                    ) { downloaded, total ->
                        launch(Dispatchers.Main) {
                            if (uiState is UpdateUiState.Downloading) {
                                uiState = UpdateUiState.Downloading(
                                    currentVersion = currentVersionName,
                                    release = release,
                                    downloadedBytes = downloaded,
                                    totalBytes = total
                                )
                            }
                        }
                    }
                }

                uiState = UpdateUiState.ReadyToInstall(
                    currentVersion = currentVersionName,
                    release = release,
                    apkFile = apkFile,
                    needsInstallPermission = false
                )
                installDownloadedApk()
            } catch (e: CancellationException) {
                uiState = UpdateUiState.UpdateAvailable(
                    currentVersion = currentVersionName,
                    release = release
                )
                throw e
            } catch (e: Exception) {
                uiState = UpdateUiState.Error(
                    currentVersion = currentVersionName,
                    message = friendlyErrorMessage(
                        e,
                        fallbackRes = R.string.update_error_download_failed
                    ),
                    release = release
                )
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun installDownloadedApk() {
        val state = uiState as? UpdateUiState.ReadyToInstall ?: return
        if (!state.apkFile.exists()) {
            uiState = UpdateUiState.UpdateAvailable(
                currentVersion = currentVersionName,
                release = state.release
            )
            return
        }

        if (!updateManager.canInstallPackages(appContext)) {
            uiState = state.copy(needsInstallPermission = true)
            onRequestInstallPermission(updateManager.createUnknownSourcesIntent(appContext))
            return
        }

        uiState = state.copy(needsInstallPermission = false)
        try {
            onLaunchInstaller(updateManager.createInstallApkIntent(appContext, state.apkFile))
        } catch (e: Exception) {
            uiState = UpdateUiState.Error(
                currentVersion = currentVersionName,
                message = friendlyErrorMessage(
                    e,
                    fallbackRes = R.string.update_error_installer_failed
                ),
                release = state.release
            )
        }
    }

    fun onInstallPermissionResult() {
        val state = uiState as? UpdateUiState.ReadyToInstall ?: return
        if (updateManager.canInstallPackages(appContext)) {
            installDownloadedApk()
        } else {
            uiState = state.copy(needsInstallPermission = true)
        }
    }

    private fun friendlyErrorMessage(error: Exception, @StringRes fallbackRes: Int): String {
        return when (error) {
            is UpdateException -> if (error.formatArgs.isEmpty()) {
                appContext.getString(error.messageRes)
            } else {
                appContext.getString(error.messageRes, *error.formatArgs.toTypedArray())
            }
            is UnknownHostException -> appContext.getString(R.string.update_error_no_internet)
            else -> error.message?.takeIf { it.isNotBlank() } ?: appContext.getString(fallbackRes)
        }
    }
}
