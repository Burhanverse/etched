// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (com.etched.browser.engineapi.WindowPrivacyPolicy.shouldRejectTouch(
                securityPromptActive = true,
                flags = ev.flags,
                sdkInt = Build.VERSION.SDK_INT,
            )
        ) {
            return false
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.decorView.filterTouchesWhenObscured = true

        if (SafeIntentAccess.action(intent) != Intent.ACTION_SEND) {
            finish()
            return
        }

        val sharedText = SafeIntentAccess.getStringExtra(intent, Intent.EXTRA_TEXT)
        val sharedSubject = SafeIntentAccess.getStringExtra(intent, Intent.EXTRA_SUBJECT)
        val parsed = ShareIntentParser.parse(sharedText, sharedSubject)
        if (parsed is ParsedSharePayload.Unsupported) {
            finish()
            return
        }

        val appContainer = (application as EtchedApp).container
        appContainer.devicePrivacyGuard.install(application)
        appContainer.devicePrivacyGuard.refreshScreenGuard(this)
        val settings = appContainer.settingsStore.state.value
        val resolveTargetUrl: (Boolean) -> String = { isPrivate ->
            when (parsed) {
                is ParsedSharePayload.WebUrl -> parsed.url
                is ParsedSharePayload.SearchQuery -> {
                    val engine = settings.resolveSearchEngine(isPrivate)
                    (UrlParser.classify(
                        parsed.query,
                        engine = engine,
                        source = com.etched.browser.engineapi.InputSource.SHARE_IN,
                    ) as? com.etched.browser.engineapi.UrlClassification.Search)?.searchUrl ?: parsed.query
                }
                ParsedSharePayload.Unsupported -> ""
            }
        }
        val targetUrl = resolveTargetUrl(false)
        val privateTargetUrl = resolveTargetUrl(true)
        val title = when (parsed) {
            is ParsedSharePayload.WebUrl -> parsed.title ?: UrlParser.displayHost(parsed.url)
            is ParsedSharePayload.SearchQuery -> parsed.query
            ParsedSharePayload.Unsupported -> ""
        }

        setContent {
            val currentSettings by appContainer.settingsStore.state.collectAsStateWithLifecycle()
            val lockState by appContainer.profileLockController.state.collectAsStateWithLifecycle()
            val activePid = currentSettings.activeProfileId.ifBlank { DEFAULT_PROFILE_ID }
            val activeLocked = lockState.isLocked(activePid)
            val zenState = if (appContainer.isZenSyncConfigured) {
                appContainer.zenSyncManager.state.collectAsStateWithLifecycle().value
            } else {
                null
            }
            val peer = if (!activeLocked && zenState?.signedIn == true) {
                zenState.sendTabDevices.firstOrNull()
            } else {
                null
            }
            ShareSheetScreen(
                settings = currentSettings,
                title = title,
                targetUrl = targetUrl,
                canSaveBookmark = !activeLocked && parsed is ParsedSharePayload.WebUrl,
                peerDeviceName = peer?.name,
                onOpenInEtched = {
                    launchInEtched(targetUrl, isPrivate = false)
                    finish()
                },
                onOpenPrivate = {
                    launchInEtched(privateTargetUrl, isPrivate = true)
                    finish()
                },
                onSaveBookmark = {
                    if (!activeLocked) {
                        BgExecutors.io.execute {
                            appContainer.placesDb.addBookmark(activePid, targetUrl, title)
                        }
                    }
                    finish()
                },
                onSendToPeer = {
                    if (peer != null) {
                        appContainer.zenSyncManager.sendCurrentTab(
                            deviceId = peer.id,
                            url = targetUrl,
                            title = title,
                            isPrivate = false,
                        )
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
        const val EXTRA_SHARED_URL = "etched.extra.SHARED_URL"
        const val EXTRA_SHARED_PRIVATE = "etched.extra.SHARED_PRIVATE"
    }
}
