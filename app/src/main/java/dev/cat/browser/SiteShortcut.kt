package dev.cat.browser

internal data class SiteShortcut(val name: String, val url: String) {
    companion object {
        const val limit = 12
        val defaults = listOf(
            SiteShortcut("Google", "https://www.google.com/"),
            SiteShortcut("YouTube", "https://www.youtube.com/"),
            SiteShortcut("Wikipedia", "https://www.wikipedia.org/"),
            SiteShortcut("GitHub", "https://github.com/"),
        )

        fun custom(name: String, url: String): SiteShortcut? {
            val title = name.trim()
            if (title.isEmpty() || title.length > 32 || title.any(Char::isISOControl) || url.length > 2048) return null
            return HttpsAddress.fromInput(url)?.let { SiteShortcut(title, it) }
        }
    }
}
