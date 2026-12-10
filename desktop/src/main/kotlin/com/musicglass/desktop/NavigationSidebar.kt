package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Recovery R3.5/R4.6: a playlist row in the sidebar; [account] playlists follow the local ones. */
internal data class SidebarPlaylist(val id: String, val title: String, val account: Boolean,
    /** The second line: "Playlist · N songs", or the owner's name for an account playlist. */
    val detail: String = "", val cover: Color = RiffSidebar.coverPlaceholder,
    /** The queue's source is this playlist. */
    val playing: Boolean = false,
    /** This playlist's page is open. */
    val open: Boolean = false,
    /** The cover: an artwork cache key or an https URL; null shows [cover] with the initial. */
    val artwork: String? = null)

/** The sidebar playlist order the owner can pick; the phone's other options need dates or artists the list has not. */
internal enum class SidebarSort(val key: String, val label: String) {
    Manual("original", "Manual ordering"), Title("title", "Title"), TitleDescending("title_z_a", "Title (Z\u2013A)");
    companion object {
        fun of(key: String): SidebarSort = entries.firstOrNull { it.key == key } ?: Manual
    }
}

/**
 * Recovery R4.6, revised by the owner's Home picture (19 November 2026): a flat sidebar on the window's wash with Home,
 * Podcasts, Radio and Library (search is in the top bar), a "New playlist" pill with Sort, then every playlist as two
 * lines of text.
 * The selection is one `Control` lens gliding over both the destinations and the playlist rows (M12). Narrow (M11) keeps
 * icons and covers only, with the labels fading with the width.
 */
@Composable
internal fun NavigationSidebar(currentRoute: WorkspaceRoute, isCompactRail: Boolean, onNavigate: (WorkspaceRoute) -> Unit,
    modifier: Modifier = Modifier, account: AccountState = AccountState.SignedOut, accountName: String? = null,
    accountColor: Color = RiffSidebar.coverPlaceholder, playlists: List<SidebarPlaylist> = emptyList(),
    onOpenPlaylist: (String) -> Unit = {}, onPlayPlaylist: (String) -> Unit = {},
    narrowProgress: Float = if (isCompactRail) 1f else 0f,
    sort: SidebarSort = SidebarSort.Manual, onSort: (SidebarSort) -> Unit = {}, onCreatePlaylist: (String) -> Unit = {},
    avatarKey: String? = null,
    /** The account row at the foot of the dock opens Settings, as the top bar picture does. */
    onAccount: () -> Unit = {},
    /** Collapses or expands the dock; null where the window is too narrow to choose (it is always the rail there). */
    onToggleCollapse: (() -> Unit)? = null,
    /** The glass bends the live page and the window's background under the dock (owner, 20 November 2026). */
    readsPage: Boolean = false,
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
    val firstEntryFocus = remember { FocusRequester() }
    // Task 13.15 (D37): land focus on the first sidebar entry once at window start so screen readers start on a named control.
    LaunchedEffect(Unit) {
        withFrameNanos {}
        runCatching { firstEntryFocus.requestFocus() }
    }
    var listOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val listState = remember { LazyListState() }
    var menuFor by remember { mutableStateOf<SidebarPlaylist?>(null) }
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var sortAnchor by remember { mutableStateOf<Rect?>(null) }
    var hovered by remember { mutableStateOf<String?>(null) }
    val narrow = narrowProgress > .5f
    // Owner, 20 November 2026 (concept B): a floating card of Kyant liquid glass with a hard rounded edge, replacing the
    // flat sidebar whose wash smeared into the cover beside it.
    // Owner, 21 November 2026 (Home markup, change 2, keeping the glass): the card ends below its last playlist instead of
    // running empty to the bottom; a long list still fills the height and scrolls.
    val dockShape = RoundedCornerShape(RiffSidebar.dockCorner)
    Box(modifier.fillMaxSize()) {
    Box(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top).riffGlass(RiffGlassRole.Dock, dockShape, readPage = readsPage)
        .border(RiffDesktop.hairline, RiffGlassRoles.of(RiffGlassRole.Dock).rim, dockShape)
        .padding(RiffSidebar.panelInset).testTag("sidebar_dock")) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = if (narrow) RiffDesktop.compactGap else RiffDesktop.rowInset)) {
                // The collapse button: top right when wide, centred over the icons on the rail.
                Row(Modifier.fillMaxWidth().height(RiffSidebar.toggleRow), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (narrow) Arrangement.Center else Arrangement.End) {
                    if (onToggleCollapse != null) RiffIconButton(if (narrow) RiffIcons.ChevronRight else RiffIcons.ChevronLeft,
                        if (narrow) "Expand sidebar" else "Collapse sidebar", onClick = onToggleCollapse)
                }

                // The five destinations, then the divider and every playlist. One lens spans both.
                Box(Modifier.fillMaxWidth().weight(1f, fill = false).clipToBounds().onGloballyPositioned { listOrigin = it.boundsInWindow().topLeft }) {
                    // Owner, 27 November 2026: the lens stayed behind once its row scrolled out of the list, because a
                    // row that leaves the list stops reporting its bounds. Its height and place come from the list's own
                    // layout instead (no lens when the row is not laid out), and the box clips it at the list's edge.
                    val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == selectedKey }
                    val target = item?.let { row -> bounds[selectedKey]?.let { seen -> sidebarLensTarget(seen.left - listOrigin.x,
                        seen.right - listOrigin.x, row.offset, row.size) } }
                    if (target != null) {
                        // Snap during list scroll OR sidebar width transition so the selection pill never trails behind.
                        val resizing = narrowProgress > 0.001f && narrowProgress < 0.999f
                        RiffSidebarLens(listOf(target), 0, snap = listState.isScrollInProgress || resizing)
                    }
                    RiffLazyColumn(Modifier.fillMaxWidth(), state = listState, wrapHeight = true,
                        verticalArrangement = Arrangement.spacedBy(RiffDesktop.microInset)) {
                        itemsIndexed(destinations, key = { _, route -> "route:${route.name}" }) { index, route ->
                            SidebarDestination(route, route == currentRoute || (route == WorkspaceRoute.Library && currentRoute in LIBRARY_PAGES),
                                narrow, labelAlpha,
                                Modifier.then(if (index == 0) Modifier.focusRequester(firstEntryFocus) else Modifier)
                                    .onGloballyPositioned { bounds["route:${route.name}"] = it.boundsInWindow() },
                                onClick = { onNavigate(route) })
                        }
                        // The "New playlist" pill, with Sort beside it (narrow: one tools button).
                        item(key = "playlists-header") {
                            Row(Modifier.fillMaxWidth().padding(top = RiffDesktop.rowInset, bottom = RiffDesktop.compactGap),
                                verticalAlignment = Alignment.CenterVertically) {
                                if (!narrow) Row(Modifier.weight(1f).height(RiffSidebar.newPlaylistHeight)
                                    .clip(RoundedCornerShape(RiffRadius.pill))
                                    .background(Color.White.copy(alpha = RiffMotionTokens.hoverWash * 2f))
                                    .riffClickable(focusShape=RoundedCornerShape(RiffRadius.pill),role = Role.Button, label = "New playlist", onClick = { creating = true })
                                    .graphicsLayer { alpha = labelAlpha },
                                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                    RiffIcon(RiffIcons.Add, tint = RiffColors.white, modifier = Modifier.size(RiffSidebar.rowIcon))
                                    Spacer(Modifier.width(RiffDesktop.compactGap))
                                    RiffText("New playlist", style = RiffText.body.copy(fontSize = RiffSidebar.playlistTitle), color = RiffColors.white)
                                }
                                // Audit S5: on the rail the tools button is centred under the destination icons.
                                Box(if (narrow) Modifier.weight(1f) else Modifier, contentAlignment = Alignment.Center) {
                                    Box(Modifier.onGloballyPositioned { sortAnchor = it.boundsInWindow() }) {
                                        RiffIconButton(if(narrow)RiffIcons.More else RiffIcons.Sort,
                                            if(narrow)"Playlist tools"else "Sort playlists") { sortMenu = true }
                                    }
                                }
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
                // Owner, 20 November (bug 12): no account row at the foot of the dock; the top bar's picture opens it.
            }
        }
    }
    }

    // The playlist's menu: Open and Play until the library's own playlist menu arrives in Step 15/20.
    // Owner, 20 November 2026: the menus stay composed and fold back on close; the last playlist keeps its rows meanwhile.
    var lastMenu by remember { mutableStateOf<SidebarPlaylist?>(null) }
    if (menuFor != null) lastMenu = menuFor
    lastMenu?.let { playlist ->
        RiffGlassPopup(expanded = menuFor != null, onDismissRequest = { menuFor = null }, anchor = menuAnchor,
            placement = PopupPlacement.Below, width = RiffMenu.minWidth, paneTitle = playlist.title) {
            RiffGlassMenuRow("Open playlist", RiffIcons.Library, onClick = { menuFor = null; onOpenPlaylist(playlist.id) })
            RiffGlassMenuRow("Play playlist", RiffIcons.Play, onClick = { menuFor = null; onPlayPlaylist(playlist.id) })
        }
    }
    if (creating) NameDialog("New local playlist", "", { creating = false }) { title -> creating = false; onCreatePlaylist(title) }
    run {
        RiffGlassPopup(expanded = sortMenu, onDismissRequest = { sortMenu = false }, anchor = sortAnchor,
            placement = PopupPlacement.Below, width = RiffMenu.minWidth, paneTitle = "Sort playlists") {
            if(narrow) {
                RiffGlassMenuRow("New playlist",RiffIcons.Add){sortMenu=false;creating=true}
                RiffGlassMenuDivider()
            }
            SidebarSort.entries.forEach { option ->
                RiffGlassMenuRow(option.label, if (option == sort) RiffIcons.Check else null, reserveIcon = true,
                    onClick = { sortMenu = false; onSort(option) })
            }
        }
    }
}

/** The lens over a laid-out sidebar row: its horizontal edges as last measured, its vertical place from the list. */
internal fun sidebarLensTarget(left: Float, right: Float, offset: Int, size: Int): Rect =
    Rect(left, offset.toFloat(), right, (offset + size).toFloat())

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
private fun SidebarDestination(route: WorkspaceRoute, selected: Boolean, narrow: Boolean, labelAlpha: Float,
    modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(RiffDesktop.compactInset)
    // Owner, 21 November 2026: the chosen destination brightens and the last one dims smoothly, not at once.
    val motion = LocalMotionPolicy.current
    val tone by androidx.compose.animation.animateColorAsState(
        if (selected) RiffColors.white else RiffColors.white.copy(alpha = RiffMotionTokens.iconRestAlpha),
        GlassMotion.timed(GlassMotion.selectionMs, motion), label = "${route.label} tone")
    RiffTooltip(route.label) {
        Row(modifier.fillMaxWidth().height(RiffSidebar.row).clip(shape)
            .riffClickable(role = Role.Tab, onClickLabel = route.label, hover = HoverKind.None, onClick = onClick)
            .focusable().semantics { role = Role.Tab; this.selected = selected; contentDescription = route.label }
            .padding(horizontal = if (narrow) androidx.compose.ui.unit.Dp(0f) else RiffDesktop.compactGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (narrow) Arrangement.Center else Arrangement.Start) {
            if (narrow) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                RiffIcon(RiffIcons.route(route), tint = tone,
                    modifier = Modifier.size(RiffSidebar.rowIcon))
            } else {
                RiffIcon(RiffIcons.route(route), tint = tone,
                    modifier = Modifier.size(RiffSidebar.rowIcon))
                Spacer(Modifier.width(RiffDesktop.rowInset))
                RiffText(route.label, style = RiffText.body.copy(fontSize = RiffSidebar.rowText),
                    color = tone,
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
            .hoverable(source)
            .riffClickable(role = Role.Button, onClickLabel = playlist.title, hover = HoverKind.None, onClick = onClick)
            .focusable().semantics { role = Role.Button; selected = playlist.open; contentDescription = playlist.title }
            .padding(horizontal = if (narrow) androidx.compose.ui.unit.Dp(0f) else RiffDesktop.compactGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (narrow) Arrangement.Center else Arrangement.Start) {
            // Owner, 20 November 2026: every row shows its cover (the coloured initial until the artwork arrives).
            SidebarCover(playlist)
            if (!narrow) {
                Spacer(Modifier.width(RiffDesktop.compactGap))
                Column(Modifier.weight(1f).graphicsLayer { alpha = labelAlpha }) {
                    RiffText(playlist.title, style = RiffText.body.copy(fontSize = RiffSidebar.playlistTitle),
                        color = if (playlist.playing) LocalAccent.current else RiffColors.white)
                    RiffText(playlist.detail, style = RiffText.subtitle.copy(fontSize = RiffSidebar.playlistDetail),
                        color = RiffColors.muted, maxLines = 1)
                }
                if (playlist.playing) {
                    RiffIcon(RiffIcons.Volume, tint = LocalAccent.current, modifier = Modifier.size(RiffDesktop.rowInset))
                } else if (hovered) {
                    Box(Modifier.onGloballyPositioned { menuBounds = it.boundsInWindow() }) {
                        RiffIconButton(RiffIcons.More, "Playlist options") { onMenu(menuBounds) }
                    }
                }
            }
        }
    }
}


@Composable private fun SidebarCover(playlist: SidebarPlaylist) {
    // Owner, 10 December 2026: a playlist without a picture shows one of the phone's stand-in covers.
    val picture = rememberArtworkBitmap(playlist.artwork, RiffSidebar.COVER_PIXELS) ?: rememberCoverFallback(playlist.id.takeIf { playlist.artwork == null })
    Box(Modifier.size(RiffSidebar.cover).clip(RoundedCornerShape(RiffSidebar.coverCorner)).background(playlist.cover),
        contentAlignment = Alignment.Center) {
        if (picture != null) androidx.compose.foundation.Image(picture, null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else RiffText(playlist.title.take(1).uppercase(), style = RiffText.rowTitle, color = RiffColors.white)
    }
}

@Composable private fun SidebarAccountRow(account: AccountState, accountName: String?, color: Color, avatarKey: String?,
    narrow: Boolean, labelAlpha: Float, onClick: () -> Unit) {
    val picture = rememberArtworkBitmap(avatarKey, RiffSidebar.COVER_PIXELS)
    val label = accountName ?: if (account == AccountState.SignedOut) "Sign in" else accountSummary(account)
    val shape = RoundedCornerShape(RiffDesktop.compactInset)
    Row(Modifier.fillMaxWidth().height(RiffSidebar.playlistRow).clip(shape)
        .riffClickable(focusShape = shape, role = Role.Button, label = "Account and settings", onClick = onClick)
        .semantics { contentDescription = label }.testTag("sidebar_account")
        .padding(horizontal = if (narrow) androidx.compose.ui.unit.Dp(0f) else RiffDesktop.compactGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (narrow) Arrangement.Center else Arrangement.Start) {
        AccountPicture(account, label, color, picture, Modifier.size(RiffSidebar.accountPicture))
        if (!narrow) {
            Spacer(Modifier.width(RiffDesktop.compactGap))
            RiffText(label, style = RiffText.body.copy(fontSize = RiffSidebar.playlistTitle), color = RiffColors.white,
                maxLines = 1, modifier = Modifier.weight(1f).graphicsLayer { alpha = labelAlpha })
        }
    }
}
