package nl.frankkie.commodorephonelabs.updater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

class GitHubUpdateManager(
    private val owner: String = DEFAULT_REPO_OWNER,
    private val repo: String = DEFAULT_REPO_NAME
) {

    fun getInstalledVersion(context: Context): Pair<String, Long> {
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(0)
        )
        val versionName = packageInfo.versionName?.takeIf { it.isNotBlank() } ?: "1.0"
        return versionName to packageInfo.longVersionCode
    }

    fun updatesDirectory(context: Context): File = File(context.cacheDir, UPDATES_DIR_NAME)

    fun cleanupOldApks(updatesDir: File, keepFile: File? = null) {
        if (!updatesDir.exists()) return
        updatesDir.listFiles()?.forEach { file ->
            if (keepFile == null || file.absolutePath != keepFile.absolutePath) {
                file.delete()
            }
        }
    }

    fun fetchLatestRelease(currentVersionName: String): GitHubRelease? {
        val url = "https://api.github.com/repos/$owner/$repo/releases/latest"
        val headers = mapOf(
            "Accept" to "application/vnd.github+json",
            "X-GitHub-Api-Version" to "2022-11-28",
            "User-Agent" to userAgent(currentVersionName)
        )

        val connection = openConnectionWithRedirects(url, headers)
        try {
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return null
            }
            if (code == HttpURLConnection.HTTP_FORBIDDEN) {
                val remaining = connection.getHeaderField("X-RateLimit-Remaining")
                if (remaining == "0") {
                    throw IOException("GitHub API-limiet bereikt. Probeer het later opnieuw.")
                }
            }
            if (code !in 200..299) {
                throw IOException("GitHub antwoordde met foutcode $code.")
            }

            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseReleaseJson(body)
        } finally {
            connection.disconnect()
        }
    }

    suspend fun downloadApk(
        release: GitHubRelease,
        updatesDir: File,
        currentVersionName: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File {
        if (!updatesDir.exists() && !updatesDir.mkdirs()) {
            throw IOException("Kan downloadmap niet aanmaken.")
        }
        cleanupOldApks(updatesDir)

        val fileName = AppVersion.sanitizeApkFileName(release.apkAsset.name)
        val targetFile = File(updatesDir, fileName)
        val tempFile = File(updatesDir, "$fileName.tmp")

        val headers = mapOf(
            "Accept" to "application/octet-stream",
            "User-Agent" to userAgent(currentVersionName)
        )

        val connection = openConnectionWithRedirects(release.apkAsset.downloadUrl, headers)
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("Download mislukt (HTTP $code).")
            }

            val contentLength = connection.contentLengthLong
            val expectedTotal = when {
                contentLength > 0L -> contentLength
                release.apkAsset.sizeBytes > 0L -> release.apkAsset.sizeBytes
                else -> -1L
            }

            var downloaded = 0L
            var lastReportedBytes = 0L
            var lastReportTimeMs = 0L
            onProgress(0L, expectedTotal)

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (downloaded - lastReportedBytes >= 64 * 1024 || now - lastReportTimeMs >= 100L) {
                            lastReportedBytes = downloaded
                            lastReportTimeMs = now
                            onProgress(downloaded, expectedTotal)
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded <= 0L) {
                throw IOException("Gedownloade APK is leeg.")
            }
            if (contentLength > 0L && downloaded != contentLength) {
                throw IOException("Download is onvolledig ($downloaded van $contentLength bytes).")
            }

            onProgress(downloaded, if (expectedTotal > 0L) expectedTotal else downloaded)

            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            return targetFile
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        } finally {
            connection.disconnect()
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun createUnknownSourcesIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )
    }

    fun createInstallApkIntent(context: Context, apkFile: File): Intent {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun parseReleaseJson(jsonText: String): GitHubRelease? {
        val root = JSONObject(jsonText)
        if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) {
            return null
        }

        val tagName = root.optString("tag_name", "").trim()
        if (tagName.isEmpty()) return null

        val title = root.optString("name", "").trim().ifEmpty { tagName }
        val notes = root.optString("body", "").trim()
        val htmlUrl = root.optString("html_url", "").trim()

        val assetsArray = root.optJSONArray("assets") ?: JSONArray()
        val assets = buildList(assetsArray.length()) {
            for (i in 0 until assetsArray.length()) {
                val item = assetsArray.optJSONObject(i) ?: continue
                add(
                    ReleaseAsset(
                        name = item.optString("name", "").trim(),
                        downloadUrl = item.optString("browser_download_url", "").trim(),
                        sizeBytes = item.optLong("size", 0L),
                        contentType = item.optString("content_type", "").trim()
                    )
                )
            }
        }

        val apkAsset = AppVersion.selectApkAsset(assets) ?: return null
        return GitHubRelease(
            tagName = tagName,
            title = title,
            notes = notes,
            htmlUrl = htmlUrl,
            apkAsset = apkAsset
        )
    }

    private fun openConnectionWithRedirects(
        initialUrl: String,
        initialHeaders: Map<String, String>,
        maxRedirects: Int = 5
    ): HttpURLConnection {
        var currentUrl = initialUrl
        var headers = initialHeaders

        repeat(maxRedirects + 1) { redirectCount ->
            val url = URL(currentUrl)
            if (!url.protocol.equals("https", ignoreCase = true)) {
                throw IOException("Alleen HTTPS-verbindingen zijn toegestaan voor updates.")
            }

            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                headers.forEach { (key, value) -> setRequestProperty(key, value) }
            }

            val code = connection.responseCode
            val isRedirect = code == HttpURLConnection.HTTP_MOVED_PERM ||
                    code == HttpURLConnection.HTTP_MOVED_TEMP ||
                    code == HttpURLConnection.HTTP_SEE_OTHER ||
                    code == 307 ||
                    code == 308

            if (!isRedirect) {
                return connection
            }

            val location = connection.getHeaderField("Location")
            connection.disconnect()
            if (location.isNullOrBlank()) {
                throw IOException("Ongeldige redirect zonder doeladres.")
            }
            if (redirectCount >= maxRedirects) {
                throw IOException("Te veel redirects tijdens ophalen van update.")
            }

            currentUrl = URL(url, location).toString()
            headers = headers["User-Agent"]?.let { mapOf("User-Agent" to it) } ?: emptyMap()
        }

        throw IOException("Te veel redirects tijdens ophalen van update.")
    }

    private fun userAgent(currentVersionName: String): String {
        return "CommodorePhoneLabs/$currentVersionName"
    }

    companion object {
        const val DEFAULT_REPO_OWNER = "frankkienl"
        const val DEFAULT_REPO_NAME = "commodore-phone-labs"
        private const val UPDATES_DIR_NAME = "updates"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
    }
}
