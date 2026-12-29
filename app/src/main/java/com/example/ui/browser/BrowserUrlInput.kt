package com.example.ui.browser

import java.net.URLEncoder

private val DOMAIN_WITH_TLD_REGEX = Regex(
    """^[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)*\.[A-Za-z]{2,}(?::\d{1,5})?(?:[/?#].*)?$""",
)

private val LOCALHOST_OR_IPV4_REGEX = Regex(
    """^(?:localhost|\d{1,3}(?:\.\d{1,3}){3})(?::\d{1,5})?(?:[/?#].*)?$""",
    RegexOption.IGNORE_CASE,
)

private val EXPLICIT_SCHEME_REGEX = Regex("""^[A-Za-z][A-Za-z0-9+.-]*:""")

/**
 * Pure JVM resolver for the internal Island Browser address bar.
 *
 * - Preserves explicit `http://` and `https://` URLs.
 * - Converts bare hostnames/domains (e.g. `github.com`, `docs.rs/tokio`) to `https://...`.
 * - Converts `localhost` / IPv4 addresses (e.g. `192.168.1.10:8080`) to `http://...`.
 * - Turns free-text search queries (e.g. `receita bolo`) into a DuckDuckGo search URL.
 */
fun resolveBrowserInputToUrl(rawInput: String): String {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return ""

    if (trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("http://", ignoreCase = true)
    ) {
        return trimmed
    }

    val hasWhitespace = trimmed.any { it.isWhitespace() }
    if (!hasWhitespace) {
        if (LOCALHOST_OR_IPV4_REGEX.matches(trimmed)) {
            return "http://$trimmed"
        }
        if (!EXPLICIT_SCHEME_REGEX.containsMatchIn(trimmed) && DOMAIN_WITH_TLD_REGEX.matches(trimmed)) {
            return "https://$trimmed"
        }
    }

    val encoded = URLEncoder.encode(trimmed, "UTF-8")
    return "https://duckduckgo.com/?q=$encoded"
}

/**
 * Extracts a compact display host for tab pills and address bar summaries.
 */
fun extractCompactHost(url: String): String {
    val withoutScheme = url
        .trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .removePrefix("www.")
    return withoutScheme
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
        .ifBlank { url.trim() }
}
