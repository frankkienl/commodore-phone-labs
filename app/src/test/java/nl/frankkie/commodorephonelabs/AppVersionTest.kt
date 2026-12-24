package nl.frankkie.commodorephonelabs

import nl.frankkie.commodorephonelabs.updater.AppVersion
import nl.frankkie.commodorephonelabs.updater.ParsedVersion
import nl.frankkie.commodorephonelabs.updater.ReleaseAsset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppVersionTest {

    @Test
    fun parsesReleaseTagsAndLocalVersions() {
        assertEquals(ParsedVersion(listOf(1, 0), 1L), AppVersion.parse("v1.0-build.1"))
        assertEquals(ParsedVersion(listOf(1, 0), 42L), AppVersion.parse("1.0-build.42"))
        assertEquals(ParsedVersion(listOf(1, 2, 3), null), AppVersion.parse("v1.2.3"))
        assertEquals(ParsedVersion(listOf(1, 0), null), AppVersion.parse("1.0"))
        assertNull(AppVersion.parse("not-a-version"))
        assertNull(AppVersion.parse("   "))
    }

    @Test
    fun detectsNewerBuildNumberForSameBaseVersion() {
        assertTrue(AppVersion.isNewer("v1.0-build.2", "1.0-build.1", 1L))
        assertTrue(AppVersion.isNewer("v1.0-build.2", "1.0", 1L))
        assertTrue(AppVersion.isNewer("v1.0-build.10", "1.0-build.9", 9L))
        assertFalse(AppVersion.isNewer("v1.0-build.2", "1.0-build.2", 2L))
        assertFalse(AppVersion.isNewer("v1.0-build.1", "1.0", 1L))
        assertFalse(AppVersion.isNewer("v1.0-build.2", "1.0-build.3", 3L))
    }

    @Test
    fun comparesSemanticVersionSegmentsBeforeBuildNumber() {
        assertTrue(AppVersion.isNewer("v1.1-build.1", "1.0-build.99", 99L))
        assertTrue(AppVersion.isNewer("v1.0.1", "1.0-build.5", 5L))
        assertTrue(AppVersion.isNewer("v2.0", "1.9.9-build.20", 20L))
        assertFalse(AppVersion.isNewer("v1.0-build.99", "1.1-build.1", 1L))
        assertFalse(AppVersion.isNewer("v1.0", "1.0-build.3", 3L))
        assertFalse(AppVersion.isNewer("v1.0.0", "1.0", 1L))
    }

    @Test
    fun ignoresUnparseableRemoteTag() {
        assertFalse(AppVersion.isNewer("nightly", "1.0", 1L))
    }

    @Test
    fun selectsReleaseApkOverOtherAssets() {
        val assets = listOf(
            ReleaseAsset("checksums.txt", "https://example.com/checksums.txt", 120L),
            ReleaseAsset("app-debug.apk", "https://example.com/app-debug.apk", 1000L),
            ReleaseAsset(
                "CommodorePhoneLabs-v1.0-build.2-release.apk",
                "https://example.com/release.apk",
                2000L
            )
        )
        assertEquals(
            "CommodorePhoneLabs-v1.0-build.2-release.apk",
            AppVersion.selectApkAsset(assets)?.name
        )
    }

    @Test
    fun fallsBackToFirstApkIfNoReleaseInName() {
        val assets = listOf(
            ReleaseAsset("notes.md", "https://example.com/notes.md", 50L),
            ReleaseAsset("CommodorePhoneLabs.apk", "https://example.com/app.apk", 1500L)
        )
        assertEquals("CommodorePhoneLabs.apk", AppVersion.selectApkAsset(assets)?.name)
        assertNull(
            AppVersion.selectApkAsset(
                listOf(
                    ReleaseAsset(
                        "notes.md",
                        "https://example.com/notes.md",
                        50L
                    )
                )
            )
        )
    }

    @Test
    fun sanitizesApkFileName() {
        assertEquals("update.apk", AppVersion.sanitizeApkFileName("../evil/update.apk"))
        assertEquals("v1.apk", AppVersion.sanitizeApkFileName("my app/v1"))
        assertEquals("my_app_v1.apk", AppVersion.sanitizeApkFileName("my app v1"))
    }

    @Test
    fun formatsFileSizes() {
        val nlLocale = Locale.forLanguageTag("nl-NL")
        assertEquals("", AppVersion.formatFileSize(0L, nlLocale))
        assertEquals("512 B", AppVersion.formatFileSize(512L, nlLocale))
        assertEquals("2 KB", AppVersion.formatFileSize(2048L, nlLocale))
        assertEquals("2,5 MB", AppVersion.formatFileSize((2.5 * 1024 * 1024).toLong(), nlLocale))
        assertEquals("2.5 MB", AppVersion.formatFileSize((2.5 * 1024 * 1024).toLong(), Locale.US))
    }
}
