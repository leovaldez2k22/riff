package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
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
)

/**
 * Recovery R4.15 (vision 2.6, G30-G32): the colour page. A 9:7 split with the cover at full page height, a sideways
 * fade into the artwork's readable colour, everything over the cover's bottom, and the song list on that colour. The
 * cover stays put; only the list scrolls. A narrow page stacks like the phone.
 */
@Composable
internal fun CollectionPage(model: CollectionPageModel, dispatch: HostCommandSink,
    onPlay: (SongItem) -> Unit, onPlayCollection: (List<SongItem>, Int) -> Unit,
    onBack: () -> Unit = {}, modifier: Modifier = Modifier, initialSearch: String = "") {
    val motion = LocalMotionPolicy.current
    val cover=model.artwork?:model.tracks.firstOrNull()?:EmptyDesktopTrack.copy(dominantColor=model.color)
    val tone by rememberArtworkTone(cover)
    val host = LocalDesktopHost.current
    val snapshot = host?.state?.collectAsState()?.value
    var search by remember(model.kind, model.title) { mutableStateOf(initialSearch) }
    var sorting by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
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
    val total = model.tracks.sumOf { it.durationMs }
    val details = buildString {
        append(if (model.kind == "album") "Album" else "Playlist")
        append(" \u00b7 "); append(model.count); append(" songs")
        if (total > 0) { append(" \u00b7 "); append(formatDuration(total)) }
    }
    val saved = snapshot?.currentTrack?.id == model.tracks.firstOrNull()?.id && snapshot?.isCurrentTrackSaved == true
    val actions = buildList {
        if (model.ownPlaylist) {
            add(MenuAction("rename", "Rename", RiffIcons.Refresh) { renaming = true })
            add(MenuAction("delete", "Delete playlist", RiffIcons.Close) { deleting = true })
        }
        add(MenuAction("shuffle", "Shuffle", RiffIcons.Shuffle) { onPlayCollection(model.tracks.shuffled(), 0) })
        add(MenuAction("back", "Back", RiffIcons.Back, run = onBack))
    }

    CompositionLocalProvider(LocalPageTint provides tone) {
        BoxWithConstraints(modifier.fillMaxSize().background(tone)) {
            val pageWidth = maxWidth
            val pageHeight = maxHeight
            val stacked = pageWidth / pageHeight.coerceAtLeast(RiffCollection.one) < RiffCollection.stackAspect
            if (stacked) Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(minOf(pageWidth, pageHeight * .45f)).testTag("collection_cover")) {
                    CollectionCover(model, tone, square = false)
                    CollectionOverTitle(model, details, saved, actions, { more = true }, { showDescription = true },
                        onPlayCollection, dispatch, Modifier.align(Alignment.BottomStart))
                }
                Box(Modifier.weight(1f).fillMaxWidth().testTag("collection_list")) {
                    CollectionList(model, filtered, search, { search = it }, sort, { sorting = true },
                        onPlay, dispatch, snapshot, Modifier.fillMaxSize())
                }
            } else Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(pageWidth * RiffCollection.coverShare).fillMaxHeight().testTag("collection_cover")) {
                    CollectionCover(model, tone)
                    CollectionOverTitle(model, details, saved, actions, { more = true }, { showDescription = true },
                        onPlayCollection, dispatch, Modifier.matchParentSize())
                }
                Box(Modifier.weight(1f).fillMaxHeight().testTag("collection_list")) {
                    CollectionList(model, filtered, search, { search = it }, sort, { sorting = true },
                        onPlay, dispatch, snapshot, Modifier.fillMaxSize())
                }
            }
            if (more) RiffMenuPopup(actions, onDismiss = { more = false })
            if (sorting) RiffMenuPopup(TrackSort.entries.map { value ->
                MenuAction(value.name, if(value==TrackSort.DATE_ADDED)"Original order"else value.name.lowercase().replace('_', ' ')) {
                    if (sort == value) descending = !descending else { sort = value; descending = false }
                    sorting = false
                }
            }, onDismiss = { sorting = false })
            if (showDescription) RiffGlassPopup(true, { showDescription = false }, anchor = null, veil = true,
                paneTitle = "Description") {
                RiffGlassMenuTitle(model.title)
                Box(Modifier.fillMaxWidth().padding(horizontal = RiffMenu.edge, vertical = RiffSpace.item)) {
                    RiffText(model.description, style = RiffText.body, color = RiffColors.white, maxLines = 12)
                }
                RiffGlassMenuRow("Close") { showDescription = false }
            }
            if (renaming) NameDialog("Rename playlist", model.title, { renaming = false }) { newName ->
                model.playlistId?.let { dispatch(DesktopCommand.RenamePlaylist(it, newName)) }
                renaming = false
            }
            if (deleting) DeletePlaylistDialog(model.title, { deleting = false }) {
                deleting = false
                model.playlistId?.let { dispatch(DesktopCommand.DeletePlaylist(it)); dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library)) }
            }
        }
    }
    // The rename dialog's callback needs the new name; defined here to keep the model immutable.
}

@Composable
private fun BoxScope.CollectionCover(model: CollectionPageModel, tone: Color, square: Boolean = true) {
    val track = model.artwork?:model.tracks.firstOrNull()
    // The square is height-limited, as Step 8's player square is; stacked, the cover fills the band instead.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = if (square) minOf(maxWidth, maxHeight) else maxOf(maxWidth, maxHeight)
        Box(if (square) Modifier.size(side).align(Alignment.Center) else Modifier.fillMaxSize()) {
            if (track != null) Box(Modifier.matchParentSize().trackArtwork(track, requestPixels = 2048))
            else Box(Modifier.matchParentSize().background(tone))
            // The sideways fade into the artwork's readable colour.
            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(RiffCollection.sideFade)
                .background(Brush.horizontalGradient(0f to Color.Transparent, 1f to tone)))
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                RiffCollection.overGradientStart to Color.Transparent,
                1f to Color.Black.copy(alpha = RiffOpacity.photoScrim))))
        }
    }
}

@Composable
private fun CollectionOverTitle(model: CollectionPageModel, details: String, saved: Boolean,
    actions: List<MenuAction>, onMore: () -> Unit, onDescription: () -> Unit,
    onPlayCollection: (List<SongItem>, Int) -> Unit, dispatch: HostCommandSink, modifier: Modifier) {
    var saving by remember{mutableStateOf(false)}
    val snapshot=LocalDesktopHost.current?.state?.collectAsState()?.value
    val partial=model.tracks.size.toLong()<model.count||model.onLoadMore!=null
    if(saving)NameDialog(if(partial)"Save ${model.tracks.size} loaded songs on this PC"else"Save as a playlist on this PC",model.title,{saving=false}) { name->
        dispatch(DesktopCommand.CreatePlaylistFromTracks(name,model.tracks,snapshot?.accountToken));saving=false
    }
    Column(modifier.fillMaxWidth().padding(RiffCollection.overPad),
        verticalArrangement = Arrangement.spacedBy(RiffCollection.detailGap, Alignment.Bottom)) {
        RiffText(model.title, style = RiffPage.collectionTitle, maxLines = 2, modifier = Modifier.riseIn(0))
        if (model.kind == "album") RiffText(model.subtitle, style = RiffText.body.copy(fontSize = RiffCollection.artistSize),
            color = RiffColors.white, modifier = Modifier.riseIn(0))
        RiffText(details, style = RiffText.body.copy(fontSize = RiffCollection.detailSize), color = RiffColors.muted,
            modifier = Modifier.riseIn(1))
        Row(Modifier.riseIn(2), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffCollection.buttonGap)) {
            CollectionPill("Shuffle", RiffIcons.Shuffle) { onPlayCollection(model.tracks.shuffled(), 0) }
            PlayPill(model, onPlayCollection)
            CollectionPill(if(model.ownPlaylist)"Saved"else if(partial)"Save loaded songs"else"Save",if(model.ownPlaylist)RiffIcons.likeFilled else RiffIcons.like,
                enabled=!model.ownPlaylist&&model.tracks.isNotEmpty()) {saving=true}
            if (model.kind == "playlist") CollectionPill("Download", RiffIcons.Download) {
                model.tracks.forEach { dispatch(DesktopCommand.DownloadTrack(it)) }
            }
            CollectionPill("More", RiffIcons.More, onClick = onMore)
        }
        if (model.description.isNotBlank()) Row(Modifier.riseIn(3), verticalAlignment = Alignment.Top) {
            RiffText(model.description, style = RiffText.body, color = RiffColors.muted, maxLines = 2,
                modifier = Modifier.weight(1f))
            RiffLink("More", onDescription)
        }
    }
}

@Composable
private fun PlayPill(model: CollectionPageModel, onPlayCollection: (List<SongItem>, Int) -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(RiffRadius.pill)).background(RiffColors.white)
        .riffClickable(role = Role.Button, label = "Play", onClick = { onPlayCollection(model.tracks, 0) })
        .padding(horizontal = RiffRadius.pill, vertical = RiffSpace.item).semantics { contentDescription = "Play" }) {
        RiffText("Play", style = RiffText.body, color = LocalPageTint.current)
    }
}

@Composable
private fun CollectionPill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,enabled:Boolean=true,
    onClick: () -> Unit) {
    Box(Modifier.size(RiffLibrary.row).clip(CircleShape).riffGlass(RiffGlassRole.Pill, CircleShape)
        .riffClickable(role = Role.Button, label = label, enabled=enabled, hover = HoverKind.None, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffSearch.playGlyph))
    }
}

@Composable
private fun CollectionList(model: CollectionPageModel, rows: List<IndexedValue<SongItem>>, search: String,
    onSearch: (String) -> Unit, sort: TrackSort, onSort: () -> Unit, onPlay: (SongItem) -> Unit,
    dispatch: HostCommandSink, snapshot: HostSnapshot?, modifier: Modifier) {
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(RiffDesktop.iconTarget).padding(horizontal = RiffCollection.overPad),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Box(Modifier.widthIn(max = RiffCollection.searchWidth).weight(1f).height(RiffDesktop.iconTarget)
                .clip(RoundedCornerShape(RiffRadius.pill)).riffGlass(RiffGlassRole.Field, RoundedCornerShape(RiffRadius.pill))
                .padding(horizontal = RiffDesktop.rowInset), contentAlignment = Alignment.CenterStart) {
                if (search.isEmpty()) RiffText(if (model.kind == "album") "Search this album" else "Search this playlist",
                    style = RiffText.subtitle, color = RiffColors.muted)
                BasicTextField(search, onSearch, singleLine = true, textStyle = RiffText.subtitle.copy(color = RiffColors.white),
                    cursorBrush = SolidColor(RiffColors.pink), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth())
            }
            Box {
                CollectionPill("Sort", RiffIcons.Sort, onClick=onSort)
            }
        }
        val selection = LocalRowSelection.current
        RiffText("${model.tracks.size} songs \u00b7 ${selection?.selected?.size ?: 0} selected",
            style = RiffText.subtitle, color = RiffColors.muted,
            modifier = Modifier.padding(horizontal = RiffCollection.overPad))
        RiffLazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(rows, key = { model.keys.getOrNull(it.index)?:"${it.value.scope}:${it.value.id}:${it.index}" }) { row ->
                CollectionRow(row.value, model, index = row.index, snapshot = snapshot,
                    onPlay = onPlay, dispatch = dispatch)
            }
            model.onLoadMore?.let{load->item{RiffButton("Load more",load,modifier=Modifier.padding(RiffCollection.overPad))}}
        }
    }
}

@Composable
private fun CollectionRow(song: SongItem, model: CollectionPageModel, index: Int, snapshot: HostSnapshot?,
    onPlay: (SongItem) -> Unit, dispatch: HostCommandSink) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val playing = snapshot?.currentTrack?.let { it.id == song.id && it.scope == song.scope } == true
    val liked = snapshot?.accountLikes?.get(song.accountVideoId()) == true ||
        (snapshot?.currentTrack?.id == song.id && snapshot.isCurrentTrackSaved)
    var menu by remember { mutableStateOf(false) }
    val host = LocalDesktopHost.current
    val actions = remember(song, snapshot) {
        host?.let {
            songActions(song, ActionContext(it::dispatch, neverPlay = snapshot?.neverPlayEntries.orEmpty(),
                accountToken = snapshot?.accountToken, accountConnected = snapshot?.let { state -> canLikeOnAccount(song, state) } ?: false,
                accountLiked = snapshot?.accountLikes?.get(song.accountVideoId()),
                saved = snapshot?.let { state -> state.currentTrack.id == song.id && state.isCurrentTrackSaved }))
        }.orEmpty()
    }
    RiffSongContextMenu(song) {
        Row(Modifier.fillMaxWidth().height(RiffCollection.row).then(if(index in 0 until 12)Modifier.riseIn(4+index) else Modifier).hoverable(interaction)
            .background(if (hovered) RiffColors.white.copy(alpha = RiffOpacity.selectionWash) else Color.Transparent)
            .riffSelectableSong(model.keys.getOrNull(index) ?: songSelectionKey(song)) {
                if (song.available) onPlay(song)
            }
            .padding(horizontal = RiffCollection.overPad), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Box(Modifier.size(RiffCollection.mark), contentAlignment = Alignment.Center) {
                if (playing) Box(Modifier.size(RiffDesktop.detailGap).clip(CircleShape).background(RiffColors.pink))
                else if (liked) RiffIcon(RiffIcons.likeFilled, tint = RiffColors.pink,
                    modifier = Modifier.size(RiffSearch.playGlyph), label = "Liked")
            }
            if (model.kind == "album") Box(Modifier.size(RiffCollection.artwork), contentAlignment = Alignment.Center) {
                RiffText("${index + 1}", style = RiffText.body, color = RiffColors.muted)
            } else Box(Modifier.size(RiffCollection.artwork).clip(RoundedCornerShape(RiffRadius.artwork))
                .trackArtwork(song, requestPixels = 96))
            Column(Modifier.weight(1f)) {
                RiffText(song.title, style = RiffText.body)
                RiffText(song.artist, style = RiffText.subtitle, color = RiffColors.muted)
            }
            RiffText(formatDuration(song.durationMs), style = RiffText.subtitle, color = RiffColors.muted,
                modifier = Modifier.width(RiffCollection.lengthWidth),
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
            Box {
                Box(Modifier.size(RiffCollection.more).clip(CircleShape)
                    .riffClickable(role = Role.Button, label = "More for ${song.title}", hover = HoverKind.None) { menu = true }
                    .semantics { contentDescription = "More for ${song.title}" }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.More, tint = RiffColors.muted, modifier = Modifier.size(RiffSearch.playGlyph))
                }
                if (menu && actions.isNotEmpty()) RiffMenuPopup(actions, onDismiss = { menu = false })
            }
        }
    }
}

@Composable
private fun DeletePlaylistDialog(title: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    RiffGlassDialog("Delete \"$title\"?", "The playlist leaves this PC; the songs stay in your library.",
        "Delete", style = DialogStyle.Destructive, onConfirm = onConfirm, onDismiss = onDismiss)
}
