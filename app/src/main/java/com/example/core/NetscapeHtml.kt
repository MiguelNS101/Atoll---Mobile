package com.example.core

import java.util.Locale

data class NetscapeParseResult(
    val bookmarks: List<Bookmark>,
    val skipped: Int,
)

object NetscapeHtml {
    private val tokenRegex = Regex(
        pattern = """<(?:(H3)\b([^>]*)>(.*?)</H3>|(A)\b([^>]*)>(.*?)</A>|(DL)\b[^>]*>|(/DL)\s*>)""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    private val attrRegex = Regex(
        pattern = """([a-zA-Z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val entityRegex = Regex("""&(?:#x([0-9a-fA-F]+)|#(\d+)|([a-zA-Z]+));""")
    private val httpSchemeRegex = Regex("""^https?://""", RegexOption.IGNORE_CASE)
    private val multiSpaceRegex = Regex("""\s+""")

    private val blockedSchemes = listOf(
        "javascript:",
        "chrome:",
        "edge:",
        "about:",
        "place:",
        "data:",
        "file:",
        "vbscript:",
        "mailto:",
        "tel:",
        "blob:",
        "chrome-extension:",
        "moz-extension:",
    )

    private val rootWrapperFolderNames = setOf(
        "bookmarks",
        "bookmarks bar",
        "bookmarks toolbar",
        "bookmarks menu",
        "other bookmarks",
        "mobile bookmarks",
        "favorites",
        "favorites bar",
        "barra de favoritos",
        "outros favoritos",
        "menu de favoritos",
        "favoritos",
    )

    private sealed interface PendingFolder {
        data class Named(val name: String) : PendingFolder
        data object Ignored : PendingFolder
    }

    fun parseNetscapeHtml(
        html: String,
        rules: SmartRulesConfig,
        nowMs: Long,
    ): NetscapeParseResult {
        val bookmarks = mutableListOf<Bookmark>()
        var skipped = 0

        val dlStack = ArrayDeque<String?>()
        var pendingFolder: PendingFolder? = null

        for (match in tokenRegex.findAll(html)) {
            when {
                match.groups[1] != null -> {
                    // <H3 attrs>name</H3>
                    val attrs = parseAttributes(match.groups[2]?.value.orEmpty())
                    val rawName = decodeHtmlEntities(match.groups[3]?.value.orEmpty())
                        .replace(multiSpaceRegex, " ")
                        .trim()

                    val isAtRootLevel = dlStack.none { it != null }
                    val isToolbarAttr =
                        attrs["personal_toolbar_folder"].equals("true", ignoreCase = true) ||
                            attrs["unfiled_bookmarks_folder"].equals("true", ignoreCase = true)
                    val isGenericWrapperName = rawName.lowercase(Locale.ROOT) in rootWrapperFolderNames

                    pendingFolder = if (rawName.isEmpty() || (isAtRootLevel && (isToolbarAttr || isGenericWrapperName))) {
                        PendingFolder.Ignored
                    } else {
                        PendingFolder.Named(sanitizeFolderSegment(rawName))
                    }
                }

                match.groups[4] != null -> {
                    // <A attrs>title</A>
                    val attrs = parseAttributes(match.groups[5]?.value.orEmpty())
                    val rawHref = decodeHtmlEntities(attrs["href"].orEmpty()).trim()
                    val hrefLower = rawHref.lowercase(Locale.ROOT)

                    if (
                        rawHref.isEmpty() ||
                        blockedSchemes.any { hrefLower.startsWith(it) } ||
                        !httpSchemeRegex.containsMatchIn(rawHref)
                    ) {
                        skipped += 1
                        continue
                    }

                    val normalized = runCatching {
                        UrlNormalizer.normalizeUrl(rawHref, rules.trackingParams)
                    }.getOrNull()

                    if (normalized == null) {
                        skipped += 1
                        continue
                    }

                    val rawTitle = decodeHtmlEntities(match.groups[6]?.value.orEmpty())
                        .replace(multiSpaceRegex, " ")
                        .trim()
                    val resolvedTitle = rawTitle.ifEmpty {
                        UrlNormalizer.inferTitleFromUrl(normalized)
                    }

                    val addDateSeconds = attrs["add_date"]?.trim()?.toLongOrNull()
                    val createdAt = if (addDateSeconds != null && addDateSeconds >= 0L) {
                        addDateSeconds * 1000L
                    } else {
                        nowMs
                    }

                    val htmlFolderPath = dlStack
                        .filterNotNull()
                        .filter { it.isNotBlank() }
                        .joinToString("/")
                        .ifEmpty { rules.defaultFolder }

                    val categorized = SmartCategorizer.categorizeBookmark(
                        normalizedUrl = normalized,
                        title = resolvedTitle,
                        rules = rules,
                        currentFolderPath = htmlFolderPath,
                    )

                    bookmarks += Bookmark(
                        id = generateUuidV7(createdAt),
                        url = normalized.url,
                        canonicalUrl = normalized.canonicalUrl,
                        title = resolvedTitle,
                        domain = normalized.domain,
                        subdomain = normalized.subdomain,
                        // Always preserve the folder hierarchy parsed from HTML (including root "Geral")
                        folderPath = htmlFolderPath,
                        tags = categorized.tags,
                        notes = "",
                        faviconUrl = null,
                        isFavorite = false,
                        aiCategorized = categorized.matchedCategoryId != null || categorized.tags.isNotEmpty(),
                        createdAt = createdAt,
                        updatedAt = createdAt,
                        deletedAt = null,
                    )
                }

                match.groups[7] != null -> {
                    // <DL>
                    when (val pending = pendingFolder) {
                        is PendingFolder.Named -> dlStack.addLast(pending.name)
                        PendingFolder.Ignored, null -> dlStack.addLast(null)
                    }
                    pendingFolder = null
                }

                match.groups[8] != null -> {
                    // </DL>
                    if (dlStack.isNotEmpty()) {
                        dlStack.removeLast()
                    }
                    pendingFolder = null
                }
            }
        }

        return NetscapeParseResult(
            bookmarks = bookmarks,
            skipped = skipped,
        )
    }

    private class ExportNode {
        val subfolders = sortedMapOf<String, ExportNode>()
        val links = mutableListOf<Bookmark>()
    }

    fun exportNetscapeHtml(
        bookmarks: List<Bookmark>,
        defaultFolder: String = "Geral",
    ): String {
        val root = ExportNode()
        val active = bookmarks.filter { it.deletedAt == null }

        for (bookmark in active) {
            val cleanedPath = bookmark.folderPath.trim()
            if (cleanedPath.isEmpty() || cleanedPath == defaultFolder) {
                root.links += bookmark
            } else {
                val segments = cleanedPath
                    .split('/')
                    .map { sanitizeFolderSegment(it) }
                    .filter { it.isNotEmpty() }
                if (segments.isEmpty()) {
                    root.links += bookmark
                } else {
                    var current = root
                    for (seg in segments) {
                        current = current.subfolders.getOrPut(seg) { ExportNode() }
                    }
                    current.links += bookmark
                }
            }
        }

        val sb = StringBuilder()
        sb.appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        sb.appendLine("<!-- This is an automatically generated file. -->")
        sb.appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        sb.appendLine("<TITLE>Bookmarks</TITLE>")
        sb.appendLine("<H1>Bookmarks</H1>")
        sb.appendLine("<DL><p>")
        writeNode(sb, root, indent = "    ")
        sb.appendLine("</DL><p>")
        return sb.toString()
    }

    private fun writeNode(sb: StringBuilder, node: ExportNode, indent: String) {
        for ((folderName, child) in node.subfolders) {
            sb.appendLine("$indent<DT><H3>${escapeHtml(folderName)}</H3>")
            sb.appendLine("$indent<DL><p>")
            writeNode(sb, child, indent = "$indent    ")
            sb.appendLine("$indent</DL><p>")
        }

        val sortedLinks = node.links.sortedWith(
            compareBy<Bookmark>({ it.canonicalUrl }, { it.title }, { it.createdAt }),
        )
        for (link in sortedLinks) {
            val addDateSec = (link.createdAt / 1000L).coerceAtLeast(0L)
            sb.appendLine(
                "$indent<DT><A HREF=\"${escapeHtml(link.canonicalUrl)}\" ADD_DATE=\"$addDateSec\">${escapeHtml(link.title)}</A>",
            )
        }
    }

    internal fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        return entityRegex.replace(input) { match ->
            val hexGroup = match.groups[1]?.value
            val decGroup = match.groups[2]?.value
            val namedGroup = match.groups[3]?.value

            when {
                hexGroup != null -> {
                    val codePoint = hexGroup.toIntOrNull(16)
                    if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                        String(Character.toChars(codePoint))
                    } else {
                        match.value
                    }
                }
                decGroup != null -> {
                    val codePoint = decGroup.toIntOrNull(10)
                    if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                        String(Character.toChars(codePoint))
                    } else {
                        match.value
                    }
                }
                namedGroup != null -> {
                    when (namedGroup.lowercase(Locale.ROOT)) {
                        "amp" -> "&"
                        "lt" -> "<"
                        "gt" -> ">"
                        "quot" -> "\""
                        "apos" -> "'"
                        "nbsp" -> "\u00A0"
                        else -> match.value
                    }
                }
                else -> match.value
            }
        }
    }

    private fun escapeHtml(input: String): String =
        buildString(input.length) {
            for (ch in input) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    else -> append(ch)
                }
            }
        }

    private fun parseAttributes(rawAttrs: String): Map<String, String> {
        if (rawAttrs.isBlank()) return emptyMap()
        val result = HashMap<String, String>()
        for (m in attrRegex.findAll(rawAttrs)) {
            val key = m.groups[1]?.value?.lowercase(Locale.ROOT) ?: continue
            val value = m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value ?: ""
            result[key] = value
        }
        return result
    }

    private fun sanitizeFolderSegment(raw: String): String =
        raw.replace("/", " - ")
            .replace(multiSpaceRegex, " ")
            .trim()
}
