// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.icons

import androidx.annotation.DrawableRes
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.etched.browser.coreui.R

/**
 * Typed registry of official Solar BoldDuotone icons (saoudi-h/solar-icons, CC BY 4.0).
 */
enum class SolarIcons(@DrawableRes val resId: Int) {
    ADD(R.drawable.ic_solar_add),
    ARCHIVE(R.drawable.ic_solar_archive),
    BACK(R.drawable.ic_solar_back),
    FORWARD(R.drawable.ic_solar_forward),
    CHEVRON_RIGHT(R.drawable.ic_solar_chevron_right),
    BOOKMARK(R.drawable.ic_solar_bookmark),
    CHECK(R.drawable.ic_solar_check),
    CLOSE(R.drawable.ic_solar_close),
    COPY(R.drawable.ic_solar_copy),
    DESKTOP(R.drawable.ic_solar_desktop),
    DOWNLOAD(R.drawable.ic_solar_download),
    EXTENSIONS(R.drawable.ic_solar_extensions),
    SEARCH(R.drawable.ic_solar_search),
    GLOBE(R.drawable.ic_solar_globe),
    HISTORY(R.drawable.ic_solar_history),
    INFO(R.drawable.ic_solar_info),
    LOCK(R.drawable.ic_solar_lock),
    MENU(R.drawable.ic_solar_menu),
    MENU_VERTICAL(R.drawable.ic_solar_menu_vertical),
    MOON(R.drawable.ic_solar_moon),
    SUN(R.drawable.ic_solar_sun),
    PRIVATE(R.drawable.ic_solar_private),
    RELOAD(R.drawable.ic_solar_reload),
    SETTINGS(R.drawable.ic_solar_settings),
    SHARE(R.drawable.ic_solar_share),
    SHIELD(R.drawable.ic_solar_shield),
    TABS(R.drawable.ic_solar_tabs),
    TRASH(R.drawable.ic_solar_trash),
    UNDO(R.drawable.ic_solar_undo),
    TUNING(R.drawable.ic_solar_tuning),
    FIND(R.drawable.ic_solar_find),
    PHONE(R.drawable.ic_solar_phone),
    LINEAR_BACK(R.drawable.ic_solar_linear_back),
    LINEAR_FORWARD(R.drawable.ic_solar_linear_forward),
    LINEAR_RELOAD(R.drawable.ic_solar_linear_reload),
    LINEAR_STOP(R.drawable.ic_solar_linear_stop),
    LINEAR_EXTENSIONS(R.drawable.ic_solar_linear_extensions),
    LINEAR_SHARE(R.drawable.ic_solar_linear_share),
    LINEAR_BOOKMARK(R.drawable.ic_solar_linear_bookmark),
    LINEAR_BOOKMARK_FILLED(R.drawable.ic_solar_linear_bookmark_filled),
    OUTLINE_ADD(R.drawable.ic_solar_outline_add),
    OUTLINE_TABS(R.drawable.ic_solar_outline_tabs),
    OUTLINE_MENU_VERTICAL(R.drawable.ic_solar_outline_menu_vertical),
    OUTLINE_SEARCH(R.drawable.ic_solar_outline_search),
    OUTLINE_CHEVRON_DOWN(R.drawable.ic_solar_outline_chevron_down),
    OUTLINE_CLOSE(R.drawable.ic_solar_outline_close),
    OUTLINE_PIN(R.drawable.ic_solar_outline_pin),
    OUTLINE_TRASH(R.drawable.ic_solar_outline_trash),
    OUTLINE_EDIT(R.drawable.ic_solar_outline_edit),
    BROKEN_ADD(R.drawable.ic_solar_broken_add),
    BROKEN_TABS(R.drawable.ic_solar_broken_tabs),
    BROKEN_MENU_VERTICAL(R.drawable.ic_solar_broken_menu_vertical),
    BROKEN_SEARCH(R.drawable.ic_solar_broken_search),
    BROKEN_SHIELD(R.drawable.ic_solar_broken_shield),
    LAYOUT_COVER(R.drawable.ic_solar_layout_cover),
    LAYOUT_GRID(R.drawable.ic_solar_layout_grid),
    LAYOUT_LIST(R.drawable.ic_solar_layout_list),
    LAYOUT_STACK(R.drawable.ic_solar_layout_stack),
    PLAY(R.drawable.ic_solar_play),
    PAUSE(R.drawable.ic_solar_pause),
    SKIP_NEXT(R.drawable.ic_solar_skip_next),
    MUSIC_NOTE(R.drawable.ic_solar_music_note),
    PIP(R.drawable.ic_solar_pip),
    CAST(R.drawable.ic_solar_cast),
    // Original Etched duotone icons (GPL-3.0-only; distinct from Solar BoldDuotone above).
    PROFILES(R.drawable.ic_etched_profiles),
    PROFILE_USER(R.drawable.ic_etched_user),
    PROFILE_BRIEFCASE(R.drawable.ic_etched_briefcase),
    PROFILE_HOME(R.drawable.ic_etched_home),
    PROFILE_HEART(R.drawable.ic_etched_heart),
    PROFILE_STAR(R.drawable.ic_etched_star),
    PROFILE_BOOK(R.drawable.ic_etched_book),
}

@Composable
fun SolarIcon(
    icon: SolarIcons,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Icon(
        painter = painterResource(icon.resId),
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
    )
}
