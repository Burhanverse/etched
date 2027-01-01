// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.util.Log
import com.etched.browser.engineapi.BlockedNavigationEvent
import com.etched.browser.engineapi.BlockedNavigationKind
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.PopupBlockingPolicy
import com.etched.browser.engineapi.PromptAbuserDetector
import com.etched.browser.engineapi.UrlParser
import com.etched.browser.engineapi.WebChoiceItem
import com.etched.browser.engineapi.WebChoiceMode
import com.etched.browser.engineapi.WebPromptKind
import com.etched.browser.engineapi.WebPromptOutcome
import com.etched.browser.engineapi.WebPromptQueue
import com.etched.browser.engineapi.WebPromptRequest
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

internal fun buildGeckoPromptDelegate(
    tabId: String,
    isDebug: Boolean,
    promptQueue: WebPromptQueue,
    listener: EngineSessionListener,
    effectivePageUrl: () -> String?,
    isPopupBlockingAllowed: (host: String?) -> Boolean,
    shouldAutoConfirmCookieBanner: (url: String?) -> Boolean = { false },
    abuserDetector: PromptAbuserDetector = PromptAbuserDetector(),
): GeckoSession.PromptDelegate = object : GeckoSession.PromptDelegate {
    private fun enqueuePrompt(
        prompt: GeckoSession.PromptDelegate.BasePrompt,
        kind: WebPromptKind,
        mapOutcome: (WebPromptOutcome) -> GeckoSession.PromptDelegate.PromptResponse,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
        val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
        val promptId = UUID.randomUUID().toString()
        val settled = AtomicBoolean(false)
        prompt.setDelegate(
            object : GeckoSession.PromptDelegate.PromptInstanceDelegate {
                override fun onPromptDismiss(p: GeckoSession.PromptDelegate.BasePrompt) {
                    promptQueue.dismissByEngine(promptId)
                    if (settled.compareAndSet(false, true)) {
                        result.complete(if (!p.isComplete) p.dismiss() else null)
                    }
                }
            },
        )
        promptQueue.enqueue(
            WebPromptRequest(
                id = promptId,
                tabId = tabId,
                title = prompt.title.orEmpty(),
                kind = kind,
            ) { outcome ->
                if (settled.compareAndSet(false, true)) {
                    result.complete(if (!prompt.isComplete) mapOutcome(outcome) else null)
                }
            },
        )
        return result
    }

    private fun safeDefaultDismiss(
        name: String,
        prompt: GeckoSession.PromptDelegate.BasePrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
        if (isDebug) Log.d("EtchedPrompt", "Safe-default dismiss for $name on tab $tabId")
        return GeckoResult.fromValue(prompt.dismiss())
    }

    private fun flattenChoices(
        choices: Array<GeckoSession.PromptDelegate.ChoicePrompt.Choice>?,
    ): List<WebChoiceItem> {
        if (choices == null) return emptyList()
        val out = ArrayList<WebChoiceItem>(choices.size)
        for (c in choices) {
            out += WebChoiceItem(
                id = c.id.orEmpty(),
                label = c.label.orEmpty(),
                selected = c.selected,
                disabled = c.disabled,
                isSeparator = c.separator,
            )
            val nested = c.items
            if (nested != null && nested.isNotEmpty()) {
                out.addAll(flattenChoices(nested))
            }
        }
        return out
    }

    override fun onAlertPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.AlertPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        if (abuserDetector.shouldSuppressNext()) {
            safeDefaultDismiss("onAlertPrompt(flood)", prompt)
        } else {
            enqueuePrompt(prompt, WebPromptKind.Alert(prompt.message.orEmpty())) {
                prompt.dismiss()
            }
        }

    override fun onButtonPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.ButtonPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        if (shouldAutoConfirmCookieBanner(effectivePageUrl())) {
            GeckoResult.fromValue(
                prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE),
            )
        } else if (abuserDetector.shouldSuppressNext()) {
            safeDefaultDismiss("onButtonPrompt(flood)", prompt)
        } else {
            enqueuePrompt(prompt, WebPromptKind.Confirm(prompt.message.orEmpty())) { outcome ->
                when (outcome) {
                    is WebPromptOutcome.Button -> prompt.confirm(
                        if (outcome.positive) GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE
                        else GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE,
                    )
                    else -> prompt.dismiss()
                }
            }
        }

    override fun onTextPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.TextPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        if (abuserDetector.shouldSuppressNext()) {
            safeDefaultDismiss("onTextPrompt(flood)", prompt)
        } else {
            enqueuePrompt(
                prompt,
                WebPromptKind.Text(prompt.message.orEmpty(), prompt.defaultValue.orEmpty()),
            ) { outcome ->
                when (outcome) {
                    is WebPromptOutcome.TextValue -> prompt.confirm(outcome.value)
                    else -> prompt.dismiss()
                }
            }
        }

    override fun onChoicePrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.ChoicePrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
        val mode = when (prompt.type) {
            GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE -> WebChoiceMode.MULTIPLE
            GeckoSession.PromptDelegate.ChoicePrompt.Type.SINGLE -> WebChoiceMode.SINGLE
            else -> WebChoiceMode.MENU
        }
        val items = flattenChoices(prompt.choices)
        return enqueuePrompt(
            prompt,
            WebPromptKind.Choice(prompt.message.orEmpty(), mode, items),
        ) { outcome ->
            when (outcome) {
                is WebPromptOutcome.Choices -> {
                    if (mode == WebChoiceMode.MULTIPLE) {
                        prompt.confirm(outcome.selectedIds.toTypedArray())
                    } else {
                        outcome.selectedIds.firstOrNull()?.let { prompt.confirm(it) }
                            ?: prompt.dismiss()
                    }
                }
                else -> prompt.dismiss()
            }
        }
    }

    override fun onAuthPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.AuthPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
        val opts = prompt.authOptions
        val passwordOnly = (opts.flags and
            GeckoSession.PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD) != 0
        return enqueuePrompt(
            prompt,
            WebPromptKind.Auth(
                message = prompt.message.orEmpty(),
                usernameDefault = opts.username.orEmpty(),
                passwordOnly = passwordOnly,
            ),
        ) { outcome ->
            when (outcome) {
                is WebPromptOutcome.AuthCredentials -> {
                    val user = outcome.username
                    if (passwordOnly || user == null) {
                        prompt.confirm(outcome.password)
                    } else {
                        prompt.confirm(user, outcome.password)
                    }
                }
                else -> prompt.dismiss()
            }
        }
    }

    override fun onBeforeUnloadPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        enqueuePrompt(prompt, WebPromptKind.BeforeUnload) { outcome ->
            when (outcome) {
                is WebPromptOutcome.Allow ->
                    prompt.confirm(if (outcome.allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                else -> prompt.dismiss()
            }
        }

    override fun onRepostConfirmPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        enqueuePrompt(prompt, WebPromptKind.RepostConfirm) { outcome ->
            when (outcome) {
                is WebPromptOutcome.Allow ->
                    prompt.confirm(if (outcome.allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                else -> prompt.dismiss()
            }
        }

    override fun onPopupPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.PopupPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
        val pageUrl = effectivePageUrl()
        val pageHost = UrlParser.displayHost(pageUrl.orEmpty()).ifBlank { null }
        if (isPopupBlockingAllowed(pageHost)) {
            val target = prompt.targetUri?.trim().orEmpty()
            if (target.isEmpty() ||
                target.equals("about:blank", ignoreCase = true) ||
                target.equals("about:empty", ignoreCase = true)
            ) {
                if (isDebug) Log.d("EtchedPopup", "onPopupPrompt denied blank target=$target")
                return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))
            }
            if (PopupBlockingPolicy.blocksPopup(
                    linkTapped = false,
                    fromUrl = pageUrl,
                    toUrl = target,
                    sized = false,
                )
            ) {
                if (isDebug) {
                    Log.d(
                        "EtchedPopup",
                        "onPopupPrompt blocked targetHost=${UrlParser.displayHost(target)}",
                    )
                }
                listener.onNavigationBlocked(
                    tabId,
                    BlockedNavigationEvent(
                        url = target,
                        kind = BlockedNavigationKind.POPUP,
                        message = PopupBlockingPolicy.popupBlockedMessage(target),
                    ),
                )
                return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))
            }
            if (isDebug) {
                Log.d(
                    "EtchedPopup",
                    "onPopupPrompt allowed targetHost=${UrlParser.displayHost(target)}",
                )
            }
            return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
        }
        return enqueuePrompt(prompt, WebPromptKind.Popup(prompt.targetUri.orEmpty())) { outcome ->
            when (outcome) {
                is WebPromptOutcome.Allow ->
                    prompt.confirm(if (outcome.allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                else -> prompt.dismiss()
            }
        }
    }

    // PLACEHOLDER(RM-26)
    override fun onColorPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.ColorPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onColorPrompt", prompt)

    // PLACEHOLDER(RM-27)
    override fun onDateTimePrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.DateTimePrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onDateTimePrompt", prompt)

    // PLACEHOLDER(RM-28)
    override fun onFilePrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.FilePrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onFilePrompt", prompt)

    // PLACEHOLDER(RM-28)
    override fun onFolderUploadPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.FolderUploadPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onFolderUploadPrompt", prompt)

    // PLACEHOLDER(RM-29)
    override fun onSharePrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.SharePrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onSharePrompt", prompt)

    // PLACEHOLDER(RM-30)
    override fun onRedirectPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.RedirectPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onRedirectPrompt", prompt)

    // PLACEHOLDER(RM-30)
    override fun onWebAuthnRelatedOriginPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.WebAuthnRelatedOriginPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onWebAuthnRelatedOriginPrompt", prompt)

    // PLACEHOLDER(RM-30)
    override fun onRequestCertificate(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.CertificateRequest,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onRequestCertificate", prompt)

    // PLACEHOLDER(RM-30)
    override fun onLoginSave(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.LoginSaveOption>,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onLoginSave", prompt)

    // PLACEHOLDER(RM-30)
    override fun onAddressSave(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.AddressSaveOption>,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onAddressSave", prompt)

    // PLACEHOLDER(RM-30)
    override fun onCreditCardSave(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.CreditCardSaveOption>,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onCreditCardSave", prompt)

    // PLACEHOLDER(RM-30)
    override fun onLoginSelect(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.LoginSelectOption>,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onLoginSelect", prompt)

    // PLACEHOLDER(RM-30)
    override fun onCreditCardSelect(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.CreditCardSelectOption>,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onCreditCardSelect", prompt)

    // PLACEHOLDER(RM-30)
    override fun onAddressSelect(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.AddressSelectOption>,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onAddressSelect", prompt)

    // PLACEHOLDER(RM-30)
    override fun onSelectIdentityCredentialProvider(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.IdentityCredential.ProviderSelectorPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onSelectIdentityCredentialProvider", prompt)

    // PLACEHOLDER(RM-30)
    override fun onSelectIdentityCredentialAccount(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.IdentityCredential.AccountSelectorPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onSelectIdentityCredentialAccount", prompt)

    // PLACEHOLDER(RM-30)
    override fun onShowPrivacyPolicyIdentityCredential(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.IdentityCredential.PrivacyPolicyPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
        safeDefaultDismiss("onShowPrivacyPolicyIdentityCredential", prompt)
}
