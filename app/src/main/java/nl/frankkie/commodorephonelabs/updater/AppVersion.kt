package nl.frankkie.commodorephonelabs.updater

import java.util.Locale

data class ParsedVersion(
    val coreSegments: List<Int>,
    val buildNumber: Long?
)

object AppVersion {

    private val VERSION_REGEX = Regex(
        pattern = """^v?(\d+(?:\.\d+)*)(?:[-+.]build[.-]?(\d+))?(?:[-+].*)?$""",
        option = RegexOption.IGNORE_CASE
    )

    fun parse(rawVersion: String): ParsedVersion? {
        val trimmed = rawVersion.trim()
        if (trimmed.isEmpty()) return null
        val match = VERSION_REGEX.matchEntire(trimmed) ?: return null
        val core = match.groupValues[1]
            .split('.')
            .map { it.toIntOrNull() ?: return null }
        val build = match.groupValues[2]
            .takeIf { it.isNotEmpty() }
            ?.toLongOrNull()
        return ParsedVersion(coreSegments = core, buildNumber = build)
    }

    fun isNewer(
        remoteTag: String,
        currentVersionName: String,
        currentVersionCode: Long
    ): Boolean {
        val remote = parse(remoteTag) ?: return false
        val local = parse(currentVersionName)

        if (local == null) {
            val remoteBuild = remote.buildNumber ?: return false
            return remoteBuild > currentVersionCode
        }

        val segmentCount = maxOf(remote.coreSegments.size, local.coreSegments.size)
        for (index in 0 until segmentCount) {
            val remotePart = remote.coreSegments.getOrElse(index) { 0 }
            val localPart = local.coreSegments.getOrElse(index) { 0 }
            if (remotePart != localPart) {
                return remotePart > localPart
            }
        }

        val remoteBuild = remote.buildNumber ?: return false
        val localBuild = local.buildNumber ?: currentVersionCode
        return remoteBuild > localBuild
    }

    fun selectApkAsset(assets: List<ReleaseAsset>): ReleaseAsset? {
        val apkAssets = assets.filter { asset ->
            asset.name.endsWith(".apk", ignoreCase = true) && asset.downloadUrl.isNotBlank()
        }
        return apkAssets.firstOrNull { it.name.contains("release", ignoreCase = true) }
            ?: apkAssets.firstOrNull()
    }

    fun sanitizeApkFileName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        val sanitized = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "update.apk" }
        return if (sanitized.endsWith(".apk", ignoreCase = true)) {
            sanitized
        } else {
            "$sanitized.apk"
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytes >= mb -> String.format(Locale.forLanguageTag("nl-NL"), "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.forLanguageTag("nl-NL"), "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
