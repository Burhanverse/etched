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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.etched.browser.coreui.R
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedThemeTokens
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
 * Returns a theme-adaptive [ColorMatrix] for built-in brand marks so low-luminance marks
 * (e.g. Ecosia, Startpage) stay legible on dark/AMOLED glass while bright marks (e.g. Kagi)
 * hold contrast on light surfaces. Uses [isDark] directly so in-app theme overrides apply live.
 */
internal fun adaptiveSearchLogoMatrixValues(engineId: String, isDark: Boolean): FloatArray? = when {
    isDark && engineId == "ecosia" -> floatArrayOf(
        1.0f, 0f, 0f, 0f, 44f,
        0f, 1.35f, 0f, 0f, 48f,
        0f, 0f, 1.0f, 0f, 54f,
        0f, 0f, 0f, 1f, 0f,
    )
    isDark && engineId == "startpage" -> floatArrayOf(
        1.08f, 0f, 0f, 0f, 34f,
        0f, 1.08f, 0f, 0f, 34f,
        0f, 0f, 1.0f, 0f, 16f,
        0f, 0f, 0f, 1f, 0f,
    )
    isDark && (engineId == "ddg" || engineId == "brave" || engineId == "google") -> floatArrayOf(
        1.05f, 0f, 0f, 0f, 14f,
        0f, 1.05f, 0f, 0f, 14f,
        0f, 0f, 1.05f, 0f, 14f,
        0f, 0f, 0f, 1f, 0f,
    )
    !isDark && engineId == "kagi" -> floatArrayOf(
        0.82f, 0f, 0f, 0f, 0f,
        0f, 0.78f, 0f, 0f, 0f,
        0f, 0f, 0.85f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
    !isDark && engineId == "google" -> floatArrayOf(
        0.96f, 0f, 0f, 0f, 0f,
        0f, 0.96f, 0f, 0f, 0f,
        0f, 0f, 0.96f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
    else -> null
}

/**
 * Renders a locally bundled search engine logo adapted for dark, AMOLED, and light themes
 * with zero network fetches. Empty id represents "Same as normal tabs"; custom engines use a letter tile.
 */
@Composable
fun SearchEngineLogo(
    engineId: String,
    engineName: String,
    size: Dp = EtchedUiTokens.MediumControlIconSize,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = EtchedThemeTokens.colors.isDark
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
            val matrixValues = adaptiveSearchLogoMatrixValues(engineId, isDark)
            val colorFilter = matrixValues?.let { ColorFilter.colorMatrix(ColorMatrix(it)) }
            Image(
                painter = painterResource(id = resId),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter,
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
