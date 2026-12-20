package nl.frankkie.commodorephonelabs.browser

import java.net.URI
import java.net.URLEncoder
import java.util.UUID

data class Favorite(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String
)

data class BrowserTabState(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Start",
    val url: String = "",
    val isHome: Boolean = true,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false
)

object UrlUtils {
    private val schemeRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")
    private val ipv4Regex = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$")
    private val localhostRegex = Regex("^localhost(:\\d+)?(/.*)?$", RegexOption.IGNORE_CASE)

    fun normalizeUrlOrSearch(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        val lower = trimmed.lowercase()
        if (lower.startsWith("about:") || schemeRegex.matches(trimmed)) {
            return trimmed
        }

        if (!trimmed.any { it.isWhitespace() }) {
            if (localhostRegex.matches(trimmed) || ipv4Regex.matches(trimmed)) {
                return "http://$trimmed"
            }
            val hostPart = trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
            if (hostPart.contains('.') && !hostPart.startsWith('.') && !hostPart.endsWith('.')) {
                return "https://$trimmed"
            }
        }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return "https://duckduckgo.com/?q=$encoded"
    }

    fun compactDisplayUrl(url: String): String {
        if (url.isBlank()) return ""
        return try {
            val uri = URI(url)
            val host = uri.host?.removePrefix("www.") ?: return url
            val path = uri.rawPath?.takeIf { it.isNotEmpty() && it != "/" }.orEmpty()
            host + path
        } catch (_: Exception) {
            url.removePrefix("https://")
                .removePrefix("http://")
                .removePrefix("www.")
                .removeSuffix("/")
        }
    }

    fun shortLabelFromUrl(url: String): String {
        if (url.isBlank()) return "Start"
        return try {
            val uri = URI(url)
            uri.host?.removePrefix("www.") ?: url
        } catch (_: Exception) {
            compactDisplayUrl(url).substringBefore('/')
        }
    }
}
