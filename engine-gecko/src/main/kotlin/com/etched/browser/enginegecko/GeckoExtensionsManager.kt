// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.content.Context
import android.graphics.Bitmap
import com.etched.browser.engineapi.BuiltInExtensionSpec
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallEvent
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExtensionPrivateSyncGuard
import com.etched.browser.engineapi.ExtensionPromptKind
import com.etched.browser.engineapi.ExtensionsController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController

class GeckoExtensionsManager(
    context: Context,
    private val runtimeProvider: () -> GeckoRuntime?,
    private val onOpenTab: (String) -> Unit,
    private val onOpenOptions: (extensionId: String, url: String) -> Unit = { _, url ->
        if (url.isNotBlank()) onOpenTab(url)
    },
    private val onAttachPopup: (GeckoSession?) -> Unit,
    private val onExtensionWired: (WebExtension) -> Unit = {},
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

    override fun clearInstallEvent() {
        _installEvents.value = null
    }

    private val rawExtensions = LinkedHashMap<String, WebExtension>()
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
    private val builtInErrors = LinkedHashMap<String, String>()
    private val latestActions = HashMap<String, WebExtension.Action>()
    private val privateSyncGuard = ExtensionPrivateSyncGuard()
    private var popupSession: GeckoSession? = null

    private fun persistExtensionPrefs() {
        prefs.edit()
            .putStringSet("pinned_ids", HashSet(pinnedIds))
            .putStringSet("private_allowed_ids", HashSet(privateAllowedIds))
            .putStringSet("private_configured_ids", HashSet(privateConfiguredIds))
            .putStringSet("disabled_ids", HashSet(disabledIds))
            .apply()
    }

    fun detachRuntime(runtime: GeckoRuntime?) {
        runCatching {
            val ctrl = runtime?.webExtensionController
            ctrl?.promptDelegate = null
            ctrl?.setAddonManagerDelegate(null)
        }
        rawExtensions.values.forEach { ext ->
            runCatching { ext.setActionDelegate(null) }
            runCatching { ext.tabDelegate = null }
            runCatching { ext.setMessageDelegate(null, "etched_shield") }
            runCatching { ext.setMessageDelegate(null, "etched_media") }
            runCatching { ext.setMessageDelegate(null, "etched_theme") }
        }
        rawExtensions.clear()
        runCatching { popupSession?.close() }
        popupSession = null
        onAttachPopup(null)
        _pendingPrompt.value = null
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
                val result = GeckoResult<WebExtension.PermissionPromptResponse>()
                _pendingPrompt.value = ExtensionInstallPrompt(
                    extensionId = extension.id,
                    name = extension.metaData.name ?: extension.id,
                    version = extension.metaData.version ?: "",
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
                    version = extension.metaData.version ?: "",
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
                    version = extension.metaData.version ?: "",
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

            override fun onUninstalled(extension: WebExtension) {
                rawExtensions.remove(extension.id)
                latestActions.remove(extension.id)
                _extensionIcons.value = _extensionIcons.value - extension.id
                publishSnapshot()
            }

            override fun onInstallationFailed(
                extension: WebExtension?,
                exception: WebExtension.InstallException,
            ) {
                if (exception.code == WebExtension.InstallException.ErrorCodes.ERROR_USER_CANCELED) return
                val message = when (exception.code) {
                    WebExtension.InstallException.ErrorCodes.ERROR_BLOCKLISTED ->
                        "Blocked for your security"
                    WebExtension.InstallException.ErrorCodes.ERROR_INCOMPATIBLE ->
                        "Not compatible with this version of Etched"
                    WebExtension.InstallException.ErrorCodes.ERROR_NETWORK_FAILURE ->
                        "Network error while downloading add-on"
                    WebExtension.InstallException.ErrorCodes.ERROR_CORRUPT_FILE,
                    WebExtension.InstallException.ErrorCodes.ERROR_INCORRECT_HASH,
                    -> "Add-on file is corrupted"
                    WebExtension.InstallException.ErrorCodes.ERROR_SIGNEDSTATE_REQUIRED ->
                        "Add-on signature could not be verified"
                    WebExtension.InstallException.ErrorCodes.ERROR_INVALID_DOMAIN ->
                        "Installs are only allowed from addons.mozilla.org"
                    WebExtension.InstallException.ErrorCodes.ERROR_SOFT_BLOCKED ->
                        "Add-on is restricted"
                    else -> "Could not install add-on (code ${exception.code})"
                }
                _installEvents.value = ExtensionInstallEvent.Failed(
                    extensionName = extension?.metaData?.name ?: exception.extensionName,
                    message = message,
                )
            }
        })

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
                ext.metaData.icon?.getBitmap(64)?.accept(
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
                val url = createDetails.url
                if (!url.isNullOrBlank()) onOpenTab(url)
                return GeckoResult.fromValue(null)
            }

            override fun onOpenOptionsPage(source: WebExtension) {
                onOpenOptions(source.id, source.metaData.optionsPageUrl.orEmpty())
            }
        }
    }

    private fun openPopupSession(extension: WebExtension): GeckoResult<GeckoSession> {
        val rt = runtimeProvider() ?: return GeckoResult.fromValue(null)
        popupSession?.close()
        val s = GeckoSession()
        s.open(rt)
        popupSession = s
        _activePopupTitle.value = extension.metaData.name ?: extension.id
        onAttachPopup(s)
        return GeckoResult.fromValue(s)
    }

    fun onBuiltInInstalled(spec: BuiltInExtensionSpec, ext: WebExtension) {
        builtInErrors.remove(spec.id)
        wireExtension(ext)
        val wantEnabled = if (spec.id in disabledIds) false else spec.defaultEnabled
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
                version = meta.version ?: "",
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

    override fun installFromUrl(xpiUrl: String, onComplete: (Result<ExtensionInfo>) -> Unit) {
        val rt = runtimeProvider()
        if (rt == null) {
            onComplete(Result.failure(IllegalStateException("Engine not started")))
            return
        }
        rt.webExtensionController.install(xpiUrl).accept(
            { ext ->
                if (ext != null) {
                    wireExtension(ext)
                    publishSnapshot()
                    val info = _extensions.value.firstOrNull { it.id == ext.id }
                        ?: ExtensionInfo(ext.id, ext.metaData.name ?: ext.id, ext.metaData.version ?: "")
                    onComplete(Result.success(info))
                } else {
                    onComplete(Result.failure(IllegalStateException("Install returned null")))
                }
            },
            { err -> onComplete(Result.failure(err ?: RuntimeException("Install failed"))) },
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
        val url = rawExtensions[id]?.metaData?.optionsPageUrl.orEmpty()
        onOpenOptions(id, url)
    }

    override fun triggerAction(id: String) {
        val action = latestActions[id] ?: return
        action.click()
    }

    override fun dismissPopup() {
        _activePopupTitle.value = null
        onAttachPopup(null)
        popupSession?.close()
        popupSession = null
    }
}
