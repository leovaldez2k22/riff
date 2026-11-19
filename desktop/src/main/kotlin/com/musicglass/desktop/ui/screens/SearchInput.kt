package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction

/** Search entry and its suggestion/history panel belong to the Search page, including keyboard navigation. */
@Composable
internal fun SearchInput(searchQuery: String, onSearchQuery: (String) -> Unit, onSubmitSearch: (String) -> Unit,
    modifier: Modifier = Modifier, searchFocus: FocusRequester = remember { FocusRequester() },
    searchSuggestions: SearchSuggestions = SearchSuggestions(), searchTopResult: ProviderHomeCard? = null,
    recentSearches: List<String> = emptyList(), onRemoveRecentSearch: (String) -> Unit = {},
    onOpenSearchResult: (ProviderHomeCard) -> Unit = {}, onPlaySearchResult: (ProviderHomeCard) -> Unit = {},
    placeholder: String = "Search") {
    // R4.12: the drop-down opens while the box has focus; the field keeps focus (the pop-up does not take it).
    var searchFocused by remember { mutableStateOf(false) }
    var searchAnchor by remember { mutableStateOf<Rect?>(null) }
    var searchHighlight by remember { mutableIntStateOf(-1) }
    var searchDismissed by remember { mutableStateOf(false) }
    val searchRows = remember(searchQuery, searchSuggestions, searchTopResult, recentSearches) {
        searchRows(searchQuery, searchSuggestions, searchTopResult, recentSearches)
    }
    val searchOpen = searchFocused && !searchDismissed && searchRows.isNotEmpty()
    LaunchedEffect(searchQuery) { searchHighlight = -1; searchDismissed = false }
    fun activateSearchRow(row: SearchRow) {
        searchDismissed = true
        when (row) {
            is SearchRow.Top -> onOpenSearchResult(row.card)
            is SearchRow.Suggestion -> onSubmitSearch(row.text)
            is SearchRow.History -> onSubmitSearch(row.text)
        }
    }
    fun moveSearchHighlight(delta: Int) {
        if (searchRows.isEmpty()) return
        searchHighlight = if (searchHighlight !in searchRows.indices) (if (delta > 0) 0 else searchRows.lastIndex)
        else (searchHighlight + delta).mod(searchRows.size)
    }
    fun searchKey(event: KeyEvent): Boolean =
        if (event.type != KeyEventType.KeyDown) false else when (event.key) {
            Key.DirectionDown -> { moveSearchHighlight(1); true }
            Key.DirectionUp -> { moveSearchHighlight(-1); true }
            Key.Enter, Key.NumPadEnter -> {
                searchDismissed = true
                val row = searchRows.getOrNull(searchHighlight)
                if (row != null) activateSearchRow(row) else onSubmitSearch(searchQuery)
                true
            }
            Key.Escape -> {
                if (searchOpen) searchDismissed = true else onSearchQuery("")
                true
            }
            else -> false
        }

    Box(modifier) {
        SearchDropDown(expanded = searchOpen, anchor = searchAnchor, rows = searchRows, highlight = searchHighlight,
            query = searchQuery, onDismiss = { searchDismissed = true }, onActivate = ::activateSearchRow,
            onPlay = onPlaySearchResult, onFill = onSearchQuery, onRemoveHistory = onRemoveRecentSearch,
            onKey = ::searchKey)
        SearchField(searchQuery, onSearchQuery, { searchDismissed = true; onSubmitSearch(it) }, searchFocus, placeholder,
            onFocusChanged = { focused -> searchFocused = focused; if (focused) searchDismissed = false },
            onBounds = { searchAnchor = it }, onKey = ::searchKey)
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, onSubmit: (String) -> Unit,
    focus: FocusRequester, placeholder: String, onFocusChanged: (Boolean) -> Unit, onBounds: (Rect) -> Unit,
    onKey: (KeyEvent) -> Boolean, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(RiffSidebar.searchHeight)
        .riffGlass(RiffGlassRole.Field, RoundedCornerShape(RiffRadius.pill))
        .onGloballyPositioned { onBounds(it.boundsInWindow()) }
        .padding(horizontal = RiffDesktop.rowInset), contentAlignment = Alignment.CenterStart) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RiffIcon(RiffIcons.Search, tint = RiffColors.muted, modifier = Modifier.size(RiffSidebar.rowIcon))
            Spacer(Modifier.width(RiffDesktop.compactGap))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) RiffText(placeholder, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                BasicTextField(query, onQuery,
                    textStyle = RiffText.subtitle.copy(color = RiffColors.white), singleLine = true,
                    cursorBrush = SolidColor(RiffColors.pink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit(query) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                        .onFocusChanged { onFocusChanged(it.isFocused) }
                        .onPreviewKeyEvent(onKey)
                        .testTag("search_query_field").semantics { contentDescription = "Search music" })
            }
            if (query.isEmpty()) {
                Box(Modifier.background(Color.White.copy(alpha = RiffOpacity.faint), RoundedCornerShape(RiffDesktop.microInset))
                    .padding(horizontal = RiffDesktop.detailGap, vertical = RiffDesktop.hairline)) {
                    RiffText("Ctrl K", style = RiffText.subtitle, color = RiffColors.muted)
                }
            }
        }
    }
}

