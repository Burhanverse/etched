// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.etched.browser.browser.BackPriority
import com.etched.browser.browser.WindowWidthClass
import com.etched.browser.browser.devtools.DevToolsConsoleEntry
import com.etched.browser.browser.devtools.DevToolsNetworkEntry
import com.etched.browser.browser.devtools.DevToolsTabState
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.LocalControlTier
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.theme.BackdropLayerKind
import com.etched.browser.coreui.theme.BackdropLayerSource
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedAdaptiveDimens
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.LocalEtchedWindowInfo
import com.etched.browser.coreui.theme.RegisterBackHandler
import com.etched.browser.coreui.theme.rememberBackdropLayer
import com.etched.browser.engineapi.DevToolsConsoleLevel
import com.etched.browser.engineapi.DevToolsCookieEntry
import com.etched.browser.engineapi.DevToolsDomNodeDetail
import com.etched.browser.engineapi.DevToolsDomNodeSummary
import com.etched.browser.engineapi.DevToolsStorageSnapshot
import com.etched.browser.engineapi.UrlParser
import org.json.JSONArray
import org.json.JSONObject

enum class DevToolsPanelTab(val label: String) {
    CONSOLE("Console"),
    ELEMENTS("Elements"),
    NETWORK("Network"),
    STORAGE("Storage"),
    SOURCE("Source"),
}

@Composable
fun DevToolsPickBanner(
    glassEnabled: Boolean,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    RegisterBackHandler(BackPriority.POPUP, enabled = true, action = onCancel)
    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(9f),
        contentAlignment = Alignment.TopCenter,
    ) {
        GlassSurface(
            hazeState = null,
            hasHazeSource = false,
            glassEnabled = glassEnabled,
            shape = RoundedCornerShape(999.dp),
            elevated = true,
            modifier = Modifier
                .statusBarsPadding()
                .padding(top = 12.dp, start = 16.dp, end = 16.dp),
        ) {
            CompositionLocalProvider(LocalControlTier provides ControlTier.SMALL) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SolarIcon(SolarIcons.FIND, contentDescription = null, modifier = Modifier.size(ControlTier.SMALL.iconSize), tint = scheme.primary)
                    Text(
                        text = "Tap an element to inspect",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurface,
                    )
                    EtchedActionPill(
                        label = "Cancel",
                        style = EtchedPillStyle.TONAL,
                        onClick = onCancel,
                    )
                }
            }
        }
    }
}

@Composable
fun DevToolsPanel(
    tabId: String,
    pageUrl: String,
    isPrivate: Boolean,
    tabState: DevToolsTabState?,
    initialPickedPath: List<Int>? = null,
    glassEnabled: Boolean,
    backdropState: GlassBlurState,
    snapshotBitmap: Bitmap?,
    onClearPickedPath: () -> Unit,
    onDismiss: () -> Unit,
    onSetPreserveLog: (Boolean) -> Unit,
    onClearConsole: () -> Unit,
    onClearNetwork: () -> Unit,
    onEvalJs: (String) -> Unit,
    onQueryDom: (op: String, path: List<Int>, name: String?, value: String?, onResult: (String?) -> Unit) -> Unit,
    onStartElementPick: () -> Unit,
    onQueryStorage: (op: String, area: String, key: String?, value: String?, onResult: (DevToolsStorageSnapshot?) -> Unit) -> Unit,
    onQuerySource: (onResult: (String?) -> Unit) -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val windowInfo = LocalEtchedWindowInfo.current
    val isSidePanel = windowInfo.widthClass != WindowWidthClass.COMPACT
    val scheme = MaterialTheme.colorScheme

    var activeTab by remember(initialPickedPath) {
        mutableStateOf(if (initialPickedPath != null) DevToolsPanelTab.ELEMENTS else DevToolsPanelTab.CONSOLE)
    }
    var selectedConsoleFilter by remember { mutableStateOf<DevToolsConsoleLevel?>(null) }
    val consoleSearchState = rememberTextFieldState("")
    val evalInputState = rememberTextFieldState("")

    var selectedNetworkType by remember { mutableStateOf("all") }
    val networkSearchState = rememberTextFieldState("")
    var selectedNetworkEntry by remember { mutableStateOf<DevToolsNetworkEntry?>(null) }

    var domNodes by remember(tabId) { mutableStateOf<List<DomTreeRow>>(emptyList()) }
    var domDetail by remember(tabId) { mutableStateOf<DevToolsDomNodeDetail?>(null) }
    var domLoading by remember(tabId) { mutableStateOf(false) }
    var domFailed by remember(tabId) { mutableStateOf(false) }
    val expandedDomPaths = remember(tabId) { mutableStateListOf<List<Int>>() }

    var storageArea by remember { mutableStateOf("cookies") }
    var storageSnapshot by remember(tabId) { mutableStateOf<DevToolsStorageSnapshot?>(null) }
    var storageLoading by remember(tabId) { mutableStateOf(false) }

    var sourceText by remember(tabId) { mutableStateOf<String?>(null) }
    var sourceLoading by remember(tabId) { mutableStateOf(false) }
    var sourceFailed by remember(tabId) { mutableStateOf(false) }
    val sourceSearchState = rememberTextFieldState("")
    var sourceMatchIdx by remember { mutableIntStateOf(0) }

    RegisterBackHandler(BackPriority.POPUP, enabled = true) {
        if (activeTab == DevToolsPanelTab.NETWORK && selectedNetworkEntry != null) {
            selectedNetworkEntry = null
        } else {
            onDismiss()
        }
    }

    LaunchedEffect(activeTab, tabId, pageUrl) {
        when (activeTab) {
            DevToolsPanelTab.ELEMENTS -> {
                if (initialPickedPath != null) {
                    domLoading = true
                    domFailed = false
                    onQueryDom("highlight", initialPickedPath, null, null) { json ->
                        domLoading = false
                        val detail = parseDomDetail(json)
                        if (detail != null) {
                            domDetail = detail
                            domNodes = listOf(DomTreeRow(detail.summary, depth = 0, expanded = false))
                        } else {
                            domFailed = true
                        }
                        onClearPickedPath()
                    }
                } else if (domNodes.isEmpty() && !domLoading) {
                    domLoading = true
                    domFailed = false
                    onQueryDom("children", emptyList(), null, null) { json ->
                        domLoading = false
                        val parsed = parseDomChildren(json, depth = 0)
                        if (parsed != null) {
                            domNodes = parsed
                        } else {
                            domFailed = true
                        }
                    }
                }
            }
            DevToolsPanelTab.STORAGE -> {
                if (storageSnapshot == null && !storageLoading) {
                    storageLoading = true
                    onQueryStorage("list", storageArea, null, null) { snap ->
                        storageLoading = false
                        storageSnapshot = snap
                    }
                }
            }
            DevToolsPanelTab.SOURCE -> {
                if (sourceText == null && !sourceLoading) {
                    sourceLoading = true
                    sourceFailed = false
                    onQuerySource { src ->
                        sourceLoading = false
                        if (src != null) sourceText = src else sourceFailed = true
                    }
                }
            }
            else -> Unit
        }
    }

    val panelShape = if (isSidePanel) {
        RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
    } else {
        RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    }

    rememberBackdropLayer(
        id = "devtools_panel",
        kind = BackdropLayerKind.SHEET,
        source = BackdropLayerSource.Snapshot(bitmap = snapshotBitmap, state = backdropState),
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .zIndex(8f),
        contentAlignment = if (isSidePanel) Alignment.CenterEnd else Alignment.BottomCenter,
    ) {
        val sideWidth = minOf(440.dp, maxWidth * 0.46f).coerceAtLeast(320.dp)
        val panelModifier = if (isSidePanel) {
            Modifier
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End))
                .width(sideWidth)
                .fillMaxHeight()
        } else {
            Modifier
                .navigationBarsPadding()
                .imePadding()
                .widthIn(max = EtchedAdaptiveDimens.MaxContentWidth)
                .fillMaxWidth()
                .fillMaxHeight(0.66f)
        }

        GlassSurface(
            hazeState = null,
            hasHazeSource = false,
            glassEnabled = glassEnabled,
            backdropSnapshot = snapshotBitmap,
            backdropState = backdropState,
            shape = panelShape,
            elevated = true,
            modifier = panelModifier,
        ) {
            CompositionLocalProvider(LocalControlTier provides ControlTier.SMALL) {
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
                    val preserveLog = tabState?.preserveLog == true
                    val hostLabel = UrlParser.displayHost(pageUrl).ifBlank { "Page" }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Developer tools",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (isPrivate) "$hostLabel · Private" else hostLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        EtchedActionPill(
                            label = if (preserveLog) "Preserve: On" else "Preserve",
                            style = if (preserveLog) EtchedPillStyle.PRIMARY else EtchedPillStyle.TONAL,
                            onClick = { onSetPreserveLog(!preserveLog) },
                        )
                        EtchedRoundButton(
                            icon = SolarIcons.COPY,
                            contentDescription = "Copy active view",
                            onClick = {
                                val text = when (activeTab) {
                                    DevToolsPanelTab.CONSOLE -> tabState?.console.orEmpty().joinToString("\n") {
                                        "[${it.level.key}] ${it.message}"
                                    }
                                    DevToolsPanelTab.ELEMENTS -> domDetail?.outerHtml.orEmpty()
                                    DevToolsPanelTab.NETWORK -> {
                                        val net = selectedNetworkEntry
                                        if (net != null) {
                                            formatNetworkSummary(net)
                                        } else {
                                            tabState?.network.orEmpty().joinToString("\n") {
                                                "${it.method} ${it.status} ${it.url} (${it.durationMs}ms)"
                                            }
                                        }
                                    }
                                    DevToolsPanelTab.STORAGE -> formatStorageDump(storageSnapshot)
                                    DevToolsPanelTab.SOURCE -> sourceText.orEmpty()
                                }
                                onCopyText(activeTab.label, text)
                            },
                        )
                        EtchedRoundButton(
                            icon = SolarIcons.TRASH,
                            contentDescription = "Clear",
                            onClick = {
                                when (activeTab) {
                                    DevToolsPanelTab.CONSOLE -> onClearConsole()
                                    DevToolsPanelTab.NETWORK -> {
                                        selectedNetworkEntry = null
                                        onClearNetwork()
                                    }
                                    DevToolsPanelTab.ELEMENTS -> {
                                        domLoading = true
                                        domDetail = null
                                        onQueryDom("children", emptyList(), null, null) { json ->
                                            domLoading = false
                                            domNodes = parseDomChildren(json, 0).orEmpty()
                                        }
                                    }
                                    DevToolsPanelTab.STORAGE -> {
                                        storageLoading = true
                                        onQueryStorage("list", storageArea, null, null) { snap ->
                                            storageLoading = false
                                            storageSnapshot = snap
                                        }
                                    }
                                    DevToolsPanelTab.SOURCE -> {
                                        sourceLoading = true
                                        onQuerySource { src ->
                                            sourceLoading = false
                                            if (src != null) sourceText = src
                                        }
                                    }
                                }
                            },
                        )
                        EtchedRoundButton(
                            icon = SolarIcons.CLOSE,
                            contentDescription = "Close developer tools",
                            onClick = onDismiss,
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DevToolsPanelTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            EtchedActionPill(
                                label = tab.label,
                                style = if (selected) EtchedPillStyle.PRIMARY else EtchedPillStyle.TONAL,
                                onClick = { activeTab = tab },
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (activeTab) {
                            DevToolsPanelTab.CONSOLE -> {
                                ConsoleTabBody(
                                    entries = tabState?.console.orEmpty(),
                                    selectedFilter = selectedConsoleFilter,
                                    onSelectFilter = { selectedConsoleFilter = it },
                                    searchState = consoleSearchState,
                                    evalState = evalInputState,
                                    onRunEval = {
                                        val expr = evalInputState.text.toString().trim()
                                        if (expr.isNotEmpty()) {
                                            onEvalJs(expr)
                                            evalInputState.setTextAndPlaceCursorAtEnd("")
                                        }
                                    },
                                    onCopyEntry = { onCopyText("Console", it) },
                                )
                            }
                            DevToolsPanelTab.ELEMENTS -> {
                                ElementsTabBody(
                                    nodes = domNodes,
                                    detail = domDetail,
                                    loading = domLoading,
                                    failed = domFailed,
                                    expandedPaths = expandedDomPaths,
                                    onPick = onStartElementPick,
                                    onRefresh = {
                                        domLoading = true
                                        domFailed = false
                                        domDetail = null
                                        expandedDomPaths.clear()
                                        onQueryDom("children", emptyList(), null, null) { json ->
                                            domLoading = false
                                            val parsed = parseDomChildren(json, 0)
                                            if (parsed != null) domNodes = parsed else domFailed = true
                                        }
                                    },
                                    onToggleExpand = { row ->
                                        val path = row.summary.path
                                        if (expandedDomPaths.contains(path)) {
                                            expandedDomPaths.remove(path)
                                            domNodes = collapseDomChildren(domNodes, path)
                                        } else {
                                            expandedDomPaths.add(path)
                                            onQueryDom("children", path, null, null) { json ->
                                                val kids = parseDomChildren(json, row.depth + 1).orEmpty()
                                                domNodes = insertDomChildren(domNodes, path, kids)
                                            }
                                        }
                                    },
                                    onSelectNode = { row ->
                                        onQueryDom("highlight", row.summary.path, null, null) { json ->
                                            domDetail = parseDomDetail(json)
                                        }
                                    },
                                    onMutateDom = { op, path, name, value ->
                                        onQueryDom(op, path, name, value) { json ->
                                            if (op == "remove") {
                                                domDetail = null
                                                onQueryDom("children", emptyList(), null, null) { rootJson ->
                                                    domNodes = parseDomChildren(rootJson, 0).orEmpty()
                                                }
                                            } else {
                                                domDetail = parseDomDetail(json)
                                            }
                                        }
                                    },
                                    onCopyHtml = { onCopyText("HTML", it) },
                                )
                            }
                            DevToolsPanelTab.NETWORK -> {
                                NetworkTabBody(
                                    entries = tabState?.network.orEmpty(),
                                    selectedType = selectedNetworkType,
                                    onSelectType = { selectedNetworkType = it },
                                    searchState = networkSearchState,
                                    selectedEntry = selectedNetworkEntry,
                                    onSelectEntry = { selectedNetworkEntry = it },
                                    onCopyEntry = { onCopyText("Network", it) },
                                )
                            }
                            DevToolsPanelTab.STORAGE -> {
                                StorageTabBody(
                                    area = storageArea,
                                    onSelectArea = { storageArea = it },
                                    snapshot = storageSnapshot,
                                    loading = storageLoading,
                                    onRefresh = {
                                        storageLoading = true
                                        onQueryStorage("list", storageArea, null, null) { snap ->
                                            storageLoading = false
                                            storageSnapshot = snap
                                        }
                                    },
                                    onMutate = { op, key, value ->
                                        storageLoading = true
                                        onQueryStorage(op, storageArea, key, value) { snap ->
                                            storageLoading = false
                                            storageSnapshot = snap
                                        }
                                    },
                                    onCopyValue = { onCopyText("Storage", it) },
                                )
                            }
                            DevToolsPanelTab.SOURCE -> {
                                SourceTabBody(
                                    text = sourceText,
                                    loading = sourceLoading,
                                    failed = sourceFailed,
                                    searchState = sourceSearchState,
                                    matchIndex = sourceMatchIdx,
                                    onMatchIndexChange = { sourceMatchIdx = it },
                                    onRefresh = {
                                        sourceLoading = true
                                        sourceFailed = false
                                        onQuerySource { src ->
                                            sourceLoading = false
                                            if (src != null) sourceText = src else sourceFailed = true
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DevToolsTonalInput(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    monospace: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val fieldBg = scheme.surfaceContainerHighest.copy(alpha = 0.72f)
    val style = if (monospace) {
        TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = scheme.onSurface)
    } else {
        MaterialTheme.typography.bodySmall.copy(color = scheme.onSurface)
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
            .background(fieldBg),
    ) {
        BasicTextField(
            state = state,
            lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(),
            keyboardOptions = keyboardOptions,
            onKeyboardAction = if (onKeyboardAction != null) {
                { onKeyboardAction() }
            } else {
                null
            },
            textStyle = style,
            cursorBrush = SolidColor(scheme.primary),
            decorator = { inner ->
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)) {
                    if (state.text.isEmpty()) {
                        Text(placeholder, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                    inner()
                }
            },
        )
    }
}

@Composable
private fun ConsoleTabBody(
    entries: List<DevToolsConsoleEntry>,
    selectedFilter: DevToolsConsoleLevel?,
    onSelectFilter: (DevToolsConsoleLevel?) -> Unit,
    searchState: TextFieldState,
    evalState: TextFieldState,
    onRunEval: () -> Unit,
    onCopyEntry: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val cardFill = scheme.surfaceContainerHigh.copy(alpha = 0.72f)
    val query = searchState.text.toString().trim()
    val filtered = remember(entries, selectedFilter, query) {
        entries.filter { e ->
            (selectedFilter == null || e.level == selectedFilter) &&
                (query.isEmpty() || e.message.contains(query, ignoreCase = true) || e.source.contains(query, ignoreCase = true))
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            EtchedActionPill(
                label = "All",
                style = if (selectedFilter == null) EtchedPillStyle.PRIMARY else EtchedPillStyle.TONAL,
                onClick = { onSelectFilter(null) },
            )
            listOf(
                DevToolsConsoleLevel.LOG to "Log",
                DevToolsConsoleLevel.INFO to "Info",
                DevToolsConsoleLevel.WARN to "Warn",
                DevToolsConsoleLevel.ERROR to "Error",
                DevToolsConsoleLevel.DEBUG to "Debug",
            ).forEach { (lvl, label) ->
                EtchedActionPill(
                    label = label,
                    style = if (selectedFilter == lvl) EtchedPillStyle.PRIMARY else EtchedPillStyle.TONAL,
                    onClick = { onSelectFilter(if (selectedFilter == lvl) null else lvl) },
                )
            }
        }

        DevToolsTonalInput(
            state = searchState,
            placeholder = "Filter console…",
            modifier = Modifier.fillMaxWidth(),
        )

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (entries.isEmpty()) "No console messages yet" else "No matching messages",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                items(filtered, key = { it.id }) { entry ->
                    val badgeColor = when (entry.level) {
                        DevToolsConsoleLevel.ERROR -> scheme.error
                        DevToolsConsoleLevel.WARN -> scheme.tertiary
                        DevToolsConsoleLevel.INFO -> scheme.primary
                        DevToolsConsoleLevel.INPUT -> scheme.secondary
                        DevToolsConsoleLevel.RESULT -> scheme.tertiary
                        else -> scheme.onSurfaceVariant
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(cardFill)
                            .etchedClickable(shape = RoundedCornerShape(10.dp), onClickLabel = "Copy message") { onCopyEntry(entry.message) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = entry.level.key.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier.width(44.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.message,
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                                color = scheme.onSurface,
                            )
                            if (entry.source.isNotEmpty()) {
                                val loc = if (entry.line > 0) "${entry.source}:${entry.line}" else entry.source
                                Text(
                                    text = loc,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DevToolsTonalInput(
                state = evalState,
                placeholder = "Run JavaScript…",
                monospace = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                onKeyboardAction = onRunEval,
                modifier = Modifier.weight(1f),
            )
            EtchedActionPill(
                label = "Run",
                style = EtchedPillStyle.PRIMARY,
                onClick = onRunEval,
            )
        }
    }
}

private data class DomTreeRow(
    val summary: DevToolsDomNodeSummary,
    val depth: Int,
    val expanded: Boolean,
)

@Composable
private fun ElementsTabBody(
    nodes: List<DomTreeRow>,
    detail: DevToolsDomNodeDetail?,
    loading: Boolean,
    failed: Boolean,
    expandedPaths: List<List<Int>>,
    onPick: () -> Unit,
    onRefresh: () -> Unit,
    onToggleExpand: (DomTreeRow) -> Unit,
    onSelectNode: (DomTreeRow) -> Unit,
    onMutateDom: (op: String, path: List<Int>, name: String?, value: String?) -> Unit,
    onCopyHtml: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val cardFill = scheme.surfaceContainerHigh.copy(alpha = 0.72f)
    var editAttrName by remember { mutableStateOf<String?>(null) }
    var editAttrInitial by remember { mutableStateOf("") }
    var addingAttr by remember { mutableStateOf(false) }
    var editingText by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EtchedActionPill(label = "Pick element", style = EtchedPillStyle.TONAL, onClick = onPick)
            EtchedActionPill(label = "Refresh", style = EtchedPillStyle.TONAL, onClick = onRefresh)
        }

        when {
            loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Loading DOM…", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            failed && nodes.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Unable to inspect page DOM", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(nodes, key = { it.summary.path.joinToString(".") }) { row ->
                        val s = row.summary
                        val isExpanded = expandedPaths.contains(s.path)
                        val isSelected = detail?.summary?.path == s.path
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) scheme.primary.copy(alpha = 0.16f) else cardFill)
                                .etchedClickable(shape = RoundedCornerShape(10.dp)) { onSelectNode(row) }
                                .padding(start = (8 + row.depth * 14).dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (s.childCount > 0) {
                                Text(
                                    text = if (isExpanded) "▾" else "▸",
                                    color = scheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .etchedClickable(shape = CircleShape, onClickLabel = if (isExpanded) "Collapse" else "Expand") {
                                            onToggleExpand(row)
                                        }
                                        .padding(horizontal = 4.dp),
                                )
                            } else {
                                Spacer(Modifier.width(14.dp))
                            }
                            val idPart = if (s.id.isNotEmpty()) "#${s.id}" else ""
                            val clsPart = if (s.className.isNotEmpty()) "." + s.className.trim().split(Regex("\\s+")).take(2).joinToString(".") else ""
                            Text(
                                text = "<${s.tag}$idPart$clsPart>",
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        if (detail != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.surfaceContainerHigh.copy(alpha = 0.78f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "<${detail.summary.tag}> (${detail.width}×${detail.height})",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        EtchedActionPill(label = "Copy HTML", style = EtchedPillStyle.TONAL) { onCopyHtml(detail.outerHtml) }
                        EtchedActionPill(label = "Delete", style = EtchedPillStyle.DESTRUCTIVE) { confirmDelete = true }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EtchedActionPill(label = "+ Attr", style = EtchedPillStyle.TONAL) { addingAttr = true }
                        EtchedActionPill(label = "Edit text", style = EtchedPillStyle.TONAL) { editingText = true }
                    }
                    detail.attributes.forEach { (k, v) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .etchedClickable(shape = RoundedCornerShape(8.dp)) {
                                    editAttrName = k
                                    editAttrInitial = v
                                }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(k, style = MaterialTheme.typography.labelSmall, color = scheme.primary)
                            Text(v, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        }
                    }
                    if (detail.styles.isNotEmpty()) {
                        Text("Computed styles", style = MaterialTheme.typography.labelMedium, color = scheme.onSurface)
                        detail.styles.take(12).forEach { (k, v) ->
                            Text("$k: $v", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp), color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (addingAttr && detail != null) {
        KeyValuePromptDialog(
            title = "Add attribute",
            initialKey = "",
            initialValue = "",
            keyReadOnly = false,
            onConfirm = { k, v ->
                addingAttr = false
                if (k.isNotBlank()) onMutateDom("setAttr", detail.summary.path, k.trim(), v)
            },
            onDismiss = { addingAttr = false },
        )
    }

    val editingAttr = editAttrName
    if (editingAttr != null && detail != null) {
        KeyValuePromptDialog(
            title = "Edit attribute",
            initialKey = editingAttr,
            initialValue = editAttrInitial,
            keyReadOnly = true,
            onConfirm = { _, v ->
                editAttrName = null
                onMutateDom("setAttr", detail.summary.path, editingAttr, v)
            },
            onDelete = {
                editAttrName = null
                onMutateDom("removeAttr", detail.summary.path, editingAttr, null)
            },
            onDismiss = { editAttrName = null },
        )
    }

    if (editingText && detail != null) {
        KeyValuePromptDialog(
            title = "Edit text",
            initialKey = "Text",
            initialValue = detail.ownText,
            keyReadOnly = true,
            onConfirm = { _, v ->
                editingText = false
                onMutateDom("setText", detail.summary.path, null, v)
            },
            onDismiss = { editingText = false },
        )
    }

    if (confirmDelete && detail != null) {
        EtchedDialog(
            title = "Delete element?",
            message = "Remove <${detail.summary.tag}> from the page?",
            icon = SolarIcons.TRASH,
            confirmLabel = "Delete",
            dismissLabel = "Cancel",
            onConfirm = {
                confirmDelete = false
                onMutateDom("remove", detail.summary.path, null, null)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun NetworkTabBody(
    entries: List<DevToolsNetworkEntry>,
    selectedType: String,
    onSelectType: (String) -> Unit,
    searchState: TextFieldState,
    selectedEntry: DevToolsNetworkEntry?,
    onSelectEntry: (DevToolsNetworkEntry?) -> Unit,
    onCopyEntry: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val cardFill = scheme.surfaceContainerHigh.copy(alpha = 0.72f)

    if (selectedEntry != null) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EtchedActionPill(label = "Back", style = EtchedPillStyle.TONAL) { onSelectEntry(null) }
                EtchedActionPill(label = "Copy", style = EtchedPillStyle.TONAL) { onCopyEntry(formatNetworkSummary(selectedEntry)) }
            }
            Text(selectedEntry.url, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp), color = scheme.onSurface)
            Text(
                "${selectedEntry.method} · ${selectedEntry.status} ${selectedEntry.statusText} · ${selectedEntry.durationMs}ms · ${formatBytes(selectedEntry.sizeBytes)}",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
            if (selectedEntry.error.isNotEmpty()) {
                Text("Error: ${selectedEntry.error}", style = MaterialTheme.typography.labelMedium, color = scheme.error)
            }
            Text("Request headers", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
            if (selectedEntry.requestHeaders.isEmpty()) {
                Text("None", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            } else {
                selectedEntry.requestHeaders.forEach { (k, v) ->
                    Text("$k: $v", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp), color = scheme.onSurfaceVariant)
                }
            }
            Text("Response headers", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
            if (selectedEntry.responseHeaders.isEmpty()) {
                Text("None", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            } else {
                selectedEntry.responseHeaders.forEach { (k, v) ->
                    Text("$k: $v", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp), color = scheme.onSurfaceVariant)
                }
            }
        }
        return
    }

    val query = searchState.text.toString().trim()
    val filtered = remember(entries, selectedType, query) {
        entries.filter { e ->
            val typeOk = when (selectedType) {
                "all" -> true
                "xhr" -> e.type in setOf("xhr", "beacon", "ping", "websocket")
                "js" -> e.type == "script"
                "css" -> e.type == "stylesheet"
                "img" -> e.type == "image"
                "doc" -> e.type in setOf("document", "frame")
                else -> e.type !in setOf("xhr", "beacon", "ping", "websocket", "script", "stylesheet", "image", "document", "frame")
            }
            typeOk && (query.isEmpty() || e.url.contains(query, ignoreCase = true) || e.method.contains(query, ignoreCase = true))
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("all" to "All", "xhr" to "XHR", "js" to "JS", "css" to "CSS", "img" to "Img", "doc" to "Doc", "other" to "Other")
                .forEach { (id, label) ->
                    EtchedActionPill(
                        label = label,
                        style = if (selectedType == id) EtchedPillStyle.PRIMARY else EtchedPillStyle.TONAL,
                        onClick = { onSelectType(id) },
                    )
                }
        }

        DevToolsTonalInput(
            state = searchState,
            placeholder = "Filter URL or method…",
            modifier = Modifier.fillMaxWidth(),
        )

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (entries.isEmpty()) "No network requests captured yet" else "No matching requests",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(filtered, key = { it.id }) { entry ->
                    val statusColor = when {
                        entry.failed || entry.status >= 400 -> scheme.error
                        entry.status in 300..399 -> scheme.tertiary
                        entry.status in 200..299 -> scheme.primary
                        else -> scheme.onSurfaceVariant
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(cardFill)
                            .etchedClickable(shape = RoundedCornerShape(10.dp)) { onSelectEntry(entry) }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (entry.failed) "ERR" else entry.status.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            modifier = Modifier.width(34.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.url,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${entry.method} · ${entry.type} · ${entry.durationMs}ms · ${formatBytes(entry.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageTabBody(
    area: String,
    onSelectArea: (String) -> Unit,
    snapshot: DevToolsStorageSnapshot?,
    loading: Boolean,
    onRefresh: () -> Unit,
    onMutate: (op: String, key: String?, value: String?) -> Unit,
    onCopyValue: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val cardFill = scheme.surfaceContainerHigh.copy(alpha = 0.72f)
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("cookies" to "Cookies", "local" to "Local", "session" to "Session").forEach { (id, label) ->
                EtchedActionPill(
                    label = label,
                    style = if (area == id) EtchedPillStyle.PRIMARY else EtchedPillStyle.TONAL,
                    onClick = { onSelectArea(id) },
                )
            }
            EtchedActionPill(label = "Refresh", style = EtchedPillStyle.TONAL, onClick = onRefresh)
            EtchedActionPill(label = "+ Add", style = EtchedPillStyle.TONAL) { adding = true }
            EtchedActionPill(label = "Clear", style = EtchedPillStyle.DESTRUCTIVE) { confirmClear = true }
        }

        if (loading && snapshot == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Loading storage…", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        } else {
            when (area) {
                "cookies" -> {
                    val items = snapshot?.cookies.orEmpty()
                    if (items.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text("No cookies for this page", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(items, key = { "${it.domain}:${it.path}:${it.name}" }) { c ->
                                CookieStorageRow(
                                    cookie = c,
                                    cardFill = cardFill,
                                    onEdit = { editing = c.name to c.value },
                                    onCopy = { onCopyValue("${c.name}=${c.value}") },
                                )
                            }
                        }
                    }
                }
                else -> {
                    val items = if (area == "local") snapshot?.local.orEmpty() else snapshot?.session.orEmpty()
                    if (items.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text("No $area storage entries", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(items, key = { it.first }) { (k, v) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(cardFill)
                                        .etchedClickable(shape = RoundedCornerShape(10.dp)) { editing = k to v }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(k, style = MaterialTheme.typography.labelMedium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(v, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    EtchedRoundButton(icon = SolarIcons.COPY, contentDescription = "Copy", onClick = { onCopyValue(v) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        KeyValuePromptDialog(
            title = "Add entry",
            initialKey = "",
            initialValue = "",
            keyReadOnly = false,
            onConfirm = { k, v ->
                adding = false
                if (k.isNotBlank()) onMutate("set", k.trim(), v)
            },
            onDismiss = { adding = false },
        )
    }

    val editingPair = editing
    if (editingPair != null) {
        KeyValuePromptDialog(
            title = "Edit entry",
            initialKey = editingPair.first,
            initialValue = editingPair.second,
            keyReadOnly = true,
            onConfirm = { _, v ->
                editing = null
                onMutate("set", editingPair.first, v)
            },
            onDelete = {
                editing = null
                onMutate("remove", editingPair.first, null)
            },
            onDismiss = { editing = null },
        )
    }

    if (confirmClear) {
        EtchedDialog(
            title = "Clear $area?",
            message = "Remove all entries in $area for this page?",
            icon = SolarIcons.TRASH,
            confirmLabel = "Clear",
            dismissLabel = "Cancel",
            onConfirm = {
                confirmClear = false
                onMutate("clear", null, null)
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun CookieStorageRow(
    cookie: DevToolsCookieEntry,
    cardFill: Color,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(cardFill)
            .etchedClickable(shape = RoundedCornerShape(10.dp), enabled = !cookie.httpOnly) { onEdit() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            val flags = buildList {
                if (cookie.httpOnly) add("HttpOnly")
                if (cookie.secure) add("Secure")
            }.joinToString(" · ")
            Text(
                text = if (flags.isNotEmpty()) "${cookie.name} ($flags)" else cookie.name,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = cookie.value,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        EtchedRoundButton(icon = SolarIcons.COPY, contentDescription = "Copy cookie", onClick = onCopy)
    }
}

@Composable
private fun SourceTabBody(
    text: String?,
    loading: Boolean,
    failed: Boolean,
    searchState: TextFieldState,
    matchIndex: Int,
    onMatchIndexChange: (Int) -> Unit,
    onRefresh: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val cardFill = scheme.surfaceContainerHigh.copy(alpha = 0.72f)
    val query = searchState.text.toString()
    val matches = remember(text, query) {
        if (text.isNullOrEmpty() || query.isEmpty()) emptyList()
        else buildList {
            var idx = text.indexOf(query, ignoreCase = true)
            while (idx >= 0 && size < 200) {
                add(idx)
                idx = text.indexOf(query, startIndex = idx + query.length.coerceAtLeast(1), ignoreCase = true)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DevToolsTonalInput(
                state = searchState,
                placeholder = "Find in source…",
                modifier = Modifier.weight(1f),
            )
            if (query.isNotEmpty()) {
                val safeIdx = if (matches.isEmpty()) 0 else matchIndex.coerceIn(0, matches.lastIndex)
                Text(
                    text = if (matches.isEmpty()) "0" else "${safeIdx + 1}/${matches.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
                EtchedRoundButton(
                    icon = SolarIcons.BACK,
                    contentDescription = "Previous match",
                    enabled = matches.isNotEmpty(),
                    onClick = { onMatchIndexChange(if (safeIdx <= 0) matches.lastIndex else safeIdx - 1) },
                )
                EtchedRoundButton(
                    icon = SolarIcons.FORWARD,
                    contentDescription = "Next match",
                    enabled = matches.isNotEmpty(),
                    onClick = { onMatchIndexChange(if (safeIdx >= matches.lastIndex) 0 else safeIdx + 1) },
                )
            }
            EtchedActionPill(label = "Refresh", style = EtchedPillStyle.TONAL, onClick = onRefresh)
        }

        when {
            loading && text == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Loading source…", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            failed && text == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Unable to load page source", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            else -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cardFill)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                ) {
                    Text(
                        text = text.orEmpty(),
                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        color = scheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyValuePromptDialog(
    title: String,
    initialKey: String,
    initialValue: String,
    keyReadOnly: Boolean,
    onConfirm: (String, String) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val keyState = rememberTextFieldState(initialKey)
    val valState = rememberTextFieldState(initialValue)
    EtchedDialog(
        title = title,
        message = null,
        confirmLabel = "Save",
        dismissLabel = "Cancel",
        onConfirm = { onConfirm(keyState.text.toString(), valState.text.toString()) },
        onDismiss = onDismiss,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!keyReadOnly) {
                    DevToolsTonalInput(
                        state = keyState,
                        placeholder = "Name",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                DevToolsTonalInput(
                    state = valState,
                    placeholder = "Value",
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (onDelete != null) {
                    EtchedActionPill(
                        label = "Delete entry",
                        style = EtchedPillStyle.DESTRUCTIVE,
                        onClick = onDelete,
                    )
                }
            }
        },
    )
}

private fun parseDomSummary(obj: JSONObject?): DevToolsDomNodeSummary? {
    if (obj == null) return null
    val pathArr = obj.optJSONArray("p") ?: return null
    val path = List(pathArr.length()) { pathArr.optInt(it) }
    return DevToolsDomNodeSummary(
        path = path,
        tag = obj.optString("t"),
        id = obj.optString("i"),
        className = obj.optString("c"),
        childCount = obj.optInt("n"),
        textPreview = obj.optString("x"),
    )
}

private fun parseDomChildren(raw: String?, depth: Int): List<DomTreeRow>? {
    if (raw.isNullOrBlank()) return null
    val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    if (obj.optBoolean("missing", false)) return null
    val arr = obj.optJSONArray("k") ?: return emptyList()
    val out = ArrayList<DomTreeRow>(arr.length())
    for (i in 0 until arr.length()) {
        val summary = parseDomSummary(arr.optJSONObject(i)) ?: continue
        out.add(DomTreeRow(summary, depth = depth, expanded = false))
    }
    return out
}

private fun parseDomDetail(raw: String?): DevToolsDomNodeDetail? {
    if (raw.isNullOrBlank()) return null
    val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    if (obj.optBoolean("missing", false)) return null
    val summary = parseDomSummary(obj.optJSONObject("s")) ?: return null
    fun pairs(arr: JSONArray?): List<Pair<String, String>> {
        if (arr == null) return emptyList()
        return List(arr.length()) { idx ->
            val p = arr.optJSONArray(idx)
            p?.optString(0).orEmpty() to p?.optString(1).orEmpty()
        }
    }
    return DevToolsDomNodeDetail(
        summary = summary,
        attributes = pairs(obj.optJSONArray("a")),
        ownText = obj.optString("x"),
        outerHtml = obj.optString("h"),
        styles = pairs(obj.optJSONArray("st")),
        width = obj.optInt("w"),
        height = obj.optInt("ht"),
    )
}

private fun insertDomChildren(
    list: List<DomTreeRow>,
    parentPath: List<Int>,
    children: List<DomTreeRow>,
): List<DomTreeRow> {
    val idx = list.indexOfFirst { it.summary.path == parentPath }
    if (idx < 0) return list
    val cleaned = collapseDomChildren(list, parentPath)
    val insertAt = cleaned.indexOfFirst { it.summary.path == parentPath } + 1
    return cleaned.take(insertAt) + children + cleaned.drop(insertAt)
}

private fun collapseDomChildren(list: List<DomTreeRow>, parentPath: List<Int>): List<DomTreeRow> =
    list.filterNot { row ->
        row.summary.path.size > parentPath.size &&
            row.summary.path.subList(0, parentPath.size) == parentPath
    }

private fun formatBytes(bytes: Long): String = when {
    bytes < 0 -> "—"
    bytes < 1024 -> "${bytes}B"
    bytes < 1024 * 1024 -> "${bytes / 1024}KB"
    else -> String.format(java.util.Locale.US, "%.1fMB", bytes / (1024f * 1024f))
}

private fun formatNetworkSummary(entry: DevToolsNetworkEntry): String = buildString {
    appendLine("${entry.method} ${entry.url}")
    appendLine("Status: ${entry.status} ${entry.statusText}")
    appendLine("Type: ${entry.type}, Duration: ${entry.durationMs}ms, Size: ${formatBytes(entry.sizeBytes)}")
    if (entry.error.isNotEmpty()) appendLine("Error: ${entry.error}")
    if (entry.requestHeaders.isNotEmpty()) {
        appendLine("Request Headers:")
        entry.requestHeaders.forEach { (k, v) -> appendLine("  $k: $v") }
    }
    if (entry.responseHeaders.isNotEmpty()) {
        appendLine("Response Headers:")
        entry.responseHeaders.forEach { (k, v) -> appendLine("  $k: $v") }
    }
}

private fun formatStorageDump(snapshot: DevToolsStorageSnapshot?): String {
    if (snapshot == null) return ""
    return buildString {
        appendLine("Cookies (${snapshot.cookies.size}):")
        snapshot.cookies.forEach { appendLine("  ${it.name}=${it.value}") }
        appendLine("localStorage (${snapshot.local.size}):")
        snapshot.local.forEach { (k, v) -> appendLine("  $k=$v") }
        appendLine("sessionStorage (${snapshot.session.size}):")
        snapshot.session.forEach { (k, v) -> appendLine("  $k=$v") }
    }
}
