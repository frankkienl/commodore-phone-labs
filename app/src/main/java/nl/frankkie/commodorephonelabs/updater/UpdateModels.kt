package nl.frankkie.commodorephonelabs.updater

import java.io.File

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val contentType: String = ""
)

data class GitHubRelease(
    val tagName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val apkAsset: ReleaseAsset
)

sealed interface UpdateUiState {
    val currentVersion: String

    data class Checking(
        override val currentVersion: String
    ) : UpdateUiState

    data class UpToDate(
        override val currentVersion: String
    ) : UpdateUiState

    data class UpdateAvailable(
        override val currentVersion: String,
        val release: GitHubRelease
    ) : UpdateUiState

    data class Downloading(
        override val currentVersion: String,
        val release: GitHubRelease,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateUiState {
        val progress: Float?
            get() = if (totalBytes > 0L) {
                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                null
            }
    }

    data class ReadyToInstall(
        override val currentVersion: String,
        val release: GitHubRelease,
        val apkFile: File,
        val needsInstallPermission: Boolean = false
    ) : UpdateUiState

    data class Error(
        override val currentVersion: String,
        val message: String,
        val release: GitHubRelease? = null
    ) : UpdateUiState
}
