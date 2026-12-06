package com.musicglass.desktop

import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.musicglass.data.TrackSort

/** What both the album and playlist pages need; each stage builds one. */
internal data class CollectionPageModel(
    val kind: String, val title: String, val subtitle: String, val tracks: List<SongItem>,
    val description: String, val color: Color, val count: Long, val ownPlaylist: Boolean,
    val playlistId: String? = null, val keys: List<String> = emptyList(),
    val artwork:SongItem?=null,val onLoadMore:(()->Unit)?=null,
    /** Q18-093: the count the provider header states, for "so far" and "unavailable". */
    val headerSongCount:Int?=null,
    /** Change 6: the artist's other albums, shown under a short list. */
    val moreTitle:String="",val more:List<LibraryTile> = emptyList(),val onOpenMore:(LibraryTile)->Unit={},
    val remoteBrowseId:String?=null,val remoteEditable:Boolean=false,
    /** Android CollectionTruncation's label: the list stops short of the whole collection, and says why. */
    val notice:String?=null,
    /** Each track's YouTube Music playlist entry (setVideoId), by index; what "Remove from playlist" sends. */
    val remoteEntries:List<String?> = emptyList(),
)

/**
 * Recovery R4.15 (vision 2.6, G30-G32): the colour page. A 9:7 split with the cover at full page height, a sideways
 * fade into the artwork's readable colour, everything over the cover's bottom, and the song list on that colour. The
 * cover stays put; only the list scrolls. A narrow page stacks like the phone.
 */
private data class CollectionHeaderSlice(
    val saved: Boolean,
    val accountToken: AccountToken?,
    val albumSavedOnAccount: Boolean,
)

@Composable
internal fun CollectionPage(model: CollectionPageModel, dispatch: HostCommandSink,
    onPlay: (SongItem) -> Unit, onPlayCollection: (List<SongItem>, Int) -> Unit,
    onBack: () -> Unit = {}, modifier: Modifier = Modifier, initialSearch: String = "",
    /** T6.4: public YouTube play counts, filled asynchronously; empty by default so every old caller is unchanged. */
    playCounts: Map<String, String> = emptyMap(),
    playCountEnricher: PlayCountEnricher? = null) {
    val motion = LocalMotionPolicy.current
    val counts: Map<String, String> = playCountEnricher?.counts ?: playCounts
    val showPlays = playCountEnricher != null || playCounts.isNotEmpty()
    // The enricher's own scope owns the requests, so a page change or recomposition never aborts one mid-flight.
    LaunchedEffect(model.tracks, playCountEnricher) {
        playCountEnricher?.enqueue(model.tracks.map { it.playCountCard() }, dataSaver = false)
    }
    val cover=model.artwork?:model.tracks.firstOrNull()?:EmptyDesktopTrack.copy(dominantColor=model.color)
    val tone by rememberArtworkTone(cover)
    val firstTrackId = model.tracks.firstOrNull()?.id
    val remoteId = model.remoteBrowseId
    val headerSlice = collectHostSlice(firstTrackId to remoteId, CollectionHeaderSlice(false, null, false)) { snapshot ->
        CollectionHeaderSlice(
            saved = firstTrackId != null && snapshot.currentTrack.id == firstTrackId && snapshot.isCurrentTrackSaved,
            accountToken = snapshot.accountToken?.takeIf { snapshot.accountState is AccountState.SignedIn },
            albumSavedOnAccount = remoteId != null && (snapshot.savedAccountAlbums[remoteId]
                ?: (snapshot.accountLibrary.pages[AccountLibraryKind.Albums] as? com.musicglass.data.PageState.Ready)
                    ?.items.orEmpty().any { it.browseId == remoteId }),
        )
    }
    var search by remember(model.kind, model.title) { mutableStateOf(initialSearch) }
    var sorting by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    // Audit S8 (owner, 20 November): each menu opens at the button that asked for it.
    var moreButton by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var sortButton by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var showDescription by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(TrackSort.DATE_ADDED) }
    var descending by remember { mutableStateOf(false) }
    val filtered = remember(model.tracks, search, sort, descending) {
        val query = search.trim()
        val matching = if (query.isBlank()) model.tracks.withIndex().toList() else model.tracks.withIndex().filter {
            it.value.title.contains(query, true) || it.value.artist.contains(query, true)
        }
        val ordered = when (sort) {
            TrackSort.TITLE -> matching.sortedBy { it.value.title.lowercase() }
            TrackSort.ARTIST -> matching.sortedBy { it.value.artist.lowercase() }
            TrackSort.ALBUM -> matching.sortedBy { it.value.album.lowercase() }
            TrackSort.DURATION -> matching.sortedBy { it.value.durationMs }
            TrackSort.DATE_ADDED -> matching
        }
        if (descending) ordered.reversed() else ordered
    }
    // Q18-093/Q18-095: "Album · 100 songs · 5 h 42 min", "so far" while pages load, unlisted songs once all are in.
    // It used formatDuration, a song's m:ss, so a 5 h 42 min playlist read "342:00".
    val details = (if (model.kind == "album") "Album" else "Playlist") + " \u00b7 " +
        (collectionSummary(model.headerSongCount, model.tracks.map { it.durationMs }, model.onLoadMore == null, model.count) ?: counted(model.count, "song"))
    val saved = headerSlice.saved
    val accountToken = headerSlice.accountToken
    val albumSavedOnAccount = headerSlice.albumSavedOnAccount
    val canEditRemotePlaylist = model.kind == "playlist" && model.remoteEditable && remoteId != null && accountToken != null
    val actions = buildList {
        if (model.ownPlaylist || canEditRemotePlaylist) {
            add(MenuAction("rename", "Rename", RiffIcons.Refresh) { renaming = true })
            add(MenuAction("delete", "Delete playlist", RiffIcons.Close) { deleting = true })
        }
        if (model.kind == "album" && remoteId != null && accountToken != null) {
            add(MenuAction("save-album", if (albumSavedOnAccount) "Remove album from library" else "Save album to library", RiffIcons.Library) {
                dispatch(DesktopCommand.AccountWrite(AccountWriteAction.SetAlbumSaved(remoteId, !albumSavedOnAccount, accountToken)))
            })
        }
        add(MenuAction("shuffle", "Shuffle", RiffIcons.Shuffle) { onPlayCollection(model.tracks.shuffled(), 0) })
        add(MenuAction("back", "Back", RiffIcons.Back, run = onBack))
    }

    ShareToneWithTopBar(tone)
    // The page's colour and its cover, recorded for the glass buttons and search field over them.
    val surfaces = rememberSurfaceBackdrops(2)
    CompositionLocalProvider(LocalPageTint provides tone, LocalSurfaceBackdrops provides surfaces) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            // Owner, 20 November 2026: the colour and the cover run under the floating glass dock with no fade; the
            // words, buttons and list keep [lead] clear of it.
            Box(Modifier.matchParentSize().background(tone).kyantBackdropSource(surfaces.parts[0]))
            val lead = LocalSidebarClearance.current
            val pageWidth = (maxWidth - lead).coerceAtLeast(RiffCollection.one)
            val pageHeight = maxHeight
            val stacked = pageWidth / pageHeight.coerceAtLeast(RiffCollection.one) < RiffCollection.stackAspect
            if (stacked) Column(Modifier.fillMaxSize()) {
                // Overnight audit (21 November 2026): the cover's share is a minimum; when the title block is taller (a
                // short window, a large scale) the cover grows with it, so the block neither slides under the title bar
                // nor loses its last line (the description's descenders were cut at 800 x 600).
                Box(Modifier.fillMaxWidth().heightIn(min = minOf(pageWidth, pageHeight * RiffCollection.stackedCover)).testTag("collection_cover")) {
                    Box(Modifier.matchParentSize().kyantBackdropSource(surfaces.parts[1])) { CollectionCover(model, tone, square = false) }
                    CollectionOverTitle(model, details, saved, actions, { more = true }, { showDescription = true },
                        onPlayCollection, dispatch, Modifier.align(Alignment.BottomStart).padding(top = LocalPageTopInset.current),
                        overBar = false, onMoreBounds = { moreButton = it }, lead = lead)
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(start = lead).testTag("collection_list")) {
                    CollectionList(model, filtered, search, { search = it }, sort, { sorting = true },
                        onPlayCollection, dispatch, Modifier.fillMaxSize(), top = RiffSpace.item, onSortBounds = { sortButton = it },
                        counts = counts, showPlays = showPlays)
                }
            } else Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(lead + pageWidth * RiffCollection.coverShare).fillMaxHeight().testTag("collection_cover")) {
                    Box(Modifier.matchParentSize().kyantBackdropSource(surfaces.parts[1])) { CollectionCover(model, tone) }
                    CollectionOverTitle(model, details, saved, actions, { more = true }, { showDescription = true },
                        onPlayCollection, dispatch, Modifier.matchParentSize(), onMoreBounds = { moreButton = it }, lead = lead)
                }
                Box(Modifier.weight(1f).fillMaxHeight().testTag("collection_list")) {
                    CollectionList(model, filtered, search, { search = it }, sort, { sorting = true },
                        onPlayCollection, dispatch, Modifier.fillMaxSize(), top = LocalPageTopInset.current + RiffCollection.listTop,
                        onSortBounds = { sortButton = it }, counts = counts, showPlays = showPlays)
                }
            }
            RiffMenuPopup(actions, buttonAnchor = moreButton, expanded = more, onDismiss = { more = false })
            if (sorting) RiffMenuPopup(TrackSort.entries.map { value ->
                MenuAction(value.name, if(value==TrackSort.DATE_ADDED)"Original order"else value.name.lowercase().replace('_', ' ')) {
                    if (sort == value) descending = !descending else { sort = value; descending = false }
                    sorting = false
                }
            }, buttonAnchor = sortButton, onDismiss = { sorting = false })
            if (showDescription) RiffGlassPopup(true, { showDescription = false }, anchor = null, veil = true,
                paneTitle = "Description") {
                RiffGlassMenuTitle(model.title)
                Box(Modifier.fillMaxWidth().padding(horizontal = RiffMenu.edge, vertical = RiffSpace.item)) {
                    RiffText(model.description, style = RiffText.body, color = RiffColors.white, maxLines = 12)
                }
                RiffGlassMenuRow("Close") { showDescription = false }
            }
            if (renaming) NameDialog("Rename playlist", model.title, { renaming = false }) { newName ->
                if (canEditRemotePlaylist && remoteId != null && accountToken != null) {
                    dispatch(DesktopCommand.AccountWrite(AccountWriteAction.RenameRemotePlaylist(remoteId, newName, accountToken)))
                } else {
                    model.playlistId?.let { dispatch(DesktopCommand.RenamePlaylist(it, newName)) }
                }
                renaming = false
            }
            if (deleting) DeletePlaylistDialog(model.title, { deleting = false }) {
                deleting = false
                if (canEditRemotePlaylist && remoteId != null && accountToken != null) {
                    dispatch(DesktopCommand.AccountWrite(AccountWriteAction.DeleteRemotePlaylist(remoteId, accountToken)))
                    dispatch(DesktopCommand.NavigateBack)
                } else {
                    model.playlistId?.let { dispatch(DesktopCommand.DeletePlaylist(it)); dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library)) }
                }
            }
        }
    }
    // The rename dialog's callback needs the new name; defined here to keep the model immutable.
}

@Composable
private fun BoxScope.CollectionCover(model: CollectionPageModel, tone: Color, square: Boolean = true) {
    val track = model.artwork?:model.tracks.firstOrNull()
    // Owner review, 19 November: the cover fills its whole side, cropped to fit, with no empty bands above or below.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            if (track != null) Box(Modifier.matchParentSize().trackArtwork(track, requestPixels = 2048))
            else Box(Modifier.matchParentSize().background(tone))
            // The darkening under the title first, then the sideways fade on top of it, so the cover's right edge is
            // exactly the list's colour all the way down (no seam where the two meet).
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                RiffCollection.overGradientStart to Color.Transparent,
                1f to Color.Black.copy(alpha = RiffOpacity.photoScrim))))
            if (square) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(RiffCollection.sideFade)
                .background(Brush.horizontalGradient(0f to Color.Transparent, 1f to tone)))
            // Stacked, the band fades down into the list's colour instead, as on the phone.
            else Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(RiffCollection.sideFade)
                .background(Brush.verticalGradient(0f to Color.Transparent, 1f to tone)))
        }
    }
}

@Composable
private fun CollectionOverTitle(model: CollectionPageModel, details: String, saved: Boolean,
    actions: List<MenuAction>, onMore: () -> Unit, onDescription: () -> Unit,
    onPlayCollection: (List<SongItem>, Int) -> Unit, dispatch: HostCommandSink, modifier: Modifier,
    /** True when the title block reaches the page's bottom, under the player bar; stacked, the list is below it. */
    overBar: Boolean = true, onMoreBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    /** The floating dock's clearance: the words start this far further in, while the cover runs under the dock. */
    lead: androidx.compose.ui.unit.Dp = RiffDesktop.zero) {
    var saving by remember{mutableStateOf(false)}
    val accountToken=collectHostSlice<AccountToken?>(null){it.accountToken}
    val partial=model.tracks.size.toLong()<model.count||model.onLoadMore!=null
    if(saving)NameDialog(if(partial)"Save ${model.tracks.size} loaded songs on this PC"else"Save as a playlist on this PC",model.title,{saving=false}) { name->
        dispatch(DesktopCommand.CreatePlaylistFromTracks(name,model.tracks,accountToken));saving=false
    }
    // Owner review, 19 November: everything sits above the player bar, which overlays the page.
    Column(modifier.fillMaxWidth().padding(start = lead + RiffCollection.overPad, end = RiffCollection.overPad,
            top = RiffCollection.overPad, bottom = if (overBar) RiffPlayerBar.footprint + RiffCollection.overPad else RiffCollection.overPad),
        verticalArrangement = Arrangement.spacedBy(RiffCollection.detailGap, Alignment.Bottom)) {
        RiffText(model.title, style = RiffPage.collectionTitle, maxLines = 2, modifier = Modifier.riseIn(0))
        if (model.kind == "album") RiffText(model.subtitle, style = RiffText.body.copy(fontSize = RiffCollection.artistSize),
            color = RiffColors.white, modifier = Modifier.riseIn(0))
        RiffText(details, style = RiffText.body.copy(fontSize = RiffCollection.detailSize), color = RiffColors.muted,
            modifier = Modifier.riseIn(1))
        // Owner, 21 November 2026 (collection markup, change 3): the description is one quiet line under the details;
        // a click opens all of it, so no separate More link floats beside it.
        if (model.description.isNotBlank()) RiffText(model.description, style = RiffText.body, color = RiffColors.muted,
            maxLines = 1, modifier = Modifier.riseIn(1).widthIn(max = RiffCollection.controlsWidth)
                .riffClickable(label = "Description", onClick = onDescription).testTag("collection_description"))
        // Change 2: one row on both pages - the big white Play first, then round Shuffle, Download, Save and More.
        Row(Modifier.riseIn(2).padding(top = RiffCollection.detailGap).widthIn(max = RiffCollection.controlsWidth),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffCollection.buttonGap)) {
            PlayPill(model, onPlayCollection, Modifier.weight(1f))
            CollectionPill("Shuffle", RiffIcons.Shuffle) { onPlayCollection(model.tracks.shuffled(), 0) }
            if (model.tracks.isNotEmpty()) CollectionPill("Download all songs", RiffIcons.Download) {
                model.tracks.forEach { dispatch(DesktopCommand.DownloadTrack(it)) } }
            // Your own playlist is already saved here, so it has no Save.
            if (!model.ownPlaylist) CollectionPill(if(partial)"Save loaded songs"else"Save", RiffIcons.Add,
                enabled=model.tracks.isNotEmpty()) {saving=true}
            CollectionPill("More", RiffIcons.More, onBounds = onMoreBounds, onClick = onMore)
        }
    }
}

/** The phone's Play: the biggest button, white, its icon and word in the page's colour. */
@Composable
private fun PlayPill(model: CollectionPageModel, onPlayCollection: (List<SongItem>, Int) -> Unit, modifier: Modifier = Modifier) {
    val tint = LocalPageTint.current
    Box(modifier.height(RiffCollection.playHeight).clip(RoundedCornerShape(RiffRadius.pill)).background(RiffColors.white)
        .riffClickable(focusShape=RoundedCornerShape(RiffRadius.pill),role = Role.Button, label = "Play", enabled = model.tracks.isNotEmpty(),
            onClick = { onPlayCollection(model.tracks, 0) })
        .semantics { contentDescription = "Play" }, contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RiffIcon(RiffIcons.Play, tint = tint, modifier = Modifier.size(RiffCollection.playGlyph))
            Spacer(Modifier.width(RiffSpace.item))
            RiffText("Play", style = RiffText.body.copy(fontSize = RiffCollection.playText,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = tint)
        }
    }
}

@Composable
private fun CollectionPill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,enabled:Boolean=true,
    /** Audit F13: the hero buttons are 52 dp; Sort beside the search field is 32, round in both. */
    size: androidx.compose.ui.unit.Dp = RiffCollection.roundButton,
    onBounds: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null, onClick: () -> Unit) {
    Box(Modifier.size(size).then(if (onBounds != null) Modifier.onGloballyPositioned { onBounds(it.boundsInWindow()) } else Modifier)
        .clip(CircleShape).riffGlass(RiffGlassRole.Pill, CircleShape)
        .riffClickable(focusShape=CircleShape,role = Role.Button, label = label, enabled=enabled, hover = HoverKind.None, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffSearch.playGlyph))
    }
}

@Composable
private fun CollectionList(model: CollectionPageModel, rows: List<IndexedValue<SongItem>>, search: String,
    onSearch: (String) -> Unit, sort: TrackSort, onSort: () -> Unit, onPlayCollection: (List<SongItem>, Int) -> Unit,
    dispatch: HostCommandSink, modifier: Modifier, top: androidx.compose.ui.unit.Dp = RiffCollection.listTop,
    onSortBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    counts: Map<String, String> = emptyMap(), showPlays: Boolean = false) {
    var searching by remember { mutableStateOf(search.isNotEmpty()) }
    val selection = LocalRowSelection.current
    val picked = selection?.selected?.size ?: 0
    Column(modifier.fillMaxSize().padding(top = top)) {
        // Owner, 21 November 2026 (collection markup, change 4): a thin column header carries Search and Sort as icons,
        // instead of an always-open search field and a second "12 songs" line.
        Row(Modifier.fillMaxWidth().height(RiffCollection.headerRow).padding(horizontal = RiffCollection.overPad)
            .testTag("collection_header"), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Box(Modifier.size(RiffCollection.mark))
            RiffText("#", style = RiffText.subtitle, color = RiffColors.muted, modifier = Modifier.width(RiffCollection.artwork),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            RiffText("Title", style = RiffText.subtitle, color = RiffColors.muted, modifier = Modifier.weight(1f))
            if (model.kind == "playlist") RiffText("Album", style = RiffText.subtitle, color = RiffColors.muted,
                modifier = Modifier.weight(RiffCollection.albumWeight))
            if (showPlays) RiffText("Plays", style = RiffText.subtitle, color = RiffColors.muted,
                modifier = Modifier.width(RiffDesktop.tableDurationWidth),
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
            RiffText("Time", style = RiffText.subtitle, color = RiffColors.muted, modifier = Modifier.width(RiffCollection.lengthWidth),
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
            Row(Modifier.width(RiffCollection.more * 2 + RiffSpace.item), horizontalArrangement = Arrangement.End) {
                HeaderIcon(if (model.kind == "album") "Search this album" else "Search this playlist", RiffIcons.Search) {
                    searching = !searching; if (!searching) onSearch("") }
                Box(Modifier.onGloballyPositioned { onSortBounds(it.boundsInWindow()) }) { HeaderIcon("Sort", RiffIcons.Sort, onClick = onSort) }
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = RiffCollection.overPad).height(RiffCollection.one)
            .background(RiffColors.white.copy(alpha = RiffSearch.dividerAlpha)))
        if (searching || search.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(start = RiffCollection.overPad,
            end = RiffCollection.overPad, top = RiffSpace.item).height(RiffDesktop.iconTarget),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.widthIn(max = RiffCollection.searchWidth).weight(1f).height(RiffDesktop.iconTarget)
                .clip(RoundedCornerShape(RiffRadius.pill)).riffGlass(RiffGlassRole.Field, RoundedCornerShape(RiffRadius.pill))
                .padding(horizontal = RiffDesktop.rowInset), contentAlignment = Alignment.CenterStart) {
                if (search.isEmpty()) RiffText(if (model.kind == "album") "Search this album" else "Search this playlist",
                    style = RiffText.subtitle, color = RiffColors.muted)
                BasicTextField(search, onSearch, singleLine = true, textStyle = RiffText.subtitle.copy(color = RiffColors.white),
                    cursorBrush = SolidColor(LocalAccent.current), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = if (model.kind == "album") "Search field" else "Search field" })
            }
        }
        // The count returns only when it says something the details do not: a search's matches or a selection.
        if (picked > 0 || search.isNotBlank()) RiffText(if (picked > 0) "$picked of ${counted(model.tracks.size, "song")} selected"
            else "${rows.size} of ${counted(model.tracks.size, "song")}",
            style = RiffText.subtitle, color = RiffColors.muted,
            modifier = Modifier.padding(start = RiffCollection.overPad, end = RiffCollection.overPad, top = RiffSpace.item))
        Spacer(Modifier.height(RiffSpace.tight))
        RiffLazyColumn(Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = RiffPlayerBar.footprint + RiffSpace.item)) {
            // UI-17: [model.keys] carries each track's full-list occurrence, so the filtered, sorted list still has one
            // unique key per row and hover and menu state follow the song.
            itemsIndexed(rows, key = { _, it -> model.keys.getOrNull(it.index)?:"${it.value.scope}:${it.value.id}:${it.index}" },
                contentType = { _, _ -> "collection-row" }) { position, row ->
                // The rows as shown (sorted, searched) play from this one on, as the phone's list does.
                CollectionRow(row.value, model, index = row.index,
                    playCount = if (showPlays) collectionPlayCountLabel(counts, row.value) else null,
                    showPlays = showPlays,
                    onPlay = { playFromRow(rows.map { it.value }, position)?.let { (tracks, start) -> onPlayCollection(tracks, start) } },
                    dispatch = dispatch)
            }
            model.notice?.let{notice->item(key="collection-notice"){RiffText(notice,color=RiffColors.muted,modifier=Modifier.padding(RiffCollection.overPad))}}
            model.onLoadMore?.let{load->item(key="collection-load-more"){RiffButton("Load more",load,modifier=Modifier.padding(RiffCollection.overPad))}}
            // Change 6: under the songs, the artist's other albums, so a short album does not leave the side empty.
            if (model.more.isNotEmpty() && search.isBlank()) item(key = "more-by") {
                Column(Modifier.fillMaxWidth().padding(start = RiffCollection.overPad, end = RiffCollection.overPad,
                    top = RiffSpace.section).testTag("more_by"), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                    RiffText(model.moreTitle, style = RiffText.sectionHeading.copy(fontSize = RiffHome.shelfTitle))
                    Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                        model.more.forEach { tile -> Box(Modifier.width(RiffCollection.moreTile)) { LibraryTileCard(tile) { model.onOpenMore(tile) } } }
                    }
                }
            }
        }
    }
}

/** A small round icon in the list's header. */
@Composable
private fun HeaderIcon(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(Modifier.size(RiffCollection.more).clip(CircleShape)
        .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = RiffColors.muted, modifier = Modifier.size(RiffSearch.playGlyph))
    }
}

@Composable
private fun CollectionRow(song: SongItem, model: CollectionPageModel, index: Int, playCount: String?,
    showPlays: Boolean, onPlay: (SongItem) -> Unit, dispatch: HostCommandSink) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val rowSlice = collectHostSlice(song.id to song.scope, false to false) { snapshot ->
        val playing = snapshot.currentTrack.id == song.id && snapshot.currentTrack.scope == song.scope
        val liked = snapshot.accountLikes[song.accountVideoId()] == true ||
            (snapshot.currentTrack.id == song.id && snapshot.isCurrentTrackSaved)
        playing to liked
    }
    val playing = rowSlice.first
    val liked = rowSlice.second
    var menu by remember { mutableStateOf(false) }
    var menuButton by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val host = LocalDesktopHost.current
    var confirmRemove by remember { mutableStateOf<AccountWriteAction.RemoveFromRemotePlaylist?>(null) }
    val removeExtra = if (model.kind == "playlist" && model.remoteEditable && model.remoteBrowseId != null) {
        removeFromRemotePlaylistAction(song, model, index, host?.snapshot) { confirmRemove = it }
    } else emptyList()
    // Android asks first: "Remove from playlist?" with the song's name.
    confirmRemove?.let { ask -> RiffGlassDialog("Remove from playlist?", song.title, "Remove", style = DialogStyle.Destructive,
        onConfirm = { dispatch(DesktopCommand.AccountWrite(ask)); confirmRemove = null }, onDismiss = { confirmRemove = null }) }
    RiffSongContextMenu(song, extraActions = removeExtra) {
        Row(Modifier.fillMaxWidth().height(RiffCollection.row).then(if(index in 0 until 12)Modifier.riseIn(4+index) else Modifier).hoverable(interaction)
            .riffSelectableSong(model.keys.getOrNull(index) ?: songSelectionKey(song)) {
                if (song.available) onPlay(song)
            }
            .padding(horizontal = RiffCollection.overPad), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Box(Modifier.size(RiffCollection.mark), contentAlignment = Alignment.Center) {
                // Change 5: the song that is playing is marked and its name turns pink.
                if (playing) RiffIcon(RiffIcons.Volume, tint = LocalAccent.current, modifier = Modifier.size(RiffCollection.mark),
                    label = "Playing")
                else if (liked) RiffIcon(RiffIcons.likeFilled, tint = LocalAccent.current,
                    modifier = Modifier.size(RiffSearch.playGlyph), label = "Liked")
            }
            if (model.kind == "album") Box(Modifier.size(RiffCollection.artwork), contentAlignment = Alignment.Center) {
                RiffText("${index + 1}", style = RiffText.body, color = RiffColors.muted)
            } else Box(Modifier.size(RiffCollection.artwork).clip(RoundedCornerShape(RiffRadius.artwork))
                .trackArtwork(song, requestPixels = 96))
            val singleAlbumArtist = remember(model.kind, model.tracks) {
                if (model.kind != "album") null
                else model.tracks.map { it.artist.trim() }.filter { it.isNotEmpty() }.distinct().singleOrNull()
            }
            val showArtist = song.artist.isNotBlank() &&
                !(model.kind == "album" && singleAlbumArtist != null && song.artist.trim().equals(singleAlbumArtist, ignoreCase = true))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                RiffText(song.title, style = RiffText.body, color = if (playing) LocalAccent.current else RiffColors.white)
                if (showArtist) RiffText(song.artist, style = RiffText.subtitle, color = RiffColors.muted)
            }
            // A playlist mixes albums, so it shows which one each song is from.
            if (model.kind == "playlist") RiffText(song.album, style = RiffText.subtitle, color = RiffColors.muted,
                modifier = Modifier.weight(RiffCollection.albumWeight))
            if (showPlays) {
                // T6.4: the row reserves its play-count column from the first frame, so the list never shifts when the
                // asynchronously fetched label arrives.
                RiffText(playCount.orEmpty(), style = RiffText.subtitle, color = RiffColors.muted,
                    modifier = Modifier.width(RiffDesktop.tableDurationWidth).testTag("collection_plays:${song.id}"),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
            RiffText(formatDuration(song.durationMs), style = RiffText.subtitle, color = RiffColors.muted,
                modifier = Modifier.width(RiffCollection.lengthWidth),
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
            Box {
                Box(Modifier.size(RiffCollection.more).onGloballyPositioned { menuButton = it.boundsInWindow() }.clip(CircleShape)
                    .riffClickable(focusShape=CircleShape,role = Role.Button, label = "More for ${song.title}", hover = HoverKind.None) { menu = true }
                    .semantics { contentDescription = "More for ${song.title}" }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.More, tint = RiffColors.muted, modifier = Modifier.size(RiffSearch.playGlyph))
                }
                if (menu) {
                    val snapshot = host?.snapshot
                    val actions = host?.let {
                        songActions(song, ActionContext(it::dispatch, neverPlay = snapshot?.neverPlayEntries.orEmpty(),
                            accountToken = snapshot?.accountToken, accountConnected = snapshot?.let { state -> canLikeOnAccount(song, state) } ?: false,
                            accountLiked = snapshot?.accountLikes?.get(song.accountVideoId()),
                            saved = snapshot?.let { state -> state.currentTrack.id == song.id && state.isCurrentTrackSaved }))
                    }.orEmpty() + removeFromRemotePlaylistAction(song, model, index, snapshot) { confirmRemove = it }
                    if (actions.isNotEmpty()) RiffMenuPopup(actions, buttonAnchor = menuButton, expanded = true, onDismiss = { menu = false })
                }
            }
        }
    }
}

@Composable
private fun DeletePlaylistDialog(title: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    RiffGlassDialog("Delete \"$title\"?", "The playlist leaves this PC; the songs stay in your library.",
        "Delete", style = DialogStyle.Destructive, onConfirm = onConfirm, onDismiss = onDismiss)
}

/** Android ImmersiveCollection's "Remove from playlist": only on an editable YouTube Music playlist, signed in, for a row with its entry id. */
internal fun removeFromRemotePlaylistAction(song: SongItem, model: CollectionPageModel, index: Int, snapshot: HostSnapshot?,
    ask: (AccountWriteAction.RemoveFromRemotePlaylist) -> Unit): List<MenuAction> {
    val playlist = model.remoteBrowseId?.takeIf { model.kind == "playlist" && model.remoteEditable } ?: return emptyList()
    val token = snapshot?.accountToken?.takeIf { snapshot.accountState is AccountState.SignedIn } ?: return emptyList()
    val entry = model.remoteEntries.getOrNull(index) ?: return emptyList()
    val videoId = song.accountVideoId() ?: return emptyList()
    return listOf(MenuAction("remove-remote", "Remove from playlist", RiffIcons.Close) {
        ask(AccountWriteAction.RemoveFromRemotePlaylist(playlist, entry, videoId, token))
    })
}

/**
 * A row plays the whole list from that song, as the phone does (owner, 27 November 2026: a playlist song
 * played alone, with none of the playlist in the queue). Unavailable songs stay out; null for one of them.
 */
internal fun playFromRow(tracks: List<SongItem>, index: Int): Pair<List<SongItem>, Int>? {
    if (tracks.getOrNull(index)?.available != true) return null
    return tracks.filter { it.available } to tracks.take(index).count { it.available }
}

/** T6.4: the anonymous YouTube id a row's play count is filed under; null for a local file. */
internal fun collectionPlayCountKey(song: SongItem): String? =
    song.accountVideoId() ?: song.id.removePrefix("youtube:").takeIf { it.matches(PLAYABLE_ID) }

/** T6.4: the formatted public play count for a row, if the enricher (or a caller's map) has resolved it. */
internal fun collectionPlayCountLabel(counts: Map<String, String>, song: SongItem): String? =
    collectionPlayCountKey(song)?.let { counts[it] }?.takeIf(String::isNotBlank)

/** The card `PlayCountEnricher` reads for a row: only the anonymous YouTube identity and its album. */
private fun SongItem.playCountCard(): ProviderHomeCard = ProviderHomeCard(
    title = title, subtitle = artist, artworkUrl = artworkUrl, videoId = collectionPlayCountKey(this),
    kind = CatalogKind.Song, albumId = albumId, album = album, durationMs = durationMs,
)
