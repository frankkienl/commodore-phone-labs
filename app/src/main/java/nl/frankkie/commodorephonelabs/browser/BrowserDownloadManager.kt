package nl.frankkie.commodorephonelabs.browser

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.frankkie.commodorephonelabs.R
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class DownloadStatus {
    IN_PROGRESS,
    COMPLETED,
    FAILED
}

data class BrowserDownloadItem(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val url: String,
    val mimeType: String?,
    val totalBytes: Long = -1L,
    val status: DownloadStatus = DownloadStatus.IN_PROGRESS,
    val downloadManagerId: Long? = null,
    val contentUri: Uri? = null,
    val errorMessage: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class DownloadBanner(
    val id: String = UUID.randomUUID().toString(),
    val downloadId: String? = null,
    val message: String,
    val isError: Boolean = false,
    val canOpen: Boolean = false
)

class BrowserDownloadManager(
    context: Context
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val pendingBlobDownloads = ConcurrentHashMap<String, PendingBlobRequest>()
    private val blobBridge = BlobDownloadBridge()

    val downloads = mutableStateListOf<BrowserDownloadItem>()
    var activeBanner by mutableStateOf<DownloadBanner?>(null)
        private set

    private var receiverRegistered = false

    private val downloadCompleteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val downloadManagerId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (downloadManagerId == -1L) return
            handleSystemDownloadComplete(downloadManagerId)
        }
    }

    init {
        registerCompletionReceiver()
    }

    private fun registerCompletionReceiver() {
        if (receiverRegistered) return
        try {
            val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
            ContextCompat.registerReceiver(
                appContext,
                downloadCompleteReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        } catch (_: Exception) {
            receiverRegistered = false
        }
    }

    fun attachToWebView(webView: WebView) {
        webView.addJavascriptInterface(blobBridge, BLOB_BRIDGE_NAME)
    }

    fun detachFromWebView(webView: WebView) {
        webView.setDownloadListener(null)
        webView.removeJavascriptInterface(BLOB_BRIDGE_NAME)
    }

    fun startDownload(
        webView: WebView?,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long,
        referer: String? = null
    ) {
        val trimmedUrl = url.trim()
        if (trimmedUrl.isEmpty()) return

        val normalizedMime = DownloadUtils.normalizeMimeType(mimeType)
        val fileName = DownloadUtils.resolveFileName(
            url = trimmedUrl,
            contentDisposition = contentDisposition,
            mimeType = normalizedMime,
            platformExtensionLookup = ::platformExtensionForMime
        )

        val lowerUrl = trimmedUrl.lowercase(Locale.US)
        when {
            lowerUrl.startsWith("http://") || lowerUrl.startsWith("https://") -> {
                startHttpDownload(
                    url = trimmedUrl,
                    fileName = fileName,
                    userAgent = userAgent,
                    mimeType = normalizedMime,
                    contentLength = contentLength,
                    referer = referer
                )
            }

            lowerUrl.startsWith("data:") -> {
                startDataUrlDownload(
                    dataUrl = trimmedUrl,
                    suggestedFileName = fileName,
                    contentDisposition = contentDisposition,
                    fallbackMimeType = normalizedMime
                )
            }

            lowerUrl.startsWith("blob:") -> {
                startBlobUrlDownload(
                    webView = webView,
                    blobUrl = trimmedUrl,
                    suggestedFileName = fileName,
                    contentDisposition = contentDisposition,
                    fallbackMimeType = normalizedMime
                )
            }

            else -> {
                val item = BrowserDownloadItem(
                    fileName = fileName,
                    url = trimmedUrl,
                    mimeType = normalizedMime,
                    totalBytes = contentLength,
                    status = DownloadStatus.FAILED,
                    errorMessage = appContext.getString(R.string.browser_download_error_unsupported_type)
                )
                downloads.add(0, item)
                showBanner(
                    DownloadBanner(
                        downloadId = item.id,
                        message = appContext.getString(R.string.browser_download_error_unsupported_link),
                        isError = true
                    )
                )
            }
        }
    }

    private fun startHttpDownload(
        url: String,
        fileName: String,
        userAgent: String?,
        mimeType: String?,
        contentLength: Long,
        referer: String?
    ) {
        val item = BrowserDownloadItem(
            fileName = fileName,
            url = url,
            mimeType = mimeType,
            totalBytes = contentLength,
            status = DownloadStatus.IN_PROGRESS
        )
        downloads.add(0, item)

        val cookies = try {
            CookieManager.getInstance().getCookie(url)
        } catch (_: Exception) {
            null
        }

        val dm = appContext.getSystemService(DownloadManager::class.java)
        if (dm != null) {
            try {
                val request = DownloadManager.Request(Uri.parse(url)).apply {
                    setTitle(fileName)
                    setDescription(UrlUtils.shortLabelFromUrl(url))
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                    setAllowedOverMetered(true)
                    setAllowedOverRoaming(true)
                    if (!mimeType.isNullOrBlank()) {
                        setMimeType(mimeType)
                    }
                    if (!cookies.isNullOrBlank()) {
                        addRequestHeader("Cookie", cookies)
                    }
                    if (!userAgent.isNullOrBlank()) {
                        addRequestHeader("User-Agent", userAgent)
                    }
                    val safeReferer = referer?.takeIf {
                        it.startsWith("http://", ignoreCase = true) ||
                                it.startsWith("https://", ignoreCase = true)
                    }
                    if (!safeReferer.isNullOrBlank()) {
                        addRequestHeader("Referer", safeReferer)
                    }
                }
                val managerId = dm.enqueue(request)
                updateDownload(item.id) { it.copy(downloadManagerId = managerId) }
                showBanner(
                    DownloadBanner(
                        downloadId = item.id,
                        message = appContext.getString(
                            R.string.browser_download_banner_downloading,
                            fileName
                        )
                    )
                )
                return
            } catch (_: Exception) {
                // Fall back to direct MediaStore download below
            }
        }

        // Fallback: direct HTTP stream into MediaStore.Downloads
        showBanner(
            DownloadBanner(
                downloadId = item.id,
                message = appContext.getString(
                    R.string.browser_download_banner_downloading,
                    fileName
                )
            )
        )
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    downloadHttpDirectToMediaStore(
                        url = url,
                        fileName = fileName,
                        mimeType = mimeType,
                        cookies = cookies,
                        userAgent = userAgent,
                        referer = referer
                    )
                }
                markCompleted(
                    downloadId = item.id,
                    fileName = saved.fileName,
                    mimeType = saved.mimeType,
                    totalBytes = saved.bytesWritten,
                    contentUri = saved.uri
                )
            } catch (e: Exception) {
                markFailed(
                    downloadId = item.id,
                    errorMessage = e.message?.takeIf { it.isNotBlank() }
                        ?: appContext.getString(R.string.browser_download_error_failed)
                )
            }
        }
    }

    private fun startDataUrlDownload(
        dataUrl: String,
        suggestedFileName: String,
        contentDisposition: String?,
        fallbackMimeType: String?
    ) {
        val item = BrowserDownloadItem(
            fileName = suggestedFileName,
            url = "data:",
            mimeType = fallbackMimeType,
            status = DownloadStatus.IN_PROGRESS
        )
        downloads.add(0, item)
        showBanner(
            DownloadBanner(
                downloadId = item.id,
                message = appContext.getString(
                    R.string.browser_download_banner_downloading,
                    suggestedFileName
                )
            )
        )

        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    val parsed = DownloadUtils.parseDataUrl(dataUrl)
                        ?: throw IOException(
                            appContext.getString(R.string.browser_download_error_invalid_data_url)
                        )
                    val resolvedMime = fallbackMimeType ?: parsed.mimeType
                    val finalFileName = DownloadUtils.resolveFileName(
                        url = "data:",
                        contentDisposition = contentDisposition,
                        mimeType = resolvedMime,
                        platformExtensionLookup = ::platformExtensionForMime
                    ).let { resolved ->
                        if (suggestedFileName != "download" && suggestedFileName.contains('.')) {
                            suggestedFileName
                        } else {
                            resolved
                        }
                    }
                    saveBytesToMediaStoreDownloads(
                        fileName = finalFileName,
                        mimeType = resolvedMime,
                        bytes = parsed.bytes
                    )
                }
                markCompleted(
                    downloadId = item.id,
                    fileName = saved.fileName,
                    mimeType = saved.mimeType,
                    totalBytes = saved.bytesWritten,
                    contentUri = saved.uri
                )
            } catch (e: Exception) {
                markFailed(
                    downloadId = item.id,
                    errorMessage = e.message?.takeIf { it.isNotBlank() }
                        ?: appContext.getString(R.string.browser_download_error_save_failed)
                )
            }
        }
    }

    private fun startBlobUrlDownload(
        webView: WebView?,
        blobUrl: String,
        suggestedFileName: String,
        contentDisposition: String?,
        fallbackMimeType: String?
    ) {
        val item = BrowserDownloadItem(
            fileName = suggestedFileName,
            url = blobUrl,
            mimeType = fallbackMimeType,
            status = DownloadStatus.IN_PROGRESS
        )
        downloads.add(0, item)

        if (webView == null) {
            markFailed(
                item.id,
                appContext.getString(R.string.browser_download_error_fetch_from_page)
            )
            return
        }

        val token = UUID.randomUUID().toString()
        pendingBlobDownloads[token] = PendingBlobRequest(
            downloadId = item.id,
            suggestedFileName = suggestedFileName,
            contentDisposition = contentDisposition,
            fallbackMimeType = fallbackMimeType
        )

        showBanner(
            DownloadBanner(
                downloadId = item.id,
                message = appContext.getString(
                    R.string.browser_download_banner_downloading,
                    suggestedFileName
                )
            )
        )

        val quotedBlobUrl = JSONObject.quote(blobUrl)
        val quotedToken = JSONObject.quote(token)
        val quotedReadError = JSONObject.quote(
            appContext.getString(R.string.browser_download_error_read_file)
        )
        val quotedUnknownError = JSONObject.quote(
            appContext.getString(R.string.browser_download_error_unknown)
        )
        val script = """
            (function() {
                try {
                    fetch($quotedBlobUrl)
                        .then(function(response) {
                            if (!response.ok) {
                                throw new Error('HTTP ' + response.status);
                            }
                            var headerType = response.headers.get('Content-Type') || '';
                            return response.blob().then(function(blob) {
                                return new Promise(function(resolve, reject) {
                                    var reader = new FileReader();
                                    reader.onloadend = function() {
                                        resolve({
                                            dataUrl: typeof reader.result === 'string' ? reader.result : '',
                                            mimeType: blob.type || headerType || ''
                                        });
                                    };
                                    reader.onerror = function() {
                                        reject(new Error($quotedReadError));
                                    };
                                    reader.readAsDataURL(blob);
                                });
                            });
                        })
                        .then(function(result) {
                            if (window.$BLOB_BRIDGE_NAME) {
                                window.$BLOB_BRIDGE_NAME.onBlobData($quotedToken, result.dataUrl, result.mimeType);
                            }
                        })
                        .catch(function(err) {
                            if (window.$BLOB_BRIDGE_NAME) {
                                window.$BLOB_BRIDGE_NAME.onBlobError($quotedToken, err ? String(err) : $quotedUnknownError);
                            }
                        });
                } catch (e) {
                    if (window.$BLOB_BRIDGE_NAME) {
                        window.$BLOB_BRIDGE_NAME.onBlobError($quotedToken, e ? String(e) : $quotedUnknownError);
                    }
                }
            })();
        """.trimIndent()

        webView.evaluateJavascript(script, null)

        // Timeout guard so a dead blob URL doesn't hang forever
        scope.launch {
            delay(BLOB_TIMEOUT_MS)
            val expired = pendingBlobDownloads.remove(token)
            if (expired != null) {
                markFailed(
                    expired.downloadId,
                    appContext.getString(R.string.browser_download_error_timed_out)
                )
            }
        }
    }

    private fun handleSystemDownloadComplete(downloadManagerId: Long) {
        val matchingIndex = downloads.indexOfFirst { it.downloadManagerId == downloadManagerId }
        if (matchingIndex < 0) return
        val downloadId = downloads[matchingIndex].id

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                queryDownloadManagerResult(downloadManagerId)
            } ?: return@launch

            when (result.status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    markCompleted(
                        downloadId = downloadId,
                        fileName = result.title
                            ?: downloads.firstOrNull { it.id == downloadId }?.fileName
                            ?: "download",
                        mimeType = result.mimeType,
                        totalBytes = result.totalBytes,
                        contentUri = result.contentUri
                    )
                }

                DownloadManager.STATUS_FAILED -> {
                    markFailed(
                        downloadId = downloadId,
                        errorMessage = downloadManagerErrorMessage(result.reason)
                    )
                }
            }
        }
    }

    private fun queryDownloadManagerResult(downloadManagerId: Long): SystemDownloadQueryResult? {
        val dm = appContext.getSystemService(DownloadManager::class.java) ?: return null
        val query = DownloadManager.Query().setFilterById(downloadManagerId)
        dm.query(query)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
            val titleIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
            val mimeIdx = cursor.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE)
            val sizeIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)

            val status =
                if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_FAILED
            val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else 0
            val title = if (titleIdx >= 0) cursor.getString(titleIdx) else null
            val mimeType = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
            val totalBytes = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else -1L
            val contentUri = if (status == DownloadManager.STATUS_SUCCESSFUL) {
                try {
                    dm.getUriForDownloadedFile(downloadManagerId)
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }

            return SystemDownloadQueryResult(
                status = status,
                reason = reason,
                title = title,
                mimeType = DownloadUtils.normalizeMimeType(mimeType),
                totalBytes = totalBytes,
                contentUri = contentUri
            )
        }
        return null
    }

    private fun downloadHttpDirectToMediaStore(
        url: String,
        fileName: String,
        mimeType: String?,
        cookies: String?,
        userAgent: String?,
        referer: String?
    ): SavedDownload {
        var currentUrl = url
        var redirects = 0
        var connection: HttpURLConnection? = null
        try {
            while (redirects < 5) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    if (!userAgent.isNullOrBlank()) setRequestProperty("User-Agent", userAgent)
                    if (!cookies.isNullOrBlank()) setRequestProperty("Cookie", cookies)
                    if (!referer.isNullOrBlank()) setRequestProperty("Referer", referer)
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank()) {
                        throw IOException(
                            appContext.getString(R.string.browser_download_error_invalid_redirect)
                        )
                    }
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirects++
                    continue
                }
                connection = conn
                break
            }

            val conn = connection ?: throw IOException(
                appContext.getString(R.string.browser_download_error_too_many_redirects)
            )
            if (conn.responseCode !in 200..299) {
                throw IOException(
                    appContext.getString(
                        R.string.browser_download_error_http_status,
                        conn.responseCode
                    )
                )
            }

            val responseMime = DownloadUtils.normalizeMimeType(conn.contentType) ?: mimeType
            val responseDisposition = conn.getHeaderField("Content-Disposition")
            val finalFileName = if (!responseDisposition.isNullOrBlank()) {
                DownloadUtils.resolveFileName(
                    url = currentUrl,
                    contentDisposition = responseDisposition,
                    mimeType = responseMime,
                    platformExtensionLookup = ::platformExtensionForMime
                )
            } else {
                fileName
            }

            return conn.inputStream.use { input ->
                saveStreamToMediaStoreDownloads(
                    fileName = finalFileName,
                    mimeType = responseMime ?: "application/octet-stream",
                    inputStream = input
                )
            }
        } finally {
            connection?.disconnect()
        }
    }

    private fun saveBytesToMediaStoreDownloads(
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): SavedDownload {
        return bytes.inputStream().use { input ->
            saveStreamToMediaStoreDownloads(
                fileName = fileName,
                mimeType = mimeType,
                inputStream = input
            )
        }
    }

    private fun saveStreamToMediaStoreDownloads(
        fileName: String,
        mimeType: String,
        inputStream: InputStream
    ): SavedDownload {
        val resolver = appContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException(
                appContext.getString(R.string.browser_download_error_create_file)
            )

        var totalWritten = 0L
        try {
            val outputStream = resolver.openOutputStream(uri)
                ?: throw IOException(
                    appContext.getString(R.string.browser_download_error_write_file)
                )
            outputStream.use { out ->
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val read = inputStream.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    totalWritten += read
                }
                out.flush()
            }

            val publishValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, publishValues, null, null)

            return SavedDownload(
                uri = uri,
                fileName = fileName,
                mimeType = mimeType,
                bytesWritten = totalWritten
            )
        } catch (e: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
            throw e
        }
    }

    private fun markCompleted(
        downloadId: String,
        fileName: String,
        mimeType: String?,
        totalBytes: Long,
        contentUri: Uri?
    ) {
        updateDownload(downloadId) { current ->
            current.copy(
                fileName = fileName.ifBlank { current.fileName },
                mimeType = mimeType ?: current.mimeType,
                totalBytes = if (totalBytes > 0L) totalBytes else current.totalBytes,
                status = DownloadStatus.COMPLETED,
                contentUri = contentUri ?: current.contentUri,
                errorMessage = null
            )
        }
        val finalName = downloads.firstOrNull { it.id == downloadId }?.fileName ?: fileName
        showBanner(
            DownloadBanner(
                downloadId = downloadId,
                message = appContext.getString(
                    R.string.browser_download_banner_downloaded,
                    finalName
                ),
                canOpen = contentUri != null
            )
        )
    }

    private fun markFailed(downloadId: String, errorMessage: String) {
        updateDownload(downloadId) { current ->
            current.copy(
                status = DownloadStatus.FAILED,
                errorMessage = errorMessage
            )
        }
        val fileName = downloads.firstOrNull { it.id == downloadId }?.fileName
        val bannerText = if (!fileName.isNullOrBlank()) {
            appContext.getString(
                R.string.browser_download_banner_failed_with_file,
                fileName,
                errorMessage
            )
        } else {
            appContext.getString(
                R.string.browser_download_banner_failed_generic,
                errorMessage
            )
        }
        showBanner(
            DownloadBanner(
                downloadId = downloadId,
                message = bannerText,
                isError = true
            )
        )
    }

    private fun updateDownload(
        downloadId: String,
        transform: (BrowserDownloadItem) -> BrowserDownloadItem
    ) {
        val index = downloads.indexOfFirst { it.id == downloadId }
        if (index >= 0) {
            downloads[index] = transform(downloads[index])
        }
    }

    private fun showBanner(banner: DownloadBanner) {
        activeBanner = banner
    }

    fun dismissBanner() {
        activeBanner = null
    }

    fun openDownloadById(downloadId: String) {
        val item = downloads.firstOrNull { it.id == downloadId } ?: return
        openDownloadedFile(item)
    }

    fun openDownloadedFile(item: BrowserDownloadItem) {
        val uri = item.contentUri
        if (uri == null) {
            openSystemDownloadsFolder()
            return
        }

        val mimeType = item.mimeType
            ?: guessMimeTypeFromFileName(item.fileName)
            ?: "*/*"

        val isApk = mimeType.equals("application/vnd.android.package-archive", ignoreCase = true) ||
                item.fileName.endsWith(".apk", ignoreCase = true)

        if (isApk && !appContext.packageManager.canRequestPackageInstalls()) {
            try {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(settingsIntent)
                showBanner(
                    DownloadBanner(
                        message = appContext.getString(
                            R.string.browser_download_apk_permission_prompt
                        )
                    )
                )
                return
            } catch (_: Exception) {
                // Continue and attempt ACTION_VIEW below
            }
        }

        try {
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(viewIntent)
        } catch (_: ActivityNotFoundException) {
            try {
                val genericIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "*/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(genericIntent)
            } catch (_: Exception) {
                showBanner(
                    DownloadBanner(
                        message = appContext.getString(R.string.browser_download_error_no_app),
                        isError = true
                    )
                )
            }
        } catch (_: Exception) {
            showBanner(
                DownloadBanner(
                    message = appContext.getString(R.string.browser_download_error_cannot_open),
                    isError = true
                )
            )
        }
    }

    fun openSystemDownloadsFolder() {
        try {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (_: Exception) {
            showBanner(
                DownloadBanner(
                    message = appContext.getString(R.string.browser_download_error_open_folder),
                    isError = true
                )
            )
        }
    }

    fun destroy() {
        if (receiverRegistered) {
            try {
                appContext.unregisterReceiver(downloadCompleteReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
        pendingBlobDownloads.clear()
        scope.cancel()
    }

    private fun platformExtensionForMime(mimeType: String): String? {
        return try {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        } catch (_: Exception) {
            null
        }
    }

    private fun guessMimeTypeFromFileName(fileName: String): String? {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isEmpty() || ext == fileName.lowercase(Locale.US)) return null
        return try {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        } catch (_: Exception) {
            null
        }
    }

    private fun downloadManagerErrorMessage(reason: Int): String {
        return when (reason) {
            DownloadManager.ERROR_INSUFFICIENT_SPACE ->
                appContext.getString(R.string.browser_download_error_insufficient_space)

            DownloadManager.ERROR_HTTP_DATA_ERROR ->
                appContext.getString(R.string.browser_download_error_network)

            DownloadManager.ERROR_TOO_MANY_REDIRECTS ->
                appContext.getString(R.string.browser_download_error_too_many_redirects_dm)

            DownloadManager.ERROR_FILE_ALREADY_EXISTS ->
                appContext.getString(R.string.browser_download_error_file_exists)

            DownloadManager.ERROR_CANNOT_RESUME ->
                appContext.getString(R.string.browser_download_error_cannot_resume)

            DownloadManager.ERROR_DEVICE_NOT_FOUND ->
                appContext.getString(R.string.browser_download_error_storage_unavailable)

            else -> if (reason in 400..599) {
                appContext.getString(R.string.browser_download_error_server, reason)
            } else {
                appContext.getString(R.string.browser_download_error_failed)
            }
        }
    }

    private inner class BlobDownloadBridge {
        @JavascriptInterface
        fun onBlobData(token: String?, dataUrl: String?, detectedMimeType: String?) {
            if (token.isNullOrBlank()) return
            val request = pendingBlobDownloads.remove(token) ?: return

            scope.launch {
                try {
                    val saved = withContext(Dispatchers.IO) {
                        if (dataUrl.isNullOrBlank()) {
                            throw IOException(
                                appContext.getString(R.string.browser_download_error_empty)
                            )
                        }
                        val parsed = DownloadUtils.parseDataUrl(dataUrl)
                            ?: throw IOException(
                                appContext.getString(R.string.browser_download_error_invalid_format)
                            )
                        val resolvedMime = DownloadUtils.normalizeMimeType(detectedMimeType)
                            ?: request.fallbackMimeType
                            ?: parsed.mimeType
                        val finalFileName = if (
                            request.suggestedFileName != "download" &&
                            request.suggestedFileName.contains('.')
                        ) {
                            request.suggestedFileName
                        } else {
                            DownloadUtils.resolveFileName(
                                url = "blob:",
                                contentDisposition = request.contentDisposition,
                                mimeType = resolvedMime,
                                platformExtensionLookup = ::platformExtensionForMime
                            )
                        }
                        saveBytesToMediaStoreDownloads(
                            fileName = finalFileName,
                            mimeType = resolvedMime,
                            bytes = parsed.bytes
                        )
                    }
                    markCompleted(
                        downloadId = request.downloadId,
                        fileName = saved.fileName,
                        mimeType = saved.mimeType,
                        totalBytes = saved.bytesWritten,
                        contentUri = saved.uri
                    )
                } catch (t: Throwable) {
                    markFailed(
                        downloadId = request.downloadId,
                        errorMessage = t.message?.takeIf { it.isNotBlank() }
                            ?: appContext.getString(R.string.browser_download_error_save_failed)
                    )
                }
            }
        }

        @JavascriptInterface
        fun onBlobError(token: String?, message: String?) {
            if (token.isNullOrBlank()) return
            val request = pendingBlobDownloads.remove(token) ?: return
            scope.launch {
                markFailed(
                    downloadId = request.downloadId,
                    errorMessage = message?.takeIf { it.isNotBlank() }
                        ?: appContext.getString(R.string.browser_download_error_download_file)
                )
            }
        }
    }

    private data class PendingBlobRequest(
        val downloadId: String,
        val suggestedFileName: String,
        val contentDisposition: String?,
        val fallbackMimeType: String?
    )

    private data class SavedDownload(
        val uri: Uri,
        val fileName: String,
        val mimeType: String,
        val bytesWritten: Long
    )

    private data class SystemDownloadQueryResult(
        val status: Int,
        val reason: Int,
        val title: String?,
        val mimeType: String?,
        val totalBytes: Long,
        val contentUri: Uri?
    )

    companion object {
        private const val BLOB_BRIDGE_NAME = "_cplDownloadBridge"
        private const val BLOB_TIMEOUT_MS = 30_000L
    }
}
