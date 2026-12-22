package nl.frankkie.commodorephonelabs.qr

import java.net.URI

data class ParsedQrContent(
    val rawText: String,
    val urls: List<String>
) {
    val primaryUrl: String?
        get() = urls.firstOrNull()

    val hasUrl: Boolean
        get() = urls.isNotEmpty()
}

object QrContentParser {

    // Matches explicit http(s):// URLs or www.<domain> URLs embedded in text.
    private val embeddedUrlRegex = Regex(
        pattern = """(?i)(?:https?://[^\s<>"'`]+|(?<![@\w/])www\.[a-z0-9-]+(?:\.[a-z0-9-]+)+(?::\d+)?(?:/[^\s<>"'`]*)?)"""
    )

    // Matches a standalone bare domain like "example.com" or "nos.nl/nieuws".
    private val bareDomainRegex = Regex(
        pattern = """(?i)^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,}(?::\d{1,5})?(?:/[^\s]*)?$"""
    )

    private val ipv4UrlRegex = Regex(
        pattern = """^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?::\d{1,5})?(?:/[^\s]*)?$"""
    )

    private val localhostUrlRegex = Regex(
        pattern = """(?i)^localhost(?::\d{1,5})?(?:/[^\s]*)?$"""
    )

    fun parse(rawText: String): ParsedQrContent {
        return ParsedQrContent(
            rawText = rawText,
            urls = extractUrls(rawText)
        )
    }

    fun extractUrls(text: String): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()

        val found = LinkedHashSet<String>()

        for (match in embeddedUrlRegex.findAll(trimmed)) {
            val cleaned = trimTrailingPunctuation(match.value)
            val normalized = normalizeMatchedUrl(cleaned)
            if (normalized != null) {
                found.add(normalized)
            }
        }

        // If no explicit http(s):// or www. URL was found, check if the entire content is a bare URL.
        if (found.isEmpty() && !trimmed.any { it.isWhitespace() } && !trimmed.contains('@')) {
            val candidate = trimTrailingPunctuation(trimmed)
            when {
                localhostUrlRegex.matches(candidate) -> {
                    normalizeMatchedUrl("http://$candidate")?.let { found.add(it) }
                }

                isValidIpv4Url(candidate) -> {
                    normalizeMatchedUrl("http://$candidate")?.let { found.add(it) }
                }

                bareDomainRegex.matches(candidate) -> {
                    normalizeMatchedUrl("https://$candidate")?.let { found.add(it) }
                }
            }
        }

        return found.toList()
    }

    private fun isValidIpv4Url(candidate: String): Boolean {
        val match = ipv4UrlRegex.matchEntire(candidate) ?: return false
        for (i in 1..4) {
            val octet = match.groupValues[i].toIntOrNull() ?: return false
            if (octet !in 0..255) return false
        }
        return true
    }

    private fun normalizeMatchedUrl(raw: String): String? {
        if (raw.isBlank()) return null
        val withScheme = if (raw.startsWith("http://", ignoreCase = true) ||
            raw.startsWith("https://", ignoreCase = true)
        ) {
            raw
        } else {
            "https://$raw"
        }

        return try {
            val uri = URI(withScheme)
            val scheme = uri.scheme?.lowercase()
            if ((scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()) {
                withScheme
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun trimTrailingPunctuation(url: String): String {
        var result = url
        while (result.isNotEmpty()) {
            val last = result.last()
            val shouldTrim = when (last) {
                '.', ',', ';', ':', '!', '?', '\'', '"', '>' -> true
                ')' -> result.count { it == ')' } > result.count { it == '(' }
                ']' -> result.count { it == ']' } > result.count { it == '[' }
                '}' -> result.count { it == '}' } > result.count { it == '{' }
                else -> false
            }
            if (shouldTrim) {
                result = result.dropLast(1)
            } else {
                break
            }
        }
        return result
    }
}
