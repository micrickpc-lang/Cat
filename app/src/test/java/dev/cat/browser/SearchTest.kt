package dev.cat.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class SearchTest {
    @Test
    fun routesAddressesAndSearchQueries() {
        assertEquals(AddressSubmission.Navigate("https://example.org/a?q=1"), parseAddressInput(" example.org/a?q=1 "))
        assertEquals(AddressSubmission.Navigate("https://example.org:8443"), parseAddressInput("example.org:8443"))
        assertEquals(AddressSubmission.Navigate("https://[2001:db8::1]/"), parseAddressInput("[2001:db8::1]/"))
        assertEquals(AddressSubmission.Search("black cats"), parseAddressInput(" black cats "))
        assertEquals(AddressSubmission.Search("site:example.org cats"), parseAddressInput("site:example.org cats"))
        assertEquals(AddressSubmission.Empty, parseAddressInput("  "))
    }

    @Test
    fun doesNotForwardUnsafeOrMalformedAddressesToSearch() {
        for (input in listOf(
            "http://example.org", "HTTP://example.org/private text", "javascript:alert(1)",
            "https://", "https://user:password@example.org/", "ftp://example.org/",
            "//example.org/", "example.org/private path", "https:example.org", "user:password@example.org",
        )) {
            assertEquals(input, AddressSubmission.Rejected, parseAddressInput(input))
        }
    }

    @Test
    fun builtInEnginesUseHttpsAndEncodeTheQueryAsOneValue() {
        val query = "café + & = # 😺"
        val encoded = "caf%C3%A9+%2B+%26+%3D+%23+%F0%9F%98%BA"
        assertEquals(listOf("google", "duckduckgo", "brave", "startpage", "bing", "yahoo", "yandex"),
            SearchEngine.builtIn.map { it.id })
        for (engine in SearchEngine.builtIn) {
            val url = engine.searchUrl(query)
            assertTrue(engine.id, HttpsAddress.permitsNavigation(url))
            assertEquals(engine.id, encoded, URI.create(url).rawQuery.substringAfter('='))
        }
    }

    @Test
    fun validatesCustomHttpsTemplates() {
        assertTrue(SearchEngine.validCustom("Example", "https://example.org/find?lang=en&q={query}"))
        for (template in listOf(
            "https://example.org/find?q=none", "https://{query}.example.org/find?q=a",
            "https://example.org/{query}?q=a", "https://example.org/?{query}=a",
            "https://example.org/?q={query}&other={query}", "https://example.org/?q={query}#fragment",
            "http://example.org/?q={query}", "https://me:secret@example.org/?q={query}",
        )) {
            assertFalse(template, SearchEngine.validCustom("Example", template))
        }
        assertFalse(SearchEngine.validCustom(" ", "https://example.org/?q={query}"))
    }

    @Test
    fun selectsEnginesAndReturnsToGoogleAfterRemovingTheActiveCustomEngine() {
        val custom = SearchEngine("custom-example", "Example", "https://example.org/?q={query}")
        val configuration = SearchConfiguration(custom = listOf(custom))
        assertEquals("google", configuration.selected.id)
        assertEquals("brave", configuration.select("brave").selected.id)
        assertEquals(configuration, configuration.select("missing"))
        assertEquals(custom, configuration.select(custom.id).selected)
        assertEquals(SearchConfiguration(), configuration.select(custom.id).remove(custom.id))
    }
}
