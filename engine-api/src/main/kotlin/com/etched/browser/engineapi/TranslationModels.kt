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
package com.etched.browser.engineapi

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class TranslationProvider(val id: String, val displayName: String) {
    ON_DEVICE("on_device", "On-device"),
    YANDEX("yandex", "Yandex"),
    ;

    companion object {
        fun fromId(id: String?): TranslationProvider =
            entries.firstOrNull { it.id == id } ?: ON_DEVICE
    }
}

enum class TranslationLanguageSetting {
    OFFER,
    ALWAYS,
    NEVER,
}

data class TranslationLanguage(
    val code: String,
    val localizedDisplayName: String,
)

data class TranslationLanguageSupport(
    val fromLanguages: List<TranslationLanguage> = emptyList(),
    val toLanguages: List<TranslationLanguage> = emptyList(),
)

data class TranslationModel(
    val language: TranslationLanguage,
    val isDownloaded: Boolean,
    val sizeBytes: Long,
)

enum class TranslationErrorKind {
    UNKNOWN,
    ENGINE_NOT_SUPPORTED,
    COULD_NOT_TRANSLATE,
    COULD_NOT_RESTORE,
    COULD_NOT_LOAD_LANGUAGES,
    LANGUAGE_NOT_SUPPORTED,
    MODEL_COULD_NOT_RETRIEVE,
    MODEL_COULD_NOT_DELETE,
    MODEL_COULD_NOT_DOWNLOAD,
    MODEL_LANGUAGE_REQUIRED,
    MODEL_DOWNLOAD_REQUIRED,
    ENGINE_DEACTIVATED,
}

data class PageTranslationState(
    val isEngineReady: Boolean = false,
    val isDocLangSupported: Boolean = false,
    val docLangTag: String? = null,
    val userLangTag: String? = null,
    val requestedFromLang: String? = null,
    val requestedToLang: String? = null,
    val hasVisibleChange: Boolean = false,
    val isTranslating: Boolean = false,
    val error: TranslationErrorKind? = null,
    val errorMessage: String? = null,
    val isNeverTranslateSite: Boolean = false,
    val offerPending: Boolean = false,
) {
    val isTranslated: Boolean
        get() = hasVisibleChange && requestedToLang != null

    val isReadyForManualTranslate: Boolean
        get() = isEngineReady && isDocLangSupported && !docLangTag.isNullOrBlank()
}

object TranslationLanguages {
    fun normalizeTag(tag: String?): String {
        if (tag.isNullOrBlank()) return ""
        return tag.trim().replace('_', '-').lowercase(Locale.ROOT)
    }

    fun baseLanguage(tag: String?): String {
        val norm = normalizeTag(tag)
        if (norm.isEmpty()) return ""
        val dash = norm.indexOf('-')
        return if (dash > 0) norm.substring(0, dash) else norm
    }

    fun sameLanguage(a: String?, b: String?): Boolean {
        val na = normalizeTag(a)
        val nb = normalizeTag(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb) return true
        // Preserve distinct Chinese scripts when both specify a subtag (zh-Hans vs zh-Hant)
        if (na.startsWith("zh-") && nb.startsWith("zh-")) {
            return na == nb
        }
        return baseLanguage(na) == baseLanguage(nb)
    }

    fun displayName(code: String, locale: Locale = Locale.getDefault()): String {
        val clean = code.trim()
        if (clean.isEmpty()) return ""
        if (clean.equals("auto", ignoreCase = true)) return "Auto-detect"
        val loc = Locale.forLanguageTag(clean.replace('_', '-'))
        val name = loc.getDisplayName(locale).takeIf { it.isNotBlank() && !it.equals(clean, ignoreCase = true) }
        return name?.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() } ?: clean
    }

    fun findCompatible(code: String?, available: List<TranslationLanguage>): TranslationLanguage? {
        if (code.isNullOrBlank() || available.isEmpty()) return null
        val norm = normalizeTag(code)
        available.firstOrNull { normalizeTag(it.code) == norm }?.let { return it }
        val base = baseLanguage(norm)
        if (base.isEmpty()) return null
        return available.firstOrNull { baseLanguage(it.code) == base }
    }
}

interface PageTranslationController {
    val state: StateFlow<PageTranslationState>

    fun translate(
        fromLang: String,
        toLang: String,
        downloadModel: Boolean = true,
        onResult: (Result<Unit>) -> Unit = {},
    )

    fun restoreOriginal(onResult: (Result<Unit>) -> Unit = {})

    fun setNeverTranslateSite(never: Boolean, onResult: (Result<Unit>) -> Unit = {})

    fun dismissOffer()

    fun reset()
}

object NoOpPageTranslationController : PageTranslationController {
    private val _state = MutableStateFlow(PageTranslationState())
    override val state: StateFlow<PageTranslationState> = _state.asStateFlow()
    override fun translate(fromLang: String, toLang: String, downloadModel: Boolean, onResult: (Result<Unit>) -> Unit) {
        onResult(Result.failure(UnsupportedOperationException("Translation unavailable")))
    }

    override fun restoreOriginal(onResult: (Result<Unit>) -> Unit) {
        onResult(Result.success(Unit))
    }

    override fun setNeverTranslateSite(never: Boolean, onResult: (Result<Unit>) -> Unit) {
        onResult(Result.success(Unit))
    }

    override fun dismissOffer() = Unit
    override fun reset() = Unit
}

interface TranslationEngine {
    fun setOfferAutomatically(enabled: Boolean)
    suspend fun isSupported(): Boolean
    suspend fun preferredLanguages(): List<String>
    suspend fun supportedLanguages(): TranslationLanguageSupport
    suspend fun listModels(): List<TranslationModel>
    suspend fun checkPairDownloadSize(fromLang: String, toLang: String): Long?
    suspend fun downloadLanguageModel(code: String): Result<Unit>
    suspend fun deleteLanguageModel(code: String): Result<Unit>
    suspend fun deleteAllModels(): Result<Unit>
    suspend fun getLanguageSetting(code: String): TranslationLanguageSetting
    suspend fun getLanguageSettings(): Map<String, TranslationLanguageSetting>
    suspend fun setLanguageSetting(code: String, setting: TranslationLanguageSetting): Result<Unit>
    suspend fun getNeverTranslateSites(): List<String>
    suspend fun setNeverTranslateSite(host: String, never: Boolean): Result<Unit>
}

object NoOpTranslationEngine : TranslationEngine {
    override fun setOfferAutomatically(enabled: Boolean) = Unit
    override suspend fun isSupported(): Boolean = false
    override suspend fun preferredLanguages(): List<String> = emptyList()
    override suspend fun supportedLanguages(): TranslationLanguageSupport = TranslationLanguageSupport()
    override suspend fun listModels(): List<TranslationModel> = emptyList()
    override suspend fun checkPairDownloadSize(fromLang: String, toLang: String): Long? = null
    override suspend fun downloadLanguageModel(code: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Translation unavailable"))

    override suspend fun deleteLanguageModel(code: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Translation unavailable"))

    override suspend fun deleteAllModels(): Result<Unit> =
        Result.failure(UnsupportedOperationException("Translation unavailable"))

    override suspend fun getLanguageSetting(code: String): TranslationLanguageSetting = TranslationLanguageSetting.OFFER
    override suspend fun getLanguageSettings(): Map<String, TranslationLanguageSetting> = emptyMap()
    override suspend fun setLanguageSetting(code: String, setting: TranslationLanguageSetting): Result<Unit> =
        Result.success(Unit)

    override suspend fun getNeverTranslateSites(): List<String> = emptyList()
    override suspend fun setNeverTranslateSite(host: String, never: Boolean): Result<Unit> = Result.success(Unit)
}
