package com.example.ui.share

import android.content.Context
import android.content.Intent

/**
 * Safely extracts all shared text segments and optional subject from Android
 * `ACTION_SEND` and `ACTION_SEND_MULTIPLE` intents, including `ClipData` items,
 * without duplicating entries already read from `Intent.EXTRA_TEXT`.
 */
fun extractSharedPayload(
    intent: Intent?,
    context: Context? = null,
): Pair<List<String>, String?> {
    if (intent == null) return emptyList<String>() to null

    val collected = LinkedHashSet<String>()

    fun addIfNonBlank(raw: CharSequence?) {
        val text = raw?.toString()?.trim()
        if (!text.isNullOrEmpty()) {
            collected += text
        }
    }

    when (intent.action) {
        Intent.ACTION_SEND_MULTIPLE -> {
            intent.getStringArrayListExtra(Intent.EXTRA_TEXT)?.forEach(::addIfNonBlank)
            intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT)?.forEach(::addIfNonBlank)
            addIfNonBlank(intent.getStringExtra(Intent.EXTRA_TEXT))
        }
        else -> {
            addIfNonBlank(intent.getStringExtra(Intent.EXTRA_TEXT))
            addIfNonBlank(intent.getCharSequenceExtra(Intent.EXTRA_TEXT))
        }
    }

    val clipData = intent.clipData
    if (clipData != null) {
        for (index in 0 until clipData.itemCount) {
            val item = clipData.getItemAt(index) ?: continue
            val text = if (context != null) {
                runCatching { item.coerceToText(context) }.getOrNull()
            } else {
                item.text ?: item.htmlText ?: item.uri?.toString()
            }
            addIfNonBlank(text)
        }
    }

    val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    return collected.toList() to sharedSubject
}
