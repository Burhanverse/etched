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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.engineapi.BlockedRequestCategory
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.FilterRuleConfig
import com.etched.browser.engineapi.PermissionRadarEvent

@Composable
fun FilterStudioPage(
    config: FilterRuleConfig,
    totalBlockedCount: Int,
    glassEnabled: Boolean,
    onUpdateConfig: ((FilterRuleConfig) -> FilterRuleConfig) -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var ruleInput by remember { mutableStateOf("") }

    SettingsPageScaffold(title = "Filter Studio", glassEnabled = glassEnabled, onBack = onBack) {
        SettingsGlassCard(glassEnabled = glassEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        icon = SolarIcons.SHIELD,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$totalBlockedCount requests blocked",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "Local EasyList/EasyPrivacy + WebRequest engine",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }

        SettingsGlassCard(glassEnabled = glassEnabled) {
            SettingsSectionHeader("Bundled Filter Lists")
            Spacer(Modifier.height(6.dp))
            SettingsSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "EasyList Core (Ads)",
                summary = "Blocks ad networks, banners, and pop-up scripts",
                checked = config.easyListEnabled,
                onCheckedChange = { en -> onUpdateConfig { it.copy(easyListEnabled = en) } },
            )
            SettingsSwitchRow(
                icon = SolarIcons.LOCK,
                title = "EasyPrivacy Core (Trackers)",
                summary = "Blocks analytics beacons, pixels, and session recorders",
                checked = config.easyPrivacyEnabled,
                onCheckedChange = { en -> onUpdateConfig { it.copy(easyPrivacyEnabled = en) } },
            )
        }

        SettingsGlassCard(glassEnabled = glassEnabled) {
            SettingsSectionHeader("Custom Filter Rules")
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Syntax: ||domain.com^ to block, @@||domain.com^ to allow, or /path",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = ruleInput,
                onValueChange = { ruleInput = it },
                singleLine = true,
                label = { Text("Add rule") },
                placeholder = { Text("||tracker.example.com^") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val trimmed = ruleInput.trim()
                    if (trimmed.isNotEmpty() && trimmed !in config.customRules) {
                        onUpdateConfig { it.copy(customRules = it.customRules + trimmed) }
                        ruleInput = ""
                    }
                },
                enabled = ruleInput.trim().isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Add Rule")
            }
            if (config.customRules.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    config.customRules.forEach { rule ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(scheme.surfaceContainerHighest.copy(alpha = 0.6f))
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = rule,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .etchedClickable(CircleShape, onClickLabel = "Remove rule") {
                                        onUpdateConfig { it.copy(customRules = it.customRules - rule) }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.TRASH,
                                    contentDescription = "Remove rule",
                                    tint = scheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        SettingsGlassCard(glassEnabled = glassEnabled) {
            SettingsSectionHeader("Allowlisted Sites (${config.allowlistedSites.size})")
            Spacer(Modifier.height(6.dp))
            if (config.allowlistedSites.isEmpty()) {
                Text(
                    text = "No allowlisted sites. Use Privacy X-Ray to exempt a site.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    config.allowlistedSites.forEach { site ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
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
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .etchedClickable(CircleShape, onClickLabel = "Remove allowlist") {
                                        onUpdateConfig { it.copy(allowlistedSites = it.allowlistedSites - site) }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.OUTLINE_CLOSE,
                                    contentDescription = "Remove allowlist",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrivacyXRayCard(
    host: String,
    events: List<BlockedRequestEvent>,
    isAllowlisted: Boolean,
    glassEnabled: Boolean,
    onToggleAllowlist: () -> Unit,
    onBlockHostRule: (String) -> Unit,
    onOpenFilterStudio: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val countsByCat = remember(events) {
        BlockedRequestCategory.entries.mapNotNull { cat ->
            val n = events.count { it.category == cat }
            if (n > 0) cat to n else null
        }
    }
    val uniqueHosts = remember(events) {
        events.groupBy { it.host }.entries.take(12)
    }

    SettingsGlassCard(glassEnabled = glassEnabled) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                SettingsSectionHeader("Privacy X-Ray")
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (isAllowlisted) "Shield paused on $host"
                    else "${events.size} blocked on $host",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isAllowlisted) scheme.tertiaryContainer else scheme.primaryContainer)
                    .etchedClickable(CircleShape, onClickLabel = "Toggle site shield", onClick = onToggleAllowlist)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = if (isAllowlisted) "Resume" else "Allowlist",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isAllowlisted) scheme.onTertiaryContainer else scheme.onPrimaryContainer,
                )
            }
        }

        if (countsByCat.isNotEmpty()) {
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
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
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(scheme.primaryContainer.copy(alpha = 0.75f))
                                .etchedClickable(CircleShape, onClickLabel = "Pin rule") {
                                    onBlockHostRule("||$blockedHost^")
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "Pin Rule",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onPrimaryContainer,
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

        Spacer(Modifier.height(10.dp))
        SettingsNavRow(
            icon = SolarIcons.SHIELD,
            title = "Open Filter Studio",
            summary = "EasyList, EasyPrivacy & custom rules",
            onClick = onOpenFilterStudio,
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
                            .clip(RoundedCornerShape(14.dp))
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
