// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.content.Context
import android.graphics.Bitmap
import com.etched.browser.engineapi.BuiltInExtensionSpec
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.ExtensionActionState
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallEvent
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExtensionPrivateSyncGuard
import com.etched.browser.engineapi.ExtensionPromptKind
import com.etched.browser.engineapi.ExtensionStateReducer
import com.etched.browser.engineapi.ExtensionTabUpdate
import com.etched.browser.engineapi.ExtensionsController
import com.etched.browser.engineapi.UrlParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.util.concurrent.atomic.AtomicInteger

class GeckoExtensionsManager(
    context: Context,
    private val runtimeProvider: () -> GeckoRuntime?,
    private val onOpenTab: (String) -> Unit,
    private val onOpenOptions: (extensionId: String, url: String) -> Unit = { _, url ->
        if (url.isNotBlank()) onOpenTab(url)
    },
    private val onAttachPopup: (GeckoSession?) -> Unit,
    private val onExtensionWired: (WebExtension) -> Unit = {},
    private val onCreateTabSession: (
        url: String,
        isPrivate: Boolean,
        active: Boolean,
        pinned: Boolean,
        session: GeckoSession,
        extensionOrigin: String?,
    ) -> Unit = { url, _, _, _, _, _ -> if (url.isNotBlank()) onOpenTab(url) },
    private val onCloseTabSession: (tabId: String) -> Unit = {},
    private val onUpdateTabSession: (tabId: String, update: ExtensionTabUpdate) -> Unit = { _, _ -> },
    private val onExtensionDownload: (url: String, filename: String?, isPrivate: Boolean) -> Unit = { _, _, _ -> },
    private val onClearHistorySince: (sinceMs: Long) -> Unit = {},
    private val onClearDownloadsSince: (sinceMs: Long) -> Unit = {},
    private val activeSessionContextIdProvider: (isPrivate: Boolean) -> String? = { null },
) : ExtensionsController {

    private val prefs = context.applicationContext.getSharedPreferences("etched_extensions", Context.MODE_PRIVATE)
    private val _extensions = MutableStateFlow<List<ExtensionInfo>>(emptyList())
    override val extensions: StateFlow<List<ExtensionInfo>> = _extensions.asStateFlow()

    private val _pendingPrompt = MutableStateFlow<ExtensionInstallPrompt?>(null)
    override val pendingPrompt: StateFlow<ExtensionInstallPrompt?> = _pendingPrompt.asStateFlow()

    private val _activePopupTitle = MutableStateFlow<String?>(null)
    override val activePopupTitle: StateFlow<String?> = _activePopupTitle.asStateFlow()

    private val _installEvents = MutableStateFlow<ExtensionInstallEvent?>(null)
    override val installEvents: StateFlow<ExtensionInstallEvent?> = _installEvents.asStateFlow()

    private val _extensionIcons = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val extensionIcons: StateFlow<Map<String, Bitmap>> = _extensionIcons.asStateFlow()

    private val _tabActions = MutableStateFlow<Map<String, Map<String, ExtensionActionState>>>(emptyMap())
    override val tabActions: StateFlow<Map<String, Map<String, ExtensionActionState>>> = _tabActions.asStateFlow()

    private val _extensionProcessDisabled = MutableStateFlow(false)
    override val extensionProcessDisabled: StateFlow<Boolean> = _extensionProcessDisabled.asStateFlow()

    override fun clearInstallEvent() {
        _installEvents.value = null
    }

    private val rawExtensions = LinkedHashMap<String, WebExtension>()
    private val liveSessionMeta = LinkedHashMap<String, Pair<GeckoSession, Boolean>>()
    private val nextDownloadId = AtomicInteger(1)
    private val pinnedIds = LinkedHashSet<String>().apply {
        addAll(prefs.getStringSet("pinned_ids", emptySet()) ?: emptySet())
    }
    private val privateAllowedIds = LinkedHashSet<String>().apply {
        addAll(prefs.getStringSet("private_allowed_ids", emptySet()) ?: emptySet())
    }
    private val privateConfiguredIds = LinkedHashSet<String>().apply {
        addAll(prefs.getStringSet("private_configured_ids", emptySet()) ?: emptySet())
    }
    private val disabledIds = LinkedHashSet<String>().apply {
        addAll(prefs.getStringSet("disabled_ids", emptySet()) ?: emptySet())
    }
    private val localIds = LinkedHashSet<String>().apply {
        addAll(prefs.getStringSet("local_ids", emptySet()) ?: emptySet())
    }
    private val builtInErrors = LinkedHashMap<String, String>()
    private val latestActions = HashMap<String, WebExtension.Action>()
    private val perTabActions = HashMap<String, HashMap<String, WebExtension.Action>>()
    private val privateSyncGuard = ExtensionPrivateSyncGuard()
    private var popupSession: GeckoSession? = null
    private var pendingPopupTabPrivate: Boolean? = null
    private var pendingPopupTabContextId: String? = null
    @Volatile private var localFileInstallEnabled: Boolean = false
    private val activeLocalFileInstalls = AtomicInteger(0)
    @Volatile private var pendingLocalExpectedId: String? = null
    @Volatile var devToolsEnabledProvider: () -> Boolean = { false }

    private fun persistExtensionPrefs() {
        prefs.edit()
            .putStringSet("pinned_ids", HashSet(pinnedIds))
            .putStringSet("private_allowed_ids", HashSet(privateAllowedIds))
            .putStringSet("private_configured_ids", HashSet(privateConfiguredIds))
            .putStringSet("disabled_ids", HashSet(disabledIds))
            .putStringSet("local_ids", HashSet(localIds))
            .apply()
    }

    fun detachRuntime(runtime: GeckoRuntime?) {
        runCatching {
            val ctrl = runtime?.webExtensionController
            ctrl?.promptDelegate = null
            ctrl?.setAddonManagerDelegate(null)
            ctrl?.setExtensionProcessDelegate(null)
        }
        rawExtensions.values.forEach { ext ->
            runCatching { ext.setActionDelegate(null) }
            runCatching { ext.tabDelegate = null }
            runCatching { ext.downloadDelegate = null }
            runCatching { ext.browsingDataDelegate = null }
            runCatching { ext.setMessageDelegate(null, "etched_shield") }
            runCatching { ext.setMessageDelegate(null, "etched_media") }
            runCatching { ext.setMessageDelegate(null, "etched_theme") }
            runCatching { ext.setMessageDelegate(null, "etched_devtools") }
        }
        rawExtensions.clear()
        liveSessionMeta.clear()
        perTabActions.clear()
        _tabActions.value = emptyMap()
        dismissPopup()
        _pendingPrompt.value = null
    }

    override fun restartExtensionProcess() {
        val rt = runtimeProvider() ?: return
        rt.webExtensionController.enableExtensionProcessSpawning()
        _extensionProcessDisabled.value = false
        refresh()
    }

    fun attachRuntime(runtime: GeckoRuntime) {
        val ctrl = runtime.webExtensionController
        ctrl.promptDelegate = object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(
                extension: WebExtension,
                permissions: Array<String>,
                origins: Array<String>,
                dataCollectionPermissions: Array<String>,
            ): GeckoResult<WebExtension.PermissionPromptResponse> {
                if (!isUnsignedInstallAllowed(
                        localToggleEnabled = localFileInstallEnabled,
                        localFileInstallInFlight = activeLocalFileInstalls.get() > 0,
                        signedState = extension.metaData.signedState,
                        extensionId = extension.id,
                        expectedLocalId = pendingLocalExpectedId,
                    )
                ) {
                    _installEvents.value = ExtensionInstallEvent.Failed(
                        extensionName = extension.metaData.name ?: extension.id,
                        message = "Unsigned add-ons can only be installed from local files",
                    )
                    return GeckoResult.fromValue(
                        WebExtension.PermissionPromptResponse(false, false, false),
                    )
                }
                val result = GeckoResult<WebExtension.PermissionPromptResponse>()
                _pendingPrompt.value = ExtensionInstallPrompt(
                    extensionId = extension.id,
                    name = extension.metaData.name ?: extension.id,
                    version = extension.metaData.version,
                    permissions = permissions.toList(),
                    origins = origins.toList(),
                    kind = ExtensionPromptKind.INSTALL,
                    creatorName = extension.metaData.creatorName,
                    dataCollectionPermissions = dataCollectionPermissions.toList(),
                    onResult = { allow, allowInPrivate ->
                        _pendingPrompt.value = null
                        if (allow) {
                            privateConfiguredIds.add(extension.id)
                            if (allowInPrivate) privateAllowedIds.add(extension.id) else privateAllowedIds.remove(extension.id)
                            persistExtensionPrefs()
                        }
                        result.complete(
                            WebExtension.PermissionPromptResponse(
                                allow,
                                allow && allowInPrivate,
                                false,
                            ),
                        )
                    },
                )
                return result
            }

            override fun onUpdatePrompt(
                extension: WebExtension,
                newPermissions: Array<String>,
                newOrigins: Array<String>,
                newDataCollectionPermissions: Array<String>,
            ): GeckoResult<AllowOrDeny> {
                val result = GeckoResult<AllowOrDeny>()
                _pendingPrompt.value = ExtensionInstallPrompt(
                    extensionId = extension.id,
                    name = extension.metaData.name ?: extension.id,
                    version = extension.metaData.version,
                    permissions = newPermissions.toList(),
                    origins = newOrigins.toList(),
                    kind = ExtensionPromptKind.UPDATE,
                    creatorName = extension.metaData.creatorName,
                    dataCollectionPermissions = newDataCollectionPermissions.toList(),
                    onResult = { allow, _ ->
                        _pendingPrompt.value = null
                        result.complete(if (allow) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                    },
                )
                return result
            }

            override fun onOptionalPrompt(
                extension: WebExtension,
                permissions: Array<String>,
                origins: Array<String>,
                dataCollectionPermissions: Array<String>,
            ): GeckoResult<AllowOrDeny> {
                val result = GeckoResult<AllowOrDeny>()
                _pendingPrompt.value = ExtensionInstallPrompt(
                    extensionId = extension.id,
                    name = extension.metaData.name ?: extension.id,
                    version = extension.metaData.version,
                    permissions = permissions.toList(),
                    origins = origins.toList(),
                    kind = ExtensionPromptKind.OPTIONAL,
                    creatorName = extension.metaData.creatorName,
                    dataCollectionPermissions = dataCollectionPermissions.toList(),
                    onResult = { allow, _ ->
                        _pendingPrompt.value = null
                        result.complete(if (allow) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                    },
                )
                return result
            }
        }

        ctrl.setAddonManagerDelegate(object : WebExtensionController.AddonManagerDelegate {
            override fun onReady(extension: WebExtension) {
                wireExtension(extension)
                maybeSyncPrivateBrowsingOnce(ctrl, extension)
                publishSnapshot()
            }

            override fun onInstalled(extension: WebExtension) {
                wireExtension(extension)
                maybeSyncPrivateBrowsingOnce(ctrl, extension)
                publishSnapshot()
                if (!BuiltInExtensions.isBuiltInId(extension.id) && !extension.isBuiltIn) {
                    _installEvents.value = ExtensionInstallEvent.Installed(
                        extensionId = extension.id,
                        name = extension.metaData.name ?: extension.id,
                    )
                }
            }

            override fun onEnabled(extension: WebExtension) {
                wireExtension(extension)
                publishSnapshot()
            }

            override fun onDisabled(extension: WebExtension) {
                wireExtension(extension)
                publishSnapshot()
            }

            override fun onOptionalPermissionsChanged(extension: WebExtension) {
                wireExtension(extension)
                publishSnapshot()
            }

            override fun onUninstalled(extension: WebExtension) {
                rawExtensions.remove(extension.id)
                latestActions.remove(extension.id)
                _extensionIcons.value = _extensionIcons.value - extension.id
                if (localIds.remove(extension.id)) {
                    persistExtensionPrefs()
                }
                publishSnapshot()
            }

            override fun onInstallationFailed(
                extension: WebExtension?,
                exception: WebExtension.InstallException,
            ) {
                if (exception.code == WebExtension.InstallException.ErrorCodes.ERROR_USER_CANCELED) return
                _installEvents.value = ExtensionInstallEvent.Failed(
                    extensionName = extension?.metaData?.name ?: exception.extensionName,
                    message = formatInstallError(exception),
                )
            }
        })

        ctrl.setExtensionProcessDelegate(
            object : WebExtensionController.ExtensionProcessDelegate {
                override fun onDisabledProcessSpawning() {
                    _extensionProcessDisabled.value = true
                }
            },
        )

        refresh()
    }

    private fun maybeSyncPrivateBrowsingOnce(ctrl: WebExtensionController, ext: WebExtension) {
        val spec = BuiltInExtensions.byId(ext.id)
        val wantPrivate = if (spec != null) {
            if (ext.id in privateConfiguredIds) ext.id in privateAllowedIds else spec.allowedInPrivateDefault
        } else {
            ext.id in privateAllowedIds
        }
        if (wantPrivate) {
            privateAllowedIds.add(ext.id)
        }
        if (!privateSyncGuard.shouldSyncPrivateBrowsing(ext.id, wantPrivate, ext.metaData.allowedInPrivateBrowsing)) {
            return
        }
        ctrl.setAllowedInPrivateBrowsing(ext, wantPrivate).accept(
            { updated ->
                if (updated != null) {
                    wireExtension(updated)
                }
                publishSnapshot()
            },
            { publishSnapshot() },
        )
    }

    private fun wireExtension(ext: WebExtension) {
        rawExtensions[ext.id] = ext
        onExtensionWired(ext)
        if (!_extensionIcons.value.containsKey(ext.id)) {
            runCatching {
                ext.metaData.icon.getBitmap(64).accept(
                    { bmp ->
                        if (bmp != null && !bmp.isRecycled) {
                            _extensionIcons.value = _extensionIcons.value + (ext.id to bmp)
                        }
                    },
                    { },
                )
            }
        }
        ext.setActionDelegate(object : WebExtension.ActionDelegate {
            override fun onBrowserAction(
                extension: WebExtension,
                session: GeckoSession?,
                action: WebExtension.Action,
            ) {
                latestActions[extension.id] = action
                publishSnapshot()
            }

            override fun onPageAction(
                extension: WebExtension,
                session: GeckoSession?,
                action: WebExtension.Action,
            ) {
                latestActions[extension.id] = action
                publishSnapshot()
            }

            override fun onTogglePopup(
                extension: WebExtension,
                action: WebExtension.Action,
            ): GeckoResult<GeckoSession> = openPopupSession(extension)

            override fun onOpenPopup(
                extension: WebExtension,
                action: WebExtension.Action,
            ): GeckoResult<GeckoSession> = openPopupSession(extension)
        })

        ext.tabDelegate = object : WebExtension.TabDelegate {
            override fun onNewTab(
                source: WebExtension,
                createDetails: WebExtension.CreateTabDetails,
            ): GeckoResult<GeckoSession> {
                val isPrivate = createDetails.cookieStoreId == "firefox-private"
                if (isPrivate && !isExtensionAllowed(source)) {
                    return GeckoResult.fromValue(null)
                }
                val builder = GeckoSessionSettings.Builder()
                    .usePrivateMode(isPrivate)
                activeSessionContextIdProvider(isPrivate)?.let { builder.contextId(it) }
                val newSession = GeckoSession(builder.build())
                val origin = UrlParser.extensionOrigin(source.metaData.baseUrl.orEmpty())
                    ?: UrlParser.extensionOrigin(createDetails.url.orEmpty())
                onCreateTabSession(
                    createDetails.url.orEmpty(),
                    isPrivate,
                    createDetails.active != false,
                    createDetails.pinned == true,
                    newSession,
                    origin,
                )
                return GeckoResult.fromValue(newSession)
            }

            override fun onOpenOptionsPage(source: WebExtension) {
                val url = source.metaData.optionsPageUrl.orEmpty()
                if (!source.metaData.openOptionsPageInTab && url.isNotBlank()) {
                    openUrlInPopupSession(source.metaData.name ?: source.id, url)
                } else {
                    onOpenOptions(source.id, url)
                }
            }
        }

        if (!ext.isBuiltIn && !BuiltInExtensions.isBuiltInId(ext.id)) {
            ext.downloadDelegate = object : WebExtension.DownloadDelegate {
                override fun onDownload(
                    source: WebExtension,
                    request: WebExtension.DownloadRequest,
                ): GeckoResult<WebExtension.DownloadInitData> {
                    val url = request.request.uri
                    val filename = request.filename
                    onExtensionDownload(url, filename, false)
                    val ctrl = runtimeProvider()?.webExtensionController
                        ?: return GeckoResult.fromValue(null)
                    val dl = ctrl.createDownload(nextDownloadId.getAndIncrement())
                    val info = object : WebExtension.Download.Info {
                        override fun filename(): String = filename.orEmpty()
                        override fun state(): Int = WebExtension.Download.STATE_IN_PROGRESS
                    }
                    return GeckoResult.fromValue(WebExtension.DownloadInitData(dl, info))
                }
            }

            ext.browsingDataDelegate = object : WebExtension.BrowsingDataDelegate {
                override fun onGetSettings(): GeckoResult<WebExtension.BrowsingDataDelegate.Settings> {
                    val mask = ExtensionStateReducer.SUPPORTED_BROWSING_DATA_TYPES
                    return GeckoResult.fromValue(
                        WebExtension.BrowsingDataDelegate.Settings(0, mask, mask),
                    )
                }

                override fun onClearHistory(sinceUnixTimestamp: Long): GeckoResult<Void> {
                    onClearHistorySince(sinceUnixTimestamp)
                    return GeckoResult.fromValue(null)
                }

                override fun onClearDownloads(sinceUnixTimestamp: Long): GeckoResult<Void> {
                    onClearDownloadsSince(sinceUnixTimestamp)
                    return GeckoResult.fromValue(null)
                }
            }
        }

        liveSessionMeta.forEach { (tabId, pair) ->
            attachSessionDelegatesForExtension(tabId, pair.second, pair.first, ext)
        }
    }

    fun attachSessionDelegates(tabId: String, isPrivate: Boolean, session: GeckoSession) {
        liveSessionMeta[tabId] = session to isPrivate
        rawExtensions.values.forEach { ext ->
            attachSessionDelegatesForExtension(tabId, isPrivate, session, ext)
        }
    }

    fun onSessionClosed(tabId: String) {
        liveSessionMeta.remove(tabId)
        if (perTabActions.remove(tabId) != null) {
            publishTabActions()
        }
    }

    private fun isExtensionAllowed(ext: WebExtension): Boolean {
        val allowed = if (ext.id in privateConfiguredIds) {
            ext.id in privateAllowedIds
        } else {
            ext.metaData.allowedInPrivateBrowsing || ext.id in privateAllowedIds
        }
        return allowed
    }

    private fun attachSessionDelegatesForExtension(
        tabId: String,
        isPrivate: Boolean,
        session: GeckoSession,
        ext: WebExtension,
    ) {
        val sc = session.webExtensionController
        sc.setActionDelegate(
            ext,
            object : WebExtension.ActionDelegate {
                override fun onBrowserAction(
                    extension: WebExtension,
                    geckoSession: GeckoSession?,
                    action: WebExtension.Action,
                ) {
                    val merged = latestActions[extension.id]?.let { action.withDefault(it) } ?: action
                    perTabActions.getOrPut(tabId) { HashMap() }[extension.id] = merged
                    publishTabActions()
                }

                override fun onPageAction(
                    extension: WebExtension,
                    geckoSession: GeckoSession?,
                    action: WebExtension.Action,
                ) {
                    val merged = latestActions[extension.id]?.let { action.withDefault(it) } ?: action
                    perTabActions.getOrPut(tabId) { HashMap() }[extension.id] = merged
                    publishTabActions()
                }

                override fun onTogglePopup(
                    extension: WebExtension,
                    action: WebExtension.Action,
                ): GeckoResult<GeckoSession> {
                    if (isPrivate && !isExtensionAllowed(extension)) {
                        return GeckoResult.fromValue(null)
                    }
                    return openPopupSession(
                        extension = extension,
                        isPrivate = isPrivate,
                        sessionContextId = session.settings.contextId,
                    )
                }

                override fun onOpenPopup(
                    extension: WebExtension,
                    action: WebExtension.Action,
                ): GeckoResult<GeckoSession> {
                    if (isPrivate && !isExtensionAllowed(extension)) {
                        return GeckoResult.fromValue(null)
                    }
                    return openPopupSession(
                        extension = extension,
                        isPrivate = isPrivate,
                        sessionContextId = session.settings.contextId,
                    )
                }
            },
        )
        sc.setTabDelegate(
            ext,
            object : WebExtension.SessionTabDelegate {
                override fun onCloseTab(
                    extension: WebExtension?,
                    geckoSession: GeckoSession,
                ): GeckoResult<AllowOrDeny> {
                    if (isPrivate && extension != null && !isExtensionAllowed(extension)) {
                        return GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                    onCloseTabSession(tabId)
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                }

                override fun onUpdateTab(
                    extension: WebExtension,
                    geckoSession: GeckoSession,
                    updateDetails: WebExtension.UpdateTabDetails,
                ): GeckoResult<AllowOrDeny> {
                    if (isPrivate && !isExtensionAllowed(extension)) {
                        return GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                    onUpdateTabSession(
                        tabId,
                        ExtensionTabUpdate(
                            active = updateDetails.active,
                            pinned = updateDetails.pinned,
                            url = updateDetails.url,
                        ),
                    )
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                }
            },
        )
    }

    private fun openUrlInPopupSession(title: String, url: String) {
        val rt = runtimeProvider() ?: return
        dismissPopup()
        val spec = resolvePopupSessionSpec(
            isPrivate = false,
            sessionContextId = null,
            activeContextIdProvider = activeSessionContextIdProvider,
        )
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(spec.usePrivateMode)
            .apply { spec.contextId?.let(::contextId) }
            .build()
        val s = GeckoSession(settings)
        wirePopupDelegates(s, UrlParser.extensionOrigin(url), spec.usePrivateMode, spec.contextId)
        s.open(rt)
        s.setActive(true)
        s.setFocused(true)
        s.loadUri(url)
        popupSession = s
        _activePopupTitle.value = title
        onAttachPopup(s)
    }

    private fun wirePopupDelegates(
        session: GeckoSession,
        extensionOrigin: String?,
        isPrivate: Boolean,
        contextId: String?,
    ) {
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCloseRequest(session: GeckoSession) {
                dismissPopup()
            }

            override fun onTitleChange(session: GeckoSession, title: String?) {
                val clean = title?.trim()
                if (!clean.isNullOrEmpty()) {
                    _activePopupTitle.value = clean
                }
            }
        }
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onNewSession(
                session: GeckoSession,
                uri: String,
            ): GeckoResult<GeckoSession> {
                val clean = uri.trim()
                if (clean.isNotEmpty() && !clean.equals("about:blank", true) && !clean.equals("about:empty", true)) {
                    val allowed = UrlParser.isSafeNavigationUrl(
                        url = clean,
                        fromUserGesture = false,
                        isDirectNavigation = false,
                        triggerUri = extensionOrigin,
                        currentPageUrl = extensionOrigin,
                        extensionSessionOrigin = extensionOrigin,
                    )
                    if (!allowed) return GeckoResult.fromValue(null)
                }
                val builder = GeckoSessionSettings.Builder()
                    .usePrivateMode(isPrivate)
                val targetContextId = if (isPrivate) {
                    null
                } else {
                    contextId ?: activeSessionContextIdProvider(false)
                }
                targetContextId?.let { builder.contextId(it) }
                val newTab = GeckoSession(builder.build())
                onCreateTabSession(uri, isPrivate, true, false, newTab, extensionOrigin ?: UrlParser.extensionOrigin(uri))
                dismissPopup()
                return GeckoResult.fromValue(newTab)
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                val allowed = UrlParser.isSafeNavigationUrl(
                    url = request.uri,
                    fromUserGesture = request.hasUserGesture,
                    isDirectNavigation = request.isDirectNavigation,
                    triggerUri = request.triggerUri,
                    currentPageUrl = extensionOrigin,
                    extensionSessionOrigin = extensionOrigin,
                )
                if (!allowed) return GeckoResult.fromValue(AllowOrDeny.DENY)
                if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW) {
                    val lower = request.uri.trim().lowercase()
                    if (lower.startsWith("blob:") || lower.startsWith("data:")) {
                        return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                    }
                    onOpenTab(request.uri)
                    dismissPopup()
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }
        }
    }

    private fun openPopupSession(
        extension: WebExtension,
        isPrivate: Boolean? = null,
        sessionContextId: String? = null,
    ): GeckoResult<GeckoSession> {
        val rt = runtimeProvider() ?: return GeckoResult.fromValue(null)
        dismissPopup()
        val pendingPrivate = pendingPopupTabPrivate
        val pendingContextId = pendingPopupTabContextId
        pendingPopupTabPrivate = null
        pendingPopupTabContextId = null
        val effectivePrivate = isPrivate ?: (pendingPrivate == true)
        val effectiveSessionCtx = sessionContextId ?: pendingContextId
        val spec = resolvePopupSessionSpec(
            isPrivate = effectivePrivate,
            sessionContextId = effectiveSessionCtx,
            activeContextIdProvider = activeSessionContextIdProvider,
        )
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(spec.usePrivateMode)
            .apply { spec.contextId?.let(::contextId) }
            .build()
        val s = GeckoSession(settings)
        wirePopupDelegates(
            session = s,
            extensionOrigin = UrlParser.extensionOrigin(extension.metaData.baseUrl),
            isPrivate = spec.usePrivateMode,
            contextId = spec.contextId,
        )
        s.open(rt)
        s.setActive(true)
        s.setFocused(true)
        popupSession = s
        _activePopupTitle.value = extension.metaData.name ?: extension.id
        onAttachPopup(s)
        return GeckoResult.fromValue(s)
    }

    fun onBuiltInInstalled(spec: BuiltInExtensionSpec, ext: WebExtension) {
        builtInErrors.remove(spec.id)
        wireExtension(ext)
        val wantEnabled = when {
            spec.id == BuiltInExtensions.ETCHED_DEVTOOLS.id -> devToolsEnabledProvider()
            spec.id in disabledIds -> false
            else -> spec.defaultEnabled
        }
        val rt = runtimeProvider()
        if (rt != null) {
            val ctrl = rt.webExtensionController
            if (!wantEnabled && ext.metaData.disabledFlags == 0) {
                ctrl.disable(ext, WebExtensionController.EnableSource.USER)
                    .accept({ updated ->
                        if (updated != null) wireExtension(updated)
                        publishSnapshot()
                    }, { publishSnapshot() })
            } else if (wantEnabled && ext.metaData.disabledFlags != 0) {
                ctrl.enable(ext, WebExtensionController.EnableSource.USER)
                    .accept({ updated ->
                        if (updated != null) wireExtension(updated)
                        publishSnapshot()
                    }, { publishSnapshot() })
            }
            maybeSyncPrivateBrowsingOnce(ctrl, ext)
        }
        publishSnapshot()
    }

    fun onBuiltInError(id: String, reason: String) {
        builtInErrors[id] = reason
        publishSnapshot()
    }

    override fun refresh() {
        val rt = runtimeProvider() ?: return
        val ctrl = rt.webExtensionController
        ctrl.list().accept({ list ->
            rawExtensions.clear()
            list?.forEach { ext ->
                wireExtension(ext)
                maybeSyncPrivateBrowsingOnce(ctrl, ext)
            }
            publishSnapshot()
        }, { })
    }

    private fun publishTabActions() {
        val out = LinkedHashMap<String, Map<String, ExtensionActionState>>(perTabActions.size)
        perTabActions.forEach { (tabId, map) ->
            val mapped = LinkedHashMap<String, ExtensionActionState>(map.size)
            map.forEach { (extId, action) ->
                mapped[extId] = ExtensionActionState(
                    title = action.title,
                    badgeText = action.badgeText,
                    badgeBackgroundColor = action.badgeBackgroundColor,
                    badgeTextColor = action.badgeTextColor,
                    enabled = action.enabled != false,
                    isPageAction = false,
                )
            }
            out[tabId] = mapped
        }
        _tabActions.value = out
    }

    private fun publishSnapshot() {
        val mapped = rawExtensions.values.map { ext ->
            val meta = ext.metaData
            val action = latestActions[ext.id]
            val enabled = meta.disabledFlags == 0 && ext.id !in disabledIds
            val allowedInPrivate = if (ext.id in privateConfiguredIds) {
                ext.id in privateAllowedIds
            } else {
                meta.allowedInPrivateBrowsing || ext.id in privateAllowedIds
            }
            ExtensionInfo(
                id = ext.id,
                name = meta.name ?: ext.id,
                version = meta.version,
                description = meta.description ?: "",
                enabled = enabled,
                allowedInPrivate = allowedInPrivate,
                pinned = ext.id in pinnedIds || ext.id.contains("ublock", ignoreCase = true),
                optionsPageUrl = meta.optionsPageUrl,
                badgeText = action?.badgeText,
                hasAction = action != null,
                isBuiltIn = ext.isBuiltIn || BuiltInExtensions.isBuiltInId(ext.id),
                installError = builtInErrors[ext.id],
                baseUrl = meta.baseUrl,
                openOptionsPageInTab = meta.openOptionsPageInTab,
                permissions = meta.requiredPermissions.toList(),
                origins = meta.requiredOrigins.toList(),
                optionalPermissions = meta.optionalPermissions.toList(),
                grantedOptionalPermissions = meta.grantedOptionalPermissions.toList(),
                amoListingUrl = meta.amoListingUrl,
                actionTitle = action?.title,
                badgeBackgroundColor = action?.badgeBackgroundColor,
                badgeTextColor = action?.badgeTextColor,
                actionEnabled = action?.enabled != false,
                isLocal = ext.id in localIds,
                isUnsigned = !ext.isBuiltIn && !BuiltInExtensions.isBuiltInId(ext.id) && meta.signedState <= 0,
                disabledBySignature = (meta.disabledFlags and WebExtension.DisabledFlags.SIGNATURE) != 0,
            )
        }
        val errorFallbacks = BuiltInExtensions.ALL.mapNotNull { spec ->
            val err = builtInErrors[spec.id]
            if (spec.id !in rawExtensions && err != null) {
                ExtensionInfo(
                    id = spec.id,
                    name = spec.displayName,
                    version = spec.version,
                    description = spec.description,
                    enabled = false,
                    allowedInPrivate = false,
                    isBuiltIn = true,
                    installError = err,
                )
            } else {
                null
            }
        }
        _extensions.value = mapped + errorFallbacks
    }

    override fun setLocalFileInstallEnabled(enabled: Boolean) {
        val changed = localFileInstallEnabled != enabled
        localFileInstallEnabled = enabled
        runCatching {
            GeckoPreferenceController.setGeckoPref(
                "xpinstall.signatures.required",
                !enabled,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
        }
        if (changed && runtimeProvider() != null) {
            refresh()
            if (!enabled) {
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ refresh() }, 250L)
            }
        }
    }

    override fun installFromUrl(xpiUrl: String, onComplete: (Result<ExtensionInfo>) -> Unit) {
        val rt = runtimeProvider()
        if (rt == null) {
            onComplete(Result.failure(IllegalStateException("Engine not started")))
            return
        }
        val cleanUrl = xpiUrl.trim()
        if (!cleanUrl.startsWith("https://", ignoreCase = true)) {
            onComplete(Result.failure(IllegalArgumentException("Only HTTPS .xpi URLs are supported")))
            return
        }
        rt.webExtensionController.install(cleanUrl).accept(
            { ext ->
                if (ext != null) {
                    if (!ext.isBuiltIn && !BuiltInExtensions.isBuiltInId(ext.id) && ext.metaData.signedState <= 0) {
                        rt.webExtensionController.uninstall(ext).accept({ refresh() }, { })
                        onComplete(Result.failure(SecurityException("Only signed Mozilla extensions can be installed from URLs")))
                        return@accept
                    }
                    wireExtension(ext)
                    publishSnapshot()
                    val info = _extensions.value.firstOrNull { it.id == ext.id }
                        ?: ExtensionInfo(ext.id, ext.metaData.name ?: ext.id, ext.metaData.version)
                    onComplete(Result.success(info))
                } else {
                    onComplete(Result.failure(IllegalStateException("Install returned null")))
                }
            },
            { err -> onComplete(Result.failure(IllegalStateException(formatInstallError(err), err))) },
        )
    }

    override fun installFromFile(
        fileUri: String,
        expectedId: String?,
        onComplete: (Result<ExtensionInfo>) -> Unit,
    ) {
        if (!localFileInstallEnabled) {
            onComplete(
                Result.failure(
                    IllegalStateException("Enable 'Install extensions from file' in Advanced settings first."),
                ),
            )
            return
        }
        if (!fileUri.startsWith("file://")) {
            onComplete(Result.failure(IllegalArgumentException("Invalid local extension file URI")))
            return
        }
        val rt = runtimeProvider()
        if (rt == null) {
            onComplete(Result.failure(IllegalStateException("Engine not started")))
            return
        }
        runCatching {
            GeckoPreferenceController.setGeckoPref(
                "xpinstall.signatures.required",
                false,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
        }
        activeLocalFileInstalls.incrementAndGet()
        pendingLocalExpectedId = expectedId?.trim()?.takeIf { it.isNotEmpty() }
        val finishInFlight = {
            if (activeLocalFileInstalls.decrementAndGet() <= 0) {
                activeLocalFileInstalls.set(0)
                pendingLocalExpectedId = null
            }
        }
        rt.webExtensionController.install(fileUri, WebExtensionController.INSTALLATION_METHOD_FROM_FILE).accept(
            { ext ->
                finishInFlight()
                if (ext != null) {
                    localIds.add(ext.id)
                    persistExtensionPrefs()
                    wireExtension(ext)
                    publishSnapshot()
                    val info = _extensions.value.firstOrNull { it.id == ext.id }
                        ?: ExtensionInfo(
                            id = ext.id,
                            name = ext.metaData.name ?: ext.id,
                            version = ext.metaData.version,
                            isLocal = true,
                            isUnsigned = ext.metaData.signedState <= 0,
                        )
                    onComplete(Result.success(info))
                } else {
                    onComplete(Result.failure(IllegalStateException("Install returned null")))
                }
            },
            { err ->
                finishInFlight()
                onComplete(Result.failure(IllegalStateException(formatInstallError(err), err)))
            },
        )
    }

    override fun installUBlockOrigin(onComplete: (Result<ExtensionInfo>) -> Unit) {
        installFromUrl(
            "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi",
            onComplete,
        )
    }

    override fun setEnabled(id: String, enabled: Boolean) {
        if (enabled) disabledIds.remove(id) else disabledIds.add(id)
        persistExtensionPrefs()
        val rt = runtimeProvider() ?: return
        val ext = rawExtensions[id] ?: return
        val call = if (enabled) {
            rt.webExtensionController.enable(ext, WebExtensionController.EnableSource.USER)
        } else {
            rt.webExtensionController.disable(ext, WebExtensionController.EnableSource.USER)
        }
        call.accept(
            { updated ->
                if (updated != null) wireExtension(updated)
                publishSnapshot()
            },
            { publishSnapshot() },
        )
    }

    override fun setAllowedInPrivate(id: String, allowed: Boolean) {
        privateConfiguredIds.add(id)
        if (allowed) privateAllowedIds.add(id) else privateAllowedIds.remove(id)
        persistExtensionPrefs()
        privateSyncGuard.resetForUserToggle(id)
        privateSyncGuard.shouldSyncPrivateBrowsing(id, allowed, !allowed)
        val rt = runtimeProvider() ?: return
        val ext = rawExtensions[id] ?: return
        rt.webExtensionController.setAllowedInPrivateBrowsing(ext, allowed).accept(
            { updated ->
                if (updated != null) wireExtension(updated)
                publishSnapshot()
            },
            { publishSnapshot() },
        )
    }

    override fun setPinned(id: String, pinned: Boolean) {
        if (pinned) pinnedIds.add(id) else pinnedIds.remove(id)
        persistExtensionPrefs()
        publishSnapshot()
    }

    override fun uninstall(id: String) {
        val rt = runtimeProvider() ?: return
        val ext = rawExtensions[id] ?: return
        rt.webExtensionController.uninstall(ext).accept({ refresh() }, { })
    }

    override fun update(id: String) {
        val rt = runtimeProvider() ?: return
        val ext = rawExtensions[id] ?: return
        rt.webExtensionController.update(ext).accept({ refresh() }, { })
    }

    override fun openOptions(id: String) {
        val ext = rawExtensions[id] ?: return
        val url = ext.metaData.optionsPageUrl.orEmpty()
        if (!ext.metaData.openOptionsPageInTab && url.isNotBlank()) {
            openUrlInPopupSession(ext.metaData.name ?: ext.id, url)
        } else {
            onOpenOptions(id, url)
        }
    }

    override fun triggerAction(id: String) {
        val action = latestActions[id] ?: return
        action.click()
    }

    override fun triggerAction(id: String, tabId: String?) {
        val ext = rawExtensions[id]
        val meta = tabId?.let { liveSessionMeta[it] }
        val isPrivate = meta?.second == true
        if (!isActionAllowedInTab(isPrivate, ext?.let(::isExtensionAllowed) ?: true)) {
            return
        }
        pendingPopupTabPrivate = isPrivate
        pendingPopupTabContextId = meta?.first?.settings?.contextId
        val action = (tabId?.let { perTabActions[it]?.get(id) }) ?: latestActions[id] ?: return
        action.click()
    }

    internal companion object {
        internal data class PopupSessionSpec(
            val usePrivateMode: Boolean,
            val contextId: String?,
        )

        internal fun resolvePopupSessionSpec(
            isPrivate: Boolean,
            sessionContextId: String?,
            activeContextIdProvider: (Boolean) -> String?,
        ): PopupSessionSpec {
            if (isPrivate) {
                return PopupSessionSpec(usePrivateMode = true, contextId = null)
            }
            val ctx = sessionContextId?.trim()?.takeIf { it.isNotEmpty() }
                ?: activeContextIdProvider(false)?.trim()?.takeIf { it.isNotEmpty() }
            return PopupSessionSpec(usePrivateMode = false, contextId = ctx)
        }

        fun isActionAllowedInTab(isPrivateTab: Boolean, allowedInPrivate: Boolean): Boolean =
            !isPrivateTab || allowedInPrivate

        fun isUnsignedInstallAllowed(
            localToggleEnabled: Boolean,
            localFileInstallInFlight: Boolean,
            signedState: Int,
            extensionId: String?,
            expectedLocalId: String?,
        ): Boolean {
            if (signedState > 0) return true
            if (!localToggleEnabled || !localFileInstallInFlight) return false
            return expectedLocalId.isNullOrBlank() || expectedLocalId == extensionId
        }

        fun formatInstallError(err: Throwable?): String {
            val installEx = err as? WebExtension.InstallException
            if (installEx != null) {
                return when (installEx.code) {
                    WebExtension.InstallException.ErrorCodes.ERROR_BLOCKLISTED ->
                        "Blocked for your security"
                    WebExtension.InstallException.ErrorCodes.ERROR_INCOMPATIBLE ->
                        "Not compatible with this version of Etched"
                    WebExtension.InstallException.ErrorCodes.ERROR_NETWORK_FAILURE ->
                        "Network error while downloading add-on"
                    WebExtension.InstallException.ErrorCodes.ERROR_CORRUPT_FILE,
                    WebExtension.InstallException.ErrorCodes.ERROR_INCORRECT_HASH,
                    -> "Add-on file is corrupted or unreadable"
                    WebExtension.InstallException.ErrorCodes.ERROR_INCORRECT_ID ->
                        "Add-on is missing a valid extension ID"
                    WebExtension.InstallException.ErrorCodes.ERROR_SIGNEDSTATE_REQUIRED ->
                        "Add-on is unsigned or its signature could not be verified"
                    WebExtension.InstallException.ErrorCodes.ERROR_UNSUPPORTED_ADDON_TYPE,
                    WebExtension.InstallException.ErrorCodes.ERROR_UNEXPECTED_ADDON_TYPE,
                    -> "Unsupported add-on type"
                    WebExtension.InstallException.ErrorCodes.ERROR_FILE_ACCESS ->
                        "Could not read the add-on file"
                    WebExtension.InstallException.ErrorCodes.ERROR_INVALID_DOMAIN ->
                        "Installs are only allowed from addons.mozilla.org"
                    WebExtension.InstallException.ErrorCodes.ERROR_SOFT_BLOCKED ->
                        "Add-on is restricted"
                    WebExtension.InstallException.ErrorCodes.ERROR_USER_CANCELED ->
                        "Installation cancelled"
                    else -> "Could not install add-on (code ${installEx.code})"
                }
            }
            return err?.message?.takeIf { it.isNotBlank() } ?: "Could not install add-on"
        }
    }

    override fun dismissPopup() {
        _activePopupTitle.value = null
        onAttachPopup(null)
        popupSession?.let { s ->
            runCatching {
                s.contentDelegate = null
                s.navigationDelegate = null
                s.close()
            }
        }
        popupSession = null
    }
}
