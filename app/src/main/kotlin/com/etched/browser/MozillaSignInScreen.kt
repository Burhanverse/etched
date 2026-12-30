// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.etched.browser.coreui.screens.MozillaSignInChrome
import com.etched.browser.syncmozilla.FxAWebLogin
import com.etched.browser.syncmozilla.FxAWebSignInContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

/** Clears only the isolated Mozilla Accounts WebView session data on sign-out. */
internal object MozillaSignInWebSession {
    @Volatile
    internal var lastWebView: java.lang.ref.WeakReference<WebView>? = null

    fun wipe() {
        runCatching {
            val cookies = CookieManager.getInstance()
            FxAWebSignInContract.signInCookieURLs.forEach { url ->
                FxAWebSignInContract.expiringCookieLines(
                    cookies.getCookie(url),
                    FxAWebSignInContract.signInCookieDomains,
                ).forEach { line ->
                    cookies.setCookie(url, line)
                }
            }
            cookies.flush()
            FxAWebSignInContract.signInOrigins.forEach { WebStorage.getInstance().deleteOrigin(it) }
            lastWebView?.get()?.let { web ->
                Handler(Looper.getMainLooper()).post {
                    runCatching {
                        web.clearCache(true)
                        web.clearHistory()
                        web.clearSslPreferences()
                    }
                    lastWebView = null
                }
            }
        }
    }
}

/**
 * Isolated Mozilla Accounts sign-in screen using `WebMessageChannel` + nonce handshake
 * (without an injected JS interface object). The desktop Firefox UA override is strictly scoped to
 * this WebView and to `https://accounts.firefox.com`.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MozillaSignInScreen(
    glassEnabled: Boolean,
    onFinishLogin: suspend (FxAWebLogin) -> String?,
    onCancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<FxAWebLogin?>(null) }
    var finishing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var unverifiedHint by remember { mutableStateOf(false) }
    var viewGeneration by remember { mutableIntStateOf(0) }
    var activePort by remember { mutableStateOf<WebMessagePort?>(null) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.FULLSCREEN,
        enabled = true,
    ) {
        if (!finishing) onCancel()
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { activePort?.close() }
            activePort = null
            activeWebView?.let { web ->
                if (MozillaSignInWebSession.lastWebView?.get() === web) MozillaSignInWebSession.lastWebView = null
                runCatching { web.destroy() }
            }
            activeWebView = null
        }
    }

    fun startFinish(login: FxAWebLogin) {
        if (finishing) return
        finishing = true
        errorMessage = null
        unverifiedHint = false
        scope.launch {
            val err = try {
                onFinishLogin(login)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                "Sign-in could not be completed. Check your connection and try again."
            }
            if (err == null) {
                runCatching { WebStorage.getInstance().deleteOrigin(FxAWebSignInContract.AUTH_ORIGIN) }
            } else {
                finishing = false
                errorMessage = err
            }
        }
    }

    MozillaSignInChrome(
        glassEnabled = glassEnabled,
        showConfirm = pending != null,
        finishing = finishing,
        unverifiedHint = unverifiedHint,
        errorMessage = errorMessage,
        onCancel = onCancel,
        onConfirm = { pending?.let(::startFinish) },
        onDismissUnverified = { unverifiedHint = false },
        onDismissError = { errorMessage = null },
    ) {
        key(viewGeneration) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val bridgeNonce = UUID.randomUUID().toString()
                    val mainHandler = Handler(Looper.getMainLooper())
                    WebView(ctx).apply {
                        setLayoutParams(
                            ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            ),
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.setSupportMultipleWindows(false)
                        settings.cacheMode = WebSettings.LOAD_NO_CACHE
                        settings.safeBrowsingEnabled = true
                        settings.userAgentString = FxAWebSignInContract.FIREFOX_DESKTOP_UA

                        fun attachPort(view: WebView) {
                            runCatching { activePort?.close() }
                            val channel = view.createWebMessageChannel()
                            val nativePort = channel[0]
                            val pagePort = channel[1]
                            activePort = nativePort
                            nativePort.setWebMessageCallback(
                                object : WebMessagePort.WebMessageCallback() {
                                    override fun onMessage(port: WebMessagePort, message: WebMessage) {
                                        val json = message.data ?: return
                                        mainHandler.post {
                                            if (FxAWebSignInContract.isUnverifiedHint(json, bridgeNonce)) {
                                                unverifiedHint = true
                                                return@post
                                            }
                                            FxAWebSignInContract.parseBridgeMessage(json, bridgeNonce)?.let { login ->
                                                unverifiedHint = false
                                                pending = login
                                                startFinish(login)
                                            }
                                        }
                                    }
                                },
                                mainHandler,
                            )
                            view.postWebMessage(
                                WebMessage(bridgeNonce, arrayOf(pagePort)),
                                Uri.parse(FxAWebSignInContract.AUTH_ORIGIN),
                            )
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest,
                            ): Boolean {
                                val target = request.url.toString()
                                if (FxAWebSignInContract.isSocialAuthUrl(target)) return true
                                if (!request.isForMainFrame) return false
                                if (FxAWebSignInContract.isAuthOrigin(target)) return false
                                if (request.hasGesture()) {
                                    val schemeLower = request.url.scheme?.lowercase()
                                    if (schemeLower == "http" || schemeLower == "https") {
                                        runCatching {
                                            view.context.startActivity(
                                                Intent(Intent.ACTION_VIEW, request.url)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                        }
                                    }
                                }
                                return true
                            }

                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                if (FxAWebSignInContract.isAuthOrigin(url)) {
                                    view.evaluateJavascript(
                                        FxAWebSignInContract.bridgeJS(
                                            FxAWebSignInContract.FIREFOX_DESKTOP_UA,
                                            bridgeNonce,
                                        ),
                                        null,
                                    )
                                }
                            }

                            override fun onPageCommitVisible(view: WebView, url: String?) {
                                if (FxAWebSignInContract.isAuthOrigin(url)) {
                                    view.evaluateJavascript(
                                        FxAWebSignInContract.bridgeJS(
                                            FxAWebSignInContract.FIREFOX_DESKTOP_UA,
                                            bridgeNonce,
                                        ),
                                        null,
                                    )
                                    runCatching { attachPort(view) }
                                }
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                if (FxAWebSignInContract.isAuthOrigin(url)) {
                                    view.evaluateJavascript(
                                        FxAWebSignInContract.bridgeJS(
                                            FxAWebSignInContract.FIREFOX_DESKTOP_UA,
                                            bridgeNonce,
                                        ),
                                        null,
                                    )
                                    runCatching { attachPort(view) }
                                    view.evaluateJavascript(FxAWebSignInContract.replayJS(), null)
                                }
                            }

                            override fun onRenderProcessGone(
                                view: WebView,
                                detail: RenderProcessGoneDetail,
                            ): Boolean {
                                runCatching { activePort?.close() }
                                activePort = null
                                if (MozillaSignInWebSession.lastWebView?.get() === view) {
                                    MozillaSignInWebSession.lastWebView = null
                                }
                                activeWebView = null
                                runCatching { view.destroy() }
                                viewGeneration++
                                return true
                            }

                            override fun onReceivedSslError(
                                view: WebView,
                                handler: SslErrorHandler,
                                error: SslError,
                            ) {
                                handler.cancel()
                                errorMessage = "Secure connection to Mozilla failed."
                            }

                            override fun onReceivedError(
                                view: WebView,
                                request: WebResourceRequest,
                                error: WebResourceError,
                            ) {
                                if (request.isForMainFrame) {
                                    errorMessage = error.description?.toString()
                                        ?.takeIf { it.isNotBlank() }
                                        ?: "Could not load Mozilla sign-in."
                                }
                            }
                        }
                        webChromeClient = WebChromeClient()
                        activeWebView = this
                        MozillaSignInWebSession.lastWebView = java.lang.ref.WeakReference(this)
                        loadUrl(FxAWebSignInContract.LOGIN_URL)
                    }
                },
                onRelease = { view ->
                    runCatching { activePort?.close() }
                    activePort = null
                    if (MozillaSignInWebSession.lastWebView?.get() === view) {
                        MozillaSignInWebSession.lastWebView = null
                    }
                    if (activeWebView === view) activeWebView = null
                    runCatching { view.destroy() }
                },
            )
        }
    }
}
