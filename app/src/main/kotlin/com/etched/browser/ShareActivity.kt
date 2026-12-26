// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.etched.browser.browser.BgExecutors
import com.etched.browser.browser.ParsedSharePayload
import com.etched.browser.browser.ShareIntentParser
import com.etched.browser.coreui.screens.ShareSheetScreen
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.UrlParser

/**
 * Lightweight translucent sheet for `ACTION_SEND` (text/plain) intents.
 * `ACTION_VIEW` stays on [MainActivity].
 */
class ShareActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (intent?.action != Intent.ACTION_SEND) {
            finish()
            return
        }

        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        val parsed = ShareIntentParser.parse(sharedText, sharedSubject)
        if (parsed is ParsedSharePayload.Unsupported) {
            Toast.makeText(this, "Can't open shared item", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val appContainer = (application as EtchedApp).container
        val settings = appContainer.settingsStore.state.value
        val targetUrl = when (parsed) {
            is ParsedSharePayload.WebUrl -> parsed.url
            is ParsedSharePayload.SearchQuery -> {
                val engine = SearchEngine.resolve(
                    settings.searchEngineId,
                    settings.customSearchName,
                    settings.customSearchUrlTemplate,
                    settings.customSuggestUrlTemplate,
                )
                (UrlParser.classify(
                    parsed.query,
                    engine = engine,
                    source = com.etched.browser.engineapi.InputSource.SHARE_IN,
                ) as? com.etched.browser.engineapi.UrlClassification.Search)?.searchUrl ?: parsed.query
            }
            ParsedSharePayload.Unsupported -> ""
        }
        val title = when (parsed) {
            is ParsedSharePayload.WebUrl -> parsed.title ?: UrlParser.displayHost(parsed.url)
            is ParsedSharePayload.SearchQuery -> parsed.query
            ParsedSharePayload.Unsupported -> ""
        }

        setContent {
            val currentSettings by appContainer.settingsStore.state.collectAsState()
            val syncState by appContainer.syncManager.uiState.collectAsState()
            val peer = if (syncState.enabled) syncState.devices.firstOrNull() else null
            ShareSheetScreen(
                settings = currentSettings,
                title = title,
                targetUrl = targetUrl,
                canSaveBookmark = parsed is ParsedSharePayload.WebUrl,
                peerDeviceName = peer?.name,
                onOpenInEtched = {
                    launchInEtched(targetUrl, isPrivate = false)
                    finish()
                },
                onOpenPrivate = {
                    launchInEtched(targetUrl, isPrivate = true)
                    finish()
                },
                onSaveBookmark = {
                    val pid = currentSettings.activeProfileId.ifBlank { DEFAULT_PROFILE_ID }
                    BgExecutors.io.execute {
                        appContainer.placesDb.addBookmark(pid, targetUrl, title)
                    }
                    Toast.makeText(this@ShareActivity, "Bookmark saved", Toast.LENGTH_SHORT).show()
                    finish()
                },
                onSendToPeer = {
                    if (peer != null) {
                        appContainer.syncManager.sendTabToDevice(peer.deviceId, targetUrl, title)
                        Toast.makeText(this@ShareActivity, "Sent to ${peer.name}", Toast.LENGTH_SHORT).show()
                    }
                    finish()
                },
                onDismiss = { finish() },
            )
        }
    }

    private fun launchInEtched(url: String, isPrivate: Boolean) {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                action = "${packageName}.ACTION_OPEN_SHARED"
                putExtra(EXTRA_SHARED_URL, url)
                putExtra(EXTRA_SHARED_PRIVATE, isPrivate)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
        )
    }

    companion object {
        const val EXTRA_SHARED_URL = "com.etched.browser.extra.SHARED_URL"
        const val EXTRA_SHARED_PRIVATE = "com.etched.browser.extra.SHARED_PRIVATE"
    }
}
