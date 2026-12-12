package dev.cat.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SiteIconsTest {
    @Test
    fun sendsOnlyTheConventionalSameOriginPath() {
        assertEquals("https://example.net:8443/favicon.ico",
            SiteIcons.addressFor("https://example.net:8443/private?session=value#fragment"))
    }

    @Test
    fun rejectsNonHttpsAndCredentials() {
        assertNull(SiteIcons.addressFor("http://example.net/"))
        assertNull(SiteIcons.addressFor("https://user@example.net/"))
        assertNull(SiteIcons.addressFor("data:image/png;base64,abc"))
    }
}
