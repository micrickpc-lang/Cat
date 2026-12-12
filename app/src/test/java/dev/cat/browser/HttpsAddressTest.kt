package dev.cat.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpsAddressTest {
    @Test
    fun bareHostsUseHttps() {
        assertEquals("https://example.com", HttpsAddress.fromInput(" example.com "))
        assertEquals("https://example.com:8443/path", HttpsAddress.fromInput("example.com:8443/path"))
        assertEquals("https://[::1]:443/", HttpsAddress.fromInput("[::1]:443/"))
    }

    @Test
    fun absoluteHttpsKeepsPathQueryAndFragment() {
        val url = "https://example.com/dir?q=hello%20world#section"
        assertEquals(url, HttpsAddress.fromInput(url))
        assertTrue(HttpsAddress.permitsNavigation(url))
        assertTrue(HttpsAddress.permitsNavigation("HTTPS://example.com"))
    }

    @Test
    fun explicitNonHttpsAndExternalSchemesAreRejected() {
        val blocked = listOf(
            "http://example.com",
            "HtTp://localhost:8080/",
            "ftp://example.com",
            "javascript:alert(1)",
            "data:123",
            "file:///data/local/tmp/test",
            "content://example.com/something",
            "intent://example.com/#Intent;end",
            "about:config",
        )
        for (url in blocked) {
            assertNull(url, HttpsAddress.fromInput(url))
            assertFalse(url, HttpsAddress.permitsNavigation(url))
        }
    }

    @Test
    fun malformedAndMisleadingAuthoritiesAreRejected() {
        val blocked = listOf(
            "",
            "two words",
            "//example.com",
            "https:example.com",
            "https:///example.com",
            "https://example.com@other.example",
            "https://example.com\\@other.example",
            "https://example.com:",
            "https://example.com:0",
            "https://example.com:65536",
        )
        for (url in blocked) {
            assertNull(url, HttpsAddress.fromInput(url))
            assertFalse(url, HttpsAddress.permitsNavigation(url))
        }
        assertFalse(HttpsAddress.permitsNavigation("example.com"))
    }
}
