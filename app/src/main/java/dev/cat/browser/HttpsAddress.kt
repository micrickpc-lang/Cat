package dev.cat.browser

import java.net.URI
import java.net.URISyntaxException

internal object HttpsAddress {
    private val scheme = Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE)
    private val hostWithPort = Regex("^(?:localhost|[^/?#:@]+\\.[^/?#:@]+):[0-9]+(?:[/?#]|$)", RegexOption.IGNORE_CASE)

    fun fromInput(input: String): String? {
        val trimmed = input.trim()
        val hasScheme = scheme.containsMatchIn(trimmed) && !hostWithPort.containsMatchIn(trimmed)
        val candidate = if (hasScheme) trimmed else "https://$trimmed"
        return parse(candidate)?.toASCIIString()
    }

    fun permitsNavigation(url: String): Boolean = parse(url) != null

    private fun parse(url: String): URI? {
        val uri = try {
            URI(url)
        } catch (_: URISyntaxException) {
            return null
        }
        return uri.takeIf {
            it.scheme.equals("https", ignoreCase = true) && it.host != null &&
                it.rawUserInfo == null && !it.rawAuthority.endsWith(':') &&
                (it.port == -1 || it.port in 1..65535)
        }
    }
}
