// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.FaviconLoadState
import com.etched.browser.browser.FrequentSiteItem
import com.etched.browser.browser.SearchEssentialsRules
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedAnchoredMenu
import com.etched.browser.coreui.overlays.EtchedMenuOption
import com.etched.browser.coreui.theme.EtchedUiTokens

private val FrequentTileShape = RoundedCornerShape(16.dp)

/**
 * Balanced grid of most-frequently-visited sites (up to 5 columns per row) used above
 * the omnibox before typing. Long-pressing a tile hides that site without deleting history.
 */
@Composable
fun FrequentSitesGrid(
    sites: List<FrequentSiteItem>,
    faviconStateFor: (String) -> FaviconLoadState,
    onOpen: (FrequentSiteItem) -> Unit,
    onRemove: (FrequentSiteItem) -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
) {
    if (sites.isEmpty()) return
    val columns = SearchEssentialsRules.columnCount(sites.size)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
        for (row in sites.chunked(columns)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                for (site in row) {
                    Box(Modifier.weight(1f)) {
                        FrequentSiteTile(
                            site = site,
                            faviconState = faviconStateFor(site.url),
                            onOpen = { onOpen(site) },
                            onRemove = { onRemove(site) },
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun FrequentSiteTile(
    site: FrequentSiteItem,
    faviconState: FaviconLoadState,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }

    Box {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = EtchedUiTokens.LargeControlHeight)
                .clip(FrequentTileShape)
                .background(scheme.surfaceContainerHighest)
                .etchedCombinedClickable(
                    shape = FrequentTileShape,
                    onClickLabel = site.displayTitle,
                    onLongClickLabel = "Remove ${site.displayTitle} from suggestions",
                    onLongClick = { menuOpen = true },
                    onClick = onOpen,
                )
                .semantics { contentDescription = site.displayTitle },
            contentAlignment = Alignment.Center,
        ) {
            FaviconImage(
                state = faviconState,
                size = EtchedUiTokens.MediumControlIconSize,
                fallback = {
                    Text(
                        text = site.initial,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceVariant,
                    )
                },
            )
        }
        EtchedAnchoredMenu(
            expanded = menuOpen,
            items = listOf(
                EtchedMenuOption(
                    id = "remove",
                    label = "Remove",
                    icon = SolarIcons.OUTLINE_TRASH,
                    isDestructive = true,
                ) { onRemove() },
            ),
            onDismiss = { menuOpen = false },
        )
    }
}
