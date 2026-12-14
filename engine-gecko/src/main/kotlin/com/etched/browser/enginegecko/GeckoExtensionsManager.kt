// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.content.Context
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallPrompt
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
    private val onAttachPopup: (GeckoSession?) -> Unit,
) : ExtensionsController {

    private val prefs = context.applicationContext.getSharedPreferences("etched_extensions", Context.MODE_PRIVATE)
    private val _extensions = MutableStateFlow<List<ExtensionInfo>>(emptyList())
    override val extensions: StateFlow<List<ExtensionInfo>> = _extensions.asStateFlow()

    private val _pendingPrompt = MutableStateFlow<ExtensionInstallPrompt?>(null)
    override val pendingPrompt: StateFlow<ExtensionInstallPrompt?> = _pendingPrompt.asStateFlow()

    private val _activePopupTitle = MutableStateFlow<String?>(null)
    override val activePopupTitle: StateFlow<String?> = _activePopupTitle.asStateFlow()

    private val rawExtensions = LinkedHashMap<String, WebExtension>()
    private val pinnedIds = LinkedHashSet<String>().apply {
        addAll(prefs.getStringSet("pinned_ids", emptySet()) ?: emptySet())
    }
    private val privateAllowedIds = LinkedHashSet<String>().apply {
        addAll(prefs.getStringSet("private_allowed_ids", emptySet()) ?: emptySet())
    }
    private val latestActions = HashMap<String, WebExtension.Action>()
    private var popupSession: GeckoSession? = null

    private fun persistExtensionPrefs() {
        prefs.edit()
            .putStringSet("pinned_ids", HashSet(pinnedIds))
            .putStringSet("private_allowed_ids", HashSet(privateAllowedIds))
            .apply()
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
                    onResult = { allow, allowInPrivate ->
                        _pendingPrompt.value = null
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
            ): GeckoResult<AllowOrDeny> = GeckoResult.fromValue(AllowOrDeny.ALLOW)

            override fun onOptionalPrompt(
                extension: WebExtension,
                permissions: Array<String>,
                origins: Array<String>,
                dataCollectionPermissions: Array<String>,
            ): GeckoResult<AllowOrDeny> = GeckoResult.fromValue(AllowOrDeny.ALLOW)
        }

        ctrl.setAddonManagerDelegate(object : WebExtensionController.AddonManagerDelegate {
            override fun onReady(extension: WebExtension) {
                wireExtension(extension)
                if (extension.id in privateAllowedIds) {
                    ctrl.setAllowedInPrivateBrowsing(extension, true)
                }
                refresh()
            }
        })

        refresh()
    }

    private fun wireExtension(ext: WebExtension) {
        rawExtensions[ext.id] = ext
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
                val url = source.metaData.optionsPageUrl
                if (!url.isNullOrBlank()) onOpenTab(url)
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

    override fun refresh() {
        val rt = runtimeProvider() ?: return
        rt.webExtensionController.list().accept({ list ->
            rawExtensions.clear()
            list?.forEach { ext ->
                wireExtension(ext)
                if (ext.id in privateAllowedIds) {
                    rt.webExtensionController.setAllowedInPrivateBrowsing(ext, true)
                }
            }
            publishSnapshot()
        }, { })
    }

    private fun publishSnapshot() {
        _extensions.value = rawExtensions.values.map { ext ->
            val meta = ext.metaData
            val action = latestActions[ext.id]
            val enabled = meta.disabledFlags == 0
            ExtensionInfo(
                id = ext.id,
                name = meta.name ?: ext.id,
                version = meta.version ?: "",
                description = meta.description ?: "",
                enabled = enabled,
                allowedInPrivate = ext.id in privateAllowedIds,
                pinned = ext.id in pinnedIds || ext.id.contains("ublock", ignoreCase = true),
                optionsPageUrl = meta.optionsPageUrl,
                badgeText = action?.badgeText,
                hasAction = action != null,
            )
        }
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
        val rt = runtimeProvider() ?: return
        val ext = rawExtensions[id] ?: return
        val call = if (enabled) {
            rt.webExtensionController.enable(ext, WebExtensionController.EnableSource.USER)
        } else {
            rt.webExtensionController.disable(ext, WebExtensionController.EnableSource.USER)
        }
        call.accept({ refresh() }, { })
    }

    override fun setAllowedInPrivate(id: String, allowed: Boolean) {
        val rt = runtimeProvider() ?: return
        val ext = rawExtensions[id] ?: return
        if (allowed) privateAllowedIds.add(id) else privateAllowedIds.remove(id)
        persistExtensionPrefs()
        rt.webExtensionController.setAllowedInPrivateBrowsing(ext, allowed).accept({ refresh() }, { })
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
        val url = ext.metaData.optionsPageUrl
        if (!url.isNullOrBlank()) onOpenTab(url)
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
