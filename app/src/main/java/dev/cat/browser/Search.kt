package dev.cat.browser

import java.net.URI
import java.net.URLEncoder

internal data class SearchEngine(val id: String, val name: String, val template: String) {
    fun searchUrl(query: String): String = template.replace(QUERY, URLEncoder.encode(query, "UTF-8"))

    companion object {
        const val QUERY = "{query}"
        val builtIn = listOf(
            SearchEngine("google", "Google", "https://www.google.com/search?q={query}"),
            SearchEngine("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q={query}"),
            SearchEngine("brave", "Brave Search", "https://search.brave.com/search?q={query}"),
            SearchEngine("startpage", "Startpage", "https://www.startpage.com/sp/search?query={query}"),
            SearchEngine("bing", "Bing", "https://www.bing.com/search?q={query}"),
            SearchEngine("yahoo", "Yahoo", "https://search.yahoo.com/search?p={query}"),
            SearchEngine("yandex", "Yandex", "https://yandex.com/search/?text={query}"),
        )
        val default: SearchEngine = builtIn.first()

        fun validCustom(name: String, template: String): Boolean {
            if (name.length !in 1..60 || name.isBlank() || name.any(Char::isISOControl) ||
                template.length > 2048 || template.indexOf(QUERY) == -1 ||
                template.indexOf(QUERY) != template.lastIndexOf(QUERY)) return false
            val marker = "catQueryPlaceholderValue"
            if (marker in template) return false
            val sample = template.replace(QUERY, marker)
            if (!HttpsAddress.permitsNavigation(sample)) return false
            val uri = URI.create(sample)
            return uri.rawFragment == null && uri.rawQuery?.split('&')?.any { parameter ->
                val separator = parameter.indexOf('=')
                separator > 0 && marker in parameter.substring(separator + 1)
            } == true && marker !in uri.rawAuthority && marker !in uri.rawPath
        }
    }
}

internal data class SearchConfiguration(
    val selectedId: String = SearchEngine.default.id,
    val custom: List<SearchEngine> = emptyList(),
) {
    val engines: List<SearchEngine> get() = SearchEngine.builtIn + custom
    val selected: SearchEngine get() = engines.find { it.id == selectedId } ?: SearchEngine.default

    fun select(id: String): SearchConfiguration = if (engines.any { it.id == id }) copy(selectedId = id) else this

    fun remove(id: String): SearchConfiguration = copy(
        selectedId = if (selectedId == id) SearchEngine.default.id else selectedId,
        custom = custom.filterNot { it.id == id },
    )
}

internal sealed interface AddressSubmission {
    data class Navigate(val url: String) : AddressSubmission
    data class Search(val query: String) : AddressSubmission
    data object Rejected : AddressSubmission
    data object Empty : AddressSubmission
}

private val reservedSchemes = setOf("http", "https", "ftp", "file", "data", "javascript", "about",
    "intent", "content", "view-source", "chrome", "resource", "blob", "ws", "wss", "mailto", "tel")

internal fun parseAddressInput(input: String): AddressSubmission {
    val text = input.trim()
    if (text.isEmpty()) return AddressSubmission.Empty

    val first = text.takeWhile { !it.isWhitespace() }
    val head = first.substringBefore('/').substringBefore('?').substringBefore('#')
    val scheme = first.substringBefore(':', "").lowercase()
    val explicit = "://" in first || scheme in reservedSchemes
    val credentials = ':' in head.substringBefore('@') && '@' in head
    val host = head.substringBefore(':').removeSuffix(".")
    val looksLikeAddress = head.startsWith('[') || host.equals("localhost", true) ||
        ('.' in host && !host.startsWith('.') && (host.any(Char::isLetter) || host.count { it == '.' } == 3))
    if (explicit || credentials || first.startsWith("//") || (looksLikeAddress && (first == text || first != head))) {
        return HttpsAddress.fromInput(text)?.let(AddressSubmission::Navigate) ?: AddressSubmission.Rejected
    }
    return AddressSubmission.Search(text)
}
