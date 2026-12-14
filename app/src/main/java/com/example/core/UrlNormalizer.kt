package com.example.core

import com.google.common.net.InternetDomainName
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class NormalizedUrl(
    val url: String,
    val canonicalUrl: String,
    val domain: String,
    val subdomain: String,
    val domainWithoutSuffix: String?,
    val isIpOrLocal: Boolean,
    val pathSegments: List<String>,
)

data class ExtractedUrlResult(
    val url: String,
    val residualText: String,
)

object UrlNormalizer {
    private val schemePrefixRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
    private val urlExtractRegex = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val trailingPunctuationChars = setOf('.', ',', ';', '!', '?', ':')
    private val trailingResidualSeparators = Regex("""[\s:\-–—|]+$""")
    private val leadingResidualSeparators = Regex("""^[\s:\-–—|]+""")
    private val multiWhitespaceRegex = Regex("""\s+""")
    private val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val trailingSlashesRegex = Regex("""/+$""")
    private val titleSeparatorRegex = Regex("""[-_]+""")

    fun extractUrlFromText(rawText: String): ExtractedUrlResult? {
        val match = urlExtractRegex.find(rawText) ?: return null
        val fullMatched = match.value
        val cleanedUrl = stripTrailingUrlPunctuation(fullMatched)
        if (cleanedUrl.isBlank()) return null

        val residualRaw = rawText.removeRange(match.range)
        val residualCollapsed = residualRaw
            .replace(multiWhitespaceRegex, " ")
            .trim()
            .replace(trailingResidualSeparators, "")
            .replace(leadingResidualSeparators, "")
            .trim()
            .take(100)
            .trim()

        return ExtractedUrlResult(
            url = cleanedUrl,
            residualText = residualCollapsed,
        )
    }

    fun normalizeUrl(rawUrl: String, trackingParams: List<String>): NormalizedUrl {
        val trimmed = rawUrl.trim()
        require(trimmed.isNotEmpty()) { "URL cannot be blank" }

        val withScheme = if (schemePrefixRegex.containsMatchIn(trimmed)) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val uri = parseLenientUri(withScheme)
        val scheme = (uri.scheme ?: "").lowercase(Locale.ROOT)
        require(scheme == "http" || scheme == "https") {
            "Unsupported URL scheme: $scheme"
        }

        val rawHost = uri.host ?: throw IllegalArgumentException("Missing URL host: $rawUrl")
        val host = rawHost.lowercase(Locale.ROOT)
        require(host.isNotEmpty()) { "Empty URL host: $rawUrl" }

        val port = uri.port
        val isDefaultPort = (scheme == "http" && port == 80) || (scheme == "https" && port == 443)
        val portSegment = if (port != -1 && !isDefaultPort) ":$port" else ""
        val origin = "$scheme://$host$portSegment"

        val rawPath = uri.rawPath ?: ""
        val originalPathForHref = if (rawPath.isEmpty()) "/" else rawPath
        val normalizedPath = when {
            rawPath.isEmpty() || rawPath == "/" -> "/"
            else -> rawPath.replace(trailingSlashesRegex, "").ifEmpty { "/" }
        }

        val pathSegments = normalizedPath
            .split('/')
            .filter { it.isNotEmpty() }

        val rawQuery = uri.rawQuery
        val normalizedSearch = normalizeQueryString(rawQuery, trackingParams)
        val originalSearch = if (!rawQuery.isNullOrEmpty()) "?$rawQuery" else ""

        val rawFragment = uri.rawFragment
        val normalizedHash = if (!rawFragment.isNullOrEmpty()) "#$rawFragment" else ""
        val originalHash = when {
            rawFragment == null -> ""
            rawFragment.isEmpty() -> "#"
            else -> "#$rawFragment"
        }

        val canonicalUrl = "$origin$normalizedPath$normalizedSearch$normalizedHash"
        val normalizedHref = "$origin$originalPathForHref$originalSearch$originalHash"

        val psl = extractDomainAndSubdomain(host)

        return NormalizedUrl(
            url = normalizedHref,
            canonicalUrl = canonicalUrl,
            domain = psl.domain,
            subdomain = psl.subdomain,
            domainWithoutSuffix = psl.domainWithoutSuffix,
            isIpOrLocal = psl.isIpOrLocal,
            pathSegments = pathSegments,
        )
    }

    fun inferTitleFromUrl(normalized: NormalizedUrl): String {
        val lastSegment = normalized.pathSegments.lastOrNull { it.isNotBlank() }
        if (lastSegment != null) {
            val decoded = safeDecodePathSegment(lastSegment)
                .replace(titleSeparatorRegex, " ")
                .replace(multiWhitespaceRegex, " ")
                .trim()
            if (decoded.isNotEmpty()) {
                return "${capitalizeFirst(decoded)} — ${normalized.domain}"
            }
        }
        return capitalizeFirst(normalized.domain)
    }

    internal fun safeDecodePathSegment(segment: String): String =
        runCatching {
            URLDecoder.decode(segment.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrDefault(segment)

    private fun stripTrailingUrlPunctuation(candidate: String): String {
        var result = candidate
        while (result.isNotEmpty()) {
            val last = result.last()
            when {
                last in trailingPunctuationChars -> {
                    result = result.dropLast(1)
                }
                last == ')' && result.count { it == ')' } > result.count { it == '(' } -> {
                    result = result.dropLast(1)
                }
                last == ']' && result.count { it == ']' } > result.count { it == '[' } -> {
                    result = result.dropLast(1)
                }
                else -> break
            }
        }
        return result
    }

    private fun parseLenientUri(input: String): URI {
        return try {
            URI(input)
        } catch (_: Exception) {
            val encodedSpaces = input.replace(" ", "%20")
            URI(encodedSpaces)
        }
    }

    private fun normalizeQueryString(rawQuery: String?, trackingParams: List<String>): String {
        if (rawQuery.isNullOrEmpty()) return ""

        val prefixPatterns = trackingParams
            .filter { it.endsWith("*") }
            .map { it.dropLast(1).lowercase(Locale.ROOT) }
        val exactPatterns = trackingParams
            .filterNot { it.endsWith("*") }
            .map { it.lowercase(Locale.ROOT) }
            .toSet()

        val kept = mutableListOf<Pair<String, String>>()
        for (part in rawQuery.split('&')) {
            if (part.isEmpty()) continue
            val eqIdx = part.indexOf('=')
            val rawKey = if (eqIdx >= 0) part.substring(0, eqIdx) else part
            val rawVal = if (eqIdx >= 0) part.substring(eqIdx + 1) else ""

            val key = safeFormDecode(rawKey)
            val value = safeFormDecode(rawVal)
            val keyLower = key.lowercase(Locale.ROOT)

            val isTracking = keyLower in exactPatterns ||
                prefixPatterns.any { prefix -> keyLower.startsWith(prefix) }
            if (!isTracking) {
                kept += key to value
            }
        }

        if (kept.isEmpty()) return ""

        kept.sortWith(compareBy<Pair<String, String>>({ it.first }, { it.second }))
        val encoded = kept.joinToString("&") { (k, v) ->
            "${formEncode(k)}=${formEncode(v)}"
        }
        return "?$encoded"
    }

    private fun safeFormDecode(raw: String): String =
        runCatching { URLDecoder.decode(raw, StandardCharsets.UTF_8.name()) }.getOrDefault(raw)

    private fun formEncode(raw: String): String =
        URLEncoder.encode(raw, StandardCharsets.UTF_8.name()).replace("%7E", "~")

    private data class PslExtraction(
        val domain: String,
        val subdomain: String,
        val domainWithoutSuffix: String?,
        val isIpOrLocal: Boolean,
    )

    private fun extractDomainAndSubdomain(hostLower: String): PslExtraction {
        if (hostLower == "localhost" || hostLower.contains(':') || ipv4Regex.matches(hostLower)) {
            return PslExtraction(
                domain = hostLower,
                subdomain = "@",
                domainWithoutSuffix = null,
                isIpOrLocal = true,
            )
        }

        if (!InternetDomainName.isValid(hostLower)) {
            return PslExtraction(
                domain = hostLower,
                subdomain = "@",
                domainWithoutSuffix = null,
                isIpOrLocal = true,
            )
        }

        val idn = InternetDomainName.from(hostLower)
        val registrySuffix = idn.registrySuffix()
        // Use ICANN registry suffix only (equivalent to tldts { allowPrivateDomains: false })
        if (!idn.isUnderRegistrySuffix() || registrySuffix == null) {
            val baseLabel = if (registrySuffix != null) {
                val suffixParts = registrySuffix.parts()
                val allParts = idn.parts()
                if (allParts.size > suffixParts.size) {
                    allParts.dropLast(suffixParts.size).joinToString(".")
                } else {
                    allParts.firstOrNull()
                }
            } else {
                null
            }
            return PslExtraction(
                domain = hostLower,
                subdomain = "@",
                domainWithoutSuffix = baseLabel,
                isIpOrLocal = registrySuffix == null,
            )
        }

        val topDomain = idn.topDomainUnderRegistrySuffix()
        val topDomainParts = topDomain.parts()
        val suffixParts = registrySuffix.parts()
        val domainWithoutSuffix = topDomainParts
            .dropLast(suffixParts.size)
            .joinToString(".")
            .lowercase(Locale.ROOT)

        val allParts = idn.parts()
        val rawSubdomain = allParts
            .dropLast(topDomainParts.size)
            .joinToString(".")
            .lowercase(Locale.ROOT)

        // Special case: www.<publicSuffix> (e.g. www.gov.br, www.co.uk)
        if (domainWithoutSuffix == "www" && rawSubdomain.isEmpty()) {
            val publicSuffixStr = registrySuffix.toString().lowercase(Locale.ROOT)
            return PslExtraction(
                domain = publicSuffixStr,
                subdomain = "@",
                domainWithoutSuffix = null,
                isIpOrLocal = false,
            )
        }

        val cleanedSubdomain = when {
            rawSubdomain == "www" -> ""
            rawSubdomain.startsWith("www.") -> rawSubdomain.removePrefix("www.")
            else -> rawSubdomain
        }

        return PslExtraction(
            domain = topDomain.toString().lowercase(Locale.ROOT),
            subdomain = cleanedSubdomain.ifEmpty { "@" },
            domainWithoutSuffix = domainWithoutSuffix.ifEmpty { null },
            isIpOrLocal = false,
        )
    }

    private fun capitalizeFirst(value: String): String {
        if (value.isEmpty()) return value
        return value.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
        }
    }
}
