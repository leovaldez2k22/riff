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
import androidx.compose.material.icons.rounded.Dns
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
import com.musicglass.personal.HapticCue
import com.musicglass.personal.ListSkeleton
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
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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
    if (shelf == null) JellyfinShelves(model, bottom, account.server.name, music, playback, onNotice) else JellyfinOne(model, bottom, shelf, route, music, playback, onNotice)
}

@Composable private fun JellyfinShelves(model: ShellModel, bottom: Dp, server: String, music: JellyfinMusic, playback: PlaybackGateway, onNotice: (String) -> Unit) {
    var shelf by rememberSaveable { mutableStateOf(JellyfinShelf.Albums) }; val scope = rememberCoroutineScope(); val across = across()
    val cards = remember(music) { JellyfinShelf.entries.filter { it != JellyfinShelf.Songs }.associateWith { kind -> JellyfinParts { music.cards(kind, it) } } }; val songs = remember(music) { JellyfinParts { music.songs(it) } }
    val shown: JellyfinParts<*> = cards[shelf] ?: songs
    LaunchedEffect(shown) { if (shown.items == null) shown.more() }
    ScreenList(model, bottom) {
        item { BackHeading(string(R.string.library), model::back) }
        item { ScreenTitle(string(R.string.jf_name), server) }
        item(key = "kinds") { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            JellyfinShelf.entries.forEach { kind -> ChoiceChip(string(kind.label()), kind == shelf, "jf_kind_${kind.name.lowercase()}") { uiHaptic(HapticCue.Selection); shelf = kind } } } }
        val own = cards[shelf]
        if (own != null) covers(own.items.orEmpty(), across, model) else songs(songs.items.orEmpty(), playback, onNotice) { at -> playback.playCollection(songs.items.orEmpty().take(MOST_AT_ONCE), at, string(R.string.jf_songs)) }
        end(shown) { scope.launch { shown.more() } }
    }
}

@Composable private fun JellyfinOne(model: ShellModel, bottom: Dp, shelf: JellyfinShelf, route: Route.OwnServer, music: JellyfinMusic, playback: PlaybackGateway, onNotice: (String) -> Unit) {
    val scope = rememberCoroutineScope(); val across = across()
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
        } }
        if (shelf == JellyfinShelf.Artists) { covers(albums.items.orEmpty(), across, model); end(albums) { scope.launch { albums.more() } } }
        else { songs(tracks.items.orEmpty(), playback, onNotice) { play(it) }; end(tracks) { scope.launch { tracks.more() } } }
    }
}

@Composable private fun Pill(icon: androidx.compose.ui.graphics.vector.ImageVector, name: Int, tag: String, strong: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val ink = if (strong) androidx.compose.ui.graphics.Color.Black else White
    Row(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(White.copy(alpha = (if (strong) 1f else .16f) * if (enabled) 1f else .4f)).clickable(enabled = enabled, role = Role.Button, onClick = hapticClick(onClick))
        .padding(horizontal = RiffSpace.block).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) { Icon(icon, null, tint = ink); Text(string(name), color = ink, fontWeight = FontWeight.SemiBold) }
}
@Composable private fun across() = (LocalConfiguration.current.screenWidthDp / JellyfinLook.COLUMN).coerceIn(2, 6)

private fun LazyListScope.covers(cards: List<JellyfinCard>, across: Int, model: ShellModel) = items(cards.chunked(across), key = { row -> "cards-" + row.first().id }) { row ->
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

private fun LazyListScope.songs(songs: List<ProviderTrack>, playback: PlaybackGateway, onNotice: (String) -> Unit, onPlay: (Int) -> Unit) = itemsIndexed(songs, key = { at, song -> "$at ${song.videoId}" }) { at, song ->
    val now by remember(playback, song.videoId) { derivedStateOf { playback.state.mediaId == song.videoId } }
    Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.listRow).clip(RoundedCornerShape(RiffRadius.artwork)).clickable(role = Role.Button, onClick = hapticClick { SongTaps.tapped(song.videoId); if (now) playback.toggle() else onPlay(at) }).testTag("jf_song"), verticalAlignment = Alignment.CenterVertically) {
        CatalogArtwork(song.artworkUrl, song.videoId, Modifier.size(JellyfinLook.songCover).clip(RoundedCornerShape(RiffRadius.artwork)).background(White.copy(alpha = .08f)))
        Column(Modifier.weight(1f).padding(start = RiffSpace.rowGap)) {
            Text(song.title, color = if (now) Pink else White, fontSize = RiffType.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = Muted, fontSize = RiffType.detail, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        (playback as? MusicPlaybackGateway)?.let { player -> IconButton(onClick = hapticClick { if (player.enqueueSong(song)) onNotice(string(R.string.jf_queued, song.title)) else onNotice(string(R.string.queue_kept_apart)) }, modifier = Modifier.testTag("jf_queue")) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, string(R.string.jf_play_next, song.title), tint = Muted) } }
    }
}

/** What stands under a list: that it loads, why it did not, that there is nothing, or the next part on its way. */
private fun LazyListScope.end(list: JellyfinParts<*>, more: () -> Unit) {
    val trouble = list.trouble
    when {
        trouble != null -> item(key = "state") { ContentProblem(string(trouble), onRetry = more) }
        list.items == null -> item(key = "state") { ListSkeleton(string(R.string.jf_loading)) }
        list.items!!.isEmpty() && list.whole -> item(key = "state") { ContentEmpty(string(R.string.jf_nothing)) }
        !list.whole -> item(key = "more") { LaunchedEffect(list.items!!.size) { more() }; Box(Modifier.fillMaxWidth().heightIn(min = RiffSpace.listRow)) }
    }
}
private const val MOST_AT_ONCE = 2_000
