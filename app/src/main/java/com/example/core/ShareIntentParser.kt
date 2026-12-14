package com.example.core

data class ParsedShareLink(
    val rawUrl: String,
    val normalized: NormalizedUrl,
    val title: String,
    val titleWasInferred: Boolean,
)

/**
 * Pure JVM parser for Android Share Intent payloads (EXTRA_TEXT + EXTRA_SUBJECT).
 * Extracts the first web URL (http/https), normalizes it via [UrlNormalizer], and resolves
 * the display title using deterministic priority:
 * 1. Explicit non-URL subject ([sharedSubject]) -> titleWasInferred = false
 * 2. Sanitized residual text around the URL -> titleWasInferred = false
 * 3. Inferred title from URL path/domain -> titleWasInferred = true
 */
fun parseSharedLink(
    sharedText: String?,
    sharedSubject: String?,
    trackingParams: List<String>,
): ParsedShareLink? {
    val rawText = sharedText.orEmpty()
    if (rawText.isBlank()) return null

    val extracted = UrlNormalizer.extractUrlFromText(rawText) ?: return null
    val normalized = runCatching {
        UrlNormalizer.normalizeUrl(extracted.url, trackingParams)
    }.getOrNull() ?: return null

    val subjectCandidate = sharedSubject?.trim().orEmpty()
    val subjectIsDistinctFromUrl = subjectCandidate.isNotEmpty() &&
        !subjectCandidate.equals(extracted.url, ignoreCase = true) &&
        !subjectCandidate.equals(normalized.url, ignoreCase = true) &&
        !subjectCandidate.equals(normalized.canonicalUrl, ignoreCase = true)

    val residualCandidate = extracted.residualText.trim()

    val (resolvedTitle, titleWasInferred) = when {
        subjectIsDistinctFromUrl -> subjectCandidate to false
        residualCandidate.isNotEmpty() -> residualCandidate to false
        else -> UrlNormalizer.inferTitleFromUrl(normalized) to true
    }

    return ParsedShareLink(
        rawUrl = extracted.url,
        normalized = normalized,
        title = resolvedTitle,
        titleWasInferred = titleWasInferred,
    )
}
