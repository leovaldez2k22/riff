package com.musicglass.personal.watch

import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import com.musicglass.personal.riffBackdropSource
import com.musicglass.personal.rememberRiffBackdrop
import com.musicglass.personal.LocalPageBackdrop
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay

private const val RECENT_WORDS = 12
internal fun recentWords(context: Context): List<String> = prefs(context).getString("searches", null).orEmpty().split('\n').let(::tidyWords)
/** [words] as they are kept and shown: each once, whatever its capitals, and the last [RECENT_WORDS] of them. */
internal fun tidyWords(words: List<String>): List<String> = words.map { it.replace('\n', ' ').trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(RECENT_WORDS)
internal fun keepWords(context: Context, words: List<String>) = prefs(context).edit().putString("searches", tidyWords(words).joinToString("\n")).apply()
private val LINK = Regex("(?:youtu\\.be/|[?&]v=|/shorts/|/live/|/embed/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])")
/** The video a pasted YouTube address leads to. */
internal fun linkedVideo(typed: String): String? = typed.trim().takeIf { "youtu" in it }?.let { LINK.find(it)?.groupValues?.get(1) }

/** Search over all of YouTube, its field at the bottom over the tabs as in Listen. */
@Composable internal fun WatchSearchScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val context = LocalContext.current; val focusManager = LocalFocusManager.current; val focus = remember { FocusRequester() }
    // The field that keeps its own text: the older kind crashed when it got the focus in the same frame as other words.
    val field = rememberTextFieldState(); val typed by remember(field) { derivedStateOf { field.text.toString() } }
    var asked by rememberSaveable { mutableStateOf("") }; var filter by rememberSaveable { mutableStateOf(WatchFilter.All) }; var focused by remember { mutableStateOf(false) }
    var recent by remember { mutableStateOf(recentWords(context)) }; var offered by remember { mutableStateOf(emptyList<String>()) }; var correction by remember(asked) { mutableStateOf<WatchCorrection?>(null) }
    fun keep(words: List<String>) { recent = tidyWords(words); keepWords(context, recent) }
    fun ask(words: String) { val clean = words.trim(); if (clean.isEmpty()) return
        focusManager.clearFocus(); val video = linkedVideo(clean); if (video != null) { model.play(WatchVideo(video, string(R.string.watch_video))); return }
        field.setTextAndPlaceCursorAtEnd(clean); asked = clean; if (!model.choices.on(WatchSwitch.Private)) keep(listOf(clean) + recent) }
    val suggests = model.choices.on(WatchSwitch.Suggestions)
    LaunchedEffect(typed, focused, suggests) { if (!suggests || !focused || typed.isBlank() || typed == asked) offered = emptyList() else { delay(TYPING_MS); offered = model.catalog.suggestions(typed) } }
    val feed = if (asked.isEmpty()) null else remember(model, asked, filter) { model.feed("search:${filter.name}:$asked") { token -> model.catalog.search(asked, filter, token).map { answer -> answer.correction?.let { correction = it }; answer.page } } }
    LaunchedEffect(feed) { feed?.start() }
    // The keyboard put away with the back gesture leaves the cursor in the field: that is the end of typing as well.
    val ime = WindowInsets.ime; val keys = ime.getBottom(LocalDensity.current) > 0; var hadKeys by remember { mutableStateOf(false) }
    LaunchedEffect(keys) { if (hadKeys && !keys) focusManager.clearFocus(); hadKeys = keys }
    val list = rememberLazyListState(); feed?.let { LoadsMore(list, it) }; LaunchedEffect(asked, filter) { list.scrollToItem(0) }
    TapAgain(nav, list) { runCatching { focus.requestFocus() } }
    val typing = focused && typed.isNotBlank() && typed != asked; val hidden = model.kept(emptySet()) { hidden(model.owner) }
    Box(Modifier.fillMaxSize()) {
        WatchGround {
        LazyColumn(Modifier.fillMaxSize().testTag("watch_search"), list, PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + WatchLook.field + WatchLook.under)) {
            item("top") { WatchTop(string(R.string.search), "watch_search_title") }
            if (typing) { items(offered, { "o:$it" }) { WordsRow(Icons.Rounded.Search, it, onAsk = { ask(it) }) { Icon(Icons.Rounded.NorthWest, string(R.string.watch_use_words), tint = WatchLook.dim, modifier = Modifier.size(WatchLook.roundIcon).clickable { field.setTextAndPlaceCursorAtEnd("$it ") }) } }; return@LazyColumn }
            if (feed == null || (focused && typed.isBlank())) {
                if (recent.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_search_empty), Modifier.padding(horizontal = WatchLook.edge)) }
                else { item("recent") { WatchHeading(string(R.string.watch_recent_searches), "watch_recent") }
                    items(recent, { "r:$it" }) { words -> WordsRow(Icons.Rounded.History, words, onAsk = { ask(words) }) { Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.watch_remove_x, words), "watch_forget:$words") { keep(recent - words) }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.roundIcon)) } } } }
                return@LazyColumn
            }
            correction?.let { fix -> item("correction") { Text(string(if (fix.shown) R.string.showing_results_for_x else R.string.watch_did_you_mean_x, fix.query), color = WatchLook.accent, style = WatchLook.button, modifier = Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button) { ask(fix.query) }.padding(WatchLook.edge).testTag("watch_correction")) } }
            if (filter == WatchFilter.All) item("server") { WatchServerFound(asked, nav) }
            if (watchFirst(feed)) return@LazyColumn
            val found = feed.page?.without(hidden)?.sifted(model.choices.sieve(WatchIn.Search))?.items.orEmpty(); val shorts = found.filterIsInstance<WatchShort>()
            if (found.isEmpty()) item("empty") { ContentEmpty(string(R.string.watch_search_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
            if (filter == WatchFilter.Shorts) { shortsWall("found", found.mapNotNull { when (it) { is WatchShort -> it; is WatchVideo -> WatchShort(it.id, it.title, it.views, it.channelId); else -> null } }.distinctBy { it.id }, nav::openShort); watchTail(feed); return@LazyColumn }
            val rest = found.filter { it !is WatchShort }; val before = if (shorts.isEmpty()) rest.size else minOf(SHORTS_AFTER, rest.size)
            items(rest.take(before), { it.key }, { it::class }) { Box(arrives()) { WatchAny(it, model, nav, onMenu) } }
            if (shorts.isNotEmpty()) item("shorts") { WatchHeading(string(R.string.watch_shorts), "watch_search_shorts")
                LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), modifier = Modifier.padding(bottom = WatchLook.under)) { items(shorts, { it.key }) { WatchShortCard(it, onOpen = nav::openShort) } } }
            items(rest.drop(before), { it.key }, { it::class }) { Box(arrives()) { WatchAny(it, model, nav, onMenu) } }; watchTail(feed)
        } }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().layout { part, limits ->
            // Over the bar, or riding on the keyboard, which the page already ends above.
            val over = maxOf((padding.calculateBottomPadding() - WatchLook.under + WatchLook.gap).roundToPx() - ime.getBottom(this), WatchLook.gap.roundToPx())
            val placed = part.measure(limits.copy(minHeight = 0, maxHeight = (limits.maxHeight - over).coerceAtLeast(0))); layout(placed.width, placed.height + over) { placed.place(0, 0) } }, verticalArrangement = Arrangement.spacedBy(WatchLook.gap), horizontalAlignment = Alignment.CenterHorizontally) {
            if (feed != null && !typing) WatchChips(WatchFilter.entries.take(FILTERS), filter, "watch_filter", { string(filterName(it)) }, solid = true) { filter = it }
            Row(Modifier.padding(horizontal = WatchLook.navEdge).widthIn(max = WatchLook.barMost).fillMaxWidth().height(WatchLook.field).watchPane(solid = true).padding(start = WatchLook.edge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
                Icon(Icons.Rounded.Search, null, tint = WatchLook.dim); val name = string(R.string.watch_search_youtube)
                BasicTextField(field, Modifier.weight(1f).focusRequester(focus).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = name }.testTag("watch_field"), textStyle = WatchLook.name.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), onKeyboardAction = { ask(typed) }, decorator = { inner -> if (typed.isEmpty()) Text(name, color = WatchLook.dim, style = WatchLook.name, maxLines = 1); inner() })
                if (typed.isNotEmpty()) Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.clear_search), "watch_field_clear") { field.clearText(); asked = ""; filter = WatchFilter.All; runCatching { focus.requestFocus() } }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, null, tint = White) }
            }
        }
    }
}
private const val TYPING_MS = 180L; private const val SHORTS_AFTER = 3; private const val FILTERS = 6
private fun filterName(filter: WatchFilter) = when (filter) { WatchFilter.Videos -> R.string.videos; WatchFilter.Shorts -> R.string.watch_shorts; WatchFilter.Channels -> R.string.watch_channels; WatchFilter.Playlists -> R.string.playlists; WatchFilter.Live -> R.string.watch_live; else -> R.string.all }
@Composable private fun WordsRow(icon: ImageVector, words: String, onAsk: () -> Unit, trailing: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button) { uiHaptic(); onAsk() }.padding(start = WatchLook.edge, end = WatchLook.gap).testTag("watch_words:$words"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.edge)) {
    Icon(icon, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.roundIcon)); Text(words, color = White, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); trailing() }
