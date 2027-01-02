// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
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
import com.etched.browser.coreui.components.LocalEtchedPageHazeState
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.etchedCombinedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedAnchoredMenu
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.overlays.EtchedMenuOption
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.engineapi.HistoryRecord
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class HistoryDayGroup(
    val epochDay: Long,
    val date: LocalDate,
    val label: String,
    val isToday: Boolean,
    val entries: List<HistoryRecord>,
)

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

internal fun groupHistoryByDay(
    history: List<HistoryRecord>,
    query: String,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): List<HistoryDayGroup> {
    val filtered = filterHistory(history, query)
    if (filtered.isEmpty()) return emptyList()
    val formatter = DateTimeFormatter.ofPattern("d MMM yyyy", locale)
    return filtered
        .groupBy { entry ->
            Instant.ofEpochMilli(entry.visitedAtEpochMs).atZone(zoneId).toLocalDate()
        }
        .entries
        .sortedByDescending { it.key }
        .map { (date, entries) ->
            val isToday = date == today
            HistoryDayGroup(
                epochDay = date.toEpochDay(),
                date = date,
                label = if (isToday) "Today" else formatter.format(date),
                isToday = isToday,
                entries = entries,
            )
        }
}

internal fun displayHistoryUrl(url: String): String =
    url.removePrefix("https://")
        .removePrefix("http://")
        .trimEnd('/')

/**
 * Full-screen frosted-glass History page grouped by local day with lazy collapsible cards.
 */
@Composable
fun HistoryScreen(
    history: List<HistoryRecord>,
    isPrivate: Boolean,
    glassEnabled: Boolean,
    faviconStateFor: (String, Boolean) -> FaviconLoadState,
    onOpenUrl: (String) -> Unit,
    onOpenUrlInNewTab: (String) -> Unit = onOpenUrl,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var today by remember { mutableStateOf(LocalDate.now()) }
    var confirmClearOpen by remember { mutableStateOf(false) }
    val expandedDays = remember { mutableStateMapOf<Long, Boolean>() }

    LaunchedEffect(history.size) {
        val current = LocalDate.now()
        if (today != current) today = current
    }

    LaunchedEffect(today) {
        val now = ZonedDateTime.now()
        val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        val waitMs = (Duration.between(now, nextMidnight).toMillis() + 500L).coerceAtLeast(1_000L)
        delay(waitMs)
        today = LocalDate.now()
    }

    val groups = remember(history, query, today) {
        groupHistoryByDay(history, query, today)
    }
    val isSearching = query.isNotBlank()
    val cardRadius = EtchedUiTokens.CardCornerRadius

    EtchedPage(
        title = "History",
        glassEnabled = glassEnabled,
        scrollEnabled = false,
        horizontalContentPadding = 0.dp,
        applyImePadding = true,
        trailingAction = if (onClearHistory != null && history.isNotEmpty()) {
            {
                EtchedRoundButton(
                    icon = SolarIcons.OUTLINE_TRASH,
                    contentDescription = "Clear history",
                    tier = ControlTier.MEDIUM,
                    onClick = { confirmClearOpen = true },
                )
            }
        } else {
            null
        },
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
            verticalArrangement = Arrangement.spacedBy(0.dp),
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
                groups.isEmpty() -> {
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
                    item(key = "history_section_label", contentType = "section_label") {
                        Text(
                            text = "History",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 6.dp, bottom = 10.dp),
                        )
                    }

                    groups.forEach { group ->
                        val expanded = isSearching || (expandedDays[group.epochDay] ?: group.isToday)
                        item(key = "day_hdr_${group.epochDay}", contentType = "day_header") {
                            val headerShape = if (!expanded || group.entries.isEmpty()) {
                                RoundedCornerShape(cardRadius)
                            } else {
                                RoundedCornerShape(topStart = cardRadius, topEnd = cardRadius)
                            }
                            HistoryDayHeader(
                                label = group.label,
                                expanded = expanded,
                                shape = headerShape,
                                glassEnabled = glassEnabled,
                                onToggle = { expandedDays[group.epochDay] = !expanded },
                            )
                        }
                        if (expanded) {
                            itemsIndexed(
                                items = group.entries,
                                key = { _, entry -> "hist_${group.epochDay}_${entry.url}" },
                                contentType = { _, _ -> "history_row" },
                            ) { index, entry ->
                                val rowShape = if (index == group.entries.lastIndex) {
                                    RoundedCornerShape(bottomStart = cardRadius, bottomEnd = cardRadius)
                                } else {
                                    RectangleShape
                                }
                                HistoryRow(
                                    entry = entry,
                                    faviconState = faviconStateFor(entry.url, isPrivate),
                                    shape = rowShape,
                                    glassEnabled = glassEnabled,
                                    onOpen = { onOpenUrl(entry.url) },
                                    onOpenInNewTab = { onOpenUrlInNewTab(entry.url) },
                                    onCopyUrl = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("URL", entry.url))
                                    },
                                    onDelete = { onDeleteHistory(entry.url) },
                                )
                            }
                        }
                        item(key = "day_gap_${group.epochDay}", contentType = "day_gap") {
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }

    if (confirmClearOpen && onClearHistory != null) {
        EtchedDialog(
            title = "Clear history?",
            message = "This removes browsing history for the active profile.",
            confirmLabel = "Clear",
            dismissLabel = "Cancel",
            isDestructive = true,
            onConfirm = {
                confirmClearOpen = false
                onClearHistory()
            },
            onDismiss = { confirmClearOpen = false },
        )
    }
}

@Composable
private fun HistoryDayHeader(
    label: String,
    expanded: Boolean,
    shape: Shape,
    glassEnabled: Boolean,
    onToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val hazeState = LocalEtchedPageHazeState.current
    GlassSurface(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        shape = shape,
        blurRadius = 36.dp,
        elevated = false,
        innerModifier = Modifier.etchedClickable(
            shape = shape,
            onClickLabel = if (expanded) "Collapse $label" else "Expand $label",
            onClick = onToggle,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            SolarIcon(
                icon = if (expanded) SolarIcons.OUTLINE_CHEVRON_DOWN else SolarIcons.CHEVRON_RIGHT,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(EtchedUiTokens.SmallControlIconSize),
            )
        }
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryRecord,
    faviconState: FaviconLoadState,
    shape: Shape,
    glassEnabled: Boolean,
    onOpen: () -> Unit,
    onOpenInNewTab: () -> Unit,
    onCopyUrl: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val hazeState = LocalEtchedPageHazeState.current
    var menuOpen by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            shape = shape,
            blurRadius = 36.dp,
            elevated = false,
            innerModifier = Modifier.etchedCombinedClickable(
                shape = shape,
                onClickLabel = "Open ${entry.title}",
                onLongClickLabel = "History options for ${entry.title}",
                onLongClick = { menuOpen = true },
                onClick = onOpen,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(EtchedUiTokens.ListThumbSize)
                        .clip(RoundedCornerShape(EtchedUiTokens.FaviconCornerRadius))
                        .background(scheme.surfaceContainerHigh),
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
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(EtchedUiTokens.SmallControlIconSize),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title.ifBlank { displayHistoryUrl(entry.url) },
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = displayHistoryUrl(entry.url),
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

        EtchedAnchoredMenu(
            expanded = menuOpen,
            items = listOf(
                EtchedMenuOption("new_tab", "Open in new tab", SolarIcons.OUTLINE_ADD) { onOpenInNewTab() },
                EtchedMenuOption("copy", "Copy link", SolarIcons.COPY) { onCopyUrl() },
                EtchedMenuOption("delete", "Delete", SolarIcons.OUTLINE_TRASH, isDestructive = true) { onDelete() },
            ),
            onDismiss = { menuOpen = false },
        )
    }
}
