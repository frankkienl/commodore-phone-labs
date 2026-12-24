package nl.frankkie.commodorephonelabs.updater

import androidx.annotation.StringRes
import nl.frankkie.commodorephonelabs.R
import java.io.File
import java.io.IOException

sealed class UpdateException(
    @get:StringRes val messageRes: Int,
    val formatArgs: List<Any> = emptyList()
) : IOException() {
    class RateLimitReached : UpdateException(R.string.update_error_rate_limit)
    class HttpError(code: Int) : UpdateException(R.string.update_error_http_status, listOf(code))
    class CreateDirectoryFailed : UpdateException(R.string.update_error_create_dir)
    class DownloadHttpError(code: Int) : UpdateException(R.string.update_error_download_http, listOf(code))
    class EmptyApk : UpdateException(R.string.update_error_empty_apk)
    class IncompleteDownload(downloaded: Long, expected: Long) :
        UpdateException(R.string.update_error_incomplete, listOf(downloaded, expected))
    class HttpsRequired : UpdateException(R.string.update_error_https_only)
    class InvalidRedirect : UpdateException(R.string.update_error_invalid_redirect)
    class TooManyRedirects : UpdateException(R.string.update_error_too_many_redirects)
}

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
