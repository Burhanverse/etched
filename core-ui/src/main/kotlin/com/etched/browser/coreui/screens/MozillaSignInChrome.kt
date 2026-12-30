// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface

/**
 * Etched chrome wrapping the isolated Mozilla Accounts sign-in WebView hosted in `:app`.
 */
@Composable
fun MozillaSignInChrome(
    glassEnabled: Boolean,
    showConfirm: Boolean,
    finishing: Boolean,
    unverifiedHint: Boolean,
    errorMessage: String?,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    onDismissUnverified: () -> Unit,
    onDismissError: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.surface)
            .statusBarsPadding(),
    ) {
        EtchedControlRow(
            tier = com.etched.browser.coreui.theme.ControlTier.MEDIUM,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = EtchedUiTokens.ScreenMargin - EtchedUiTokens.MediumTouchInset,
                    vertical = EtchedUiTokens.ControlGap,
                ),
        ) {
            EtchedRoundButton(
                icon = SolarIcons.CLOSE,
                contentDescription = "Close",
                containerColor = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurface,
                enabled = !finishing,
                onClick = onCancel,
            )
            Text(
                text = "Mozilla account",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (showConfirm && !finishing) {
                EtchedRoundButton(
                    icon = SolarIcons.CHECK,
                    contentDescription = "Finish sign-in",
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                    onClick = onConfirm,
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()

            if (finishing) {
                GlassSurface(
                    hazeState = null,
                    glassEnabled = glassEnabled,
                    shape = CircleShape,
                    elevated = true,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight),
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = EtchedUiTokens.ControlPaddingHorizontal,
                            vertical = EtchedUiTokens.ControlPaddingVertical,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlIconTextGap),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = scheme.primary,
                        )
                        Text(
                            text = "Finishing sign-in…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface,
                        )
                    }
                }
            }

            if (unverifiedHint || errorMessage != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = EtchedUiTokens.ScreenMargin, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
                ) {
                    if (unverifiedHint) {
                        SignInNoticePill(
                            text = "Confirm your Mozilla account from the email Mozilla sent you to finish connecting.",
                            glassEnabled = glassEnabled,
                            containerColor = scheme.secondaryContainer,
                            contentColor = scheme.onSecondaryContainer,
                            onDismiss = onDismissUnverified,
                        )
                    }
                    errorMessage?.let { msg ->
                        SignInNoticePill(
                            text = msg,
                            glassEnabled = glassEnabled,
                            containerColor = scheme.errorContainer,
                            contentColor = scheme.onErrorContainer,
                            onDismiss = onDismissError,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SignInNoticePill(
    text: String,
    glassEnabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    onDismiss: () -> Unit,
) {
    GlassSurface(
        hazeState = null,
        glassEnabled = glassEnabled,
        tintOverride = containerColor,
        shape = RoundedCornerShape(EtchedUiTokens.CardCornerRadius),
        elevated = true,
    ) {
        EtchedControlRow(
            tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
            EtchedRoundButton(
                icon = SolarIcons.CLOSE,
                contentDescription = "Dismiss",
                contentColor = contentColor,
                onClick = onDismiss,
            )
        }
    }
}
