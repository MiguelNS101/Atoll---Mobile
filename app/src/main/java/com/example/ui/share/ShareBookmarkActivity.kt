package com.example.ui.share

import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.example.AtollApp
import com.example.core.parseSharedLinks
import com.example.data.repository.SaveBookmarkInput
import com.example.data.repository.SaveBookmarkStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Invisible zero-UI Share Target ("Salvar Favorito") that captures one or multiple
 * shared links directly into Room + sync_outbox without stealing focus from the calling app.
 */
class ShareBookmarkActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val (sharedTexts, sharedSubject) = extractSharedPayload(intent, applicationContext)
        val container = (application as AtollApp).container

        lifecycleScope.launch {
            try {
                val toastMessage = withContext(Dispatchers.IO) {
                    val themeId = container.localSettings.selectedThemeId.first()
                    val themes = container.themeRegistry.loadThemes(applicationContext)
                    val terminalChrome = container.themeRegistry
                        .resolveTheme(themes, themeId)
                        .chrome
                        .terminalChrome

                    val batch = parseSharedLinks(
                        sharedTexts = sharedTexts,
                        sharedSubject = sharedSubject,
                        trackingParams = container.smartRules.trackingParams,
                    )

                    when (batch.links.size) {
                        0 -> if (terminalChrome) {
                            "[>_ ATOLL] NENHUM LINK DETECTADO"
                        } else {
                            "Atoll • Nenhum link encontrado"
                        }

                        1 -> {
                            val parsed = batch.links.first()
                            val result = container.saveBookmarkUseCase(
                                input = SaveBookmarkInput(
                                    url = parsed.rawUrl,
                                    title = if (parsed.titleWasInferred) null else parsed.title,
                                ),
                            )
                            val bm = result.bookmark
                            when (result.status) {
                                SaveBookmarkStatus.CREATED -> if (terminalChrome) {
                                    "[>_ ATOLL] SALVO // ${bm.domain} (${bm.folderPath})"
                                } else {
                                    "Atoll • Salvo em ${bm.folderPath} (${bm.domain})"
                                }

                                SaveBookmarkStatus.MERGED -> if (terminalChrome) {
                                    "[>_ ATOLL] MESCLADO // ${bm.domain}"
                                } else {
                                    "Atoll • Atualizado em ${bm.folderPath} (${bm.domain})"
                                }
                            }
                        }

                        else -> {
                            var createdCount = 0
                            var mergedCount = 0
                            for (link in batch.links) {
                                val result = container.saveBookmarkUseCase(
                                    input = SaveBookmarkInput(
                                        url = link.rawUrl,
                                        title = if (link.titleWasInferred) null else link.title,
                                    ),
                                )
                                when (result.status) {
                                    SaveBookmarkStatus.CREATED -> createdCount++
                                    SaveBookmarkStatus.MERGED -> mergedCount++
                                }
                            }
                            formatBatchBookmarkToast(
                                createdCount = createdCount,
                                mergedCount = mergedCount,
                                terminalChrome = terminalChrome,
                            )
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    Toast.makeText(applicationContext, toastMessage, Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        applicationContext,
                        "Atoll • Não foi possível salvar o link",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            } finally {
                finishWithoutAnimation()
            }
        }
    }

    private fun finishWithoutAnimation() {
        finish()
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}

private fun formatBatchBookmarkToast(
    createdCount: Int,
    mergedCount: Int,
    terminalChrome: Boolean,
): String = when {
    createdCount > 0 && mergedCount == 0 -> if (terminalChrome) {
        "[>_ ATOLL] $createdCount LINKS SALVOS"
    } else {
        "Atoll • $createdCount links salvos"
    }

    createdCount == 0 && mergedCount > 0 -> if (terminalChrome) {
        "[>_ ATOLL] $mergedCount LINKS MESCLADOS"
    } else {
        "Atoll • $mergedCount links atualizados"
    }

    else -> if (terminalChrome) {
        "[>_ ATOLL] $createdCount SALVOS // $mergedCount MESCLADOS"
    } else {
        "Atoll • $createdCount links salvos ($mergedCount atualizados)"
    }
}
