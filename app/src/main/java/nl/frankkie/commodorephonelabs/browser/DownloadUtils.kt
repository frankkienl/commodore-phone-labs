package nl.frankkie.commodorephonelabs.browser

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale

data class ParsedDataUrl(
    val mimeType: String,
    val bytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParsedDataUrl) return false
        return mimeType == other.mimeType && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = mimeType.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

object DownloadUtils {
    private const val DEFAULT_FILE_NAME = "download"
    private const val MAX_FILE_NAME_LENGTH = 120

    private val rfc5987FilenameRegex = Regex(
        """filename\*\s*=\s*(?:(?:"([^"]+)")|([^;\s]+))""",
        RegexOption.IGNORE_CASE
    )
    private val quotedFilenameRegex = Regex(
        """filename\s*=\s*"([^"]+)"""",
        RegexOption.IGNORE_CASE
    )
    private val unquotedFilenameRegex = Regex(
        """filename\s*=\s*([^;\s]+)""",
        RegexOption.IGNORE_CASE
    )
    private val illegalCharsRegex = Regex("""[\\/:*?"<>|\p{Cntrl}]""")

    private val commonMimeToExtension = mapOf(
        "application/pdf" to "pdf",
        "application/zip" to "zip",
        "application/x-zip-compressed" to "zip",
        "application/gzip" to "gz",
        "application/x-tar" to "tar",
        "application/x-7z-compressed" to "7z",
        "application/vnd.rar" to "rar",
        "application/vnd.android.package-archive" to "apk",
        "application/json" to "json",
        "application/xml" to "xml",
        "text/plain" to "txt",
        "text/html" to "html",
        "text/css" to "css",
        "text/csv" to "csv",
        "text/javascript" to "js",
        "application/javascript" to "js",
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/gif" to "gif",
        "image/webp" to "webp",
        "image/svg+xml" to "svg",
        "audio/mpeg" to "mp3",
        "audio/ogg" to "ogg",
        "audio/wav" to "wav",
        "video/mp4" to "mp4",
        "video/webm" to "webm",
        "application/msword" to "doc",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.ms-excel" to "xls",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.ms-powerpoint" to "ppt",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx"
    )

    fun extractFileNameFromContentDisposition(contentDisposition: String?): String? {
        if (contentDisposition.isNullOrBlank()) return null

        val rfcMatch = rfc5987FilenameRegex.find(contentDisposition)
        if (rfcMatch != null) {
            val rawValue = rfcMatch.groupValues[1].ifEmpty { rfcMatch.groupValues[2] }
            val decoded = decodeRfc5987Value(rawValue)
            if (!decoded.isNullOrBlank()) return decoded
        }

        val quotedMatch = quotedFilenameRegex.find(contentDisposition)
        if (quotedMatch != null) {
            val candidate = quotedMatch.groupValues[1].trim()
            if (candidate.isNotEmpty()) return candidate
        }

        val unquotedMatch = unquotedFilenameRegex.find(contentDisposition)
        if (unquotedMatch != null) {
            val candidate = unquotedMatch.groupValues[1].trim().trim('"')
            if (candidate.isNotEmpty()) return candidate
        }

        return null
    }

    private fun decodeRfc5987Value(raw: String): String? {
        val cleaned = raw.trim().trim('"')
        val firstQuote = cleaned.indexOf('\'')
        val secondQuote = if (firstQuote >= 0) cleaned.indexOf('\'', firstQuote + 1) else -1
        val charsetName = if (firstQuote > 0) cleaned.substring(0, firstQuote) else "UTF-8"
        val encodedPart = if (secondQuote >= 0) cleaned.substring(secondQuote + 1) else cleaned
        return try {
            URLDecoder.decode(encodedPart, charsetName.ifBlank { "UTF-8" })
        } catch (_: Exception) {
            try {
                URLDecoder.decode(encodedPart, StandardCharsets.UTF_8.name())
            } catch (_: Exception) {
                encodedPart
            }
        }
    }

    fun extractFileNameFromUrl(url: String): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.US)
        if (lower.startsWith("data:") || lower.startsWith("blob:")) {
            return null
        }

        val path = try {
            URI(trimmed).rawPath
        } catch (_: Exception) {
            trimmed.substringAfter("://", trimmed)
                .substringAfter('/', "")
                .substringBefore('?')
                .substringBefore('#')
        } ?: return null

        val segment = path.trimEnd('/').substringAfterLast('/').trim()
        if (segment.isEmpty()) return null

        return try {
            URLDecoder.decode(segment, StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            segment
        }
    }

    fun sanitizeFileName(rawName: String?): String {
        if (rawName.isNullOrBlank()) return DEFAULT_FILE_NAME
        // Strip any directory prefix before sanitizing
        val base = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()

        var sanitized = illegalCharsRegex.replace(base, "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('.')

        if (sanitized.isEmpty() || sanitized == "." || sanitized == "..") {
            return DEFAULT_FILE_NAME
        }

        if (sanitized.length > MAX_FILE_NAME_LENGTH) {
            val dotIndex = sanitized.lastIndexOf('.')
            sanitized =
                if (dotIndex in 1 until sanitized.length - 1 && sanitized.length - dotIndex <= 10) {
                    val ext = sanitized.substring(dotIndex)
                    val stemMax = (MAX_FILE_NAME_LENGTH - ext.length).coerceAtLeast(1)
                    sanitized.substring(0, stemMax).trimEnd('.', ' ') + ext
                } else {
                    sanitized.substring(0, MAX_FILE_NAME_LENGTH).trimEnd('.', ' ')
                }
        }

        return sanitized.ifBlank { DEFAULT_FILE_NAME }
    }

    fun normalizeMimeType(mimeType: String?): String? {
        if (mimeType.isNullOrBlank()) return null
        val cleaned = mimeType.substringBefore(';').trim().lowercase(Locale.US)
        return cleaned.takeIf { it.contains('/') }
    }

    fun extensionForMimeType(
        mimeType: String?,
        platformLookup: ((String) -> String?)? = null
    ): String? {
        val normalized = normalizeMimeType(mimeType) ?: return null
        if (normalized == "application/octet-stream" || normalized == "binary/octet-stream") {
            return null
        }
        commonMimeToExtension[normalized]?.let { return it }
        return platformLookup?.invoke(normalized)
            ?.trim()
            ?.trimStart('.')
            ?.lowercase(Locale.US)
            ?.takeIf { it.isNotEmpty() && it.length <= 10 }
    }

    fun resolveFileName(
        url: String,
        contentDisposition: String? = null,
        mimeType: String? = null,
        platformExtensionLookup: ((String) -> String?)? = null
    ): String {
        val fromHeader = extractFileNameFromContentDisposition(contentDisposition)
        val fromUrl = if (fromHeader.isNullOrBlank()) extractFileNameFromUrl(url) else null
        val candidate = sanitizeFileName(fromHeader ?: fromUrl)

        val hasExtension = hasLikelyFileExtension(candidate)
        if (!hasExtension) {
            val ext = extensionForMimeType(mimeType, platformExtensionLookup)
            if (!ext.isNullOrBlank()) {
                return sanitizeFileName("$candidate.$ext")
            }
        }
        return candidate
    }

    private fun hasLikelyFileExtension(fileName: String): Boolean {
        val dotIndex = fileName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex >= fileName.length - 1) return false
        val ext = fileName.substring(dotIndex + 1)
        return ext.length in 1..10 && ext.all { it.isLetterOrDigit() }
    }

    fun parseDataUrl(dataUrl: String): ParsedDataUrl? {
        if (!dataUrl.startsWith("data:", ignoreCase = true)) return null
        val commaIndex = dataUrl.indexOf(',')
        if (commaIndex < 5) return null

        val header = dataUrl.substring(5, commaIndex)
        val payload = dataUrl.substring(commaIndex + 1)

        val parts = header.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        val isBase64 = parts.any { it.equals("base64", ignoreCase = true) }
        val mimePart =
            parts.firstOrNull { !it.equals("base64", ignoreCase = true) && !it.contains('=') }
        val mimeType = normalizeMimeType(mimePart) ?: "application/octet-stream"

        val bytes = try {
            if (isBase64) {
                Base64.getMimeDecoder().decode(payload)
            } else {
                URLDecoder.decode(payload, StandardCharsets.UTF_8.name())
                    .toByteArray(StandardCharsets.UTF_8)
            }
        } catch (_: Exception) {
            return null
        }

        return ParsedDataUrl(mimeType = mimeType, bytes = bytes)
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.1f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
