// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.WebTranslationLanguages
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedNavRow
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.engineapi.TranslationLanguageSetting
import com.etched.browser.engineapi.TranslationLanguageSupport
import com.etched.browser.engineapi.TranslationLanguages
import com.etched.browser.engineapi.TranslationModel
import com.etched.browser.engineapi.TranslationProvider

@Composable
fun TranslationSettingsScreen(
    settings: BrowserSettings,
    isOnDeviceSupported: Boolean,
    onDeviceLanguages: TranslationLanguageSupport,
    models: List<TranslationModel>,
    languageSettings: Map<String, TranslationLanguageSetting>,
    neverTranslateSites: List<String>,
    onSetOfferEnabled: (Boolean) -> Unit,
    onSetDefaultProvider: (TranslationProvider) -> Unit,
    onSetTargetLanguage: (String) -> Unit,
    onSetWifiOnly: (Boolean) -> Unit,
    onSetYandexConsent: (Boolean) -> Unit,
    onDownloadModel: (String) -> Unit,
    onDeleteModel: (String) -> Unit,
    onDeleteAllModels: () -> Unit,
    onClearLanguageSetting: (String) -> Unit,
    onRemoveNeverSite: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var showTargetPicker by remember { mutableStateOf(false) }

    val availableProviders = remember(isOnDeviceSupported) {
        if (isOnDeviceSupported) {
            listOf(
                TranslationProvider.ON_DEVICE to context.getString(R.string.translate_provider_on_device),
                TranslationProvider.YANDEX to context.getString(R.string.translate_provider_yandex),
            )
        } else {
            listOf(
                TranslationProvider.YANDEX to context.getString(R.string.translate_provider_yandex),
            )
        }
    }

    val currentProvider = remember(settings.translationDefaultProvider, isOnDeviceSupported) {
        val p = TranslationProvider.fromId(settings.translationDefaultProvider)
        if (p == TranslationProvider.ON_DEVICE && !isOnDeviceSupported) TranslationProvider.YANDEX else p
    }

    val targetLabel = remember(settings.translationTargetLanguage) {
        if (settings.translationTargetLanguage.isBlank()) {
            "System default"
        } else {
            TranslationLanguages.displayName(settings.translationTargetLanguage)
        }
    }

    EtchedPage(
        title = stringResource(R.string.translate_settings_title),
        glassEnabled = settings.glassEnabled,
        onBack = onBack,
    ) {
        SettingsSectionHeader("General")
        EtchedCard(glassEnabled = settings.glassEnabled) {
            SettingsSwitchRow(
                icon = SolarIcons.GLOBE,
                title = stringResource(R.string.translate_settings_offer),
                summary = stringResource(R.string.translate_settings_offer_sub),
                checked = settings.translationOfferEnabled,
                onCheckedChange = onSetOfferEnabled,
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.translate_settings_default_provider),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                )
                SettingsSegmentedChips(
                    options = availableProviders,
                    selected = currentProvider,
                    onSelect = onSetDefaultProvider,
                )
            }

            EtchedNavRow(
                icon = SolarIcons.TUNING,
                title = stringResource(R.string.translate_settings_target_lang),
                value = targetLabel,
                onClick = { showTargetPicker = true },
            )

            if (isOnDeviceSupported) {
                SettingsSwitchRow(
                    icon = SolarIcons.DOWNLOAD,
                    title = stringResource(R.string.translate_settings_wifi_only),
                    summary = stringResource(R.string.translate_settings_wifi_only_sub),
                    checked = settings.translationWifiOnlyModels,
                    onCheckedChange = onSetWifiOnly,
                )
            }
        }

        if (isOnDeviceSupported) {
            SettingsSectionHeader(stringResource(R.string.translate_settings_models))
            EtchedCard(glassEnabled = settings.glassEnabled) {
                if (models.isEmpty()) {
                    Text(
                        text = "No offline language models available yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    if (models.any { it.isDownloaded }) {
                        Button(
                            onClick = onDeleteAllModels,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.errorContainer,
                                contentColor = scheme.onErrorContainer,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.translate_settings_delete_all))
                        }
                    }
                    models.forEach { model ->
                        val sizeText = Formatter.formatShortFileSize(context, model.sizeBytes)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = model.language.localizedDisplayName,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (model.isDownloaded) "Downloaded · $sizeText" else sizeText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            if (model.isDownloaded) {
                                TextButton(onClick = { onDeleteModel(model.language.code) }) {
                                    Text("Delete", color = scheme.error)
                                }
                            } else {
                                TextButton(onClick = { onDownloadModel(model.language.code) }) {
                                    Text("Download")
                                }
                            }
                        }
                    }
                }
            }

            val alwaysLangs = remember(languageSettings) {
                languageSettings.filterValues { it == TranslationLanguageSetting.ALWAYS }.keys.sorted()
            }
            val neverLangs = remember(languageSettings) {
                languageSettings.filterValues { it == TranslationLanguageSetting.NEVER }.keys.sorted()
            }

            if (alwaysLangs.isNotEmpty()) {
                SettingsSectionHeader(stringResource(R.string.translate_settings_always_langs))
                EtchedCard(glassEnabled = settings.glassEnabled) {
                    alwaysLangs.forEach { code ->
                        RemovableSettingRow(
                            label = TranslationLanguages.displayName(code),
                            onRemove = { onClearLanguageSetting(code) },
                        )
                    }
                }
            }

            if (neverLangs.isNotEmpty()) {
                SettingsSectionHeader(stringResource(R.string.translate_settings_never_langs))
                EtchedCard(glassEnabled = settings.glassEnabled) {
                    neverLangs.forEach { code ->
                        RemovableSettingRow(
                            label = TranslationLanguages.displayName(code),
                            onRemove = { onClearLanguageSetting(code) },
                        )
                    }
                }
            }
        }

        if (neverTranslateSites.isNotEmpty()) {
            SettingsSectionHeader(stringResource(R.string.translate_settings_never_sites))
            EtchedCard(glassEnabled = settings.glassEnabled) {
                neverTranslateSites.forEach { host ->
                    RemovableSettingRow(
                        label = host,
                        onRemove = { onRemoveNeverSite(host) },
                    )
                }
            }
        }

        SettingsSectionHeader(stringResource(R.string.translate_settings_web_providers))
        EtchedCard(glassEnabled = settings.glassEnabled) {
            Text(
                text = stringResource(R.string.translate_settings_web_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            SettingsSwitchRow(
                icon = SolarIcons.GLOBE,
                title = "Always allow Yandex Translate",
                summary = if (settings.translationYandexConsent) "Consented for non-private pages" else "Ask before sending pages to Yandex",
                checked = settings.translationYandexConsent,
                onCheckedChange = onSetYandexConsent,
            )
        }
    }

    if (showTargetPicker) {
        val options = remember(onDeviceLanguages) {
            onDeviceLanguages.toLanguages.ifEmpty {
                WebTranslationLanguages.languagesFor(TranslationProvider.YANDEX)
            }
        }
        EtchedDialog(
            title = stringResource(R.string.translate_settings_target_lang),
            confirmLabel = "System default",
            dismissLabel = "Cancel",
            onConfirm = {
                onSetTargetLanguage("")
                showTargetPicker = false
            },
            onDismiss = { showTargetPicker = false },
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(options, key = { it.code }) { lang ->
                    val selected = settings.translationTargetLanguage.equals(lang.code, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) scheme.primaryContainer else scheme.surface.copy(alpha = 0f))
                            .etchedClickable(RoundedCornerShape(12.dp)) {
                                onSetTargetLanguage(lang.code)
                                showTargetPicker = false
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = lang.localizedDisplayName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) {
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
        }
    }
}

@Composable
private fun RemovableSettingRow(
    label: String,
    onRemove: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = onRemove) {
            Text("Remove", color = scheme.error)
        }
    }
}
