package com.example.core

data class ParsedShareLink(
    val rawUrl: String,
    val normalized: NormalizedUrl,
    val title: String,
    val titleWasInferred: Boolean,
)

data class ParsedShareBatch(
    val links: List<ParsedShareLink>,
    val suggestedGroupName: String?,
)

private val SHARE_URL_REGEX = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
private val SHARE_TRAILING_PUNCTUATION = setOf('.', ',', ';', '!', '?', ':')
private val SHARE_LEADING_BULLET_REGEX = Regex("""^(?:[-*•·]+|\d+[.)])\s+""")
private val SHARE_EDGE_SEPARATORS_REGEX = Regex("""^[\s:\-–—|•*]+|[\s:\-–—|•*]+$""")
private val SHARE_MULTI_SPACE_REGEX = Regex("""\s+""")

/**
 * Pure JVM parser for Android Share Intent payloads supporting both single-link
 * (`ACTION_SEND`) and multi-link (`ACTION_SEND` multiline blocks or `ACTION_SEND_MULTIPLE`)
 * shares from browsers and other apps.
 *
 * Strictly zero `android.*` imports.
 */
fun parseSharedLinks(
    sharedTexts: List<String>,
    sharedSubject: String?,
    trackingParams: List<String>,
): ParsedShareBatch {
    val nonBlankBlocks = sharedTexts.filter { it.isNotBlank() }
    if (nonBlankBlocks.isEmpty()) {
        return ParsedShareBatch(links = emptyList(), suggestedGroupName = null)
    }

    val dedupedByCanonical = LinkedHashMap<String, ParsedShareLink>()

    for (block in nonBlankBlocks) {
        val lines = block.lines()
        var pendingTitleLine: String? = null

        for (rawLine in lines) {
            val trimmedLine = rawLine.trim()
            if (trimmedLine.isEmpty()) {
                pendingTitleLine = null
                continue
            }

            val matches = SHARE_URL_REGEX.findAll(rawLine).toList()
            if (matches.isEmpty()) {
                val cleanedLineTitle = cleanTitleCandidate(trimmedLine)
                if (cleanedLineTitle.isNotEmpty()) {
                    pendingTitleLine = cleanedLineTitle
                }
                continue
            }

            var cursor = 0
            val singleUrlOnLine = matches.size == 1

            for (match in matches) {
                val rawUrl = stripShareTrailingPunctuation(match.value)
                val normalized = if (rawUrl.isNotBlank()) {
                    runCatching {
                        UrlNormalizer.normalizeUrl(rawUrl, trackingParams)
                    }.getOrNull()
                } else {
                    null
                }

                val prefixSegment = if (match.range.first > cursor) {
                    cleanTitleCandidate(rawLine.substring(cursor, match.range.first))
                } else {
                    ""
                }

                val suffixSegment = if (singleUrlOnLine && match.range.last + 1 < rawLine.length) {
                    cleanTitleCandidate(rawLine.substring(match.range.last + 1))
                } else {
                    ""
                }

                cursor = match.range.last + 1

                if (normalized == null) continue

                val (resolvedTitle, titleWasInferred) = when {
                    prefixSegment.isNotEmpty() -> prefixSegment to false
                    !pendingTitleLine.isNullOrEmpty() -> {
                        val consumed = pendingTitleLine
                        pendingTitleLine = null
                        consumed to false
                    }
                    suffixSegment.isNotEmpty() -> suffixSegment to false
                    else -> UrlNormalizer.inferTitleFromUrl(normalized) to true
                }

                val candidate = ParsedShareLink(
                    rawUrl = rawUrl,
                    normalized = normalized,
                    title = resolvedTitle,
                    titleWasInferred = titleWasInferred,
                )

                val existing = dedupedByCanonical[normalized.canonicalUrl]
                if (existing == null) {
                    dedupedByCanonical[normalized.canonicalUrl] = candidate
                } else if (existing.titleWasInferred && !candidate.titleWasInferred) {
                    dedupedByCanonical[normalized.canonicalUrl] = existing.copy(
                        title = candidate.title,
                        titleWasInferred = false,
                    )
                }
            }

            pendingTitleLine = null
        }
    }

    val collected = dedupedByCanonical.values.toList()
    if (collected.isEmpty()) {
        return ParsedShareBatch(links = emptyList(), suggestedGroupName = null)
    }

    // Preserve exact single-link title priority: sharedSubject > residual text > inferTitleFromUrl
    if (collected.size == 1) {
        val single = collected.first()
        val combinedText = nonBlankBlocks.joinToString("\n")
        val extracted = UrlNormalizer.extractUrlFromText(combinedText)

        val subjectCandidate = sharedSubject?.trim().orEmpty()
        val subjectIsDistinctFromUrl = subjectCandidate.isNotEmpty() &&
            !SHARE_URL_REGEX.matches(subjectCandidate) &&
            !subjectCandidate.equals(single.rawUrl, ignoreCase = true) &&
            !subjectCandidate.equals(single.normalized.url, ignoreCase = true) &&
            !subjectCandidate.equals(single.normalized.canonicalUrl, ignoreCase = true)

        val residualCandidate = extracted?.residualText?.trim().orEmpty()

        val (resolvedTitle, titleWasInferred) = when {
            subjectIsDistinctFromUrl -> subjectCandidate.take(100).trim() to false
            residualCandidate.isNotEmpty() -> residualCandidate to false
            !single.titleWasInferred -> single.title to false
            else -> UrlNormalizer.inferTitleFromUrl(single.normalized) to true
        }

        return ParsedShareBatch(
            links = listOf(
                single.copy(
                    title = resolvedTitle,
                    titleWasInferred = titleWasInferred,
                ),
            ),
            suggestedGroupName = null,
        )
    }

    // Multi-link batch: use non-URL sharedSubject as suggestedGroupName
    val subjectCandidate = sharedSubject?.trim().orEmpty()
    val suggestedGroupName = if (
        subjectCandidate.isNotEmpty() &&
        !SHARE_URL_REGEX.containsMatchIn(subjectCandidate)
    ) {
        subjectCandidate.take(80).trim().ifEmpty { null }
    } else {
        null
    }

    return ParsedShareBatch(
        links = collected,
        suggestedGroupName = suggestedGroupName,
    )
}

/**
 * Extracts the first web URL (http/https) from a single shared text payload.
 * Delegates to [parseSharedLinks] to keep single-link and multi-link parsing unified.
 */
fun parseSharedLink(
    sharedText: String?,
    sharedSubject: String?,
    trackingParams: List<String>,
): ParsedShareLink? = parseSharedLinks(
    sharedTexts = listOfNotNull(sharedText),
    sharedSubject = sharedSubject,
    trackingParams = trackingParams,
).links.firstOrNull()

private fun stripShareTrailingPunctuation(candidate: String): String {
    var result = candidate
    while (result.isNotEmpty()) {
        val last = result.last()
        when {
            last in SHARE_TRAILING_PUNCTUATION -> {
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

private fun cleanTitleCandidate(raw: String): String = raw
    .replace(SHARE_MULTI_SPACE_REGEX, " ")
    .trim()
    .replace(SHARE_LEADING_BULLET_REGEX, "")
    .replace(SHARE_EDGE_SEPARATORS_REGEX, "")
    .trim()
    .take(100)
    .trim()
