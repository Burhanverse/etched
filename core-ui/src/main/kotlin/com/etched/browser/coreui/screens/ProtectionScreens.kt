// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.RemoteFilterFetcher
import com.etched.browser.browser.blocker.WebsiteBlockerUiState
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.rememberSyncedTextFieldState
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.engineapi.BlockedRequestCategory
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.CookieBannerMode
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.FilterRuleConfig
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.ShieldStatus

private enum class ShieldRuleFilter { ALL, BLOCK, ALLOW }

@Composable
private fun ShieldTonalTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: SolarIcons? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
            .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
            .background(scheme.surfaceContainerHighest.copy(alpha = 0.65f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            SolarIcon(
                icon = leadingIcon,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(EtchedUiTokens.MediumControlIconSize),
            )
            Spacer(Modifier.width(10.dp))
        }
        val textState = rememberSyncedTextFieldState(value = value, onValueChange = onValueChange)
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                state = textState,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                cursorBrush = SolidColor(scheme.primary),
                modifier = Modifier.fillMaxWidth(),
                decorator = { inner ->
                    if (textState.text.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                },
            )
        }
        if (textState.text.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(EtchedUiTokens.SmallControlHeight)
                    .etchedClickable(CircleShape, onClickLabel = "Clear input") {
                        textState.clearText()
                        onValueChange("")
                    },
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    icon = SolarIcons.OUTLINE_CLOSE,
                    contentDescription = "Clear",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EtchedShieldPage(
    settings: BrowserSettings,
    config: FilterRuleConfig,
    totalBlockedCount: Int,
    blockedCategoryCounts: Map<BlockedRequestCategory, Int> = emptyMap(),
    websiteBlockerState: WebsiteBlockerUiState = WebsiteBlockerUiState(),
    glassEnabled: Boolean,
    activeProfileId: String = DEFAULT_PROFILE_ID,
    activeProfileName: String = "Default",
    ublockInstalled: Boolean = false,
    onToggleMaster: (Boolean) -> Unit,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onUpdateConfig: ((FilterRuleConfig) -> FilterRuleConfig) -> Unit,
    onOpenLists: () -> Unit,
    onOpenCustomRules: () -> Unit,
    onOpenAllowlist: () -> Unit,
    onOpenWebsiteBlocker: () -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val status = config.shieldStatus(
        linkCleaningEnabled = settings.linkCleaningEnabled,
        popupBlockingEnabled = settings.popupBlockingEnabled,
    )
    val enabledRemotes = config.remoteLists.count { it.enabled }
    val profileAllowlist = config.allowlistedSitesFor(activeProfileId)
    val cookieSitesOff = config.cookieBannerSitesOffFor(activeProfileId)
    val blockerProfile = websiteBlockerState.config.forProfile(activeProfileId)

    val statusContainer = when (status) {
        ShieldStatus.ON -> scheme.primaryContainer
        ShieldStatus.PARTIAL -> scheme.secondaryContainer
        ShieldStatus.OFF -> scheme.surfaceContainerHighest
    }
    val statusContent = when (status) {
        ShieldStatus.ON -> scheme.onPrimaryContainer
        ShieldStatus.PARTIAL -> scheme.onSecondaryContainer
        ShieldStatus.OFF -> scheme.onSurfaceVariant
    }
    val statusTitle = when (status) {
        ShieldStatus.ON -> "Shield is on"
        ShieldStatus.PARTIAL -> "Partial protection"
        ShieldStatus.OFF -> "Shield is off"
    }
    val statusSubtitle = when {
        totalBlockedCount > 0 -> "$totalBlockedCount blocked this session"
        status == ShieldStatus.OFF -> "Turn back on to restore your previous choices"
        else -> "No requests blocked yet this session"
    }

    EtchedPage(title = "Etched Shield", glassEnabled = glassEnabled, onBack = onBack) {
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(EtchedUiTokens.AppIconTileSize)
                        .clip(CircleShape)
                        .background(statusContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        icon = if (status == ShieldStatus.OFF) SolarIcons.BROKEN_SHIELD else SolarIcons.SHIELD,
                        contentDescription = null,
                        tint = statusContent,
                        modifier = Modifier.size(EtchedUiTokens.MediumControlIconSize),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    Text(
                        text = statusSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = status != ShieldStatus.OFF,
                    onCheckedChange = onToggleMaster,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = scheme.onPrimary,
                        checkedTrackColor = scheme.primary,
                        uncheckedThumbColor = scheme.outline,
                        uncheckedTrackColor = scheme.surfaceContainerHighest,
                    ),
                )
            }
            val realCats = BlockedRequestCategory.entries.mapNotNull { cat ->
                val count = blockedCategoryCounts[cat] ?: 0
                if (count > 0) cat to count else null
            }
            if (realCats.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    realCats.forEach { (cat, count) ->
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(scheme.surfaceContainerHighest.copy(alpha = 0.72f))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "${cat.label}: $count",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Master switch and per-site pause never disable Website blocker.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }

        SettingsCategoryLabel("Ads & trackers")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "EasyList Core (Ads)",
                summary = if (config.easyListEnabled) "Active · Ad networks & banners" else "Off",
                checked = config.easyListEnabled,
                onCheckedChange = { en ->
                    onUpdateConfig {
                        val base = if (en) it.withFeatureActive() else it
                        base.copy(easyListEnabled = en)
                    }
                },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.LOCK,
                title = "EasyPrivacy Core (Trackers)",
                summary = if (config.easyPrivacyEnabled) "Active · Analytics & pixels" else "Off",
                checked = config.easyPrivacyEnabled,
                onCheckedChange = { en ->
                    onUpdateConfig {
                        val base = if (en) it.withFeatureActive() else it
                        base.copy(easyPrivacyEnabled = en)
                    }
                },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Cosmetic ad hiding",
                summary = if (config.cosmeticFiltersEnabled) "Active · Hides empty ad slots" else "Off",
                checked = config.cosmeticFiltersEnabled,
                onCheckedChange = { en ->
                    onUpdateConfig {
                        val base = if (en) it.withFeatureActive() else it
                        base.copy(cosmeticFiltersEnabled = en)
                    }
                },
            )
            SettingsGroupRow(
                icon = SolarIcons.GLOBE,
                title = "Filter lists",
                summary = when {
                    config.remoteLists.isEmpty() -> "No remote lists added"
                    enabledRemotes == 0 -> "${config.remoteLists.size} added · all off"
                    else -> "$enabledRemotes of ${config.remoteLists.size} active"
                },
                showChevron = true,
                onClick = onOpenLists,
            )
            SettingsGroupRow(
                icon = SolarIcons.TUNING,
                title = "Custom rules & tester",
                summary = when {
                    config.customRules.isEmpty() -> "No custom rules"
                    !config.customRulesEnabled -> "${config.customRules.size} rules · paused"
                    else -> "${config.customRules.size} rules active"
                },
                showChevron = true,
                onClick = onOpenCustomRules,
            )
            SettingsGroupRow(
                icon = SolarIcons.BROKEN_SHIELD,
                title = "Paused sites",
                summary = if (profileAllowlist.isEmpty()) {
                    "None for $activeProfileName"
                } else {
                    "${profileAllowlist.size} paused for $activeProfileName"
                },
                showChevron = true,
                onClick = onOpenAllowlist,
            )
            if (ublockInstalled && (config.autoconsentEnabled || config.cosmeticFiltersEnabled)) {
                Text(
                    text = "uBlock Origin is active. You can keep both on or turn these off if uBlock already handles them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp),
                )
            }
        }

        SettingsCategoryLabel("Annoyances")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            SettingsExpandingPill(
                title = "Cookie banners",
                options = listOf(
                    CookieBannerMode.DECLINE to "Reject all",
                    CookieBannerMode.ACCEPT to "Accept all",
                    CookieBannerMode.OFF to "Off",
                ),
                selected = config.cookieBannerMode,
                helperText = when (config.cookieBannerMode) {
                    CookieBannerMode.DECLINE -> "Automatically rejects optional cookies on supported banners."
                    CookieBannerMode.ACCEPT -> "Automatically accepts cookie banners to dismiss them."
                    CookieBannerMode.OFF -> "Leaves cookie banners for you to answer."
                },
                onSelect = { mode ->
                    onUpdateConfig {
                        val base = if (mode != CookieBannerMode.OFF) it.withFeatureActive() else it
                        base.withCookieBannerMode(mode)
                    }
                },
            )
            if (cookieSitesOff.isNotEmpty() && config.cookieBannerMode != CookieBannerMode.OFF) {
                Text(
                    text = "Left alone on: ${cookieSitesOff.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                )
            }
            SettingsGroupSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Block popups & redirects",
                summary = if (settings.popupBlockingEnabled) {
                    "Active · Stops unsolicited popups & redirects"
                } else {
                    "Off"
                },
                checked = settings.popupBlockingEnabled,
                onCheckedChange = { en ->
                    if (en && !config.masterEnabled) {
                        onUpdateConfig { it.withFeatureActive() }
                    }
                    onUpdateSettings { s -> s.copy(popupBlockingEnabled = en) }
                },
            )
        }

        SettingsCategoryLabel("Links")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.GLOBE,
                title = "Clean tracking links",
                summary = if (settings.linkCleaningEnabled) {
                    "Active · Strips tracking parameters & unwraps redirects"
                } else {
                    "Off"
                },
                checked = settings.linkCleaningEnabled,
                onCheckedChange = { en ->
                    if (en && !config.masterEnabled) {
                        onUpdateConfig { it.withFeatureActive() }
                    }
                    onUpdateSettings { s -> s.copy(linkCleaningEnabled = en) }
                },
            )
        }

        SettingsCategoryLabel("Website blocker")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            val blockerSummary = if (!blockerProfile.enabled) {
                "Off for $activeProfileName · Managed separately"
            } else {
                val catCount = blockerProfile.enabledCategories.size
                val customCount = blockerProfile.customBlockedSites.size
                "On · $catCount categories · $customCount custom ($activeProfileName)"
            }
            SettingsGroupRow(
                icon = SolarIcons.LOCK,
                title = "Website blocker",
                summary = blockerSummary,
                showChevron = true,
                onClick = onOpenWebsiteBlocker,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShieldRemoteListsPage(
    config: FilterRuleConfig,
    glassEnabled: Boolean,
    syncingRemoteIds: Set<String> = emptySet(),
    onAddRemoteList: (url: String, name: String, onError: (String?) -> Unit) -> Unit = { _, _, _ -> },
    onToggleRemoteList: (id: String, enabled: Boolean) -> Unit = { _, _ -> },
    onRefreshRemoteList: (id: String) -> Unit = {},
    onRefreshAllRemoteLists: () -> Unit = {},
    onRemoveRemoteList: (id: String) -> Unit = {},
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var remoteUrlInput by remember { mutableStateOf("") }
    var remoteNameInput by remember { mutableStateOf("") }
    var addingRemote by remember { mutableStateOf(false) }
    var remoteError by remember { mutableStateOf<String?>(null) }

    EtchedPage(title = "Filter lists", glassEnabled = glassEnabled, onBack = onBack) {
        SettingsCategoryLabel("Add remote list")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            Text(
                text = "Add GitHub hosts files, domain lists, or EasyList URLs (HTTPS).",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            ShieldTonalTextField(
                value = remoteUrlInput,
                onValueChange = {
                    remoteUrlInput = it
                    remoteError = null
                },
                placeholder = "https://github.com/user/repo/blob/main/hosts",
                leadingIcon = SolarIcons.GLOBE,
            )
            Spacer(Modifier.height(8.dp))
            ShieldTonalTextField(
                value = remoteNameInput,
                onValueChange = { remoteNameInput = it },
                placeholder = "List name (optional)",
            )
            Spacer(Modifier.height(8.dp))
            EtchedActionPill(
                label = if (addingRemote) "Downloading…" else "Add & download",
                tier = ControlTier.SMALL,
                style = EtchedPillStyle.PRIMARY,
                enabled = remoteUrlInput.trim().isNotEmpty() && !addingRemote,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val url = remoteUrlInput.trim()
                    if (url.isNotEmpty() && !addingRemote) {
                        addingRemote = true
                        remoteError = null
                        onAddRemoteList(url, remoteNameInput.trim()) { err ->
                            addingRemote = false
                            if (err == null) {
                                remoteUrlInput = ""
                                remoteNameInput = ""
                            } else {
                                remoteError = err
                            }
                        }
                    }
                },
            )
            if (remoteError != null) {
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
                        .background(scheme.errorContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = remoteError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onErrorContainer,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Popular presets",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RemoteFilterFetcher.PRESETS.forEach { preset ->
                    val alreadyAdded = config.remoteLists.any { it.url.equals(preset.url, ignoreCase = true) }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (alreadyAdded) scheme.primaryContainer
                                else scheme.surfaceContainerHighest.copy(alpha = 0.72f),
                            )
                            .etchedClickable(
                                shape = CircleShape,
                                enabled = !alreadyAdded && !addingRemote,
                                onClickLabel = "Add ${preset.name}",
                            ) {
                                addingRemote = true
                                remoteError = null
                                onAddRemoteList(preset.url, preset.name) { err ->
                                    addingRemote = false
                                    remoteError = err
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = if (alreadyAdded) "✓ ${preset.name}" else preset.name,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (alreadyAdded) scheme.onPrimaryContainer else scheme.onSurface,
                        )
                    }
                }
            }
        }

        if (config.remoteLists.isNotEmpty()) {
            SettingsCategoryLabel("Installed lists")
            SettingsGroupedCard(glassEnabled = glassEnabled) {
                val busy = syncingRemoteIds.isNotEmpty()
                EtchedActionPill(
                    label = if (busy) "Syncing…" else "Refresh all lists",
                    tier = ControlTier.SMALL,
                    style = EtchedPillStyle.SECONDARY,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onRefreshAllRemoteLists,
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    config.remoteLists.forEach { list ->
                        val isSyncing = list.id in syncingRemoteIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
                                .background(scheme.surfaceContainerHighest.copy(alpha = 0.6f))
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = list.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = when {
                                        isSyncing -> "Syncing…"
                                        list.lastError != null -> "${list.ruleCount} rules · ${list.lastError}"
                                        else -> "${list.ruleCount} rules"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (!isSyncing && list.lastError != null) scheme.error else scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = list.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Switch(
                                checked = list.enabled,
                                onCheckedChange = { en -> onToggleRemoteList(list.id, en) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = scheme.onPrimary,
                                    checkedTrackColor = scheme.primary,
                                    uncheckedThumbColor = scheme.outline,
                                    uncheckedTrackColor = scheme.surfaceContainerHighest,
                                ),
                            )
                            EtchedRoundButton(
                                icon = SolarIcons.RELOAD,
                                contentDescription = "Refresh ${list.name}",
                                tier = ControlTier.SMALL,
                                enabled = !isSyncing,
                                contentColor = scheme.onSurfaceVariant,
                                onClick = { onRefreshRemoteList(list.id) },
                            )
                            EtchedRoundButton(
                                icon = SolarIcons.TRASH,
                                contentDescription = "Remove ${list.name}",
                                tier = ControlTier.SMALL,
                                enabled = !isSyncing,
                                contentColor = scheme.error,
                                onClick = { onRemoveRemoteList(list.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ShieldCustomRulesPage(
    config: FilterRuleConfig,
    glassEnabled: Boolean,
    onTestUrl: (String) -> String? = { null },
    onUpdateConfig: ((FilterRuleConfig) -> FilterRuleConfig) -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var ruleInput by remember { mutableStateOf("") }
    var testQuery by remember { mutableStateOf("") }
    var ruleFilter by remember { mutableStateOf(ShieldRuleFilter.ALL) }
    var ruleSearch by remember { mutableStateOf("") }

    val filteredRules = remember(config.customRules, ruleFilter, ruleSearch) {
        val q = ruleSearch.trim().lowercase()
        config.customRules.filter { rule ->
            val matchesType = when (ruleFilter) {
                ShieldRuleFilter.ALL -> true
                ShieldRuleFilter.ALLOW -> rule.startsWith("@@")
                ShieldRuleFilter.BLOCK -> !rule.startsWith("@@")
            }
            val matchesQuery = q.isEmpty() || rule.lowercase().contains(q)
            matchesType && matchesQuery
        }
    }

    EtchedPage(title = "Custom rules", glassEnabled = glassEnabled, onBack = onBack) {
        SettingsCategoryLabel("Rule engine")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.TUNING,
                title = "Apply custom rules",
                summary = if (config.customRulesEnabled) {
                    "${config.customRules.size} rules active"
                } else {
                    "Paused · ${config.customRules.size} rules saved"
                },
                checked = config.customRulesEnabled,
                onCheckedChange = { en ->
                    onUpdateConfig {
                        val base = if (en) it.withFeatureActive() else it
                        base.copy(customRulesEnabled = en)
                    }
                },
            )
        }

        SettingsCategoryLabel("Test a URL or domain")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            ShieldTonalTextField(
                value = testQuery,
                onValueChange = { testQuery = it },
                placeholder = "ads.doubleclick.net",
                leadingIcon = SolarIcons.SEARCH,
            )
            val trimmedTest = testQuery.trim()
            if (trimmedTest.isNotEmpty()) {
                val matched = remember(trimmedTest, config) { onTestUrl(trimmedTest) }
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (matched != null) scheme.errorContainer else scheme.primaryContainer)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = if (matched != null) "Blocked · $matched" else "Allowed by current rules",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (matched != null) scheme.onErrorContainer else scheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        SettingsCategoryLabel("Custom rules")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            Text(
                text = "||domain.com^ to block, @@||domain.com^ to allow, or /path",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            ShieldTonalTextField(
                value = ruleInput,
                onValueChange = { ruleInput = it },
                placeholder = "||tracker.example.com^",
            )
            Spacer(Modifier.height(8.dp))
            EtchedActionPill(
                label = "Add rule",
                tier = ControlTier.SMALL,
                style = EtchedPillStyle.PRIMARY,
                enabled = ruleInput.trim().isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val trimmed = ruleInput.trim()
                    if (trimmed.isNotEmpty() && trimmed !in config.customRules) {
                        onUpdateConfig { it.copy(customRules = it.customRules + trimmed) }
                        ruleInput = ""
                    }
                },
            )
            if (config.customRules.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                SettingsSegmentedChips(
                    options = listOf(
                        ShieldRuleFilter.ALL to "All",
                        ShieldRuleFilter.BLOCK to "Block",
                        ShieldRuleFilter.ALLOW to "Allow",
                    ),
                    selected = ruleFilter,
                    onSelect = { ruleFilter = it },
                )
                if (config.customRules.size > 4) {
                    Spacer(Modifier.height(10.dp))
                    ShieldTonalTextField(
                        value = ruleSearch,
                        onValueChange = { ruleSearch = it },
                        placeholder = "Search rules",
                        leadingIcon = SolarIcons.SEARCH,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    filteredRules.forEach { rule ->
                        val isAllowRule = rule.startsWith("@@")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
                                .background(scheme.surfaceContainerHighest.copy(alpha = 0.6f))
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isAllowRule) scheme.tertiaryContainer else scheme.primaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = if (isAllowRule) "Allow" else "Block",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isAllowRule) scheme.onTertiaryContainer else scheme.onPrimaryContainer,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = rule,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            EtchedRoundButton(
                                icon = SolarIcons.TRASH,
                                contentDescription = "Remove rule",
                                tier = ControlTier.SMALL,
                                contentColor = scheme.error,
                                onClick = { onUpdateConfig { it.copy(customRules = it.customRules - rule) } },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ShieldAllowlistPage(
    config: FilterRuleConfig,
    activeProfileId: String = DEFAULT_PROFILE_ID,
    activeProfileName: String = "Default",
    glassEnabled: Boolean,
    onUpdateConfig: ((FilterRuleConfig) -> FilterRuleConfig) -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val profileAllowlist = config.allowlistedSitesFor(activeProfileId)
    val cookieSitesOff = config.cookieBannerSitesOffFor(activeProfileId)

    EtchedPage(title = "Paused sites", glassEnabled = glassEnabled, onBack = onBack) {
        SettingsCategoryLabel("Shield paused ($activeProfileName)")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            if (profileAllowlist.isEmpty()) {
                Text(
                    text = "No paused sites for $activeProfileName. Pause Etched Shield on any site to exempt it without disabling Website blocker.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    profileAllowlist.forEach { site ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
                                .background(scheme.surfaceContainerHighest.copy(alpha = 0.6f))
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = site,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            EtchedRoundButton(
                                icon = SolarIcons.OUTLINE_CLOSE,
                                contentDescription = "Remove $site from paused sites",
                                tier = ControlTier.SMALL,
                                contentColor = scheme.onSurfaceVariant,
                                onClick = { onUpdateConfig { it.removeAllowlistedSite(activeProfileId, site) } },
                            )
                        }
                    }
                }
            }
        }

        if (cookieSitesOff.isNotEmpty()) {
            SettingsCategoryLabel("Cookie banners left alone ($activeProfileName)")
            SettingsGroupedCard(glassEnabled = glassEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    cookieSitesOff.forEach { site ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
                                .background(scheme.surfaceContainerHighest.copy(alpha = 0.6f))
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = site,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            EtchedRoundButton(
                                icon = SolarIcons.OUTLINE_CLOSE,
                                contentDescription = "Re-enable cookie banner handling for $site",
                                tier = ControlTier.SMALL,
                                contentColor = scheme.onSurfaceVariant,
                                onClick = { onUpdateConfig { it.toggleCookieBannerSiteOff(activeProfileId, site) } },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EtchedShieldCard(
    host: String,
    isSecure: Boolean = true,
    isExtensionPage: Boolean = false,
    events: List<BlockedRequestEvent>,
    customRules: List<String> = emptyList(),
    isAllowlisted: Boolean,
    websiteBlockerEnabled: Boolean = false,
    glassEnabled: Boolean,
    cookieBannerEnabledForSite: Boolean? = null,
    onToggleCookieBannersForSite: (() -> Unit)? = null,
    onToggleAllowlist: () -> Unit,
    onBlockHostRule: (String) -> Unit,
    onAllowHostRule: (String) -> Unit = {},
    onOpenEtchedShield: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val countsByCat = remember(events) {
        BlockedRequestCategory.entries.mapNotNull { cat ->
            val n = events.count { it.category == cat }
            if (n > 0) cat to n else null
        }
    }
    val uniqueHosts = remember(events) {
        events.groupBy { it.host }.entries.take(15)
    }

    SettingsGlassCard(glassEnabled = glassEnabled) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(EtchedUiTokens.AppIconTileSize)
                    .clip(CircleShape)
                    .background(if (isAllowlisted) scheme.tertiaryContainer else scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    icon = if (isAllowlisted) SolarIcons.BROKEN_SHIELD else SolarIcons.SHIELD,
                    contentDescription = null,
                    tint = if (isAllowlisted) scheme.onTertiaryContainer else scheme.onPrimaryContainer,
                    modifier = Modifier.size(EtchedUiTokens.MediumControlIconSize),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                SettingsSectionHeader("Etched Shield")
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (isAllowlisted) {
                        if (websiteBlockerEnabled) "Paused on $host · Blocker still on"
                        else "Paused on $host"
                    } else {
                        "${events.size} blocked on $host"
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (isExtensionPage) {
                        "Extension page · $host"
                    } else {
                        "${if (isSecure) "Secure (HTTPS)" else "Not secure"} · $host"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            EtchedActionPill(
                label = if (isAllowlisted) "Resume" else "Pause",
                tier = ControlTier.SMALL,
                style = EtchedPillStyle.TONAL,
                onClick = onToggleAllowlist,
            )
        }

        if (countsByCat.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHighest),
            ) {
                countsByCat.forEach { (cat, count) ->
                    val segColor = when (cat) {
                        BlockedRequestCategory.AD -> scheme.primary
                        BlockedRequestCategory.TRACKER -> scheme.secondary
                        BlockedRequestCategory.FINGERPRINTER -> scheme.tertiary
                        BlockedRequestCategory.COOKIE -> scheme.error
                        BlockedRequestCategory.CUSTOM_RULE -> scheme.primaryContainer
                    }
                    Box(
                        modifier = Modifier
                            .weight(count.toFloat().coerceAtLeast(1f))
                            .fillMaxHeight()
                            .background(segColor),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                countsByCat.forEach { (cat, count) ->
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(scheme.surfaceContainerHighest.copy(alpha = 0.72f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "${cat.label}: $count",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                    }
                }
            }
        }

        if (uniqueHosts.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                uniqueHosts.forEach { (blockedHost, hostEvents) ->
                    val sample = hostEvents.first()
                    val allowRule = "@@||$blockedHost^"
                    val blockRule = "||$blockedHost^"
                    val isAllowed = allowRule in customRules
                    val isPinned = blockRule in customRules
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
                            .background(scheme.surfaceContainerHighest.copy(alpha = 0.50f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = blockedHost,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${sample.category.label} · ${hostEvents.size}× · ${sample.rule}",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (isAllowed) scheme.tertiaryContainer
                                    else scheme.surfaceContainerHigh.copy(alpha = 0.8f),
                                )
                                .etchedClickable(CircleShape, onClickLabel = "Allow $blockedHost") {
                                    onAllowHostRule(allowRule)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = if (isAllowed) "Allowed" else "Allow",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isAllowed) scheme.onTertiaryContainer else scheme.onSurface,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (isPinned) scheme.primary
                                    else scheme.primaryContainer.copy(alpha = 0.75f),
                                )
                                .etchedClickable(CircleShape, onClickLabel = "Block $blockedHost") {
                                    onBlockHostRule(blockRule)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = if (isPinned) "Pinned" else "Block",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isPinned) scheme.onPrimary else scheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        } else if (!isAllowlisted) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "No trackers or ads intercepted on this tab yet.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        if (!isAllowlisted && cookieBannerEnabledForSite != null && onToggleCookieBannersForSite != null) {
            Spacer(Modifier.height(8.dp))
            SettingsSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Cookie banners on this site",
                summary = if (cookieBannerEnabledForSite) "Active on $host" else "Paused on $host",
                checked = cookieBannerEnabledForSite,
                onCheckedChange = { onToggleCookieBannersForSite() },
            )
        }

        Spacer(Modifier.height(10.dp))
        SettingsNavRow(
            icon = SolarIcons.SHIELD,
            title = "Manage Etched Shield",
            summary = "Ads, annoyances, links & website blocker",
            onClick = onOpenEtchedShield,
        )
    }
}

@Composable
fun PermissionRadarCard(
    events: List<PermissionRadarEvent>,
    glassEnabled: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    SettingsGlassCard(glassEnabled = glassEnabled) {
        SettingsSectionHeader("Permission Radar")
        Spacer(Modifier.height(6.dp))
        if (events.isEmpty()) {
            Text(
                text = "No site permission checks recorded in this session yet.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                events.take(15).forEach { ev ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
                            .background(scheme.surfaceContainerHighest.copy(alpha = 0.50f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${ev.type.label} · ${ev.origin}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (ev.granted) scheme.primaryContainer else scheme.errorContainer)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = if (ev.granted) "Granted" else "Blocked",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (ev.granted) scheme.onPrimaryContainer else scheme.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}
