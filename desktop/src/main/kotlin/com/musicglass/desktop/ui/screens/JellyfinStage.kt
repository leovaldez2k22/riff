package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

private const val JELLYFIN_TYPING_MS = 350L
private const val JELLYFIN_CODE_LOOK_MS = 3_000L

/** 0.51.0 (owner, 27 December 2026): the music on the user's own Jellyfin server. [card] is an album, artist or playlist of it. */
@Composable
internal fun JellyfinStage(jellyfin: JellyfinHost, card: JellyfinCard?, playing: String, dispatch: HostCommandSink, modifier: Modifier = Modifier) {
    LaunchedEffect(jellyfin) { jellyfin.open() }
    val state by jellyfin.state.collectAsState()
    var servers by remember { mutableStateOf(false) }
    val account = state?.active
    if (card != null && account?.token != null) JellyfinCardPage(jellyfin, account, card, playing, dispatch, modifier)
    else {
        ProvidePageGround(PageGroundSpec.DarkGlow)
        when {
            state == null -> CollectionLoadingRows(modifier)
            account == null -> JellyfinWelcome(modifier, "Music from your own server", "Riff plays the music on your Jellyfin server beside YouTube Music. Films and TV stay in Jellyfin.", "Connect a server") { servers = true }
            account.token == null -> JellyfinWelcome(modifier, "Sign in to ${account.server.name} again", "Windows can no longer open the sign-in Riff kept.", "Sign in again") { servers = true }
            else -> JellyfinHome(jellyfin, account, playing, dispatch, { servers = true }, modifier)
        }
    }
    if (servers) JellyfinServersDialog(jellyfin, state ?: JellyfinState()) { servers = false }
}

@Composable
private fun JellyfinHead(title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = RiffRedesignShell.topRowMarginTop).heightIn(min = RiffRedesignShell.topRowHeight), verticalAlignment = Alignment.CenterVertically) {
        RiffText(title, style = RiffRedesignShell.pageTitleStyle, color = RiffColors.white, tracked = false, isPageTitle = true, maxLines = 1, modifier = Modifier.weight(1f).pageTitleFocus())
        trailing()
    }
}

@Composable
private fun JellyfinWelcome(modifier: Modifier, title: String, line: String, button: String, onClick: () -> Unit) {
    Column(modifier.fillMaxSize().testTag("jellyfin_welcome"), verticalArrangement = Arrangement.spacedBy(RiffSpace.section)) {
        JellyfinHead("Jellyfin")
        RiffEmptyState(RiffIcons.Library, title, line, button, onClick, alignStart = true)
    }
}

/** A list that comes in parts. */
private data class JellyfinList<T>(val items: List<T> = emptyList(), val next: Int? = 0, val loading: Boolean = false, val trouble: String? = null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JellyfinHome(jellyfin: JellyfinHost, account: JellyfinAccount, playing: String, dispatch: HostCommandSink, onServers: () -> Unit, modifier: Modifier) {
    var shelf by remember { mutableStateOf(JellyfinShelf.Albums) }
    var typed by remember { mutableStateOf("") }
    val words = typed.trim()
    val cards = remember(account.key) { mutableStateMapOf<JellyfinShelf, JellyfinList<JellyfinCard>>() }
    var songs by remember(account.key) { mutableStateOf(JellyfinList<SongItem>()) }
    val scope = rememberCoroutineScope()
    suspend fun more(of: JellyfinShelf) {
        if (of == JellyfinShelf.Songs) {
            val had = songs; val from = had.next ?: return; if (had.loading) return
            songs = had.copy(loading = true, trouble = null)
            songs = try { val got = jellyfin.ask { songs(from) }; JellyfinList((had.items + got.items).distinctBy { it.id }, got.next) }
                catch (cancel: CancellationException) { songs = had; throw cancel } catch (e: JellyfinException) { had.copy(trouble = e.trouble.said) }
        } else {
            val had = cards[of] ?: JellyfinList(); val from = had.next ?: return; if (had.loading) return
            cards[of] = had.copy(loading = true, trouble = null)
            cards[of] = try { val got = jellyfin.ask { cards(of, from) }; JellyfinList((had.items + got.items).distinctBy { it.id }, got.next) }
                catch (cancel: CancellationException) { cards[of] = had; throw cancel } catch (e: JellyfinException) { had.copy(trouble = e.trouble.said) }
        }
    }
    LaunchedEffect(account.key, shelf) { if (shelf == JellyfinShelf.Songs) { if (songs.items.isEmpty()) more(shelf) } else if (cards[shelf]?.items.isNullOrEmpty()) more(shelf) }
    val found = rememberJellyfinFound(jellyfin, account.key, words)
    BoxWithConstraints(modifier.fillMaxSize().testTag("jellyfin_home")) {
        val width = maxWidth
        RiffLazyColumn(Modifier.fillMaxSize(), state = rememberRiffLazyListState(), contentPadding = PaddingValues(bottom = LocalPageBottomClearance.current)) {
            item(key = "head") {
                Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                    JellyfinHead("Jellyfin") { RiffButton(account.server.name, onServers, Modifier.testTag("jellyfin_servers"), emphasis = ButtonEmphasis.Secondary, icon = RiffIcons.Settings, tooltip = "Servers and sign-in") }
                    JellyfinField(typed, "Search your Jellyfin", Modifier.widthIn(max = RiffRedesignSearch.fieldMaxWidth).testTag("jellyfin_search")) { typed = it }
                    if (words.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        JellyfinShelf.entries.forEach { one -> RiffChip(one.label, shelf == one, { shelf = one }) }
                    }
                    Spacer(Modifier.height(RiffSpace.item))
                }
            }
            if (words.isNotEmpty()) {
                val got = found.found
                if (got == null) item(key = "finding") { if (found.trouble != null) JellyfinTroubleLine(found.trouble, found.again) else CollectionLoadingRows(rows = 6) }
                else if (got.empty) item(key = "none") { RiffText("Nothing on your server matches that.", style = RiffText.body, color = RiffColors.muted, modifier = Modifier.testTag("jellyfin_none")) }
                else {
                    jellyfinSongs("found", got.songs, playing, dispatch)
                    jellyfinGrid("found", got.cards, width, jellyfin, scope, dispatch)
                }
            } else {
                val part = if (shelf == JellyfinShelf.Songs) songs else cards[shelf] ?: JellyfinList(loading = true)
                if (shelf == JellyfinShelf.Songs) jellyfinSongs("songs", songs.items, playing, dispatch) else jellyfinGrid(shelf.name, cards[shelf]?.items.orEmpty(), width, jellyfin, scope, dispatch)
                item(key = "end:${shelf.name}") {
                    Box(Modifier.fillMaxWidth().padding(vertical = RiffSpace.block)) { when {
                        part.trouble != null -> JellyfinTroubleLine(part.trouble) { scope.launch { more(shelf) } }
                        part.loading -> CollectionLoadingRows(rows = if (part.items.isEmpty()) 6 else 2)
                        part.items.isEmpty() -> RiffText("Nothing here yet.", style = RiffText.body, color = RiffColors.muted)
                        // The next part is asked for as its place comes into view.
                        part.next != null -> LaunchedEffect(shelf, part.next) { scope.launch { more(shelf) } }
                        else -> {}
                    } }
                }
            }
        }
    }
}

@Composable
private fun JellyfinTroubleLine(said: String, again: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), modifier = Modifier.testTag("jellyfin_trouble")) {
    RiffText(said, style = RiffText.body, color = RiffColors.muted, maxLines = 3, modifier = Modifier.weight(1f, fill = false))
    RiffButton("Try again", again, emphasis = ButtonEmphasis.Quiet)
}

private fun androidx.compose.foundation.lazy.LazyListScope.jellyfinSongs(key: String, songs: List<SongItem>, playing: String, dispatch: HostCommandSink) =
    items(songs.size, key = { "$key:${songs[it].id}" }) { at -> SearchResultSongRow(songs[at], playing == songs[at].id, dispatch, onPlay = { dispatch(DesktopCommand.PlayCollection(songs, at)) }) }

private fun androidx.compose.foundation.lazy.LazyListScope.jellyfinGrid(key: String, cards: List<JellyfinCard>, width: Dp, jellyfin: JellyfinHost, scope: kotlinx.coroutines.CoroutineScope, dispatch: HostCommandSink) {
    val tile = RiffRedesignSearch.resultsAlbumTile; val gap = RiffRedesignSearch.resultsGridGap
    val rows = cards.chunked(shelfColumnCount(width, tile, gap).coerceAtLeast(1))
    items(rows.size, key = { "$key:row:${rows[it].first().id}" }) { at -> JellyfinCardRow(rows[at], tile, jellyfin, scope, dispatch) }
}

@Composable
private fun JellyfinCardRow(cards: List<JellyfinCard>, tile: Dp, jellyfin: JellyfinHost, scope: kotlinx.coroutines.CoroutineScope, dispatch: HostCommandSink) {
    val gap = RiffRedesignSearch.resultsGridGap
    Row(Modifier.fillMaxWidth().padding(bottom = gap), horizontalArrangement = Arrangement.spacedBy(gap)) {
        cards.forEach { card ->
            CoverCard(card.title, card.subtitle, tile, { dispatch(DesktopCommand.OpenJellyfin(card)) }, Modifier.testTag("jellyfin_card"), round = card.shelf == JellyfinShelf.Artists,
                onPlay = { scope.launch { try { jellyfin.ask { songsIn(card.id, card.shelf) }.takeIf { it.isNotEmpty() }?.let { dispatch(DesktopCommand.PlayCollection(it, 0)) } } catch (_: JellyfinException) { dispatch(DesktopCommand.OpenJellyfin(card)) } } }) {
                Box(Modifier.fillMaxSize().trackArtwork(jellyfinCover(card), requestPixels = 512))
            }
        }
    }
}
/** A card's picture as the shared cover drawing takes it. */
private fun jellyfinCover(card: JellyfinCard) = EmptyDesktopTrack.copy(id = "jf-card:${card.id}", title = card.title, artworkUrl = card.artwork)

/** What an album, artist or playlist page holds, once it came. */
private data class JellyfinInside(val songs: List<SongItem>, val albums: List<JellyfinCard>)

@Composable
private fun JellyfinCardPage(jellyfin: JellyfinHost, account: JellyfinAccount, card: JellyfinCard, playing: String, dispatch: HostCommandSink, modifier: Modifier) {
    var again by remember { mutableIntStateOf(0) }
    var trouble by remember(card, again) { mutableStateOf<String?>(null) }
    val inside by produceState<JellyfinInside?>(null, account.key, card, again) {
        value = try { jellyfin.ask { JellyfinInside(songsIn(card.id, card.shelf), if (card.shelf == JellyfinShelf.Artists) albumsOf(card.id) else emptyList()) } }
            catch (cancel: CancellationException) { throw cancel } catch (e: JellyfinException) { trouble = e.trouble.said; null }
    }
    val songs = inside?.songs.orEmpty(); val said = trouble
    if (card.shelf == JellyfinShelf.Artists || said != null) {
        ProvidePageGround(PageGroundSpec.DarkGlow)
        val scope = rememberCoroutineScope()
        BoxWithConstraints(modifier.fillMaxSize().testTag("jellyfin_artist")) {
            val width = maxWidth
            RiffLazyColumn(Modifier.fillMaxSize(), state = rememberRiffLazyListState(), contentPadding = PaddingValues(bottom = LocalPageBottomClearance.current)) {
                item(key = "head") { Column { JellyfinHead(card.title) { if (songs.isNotEmpty()) RiffButton("Play all", { dispatch(DesktopCommand.PlayCollection(songs, 0)) }, emphasis = ButtonEmphasis.Primary, icon = RiffIcons.Play) }; Spacer(Modifier.height(RiffSpace.section)) } }
                if (said != null) item(key = "trouble") { JellyfinTroubleLine(said) { again++ } }
                else if (inside == null) item(key = "loading") { CollectionLoadingRows(rows = 6) }
                else {
                    jellyfinGrid("albums", inside?.albums.orEmpty(), width, jellyfin, scope, dispatch)
                    jellyfinSongs("songs", songs, playing, dispatch)
                }
            }
        }
        return
    }
    val keys = remember(songs) { songs.map(::songSelectionKey) }
    val cover = remember(card) { jellyfinCover(card) }
    RiffTrackSelectionScope(keys, keys.zip(songs).toMap(), listKey = card.id, dispatch = dispatch) {
        CollectionPage(CollectionPageModel(kind = if (card.shelf == JellyfinShelf.Playlists) "playlist" else "album", title = card.title, subtitle = card.subtitle, tracks = songs, description = "",
            color = RiffColors.raised, count = songs.size.toLong(), ownPlaylist = false, keys = keys, artwork = cover.takeIf { card.artwork != null } ?: songs.firstOrNull(), loading = inside == null), dispatch,
            onPlay = { dispatch(DesktopCommand.PlayTrack(it)) }, onPlayCollection = { tracks, index -> dispatch(DesktopCommand.PlayCollection(tracks, index)) },
            onBack = { dispatch(DesktopCommand.NavigateBack) }, modifier = modifier)
    }
}

/** What the server in use has for the words typed; null while it is asked. */
internal data class JellyfinFinding(val found: JellyfinFound?, val trouble: String?, val again: () -> Unit)
@Composable
internal fun rememberJellyfinFound(jellyfin: JellyfinHost, server: String, words: String): JellyfinFinding {
    var again by remember { mutableIntStateOf(0) }
    var trouble by remember(server, words, again) { mutableStateOf<String?>(null) }
    val found by produceState<Pair<String, JellyfinFound>?>(null, server, words, again) {
        if (words.isEmpty()) { value = null; return@produceState }
        if (value?.first != words) value = null
        delay(JELLYFIN_TYPING_MS)
        value = try { words to jellyfin.ask { find(words) } } catch (cancel: CancellationException) { throw cancel } catch (e: JellyfinException) { trouble = e.trouble.said; null }
    }
    return JellyfinFinding(found?.takeIf { it.first == words }?.second, trouble) { again++ }
}

/** On the search page, under YouTube Music's results: what the user's own server has. Nothing at all without a server or a match. */
@Composable
internal fun JellyfinSearchResults(query: String, playing: String, dispatch: HostCommandSink) {
    val jellyfin = LocalDesktopHost.current?.jellyfin ?: return
    LaunchedEffect(jellyfin) { jellyfin.open() }
    val account = jellyfin.state.collectAsState().value?.active?.takeIf { it.token != null } ?: return
    val found = rememberJellyfinFound(jellyfin, account.key, query.trim()).found?.takeIf { !it.empty } ?: return
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(top = RiffRedesignShell.shelfGap).testTag("jellyfin_results")) {
        ShelfHeading("From your Jellyfin")
        val songs = found.songs.take(JELLYFIN_SONGS_SHOWN)
        songs.forEachIndexed { at, song -> key(song.id) { SearchResultSongRow(song, playing == song.id, dispatch, onPlay = { dispatch(DesktopCommand.PlayCollection(songs, at)) }) } }
        if (found.cards.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth().padding(top = RiffSpace.block)) {
            val tile = RiffRedesignSearch.resultsAlbumTile
            JellyfinCardRow(found.cards.take(shelfColumnCount(maxWidth, tile, RiffRedesignSearch.resultsGridGap)), tile, jellyfin, scope, dispatch)
        }
    }
}
private const val JELLYFIN_SONGS_SHOWN = 5

/** The servers signed in to, signing in to another, and whether their songs share a queue with YouTube Music's. */
@Composable
internal fun JellyfinServersDialog(jellyfin: JellyfinHost, state: JellyfinState, onDismiss: () -> Unit) {
    var adding by remember { mutableStateOf(state.all.isEmpty()) }
    var again by remember { mutableStateOf(state.active?.takeIf { it.token == null }?.server) }
    var leaving by remember { mutableStateOf<JellyfinAccount?>(null) }
    val scope = rememberCoroutineScope()
    RiffGlassPopup(expanded = true, onDismissRequest = onDismiss, anchor = null, veil = true, width = CommandBoxTokens.width, paneTitle = "Jellyfin") {
        Column(Modifier.fillMaxWidth().padding(RiffDialog.pad).testTag("jellyfin_dialog"), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            val out = leaving
            if (out != null) {
                RiffText("Sign out of ${out.server.name}?", style = RiffText.sectionHeading)
                RiffText("Nothing on the server changes. Its songs in your queue and local playlists stop playing until you sign in again.", style = RiffText.body, color = RiffColors.muted, maxLines = 4)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End)) {
                    RiffButton("Cancel", { leaving = null }, emphasis = ButtonEmphasis.Quiet)
                    RiffButton("Sign out", { leaving = null; if (state.all.size == 1) adding = true; scope.launch { jellyfin.signOut(out) } }, Modifier.testTag("jellyfin_sign_out"), emphasis = ButtonEmphasis.Primary)
                }
            } else if (adding || again != null) JellyfinConnect(jellyfin, again, onCancel = { if (state.all.isEmpty()) onDismiss() else { adding = false; again = null } }) { onDismiss() } else {
                RiffText("Jellyfin", style = RiffText.sectionHeading)
                state.all.forEach { account ->
                    Row(Modifier.fillMaxWidth().testTag("jellyfin_server"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        Column(Modifier.weight(1f)) {
                            RiffText(account.server.name, style = RiffText.rowTitle, maxLines = 1)
                            RiffText(if (account.token == null) "Sign in again" else "Signed in as ${account.user}", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                        }
                        if (account.token == null) RiffButton("Sign in", { again = account.server })
                        else if (account.key == state.active?.key) RiffText("In use", style = RiffText.subtitle, color = RiffColors.muted)
                        else RiffButton("Use this one", { scope.launch(Dispatchers.IO) { jellyfin.servers.use(account.key) } })
                        RiffButton("Sign out", { leaving = account }, emphasis = ButtonEmphasis.Quiet)
                    }
                }
                RiffSwitchRow("One queue with YouTube Music", state.mixed, { on -> scope.launch(Dispatchers.IO) { jellyfin.servers.mix(on) } }, description = "Off, your server's songs and YouTube Music's never stand in the same queue.")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End)) {
                    RiffButton("Add a server", { adding = true }, emphasis = ButtonEmphasis.Quiet)
                    RiffButton("Close", onDismiss, emphasis = ButtonEmphasis.Primary)
                }
            }
        }
    }
}

/** Finds a server, then signs in with a name and password or with a code. The password is used once and never kept. */
@Composable
private fun JellyfinConnect(jellyfin: JellyfinHost, known: JellyfinServer?, onCancel: () -> Unit, onDone: () -> Unit) {
    var server by remember { mutableStateOf(known) }
    var address by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf<JellyfinCode?>(null) }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    /** One question at a time; what went wrong is said under the fields. */
    fun <T> ask(what: JellyfinApi.() -> T, then: suspend (T) -> Unit) {
        if (busy) return; busy = true; said = null
        scope.launch {
            try { then(runInterruptible(Dispatchers.IO) { jellyfin.servers.api().what() }) }
            catch (cancel: CancellationException) { throw cancel } catch (e: JellyfinException) { said = e.trouble.said } finally { busy = false }
        }
    }
    suspend fun keep(at: JellyfinServer, user: JellyfinUser) {
        val kept = runInterruptible(Dispatchers.IO) { jellyfin.servers.add(at, user) }
        if (kept) onDone() else said = "Windows could not store the sign-in safely, so Riff did not keep it."
    }
    val at = server
    if (at == null) {
        val near by produceState<List<JellyfinServer>?>(null) { value = runInterruptible(Dispatchers.IO) { jellyfin.nearby() } }
        RiffText("Connect to your server", style = RiffText.sectionHeading)
        JellyfinField(address, "Address, such as 192.168.1.20 or jellyfin.example.com", Modifier.testTag("jellyfin_address"), enabled = !busy) { address = it }
        near?.let { list ->
            if (list.isNotEmpty()) RiffText("On your network", style = RiffText.subtitle, color = RiffColors.muted)
            list.forEach { one -> Row(Modifier.fillMaxWidth().height(CommandBoxTokens.rowHeight).riffClickable(focusShape = RoundedCornerShape(RiffRadius.artwork), role = Role.Button, label = "Connect to ${one.name}") { ask({ find(one.url) }) { server = it } }
                .padding(horizontal = RiffSpace.item).testTag("jellyfin_near"), verticalAlignment = Alignment.CenterVertically) { RiffText(one.name, style = RiffText.body, maxLines = 1, modifier = Modifier.weight(1f)); RiffText(one.url, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1) } }
        } ?: RiffText("Looking for servers on your network\u2026", style = RiffText.subtitle, color = RiffColors.muted)
        JellyfinSaid(said)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End)) {
            RiffButton("Cancel", onCancel, emphasis = ButtonEmphasis.Quiet)
            RiffButton(if (busy) "Looking\u2026" else "Connect", { val typed = address; ask({ find(typed) }) { server = it } }, Modifier.testTag("jellyfin_find"), emphasis = ButtonEmphasis.Primary, enabled = !busy && address.isNotBlank())
        }
        return
    }
    RiffText("Sign in to ${at.name}", style = RiffText.sectionHeading)
    if (at.open) RiffText("This connection is not encrypted. That is fine at home; on a public network others could read your password.", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 3, modifier = Modifier.testTag("jellyfin_open"))
    val shown = code
    if (shown != null) {
        LaunchedEffect(shown) {
            while (isActive) {
                delay(JELLYFIN_CODE_LOOK_MS)
                try { if (runInterruptible(Dispatchers.IO) { jellyfin.servers.api().approved(at, shown) }) { keep(at, runInterruptible(Dispatchers.IO) { jellyfin.servers.api().signIn(at, shown) }); break } }
                catch (cancel: CancellationException) { throw cancel } catch (e: JellyfinException) { if (e.trouble != JellyfinTrouble.Unreachable) { said = e.trouble.said; code = null; break } }
            }
        }
        RiffText(shown.code, style = RiffText.largeTitle, modifier = Modifier.testTag("jellyfin_code"))
        RiffText("In Jellyfin, where you are signed in already, open your profile, choose Quick Connect and type this code. Riff goes on by itself.", style = RiffText.body, color = RiffColors.muted, maxLines = 4)
        JellyfinSaid(said)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End)) { RiffButton("Use a password", { code = null }, emphasis = ButtonEmphasis.Quiet); RiffButton("Cancel", onCancel, emphasis = ButtonEmphasis.Quiet) }
        return
    }
    JellyfinField(name, "Name", Modifier.testTag("jellyfin_name"), enabled = !busy) { name = it }
    JellyfinField(password, "Password", Modifier.testTag("jellyfin_password"), secret = true, enabled = !busy) { password = it }
    JellyfinSaid(said)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End)) {
        RiffButton("Use a code instead", { ask({ code(at) }) { code = it } }, emphasis = ButtonEmphasis.Quiet, enabled = !busy)
        RiffButton("Cancel", onCancel, emphasis = ButtonEmphasis.Quiet)
        RiffButton(if (busy) "Signing in\u2026" else "Sign in", { val who = name.trim(); val secret = password; ask({ signIn(at, who, secret) }) { password = ""; keep(at, it) } }, Modifier.testTag("jellyfin_sign_in"), emphasis = ButtonEmphasis.Primary, enabled = !busy && name.isNotBlank())
    }
}

@Composable
private fun JellyfinSaid(said: String?) { if (said != null) RiffText(said, style = RiffText.body, color = RiffColors.white, maxLines = 3, modifier = Modifier.testTag("jellyfin_said")) }

@Composable
private fun JellyfinField(value: String, hint: String, modifier: Modifier = Modifier, secret: Boolean = false, enabled: Boolean = true, onChange: (String) -> Unit) {
    Box(modifier.fillMaxWidth().riffGlass(RiffGlassRole.Field, RoundedCornerShape(RiffDesktop.controlRadius)).padding(RiffDesktop.rowInset), contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) RiffText(hint, style = RiffText.body, color = RiffColors.muted)
        BasicTextField(value, { onChange(it.filter { c -> !c.isISOControl() }.take(300)) }, enabled = enabled, singleLine = true, textStyle = RiffText.body.copy(color = RiffColors.white),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None, cursorBrush = SolidColor(LocalAccent.current),
            modifier = Modifier.fillMaxWidth().riffTypingField().semantics { contentDescription = hint; if (secret) password() })
    }
}

/** The name of the server in use, for the library's card; null when none is signed in to. */
@Composable
internal fun rememberJellyfinName(): String? {
    val jellyfin = LocalDesktopHost.current?.jellyfin ?: return null
    LaunchedEffect(jellyfin) { jellyfin.open() }
    return jellyfin.state.collectAsState().value?.active?.server?.name
}
