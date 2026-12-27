package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.musicglass.data.Scopes
import kotlinx.coroutines.delay

/** Feature 28: one line of the command box. */
internal sealed interface CommandRow {
    val label: String
    /** An order to Riff; [hint] is what it does with a number, or its keys. */
    data class Order(override val label: String, val hint: String, val commands: List<DesktopCommand>) : CommandRow
    data class Find(val words: String) : CommandRow { override val label get() = "Search for \"$words\"" }
    data class Song(val song: SongItem) : CommandRow { override val label get() = song.title }
    data class Words(override val label: String) : CommandRow
    data class Card(val card: ProviderHomeCard) : CommandRow { override val label get() = card.title }
}

private const val ORDERS_SHOWN = 6
private const val SONGS_SHOWN = 5
private const val SLEEP_LIMIT_MIN = 24 * 60

private val COMMAND_PAGES = listOf(WorkspaceRoute.Home, WorkspaceRoute.Search, WorkspaceRoute.Library, WorkspaceRoute.Podcasts, WorkspaceRoute.Radio,
    WorkspaceRoute.Downloads, WorkspaceRoute.History, WorkspaceRoute.Encore, WorkspaceRoute.Charts, WorkspaceRoute.Browse, WorkspaceRoute.ThisPc, WorkspaceRoute.Jellyfin, WorkspaceRoute.Settings)

private val SLEEP_ORDER = Regex("""(?:sleep|stop in|timer)\s+(\d{1,4})\s*(h|hour|hours|m|min|minutes)?""")
private val LOUDNESS = Regex("""(?:volume|vol)\s+(\d{1,3})\s*%?""")

/** The orders [text] may mean, the closest first; with nothing typed, a few to show what the box can do. */
internal fun commandOrders(text: String, s: HostSnapshot, nowMs: Long): List<CommandRow.Order> {
    val asked = text.trim().lowercase()
    SLEEP_ORDER.matchEntire(asked)?.let { found ->
        val minutes = found.groupValues[1].toInt() * if (found.groupValues[2].startsWith("h")) 60 else 1
        if (minutes in 1..SLEEP_LIMIT_MIN) return listOf(CommandRow.Order("Sleep in ${if (minutes % 60 == 0) "${minutes / 60} h" else "$minutes min"}", "Stops the music then",
            listOf(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Deadline, deadlineMs = nowMs + minutes * 60_000L)))))
    }
    LOUDNESS.matchEntire(asked)?.let { found ->
        val percent = found.groupValues[1].toInt()
        if (percent <= 100) return listOf(CommandRow.Order("Volume $percent%", "", listOf(DesktopCommand.SetVolume(percent / 100f))))
    }
    fun order(label: String, hint: String, vararg commands: DesktopCommand) = CommandRow.Order(label, hint, commands.toList())
    val playing = s.currentTrack.id.isNotBlank()
    val all = buildList {
        if (playing) {
            add(order(if (s.playWhenReady) "Pause" else "Play", "Space", DesktopCommand.TogglePlayPause) to "stop resume play pause")
            add(order("Next song", "Ctrl+Right", DesktopCommand.NextTrack) to "skip")
            add(order("Previous song", "Ctrl+Left", DesktopCommand.PreviousTrack) to "back")
            add(order(if (s.isShuffle) "Shuffle off" else "Shuffle on", "Ctrl+S", DesktopCommand.ToggleShuffle) to "random")
            add(order("Change repeat", "Ctrl+R", DesktopCommand.ToggleRepeat) to "loop")
            add(order("Show the queue", "Ctrl+J", DesktopCommand.ToggleInspector(InspectorTab.Queue)) to "up next")
            add(order("Show the lyrics", "Ctrl+Shift+L", DesktopCommand.ToggleInspector(InspectorTab.Lyrics)) to "words")
            add(order("About this song", "", DesktopCommand.OpenSongBackground(s.currentTrack)) to "credits writers")
            add(order("Sleep after this song", "or type \"sleep 30\"", DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Tracks, songsLeft = 1))) to "timer stop")
        }
        if (s.sleep.mode != SleepMode.Off) add(order("Sleep timer off", "", DesktopCommand.SetSleepTimer(SleepPlan())) to "cancel")
        add(order("Mini player", "Ctrl+M", DesktopCommand.SetWindowMode(WindowMode.MiniCompact)) to "small window")
        add(order("Surprise me", "Plays a mood", DesktopCommand.SurpriseMe) to "random mood playlist")
        add(order("New music", "Albums, EPs, singles, videos", NEW_MUSIC) to "releases go to open")
        COMMAND_PAGES.forEach { add(order("Go to ${it.label}", "", DesktopCommand.SetRoute(it)) to "open page") }
    }
    if (asked.isEmpty()) return all.map { it.first }.take(ORDERS_SHOWN)
    val typed = asked.split(' ').filter { it.isNotEmpty() }
    return all.filter { (row, more) -> val words = "${row.label} $more".lowercase().split(' '); typed.all { word -> words.any { it.startsWith(word) } } }
        .map { it.first }.sortedBy { if (it.label.lowercase().startsWith(asked)) 0 else 1 }.take(ORDERS_SHOWN)
}

/**
 * The box's lines: orders and "Search for", then songs of this PC, then what YouTube Music adds. What comes later goes
 * below, so the marked line never moves while it is being read.
 */
internal fun commandRows(text: String, orders: List<CommandRow.Order>, songs: List<SongItem>, online: SearchSuggestions): List<CommandRow> = buildList {
    addAll(orders)
    if (text.isBlank()) return@buildList
    add(CommandRow.Find(text.trim()))
    val shown = songs.take(SONGS_SHOWN); shown.forEach { add(CommandRow.Song(it)) }
    val ids = shown.mapNotNull { it.accountVideoId() }.toSet()
    online.results.filter { it.videoId == null || it.videoId !in ids }.forEach { add(CommandRow.Card(it)) }
    online.queries.filterNot { it.equals(text.trim(), ignoreCase = true) }.forEach { add(CommandRow.Words(it)) }
}

/** What choosing a line does. */
internal fun runCommandRow(row: CommandRow, dispatch: (DesktopCommand) -> Unit) {
    fun search(words: String) { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search)); dispatch(DesktopCommand.SetSearchQuery(words)); dispatch(DesktopCommand.SubmitSearch(words)) }
    when (row) {
        is CommandRow.Order -> row.commands.forEach(dispatch)
        // A pasted link opens by itself; it needs no Search page.
        is CommandRow.Find -> if (parseYouTubeLink(row.words) != null) dispatch(DesktopCommand.OpenYouTubeLink(row.words)) else search(row.words)
        is CommandRow.Words -> search(row.label)
        is CommandRow.Song -> dispatch(DesktopCommand.PlayTrack(row.song))
        is CommandRow.Card -> openSearchCard(row.card, dispatch, Scopes.GUEST)
    }
}


/** Feature 28: Ctrl+K opens this box over any page: type to find and play, or to give an order such as "sleep 30". */
@Composable
internal fun CommandBox(snapshot: HostSnapshot, songsOf: suspend (String) -> List<SongItem>, onlineOf: suspend (String) -> SearchSuggestions,
    dispatch: (DesktopCommand) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var marked by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    var songs by remember { mutableStateOf<List<SongItem>>(emptyList()) }
    var online by remember { mutableStateOf(SearchSuggestions()) }
    LaunchedEffect(text) {
        songs = emptyList(); online = SearchSuggestions(); marked = 0
        val words = text.trim()
        if (words.length < 2 || parseYouTubeLink(words) != null) return@LaunchedEffect
        delay(COMMAND_LOCAL_WAIT_MS)
        songs = songsOf(words)
        delay(COMMAND_ONLINE_WAIT_MS)
        online = onlineOf(words)
    }
    val orders = remember(text, snapshot.playWhenReady, snapshot.isShuffle, snapshot.sleep, snapshot.currentTrack.id) { commandOrders(text, snapshot, System.currentTimeMillis()) }
    val rows = remember(text, orders, songs, online) { commandRows(text, orders, songs, online) }
    fun run(row: CommandRow) { onDismiss(); runCommandRow(row, dispatch) }
    fun onKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        when (event.key) {
            Key.DirectionDown -> if (rows.isNotEmpty()) marked = (marked + 1).mod(rows.size)
            Key.DirectionUp -> if (rows.isNotEmpty()) marked = (marked - 1).mod(rows.size)
            Key.Enter, Key.NumPadEnter -> rows.getOrNull(marked)?.let(::run)
            Key.Escape -> onDismiss()
            else -> return false
        }
        return true
    }
    RiffGlassPopup(expanded = true, onDismissRequest = onDismiss, anchor = null, veil = true, width = CommandBoxTokens.width, paneTitle = "Find, play or give an order") {
        Column(Modifier.fillMaxWidth().testTag("command_box")) {
            Row(Modifier.fillMaxWidth().height(CommandBoxTokens.fieldHeight).padding(horizontal = RiffSpace.block), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffIcon(RiffIcons.Search, tint = RiffColors.white, modifier = Modifier.size(RiffSpace.icon))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) RiffText("Find a song, or say \"sleep 30\"", style = RiffText.body, color = RiffColors.muted)
                    BasicTextField(text, { text = it.take(200) }, singleLine = true, textStyle = RiffText.body.copy(color = RiffColors.white), cursorBrush = SolidColor(LocalAccent.current),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).riffTypingField().onPreviewKeyEvent(::onKey).testTag("command_field")
                            .semantics { contentDescription = "Find a song or give an order" })
                }
            }
            val list = rememberRiffLazyListState()
            RiffLazyColumn(Modifier.fillMaxWidth().heightIn(max = CommandBoxTokens.listHeight).padding(horizontal = RiffMenu.edge), state = list, wrapHeight = true) {
                items(rows.size, key = { it }) { at -> CommandLine(rows[at], at == marked) { run(rows[at]) } }
            }
            LaunchedEffect(marked) {
                val shown = list.layoutInfo.visibleItemsInfo
                val whole = shown.any { it.index == marked && it.offset >= 0 && it.offset + it.size <= list.layoutInfo.viewportEndOffset }
                if (!whole && shown.isNotEmpty() && marked in rows.indices) list.scrollToItem(if (marked < shown.first().index + 1) marked else (marked - shown.size + 2).coerceAtLeast(0))
            }
        }
        LaunchedEffect(Unit) { withFrameNanos {}; runCatching { focus.requestFocus() } }
    }
}

private const val COMMAND_LOCAL_WAIT_MS = 60L
private const val COMMAND_ONLINE_WAIT_MS = 190L

@Composable
private fun CommandLine(row: CommandRow, marked: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(RiffRadius.artwork)
    Row(Modifier.fillMaxWidth().height(CommandBoxTokens.rowHeight).clip(shape)
        .background(if (marked) RiffColors.white.copy(alpha = RiffOpacity.selectionWash) else Color.Transparent)
        .riffClickable(focusShape = shape, role = Role.Button, label = row.label, onClick = onClick)
        .semantics { selected = marked }.padding(horizontal = RiffSpace.item).testTag("command_row"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        val song = when (row) { is CommandRow.Song -> row.song; is CommandRow.Card -> row.card.song(Scopes.GUEST); else -> null }
        if (song != null) {
            val round = (row as? CommandRow.Card)?.card?.kind == CatalogKind.Artist
            Box(Modifier.size(CommandBoxTokens.cover).clip(if (round) CircleShape else shape).trackArtwork(song))
        } else Box(Modifier.size(CommandBoxTokens.cover), contentAlignment = Alignment.Center) {
            RiffIcon(if (row is CommandRow.Order) RiffIcons.Forward else RiffIcons.Search, tint = RiffColors.muted, modifier = Modifier.size(RiffSpace.icon))
        }
        RiffText(row.label, style = RiffText.body, maxLines = 1, modifier = Modifier.weight(1f))
        val side = when (row) {
            is CommandRow.Order -> row.hint
            is CommandRow.Song -> row.song.artist
            is CommandRow.Card -> if (row.card.videoId == null) kindLabel(row.card.kind).removeSuffix("s") else row.card.subtitle
            else -> ""
        }
        if (side.isNotBlank()) RiffText(side, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1, modifier = Modifier.widthIn(max = CommandBoxTokens.width / 3))
    }
}
