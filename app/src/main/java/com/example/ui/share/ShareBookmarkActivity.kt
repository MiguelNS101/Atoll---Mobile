package com.example.ui.share

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.example.AtollApp
import com.example.core.parseSharedLink
import com.example.data.repository.SaveBookmarkInput
import com.example.data.repository.SaveBookmarkStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Invisible zero-UI Share Target ("Salvar Favorito") that captures shared links
 * directly into Room + sync_outbox without stealing focus from the calling app.
 */
class ShareBookmarkActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT)
        val sharedSubject = intent?.getStringExtra(Intent.EXTRA_SUBJECT)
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

                    val parsed = parseSharedLink(
                        sharedText = sharedText,
                        sharedSubject = sharedSubject,
                        trackingParams = container.smartRules.trackingParams,
                    )

                    if (parsed == null) {
                        if (terminalChrome) {
                            "[>_ ATOLL] NENHUM LINK DETECTADO"
                        } else {
                            "Atoll • Nenhum link encontrado"
                        }
                    } else {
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
