// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.FaviconLoadState
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.components.FaviconImage
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.UrlParser

internal fun filterHistory(history: List<HistoryRecord>, query: String): List<HistoryRecord> {
    val trimmed = query.trim()
    val filtered = if (trimmed.isEmpty()) {
        history
    } else {
        history.filter { entry ->
            entry.title.contains(trimmed, ignoreCase = true) ||
                entry.url.contains(trimmed, ignoreCase = true)
        }
    }
    return filtered.sortedByDescending { it.visitedAtEpochMs }
}

/**
 * Full-screen frosted-glass History page matching Etched XT's layout and spacing.
 */
@Composable
fun HistoryScreen(
    history: List<HistoryRecord>,
    isPrivate: Boolean,
    glassEnabled: Boolean,
    faviconStateFor: (String, Boolean) -> FaviconLoadState,
    onOpenUrl: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    val filtered = remember(history, query) { filterHistory(history, query) }

    EtchedPage(
        title = "History",
        glassEnabled = glassEnabled,
        scrollEnabled = false,
        horizontalContentPadding = 0.dp,
        applyImePadding = true,
        onBack = onBack,
    ) {
        EtchedTonalField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search history",
            leadingIcon = SolarIcons.SEARCH,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = EtchedUiTokens.ScreenMargin)
                .semantics { contentDescription = "Search history" },
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = EtchedUiTokens.ScreenMargin,
                end = EtchedUiTokens.ScreenMargin,
                top = 8.dp,
                bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                history.isEmpty() -> {
                    item(key = "empty_state") {
                        EtchedCard(glassEnabled = glassEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(EtchedUiTokens.ListThumbSize)
                                        .clip(CircleShape)
                                        .background(scheme.secondaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SolarIcon(
                                        icon = SolarIcons.HISTORY,
                                        contentDescription = null,
                                        tint = scheme.onSecondaryContainer,
                                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "No history yet",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "Pages you visit will appear here.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                filtered.isEmpty() -> {
                    item(key = "no_results_state") {
                        EtchedCard(glassEnabled = glassEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(EtchedUiTokens.ListThumbSize)
                                        .clip(CircleShape)
                                        .background(scheme.secondaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SolarIcon(
                                        icon = SolarIcons.SEARCH,
                                        contentDescription = null,
                                        tint = scheme.onSecondaryContainer,
                                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "No matching history",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "No history entries match \"$query\".",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                                    .clip(CircleShape)
                                    .etchedClickable(CircleShape, onClickLabel = "Clear search") {
                                        query = ""
                                    }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Clear search",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.primary,
                                )
                            }
                        }
                    }
                }
                else -> {
                    items(items = filtered, key = { it.url }) { entry ->
                        HistoryRow(
                            entry = entry,
                            faviconState = faviconStateFor(entry.url, isPrivate),
                            glassEnabled = glassEnabled,
                            onOpen = { onOpenUrl(entry.url) },
                            onDelete = { onDeleteHistory(entry.url) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryRecord,
    faviconState: FaviconLoadState,
    glassEnabled: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    EtchedCard(
        glassEnabled = glassEnabled,
        verticalPadding = 14.dp,
        onClick = onOpen,
        onClickLabel = "Open ${entry.title}",
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(EtchedUiTokens.ListThumbSize)
                    .clip(CircleShape)
                    .background(scheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                FaviconImage(
                    state = faviconState,
                    size = EtchedUiTokens.MediumControlIconSize,
                    cornerRadius = EtchedUiTokens.FaviconCornerRadius,
                    chipBackgroundColor = scheme.surfaceContainerHigh,
                ) {
                    SolarIcon(
                        icon = SolarIcons.HISTORY,
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = UrlParser.displayHost(entry.url),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            EtchedRoundButton(
                icon = SolarIcons.OUTLINE_TRASH,
                contentDescription = "Delete history entry",
                tier = ControlTier.SMALL,
                contentColor = scheme.error,
                onClick = onDelete,
            )
        }
    }
}
