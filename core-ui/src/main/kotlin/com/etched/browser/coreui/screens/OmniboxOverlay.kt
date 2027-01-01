// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.FaviconLoadState
import com.etched.browser.coreui.components.EtchedFrostedCard
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.FaviconImage
import com.etched.browser.coreui.components.GlassIconButton
import com.etched.browser.coreui.components.SegmentPosition
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.etchedCombinedClickable
import com.etched.browser.coreui.components.etchedCombinedHitTarget
import com.etched.browser.coreui.components.etchedPressScale
import com.etched.browser.coreui.components.etchedRipple
import com.etched.browser.coreui.components.segmentPositionFor
import com.etched.browser.coreui.components.segmentShape
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.SnapshotBlurBackdrop
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.coreui.overlays.AnchoredRectPx
import com.etched.browser.coreui.overlays.EtchedAnchoredMenu
import com.etched.browser.coreui.overlays.EtchedMenuOption
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.EngineOverrideState
import com.etched.browser.engineapi.FaviconUrlPolicy
import com.etched.browser.engineapi.Frecency
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.InlineAutocomplete
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.SearchEngineKeywords
import com.etched.browser.engineapi.SearchSuggestionProvider
import com.etched.browser.engineapi.UrlParser
import com.etched.browser.engineapi.SuggestionKind
import com.etched.browser.engineapi.SuggestionMerger
import com.etched.browser.engineapi.SuggestionPrivacy
import com.etched.browser.engineapi.SuggestionRequestGate
import com.etched.browser.engineapi.SuggestionRow
import com.etched.browser.engineapi.SuggestionSettings
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.UrlClassification
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

internal object OmniboxFieldSyncPolicy {
    fun shouldApplyStateTransform(
        targetText: String,
        targetSelectionStart: Int,
        targetSelectionEnd: Int,
        lastEmittedText: String,
        lastEmittedSelectionStart: Int,
        lastEmittedSelectionEnd: Int,
        currentText: String,
        currentSelectionStart: Int,
        currentSelectionEnd: Int,
        isComposing: Boolean,
    ): Boolean {
        if (isComposing) return false
        val userMovedPast = currentText != lastEmittedText ||
            currentSelectionStart != lastEmittedSelectionStart ||
            currentSelectionEnd != lastEmittedSelectionEnd
        if (userMovedPast) return false
        return targetText != currentText ||
            targetSelectionStart != currentSelectionStart ||
            targetSelectionEnd != currentSelectionEnd
    }
}

internal enum class OmniboxTrailingAction {
    CLEAR,
    CLOSE,
}

internal fun omniboxTrailingAction(text: String): OmniboxTrailingAction =
    if (text.isNotEmpty()) OmniboxTrailingAction.CLEAR else OmniboxTrailingAction.CLOSE

internal fun omniboxBottomInsetPx(imeBottomPx: Int, navBottomPx: Int): Int =
    maxOf(imeBottomPx, navBottomPx)

internal fun reverseSuggestionSegmentPosition(index: Int, count: Int) =
    segmentPositionFor((count - 1 - index).coerceAtLeast(0), count)

internal fun omniboxGroupSegmentPosition(reverseIndex: Int, totalCount: Int): SegmentPosition =
    reverseSuggestionSegmentPosition(reverseIndex, totalCount)

/**
 * Shared layout spec for the address editor bar (8dp rhythm).
 * Engine icon, field and trailing action share insets and centerlines;
 * suggestions stack upward above the bottom-docked bar.
 */
object OmniboxLayout {
    val SCREEN_INSET = EtchedUiTokens.ScreenMargin
    val FIELD_HEIGHT = EtchedUiTokens.CapsuleHeight
    val HEADER_HEIGHT = FIELD_HEIGHT
    val CLOSE_DIAMETER = FIELD_HEIGHT
    val CHIP_HEIGHT = EtchedUiTokens.ControlHeight
    val CONTENT_INSET = EtchedUiTokens.ScreenMargin
    val TRAILING_INSET = EtchedUiTokens.ControlGap
    val ICON_BOX = EtchedUiTokens.ControlIconSize
    val ICON_SIZE = EtchedUiTokens.ControlIconSize
    val ICON_TEXT_GAP = EtchedUiTokens.ControlIconTextGap
    val GAP_AFTER_HEADER = EtchedUiTokens.ControlGap
    val GAP_FIELD_LIST = EtchedUiTokens.SectionGap
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OmniboxOverlay(
    initialUrl: String,
    searchEngine: SearchEngine,
    historySuggestions: List<HistoryRecord>,
    suggestionsEnabled: Boolean = true,
    glassEnabled: Boolean,
    glassIntensity: Float,
    isLoading: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
    bookmarks: List<BookmarkRecord> = emptyList(),
    openTabs: List<TabRecord> = emptyList(),
    currentTabId: String? = null,
    isPrivateTab: Boolean = false,
    suggestionSettings: SuggestionSettings = SuggestionSettings(),
    suggestionProviderFactory: (() -> SearchSuggestionProvider?)? = null,
    onDeleteHistorySuggestion: (String) -> Unit = {},
    onSwitchTab: (String) -> Unit = {},
    acceptLanguage: String? = null,
    /** Engines offered by the chip switcher; chip is inert with a single engine. */
    availableEngines: List<SearchEngine> = SearchEngine.BUILT_IN,
    /** Persists [engine] as the default (Settings > Search > Default Search Engine). */
    onSetAsDefaultEngine: (SearchEngine) -> Unit = {},
    onManageEngines: () -> Unit = {},
    faviconStateFor: (url: String, isPrivate: Boolean) -> FaviconLoadState = { _, _ -> FaviconLoadState.None },
    cachedFaviconStateFor: (url: String, isPrivate: Boolean) -> FaviconLoadState = { _, _ -> FaviconLoadState.None },
    searchEssentialsEnabled: Boolean = false,
    searchEssentials: List<com.etched.browser.browser.SearchEssentialItem> = emptyList(),
    isProfileLocked: Boolean = false,
    onRenameSearchEssential: ((String, String) -> Unit)? = null,
    onMoveSearchEssential: ((String, Int) -> Unit)? = null,
    onRemoveSearchEssential: ((String) -> Unit)? = null,
) {
    val resolvedBackdrop = com.etched.browser.coreui.overlays.resolveOverlayBackdrop(
        layerId = "screen_OMNIBOX",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
    )
    val hazeState = resolvedBackdrop.hazeState
    val haptic = LocalHapticFeedback.current
    val animationsEnabled = rememberAnimationsEnabled()
    val focusRequester = remember { FocusRequester() }
    val initialText = if (initialUrl == "about:blank") "" else initialUrl
    var field by remember {
        mutableStateOf(TextFieldValue(initialText, selection = TextRange(0, initialText.length)))
    }
    val omniboxState = rememberTextFieldState(
        initialText = field.text,
        initialSelection = field.selection,
    )
    var lastEmittedField by remember { mutableStateOf(field) }
    fun applyProgrammaticField(next: TextFieldValue) {
        field = next
        lastEmittedField = next
        omniboxState.edit {
            replace(0, length, next.text)
            val maxLen = length
            selection = TextRange(
                next.selection.start.coerceIn(0, maxLen),
                next.selection.end.coerceIn(0, maxLen),
            )
        }
    }
    // Lazily created on first omnibox composition (first focus); never at cold start.
    val provider = remember(suggestionProviderFactory) { suggestionProviderFactory?.invoke() }
    val gate = remember { SuggestionRequestGate() }
    var remoteSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var remoteQuery by remember { mutableStateOf("") }
    var dismissedCompletion by remember { mutableStateOf<String?>(null) }
    // One-off engine override for this editor session only; recomposition-scoped
    // state dies with the overlay, so closing the editor reverts to the default.
    val engineOverride = remember { EngineOverrideState() }
    var overrideTick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") overrideTick
    val effectiveEngine = engineOverride.effective(searchEngine)
    var showEngineMenu by remember { mutableStateOf(false) }
    var engineAnchorBounds by remember { mutableStateOf<AnchoredRectPx?>(null) }
    val chipTappable = availableEngines.size > 1
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val enterProgress = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val enterSlidePx = with(density) { 28.dp.toPx() }
    LaunchedEffect(Unit) {
        if (animationsEnabled) {
            enterProgress.animateTo(1f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
        }
    }

    val context = LocalContext.current
    val hasClipboardText = remember {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.hasPrimaryClip() == true &&
            (cm.primaryClipDescription?.hasMimeType("text/*") == true)
    }

    fun submitText(raw: String) {
        if (engineOverride.override == null) {
            onSubmit(raw)
        } else {
            val classified = UrlParser.classify(raw, effectiveEngine)
            if (classified is UrlClassification.Search) {
                if (com.etched.browser.coreui.BuildConfig.DEBUG) {
                    android.util.Log.d(
                        "etched.omnibox",
                        "submit engine=${effectiveEngine.id} host=${UrlParser.displayHost(classified.searchUrl)}",
                    )
                }
                onSubmit(classified.searchUrl)
            } else {
                onSubmit(raw)
            }
        }
    }
    val effectiveSettings = remember(suggestionSettings, suggestionsEnabled) {
        suggestionSettings.copy(
            remoteEnabled = suggestionSettings.remoteEnabled && suggestionsEnabled,
            historyEnabled = suggestionSettings.historyEnabled && suggestionsEnabled,
        )
    }
    val language = acceptLanguage ?: remember {
        runCatching { Locale.getDefault().toLanguageTag() }.getOrNull()
    }

    // Hosts eligible for inline completion, most frequent/recent first.
    val completionHosts = remember(historySuggestions, bookmarks, openTabs) {
        val now = System.currentTimeMillis()
        val rankedHistory = Frecency.rank(historySuggestions, { it.visitCount }, { it.visitedAtEpochMs }, now)
        InlineAutocomplete.hostsOf(
            rankedHistory.map { it.url } + bookmarks.map { it.url } + openTabs.map { it.url },
        )
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    // Debounced remote fetch: cancelled on every keystroke (effect restart),
    // generation-guarded against stale results, waits for IME composition to settle.
    LaunchedEffect(field.text, effectiveEngine.id) {
        val generation = gate.next()
        val query = field.text.trim()
        if (query.isEmpty() || provider == null) {
            remoteSuggestions = emptyList()
            remoteQuery = ""
            return@LaunchedEffect
        }
        delay(SuggestionRequestGate.DEBOUNCE_MS)
        // Wait for composition to settle: while composing, poll until the
        // composition clears and the text is stable for a settle window.
        var stableText = field.text
        var stableRounds = 0
        while (field.composition != null && gate.isCurrent(generation)) {
            delay(SuggestionRequestGate.COMPOSITION_SETTLE_MS)
            if (field.text == stableText) {
                stableRounds++
                if (stableRounds >= 2) break
            } else {
                stableText = field.text
                stableRounds = 0
            }
        }
        if (!gate.isCurrent(generation)) return@LaunchedEffect
        val settledQuery = field.text.trim()
        if (settledQuery != query) return@LaunchedEffect
        if (!gate.allowsFetch(settledQuery, composing = false, isPrivateTab, effectiveSettings)) {
            remoteSuggestions = emptyList()
            remoteQuery = ""
            return@LaunchedEffect
        }
        val results = provider.suggestions(
            query = settledQuery,
            engine = effectiveEngine,
            acceptLanguage = language,
            isPrivateTab = isPrivateTab,
            settings = effectiveSettings,
        )
        if (gate.isCurrent(generation) && field.text.trim() == settledQuery) {
            remoteSuggestions = results
            remoteQuery = settledQuery
        }
    }

    val typedText = field.text.trim()
    val rows = remember(
        typedText, remoteSuggestions, remoteQuery,
        historySuggestions, bookmarks, openTabs, currentTabId,
        effectiveSettings, effectiveEngine.name, isPrivateTab,
    ) {
        SuggestionMerger.build(
            input = typedText,
            remote = if (remoteQuery.equals(typedText, ignoreCase = true)) remoteSuggestions else emptyList(),
            history = historySuggestions,
            bookmarks = bookmarks,
            openTabs = openTabs,
            currentTabId = currentTabId,
            searchEngineName = effectiveEngine.name,
            settings = effectiveSettings,
            nowMs = System.currentTimeMillis(),
        )
    }
    LaunchedEffect(typedText, rows.isEmpty()) {
        if (rows.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    fun handleValueChange(newValue: TextFieldValue, isComposing: Boolean = false) {
        val previous = field
        val prevSelection = previous.selection
        val hadCompletionSelection = prevSelection.end > prevSelection.start &&
            prevSelection.end == previous.text.length
        val baseText = if (hadCompletionSelection) {
            previous.text.substring(0, prevSelection.start)
        } else {
            previous.text
        }
        // Backspace over a selected completion removes just the completion,
        // and that dismissal sticks until the typed text changes by typing.
        if (hadCompletionSelection && newValue.text == baseText) {
            dismissedCompletion = previous.text
            field = TextFieldValue(newValue.text, TextRange(newValue.selection.start))
            return
        }
        val typed = newValue.text
        if (typed != baseText) {
            // Typing/paste moved past the dismissed state; allow future completions.
            if (dismissedCompletion != null && !previous.text.startsWith(dismissedCompletion.orEmpty())) {
                dismissedCompletion = null
            }
        }
        val collapsedAtEnd = newValue.selection.collapsed && newValue.selection.start == typed.length
        if (collapsedAtEnd) {
            // Quick keyword: "<keyword> " / "@name " at the start selects that
            // engine for this search and strips the prefix from the field.
            val parsed = SearchEngineKeywords.parsePrefix(typed, availableEngines)
            if (parsed != null) {
                val tokenEnd = parsed.prefixLength - 1
                val justTypedSpace = baseText == typed.substring(0, tokenEnd) || baseText.isEmpty()
                if (justTypedSpace && parsed.engine.id != effectiveEngine.id) {
                    engineOverride.select(parsed.engine)
                    overrideTick++
                    dismissedCompletion = null
                    field = TextFieldValue(parsed.remainder, TextRange(parsed.remainder.length))
                    return
                }
            }
        }
        if (!isComposing && collapsedAtEnd && effectiveSettings.inlineAutocompleteEnabled) {
            val completion = InlineAutocomplete.completion(typed, completionHosts, enabled = true)
            if (completion != null && completion != dismissedCompletion) {
                field = TextFieldValue(completion, TextRange(typed.length, completion.length))
                return
            }
        }
        field = newValue
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SnapshotBlurBackdrop(
            snapshot = resolvedBackdrop.snapshot,
            hazeState = hazeState,
            blurFullScreen = true,
            glassEnabled = glassEnabled,
        )

        val showPasteAndGo = hasClipboardText && (field.text.isEmpty() || field.text == initialText)

        val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(
                        WindowInsets.displayCutout.only(WindowInsetsSides.Top),
                    ),
                )
                .windowInsetsPadding(
                    WindowInsets.ime
                        .union(WindowInsets.navigationBars)
                        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val showEssentials = com.etched.browser.browser.SearchEssentialsRules.shouldShowInOmnibox(
                    enabled = searchEssentialsEnabled,
                    isPrivateTab = isPrivateTab,
                    isProfileLocked = isProfileLocked,
                    addressTrimmed = typedText,
                    initialAddressTrimmed = initialText.trim(),
                    itemCount = searchEssentials.size,
                )
                if (showEssentials) {
                    var renamingEssential by remember { mutableStateOf<com.etched.browser.browser.SearchEssentialItem?>(null) }
                    GlassSurface(
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        glassIntensity = glassIntensity,
                        shape = RoundedCornerShape(EtchedUiTokens.SheetCornerRadius),
                        preBlurredBackdrop = true,
                        blurRadius = 32.dp,
                        elevated = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth)
                            .padding(
                                start = OmniboxLayout.SCREEN_INSET,
                                end = OmniboxLayout.SCREEN_INSET,
                                top = if (windowInfo.isShortHeight) 6.dp else 12.dp,
                                bottom = if (windowInfo.isShortHeight) 6.dp else 12.dp,
                            ),
                    ) {
                        com.etched.browser.coreui.components.SearchEssentialsGrid(
                            essentials = searchEssentials,
                            faviconStateFor = { url -> cachedFaviconStateFor(url, false) },
                            onOpen = { item -> submitText(item.url) },
                            onRename = onRenameSearchEssential?.let { { item -> renamingEssential = item } },
                            onMove = onMoveSearchEssential?.let { move ->
                                { item, offset -> item.customId?.let { id -> move(id, offset) } }
                            },
                            onRemove = onRemoveSearchEssential?.let { remove ->
                                { item -> item.customId?.let { id -> remove(id) } }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                        )
                    }
                    renamingEssential?.let { item ->
                        var draft by remember(item.id) { mutableStateOf(item.title) }
                        com.etched.browser.coreui.overlays.EtchedDialog(
                            title = "Rename essential",
                            confirmLabel = "Save",
                            dismissLabel = "Cancel",
                            onConfirm = {
                                item.customId?.let { id -> onRenameSearchEssential?.invoke(id, draft) }
                                renamingEssential = null
                            },
                            onDismiss = { renamingEssential = null },
                        ) {
                            com.etched.browser.coreui.components.EtchedTonalField(
                                value = draft,
                                onValueChange = { draft = it },
                                placeholder = "Name",
                            )
                        }
                    }
                } else if (rows.isNotEmpty() || showPasteAndGo) {
                    val totalGroupCount = rows.size + (if (showPasteAndGo) 1 else 0)
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        // Shadow margin: etchedSoftShadow extends ~8dp sides/top and
                        // ~12dp below the group; horizontal SCREEN_INSET aligns edges
                        // cleanly with the bottom search bar.
                        contentPadding = PaddingValues(
                            start = OmniboxLayout.SCREEN_INSET,
                            top = if (windowInfo.isShortHeight) 6.dp else 12.dp,
                            end = OmniboxLayout.SCREEN_INSET,
                            bottom = if (windowInfo.isShortHeight) 6.dp else 12.dp,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth),
                    ) {
                        if (showPasteAndGo) {
                            item(key = "paste_and_go") {
                                val pastePosition = omniboxGroupSegmentPosition(0, totalGroupCount)
                                EtchedFrostedCard(
                                    hazeState = null,
                                    glassEnabled = glassEnabled,
                                    position = pastePosition,
                                    preBlurredBackdrop = true,
                                    onClick = null,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .etchedClickable(segmentShape(pastePosition), onClickLabel = "Paste and go") {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val pasted = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                                                    ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                                    ?.takeIf { it.isNotBlank() }
                                                if (pasted != null) {
                                                    val classified = UrlParser.classify(
                                                        pasted,
                                                        effectiveEngine,
                                                        com.etched.browser.engineapi.InputSource.PASTE_AND_GO,
                                                    )
                                                    if (classified !is UrlClassification.Blocked) {
                                                        submitText(pasted)
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SolarIcon(
                                            SolarIcons.LINEAR_FORWARD,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Paste and go",
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = "Open copied link or search",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (rows.isNotEmpty()) {
                            itemsIndexed(
                                items = rows,
                                key = { _, it -> it.stableKey },
                                contentType = { _, it -> it.kind },
                            ) { index, row ->
                                val rowPosition = omniboxGroupSegmentPosition(
                                    reverseIndex = index + (if (showPasteAndGo) 1 else 0),
                                    totalCount = totalGroupCount,
                                )
                                SuggestionRowItem(
                                    row = row,
                                    typed = typedText,
                                    position = rowPosition,
                                    glassEnabled = glassEnabled,
                                    itemModifier = if (animationsEnabled) Modifier.animateItem() else Modifier,
                                    cachedFaviconState = row.url?.let { cachedFaviconStateFor(it, isPrivateTab) }
                                        ?: FaviconLoadState.None,
                                    animationsEnabled = animationsEnabled,
                                    onTap = {
                                        when (row.kind) {
                                            SuggestionKind.OPEN_TAB -> row.tabId?.let(onSwitchTab)
                                            else -> submitText(row.query ?: row.url ?: row.text)
                                        }
                                    },
                                    onFill = {
                                        applyProgrammaticField(TextFieldValue(row.fillText, TextRange(row.fillText.length)))
                                    },
                                    onRemoveHistory = row.historyUrl?.let { url ->
                                        {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onDeleteHistorySuggestion(url)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                glassIntensity = glassIntensity,
                shape = RoundedCornerShape(EtchedUiTokens.SheetCornerRadius),
                preBlurredBackdrop = true,
                blurRadius = 40.dp,
                elevated = true,
                shadowYOffset = (-3).dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth)
                    .padding(
                        start = OmniboxLayout.SCREEN_INSET,
                        end = OmniboxLayout.SCREEN_INSET,
                        top = 0.dp,
                        bottom = if (windowInfo.isShortHeight) 4.dp else 8.dp,
                    )
                    .graphicsLayer {
                        val p = enterProgress.value
                        translationY = enterSlidePx * (1f - p)
                        val s = 0.94f + 0.06f * p
                        scaleX = s
                        scaleY = s
                        alpha = 0.4f + 0.6f * p
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = OmniboxLayout.FIELD_HEIGHT)
                        .padding(horizontal = EtchedUiTokens.CompactCapsuleInset),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val scheme = MaterialTheme.colorScheme
                    val engineChipBg = if (chipTappable) {
                        scheme.surfaceContainerHighest
                    } else {
                        scheme.surfaceContainerHigh
                    }
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (showEngineMenu) 180f else 0f,
                        animationSpec = tween(durationMillis = if (animationsEnabled) 180 else 0),
                        label = "engineChipChevron",
                    )
                    val engineInteraction = remember { MutableInteractionSource() }
                    val engineModifier = Modifier
                        .heightIn(min = EtchedUiTokens.TouchTargetSize)
                        .onGloballyPositioned { coords ->
                            val b = coords.boundsInRoot()
                            engineAnchorBounds = AnchoredRectPx(b.left, b.top, b.right, b.bottom)
                        }
                        .then(
                            if (chipTappable) {
                                Modifier.etchedCombinedHitTarget(
                                    interactionSource = engineInteraction,
                                    onClickLabel = "Search engine: ${effectiveEngine.name}, tap to change",
                                    onClick = { showEngineMenu = !showEngineMenu },
                                )
                            } else {
                                Modifier.semantics {
                                    contentDescription = "Search engine: ${effectiveEngine.name}"
                                }
                            },
                        )
                        .padding(horizontal = if (chipTappable) 2.dp else 0.dp)
                    Box(
                        modifier = engineModifier,
                        contentAlignment = Alignment.Center,
                    ) {
                        val engineIconUrl = FaviconUrlPolicy.searchEngineIconUrl(effectiveEngine)
                        val engineIconState = if (engineIconUrl != null) {
                            faviconStateFor(engineIconUrl, false)
                        } else {
                            FaviconLoadState.None
                        }
                        Row(
                            modifier = Modifier
                                .height(EtchedUiTokens.MediumControlHeight)
                                .then(
                                    if (chipTappable) {
                                        Modifier
                                            .etchedPressScale(engineInteraction)
                                            .clip(CircleShape)
                                            .background(engineChipBg)
                                            .etchedRipple(engineInteraction)
                                            .padding(start = 8.dp, end = 6.dp)
                                    } else {
                                        Modifier.padding(horizontal = 8.dp)
                                    },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FaviconImage(
                                state = engineIconState,
                                size = OmniboxLayout.ICON_SIZE,
                                chipBackgroundColor = engineChipBg,
                                animationsEnabled = animationsEnabled,
                            ) {
                                SolarIcon(
                                    SolarIcons.SEARCH,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(OmniboxLayout.ICON_SIZE),
                                )
                            }
                            if (chipTappable) {
                                SolarIcon(
                                    icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant.copy(alpha = 0.78f),
                                    modifier = Modifier
                                        .size(EtchedUiTokens.InlineIndicatorSize)
                                        .graphicsLayer { rotationZ = chevronRotation },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    val fieldTextStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = OmniboxLayout.FIELD_HEIGHT),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        val latestField by androidx.compose.runtime.rememberUpdatedState(field)
                        val latestHandleValueChange by androidx.compose.runtime.rememberUpdatedState(::handleValueChange)
                        LaunchedEffect(field) {
                            if (
                                OmniboxFieldSyncPolicy.shouldApplyStateTransform(
                                    targetText = field.text,
                                    targetSelectionStart = field.selection.start,
                                    targetSelectionEnd = field.selection.end,
                                    lastEmittedText = lastEmittedField.text,
                                    lastEmittedSelectionStart = lastEmittedField.selection.start,
                                    lastEmittedSelectionEnd = lastEmittedField.selection.end,
                                    currentText = omniboxState.text.toString(),
                                    currentSelectionStart = omniboxState.selection.start,
                                    currentSelectionEnd = omniboxState.selection.end,
                                    isComposing = omniboxState.composition != null,
                                )
                            ) {
                                omniboxState.edit {
                                    replace(0, length, field.text)
                                    val maxLen = length
                                    selection = TextRange(
                                        field.selection.start.coerceIn(0, maxLen),
                                        field.selection.end.coerceIn(0, maxLen),
                                    )
                                }
                                lastEmittedField = TextFieldValue(omniboxState.text.toString(), omniboxState.selection)
                            }
                        }
                        LaunchedEffect(omniboxState) {
                            androidx.compose.runtime.snapshotFlow {
                                Triple(
                                    omniboxState.text.toString(),
                                    omniboxState.selection,
                                    omniboxState.composition != null,
                                )
                            }
                                .distinctUntilChanged()
                                .collect { (text, selection, isComposing) ->
                                    val incoming = TextFieldValue(text, selection)
                                    lastEmittedField = incoming
                                    if (incoming.text != latestField.text || incoming.selection != latestField.selection) {
                                        latestHandleValueChange(incoming, isComposing)
                                    }
                                }
                        }
                        com.etched.browser.coreui.theme.NoExtractUiTextInput(
                            enabled = com.etched.browser.browser.EtchedAdaptiveLayout.shouldUseNoExtractUi(windowInfo),
                        ) {
                        BasicTextField(
                            state = omniboxState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = fieldTextStyle,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            onKeyboardAction = { submitText(omniboxState.text.toString()) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                            decorator = { inner ->
                                if (omniboxState.text.isEmpty()) {
                                    Text(
                                        "Search ${effectiveEngine.name} or enter URL",
                                        style = fieldTextStyle.copy(
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                inner()
                            },
                        )
                        }
                    }
                    if (isLoading) {
                        LoadingIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    val trailingAction = omniboxTrailingAction(omniboxState.text.toString())
                    EtchedRoundButton(
                        icon = if (trailingAction == OmniboxTrailingAction.CLEAR) {
                            SolarIcons.OUTLINE_CLOSE
                        } else {
                            SolarIcons.CLOSE
                        },
                        contentDescription = if (trailingAction == OmniboxTrailingAction.CLEAR) "Clear" else "Close",
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = {
                            if (trailingAction == OmniboxTrailingAction.CLEAR) {
                                dismissedCompletion = null
                                applyProgrammaticField(TextFieldValue(""))
                            } else {
                                onDismiss()
                            }
                        },
                    )
                }
            }
        }

        if (chipTappable && showEngineMenu) {
            val scheme = MaterialTheme.colorScheme
            val menuItems = availableEngines.map { engine ->
                val engineIconUrl = FaviconUrlPolicy.searchEngineIconUrl(engine)
                val engineIconState = if (engineIconUrl != null) {
                    faviconStateFor(engineIconUrl, false)
                } else {
                    FaviconLoadState.None
                }
                EtchedMenuOption(
                    id = engine.id,
                    label = engine.name,
                    leadingContent = {
                        Box(
                            modifier = Modifier.size(28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            FaviconImage(
                                state = engineIconState,
                                size = OmniboxLayout.ICON_SIZE,
                                chipBackgroundColor = scheme.surfaceContainerHigh,
                                animationsEnabled = animationsEnabled,
                            ) {
                                if (engine.id == "custom") {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(scheme.primaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = engine.name.take(1).uppercase(),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = scheme.onPrimaryContainer,
                                            maxLines = 1,
                                        )
                                    }
                                } else {
                                    SolarIcon(
                                        icon = SolarIcons.SEARCH,
                                        contentDescription = null,
                                        tint = scheme.primary,
                                        modifier = Modifier.size(OmniboxLayout.ICON_SIZE),
                                    )
                                }
                            }
                        }
                    },
                    selected = engine.id == effectiveEngine.id,
                    trailing = if (engine.id != searchEngine.id) {
                        {
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    onSetAsDefaultEngine(engine)
                                    showEngineMenu = false
                                },
                            ) {
                                Text(
                                    "Set default",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    } else {
                        null
                    },
                    onLongClickLabel = "Set ${engine.name} as default",
                    onLongClick = if (engine.id != searchEngine.id) {
                        {
                            onSetAsDefaultEngine(engine)
                            engineOverride.select(engine)
                            overrideTick++
                            showEngineMenu = false
                        }
                    } else {
                        null
                    },
                    onClick = {
                        engineOverride.select(engine)
                        overrideTick++
                    },
                )
            } + EtchedMenuOption(
                id = "__manage__",
                label = "Manage search engines",
                icon = SolarIcons.SETTINGS,
                onClick = onManageEngines,
            )
            EtchedAnchoredMenu(
                expanded = true,
                items = menuItems,
                alignment = Alignment.BottomStart,
                onDismiss = { showEngineMenu = false },
                anchorBounds = engineAnchorBounds,
                preferAbove = true,
            )
        }
    }
}

private fun iconFor(kind: SuggestionKind): SolarIcons = when (kind) {
    SuggestionKind.PRIMARY_SEARCH,
    SuggestionKind.REMOTE_SEARCH,
    SuggestionKind.RECENT_SEARCH,
    -> SolarIcons.SEARCH
    SuggestionKind.PRIMARY_GOTO -> SolarIcons.GLOBE
    SuggestionKind.HISTORY -> SolarIcons.HISTORY
    SuggestionKind.BOOKMARK -> SolarIcons.BOOKMARK
    SuggestionKind.OPEN_TAB -> SolarIcons.TABS
}

private fun kindLabel(kind: SuggestionKind): String = when (kind) {
    SuggestionKind.PRIMARY_SEARCH -> "Search"
    SuggestionKind.PRIMARY_GOTO -> "Go to"
    SuggestionKind.REMOTE_SEARCH -> "Search suggestion"
    SuggestionKind.HISTORY -> "History"
    SuggestionKind.BOOKMARK -> "Bookmark"
    SuggestionKind.OPEN_TAB -> "Open tab"
    SuggestionKind.RECENT_SEARCH -> "Recent search"
}

@Composable
private fun SuggestionRowText(text: String, typed: String, isPrimary: Boolean) {
    val style = MaterialTheme.typography.bodyMedium
    if (typed.isNotEmpty() && text.length > typed.length && text.startsWith(typed, ignoreCase = true)) {
        Text(
            text = buildAnnotatedString {
                append(typed)
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(text.substring(typed.length))
                }
            },
            style = style.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    } else {
        Text(
            text = text,
            style = style.copy(fontWeight = if (isPrimary) FontWeight.SemiBold else FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SuggestionRowItem(
    row: SuggestionRow,
    typed: String,
    position: SegmentPosition,
    glassEnabled: Boolean,
    itemModifier: Modifier,
    cachedFaviconState: FaviconLoadState = FaviconLoadState.None,
    animationsEnabled: Boolean = true,
    onTap: () -> Unit,
    onFill: () -> Unit,
    onRemoveHistory: (() -> Unit)?,
) {
    val isTab = row.kind == SuggestionKind.OPEN_TAB
    val description = buildString {
        append(kindLabel(row.kind))
        append(": ")
        append(row.text)
        if (row.detail.isNotBlank()) append(", ").append(row.detail)
        if (isTab) append(", Switch to tab")
        if (onRemoveHistory != null) append(", long press to remove from history")
    }
    EtchedFrostedCard(
        hazeState = null,
        glassEnabled = glassEnabled,
        position = position,
        preBlurredBackdrop = true,
        modifier = itemModifier,
        onClick = null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .etchedCombinedClickable(
                    shape = segmentShape(position),
                    onClickLabel = if (isTab) "Switch to tab" else "Open ${row.text}",
                    onLongClickLabel = if (onRemoveHistory != null) "Remove from history" else null,
                    onLongClick = onRemoveHistory,
                    onClick = onTap,
                )
                .semantics(mergeDescendants = true) { contentDescription = description }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (row.url != null &&
                (row.kind == SuggestionKind.HISTORY ||
                    row.kind == SuggestionKind.BOOKMARK ||
                    row.kind == SuggestionKind.OPEN_TAB ||
                    row.kind == SuggestionKind.RECENT_SEARCH)
            ) {
                FaviconImage(
                    state = cachedFaviconState,
                    size = EtchedUiTokens.ControlIconSize,
                    cornerRadius = EtchedUiTokens.FaviconCornerRadius,
                    chipBackgroundColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    animationsEnabled = animationsEnabled,
                ) {
                    SolarIcon(
                        iconFor(row.kind),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                    )
                }
            } else {
                SolarIcon(
                    iconFor(row.kind),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                SuggestionRowText(
                    text = row.text,
                    typed = typed,
                    isPrimary = row.kind == SuggestionKind.PRIMARY_SEARCH ||
                        row.kind == SuggestionKind.PRIMARY_GOTO,
                )
                if (row.detail.isNotBlank() && !row.detail.equals(row.text, ignoreCase = true)) {
                    Text(
                        row.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isTab) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "Switch to tab",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Spacer(Modifier.width(4.dp))
            }
            if (row.kind != SuggestionKind.PRIMARY_SEARCH && row.kind != SuggestionKind.PRIMARY_GOTO) {
                EtchedRoundButton(
                    icon = SolarIcons.LINEAR_FORWARD,
                    contentDescription = "Fill",
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { contentDescription = "Fill suggestion: ${row.fillText}" },
                    onClick = onFill,
                )
            }
        }
    }
}
