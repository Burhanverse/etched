// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.engineapi.TranslationLanguages
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay

@Composable
fun TranslateOfferBanner(
    visible: Boolean,
    detectedLangCode: String?,
    pageUrl: String,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onTranslateClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(visible, pageUrl, detectedLangCode) {
        if (visible) {
            delay(8_000L)
            onDismiss()
        }
    }

    val scheme = MaterialTheme.colorScheme
    val resolvedBackdrop = com.etched.browser.coreui.overlays.resolveOverlayBackdrop(
        layerId = "translate_offer_banner",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.BANNER,
    )
    val langName = detectedLangCode?.takeIf { it.isNotBlank() }
        ?.let { TranslationLanguages.displayName(it) }
        ?: "this language"

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 2 },
        modifier = modifier,
    ) {
        GlassSurface(
            hazeState = resolvedBackdrop.hazeState,
            hasHazeSource = resolvedBackdrop.hasHazeSource,
            backdropSnapshot = resolvedBackdrop.snapshot,
            backdropState = resolvedBackdrop.backdropState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = RoundedCornerShape(EtchedUiTokens.CardCornerRadius),
            blurRadius = 24.dp,
            elevated = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = EtchedUiTokens.ScreenMargin),
        ) {
            EtchedControlRow(
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = EtchedUiTokens.CardInnerInset, vertical = EtchedUiTokens.CardInnerInset),
                horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
            ) {
                Spacer(Modifier.width(EtchedUiTokens.ControlGap))
                SolarIcon(
                    icon = SolarIcons.GLOBE,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                )
                Text(
                    text = stringResource(R.string.translate_offer_prompt, langName),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                EtchedActionPill(
                    label = stringResource(R.string.translate_action),
                    style = EtchedPillStyle.TONAL,
                    onClick = onTranslateClick,
                )
                EtchedRoundButton(
                    icon = SolarIcons.CLOSE,
                    contentDescription = stringResource(R.string.translate_offer_dismiss),
                    contentColor = scheme.onSurfaceVariant,
                    onClick = onDismiss,
                )
            }
        }
    }
}
