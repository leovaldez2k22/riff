package com.musicglass.personal.smart

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.AppContainer
import com.musicglass.personal.CatalogArtwork
import com.musicglass.personal.ChoiceChip
import com.musicglass.personal.EncoreMix
import com.musicglass.personal.FrostedAlertDialog
import com.musicglass.personal.GlassSheet
import com.musicglass.personal.HapticCue
import com.musicglass.personal.Muted
import com.musicglass.personal.NeverPlayStore
import com.musicglass.personal.PLAYLIST_TITLE_LIMIT
import com.musicglass.personal.PhonePlaylistStore
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.R
import com.musicglass.personal.RiffRadius
import com.musicglass.personal.RiffSpace
import com.musicglass.personal.RiffText
import com.musicglass.personal.RiffType
import com.musicglass.personal.SongActionItem
import com.musicglass.personal.SongActionMenu
import com.musicglass.personal.ToolLink
import com.musicglass.personal.White
import com.musicglass.personal.YouTubeMusicProvider
import com.musicglass.personal.buildEncoreMixes
import com.musicglass.personal.encoreScopes
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.suspendCatching
import com.musicglass.personal.uiHaptic
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** On the page of the phone's playlists: the user's own rules, then the ready-made ones that Home shows as cards. */
@Composable internal fun SmartRows(provider: YouTubeMusicProvider, playback: PlaybackGateway, onNotice: (String) -> Unit) {
    val context = LocalContext.current; val store = remember(context) { SmartStore.get(context) }; val owner = remember(provider.authRevision, provider.storageRevision) { provider.storageScopeKey() }; val scopes = remember(owner) { encoreScopes(owner) }
    val revision = store.revision; val brought = remember(context) { PhonePlaylistStore.get(context) }.revision; val lists = remember(owner, revision, brought) { store.lists(owner) }; val never = NeverPlayStore.get(context).revision
    var full by remember(owner) { mutableStateOf<Map<SmartList, List<ProviderTrack>>>(emptyMap()) }; var ready by remember(owner) { mutableStateOf<List<EncoreMix>>(emptyList()) }
    LaunchedEffect(scopes, never) { ready = withContext(Dispatchers.IO) { suspendCatching { buildEncoreMixes(context, AppContainer.get(context), scopes, LocalDate.now(), LocalTime.now().hour) }.getOrDefault(emptyList()) } }
    LaunchedEffect(scopes, lists, never) { withContext(Dispatchers.IO) { val source = SmartSource(context, scopes); full = lists.associateWith(source::fill)
        // Years that nobody has asked for yet arrive after the songs that are known already.
        lists.forEach { if (source.learn(it, provider.sessionManager)) full = full + (it to source.fill(it)) } } }
    var editing by remember { mutableStateOf<SmartList?>(null) }; var deleting by remember { mutableStateOf<SmartList?>(null) }
    fun play(name: String, songs: List<ProviderTrack>, shuffle: Boolean = false) { if (songs.isEmpty()) onNotice(string(R.string.smart_empty)) else { uiHaptic(); playback.playCollection(songs, 0, name, shuffle) } }
    fun keep(name: String, songs: List<ProviderTrack>) { if (songs.isEmpty()) onNotice(string(R.string.smart_empty)) else { val made = PhonePlaylistStore.get(context).create(owner, name, songs); onNotice(if (made == null) string(R.string.smart_not_kept) else string(R.string.smart_kept, made.name)) } }
    Column(Modifier.fillMaxWidth().testTag("smart_lists")) {
        Text(string(R.string.smart_lists), color = White, style = RiffText.sectionHeading, modifier = Modifier.padding(top = RiffSpace.block, bottom = RiffSpace.tight).semantics { heading() })
        Box(Modifier.padding(bottom = RiffSpace.item)) { ToolLink(string(R.string.smart_new)) { uiHaptic(); editing = SmartList(UUID.randomUUID().toString(), "") } }
        lists.forEach { list -> val songs = full[list]; SmartRow(list.name, songs, "smart_list", { play(list.name, songs.orEmpty(), it) }, { keep(list.name, songs.orEmpty()) }, { editing = list }) { deleting = list } }
        ready.forEach { mix -> SmartRow(mix.title, mix.tracks, "smart_ready", { play(mix.title, mix.tracks, it) }, { keep(mix.title, mix.tracks) }) }
    }
    deleting?.let { list -> FrostedAlertDialog({ deleting = null }, { Text(string(R.string.smart_delete_x, list.name)) }, { Text(string(R.string.smart_delete_help)) },
        { TextButton({ store.delete(owner, list.id); deleting = null; uiHaptic(HapticCue.Confirm) }, Modifier.testTag("smart_delete_yes")) { Text(string(R.string.delete)) } }, { TextButton({ deleting = null }) { Text(string(R.string.cancel)) } }) }
    editing?.let { list -> SmartEditor(list, provider, scopes, { editing = null }) { made -> editing = null; if (store.keep(owner, made)) uiHaptic(HapticCue.Confirm) else { uiHaptic(HapticCue.Reject); onNotice(string(R.string.smart_not_kept)) } } }
}

@Composable private fun SmartRow(name: String, songs: List<ProviderTrack>?, tag: String, onPlay: (Boolean) -> Unit, onKeep: () -> Unit, onEdit: (() -> Unit)? = null, onDelete: (() -> Unit)? = null) { var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.listRow).clickable { onPlay(false) }.testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        SongCovers(songs.orEmpty(), name)
        Column(Modifier.weight(1f).padding(start = RiffSpace.rowGap)) { Text(name, color = White, fontSize = RiffType.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (songs == null) string(R.string.loading) else quantity(R.plurals.n_songs, songs.size), color = Muted, fontSize = RiffType.detail) }
        Box { IconButton({ uiHaptic(); menu = true }, Modifier.testTag("${tag}_menu")) { Icon(Icons.Rounded.MoreHoriz, string(R.string.options), tint = Muted) }
            SongActionMenu(menu, { menu = false }) {
                SongActionItem("Play") { menu = false; onPlay(false) }
                SongActionItem("Shuffle") { menu = false; onPlay(true) }
                SongActionItem(string(R.string.smart_keep)) { menu = false; onKeep() }
                if (onEdit != null) SongActionItem(string(R.string.smart_edit)) { menu = false; onEdit() }
                if (onDelete != null) SongActionItem(string(R.string.delete)) { menu = false; onDelete() } } } } }

/** Four covers of what is in it, or one where there are fewer. */
@Composable private fun SongCovers(songs: List<ProviderTrack>, key: String) { val art = remember(songs) { songs.mapNotNull { it.artworkUrl }.distinct().take(4) }
    Column(Modifier.size(RiffSpace.listRow - RiffSpace.item).clip(RoundedCornerShape(RiffRadius.artwork))) { if (art.size < 4) CatalogArtwork(art.firstOrNull(), key, Modifier.fillMaxSize()) else art.chunked(2).forEach { pair -> Row(Modifier.weight(1f)) { pair.forEach { CatalogArtwork(it, it, Modifier.weight(1f).fillMaxHeight()) } } } } }

/** One row of choices to a rule; tapping what is chosen takes the rule away. How many songs fit is counted as they are tapped. */
@Composable private fun SmartEditor(from: SmartList, provider: YouTubeMusicProvider, scopes: List<String>, onClose: () -> Unit, onSave: (SmartList) -> Unit) {
    val context = LocalContext.current; var list by remember { mutableStateOf(from) }; val source = remember(scopes) { SmartSource(context, scopes) }; var artists by remember { mutableStateOf<List<String>>(emptyList()) }; var fits by remember { mutableStateOf<Int?>(null) }; var typed by remember { mutableStateOf("") }; var known by remember { mutableIntStateOf(0) }
    LaunchedEffect(source) { artists = withContext(Dispatchers.IO) { source.artists() } }
    LaunchedEffect(list.copy(name = ""), known) { fits = withContext(Dispatchers.IO) { source.fill(list).size }; if (list.years.isNotEmpty()) { delay(LOOK_AFTER_MS); if (withContext(Dispatchers.IO) { source.learn(list, provider.sessionManager) }) known++ } }
    // Read here, not only inside the sheet: it is put together later than this, and would miss what arrives in between.
    val names = artists; val count = fits
    GlassSheet(onClose, full = true) { Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).testTag("smart_editor"), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        OutlinedTextField(list.name, { list = list.copy(name = it.take(PLAYLIST_TITLE_LIMIT)) }, Modifier.fillMaxWidth().padding(horizontal = RiffSpace.block).testTag("smart_name"), singleLine = true, shape = RoundedCornerShape(RiffRadius.pill), label = { Text(string(R.string.playlist_name)) })
        val shown = remember(names, typed, list.artists) { val word = typed.trim(); (list.artists + names.filter { it !in list.artists && (word.isEmpty() || it.contains(word, true)) }).take(ARTISTS_SHOWN) }
        if (names.size > ARTISTS_SHOWN) OutlinedTextField(typed, { typed = it.take(60) }, Modifier.fillMaxWidth().padding(horizontal = RiffSpace.block).testTag("smart_artist"), singleLine = true, shape = RoundedCornerShape(RiffRadius.pill), label = { Text(string(R.string.smart_find_artist)) })
        if (shown.isNotEmpty()) Rule(R.string.artists, shown, { it in list.artists }, { it }) { list = list.copy(artists = if (it in list.artists) list.artists - it else list.artists + it) }
        Rule(R.string.smart_year, SmartYears.entries, { it in list.years }, { string(it.label) }, R.string.smart_year_help) { list = list.copy(years = if (it in list.years) list.years - it else list.years + it) }
        Rule(R.string.smart_mood, SmartMood.entries, { it == list.mood }, { string(it.label) }, R.string.smart_mood_help) { list = list.copy(mood = it.takeIf { list.mood != it }) }
        Rule(R.string.smart_played, SmartPlays.entries, { it == list.plays }, { string(it.label) }) { list = list.copy(plays = it.takeIf { list.plays != it }) }
        Rule(R.string.smart_last, SmartLast.entries, { it == list.last }, { string(it.label) }) { list = list.copy(last = it.takeIf { list.last != it }) }
        Rule(R.string.smart_order, SmartOrder.entries, { it == list.order }, { string(it.label) }) { list = list.copy(order = it) }
        Rule(R.string.smart_at_most, listOf(25, 50, 100, 200), { it == list.most }, { "$it" }) { list = list.copy(most = it) }
        Row(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
            Text(count?.let { quantity(R.plurals.smart_n_fit, it) }.orEmpty(), color = Muted, fontSize = RiffType.detail, modifier = Modifier.weight(1f).testTag("smart_fits"))
            TextButton(onClose) { Text(string(R.string.cancel)) }
            TextButton({ onSave(list.copy(name = list.name.trim())) }, Modifier.testTag("smart_save"), enabled = list.name.isNotBlank() && list.ruled) { Text(string(R.string.save)) } }
    } }
}
@Composable private fun <T> Rule(title: Int, all: List<T>, chosen: (T) -> Boolean, label: (T) -> String, help: Int? = null, onTap: (T) -> Unit) = Column(Modifier.fillMaxWidth()) {
    Text(string(title), color = White, style = RiffText.body, modifier = Modifier.padding(horizontal = RiffSpace.block).padding(bottom = RiffSpace.tight))
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = RiffSpace.block), horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) { items(all) { one -> ChoiceChip(label(one), chosen(one), "smart:${label(one)}") { uiHaptic(); onTap(one) } } }
    if (help != null) Text(string(help), color = Muted, fontSize = RiffType.detail, modifier = Modifier.padding(horizontal = RiffSpace.block).padding(top = RiffSpace.tight)) }
private const val ARTISTS_SHOWN = 20
/** Someone still tapping years is not asked about at every tap. */
private const val LOOK_AFTER_MS = 600L
