package nl.frankkie.commodorephonelabs

import nl.frankkie.commodorephonelabs.browser.DownloadUtils
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class DownloadUtilsTest {

    @Test
    fun extractsQuotedAndUnquotedContentDispositionFileNames() {
        assertEquals(
            "rapport 2026.pdf",
            DownloadUtils.extractFileNameFromContentDisposition(
                """attachment; filename="rapport 2026.pdf""""
            )
        )
        assertEquals(
            "archive.zip",
            DownloadUtils.extractFileNameFromContentDisposition(
                "attachment; filename=archive.zip; size=1234"
            )
        )
    }

    @Test
    fun prioritizesRfc5987EncodedFilename() {
        val header =
            """attachment; filename="fallback.pdf"; filename*=UTF-8''factuur%20caf%C3%A9.pdf"""
        assertEquals(
            "factuur café.pdf",
            DownloadUtils.extractFileNameFromContentDisposition(header)
        )
    }

    @Test
    fun resolvesFileNameFromUrlAndAppendsExtensionFromMimeType() {
        assertEquals(
            "manual.pdf",
            DownloadUtils.resolveFileName(
                url = "https://example.com/files/manual.pdf?token=abc",
                contentDisposition = null,
                mimeType = "application/pdf"
            )
        )
        assertEquals(
            "export.csv",
            DownloadUtils.resolveFileName(
                url = "https://example.com/export?id=42",
                contentDisposition = null,
                mimeType = "text/csv; charset=utf-8"
            )
        )
        assertEquals(
            "download.png",
            DownloadUtils.resolveFileName(
                url = "blob:https://example.com/1234-5678",
                contentDisposition = null,
                mimeType = "image/png"
            )
        )
    }

    @Test
    fun sanitizesPathTraversalAndIllegalCharacters() {
        assertEquals(
            "secret_file_.txt",
            DownloadUtils.sanitizeFileName("../../etc/secret:file?.txt")
        )
        assertEquals(
            "download",
            DownloadUtils.sanitizeFileName("...")
        )
        val longName = "a".repeat(200) + ".pdf"
        val sanitized = DownloadUtils.sanitizeFileName(longName)
        assertTrue(sanitized.length <= 120)
        assertTrue(sanitized.endsWith(".pdf"))
    }

    @Test
    fun parsesBase64AndPlainDataUrls() {
        val base64Parsed = DownloadUtils.parseDataUrl("data:text/plain;base64,SGVsbG8gV29ybGQh")
        assertNotNull(base64Parsed)
        assertEquals("text/plain", base64Parsed!!.mimeType)
        assertArrayEquals(
            "Hello World!".toByteArray(StandardCharsets.UTF_8),
            base64Parsed.bytes
        )

        val plainParsed = DownloadUtils.parseDataUrl("data:text/csv;charset=utf-8,a%2Cb%0A1%2C2")
        assertNotNull(plainParsed)
        assertEquals("text/csv", plainParsed!!.mimeType)
        assertEquals("a,b\n1,2", String(plainParsed.bytes, StandardCharsets.UTF_8))

        assertNull(DownloadUtils.parseDataUrl("https://example.com/file.txt"))
        assertNull(DownloadUtils.parseDataUrl("data:invalid"))
    }

    @Test
    fun formatsFileSizesCleanly() {
        assertEquals("", DownloadUtils.formatFileSize(-1L))
        assertEquals("", DownloadUtils.formatFileSize(0L))
        assertEquals("512 B", DownloadUtils.formatFileSize(512L))
        assertEquals("2 KB", DownloadUtils.formatFileSize(2048L))
        assertEquals("1.5 MB", DownloadUtils.formatFileSize((1.5 * 1024 * 1024).toLong()))
    }
}
