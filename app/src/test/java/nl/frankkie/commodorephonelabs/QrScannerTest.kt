package nl.frankkie.commodorephonelabs

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import nl.frankkie.commodorephonelabs.qr.QrCodeDecoder
import nl.frankkie.commodorephonelabs.qr.QrContentParser
import nl.frankkie.commodorephonelabs.qr.QrHistoryCodec
import nl.frankkie.commodorephonelabs.qr.QrHistoryEntry
import nl.frankkie.commodorephonelabs.qr.QrHistoryFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.time.ZoneId
import java.time.ZonedDateTime

class QrScannerTest {

    @Test
    fun parserDetectsDirectHttpAndHttpsUrls() {
        val httpsResult = QrContentParser.parse("https://commodore.net/phone")
        assertTrue(httpsResult.hasUrl)
        assertEquals(listOf("https://commodore.net/phone"), httpsResult.urls)

        val httpResult = QrContentParser.parse("http://192.168.1.42:8080/status")
        assertTrue(httpResult.hasUrl)
        assertEquals(listOf("http://192.168.1.42:8080/status"), httpResult.urls)
    }

    @Test
    fun parserExtractsEmbeddedUrlsAndStripsTrailingPunctuation() {
        val text =
            "Bezoek https://en.wikipedia.org/wiki/Commodore_(company). Of kijk op www.nos.nl!"
        val result = QrContentParser.parse(text)

        assertTrue(result.hasUrl)
        assertEquals(
            listOf(
                "https://en.wikipedia.org/wiki/Commodore_(company)",
                "https://www.nos.nl"
            ),
            result.urls
        )
    }

    @Test
    fun parserDetectsStandaloneBareDomainAndLocalhost() {
        assertEquals(
            listOf("https://frankkie.nl/test"),
            QrContentParser.extractUrls("frankkie.nl/test")
        )
        assertEquals(
            listOf("http://localhost:3000"),
            QrContentParser.extractUrls("localhost:3000")
        )
        assertEquals(
            listOf("http://192.168.0.10"),
            QrContentParser.extractUrls("192.168.0.10")
        )
    }

    @Test
    fun parserIgnoresPlainTextAndEmails() {
        assertFalse(QrContentParser.parse("Hallo wereld! Dit is gewone tekst.").hasUrl)
        assertFalse(QrContentParser.parse("v1.2.3").hasUrl)
        assertFalse(QrContentParser.parse("frank@example.com").hasUrl)
        assertFalse(QrContentParser.parse("WIFI:T:WPA;S:Commodore;P:secret;;").hasUrl)
    }

    @Test
    fun decoderReadsNormalAndInvertedQrCodes() {
        val payload = "https://github.com/frankkienl/commodore-phone-labs"
        val decoder = QrCodeDecoder()

        val size = 240
        val normalLuma = renderQrToLuma(payload, size, inverted = false)
        assertEquals(payload, decoder.decodeLuma(normalLuma, size, size))

        val invertedLuma = renderQrToLuma(payload, size, inverted = true)
        assertEquals(payload, decoder.decodeLuma(invertedLuma, size, size))
    }

    @Test
    fun extractPackedLumaHandlesRowStridePadding() {
        val width = 4
        val height = 3
        val rowStride = 6
        val padded = byteArrayOf(
            1, 2, 3, 4, 99, 99,
            5, 6, 7, 8, 99, 99,
            9, 10, 11, 12, 99, 99
        )

        val unpacked = QrCodeDecoder.extractPackedLuma(
            buffer = ByteBuffer.wrap(padded),
            width = width,
            height = height,
            rowStride = rowStride,
            pixelStride = 1
        )

        assertEquals(
            listOf<Byte>(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12),
            unpacked.toList()
        )
    }

    @Test
    fun historyCodecRoundTripsSpecialCharactersAndMultipleEntries() {
        val entries = listOf(
            QrHistoryEntry(
                id = "id-1",
                content = "https://example.com/?a=1&b=2",
                scannedAtMillis = 1766420696000L
            ),
            QrHistoryEntry(
                id = "id-2",
                content = "Regel 1\nRegel \"2\" met \\backslash\\ en \ttab & emoji \uD83D\uDE80",
                scannedAtMillis = 1766420700000L
            )
        )

        val encoded = QrHistoryCodec.encode(entries)
        val decoded = QrHistoryCodec.decode(encoded)

        assertEquals(entries, decoded)
    }

    @Test
    fun historyCodecHandlesInvalidInputAndEnforcesMaxSize() {
        assertEquals(emptyList<QrHistoryEntry>(), QrHistoryCodec.decode(null))
        assertEquals(emptyList<QrHistoryEntry>(), QrHistoryCodec.decode(""))
        assertEquals(emptyList<QrHistoryEntry>(), QrHistoryCodec.decode("{kapot"))

        val first = QrHistoryEntry(id = "1", content = "oud", scannedAtMillis = 1000L)
        val second = QrHistoryEntry(id = "2", content = "midden", scannedAtMillis = 2000L)
        val third = QrHistoryEntry(id = "3", content = "nieuw", scannedAtMillis = 3000L)

        var list = QrHistoryCodec.prependEntry(emptyList(), first, maxEntries = 2)
        list = QrHistoryCodec.prependEntry(list, second, maxEntries = 2)
        list = QrHistoryCodec.prependEntry(list, third, maxEntries = 2)

        assertEquals(listOf(third, second), list)
    }

    @Test
    fun historyFormatterFormatsDateAndTime() {
        val zone = ZoneId.of("Europe/Amsterdam")
        val epochMillis = ZonedDateTime.of(2026, 12, 22, 17, 24, 56, 0, zone)
            .toInstant()
            .toEpochMilli()

        assertEquals(
            "22-12-2026 17:24:56",
            QrHistoryFormatter.formatTimestamp(epochMillis, zone)
        )
    }

    private fun renderQrToLuma(text: String, size: Int, inverted: Boolean): ByteArray {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val luma = ByteArray(size * size)
        val dark: Byte = if (inverted) 0xFF.toByte() else 0x00.toByte()
        val light: Byte = if (inverted) 0x00.toByte() else 0xFF.toByte()

        for (y in 0 until size) {
            for (x in 0 until size) {
                luma[y * size + x] = if (matrix.get(x, y)) dark else light
            }
        }
        return luma
    }
}
