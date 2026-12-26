// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

/*
 * Adapted from ClintGecko (https://github.com/jhaiian/ClintGecko, (c) jhaiian, GPL-3.0).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.etched.browser.enginegecko

import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.PageTranslationController
import com.etched.browser.engineapi.PageTranslationState
import com.etched.browser.engineapi.TranslationEngine
import com.etched.browser.engineapi.TranslationErrorKind
import com.etched.browser.engineapi.TranslationLanguage
import com.etched.browser.engineapi.TranslationLanguageSetting
import com.etched.browser.engineapi.TranslationLanguageSupport
import com.etched.browser.engineapi.TranslationLanguages
import com.etched.browser.engineapi.TranslationModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.TranslationsController
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class GeckoTranslationEngine(
    private val isRuntimeStarted: () -> Boolean,
) : TranslationEngine {

    @Volatile
    private var offerAutomatically = true

    @Volatile
    private var prefsInitialized = false

    fun applyLazyRuntimePrefs() {
        if (!isRuntimeStarted()) return
        prefsInitialized = true
        runCatching {
            GeckoPreferenceController.setGeckoPref(
                PREF_TRANSLATIONS_ENABLE,
                true,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
            GeckoPreferenceController.setGeckoPref(
                PREF_TRANSLATIONS_AUTO_POPUP,
                offerAutomatically,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
        }
    }

    override fun setOfferAutomatically(enabled: Boolean) {
        offerAutomatically = enabled
        if (!isRuntimeStarted() || !prefsInitialized) return
        runCatching {
            GeckoPreferenceController.setGeckoPref(
                PREF_TRANSLATIONS_AUTO_POPUP,
                enabled,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
        }
    }

    override suspend fun isSupported(): Boolean {
        if (!isRuntimeStarted()) return false
        return runCatchingCancellable {
            TranslationsController.RuntimeTranslation.isTranslationsEngineSupported().awaitResult() == true
        }.getOrDefault(false)
    }

    override suspend fun preferredLanguages(): List<String> {
        if (!isRuntimeStarted()) return emptyList()
        return runCatchingCancellable {
            TranslationsController.RuntimeTranslation.preferredLanguages().awaitResult().orEmpty()
        }.getOrDefault(emptyList())
    }

    override suspend fun supportedLanguages(): TranslationLanguageSupport {
        if (!isRuntimeStarted()) return TranslationLanguageSupport()
        return runCatchingCancellable {
            val support = TranslationsController.RuntimeTranslation.listSupportedLanguages().awaitResult()
                ?: return TranslationLanguageSupport()
            TranslationLanguageSupport(
                fromLanguages = support.fromLanguages.orEmpty().map { it.toApiLanguage() }
                    .sortedBy { it.localizedDisplayName.lowercase(Locale.getDefault()) },
                toLanguages = support.toLanguages.orEmpty().map { it.toApiLanguage() }
                    .sortedBy { it.localizedDisplayName.lowercase(Locale.getDefault()) },
            )
        }.getOrDefault(TranslationLanguageSupport())
    }

    override suspend fun listModels(): List<TranslationModel> {
        if (!isRuntimeStarted()) return emptyList()
        return runCatchingCancellable {
            TranslationsController.RuntimeTranslation.listModelDownloadStates().awaitResult().orEmpty()
                .map { model ->
                    TranslationModel(
                        language = model.language.toApiLanguage(),
                        isDownloaded = model.isDownloaded,
                        sizeBytes = model.size,
                    )
                }
                .sortedBy { it.language.localizedDisplayName.lowercase(Locale.getDefault()) }
        }.getOrDefault(emptyList())
    }

    override suspend fun checkPairDownloadSize(fromLang: String, toLang: String): Long? {
        if (!isRuntimeStarted()) return null
        return runCatchingCancellable {
            TranslationsController.RuntimeTranslation.checkPairDownloadSize(fromLang, toLang).awaitResult()
        }.getOrNull()
    }

    override suspend fun downloadLanguageModel(code: String): Result<Unit> {
        if (!isRuntimeStarted()) return Result.failure(IllegalStateException("Engine not started"))
        return runCatchingCancellable {
            val options = TranslationsController.RuntimeTranslation.ModelManagementOptions.Builder()
                .languageToManage(code)
                .operation(TranslationsController.RuntimeTranslation.DOWNLOAD)
                .operationLevel(TranslationsController.RuntimeTranslation.LANGUAGE)
                .build()
            TranslationsController.RuntimeTranslation.manageLanguageModel(options).awaitResult()
            Unit
        }
    }

    override suspend fun deleteLanguageModel(code: String): Result<Unit> {
        if (!isRuntimeStarted()) return Result.failure(IllegalStateException("Engine not started"))
        return runCatchingCancellable {
            val options = TranslationsController.RuntimeTranslation.ModelManagementOptions.Builder()
                .languageToManage(code)
                .operation(TranslationsController.RuntimeTranslation.DELETE)
                .operationLevel(TranslationsController.RuntimeTranslation.LANGUAGE)
                .build()
            TranslationsController.RuntimeTranslation.manageLanguageModel(options).awaitResult()
            Unit
        }
    }

    override suspend fun deleteAllModels(): Result<Unit> {
        if (!isRuntimeStarted()) return Result.failure(IllegalStateException("Engine not started"))
        return runCatchingCancellable {
            val options = TranslationsController.RuntimeTranslation.ModelManagementOptions.Builder()
                .operation(TranslationsController.RuntimeTranslation.DELETE)
                .operationLevel(TranslationsController.RuntimeTranslation.ALL)
                .build()
            TranslationsController.RuntimeTranslation.manageLanguageModel(options).awaitResult()
            Unit
        }
    }

    override suspend fun getLanguageSetting(code: String): TranslationLanguageSetting {
        if (!isRuntimeStarted()) return TranslationLanguageSetting.OFFER
        return runCatchingCancellable {
            val raw = TranslationsController.RuntimeTranslation.getLanguageSetting(code).awaitResult()
            raw.toLanguageSetting()
        }.getOrDefault(TranslationLanguageSetting.OFFER)
    }

    override suspend fun getLanguageSettings(): Map<String, TranslationLanguageSetting> {
        if (!isRuntimeStarted()) return emptyMap()
        return runCatchingCancellable {
            val raw = TranslationsController.RuntimeTranslation.getLanguageSettings().awaitResult().orEmpty()
            raw.mapValues { (_, value) -> value.toLanguageSetting() }
        }.getOrDefault(emptyMap())
    }

    override suspend fun setLanguageSetting(code: String, setting: TranslationLanguageSetting): Result<Unit> {
        if (!isRuntimeStarted()) return Result.failure(IllegalStateException("Engine not started"))
        return runCatchingCancellable {
            val value = when (setting) {
                TranslationLanguageSetting.ALWAYS -> TranslationsController.RuntimeTranslation.ALWAYS
                TranslationLanguageSetting.OFFER -> TranslationsController.RuntimeTranslation.OFFER
                TranslationLanguageSetting.NEVER -> TranslationsController.RuntimeTranslation.NEVER
            }
            TranslationsController.RuntimeTranslation.setLanguageSettings(code, value).awaitResult()
            Unit
        }
    }

    override suspend fun getNeverTranslateSites(): List<String> {
        if (!isRuntimeStarted()) return emptyList()
        return runCatchingCancellable {
            TranslationsController.RuntimeTranslation.getNeverTranslateSiteList().awaitResult().orEmpty().sorted()
        }.getOrDefault(emptyList())
    }

    override suspend fun setNeverTranslateSite(host: String, never: Boolean): Result<Unit> {
        if (!isRuntimeStarted()) return Result.failure(IllegalStateException("Engine not started"))
        return runCatchingCancellable {
            TranslationsController.RuntimeTranslation.setNeverTranslateSpecifiedSite(never, host).awaitResult()
            Unit
        }
    }

    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }

    private companion object {
        const val PREF_TRANSLATIONS_ENABLE = "browser.translations.enable"
        const val PREF_TRANSLATIONS_AUTO_POPUP = "browser.translations.automaticallyPopup"
    }
}

internal class GeckoSessionPageTranslationController(
    private val tabId: String,
    private val isPrivate: Boolean,
    private val sessionProvider: () -> GeckoSession,
    private val listener: EngineSessionListener,
) : PageTranslationController {

    private val _state = MutableStateFlow(PageTranslationState())
    override val state: StateFlow<PageTranslationState> = _state.asStateFlow()

    @Volatile
    private var offerShownForCurrentPage = false

    fun attachDelegate(session: GeckoSession) {
        session.translationsSessionDelegate = object : TranslationsController.SessionTranslation.Delegate {
            override fun onOfferTranslate(session: GeckoSession) {
                if (offerShownForCurrentPage || _state.value.isNeverTranslateSite) return
                offerShownForCurrentPage = true
                updateState { it.copy(offerPending = true) }
                listener.onTranslationOffer(tabId)
            }

            override fun onExpectedTranslate(session: GeckoSession) {
                // GeckoView invokes onExpectedTranslate on every StateChange with a supported
                // detected language, not only for "Always translate" preferences; Gecko's
                // TranslationsParent handles always-translate automatically.
            }

            override fun onTranslationStateChange(
                session: GeckoSession,
                translationState: TranslationsController.SessionTranslation.TranslationState?,
            ) {
                if (translationState == null) return
                val detected = translationState.detectedLanguages
                val pair = translationState.requestedTranslationPair
                val errStr = translationState.error
                val mappedErr = if (!errStr.isNullOrBlank()) TranslationErrorKind.COULD_NOT_TRANSLATE else null
                updateState { prev ->
                    prev.copy(
                        isEngineReady = translationState.isEngineReady,
                        isDocLangSupported = detected?.isDocLangTagSupported ?: prev.isDocLangSupported,
                        docLangTag = detected?.docLangTag ?: prev.docLangTag,
                        userLangTag = detected?.userLangTag ?: prev.userLangTag,
                        requestedFromLang = pair?.fromLanguage,
                        requestedToLang = pair?.toLanguage,
                        hasVisibleChange = translationState.hasVisibleChange,
                        isTranslating = pair != null && !translationState.hasVisibleChange && errStr.isNullOrBlank(),
                        error = mappedErr ?: if (translationState.hasVisibleChange) null else prev.error,
                        errorMessage = errStr ?: if (translationState.hasVisibleChange) null else prev.errorMessage,
                        offerPending = if (translationState.hasVisibleChange) false else prev.offerPending,
                    )
                }
                if (!isPrivate) {
                    refreshNeverTranslateSiteSetting()
                }
            }
        }
    }

    override fun translate(
        fromLang: String,
        toLang: String,
        downloadModel: Boolean,
        onResult: (Result<Unit>) -> Unit,
    ) {
        val st = sessionProvider().sessionTranslation
        if (st == null) {
            val err = IllegalStateException("Session translation unavailable")
            updateState { it.copy(isTranslating = false, error = TranslationErrorKind.ENGINE_NOT_SUPPORTED, errorMessage = err.message) }
            onResult(Result.failure(err))
            return
        }
        updateState {
            it.copy(
                requestedFromLang = fromLang,
                requestedToLang = toLang,
                isTranslating = true,
                error = null,
                errorMessage = null,
                offerPending = false,
            )
        }
        val opts = TranslationsController.SessionTranslation.TranslationOptions.Builder()
            .downloadModel(downloadModel)
            .build()
        st.translate(fromLang, toLang, opts).then<Void>(
            {
                updateState { it.copy(isTranslating = false) }
                onResult(Result.success(Unit))
                null
            },
            { throwable ->
                val kind = (throwable as? TranslationsController.TranslationsException)?.code.toTranslationErrorKind()
                val msg = throwable?.message ?: kind.toUserMessage()
                updateState { it.copy(isTranslating = false, error = kind, errorMessage = msg) }
                onResult(Result.failure(throwable ?: IllegalStateException(msg)))
                null
            },
        )
    }

    override fun restoreOriginal(onResult: (Result<Unit>) -> Unit) {
        val st = sessionProvider().sessionTranslation
        if (st == null) {
            onResult(Result.failure(IllegalStateException("Session translation unavailable")))
            return
        }
        st.restoreOriginalPage().then<Void>(
            {
                updateState {
                    it.copy(
                        requestedFromLang = null,
                        requestedToLang = null,
                        hasVisibleChange = false,
                        isTranslating = false,
                        error = null,
                        errorMessage = null,
                    )
                }
                onResult(Result.success(Unit))
                null
            },
            { throwable ->
                val kind = (throwable as? TranslationsController.TranslationsException)?.code.toTranslationErrorKind()
                val msg = throwable?.message ?: kind.toUserMessage()
                updateState { it.copy(error = kind, errorMessage = msg) }
                onResult(Result.failure(throwable ?: IllegalStateException(msg)))
                null
            },
        )
    }

    override fun setNeverTranslateSite(never: Boolean, onResult: (Result<Unit>) -> Unit) {
        if (isPrivate) {
            // Never persist site settings for private tabs.
            updateState { it.copy(isNeverTranslateSite = never, offerPending = if (never) false else it.offerPending) }
            onResult(Result.success(Unit))
            return
        }
        val st = sessionProvider().sessionTranslation
        if (st == null) {
            onResult(Result.failure(IllegalStateException("Session translation unavailable")))
            return
        }
        st.setNeverTranslateSiteSetting(never).then<Void>(
            {
                updateState { it.copy(isNeverTranslateSite = never, offerPending = if (never) false else it.offerPending) }
                onResult(Result.success(Unit))
                null
            },
            { throwable ->
                onResult(Result.failure(throwable ?: IllegalStateException("Failed to update site setting")))
                null
            },
        )
    }

    override fun dismissOffer() {
        offerShownForCurrentPage = true
        updateState { it.copy(offerPending = false) }
    }

    override fun reset() {
        offerShownForCurrentPage = false
        val preservedNever = if (isPrivate) _state.value.isNeverTranslateSite else false
        _state.value = PageTranslationState(isNeverTranslateSite = preservedNever)
        listener.onPageTranslationStateChanged(tabId, _state.value)
    }

    private fun refreshNeverTranslateSiteSetting() {
        val st = sessionProvider().sessionTranslation ?: return
        st.neverTranslateSiteSetting.then<Void>(
            { never ->
                if (never != null) {
                    updateState { it.copy(isNeverTranslateSite = never) }
                }
                null
            },
            { null },
        )
    }

    private inline fun updateState(transform: (PageTranslationState) -> PageTranslationState) {
        val updated = transform(_state.value)
        _state.value = updated
        listener.onPageTranslationStateChanged(tabId, updated)
    }
}

private fun TranslationsController.Language?.toApiLanguage(): TranslationLanguage {
    val rawCode = this?.code.orEmpty()
    val display = this?.localizedDisplayName?.takeIf { it.isNotBlank() }
        ?: TranslationLanguages.displayName(rawCode)
    return TranslationLanguage(code = rawCode, localizedDisplayName = display)
}

private fun String?.toLanguageSetting(): TranslationLanguageSetting = when (this) {
    TranslationsController.RuntimeTranslation.ALWAYS -> TranslationLanguageSetting.ALWAYS
    TranslationsController.RuntimeTranslation.NEVER -> TranslationLanguageSetting.NEVER
    else -> TranslationLanguageSetting.OFFER
}

private fun Int?.toTranslationErrorKind(): TranslationErrorKind = when (this) {
    TranslationsController.TranslationsException.ERROR_ENGINE_NOT_SUPPORTED -> TranslationErrorKind.ENGINE_NOT_SUPPORTED
    TranslationsController.TranslationsException.ERROR_COULD_NOT_TRANSLATE -> TranslationErrorKind.COULD_NOT_TRANSLATE
    TranslationsController.TranslationsException.ERROR_COULD_NOT_RESTORE -> TranslationErrorKind.COULD_NOT_RESTORE
    TranslationsController.TranslationsException.ERROR_COULD_NOT_LOAD_LANGUAGES -> TranslationErrorKind.COULD_NOT_LOAD_LANGUAGES
    TranslationsController.TranslationsException.ERROR_LANGUAGE_NOT_SUPPORTED -> TranslationErrorKind.LANGUAGE_NOT_SUPPORTED
    TranslationsController.TranslationsException.ERROR_MODEL_COULD_NOT_RETRIEVE -> TranslationErrorKind.MODEL_COULD_NOT_RETRIEVE
    TranslationsController.TranslationsException.ERROR_MODEL_COULD_NOT_DELETE -> TranslationErrorKind.MODEL_COULD_NOT_DELETE
    TranslationsController.TranslationsException.ERROR_MODEL_COULD_NOT_DOWNLOAD -> TranslationErrorKind.MODEL_COULD_NOT_DOWNLOAD
    TranslationsController.TranslationsException.ERROR_MODEL_LANGUAGE_REQUIRED -> TranslationErrorKind.MODEL_LANGUAGE_REQUIRED
    TranslationsController.TranslationsException.ERROR_MODEL_DOWNLOAD_REQUIRED -> TranslationErrorKind.MODEL_DOWNLOAD_REQUIRED
    TranslationsController.TranslationsException.ERROR_ENGINE_DEACTIVATED -> TranslationErrorKind.ENGINE_DEACTIVATED
    else -> TranslationErrorKind.UNKNOWN
}

private fun TranslationErrorKind.toUserMessage(): String = when (this) {
    TranslationErrorKind.ENGINE_NOT_SUPPORTED -> "On-device translation is not supported on this device."
    TranslationErrorKind.LANGUAGE_NOT_SUPPORTED -> "This language pair is not supported."
    TranslationErrorKind.MODEL_COULD_NOT_DOWNLOAD -> "Could not download language model. Check your connection."
    TranslationErrorKind.MODEL_DOWNLOAD_REQUIRED -> "Language model download is required."
    TranslationErrorKind.COULD_NOT_RESTORE -> "Could not restore the original page."
    else -> "Translation failed."
}

private suspend fun <T> GeckoResult<T>.awaitResult(): T? = suspendCancellableCoroutine { cont ->
    then<Void>(
        { value ->
            if (cont.isActive) cont.resume(value)
            null
        },
        { throwable ->
            if (cont.isActive) cont.resumeWithException(throwable ?: RuntimeException("GeckoResult failed"))
            null
        },
    )
}
