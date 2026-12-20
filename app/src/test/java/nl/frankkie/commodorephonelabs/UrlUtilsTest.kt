package nl.frankkie.commodorephonelabs

import nl.frankkie.commodorephonelabs.browser.UrlUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlUtilsTest {

    @Test
    fun blankInputReturnsNull() {
        assertNull(UrlUtils.normalizeUrlOrSearch("   "))
    }

    @Test
    fun preservesExplicitHttpAndHttps() {
        assertEquals("https://example.com", UrlUtils.normalizeUrlOrSearch("https://example.com"))
        assertEquals("http://example.com/test", UrlUtils.normalizeUrlOrSearch("http://example.com/test"))
    }

    @Test
    fun addsHttpsToBareDomains() {
        assertEquals("https://nos.nl", UrlUtils.normalizeUrlOrSearch("nos.nl"))
        assertEquals("https://nl.wikipedia.org/wiki/Android", UrlUtils.normalizeUrlOrSearch("nl.wikipedia.org/wiki/Android"))
    }

    @Test
    fun addsHttpToLocalhostAndIpAddresses() {
        assertEquals("http://localhost:8080", UrlUtils.normalizeUrlOrSearch("localhost:8080"))
        assertEquals("http://192.168.1.1/admin", UrlUtils.normalizeUrlOrSearch("192.168.1.1/admin"))
    }

    @Test
    fun convertsSearchTermsToSearchUrl() {
        assertEquals(
            "https://duckduckgo.com/?q=minimal+browser+android",
            UrlUtils.normalizeUrlOrSearch("minimal browser android")
        )
        assertEquals(
            "https://duckduckgo.com/?q=weerbericht",
            UrlUtils.normalizeUrlOrSearch("weerbericht")
        )
    }

    @Test
    fun compactDisplayStripsSchemeAndWww() {
        assertEquals("example.com/news", UrlUtils.compactDisplayUrl("https://www.example.com/news"))
        assertEquals("nos.nl", UrlUtils.compactDisplayUrl("https://nos.nl/"))
    }
}
