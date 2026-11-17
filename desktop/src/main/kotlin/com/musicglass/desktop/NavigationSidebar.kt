package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

/** Recovery R3.5/R4.6: a playlist row in the sidebar; [account] playlists follow the local ones. */
internal data class SidebarPlaylist(val id: String, val title: String, val account: Boolean,
    /** The second line: "Playlist · N songs", or the owner's name for an account playlist. */
    val detail: String = "", val cover: Color = RiffSidebar.coverPlaceholder,
    /** The queue's source is this playlist. */
    val playing: Boolean = false,
    /** This playlist's page is open. */
    val open: Boolean = false)

/** The sidebar playlist order the owner can pick; the phone's other options need dates or artists the list has not. */
internal enum class SidebarSort(val key: String, val label: String) {
    Manual("original", "Manual ordering"), Title("title", "Title"), TitleDescending("title_z_a", "Title (Z\u2013A)");
    companion object {
        fun of(key: String): SidebarSort = entries.firstOrNull { it.key == key } ?: Manual
    }
}

/**
 * Recovery R4.6 (vision 1.1): the sidebar as a `Chrome` glass panel: a search box, Home, Podcasts, Radio, Library, a
 * divider, every playlist with its header (Sort and New), then the account picture and Settings pinned at the bottom.
 * The selection is one `Control` lens gliding over both the destinations and the playlist rows (M12). Narrow (M11) keeps
 * icons and covers only, with the labels fading with the width.
 */
@Composable
internal fun NavigationSidebar(currentRoute: WorkspaceRoute, isCompactRail: Boolean, onNavigate: (WorkspaceRoute) -> Unit,
    modifier: Modifier = Modifier, account: AccountState = AccountState.SignedOut, accountName: String? = null,
    accountColor: Color = RiffSidebar.coverPlaceholder, playlists: List<SidebarPlaylist> = emptyList(),
    onOpenPlaylist: (String) -> Unit = {}, onPlayPlaylist: (String) -> Unit = {},
    searchQuery: String = "", onSearchQuery: (String) -> Unit = {}, onSubmitSearch: (String) -> Unit = {},
    searchFocus: FocusRequester = remember { FocusRequester() }, onWiden: () -> Unit = {},
    narrowProgress: Float = if (isCompactRail) 1f else 0f,
    sort: SidebarSort = SidebarSort.Manual, onSort: (SidebarSort) -> Unit = {}, onCreatePlaylist: (String) -> Unit = {},
    avatarKey: String? = null,
    searchSuggestions: SearchSuggestions = SearchSuggestions(), searchTopResult: ProviderHomeCard? = null,
    recentSearches: List<String> = emptyList(), onRemoveRecentSearch: (String) -> Unit = {},
    onOpenSearchResult: (ProviderHomeCard) -> Unit = {}, onPlaySearchResult: (ProviderHomeCard) -> Unit = {},
) {
    recompositionProbe("sidebar")
    // The labels fade out over the first 40 % of narrowing and in over the last 40 % of widening (M11).
    val labelAlpha = if (narrowProgress < .5f) motionRamp(1f - narrowProgress, RiffSidebar.LABEL_FADE_IN, 1f)
    else 1f - motionRamp(narrowProgress, 0f, RiffSidebar.LABEL_FADE_OUT)
    val destinations = listOf(WorkspaceRoute.Home, WorkspaceRoute.Podcasts, WorkspaceRoute.Radio, WorkspaceRoute.Library)
    val selectedKey = sidebarSelection(currentRoute, LocalNavArgs.current, playlists)
    val sorted = remember(playlists, sort) { sortSidebarPlaylists(playlists, sort) }
    // Owner fix 2: rows report window bounds (a lazy row's "parent" is its own slot, so every row used to read
    // (0,0) and the lens stayed at the top). The lens translates them into this column's space.
    val bounds = remember { mutableStateMapOf<String, Rect>() }
    var listOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val listState = remember { LazyListState() }
    var menuFor by remember { mutableStateOf<SidebarPlaylist?>(null) }
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var sortAnchor by remember { mutableStateOf<Rect?>(null) }
    var hovered by remember { mutableStateOf<String?>(null) }
    val narrow = narrowProgress > .5f
    val focus = LocalFocusManager.current
    // R4.12: the drop-down opens while the box has focus; the field keeps focus (the pop-up does not take it).
    var searchFocused by remember { mutableStateOf(false) }
    var searchAnchor by remember { mutableStateOf<Rect?>(null) }
    var searchHighlight by remember { mutableIntStateOf(-1) }
    var searchDismissed by remember { mutableStateOf(false) }
    val searchRows = remember(searchQuery, searchSuggestions, searchTopResult, recentSearches) {
        searchRows(searchQuery, searchSuggestions, searchTopResult, recentSearches)
    }
    val searchOpen = !narrow && searchFocused && !searchDismissed && searchRows.isNotEmpty()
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

    Box(modifier.fillMaxSize().padding(start = RiffSidebar.panelInset, top = RiffSidebar.panelInset,
        bottom = RiffSidebar.panelInset)) {
        SearchDropDown(expanded = searchOpen, anchor = searchAnchor, rows = searchRows, highlight = searchHighlight,
            query = searchQuery, onDismiss = { searchDismissed = true }, onActivate = ::activateSearchRow,
            onPlay = onPlaySearchResult, onFill = onSearchQuery, onRemoveHistory = onRemoveRecentSearch,
            onKey = ::searchKey)
        RiffGlassSurface(RiffGlassRole.Chrome, Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(horizontal = if (narrow) RiffDesktop.compactGap else RiffDesktop.rowInset)) {
                // 1. The search box (G2).
                if (!narrow) {
                    SidebarSearch(searchQuery, onSearchQuery, onSubmitSearch, searchFocus,
                        onFocusChanged = { focused -> searchFocused = focused; if (focused) searchDismissed = false },
                        onBounds = { searchAnchor = it },
                        onKey = ::searchKey,
                        Modifier.padding(top = RiffDesktop.rowInset))
                } else {
                    Box(Modifier.fillMaxWidth().padding(top = RiffDesktop.rowInset), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(RiffSidebar.searchHeight).clip(CircleShape)
                            .riffClickable(role = Role.Button, label = "Search", onClick = onWiden)
                            .riffGlass(RiffGlassRole.Field, CircleShape), contentAlignment = Alignment.Center) {
                            RiffIcon(RiffIcons.Search, tint = RiffColors.muted, modifier = Modifier.size(RiffSidebar.rowIcon))
                        }
                    }
                }

                Spacer(Modifier.height(RiffDesktop.rowInset))

                // 2-5: the four destinations, then the divider and every playlist. One lens spans both.
                Box(Modifier.fillMaxWidth().weight(1f).onGloballyPositioned { listOrigin = it.boundsInWindow().topLeft }) {
                    val target = bounds[selectedKey]?.translate(-listOrigin.x, -listOrigin.y)
                    if (target != null) {
                        // While the list scrolls the lens must stay on its row rather than glide after it.
                        RiffSidebarLens(listOf(target), 0, snap = listState.isScrollInProgress)
                    }
                    RiffLazyColumn(Modifier.fillMaxSize(), state = listState,
                        verticalArrangement = Arrangement.spacedBy(RiffDesktop.microInset)) {
                        itemsIndexed(destinations, key = { _, route -> "route:${route.name}" }) { _, route ->
                            SidebarDestination(route, route == currentRoute || (route == WorkspaceRoute.Library && currentRoute in LIBRARY_PAGES),
                                narrow, labelAlpha,
                                Modifier.onGloballyPositioned { bounds["route:${route.name}"] = it.boundsInWindow() },
                                onClick = { onNavigate(route) })
                        }
                        item(key = "divider") {
                            Box(Modifier.fillMaxWidth().padding(horizontal = RiffSidebar.dividerInset,
                                vertical = RiffDesktop.compactGap).height(RiffDesktop.hairline)
                                .background(Color.White.copy(alpha = RiffOpacity.border)))
                        }
                        item(key = "playlists-header") {
                            Row(Modifier.fillMaxWidth().height(RiffSidebar.row), verticalAlignment = Alignment.CenterVertically) {
                                if (!narrow) RiffText("Playlists", style = RiffText.subtitle.copy(fontSize = RiffSidebar.headerText),
                                    color = RiffColors.muted, modifier = Modifier.weight(1f).graphicsLayer { alpha = labelAlpha })
                                else Spacer(Modifier.weight(1f))
                                Box(Modifier.onGloballyPositioned { sortAnchor = it.boundsInWindow() }) {
                                    RiffIconButton(RiffIcons.Sort, "Sort playlists") { sortMenu = true }
                                }
                                RiffIconButton(RiffIcons.Add, "New playlist", onClick = { creating = true })
                            }
                        }
                        itemsIndexed(sorted, key = { _, playlist -> "playlist:${playlist.id}" }) { _, playlist ->
                            SidebarPlaylistRow(playlist, narrow, labelAlpha, hovered == playlist.id,
                                Modifier.onGloballyPositioned { bounds["playlist:${playlist.id}"] = it.boundsInWindow() },
                                onHover = { hovered = if (it) playlist.id else null },
                                onClick = { onOpenPlaylist(playlist.id) },
                                onMenu = { anchor ->
                                    menuFor = playlist
                                    menuAnchor = anchor
                                })
                        }
                    }
                }

                // 8. The account picture and Settings, pinned.
                SidebarFooter(account, accountName, accountColor, narrow, onNavigate, avatarKey)
            }
        }
    }

    // The playlist's menu: Open and Play until the library's own playlist menu arrives in Step 15/20.
    menuFor?.let { playlist ->
        RiffGlassPopup(expanded = true, onDismissRequest = { menuFor = null }, anchor = menuAnchor,
            placement = PopupPlacement.Below, width = RiffMenu.minWidth, paneTitle = playlist.title) {
            RiffGlassMenuRow("Open playlist", RiffIcons.Library, onClick = { menuFor = null; onOpenPlaylist(playlist.id) })
            RiffGlassMenuRow("Play playlist", RiffIcons.Play, onClick = { menuFor = null; onPlayPlaylist(playlist.id) })
        }
    }
    if (creating) NameDialog("New local playlist", "", { creating = false }) { title -> creating = false; onCreatePlaylist(title) }
    if (sortMenu) {
        RiffGlassPopup(expanded = true, onDismissRequest = { sortMenu = false }, anchor = sortAnchor,
            placement = PopupPlacement.Below, width = RiffMenu.minWidth, paneTitle = "Sort playlists") {
            SidebarSort.entries.forEach { option ->
                RiffGlassMenuRow(option.label, if (option == sort) RiffIcons.Check else null,
                    onClick = { sortMenu = false; onSort(option) })
            }
        }
    }
}

/** Library's sub-pages all count as Library; a detail page selects nothing unless its playlist is a sidebar row. */
private val LIBRARY_PAGES = setOf(WorkspaceRoute.Library, WorkspaceRoute.Downloads, WorkspaceRoute.Encore,
    WorkspaceRoute.ImportPlaylist)

internal fun sidebarSelection(route: WorkspaceRoute, args: RouteArgs, playlists: List<SidebarPlaylist>): String = when {
    route == WorkspaceRoute.Home -> "route:Home"
    route == WorkspaceRoute.Podcasts -> "route:Podcasts"
    route == WorkspaceRoute.Radio -> "route:Radio"
    route in LIBRARY_PAGES -> "route:Library"
    else -> playlists.firstOrNull { it.id == args.playlistId }?.let { "playlist:${it.id}" } ?: ""
}

/** The visible order; the brief has no dates or artists in a row, so only these three options are offered. */
internal fun sortSidebarPlaylists(playlists: List<SidebarPlaylist>, sort: SidebarSort): List<SidebarPlaylist> {
    val byTitle = java.text.Collator.getInstance().apply { strength = java.text.Collator.PRIMARY }
    return when (sort) {
        SidebarSort.Manual -> playlists
        SidebarSort.Title -> playlists.sortedWith(compareBy(byTitle) { it.title })
        SidebarSort.TitleDescending -> playlists.sortedWith(compareByDescending(byTitle) { it.title })
    }
}

/** The current route's args, provided by the workspace so the sidebar can see the open playlist. */
internal val LocalNavArgs = androidx.compose.runtime.compositionLocalOf { RouteArgs() }

@Composable
private fun SidebarSearch(query: String, onQuery: (String) -> Unit, onSubmit: (String) -> Unit,
    focus: FocusRequester, onFocusChanged: (Boolean) -> Unit, onBounds: (Rect) -> Unit,
    onKey: (KeyEvent) -> Boolean, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(RiffSidebar.searchHeight).riffGlass(RiffGlassRole.Field, RoundedCornerShape(50))
        .onGloballyPositioned { onBounds(it.boundsInWindow()) }
        .padding(horizontal = RiffDesktop.rowInset), contentAlignment = Alignment.CenterStart) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RiffIcon(RiffIcons.Search, tint = RiffColors.muted, modifier = Modifier.size(RiffSidebar.rowIcon))
            Spacer(Modifier.width(RiffDesktop.compactGap))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) RiffText("Search", style = RiffText.subtitle, color = RiffColors.muted)
                BasicTextField(query, onQuery,
                    textStyle = RiffText.subtitle.copy(color = RiffColors.white), singleLine = true,
                    cursorBrush = SolidColor(RiffColors.pink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit(query) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                        .onFocusChanged { onFocusChanged(it.isFocused) }
                        .onPreviewKeyEvent(onKey))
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

@Composable
private fun SidebarDestination(route: WorkspaceRoute, selected: Boolean, narrow: Boolean, labelAlpha: Float,
    modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(RiffDesktop.compactInset)
    RiffTooltip(route.label) {
        Row(modifier.fillMaxWidth().height(RiffSidebar.row).clip(shape)
            .riffClickable(role = Role.Tab, onClickLabel = route.label, hover = HoverKind.None, onClick = onClick)
            .focusable().semantics { role = Role.Tab; this.selected = selected; contentDescription = route.label }
            .padding(horizontal = if (narrow) androidx.compose.ui.unit.Dp(0f) else RiffDesktop.compactGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (narrow) Arrangement.Center else Arrangement.Start) {
            if (narrow) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                RiffIcon(RiffIcons.route(route), tint = if (selected) RiffColors.white else RiffColors.white.copy(alpha = RiffMotionTokens.iconRestAlpha),
                    modifier = Modifier.size(RiffSidebar.rowIcon))
            } else {
                RiffIcon(RiffIcons.route(route), tint = if (selected) RiffColors.white else RiffColors.white.copy(alpha = RiffMotionTokens.iconRestAlpha),
                    modifier = Modifier.size(RiffSidebar.rowIcon))
                Spacer(Modifier.width(RiffDesktop.rowInset))
                RiffText(route.label, style = RiffText.body.copy(fontSize = RiffSidebar.rowText),
                    color = if (selected) RiffColors.white else RiffColors.white.copy(alpha = RiffMotionTokens.iconRestAlpha),
                    modifier = Modifier.weight(1f).graphicsLayer { alpha = labelAlpha })
            }
        }
    }
}

@Composable
private fun SidebarPlaylistRow(playlist: SidebarPlaylist, narrow: Boolean, labelAlpha: Float, hovered: Boolean,
    modifier: Modifier, onHover: (Boolean) -> Unit, onClick: () -> Unit, onMenu: (Rect) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val isHovered by source.collectIsHoveredAsState()
    LaunchedEffect(isHovered) { onHover(isHovered) }
    var menuBounds by remember { mutableStateOf(Rect.Zero) }
    val shape = RoundedCornerShape(RiffDesktop.compactInset)
    RiffTooltip(playlist.title) {
        Row(modifier.fillMaxWidth().height(RiffSidebar.playlistRow).clip(shape)
            .then(if (hovered) Modifier.background(Color.White.copy(alpha = RiffMotionTokens.hoverWash)) else Modifier)
            .hoverable(source)
            .riffClickable(role = Role.Button, onClickLabel = playlist.title, hover = HoverKind.None, onClick = onClick)
            .focusable().semantics { role = Role.Button; selected = playlist.open; contentDescription = playlist.title }
            .padding(horizontal = if (narrow) androidx.compose.ui.unit.Dp(0f) else RiffDesktop.compactGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (narrow) Arrangement.Center else Arrangement.Start) {
            Box(Modifier.size(RiffSidebar.cover).clip(RoundedCornerShape(RiffSidebar.coverCorner)).background(playlist.cover),
                contentAlignment = Alignment.Center) {
                RiffText(playlist.title.take(1).uppercase(), style = RiffText.rowTitle, color = RiffColors.white)
            }
            if (!narrow) {
                Spacer(Modifier.width(RiffDesktop.rowInset))
                Column(Modifier.weight(1f).graphicsLayer { alpha = labelAlpha }) {
                    RiffText(playlist.title, style = RiffText.body.copy(fontSize = RiffSidebar.playlistTitle),
                        color = if (playlist.playing) RiffColors.pink else RiffColors.white)
                    RiffText(playlist.detail, style = RiffText.subtitle.copy(fontSize = RiffSidebar.playlistDetail),
                        color = RiffColors.muted, maxLines = 1)
                }
                if (playlist.playing) {
                    RiffIcon(RiffIcons.Volume, tint = RiffColors.pink, modifier = Modifier.size(RiffDesktop.rowInset))
                } else if (hovered) {
                    Box(Modifier.onGloballyPositioned { menuBounds = it.boundsInWindow() }) {
                        RiffIconButton(RiffIcons.More, "Playlist options") { onMenu(menuBounds) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SidebarFooter(account: AccountState, accountName: String?, accountColor: Color, narrow: Boolean,
    onNavigate: (WorkspaceRoute) -> Unit, avatarKey: String? = null) {
    Column(Modifier.fillMaxWidth().padding(top = RiffDesktop.compactGap)) {
        val label = accountName ?: if (account == AccountState.SignedOut) "Sign in" else accountSummary(account)
        if (narrow) {
            RiffIconButton(RiffIcons.Account, "Account") { onNavigate(WorkspaceRoute.Account) }
            RiffIconButton(RiffIcons.Settings, "Settings") { onNavigate(WorkspaceRoute.Settings) }
        } else {
            Row(Modifier.fillMaxWidth().height(RiffSidebar.row).clip(RoundedCornerShape(RiffDesktop.compactInset))
                .riffClickable(role = Role.Button, label = "Account", onClick = { onNavigate(WorkspaceRoute.Account) })
                .focusable().semantics { contentDescription = "Account" }
                .padding(horizontal = RiffDesktop.compactGap), verticalAlignment = Alignment.CenterVertically) {
                val repository = LocalArtworkRepository.current
                val picture = produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, avatarKey) {
                    value = avatarKey?.let { key -> repository?.bitmap(key, 64) }
                }.value
                Box(Modifier.size(RiffSidebar.accountPicture).clip(CircleShape).background(accountColor),
                    contentAlignment = Alignment.Center) {
                    if (account == AccountState.SignedOut) RiffIcon(RiffIcons.Account, tint = RiffColors.white)
                    else if (picture != null) androidx.compose.foundation.Image(picture, null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize())
                    else RiffText(label.take(1).uppercase(), style = RiffText.rowTitle, color = RiffColors.white)
                }
                Spacer(Modifier.width(RiffDesktop.rowInset))
                Column(Modifier.weight(1f)) {
                    RiffText("Account", style = RiffText.body.copy(fontSize = RiffSidebar.rowText), color = RiffColors.white)
                    RiffText(label, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                }
            }
            Row(Modifier.fillMaxWidth().height(RiffSidebar.row).clip(RoundedCornerShape(RiffDesktop.compactInset))
                .riffClickable(role = Role.Tab, label = "Settings", onClick = { onNavigate(WorkspaceRoute.Settings) })
                .focusable().semantics { role = Role.Tab; contentDescription = "Settings" }
                .padding(horizontal = RiffDesktop.compactGap), verticalAlignment = Alignment.CenterVertically) {
                RiffIcon(RiffIcons.Settings, tint = RiffColors.white.copy(alpha = RiffMotionTokens.iconRestAlpha),
                    modifier = Modifier.size(RiffSidebar.rowIcon))
                Spacer(Modifier.width(RiffDesktop.rowInset))
                RiffText("Settings", style = RiffText.body.copy(fontSize = RiffSidebar.rowText), color = RiffColors.white)
            }
        }
    }
}
