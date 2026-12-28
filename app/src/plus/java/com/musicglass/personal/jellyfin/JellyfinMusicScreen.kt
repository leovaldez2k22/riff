package com.musicglass.personal.jellyfin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.musicglass.personal.BackHeading
import com.musicglass.personal.CatalogArtwork
import com.musicglass.personal.ChoiceChip
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.PlayerActionMenu
import com.musicglass.personal.watch.watchMenuPosition
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PageBones
import com.musicglass.personal.ROUND_CORNER
import com.musicglass.personal.MusicPlaybackGateway
import com.musicglass.personal.Muted
import com.musicglass.personal.PageColour
import com.musicglass.personal.Pink
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.R
import com.musicglass.personal.RiffLibrary
import com.musicglass.personal.RiffRadius
import com.musicglass.personal.RiffSettings
import com.musicglass.personal.RiffSpace
import com.musicglass.personal.RiffType
import com.musicglass.personal.Route
import com.musicglass.personal.ScreenList
import com.musicglass.personal.ScreenTitle
import com.musicglass.personal.ShellModel
import com.musicglass.personal.SongTaps
import com.musicglass.personal.White
import com.musicglass.personal.hapticClick
import com.musicglass.personal.keep.KeepAction
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.KeepSum
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.keep.kept
import com.musicglass.personal.keep.said
import com.musicglass.personal.plainText
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import com.musicglass.personal.watch.WatchMenuRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A list read part by part. */
@Stable internal class JellyfinParts<T>(private val io: CoroutineDispatcher = Dispatchers.IO, private val load: (from: Int) -> JellyfinPage<T>) {
    /** Null until the first part came. */
    var items by mutableStateOf<List<T>?>(null); private set
    var busy by mutableStateOf(false); private set
    var trouble by mutableStateOf<Int?>(null); private set
    private var asked = 0; private var total = Int.MAX_VALUE
    val whole get() = items != null && asked >= total
    /** Reads the first part anew; what is shown stays until it came, and also when it does not. */
    suspend fun again() { try { val part = withContext(io) { load(0) }; asked = JellyfinMusic.PAGE; total = part.total; items = part.items; trouble = null } catch (e: CancellationException) { throw e } catch (e: JellyfinException) { if (items == null) trouble = e.trouble.said() } }
    suspend fun more() {
        if (busy || whole) return
        busy = true; trouble = null
        try { val part = withContext(io) { load(asked) }; asked += JellyfinMusic.PAGE; total = part.total; items = items.orEmpty() + part.items }
        catch (e: CancellationException) { throw e } catch (e: JellyfinException) { trouble = e.trouble.said() } finally { busy = false }
    }
}

/** Library's way into the server's music; nothing while no server is signed in to. */
@Composable internal fun JellyfinLibraryRow(model: ShellModel) {
    val account = JellyfinAccounts.get(LocalContext.current).active?.takeIf { it.token != null } ?: return
    val shape = RoundedCornerShape(RiffLibrary.shortcutCorner)
    Row(Modifier.fillMaxWidth().padding(top = RiffSpace.item).heightIn(min = RiffLibrary.shortcut).clip(shape).background(RiffLibrary.ground).border(RiffLibrary.line, White.copy(alpha = .1f), shape)
        .clickable(role = Role.Button, onClick = hapticClick { model.push(Route.OwnServer()) }).padding(horizontal = RiffLibrary.shortcutSide, vertical = RiffSpace.item).testTag("library_jellyfin"), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Dns, null, tint = Pink); Column(Modifier.weight(1f).padding(start = RiffSpace.rowGap)) {
            Text(string(R.string.jf_name), color = White, style = RiffLibrary.shortcutName, maxLines = 1)
            Text(account.server.name, color = PageColour.dim, style = RiffLibrary.shortcutLine, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

private fun JellyfinShelf.label() = when (this) { JellyfinShelf.Albums -> R.string.jf_albums; JellyfinShelf.Artists -> R.string.jf_artists; JellyfinShelf.Playlists -> R.string.jf_playlists; JellyfinShelf.Songs -> R.string.jf_songs }

/** The server's music, or one album, artist or playlist of it. */
@Composable internal fun JellyfinMusicScreen(model: ShellModel, bottom: Dp, route: Route.OwnServer, playback: PlaybackGateway, onNotice: (String) -> Unit) {
    val context = LocalContext.current; val account = remember(context) { JellyfinAccounts.get(context) }.active
    if (account?.token == null) { ScreenList(model, bottom) { item { BackHeading(string(R.string.library), model::back) }; item { ScreenTitle(string(R.string.jf_name)) }; item { ContentEmpty(string(R.string.jf_signed_out)) } }; return }
    val music = remember(account) { JellyfinMusic(JellyfinAccounts.api(context), account) }; val shelf = JellyfinShelf.entries.firstOrNull { it.name == route.kind }
    if (shelf == null) JellyfinShelves(model, bottom, account.server.name, music, playback, if (route.kind == FIND) route.title else "", onNotice) else JellyfinOne(model, bottom, shelf, route, music, playback, onNotice)
}

@Composable private fun JellyfinShelves(model: ShellModel, bottom: Dp, server: String, music: JellyfinMusic, playback: PlaybackGateway, first: String, onNotice: (String) -> Unit) {
    var words by rememberSaveable { mutableStateOf(first) }; val found = remember(music, words.trim()) { JellyfinParts { music.find(words.trim()).let { JellyfinPage(listOf(it), 0) } } }
    LaunchedEffect(found) { if (words.isNotBlank() && found.items == null) { delay(FIND_MS); found.more() } }
    var shelf by rememberSaveable { mutableStateOf(JellyfinShelf.Albums) }; val scope = rememberCoroutineScope(); val across = across()
    val cards = remember(music) { JellyfinShelf.entries.filter { it != JellyfinShelf.Songs }.associateWith { kind -> JellyfinParts { music.cards(kind, it) } } }; val songs = remember(music) { JellyfinParts { music.songs(it) } }
    val shown: JellyfinParts<*> = cards[shelf] ?: songs
    LaunchedEffect(shown) { if (shown.items == null) shown.more() }
    var here by rememberSaveable { mutableStateOf(false) }; val kept = kept(); val mine = remember(kept) { kept.values.filter { !it.film && it.state == KeepState.Done }.sortedWith(compareBy({ it.by }, { it.album }, { it.order })).map { it.asTrack() } }
    ScreenList(model, bottom) {
        item { BackHeading(string(R.string.library), model::back) }
        item { ScreenTitle(string(R.string.jf_name), server) }
        item(key = "field") { JellyfinField(words, string(R.string.jf_search), "jf_field") { words = it } }
        if (words.isNotBlank()) {
            val all = found.items?.firstOrNull()
            if (all == null || all.none) end(found, JellyfinShelf.Albums, across, R.string.jf_no_match) { scope.launch { found.more() } } else { covers(all.cards, across, model); songs(all.songs, playback, onNotice) { at -> playback.playCollection(all.songs, at, words) } }
            return@ScreenList
        }
        item(key = "kinds") { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            JellyfinShelf.entries.forEach { kind -> ChoiceChip(string(kind.label()), kind == shelf && !(here && mine.isNotEmpty()), "jf_kind_${kind.name.lowercase()}") { uiHaptic(HapticCue.Selection); shelf = kind; here = false } }
            if (mine.isNotEmpty()) ChoiceChip(string(R.string.keep_done), here, "jf_kind_kept") { uiHaptic(HapticCue.Selection); here = true } } }
        if (here && mine.isNotEmpty()) { songs(mine, playback, onNotice) { at -> playback.playCollection(mine, at, string(R.string.keep_done)) }; return@ScreenList }
        val own = cards[shelf]
        if (own != null) covers(own.items.orEmpty(), across, model) else songs(songs.items.orEmpty(), playback, onNotice) { at -> playback.playCollection(songs.items.orEmpty().take(MOST_AT_ONCE), at, string(R.string.jf_songs)) }
        end(shown, shelf, across) { scope.launch { shown.more() } }
    }
}

@Composable private fun JellyfinOne(model: ShellModel, bottom: Dp, shelf: JellyfinShelf, route: Route.OwnServer, music: JellyfinMusic, playback: PlaybackGateway, onNotice: (String) -> Unit) {
    val scope = rememberCoroutineScope(); val across = across(); val context = LocalContext.current; val kept = kept()
    val tracks = remember(music, route) { JellyfinParts { music.songsIn(route.id, shelf).let { JellyfinPage(it, 0) } } }; val albums = remember(music, route) { JellyfinParts { music.albumsOf(route.id).let { JellyfinPage(it, 0) } } }
    LaunchedEffect(tracks) { if (tracks.items == null) tracks.more() }; if (shelf == JellyfinShelf.Artists) LaunchedEffect(albums) { if (albums.items == null) albums.more() }
    fun play(at: Int, shuffle: Boolean = false) { val list = tracks.items.orEmpty(); if (list.isNotEmpty()) playback.playCollection(list, at, route.title, shuffle) }
    ScreenList(model, bottom) {
        item { BackHeading(string(R.string.jf_name), model::back) }
        item(key = "cover") { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            CatalogArtwork(route.artwork, "jf:${route.id}", Modifier.widthIn(max = JellyfinLook.coverMost).fillMaxWidth(.62f).aspectRatio(1f).clip(if (shelf == JellyfinShelf.Artists) CircleShape else RoundedCornerShape(RiffRadius.card)))
            Text(route.title, color = White, fontSize = RiffSettings.big, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = RiffSpace.block).testTag("jf_title"))
            tracks.items?.let { Text(listOf(it.firstOrNull()?.artist?.takeIf { shelf == JellyfinShelf.Albums }.orEmpty(), quantity(R.plurals.n_songs, it.size)).filter(String::isNotEmpty).joinToString(" · "), color = Muted, fontSize = RiffType.detail, textAlign = TextAlign.Center) }
            Row(Modifier.padding(vertical = RiffSpace.block), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                Pill(Icons.Rounded.PlayArrow, R.string.play, "jf_play", true, !tracks.items.isNullOrEmpty()) { play(0) }; Pill(Icons.Rounded.Shuffle, R.string.shuffle, "jf_shuffle", false, !tracks.items.isNullOrEmpty()) { play(0, true) } }
            tracks.items?.takeIf { it.isNotEmpty() }?.let { all -> val ids = all.map { it.videoId }; val sum = KeepSum.of(ids, kept)
                KeepAction(route.title, ids, sum, { Keeping.add(context, all.mapIndexed { at, song -> song.toKeep(at) }) }) { icon, words, tag, onClick -> Pill(icon, words, tag, false, true, onClick) }
                sum.trouble?.let { Text(string(it.said()), color = Muted, fontSize = RiffType.detail, textAlign = TextAlign.Center, modifier = Modifier.padding(top = RiffSpace.tight)) } }
        } }
        if (shelf == JellyfinShelf.Artists) { covers(albums.items.orEmpty(), across, model); end(albums, JellyfinShelf.Albums, across) { scope.launch { albums.more() } } }
        else { songs(tracks.items.orEmpty(), playback, onNotice) { play(it) }; end(tracks, JellyfinShelf.Songs, across) { scope.launch { tracks.more() } } }
    }
}

@Composable private fun Pill(icon: androidx.compose.ui.graphics.vector.ImageVector, name: Int, tag: String, strong: Boolean, enabled: Boolean, onClick: () -> Unit) = Pill(icon, string(name), tag, strong, enabled, onClick)
@Composable private fun Pill(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, tag: String, strong: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val ink = if (strong) androidx.compose.ui.graphics.Color.Black else White
    Row(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(White.copy(alpha = (if (strong) 1f else .16f) * if (enabled) 1f else .4f)).clickable(enabled = enabled, role = Role.Button, onClick = hapticClick(onClick))
        .padding(horizontal = RiffSpace.block).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) { Icon(icon, null, tint = ink); Text(name, color = ink, fontWeight = FontWeight.SemiBold) }
}
@Composable private fun across() = (LocalConfiguration.current.screenWidthDp / JellyfinLook.COLUMN).coerceIn(2, 6)

private fun LazyListScope.covers(cards: List<JellyfinCard>, across: Int, model: ShellModel) = items(cards.chunked(across), key = { row -> "cards-" + row.first().id }) { row -> JellyfinCovers(row, across, model) }
@Composable internal fun JellyfinCovers(row: List<JellyfinCard>, across: Int, model: ShellModel) {
    Row(Modifier.fillMaxWidth().padding(bottom = RiffSpace.item), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        row.forEach { card -> val round = card.shelf == JellyfinShelf.Artists
            Column(Modifier.weight(1f).clip(RoundedCornerShape(RiffRadius.card)).clickable(role = Role.Button, onClick = hapticClick { model.push(Route.OwnServer(card.shelf.name, card.id, card.title, card.artwork)) }).testTag("jf_card"), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
                CatalogArtwork(card.artwork, "jf:${card.id}", Modifier.fillMaxWidth().aspectRatio(1f).clip(if (round) CircleShape else RoundedCornerShape(RiffRadius.card)))
                Text(card.title, color = White, fontSize = RiffType.body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.tight))
                if (card.subtitle.isNotEmpty()) Text(card.subtitle, color = Muted, fontSize = RiffType.detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } }
        repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

private fun LazyListScope.songs(songs: List<ProviderTrack>, playback: PlaybackGateway, onNotice: (String) -> Unit, onPlay: (Int) -> Unit) = itemsIndexed(songs, key = { at, song -> "$at ${song.videoId}" }) { at, song -> JellyfinSongRow(song, playback, onNotice) { onPlay(at) } }
@Composable internal fun JellyfinSongRow(song: ProviderTrack, playback: PlaybackGateway, onNotice: (String) -> Unit, onPlay: () -> Unit) {
    val now by remember(playback, song.videoId) { derivedStateOf { playback.state.mediaId == song.videoId } }
    Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.listRow).clip(RoundedCornerShape(RiffRadius.artwork)).clickable(role = Role.Button, onClick = hapticClick { SongTaps.tapped(song.videoId); if (now) playback.toggle() else onPlay() }).testTag("jf_song"), verticalAlignment = Alignment.CenterVertically) {
        CatalogArtwork(song.artworkUrl, song.videoId, Modifier.size(JellyfinLook.songCover).clip(RoundedCornerShape(RiffRadius.artwork)).background(White.copy(alpha = .08f)))
        Column(Modifier.weight(1f).padding(start = RiffSpace.rowGap)) {
            Text(song.title, color = if (now) Pink else White, fontSize = RiffType.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = Muted, fontSize = RiffType.detail, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        val context = LocalContext.current; val here = kept(song.videoId); var menu by remember { mutableStateOf(false) }
        if (here?.state == KeepState.Done) Icon(Icons.Rounded.DownloadDone, string(R.string.keep_done), tint = Muted, modifier = Modifier.size(JellyfinLook.mark))
        Box { IconButton(onClick = hapticClick { menu = true }, modifier = Modifier.testTag("jf_menu")) { Icon(Icons.Rounded.MoreVert, string(R.string.jf_options, song.title), tint = Muted) }
            PlayerActionMenu(menu, { menu = false }, null, ::watchMenuPosition, string(R.string.jf_options, song.title)) {
            WatchMenuRow(Icons.AutoMirrored.Rounded.PlaylistPlay, string(R.string.jf_next), "jf_queue") { menu = false; val player = playback as? MusicPlaybackGateway; if (player?.enqueueSong(song) == true) onNotice(string(R.string.jf_queued, song.title)) else onNotice(string(R.string.queue_kept_apart)) }
            if (here == null || here.state == KeepState.Failed) WatchMenuRow(Icons.Rounded.Download, string(R.string.keep_add), "keep_add") { menu = false; Keeping.add(context, listOf(song.toKeep(0))) }
            else WatchMenuRow(Icons.Rounded.Close, string(if (here.state == KeepState.Done) R.string.keep_remove else R.string.keep_stop), "keep_remove") { menu = false; KeepStore.get(context).remove(listOf(song.videoId)) }
        } }
    }
}

/** The places of a kind's covers, or of songs, until the server has answered. */
@Composable internal fun JellyfinSkeleton(kind: JellyfinShelf, across: Int) = PageBones(string(R.string.jf_loading), gap = RiffSpace.item) {
    val name = plainText(RiffType.body); val line = plainText(RiffType.detail)
    if (kind == JellyfinShelf.Songs) Rows(8, RiffSpace.listRow, JellyfinLook.songCover, RiffRadius.artwork, RiffSpace.rowGap, name, line, above = RiffSpace.tight, end = RiffSpace.touch)
    else repeat(3) { Row(Modifier.fillMaxWidth().padding(bottom = RiffSpace.item), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) { repeat(across) { Column(Modifier.weight(1f)) { val round = kind == JellyfinShelf.Artists
        Slab(Modifier.fillMaxWidth().aspectRatio(1f), if (round) ROUND_CORNER else RiffRadius.card); Line(name, .7f, Modifier.padding(top = RiffSpace.tight), middle = round); if (!round) Line(line, .5f) } } } }
}

/** What stands under a list: that it loads, why it did not, that there is nothing, or the next part on its way. */
private fun LazyListScope.end(list: JellyfinParts<*>, kind: JellyfinShelf, across: Int, none: Int = R.string.jf_nothing, more: () -> Unit) {
    val trouble = list.trouble
    when {
        trouble != null -> item(key = "state") { ContentProblem(string(trouble), onRetry = more) }
        list.items == null -> item(key = "state") { JellyfinSkeleton(kind, across) }
        list.items!!.all { it is JellyfinFound && it.none } && list.whole -> item(key = "state") { ContentEmpty(string(none)) }
        !list.whole -> item(key = "more") { LaunchedEffect(list.items!!.size) { more() }; Box(Modifier.fillMaxWidth().heightIn(min = RiffSpace.listRow)) }
    }
}
private const val MOST_AT_ONCE = 2_000
private const val FIND_MS = 250L
