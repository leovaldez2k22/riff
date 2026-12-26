package com.musicglass.personal

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private const val LIST_KEY = "library_list"
/** Library uses the app's default dark glow / shell background, matching Home and Search (no cover-extracted backdrop). */
internal const val LIBRARY_USES_COVER_BACKGROUND = false
private fun libraryPrefs(context: Context) = context.applicationContext.getSharedPreferences("music_collections", Context.MODE_PRIVATE)

/** The Library tab: everything saved, as a field of covers to drag or as a list, with Downloads, On device and Encore above it. */
@Composable internal fun AccountLibraryScreen(model: ShellModel, bottom: Dp, collections: LocalCollections, playback: PlaybackGateway, provider: YouTubeMusicProvider, onNotice: (String) -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val kind = model.libraryFilter.takeIf { it in LIBRARY_KINDS } ?: "All"
    val items = remember(provider.authRevision) { model.library?.takeIf { it.authRevision == provider.authRevision } ?: LibraryItems(provider.authRevision, provider::libraryCatalog).also { model.library = it } }
    val source = items[kind]
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(source, provider.libraryRevision, retry) { if (provider.signedIn) source.refresh() }
    var newPlaylist by remember { mutableStateOf(false) }
    if (newPlaylist) NewPlaylistDialog(provider, onDismiss = { newPlaylist = false }, more = { Edition.PlaylistLinkEntry(model) { newPlaylist = false } }) { name -> newPlaylist = false; onNotice(string(R.string.made_playlist_x, name)) }

    val scanned = provider.libraryPlaylistSnapshot.takeIf { provider.signedIn && provider.libraryScanRevision > 0 }
    val local = when {
        kind == "Favorites" -> collections.onlineFavorites
        kind == "Playlists" -> collections.onlinePlaylist
        kind == "All" && !provider.signedIn -> collections.onlineFavorites + collections.onlinePlaylist
        else -> emptyList()
    }
    val art = { id: Int -> "android.resource://${context.packageName}/$id" }
    val liked = remember(provider.signedIn) { if (provider.signedIn) ProviderHomeCard(string(R.string.liked_songs), string(R.string.auto_playlist), art(R.drawable.liked_music_art), browseId = LIKED_MUSIC, kind = CatalogKind.Playlist) else null }
    val phone = remember { ProviderHomeCard(string(R.string.phone_playlists), "", art(R.drawable.phone_playlists_art), browseId = PHONE_PLAYLISTS, kind = CatalogKind.Playlist) }
    // Until a kind has been loaded, what "All" knows of it stands in.
    val loaded = source.cards ?: items["All"].cards?.filter { it.kind == LIBRARY_KIND_OF[kind] }?.takeIf { it.isNotEmpty() }
    val view = remember(kind, loaded, source.next, scanned, liked, local) {
        if (provider.signedIn && loaded == null && (kind != "Playlists" || scanned == null)) libraryView(kind, emptyList(), false, null, null, null, local)
        else libraryView(kind, loaded.orEmpty(), source.next == null, scanned, liked, phone.takeIf { kind == "Playlists" || !provider.signedIn && kind == "All" }, local)
    }
    val now by remember(playback) { derivedStateOf { Triple(playback.state.mediaId.removePrefix("yt:"), playback.state.playing, playback.state.queueTitle) } }
    var busy by remember { mutableStateOf<String?>(null) }
    fun open(card: ProviderHomeCard) { if (card.browseId == PHONE_PLAYLISTS) model.push(Route.PhonePlaylists) else openCatalogCard(model, card) { scope.launch { playRealTrack(provider, playback, it, onNotice) } } }
    fun start(card: ProviderHomeCard, shuffle: Boolean) {
        if (busy != null) return
        busy = card.key()
        scope.launch {
            try { playCollectionCard(provider, playback, card, shuffle, onNotice) } finally { busy = null }
        }
    }
    LibraryPage(kind, view, source, items.stands, provider.signedIn, bottom, now.first, now.third, now.second, busy, initialList = libraryPrefs(context).getBoolean(LIST_KEY, false),
        shortcuts = { LibraryShortcuts(model, provider) }, onList = { libraryPrefs(context).edit().putBoolean(LIST_KEY, it).apply() },
        onKind = { model.libraryFilter = it }, onOpen = ::open,
        onPlay = { card -> if (card.track() != null) { if (card.videoId == now.first) playback.toggle() else open(card) } else if (now.third == card.title) playback.toggle() else start(card, false) },
        onShuffle = {
            if (kind == "Favorites" && liked != null) start(liked, true)
            else if (busy == null) { busy = SHUFFLE; scope.launch { try { source.fill(); val songs = (source.cards ?: view.cards).mapNotNull { it.track() }; if (songs.isNotEmpty()) playback.playCollection(songs, 0, string(R.string.songs), true) } finally { busy = null } } }
        },
        onNewPlaylist = { newPlaylist = true }, onHistory = { model.push(Route.ListeningHistory) }, onSearch = { model.select("Search") }, onSignIn = { model.push(Route.Account) }) { retry++ }
}
private const val SHUFFLE = "shuffle"
private val LIBRARY_KIND_OF = mapOf("Albums" to CatalogKind.Album, "Artists" to CatalogKind.Artist, "Playlists" to CatalogKind.Playlist, "Podcasts" to CatalogKind.Podcast)

/** The page without its provider. */
@Composable internal fun LibraryPage(kind: String, view: LibraryView, source: LibraryItems.Kind, stands: MutableMap<String, String>, signedIn: Boolean, bottom: Dp, playingId: String, playingFrom: String, playing: Boolean, busy: String?,
    initialList: Boolean, shortcuts: @Composable () -> Unit, onList: (Boolean) -> Unit, onKind: (String) -> Unit, onOpen: (ProviderHomeCard) -> Unit, onPlay: (ProviderHomeCard) -> Unit, onShuffle: () -> Unit, onNewPlaylist: () -> Unit,
    onHistory: () -> Unit, onSearch: () -> Unit, onSignIn: () -> Unit, onRetry: () -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    // A phone on its side has no room for a field; a screen reader reads a list.
    val low = LocalConfiguration.current.screenHeightDp.dp < RiffLibrary.low
    var wantList by rememberSaveable { mutableStateOf(initialList || context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true) }
    val asList = wantList || low
    val density = LocalDensity.current
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var headHeight by remember { mutableStateOf(RiffLibrary.head + status) }
    fun line(card: ProviderHomeCard): String = listOf(if (kind == "All" && card.browseId != PHONE_PLAYLISTS) catalogRowLabel(card.kind, card.subtitle) else ownLine(card), if (card.key() in view.onPhone) string(R.string.saved_on_this_phone) else "")
        .filter(String::isNotBlank).joinToString(" · ").replace(" • ", " · ")
    fun isNow(card: ProviderHomeCard) = if (card.videoId != null) card.videoId == playingId else playingFrom.isNotBlank() && playingFrom == card.title
    fun canPlay(card: ProviderHomeCard) = card.browseId != PHONE_PLAYLISTS

    val head: @Composable () -> Unit = {
        LibraryHead(kind, asList, low, signedIn, busy, shortcuts, onHistory, onView = { uiHaptic(HapticCue.Selection); wantList = !wantList; onList(wantList) }, onKind = { uiHaptic(HapticCue.Selection); onKind(it) }, onShuffle, onNewPlaylist)
    }
    /** What stands in for the items when there are none. */
    val instead: (@Composable () -> Unit)? = when {
        view.cards.isNotEmpty() -> null
        !signedIn -> null
        source.problem != null -> ({ ContentProblem(source.problem, onRetry = onRetry, onSignIn = onSignIn) })
        source.loading || source.cards == null -> null
        else -> ({ LibraryNothing(kind, onSearch) })
    }
    val signIn: (@Composable () -> Unit)? = if (signedIn) null else ({ PillAction(Icons.Rounded.AccountCircle, string(R.string.sign_in_to_youtube_music), "library_sign_in", light = true, onClick = hapticClick(onSignIn)) })
    val opened = rememberOpened()
    val coming = view.cards.isEmpty() && signedIn && source.problem == null && (source.loading || source.cards == null)
    Box(Modifier.fillMaxSize().testTag("library")) {
        val more = { if (!source.loading) scope.launch { source.more() }; Unit }
        if (coming && !asList) FieldSkeleton(string(R.string.loading_your_library), headHeight, bottom, kind == "Artists")
        else if (asList || instead != null) Box(Modifier.arrives(opened())) { LibraryList(kind, view.cards, source, if (low) Dp.Hairline else headHeight, bottom, head.takeIf { low }, coming, instead, signIn, ::line, ::isNow, playing, busy, ::canPlay, onRetry.takeIf { source.problem != null && view.cards.isNotEmpty() }, onOpen = onOpen, onPlay = onPlay, onMore = more) }
        else Box(Modifier.arrives(opened())) { LibraryField(kind, view.cards, source, stands, headHeight, bottom, signIn, ::line, ::isNow, playing, busy, ::canPlay, onRetry.takeIf { source.problem != null }, onFront = {}, onOpen = onOpen, onPlay = onPlay, onMore = more) }
        if (!low) Box(Modifier.onSizeChanged { headHeight = with(density) { it.height.toDp() } }) { head() }
    }
}

@Composable private fun LibraryHead(kind: String, asList: Boolean, low: Boolean, signedIn: Boolean, busy: String?, shortcuts: @Composable () -> Unit, onHistory: () -> Unit, onView: () -> Unit, onKind: (String) -> Unit, onShuffle: () -> Unit, onNewPlaylist: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(bottom = RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Row(Modifier.padding(horizontal = RiffArtist.edge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Text(string(R.string.library), color = White, style = RiffLibrary.title, maxLines = 1, modifier = Modifier.weight(1f).focusRequester(focus).focusable().semantics { heading() })
            if (kind == "Favorites" || kind == "Songs") HeadButton(Icons.Rounded.Shuffle, string(R.string.shuffle), "library_shuffle", busy == null, onShuffle)
            if (kind == "Playlists" && signedIn) HeadButton(Icons.Rounded.Add, string(R.string.new_playlist), "library_new_playlist", true, onNewPlaylist)
            if (!low) HeadButton(if (asList) Icons.Rounded.BubbleChart else Icons.AutoMirrored.Rounded.FormatListBulleted, string(if (asList) R.string.show_as_field else R.string.show_as_list), "library_view", true, onView)
            HeadButton(Icons.Rounded.History, string(R.string.listening_history), "library_history", true, onHistory)
        }
        Box(Modifier.padding(horizontal = RiffArtist.edge)) { shortcuts() }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = RiffArtist.edge), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            LIBRARY_KINDS.forEach { k -> ChoiceChip(libraryKindName(k), k == kind, "library_filter_${k.lowercase()}", RiffLibrary.ground) { if (k != kind) onKind(k) } }
        }
    }
}
@Composable private fun HeadButton(icon: ImageVector, label: String, tag: String, enabled: Boolean, onClick: () -> Unit) =
    Box(Modifier.size(RiffSpace.touch).clip(CircleShape).background(RiffLibrary.ground).clickable(enabled = enabled, role = Role.Button) { uiHaptic(); onClick() }.testTag(tag), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = White.copy(alpha = if (enabled) 1f else .5f), modifier = Modifier.popsWith(icon)) }

internal fun libraryKindName(kind: String): String = string(when (kind) {
    "Albums" -> R.string.albums; "Artists" -> R.string.artists; "Playlists" -> R.string.playlists; "Favorites" -> R.string.liked_songs; "Songs" -> R.string.songs; "Podcasts" -> R.string.podcasts; else -> R.string.all })

/** Among albums only, "Album • ABBA • 1976" is "ABBA • 1976". */
internal fun ownLine(card: ProviderHomeCard): String = card.subtitle.split('•').let { p -> if (p.size > 1 && p[0].trim().equals(card.kind.label, ignoreCase = true)) p.drop(1).joinToString("•").trim() else card.subtitle }

/** A kind with nothing in it: its name and the way to find something. */
@Composable private fun LibraryNothing(kind: String, onSearch: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = RiffArtist.section).testTag("content_empty"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Text(if (kind == "All") string(R.string.library) else libraryKindName(kind), color = White, style = RiffArtist.heads, textAlign = TextAlign.Center)
        Text(string(R.string.nothing_in_this_collection_yet), color = PageColour.dim, style = RiffArtist.body, textAlign = TextAlign.Center)
        PillAction(Icons.Rounded.Search, string(R.string.search), "library_search", light = true, onClick = hapticClick(onSearch))
    }
}

/** A line that something could not be had, and the way to ask again; what is shown stays. */
@Composable internal fun LibraryTrouble(text: String, tag: String, onRetry: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(RiffLibrary.ground).padding(start = RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = White, style = RiffArtist.small, modifier = Modifier.weight(1f))
        TextButton(hapticClick(onRetry), Modifier.heightIn(min = RiffSpace.touch).testTag(tag)) { Text(string(R.string.try_again), color = White) }
    }
}
