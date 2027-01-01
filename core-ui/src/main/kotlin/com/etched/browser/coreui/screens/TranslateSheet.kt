// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import com.etched.browser.coreui.components.rememberSyncedTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BackPriority
import com.etched.browser.browser.ProviderAvailability
import com.etched.browser.browser.TranslationSession
import com.etched.browser.browser.TranslationSessionReducer
import com.etched.browser.browser.WebTranslationLanguages
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.theme.EtchedContrast
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.RegisterBackHandler
import com.etched.browser.engineapi.TranslationLanguage
import com.etched.browser.engineapi.TranslationLanguageSetting
import com.etched.browser.engineapi.TranslationLanguageSupport
import com.etched.browser.engineapi.TranslationLanguages
import com.etched.browser.engineapi.TranslationProvider
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

private enum class LanguagePickerTarget {
    NONE,
    FROM,
    TO,
}

@Composable
fun TranslateSheet(
    tabState: TranslationSession,
    isOnDeviceSupported: Boolean,
    defaultProvider: TranslationProvider,
    defaultTargetLang: String,
    onDeviceLanguages: TranslationLanguageSupport,
    languageSettings: Map<String, TranslationLanguageSetting>,
    providerAvailability: (TranslationProvider) -> ProviderAvailability,
    onTranslate: (provider: TranslationProvider, fromLang: String, toLang: String) -> Unit,
    onCancelTranslation: () -> Unit,
    onShowOriginal: () -> Unit,
    onConfirmConsent: (allowAlways: Boolean) -> Unit,
    onCancelConsent: () -> Unit,
    onConfirmMeteredDownload: () -> Unit,
    onCancelMeteredDownload: () -> Unit,
    onSetAlwaysLanguage: (code: String, always: Boolean) -> Unit,
    onSetNeverLanguage: (code: String, never: Boolean) -> Unit,
    onSetNeverSite: (never: Boolean) -> Unit,
    onDismiss: () -> Unit,
    glassEnabled: Boolean,
    glassIntensity: Float,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors

    var selectedProvider by remember(tabState.activeProvider, defaultProvider, isOnDeviceSupported) {
        val initial = tabState.activeProvider ?: defaultProvider
        mutableStateOf(
            if (initial == TranslationProvider.ON_DEVICE && !isOnDeviceSupported) {
                TranslationProvider.YANDEX
            } else {
                initial
            },
        )
    }

    var fromCode by remember(tabState.fromLang, tabState.detectedLang, selectedProvider) {
        mutableStateOf(
            tabState.fromLang
                ?: tabState.detectedLang
                ?: if (selectedProvider == TranslationProvider.ON_DEVICE) "" else "auto",
        )
    }
    var toCode by remember(tabState.toLang, defaultTargetLang) {
        mutableStateOf(tabState.toLang ?: defaultTargetLang)
    }
    var pickerTarget by remember { mutableStateOf(LanguagePickerTarget.NONE) }
    var searchQuery by remember { mutableStateOf("") }
    var liveAnnouncement by remember { mutableStateOf("") }

    LaunchedEffect(tabState.isTranslating, tabState.isTranslated, tabState.toLang) {
        liveAnnouncement = when {
            tabState.isTranslating -> context.getString(R.string.translate_translating)
            tabState.isTranslated && !tabState.toLang.isNullOrBlank() -> {
                val targetCode = tabState.toLang.orEmpty()
                context.getString(
                    R.string.translate_translated_to,
                    TranslationLanguages.displayName(targetCode),
                )
            }
            else -> ""
        }
    }

    RegisterBackHandler(BackPriority.POPUP) {
        if (pickerTarget != LanguagePickerTarget.NONE) {
            pickerTarget = LanguagePickerTarget.NONE
            searchQuery = ""
        } else {
            onDismiss()
        }
    }

    val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
    val maxSheetHeight = com.etched.browser.browser.EtchedAdaptiveLayout.maxOverlayHeightDp(
        windowHeightDp = windowInfo.heightDp,
        defaultFraction = 0.80f,
        isShortHeight = windowInfo.isShortHeight,
    ).dp
    val sheetHaze = dev.chrisbanes.haze.rememberHazeState()
    val layerEntry = com.etched.browser.coreui.theme.rememberBackdropLayer(
        id = "translate_sheet",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.SHEET,
        source = com.etched.browser.coreui.theme.BackdropLayerSource.LiveHaze(sheetHaze),
    )
    val resolvedBackdrop = com.etched.browser.coreui.overlays.resolveOverlayBackdrop(
        layerId = "translate_sheet",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.SHEET,
        zOrder = layerEntry.zOrder,
        sequence = layerEntry.sequence,
    )
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val sheetFill = if (glassEnabled) {
        val adaptedAlpha = if (resolvedBackdrop.averageArgb != null) {
            EtchedContrast.safeGlassAlpha(
                textArgb = scheme.onSurface.toArgb(),
                glassBaseArgb = scheme.surfaceContainerHigh.toArgb(),
                backdropArgb = resolvedBackdrop.averageArgb,
                baseAlpha = tokens.glassTint.alpha,
            )
        } else {
            tokens.glassTint.alpha
        }
        tokens.glassTint.copy(alpha = adaptedAlpha)
    } else {
        scheme.surfaceContainerHigh
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .hazeSource(sheetHaze),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.scrim.copy(alpha = 0.36f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )

        GlassSurface(
            hazeState = resolvedBackdrop.hazeState,
            hasHazeSource = resolvedBackdrop.hasHazeSource,
            backdropSnapshot = resolvedBackdrop.snapshot,
            backdropState = resolvedBackdrop.backdropState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = sheetShape,
            blurRadius = 36.dp,
            elevated = true,
            includeBackdropGrain = true,
            tintOverride = sheetFill,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .widthIn(max = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth)
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = com.etched.browser.coreui.theme.EtchedUiTokens.ScreenMargin, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Polite live region for screen-reader state updates
                if (liveAnnouncement.isNotEmpty()) {
                    Text(
                        text = liveAnnouncement,
                        modifier = Modifier
                            .size(1.dp)
                            .semantics {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = liveAnnouncement
                            },
                    )
                }

                // Header
                com.etched.browser.coreui.components.EtchedControlRow(modifier = Modifier.fillMaxWidth()) {
                    SolarIcon(
                        icon = SolarIcons.GLOBE,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                    )
                    Text(
                        text = stringResource(R.string.translate_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    com.etched.browser.coreui.components.EtchedRoundButton(
                        icon = SolarIcons.CLOSE,
                        contentDescription = "Close",
                        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                        containerColor = scheme.surfaceVariant.copy(alpha = 0.55f),
                        contentColor = scheme.onSurfaceVariant,
                        onClick = onDismiss,
                    )
                }

                if (pickerTarget != LanguagePickerTarget.NONE) {
                    val languages = remember(selectedProvider, pickerTarget, onDeviceLanguages) {
                        when (selectedProvider) {
                            TranslationProvider.ON_DEVICE -> {
                                if (pickerTarget == LanguagePickerTarget.FROM) {
                                    onDeviceLanguages.fromLanguages
                                } else {
                                    onDeviceLanguages.toLanguages
                                }
                            }
                            TranslationProvider.YANDEX -> {
                                val base = WebTranslationLanguages.languagesFor(selectedProvider)
                                if (pickerTarget == LanguagePickerTarget.FROM) {
                                    listOf(TranslationLanguage("auto", context.getString(R.string.translate_auto_detect))) + base
                                } else {
                                    base
                                }
                            }
                        }
                    }
                    val filtered = remember(languages, searchQuery) {
                        val q = searchQuery.trim()
                        if (q.isEmpty()) languages
                        else languages.filter {
                            it.localizedDisplayName.contains(q, ignoreCase = true) ||
                                it.code.contains(q, ignoreCase = true)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(scheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.SEARCH,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                        )
                        Spacer(Modifier.width(8.dp))
                        val searchState = rememberSyncedTextFieldState(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                        )
                        BasicTextField(
                            state = searchState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                            cursorBrush = SolidColor(scheme.primary),
                            modifier = Modifier.weight(1f),
                            decorator = { inner ->
                                if (searchState.text.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.translate_search_languages),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                                inner()
                            },
                        )
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(filtered, key = { it.code }) { lang ->
                            val isSelected = if (pickerTarget == LanguagePickerTarget.FROM) {
                                lang.code == fromCode
                            } else {
                                lang.code == toCode
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isSelected) scheme.primaryContainer else scheme.surface.copy(alpha = 0.35f),
                                    )
                                    .etchedClickable(RoundedCornerShape(14.dp)) {
                                        if (pickerTarget == LanguagePickerTarget.FROM) {
                                            fromCode = lang.code
                                        } else {
                                            toCode = lang.code
                                        }
                                        pickerTarget = LanguagePickerTarget.NONE
                                        searchQuery = ""
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = lang.localizedDisplayName,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                    color = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isSelected) {
                                    SolarIcon(
                                        icon = SolarIcons.CHECK,
                                        contentDescription = "Selected",
                                        tint = scheme.onPrimaryContainer,
                                        modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Provider segmented control (hide On-device if unsupported in this GeckoView build)
                    val providers = remember(isOnDeviceSupported) {
                        if (isOnDeviceSupported) {
                            listOf(TranslationProvider.ON_DEVICE, TranslationProvider.YANDEX)
                        } else {
                            listOf(TranslationProvider.YANDEX)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(scheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        providers.forEach { p ->
                            val avail = providerAvailability(p)
                            val selected = selectedProvider == p
                            val label = when (p) {
                                TranslationProvider.ON_DEVICE -> stringResource(R.string.translate_provider_on_device)
                                TranslationProvider.YANDEX -> stringResource(R.string.translate_provider_yandex)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        when {
                                            selected -> scheme.primaryContainer
                                            else -> scheme.surface.copy(alpha = 0f)
                                        },
                                    )
                                    .etchedClickable(RoundedCornerShape(14.dp), enabled = avail.available) {
                                        selectedProvider = p
                                        if (p != TranslationProvider.ON_DEVICE && fromCode.isBlank()) {
                                            fromCode = "auto"
                                        }
                                    }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = when {
                                        !avail.available -> scheme.onSurfaceVariant.copy(alpha = 0.45f)
                                        selected -> scheme.onPrimaryContainer
                                        else -> scheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    val currentAvail = providerAvailability(selectedProvider)
                    val disabledReason = currentAvail.disabledReason?.takeIf { it.isNotBlank() }
                    if (!currentAvail.available && disabledReason != null) {
                        Text(
                            text = disabledReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.error,
                        )
                    }

                    // From / To language pickers
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LanguageSelectorButton(
                            label = stringResource(R.string.translate_from),
                            value = if (fromCode.isBlank()) {
                                stringResource(R.string.translate_auto_detect)
                            } else {
                                TranslationLanguages.displayName(fromCode)
                            },
                            modifier = Modifier.weight(1f),
                            onClick = { pickerTarget = LanguagePickerTarget.FROM },
                        )
                        LanguageSelectorButton(
                            label = stringResource(R.string.translate_to),
                            value = TranslationLanguages.displayName(toCode),
                            modifier = Modifier.weight(1f),
                            onClick = { pickerTarget = LanguagePickerTarget.TO },
                        )
                    }

                    // Status / Error / Progress
                    if (tabState.isTranslating) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.translate_translating),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                            )
                        }
                    } else if (tabState.isTranslated && !tabState.toLang.isNullOrBlank()) {
                        val fromLabel = tabState.fromLang?.let { TranslationLanguages.displayName(it) }
                            ?: stringResource(R.string.translate_auto_detect)
                        val toLabel = TranslationLanguages.displayName(tabState.toLang.orEmpty())
                        Text(
                            text = stringResource(R.string.translate_translated_status, fromLabel, toLabel),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = scheme.primary,
                        )
                    }

                    val tabError = tabState.error?.takeIf { it.isNotBlank() }
                    if (tabError != null) {
                        Text(
                            text = tabError,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.error,
                        )
                    }

                    // Primary actions driven by TranslationSessionReducer
                    val actions = remember(tabState, selectedProvider, fromCode, toCode, defaultProvider, currentAvail) {
                        TranslationSessionReducer.resolveSheetActions(
                            session = tabState,
                            selectedProvider = selectedProvider,
                            selectedFromLang = fromCode,
                            selectedToLang = toCode,
                            defaultProvider = defaultProvider,
                            availability = currentAvail,
                        )
                    }
                    EtchedControlRow(
                        tier = ControlTier.SMALL,
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
                    ) {
                        if (actions.showOriginalButton) {
                            EtchedActionPill(
                                label = stringResource(R.string.translate_show_original),
                                style = EtchedPillStyle.TONAL,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    liveAnnouncement = context.getString(R.string.translate_showing_original)
                                    onShowOriginal()
                                    onDismiss()
                                },
                            )
                        }
                        if (actions.showCancelButton) {
                            EtchedActionPill(
                                label = stringResource(R.string.translate_cancel),
                                style = EtchedPillStyle.DESTRUCTIVE,
                                modifier = Modifier.weight(1f),
                                onClick = onCancelTranslation,
                            )
                        } else if (actions.showTranslateButton) {
                            EtchedActionPill(
                                label = actions.translateLabel,
                                style = EtchedPillStyle.PRIMARY,
                                enabled = actions.translateEnabled,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val effectiveFrom = if (fromCode.isBlank()) "auto" else fromCode
                                    onTranslate(selectedProvider, effectiveFrom, toCode)
                                },
                            )
                        }
                    }

                    // Preferences toggles (non-private tabs only)
                    val detected = tabState.detectedLang?.takeIf { it.isNotBlank() }
                    if (!tabState.isPrivate) {
                        val langSetting = detected?.let { languageSettings[it] } ?: TranslationLanguageSetting.OFFER
                        if (isOnDeviceSupported && detected != null && selectedProvider == TranslationProvider.ON_DEVICE) {
                            val langName = TranslationLanguages.displayName(detected)
                            TranslateToggleRow(
                                label = stringResource(R.string.translate_always_lang, langName),
                                checked = langSetting == TranslationLanguageSetting.ALWAYS,
                                onCheckedChange = { onSetAlwaysLanguage(detected, it) },
                            )
                            TranslateToggleRow(
                                label = stringResource(R.string.translate_never_lang, langName),
                                checked = langSetting == TranslationLanguageSetting.NEVER,
                                onCheckedChange = { onSetNeverLanguage(detected, it) },
                            )
                        }
                        TranslateToggleRow(
                            label = stringResource(R.string.translate_never_site),
                            checked = tabState.isNeverTranslateSite,
                            onCheckedChange = onSetNeverSite,
                        )
                    }
                }
            }
        }
    }

    // Explicit privacy consent dialog for web providers
    val pendingConsent = tabState.pendingConsent
    if (pendingConsent != null) {
        val providerName = pendingConsent.provider.displayName
        EtchedDialog(
            title = stringResource(R.string.translate_consent_title, providerName),
            message = stringResource(R.string.translate_consent_body, providerName),
            icon = SolarIcons.GLOBE,
            confirmLabel = stringResource(R.string.translate_allow_once),
            dismissLabel = stringResource(R.string.translate_cancel),
            onConfirm = { onConfirmConsent(false) },
            onDismiss = onCancelConsent,
        ) {
            Spacer(Modifier.height(6.dp))
            EtchedActionPill(
                label = stringResource(R.string.translate_always_allow),
                tier = ControlTier.SMALL,
                style = EtchedPillStyle.TONAL,
                modifier = Modifier.fillMaxWidth(),
                onClick = { onConfirmConsent(true) },
            )
        }
    }

    // Metered connection model download confirmation dialog
    val pendingDownload = tabState.pendingModelDownload
    if (pendingDownload != null) {
        val sizeText = Formatter.formatShortFileSize(context, pendingDownload.sizeBytes)
        EtchedDialog(
            title = stringResource(R.string.translate_metered_title),
            message = stringResource(R.string.translate_metered_body, sizeText),
            icon = SolarIcons.DOWNLOAD,
            confirmLabel = stringResource(R.string.translate_download_anyway),
            dismissLabel = stringResource(R.string.translate_cancel),
            onConfirm = onConfirmMeteredDownload,
            onDismiss = onCancelMeteredDownload,
        )
    }
}

@Composable
private fun LanguageSelectorButton(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surfaceVariant.copy(alpha = 0.45f))
            .etchedClickable(RoundedCornerShape(16.dp), onClickLabel = "$label: $value") { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TranslateToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        com.etched.browser.coreui.components.EtchedSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
