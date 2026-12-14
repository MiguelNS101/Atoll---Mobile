package com.example.core

import java.text.Normalizer
import java.util.Locale

data class CategorizationResult(
    val folderPath: String,
    val matchedCategoryId: String?,
    val tags: List<String>,
)

object SmartCategorizer {
    private val nonTagCharsRegex = Regex("""[^\p{L}\p{N}_-]+""")
    private val trimHyphensRegex = Regex("""^-+|-+$""")
    private val nonTokenCharsRegex = Regex("""[^\p{L}\p{N}]+""")
    private val whitespaceRegex = Regex("""\s+""")
    private val hasUnicodeLetterRegex = Regex("""\p{L}""")

    fun normalizeTag(raw: String): String {
        val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        return nfc
            .replace(nonTagCharsRegex, "-")
            .replace(trimHyphensRegex, "")
    }

    fun tokenizeText(raw: String): List<String> {
        val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .replace(nonTokenCharsRegex, " ")
            .trim()
        if (nfc.isEmpty()) return emptyList()
        return nfc.split(whitespaceRegex)
    }

    fun categorizeBookmark(
        normalizedUrl: NormalizedUrl,
        title: String,
        rules: SmartRulesConfig,
        currentFolderPath: String? = null,
        existingTags: List<String> = emptyList(),
    ): CategorizationResult {
        val stopWords = buildSet {
            rules.stopWords.pt.forEach { add(nfcLower(it)) }
            rules.stopWords.en.forEach { add(nfcLower(it)) }
            rules.stopWords.technical.forEach { add(nfcLower(it)) }
        }

        val decodedPath = normalizedUrl.pathSegments.joinToString(" ") { segment ->
            UrlNormalizer.safeDecodePathSegment(segment)
        }
        val combinedText = "$title $decodedPath"
        val tokens = tokenizeText(combinedText)
        val tokenSet = tokens.toSet()

        val domain = normalizedUrl.domain.lowercase(Locale.ROOT)
        val fullHost = if (normalizedUrl.subdomain != "@") {
            "${normalizedUrl.subdomain.lowercase(Locale.ROOT)}.$domain"
        } else {
            domain
        }

        // Layer 1: Domain precedence first, then keyword fallback
        val matchedCategory = rules.categories.firstOrNull { category ->
            category.domains.any { targetRaw ->
                val target = targetRaw.lowercase(Locale.ROOT)
                domain == target ||
                    domain.endsWith(".$target") ||
                    fullHost == target ||
                    fullHost.endsWith(".$target")
            }
        } ?: rules.categories.firstOrNull { category ->
            category.keywords.any { kw ->
                nfcLower(kw) in tokenSet
            }
        }

        // Custom folder preservation: never overwrite a non-empty folder different from defaultFolder ("Geral")
        val trimmedCurrentFolder = currentFolderPath?.trim().orEmpty()
        val resolvedFolderPath = if (
            trimmedCurrentFolder.isNotEmpty() && trimmedCurrentFolder != rules.defaultFolder
        ) {
            trimmedCurrentFolder
        } else {
            matchedCategory?.folderName ?: rules.defaultFolder
        }

        // Layer 2: Dynamic tags in exact deterministic order
        val dynamicTags = mutableListOf<String>()

        // 1. Domain base (domainWithoutSuffix via PSL, non-IP, length >= 3)
        val domainBase = normalizedUrl.domainWithoutSuffix
            ?.takeIf { !normalizedUrl.isIpOrLocal }
            ?.let { normalizeTag(it) }
        if (!domainBase.isNullOrEmpty() && domainBase.length >= 3) {
            dynamicTags += domainBase
        }

        // 2. Relevant subdomain (excluding "@" and "www", normalized length >= 2)
        if (normalizedUrl.subdomain != "@" && !normalizedUrl.subdomain.equals("www", ignoreCase = true)) {
            val subTag = normalizeTag(normalizedUrl.subdomain)
            if (subTag.length >= 2) {
                dynamicTags += subTag
            }
        }

        // 3. Folder tag (last segment of resolvedFolderPath, excluding "geral")
        val lastFolderSegment = resolvedFolderPath
            .split('/')
            .map { it.trim() }
            .lastOrNull { it.isNotEmpty() }
        if (lastFolderSegment != null) {
            val folderTag = normalizeTag(lastFolderSegment)
            val defaultFolderNormalized = normalizeTag(rules.defaultFolder)
            if (
                folderTag.isNotEmpty() &&
                folderTag != defaultFolderNormalized &&
                folderTag.length in rules.limits.minFolderTagLength..rules.limits.maxFolderTagLength
            ) {
                dynamicTags += folderTag
            }
        }

        // 4. Up to maxDynamicKeywords (3) unique keywords from "${title} ${decodedPath}"
        val selectedKeywords = LinkedHashSet<String>()
        for (token in tokens) {
            if (selectedKeywords.size >= rules.limits.maxDynamicKeywords) break
            if (token.length !in rules.limits.minKeywordLength..rules.limits.maxKeywordLength) continue
            if (!hasUnicodeLetterRegex.containsMatchIn(token)) continue
            if (token in stopWords) continue
            val normalizedToken = normalizeTag(token)
            if (normalizedToken.isEmpty()) continue
            selectedKeywords.add(normalizedToken)
        }
        dynamicTags.addAll(selectedKeywords)

        // Final merge with strict cap of maxTagsPerBookmark (8), preserving first occurrence order
        val finalTags = LinkedHashSet<String>()
        val candidates = buildList {
            addAll(existingTags)
            matchedCategory?.let { addAll(it.baseTags) }
            addAll(dynamicTags)
        }
        for (candidate in candidates) {
            if (finalTags.size >= rules.limits.maxTagsPerBookmark) break
            val normalized = normalizeTag(candidate)
            if (normalized.isNotEmpty()) {
                finalTags.add(normalized)
            }
        }

        return CategorizationResult(
            folderPath = resolvedFolderPath,
            matchedCategoryId = matchedCategory?.id,
            tags = finalTags.toList(),
        )
    }

    private fun nfcLower(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFC).lowercase(Locale.ROOT)
}
