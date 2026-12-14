// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.content.Context
import android.content.Intent
import android.media.MediaRouter
import android.provider.Settings
import com.etched.browser.engineapi.CastRouteInfo

/**
 * Discovers live Cast / Wireless Display / Bluetooth audio-video routes via Android's
 * system MediaRouter without any proprietary Play Services telemetry SDKs.
 */
object CastHelper {
    private const val ROUTE_TYPES =
        MediaRouter.ROUTE_TYPE_LIVE_VIDEO or MediaRouter.ROUTE_TYPE_LIVE_AUDIO

    fun listRoutes(context: Context): List<CastRouteInfo> {
        val router = context.getSystemService(MediaRouter::class.java) ?: return emptyList()
        val selected = router.getSelectedRoute(ROUTE_TYPES)
        val count = router.routeCount
        val out = ArrayList<CastRouteInfo>(count)
        for (i in 0 until count) {
            val info = router.getRouteAt(i) ?: continue
            val name = info.name?.toString()?.takeIf { it.isNotBlank() } ?: continue
            val desc = info.description?.toString().orEmpty().ifBlank { "Media route" }
            out.add(
                CastRouteInfo(
                    id = i.toString(),
                    name = name,
                    description = desc,
                    isSelected = info == selected,
                ),
            )
        }
        return out
    }

    fun selectRoute(context: Context, routeId: String) {
        val router = context.getSystemService(MediaRouter::class.java) ?: return
        val idx = routeId.toIntOrNull() ?: return
        if (idx in 0 until router.routeCount) {
            val info = router.getRouteAt(idx) ?: return
            router.selectRoute(ROUTE_TYPES, info)
        }
    }

    fun openSystemCastSettings(context: Context) {
        val intent = Intent(Settings.ACTION_CAST_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
