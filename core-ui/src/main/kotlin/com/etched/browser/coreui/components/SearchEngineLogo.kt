// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.etched.browser.coreui.R
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.engineapi.SearchEngine

/** Returns the bundled drawable resource for built-in search engines, or null for custom/unknown. */
fun searchEngineLogoRes(engineId: String): Int? = when (engineId) {
    "ddg" -> R.drawable.ic_search_duckduckgo
    "google" -> R.drawable.ic_search_google
    "brave" -> R.drawable.ic_search_brave
    "startpage" -> R.drawable.ic_search_startpage
    "kagi" -> R.drawable.ic_search_kagi
    "ecosia" -> R.drawable.ic_search_ecosia
    else -> null
}

/**
 * Renders a locally bundled search engine logo with zero network fetches.
 * Empty id represents "Same as normal tabs" (private icon); custom/unknown engines use a letter tile.
 */
@Composable
fun SearchEngineLogo(
    engineId: String,
    engineName: String,
    size: Dp = EtchedUiTokens.MediumControlIconSize,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val resId = searchEngineLogoRes(engineId)
    when {
        engineId.isBlank() -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    icon = SolarIcons.PRIVATE,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                )
            }
        }
        resId != null -> {
            Image(
                painter = painterResource(id = resId),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = modifier.size(size),
            )
        }
        else -> {
            val letter = engineName.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "S"
            Box(
                modifier = modifier
                    .size(size)
                    .clip(RoundedCornerShape(EtchedUiTokens.FaviconCornerRadius))
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = letter,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
fun SearchEngineLogo(
    engine: SearchEngine,
    size: Dp = EtchedUiTokens.MediumControlIconSize,
    modifier: Modifier = Modifier,
) = SearchEngineLogo(
    engineId = engine.id,
    engineName = engine.name,
    size = size,
    modifier = modifier,
)
