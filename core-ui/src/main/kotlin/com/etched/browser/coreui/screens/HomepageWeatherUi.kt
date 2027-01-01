// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.weather.HomepageWeatherProtocol
import com.etched.browser.browser.weather.HomepageWeatherStore
import com.etched.browser.browser.weather.WeatherCityResult
import com.etched.browser.browser.weather.WeatherConditionKind
import com.etched.browser.browser.weather.WeatherLoadState
import com.etched.browser.browser.weather.WeatherSnapshot
import com.etched.browser.browser.weather.WeatherUnits
import com.etched.browser.browser.weather.WeatherWidgetStyle
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedFooterNote
import com.etched.browser.coreui.components.EtchedListRow
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

@Composable
internal fun WeatherConditionIcon(
    kind: WeatherConditionKind,
    isDay: Boolean,
    tint: Color,
    size: Dp = EtchedUiTokens.MediumControlIconSize,
    modifier: Modifier = Modifier,
) {
    when (kind) {
        WeatherConditionKind.CLEAR -> SolarIcon(
            icon = if (isDay) SolarIcons.SUN else SolarIcons.MOON,
            contentDescription = null,
            tint = tint,
            modifier = modifier.size(size),
        )
        else -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val cloudTop = if (kind == WeatherConditionKind.CLOUDY || kind == WeatherConditionKind.FOG) 0.34f else 0.28f
            val cloudBottom = if (kind == WeatherConditionKind.RAIN || kind == WeatherConditionKind.DRIZZLE || kind == WeatherConditionKind.SNOW || kind == WeatherConditionKind.THUNDER) 0.62f else 0.72f
            val cloudPath = Path().apply {
                moveTo(w * 0.28f, h * cloudBottom)
                lineTo(w * 0.74f, h * cloudBottom)
                cubicTo(w * 0.88f, h * cloudBottom, w * 0.90f, h * (cloudBottom - 0.24f), w * 0.74f, h * (cloudTop + 0.14f))
                cubicTo(w * 0.72f, h * (cloudTop - 0.08f), w * 0.42f, h * (cloudTop - 0.12f), w * 0.34f, h * (cloudTop + 0.08f))
                cubicTo(w * 0.18f, h * (cloudTop + 0.08f), w * 0.12f, h * cloudBottom, w * 0.28f, h * cloudBottom)
                close()
            }
            if (kind == WeatherConditionKind.PARTLY_CLOUDY && isDay) {
                drawCircle(
                    color = tint.copy(alpha = 0.75f),
                    radius = w * 0.16f,
                    center = Offset(w * 0.68f, h * 0.28f),
                )
            }
            drawPath(path = cloudPath, color = tint, style = stroke)
            when (kind) {
                WeatherConditionKind.FOG -> {
                    drawLine(tint, Offset(w * 0.22f, h * 0.84f), Offset(w * 0.78f, h * 0.84f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                }
                WeatherConditionKind.DRIZZLE, WeatherConditionKind.RAIN -> {
                    listOf(0.34f, 0.52f, 0.70f).forEach { x ->
                        drawLine(
                            tint,
                            Offset(w * x, h * 0.74f),
                            Offset(w * (x - 0.05f), h * 0.90f),
                            strokeWidth = stroke.width,
                            cap = StrokeCap.Round,
                        )
                    }
                }
                WeatherConditionKind.SNOW -> {
                    listOf(0.34f, 0.52f, 0.70f).forEach { x ->
                        drawCircle(tint, radius = w * 0.055f, center = Offset(w * x, h * 0.82f))
                    }
                }
                WeatherConditionKind.THUNDER -> {
                    val bolt = Path().apply {
                        moveTo(w * 0.56f, h * 0.66f)
                        lineTo(w * 0.43f, h * 0.82f)
                        lineTo(w * 0.54f, h * 0.82f)
                        lineTo(w * 0.45f, h * 0.96f)
                    }
                    drawPath(bolt, color = tint, style = stroke)
                }
                else -> Unit
            }
        }
    }
}

private fun readApproxLocation(context: Context): Pair<Double, Double>? {
    val granted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    if (!granted) return null
    return runCatching {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val best = lm.getProviders(true)
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
            ?: return null
        HomepageWeatherProtocol.roundApprox(best.latitude) to HomepageWeatherProtocol.roundApprox(best.longitude)
    }.getOrNull()
}

@Composable
internal fun HomepageWeatherPill(
    settings: BrowserSettings,
    hazeState: HazeState,
    glassEnabled: Boolean,
    isPrivate: Boolean,
    onOpenCustomize: () -> Unit,
    onOpenCreditUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!settings.homepageWeatherEnabled || isPrivate) return

    val context = LocalContext.current
    val store = remember(context) { HomepageWeatherStore(context) }
    val scheme = MaterialTheme.colorScheme
    var refreshTick by remember { mutableIntStateOf(0) }
    var state by remember {
        mutableStateOf<WeatherLoadState>(
            store.loadCached()?.let { WeatherLoadState.Ready(it) } ?: WeatherLoadState.Loading,
        )
    }
    var showDetailSheet by remember { mutableStateOf(false) }

    val coords = remember(
        settings.homepageWeatherUseLocation,
        settings.homepageWeatherLat,
        settings.homepageWeatherLon,
        refreshTick,
    ) {
        if (settings.homepageWeatherUseLocation) {
            readApproxLocation(context) ?: (settings.homepageWeatherLat?.let { lat ->
                settings.homepageWeatherLon?.let { lon -> lat to lon }
            })
        } else {
            settings.homepageWeatherLat?.let { lat ->
                settings.homepageWeatherLon?.let { lon -> lat to lon }
            }
        }
    }

    LaunchedEffect(
        settings.homepageWeatherEnabled,
        isPrivate,
        coords?.first,
        coords?.second,
        settings.homepageWeatherCity,
        settings.homepageWeatherUnits,
        refreshTick,
    ) {
        if (!settings.homepageWeatherEnabled || isPrivate) return@LaunchedEffect
        if (coords == null) {
            state = WeatherLoadState.NeedsLocation
            return@LaunchedEffect
        }
        val cached = store.loadCached()
        val key = HomepageWeatherProtocol.locationKey(coords.first, coords.second)
        if (cached != null && cached.isFresh(System.currentTimeMillis(), key, settings.homepageWeatherUnits)) {
            state = WeatherLoadState.Ready(cached)
            return@LaunchedEffect
        }
        if (cached == null || cached.locationKey != key || cached.units != settings.homepageWeatherUnits) {
            state = WeatherLoadState.Loading
        }
        state = store.loadWeather(
            enabled = true,
            isPrivate = false,
            lat = coords.first,
            lon = coords.second,
            cityLabel = settings.homepageWeatherCity.ifBlank { "Approximate location" },
            units = settings.homepageWeatherUnits,
            forceRefresh = refreshTick > 0,
        )
    }

    val snapshot: WeatherSnapshot? = when (val s = state) {
        is WeatherLoadState.Ready -> s.snapshot
        is WeatherLoadState.Offline -> s.cached
        is WeatherLoadState.Error -> s.cached
        else -> null
    }
    val hasAnyField = settings.homepageWeatherShowTemp ||
        settings.homepageWeatherShowCondition ||
        settings.homepageWeatherShowHighLow ||
        settings.homepageWeatherShowFeelsLike ||
        settings.homepageWeatherShowRain

    val style = settings.homepageWeatherStyle
    val pillShape = when (style) {
        WeatherWidgetStyle.COMPACT -> CircleShape
        WeatherWidgetStyle.STANDARD -> RoundedCornerShape(18.dp)
        WeatherWidgetStyle.LARGE -> RoundedCornerShape(22.dp)
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
            .widthIn(max = if (style == WeatherWidgetStyle.LARGE) 248.dp else 210.dp)
            .etchedClickable(pillShape, onClickLabel = "Homepage weather") {
                if (state is WeatherLoadState.NeedsLocation) onOpenCustomize() else showDetailSheet = true
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            shape = pillShape,
            blurRadius = 32.dp,
            modifier = Modifier.defaultMinSize(
                minHeight = when (style) {
                    WeatherWidgetStyle.COMPACT -> EtchedUiTokens.MediumControlHeight
                    WeatherWidgetStyle.STANDARD -> EtchedUiTokens.LargeControlHeight
                    WeatherWidgetStyle.LARGE -> 72.dp
                },
            ),
        ) {
            when (val cur = state) {
                WeatherLoadState.Loading -> Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = scheme.primary,
                        modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                    )
                    Text(
                        text = "Weather…",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }

                WeatherLoadState.NeedsLocation -> Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SolarIcon(
                        icon = SolarIcons.SUN,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(EtchedUiTokens.MediumControlIconSize),
                    )
                    Text(
                        text = "Set city",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface,
                        maxLines = 1,
                    )
                }

                else -> if (snapshot != null && hasAnyField) {
                    WeatherSnapshotBody(
                        snapshot = snapshot,
                        settings = settings,
                        statusNote = when (cur) {
                            is WeatherLoadState.Offline -> "Offline"
                            is WeatherLoadState.Error -> "Cached"
                            else -> null
                        },
                    )
                } else {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SolarIcon(
                            icon = SolarIcons.INFO,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(EtchedUiTokens.SmallControlIconSize),
                        )
                        Text(
                            text = if (cur is WeatherLoadState.Offline) "Offline" else "Unavailable",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    if (showDetailSheet) {
        com.etched.browser.coreui.overlays.EtchedSheet(
            title = snapshot?.cityLabel?.ifBlank { "Weather" } ?: "Weather",
            onDismiss = { showDetailSheet = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (snapshot != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    ) {
                        WeatherConditionIcon(
                            kind = snapshot.conditionKind,
                            isDay = snapshot.isDay,
                            tint = scheme.primary,
                            size = EtchedUiTokens.LargeControlIconSize,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${HomepageWeatherProtocol.formatTemp(snapshot.temperature, includeUnit = true, units = snapshot.units)} · ${snapshot.conditionLabel}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                            )
                            val detailParts = buildList {
                                if (snapshot.high != null && snapshot.low != null) {
                                    add("H ${HomepageWeatherProtocol.formatTemp(snapshot.high!!)} / L ${HomepageWeatherProtocol.formatTemp(snapshot.low!!)}")
                                }
                                add("Feels ${HomepageWeatherProtocol.formatTemp(snapshot.feelsLike)}")
                                snapshot.rainChancePercent?.let { add("Rain $it%") }
                            }
                            Text(
                                text = detailParts.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    Text(
                        text = when (state) {
                            is WeatherLoadState.Offline -> "You appear to be offline. Try refreshing when connected."
                            is WeatherLoadState.Error -> (state as WeatherLoadState.Error).message
                            else -> "Choose a city or allow approximate location in Homepage settings."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EtchedActionPill(
                        label = "Refresh",
                        tier = ControlTier.SMALL,
                        style = EtchedPillStyle.TONAL,
                        onClick = { refreshTick++ },
                    )
                    EtchedActionPill(
                        label = "Customize",
                        tier = ControlTier.SMALL,
                        style = EtchedPillStyle.PRIMARY,
                        onClick = {
                            showDetailSheet = false
                            onOpenCustomize()
                        },
                    )
                }

                Text(
                    text = HomepageWeatherProtocol.ATTRIBUTION_TEXT,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .etchedClickable(RoundedCornerShape(8.dp), onClickLabel = "Open Open-Meteo") {
                            showDetailSheet = false
                            onOpenCreditUrl(HomepageWeatherProtocol.ATTRIBUTION_URL)
                        }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun WeatherSnapshotBody(
    snapshot: WeatherSnapshot,
    settings: BrowserSettings,
    statusNote: String?,
) {
    val scheme = MaterialTheme.colorScheme
    val style = settings.homepageWeatherStyle
    val extraParts = buildList {
        if (settings.homepageWeatherShowHighLow && snapshot.high != null && snapshot.low != null) {
            add("${HomepageWeatherProtocol.formatTemp(snapshot.high!!)}/${HomepageWeatherProtocol.formatTemp(snapshot.low!!)}")
        }
        if (settings.homepageWeatherShowFeelsLike) {
            add("Feels ${HomepageWeatherProtocol.formatTemp(snapshot.feelsLike)}")
        }
        if (settings.homepageWeatherShowRain && snapshot.rainChancePercent != null) {
            add("${snapshot.rainChancePercent}% rain")
        }
        if (statusNote != null) add(statusNote)
    }

    when (style) {
        WeatherWidgetStyle.COMPACT -> Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            WeatherConditionIcon(
                kind = snapshot.conditionKind,
                isDay = snapshot.isDay,
                tint = scheme.primary,
                size = EtchedUiTokens.MediumControlIconSize,
            )
            val labelParts = buildList {
                if (settings.homepageWeatherShowTemp) add(HomepageWeatherProtocol.formatTemp(snapshot.temperature))
                if (settings.homepageWeatherShowCondition) add(snapshot.conditionLabel)
            }
            val text = labelParts.joinToString(" ").ifBlank { extraParts.firstOrNull().orEmpty() }
            if (text.isNotBlank()) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (statusNote != null && labelParts.isNotEmpty()) {
                Text(
                    text = "· $statusNote",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }

        WeatherWidgetStyle.STANDARD, WeatherWidgetStyle.LARGE -> Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = if (style == WeatherWidgetStyle.LARGE) 12.dp else 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WeatherConditionIcon(
                    kind = snapshot.conditionKind,
                    isDay = snapshot.isDay,
                    tint = scheme.primary,
                    size = if (style == WeatherWidgetStyle.LARGE) EtchedUiTokens.LargeControlIconSize else EtchedUiTokens.MediumControlIconSize,
                )
                if (settings.homepageWeatherShowTemp) {
                    Text(
                        text = HomepageWeatherProtocol.formatTemp(
                            snapshot.temperature,
                            includeUnit = style == WeatherWidgetStyle.LARGE,
                            units = snapshot.units,
                        ),
                        style = if (style == WeatherWidgetStyle.LARGE) {
                            MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        } else {
                            MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        },
                        color = scheme.onSurface,
                        maxLines = 1,
                    )
                }
                if (settings.homepageWeatherShowCondition) {
                    Text(
                        text = snapshot.conditionLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (extraParts.isNotEmpty()) {
                Text(
                    text = extraParts.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (style == WeatherWidgetStyle.LARGE) {
                Text(
                    text = "Open-Meteo · CC BY 4.0",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun HomepageWeatherSettingsSection(
    settings: BrowserSettings,
    glassEnabled: Boolean,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
) {
    val context = LocalContext.current
    val store = remember(context) { HomepageWeatherStore(context) }
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    var cityQuery by remember { mutableStateOf(settings.homepageWeatherCity) }
    var searching by remember { mutableStateOf(false) }
    var cityResults by remember { mutableStateOf<List<WeatherCityResult>>(emptyList()) }
    var helperMsg by remember { mutableStateOf<String?>(null) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            val pair = readApproxLocation(context)
            if (pair != null) {
                store.clearCache()
                onUpdateSettings { s ->
                    s.copy(
                        homepageWeatherUseLocation = true,
                        homepageWeatherLat = pair.first,
                        homepageWeatherLon = pair.second,
                        homepageWeatherCity = "Approximate location",
                    )
                }
                helperMsg = "Using approximate location (~1 km)."
            } else {
                onUpdateSettings { s -> s.copy(homepageWeatherUseLocation = true) }
                helperMsg = "Permission granted. Waiting for coarse location fix, or search a city."
            }
        } else {
            helperMsg = "Location permission denied. You can search a city instead."
        }
    }

    SettingsGroupedCard(glassEnabled = glassEnabled) {
        SettingsGroupSwitchRow(
            title = "Weather",
            summary = "Show Open-Meteo weather at top left",
            checked = settings.homepageWeatherEnabled,
            onCheckedChange = { enabled ->
                onUpdateSettings { s -> s.copy(homepageWeatherEnabled = enabled) }
            },
        )
        if (settings.homepageWeatherEnabled) {
            Spacer(Modifier.height(10.dp))
            SettingsExpandingPill(
                title = "Location source",
                options = listOf(false to "City", true to "Approximate"),
                selected = settings.homepageWeatherUseLocation,
                onSelect = { useLoc ->
                    helperMsg = null
                    if (!useLoc) {
                        onUpdateSettings { s -> s.copy(homepageWeatherUseLocation = false) }
                    } else {
                        val hasPerm = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPerm) {
                            val pair = readApproxLocation(context)
                            store.clearCache()
                            onUpdateSettings { s ->
                                s.copy(
                                    homepageWeatherUseLocation = true,
                                    homepageWeatherLat = pair?.first ?: s.homepageWeatherLat,
                                    homepageWeatherLon = pair?.second ?: s.homepageWeatherLon,
                                    homepageWeatherCity = if (pair != null) "Approximate location" else s.homepageWeatherCity,
                                )
                            }
                            helperMsg = if (pair != null) "Using approximate location (~1 km)." else "No coarse fix yet; search a city or try again."
                        } else {
                            locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                    }
                },
            )
            if (!settings.homepageWeatherUseLocation) {
                Spacer(Modifier.height(10.dp))
                EtchedTonalField(
                    value = cityQuery,
                    onValueChange = { cityQuery = it },
                    placeholder = "Search city (e.g. London)",
                    leadingIcon = SolarIcons.SEARCH,
                )
                Spacer(Modifier.height(8.dp))
                EtchedActionPill(
                    label = if (searching) "Searching…" else "Search city",
                    tier = ControlTier.SMALL,
                    style = EtchedPillStyle.TONAL,
                    enabled = !searching && cityQuery.trim().length >= 2,
                    onClick = {
                        searching = true
                        helperMsg = null
                        scope.launch {
                            val res = store.searchCities(cityQuery)
                            searching = false
                            res.onSuccess { list ->
                                cityResults = list
                                if (list.isEmpty()) helperMsg = "No matching cities found."
                            }.onFailure {
                                cityResults = emptyList()
                                helperMsg = "Couldn't search cities right now."
                            }
                        }
                    },
                )
                cityResults.forEach { city ->
                    EtchedListRow(
                        icon = SolarIcons.GLOBE,
                        title = city.displayLabel,
                        summary = "Select for homepage weather",
                        onClick = {
                            store.clearCache()
                            cityQuery = city.displayLabel
                            cityResults = emptyList()
                            helperMsg = "Selected ${city.displayLabel}."
                            onUpdateSettings { s ->
                                s.copy(
                                    homepageWeatherUseLocation = false,
                                    homepageWeatherCity = city.displayLabel,
                                    homepageWeatherLat = city.latitude,
                                    homepageWeatherLon = city.longitude,
                                )
                            }
                        },
                    )
                }
            }
            if (!helperMsg.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = helperMsg.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            } else if (settings.homepageWeatherCity.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Current: ${settings.homepageWeatherCity}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            SettingsExpandingPill(
                title = "Temperature units",
                options = WeatherUnits.entries.map { it to it.tempSymbol },
                selected = settings.homepageWeatherUnits,
                onSelect = { units ->
                    onUpdateSettings { s -> s.copy(homepageWeatherUnits = units) }
                },
            )
            Spacer(Modifier.height(12.dp))
            SettingsExpandingPill(
                title = "Style & size",
                options = WeatherWidgetStyle.entries.map { it to it.label },
                selected = settings.homepageWeatherStyle,
                onSelect = { style ->
                    onUpdateSettings { s -> s.copy(homepageWeatherStyle = style) }
                },
            )
            Spacer(Modifier.height(8.dp))
            SettingsGroupSwitchRow(
                title = "Condition",
                summary = "Clear, cloudy, rain, snow",
                checked = settings.homepageWeatherShowCondition,
                onCheckedChange = { onUpdateSettings { s -> s.copy(homepageWeatherShowCondition = it) } },
            )
            SettingsGroupSwitchRow(
                title = "Temperature",
                summary = "Current reading",
                checked = settings.homepageWeatherShowTemp,
                onCheckedChange = { onUpdateSettings { s -> s.copy(homepageWeatherShowTemp = it) } },
            )
            SettingsGroupSwitchRow(
                title = "High / low",
                summary = "Today's forecast range",
                checked = settings.homepageWeatherShowHighLow,
                onCheckedChange = { onUpdateSettings { s -> s.copy(homepageWeatherShowHighLow = it) } },
            )
            SettingsGroupSwitchRow(
                title = "Feels like",
                summary = "Apparent temperature",
                checked = settings.homepageWeatherShowFeelsLike,
                onCheckedChange = { onUpdateSettings { s -> s.copy(homepageWeatherShowFeelsLike = it) } },
            )
            SettingsGroupSwitchRow(
                title = "Rain chance",
                summary = "Daily precipitation probability",
                checked = settings.homepageWeatherShowRain,
                onCheckedChange = { onUpdateSettings { s -> s.copy(homepageWeatherShowRain = it) } },
            )
            EtchedFooterNote("${HomepageWeatherProtocol.ATTRIBUTION_TEXT}. Refreshes at most every 30 min; disabled in private tabs.")
        }
    }
}
