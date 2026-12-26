package com.musicglass.personal.watch

import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.platform.LocalView
import android.os.SystemClock
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.musicglass.personal.VoiceSearchController
import com.musicglass.personal.RiffShell
import com.musicglass.personal.HapticCue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.combinedClickable
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.pm.PackageManager
import android.Manifest
import androidx.compose.runtime.CompositionLocalProvider
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay
import com.musicglass.personal.quantity

/** Up to a few earlier searches for what is being typed: of [known] those with a word that begins so, then [told], which YouTube found. */
internal fun earlierFor(typed: String, known: List<String>, told: List<String>): List<String> { val start = typed.trim().lowercase(); if (start.isEmpty()) return emptyList()
    val fits = known.filter { one -> val words = one.lowercase(); words != start && (words.startsWith(start) || " $start" in words) }
    return (fits + told.filter { it.lowercase() != start }).distinctBy { it.lowercase() }.take(EARLIER_SHOWN) }
private const val EARLIER_SHOWN = 5
/**
 * The earlier searches of this phone and those of the account as one list, newest first and each once. Neither says when it
 * was, but both are in order. So the searches both know divide the lists into parts, and within a part one of each takes its
 * turn, the phone's first: neither list pushes the other out of sight. A search that was just made is the phone's newest and
 * stands on top, before YouTube has told of it as well as after.
 */
internal fun mergedWords(own: List<String>, theirs: List<String>, most: Int = SHOWN_WORDS): List<String> {
    fun among(all: List<String>, words: String) = all.indexOfFirst { it.equals(words, ignoreCase = true) }
    val left = own.filterTo(mutableListOf()) { among(theirs, it) < 0 }; val all = mutableListOf<String>(); val since = mutableListOf<String>()
    fun part(mine: List<String>) { for (i in 0 until maxOf(mine.size, since.size)) { mine.getOrNull(i)?.let { all += it }; since.getOrNull(i)?.let { all += it } }; left -= mine.toSet(); since.clear() }
    theirs.forEach { words -> val at = among(own, words); if (at < 0) since += words else { part(own.take(at).filter { it in left }); all += words } }
    part(left.toList()); return all.take(most)
}
private const val SHOWN_WORDS = 60
private val LINK = Regex("(?:youtu\\.be/|[?&]v=|/shorts/|/live/|/embed/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])")
/** The video a pasted YouTube address leads to. */
internal fun linkedVideo(typed: String): String? = typed.trim().takeIf { "youtu" in it }?.let { LINK.find(it)?.groupValues?.get(1) }

/** [whole] with what was typed thin and what is added to it stronger. */
private fun added(whole: String, typed: String) = buildAnnotatedString { val same = typed.trim(); if (same.isNotEmpty() && whole.startsWith(same, ignoreCase = true)) { withStyle(SpanStyle(fontWeight = FontWeight.Normal)) { append(whole.take(same.length)) }; append(whole.drop(same.length)) } else append(whole) }

/** The chips over what was found: YouTube's kinds, and two that look at the answers themselves. */
private enum class Found(val label: Int, val filter: WatchFilter) { All(R.string.all, WatchFilter.All), Shorts(R.string.watch_shorts, WatchFilter.Shorts), Unseen(R.string.watch_only_unseen, WatchFilter.All), Videos(R.string.videos, WatchFilter.Videos), New(R.string.watch_only_new, WatchFilter.Week),
    Live(R.string.watch_live, WatchFilter.Live), Channels(R.string.watch_channels, WatchFilter.Channels), Playlists(R.string.playlists, WatchFilter.Playlists) }

/** Search over all of YouTube: the field at the top, earlier searches or words to choose below it, then what was found. */
@Composable internal fun WatchSearchScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val focusManager = LocalFocusManager.current; val focus = remember { FocusRequester() }
    // The field that keeps its own text: the older kind crashed when it got the focus in the same frame as other words.
    val field = rememberTextFieldState(); val typed by remember(field) { derivedStateOf { field.text.toString() } }
    var asked by rememberSaveable { mutableStateOf("") }; var kind by rememberSaveable { mutableStateOf(Found.All) }; var focused by remember { mutableStateOf(false) }; var sift by remember { mutableStateOf(SearchSift()) }
    // Each account has its own list; another one's never shows here, not even for a moment.
    val owner = model.owner; val whose = remember(model, owner) { settledWords(context, owner, model.provider.sessionManager) }
    var recent by remember(whose) { mutableStateOf(recentWords(context, whose)) }; var offered by remember { mutableStateOf(emptyList<String>()) }; var fitting by remember(whose) { mutableStateOf(emptyList<String>()) }
    // Set when the words are wanted as they were typed, and not as YouTube would have them.
    var exact by rememberSaveable(asked) { mutableStateOf<String?>(null) }
    var sifting by remember { mutableStateOf(false) }; var more by remember { mutableStateOf(false) }; var forgets by remember { mutableStateOf<String?>(null) }
    fun keep(words: List<String>) { recent = tidyWords(words); keepWords(context, whose, recent) }
    // The account's own history of searches is only shown, never written to Riff's list. Riff keeping none itself does not hide it: YouTube has it anyway.
    // They are read for all of Watch, so they are here at once or come while the page is open, and leaving it stops nothing.
    var gone by remember(whose) { mutableStateOf(goneWords(context, whose)) }; val withTheirs = model.signedIn && !model.choices.on(WatchSwitch.Private); val theirs = if (withTheirs) model.catalog.past.last else emptyList()
    LaunchedEffect(model, withTheirs, asked.isEmpty()) { if (withTheirs && asked.isEmpty()) model.asksSearched() }
    val before = remember(recent, theirs, gone) { mergedWords(recent, theirs.map { it.words }.filter { it.lowercase() !in gone }) }
    fun forget(words: String) { keep(recent.filterNot { it.equals(words, ignoreCase = true) }); val known = theirs.firstOrNull { it.words.equals(words, ignoreCase = true) } ?: return
        gone = (listOf(words.lowercase()) + gone).distinct(); keepGone(context, whose, gone); val address = model.catalog.past.forgetting(known); if (watchActs && address != null) scope.launch { model.acts.forgetSearch(address, model.catalog.past.page).onSuccess { model.catalog.past.forgot(words) }.onFailure { model.notice(it.message.orEmpty()) } } }
    val board = LocalSoftwareKeyboardController.current; val view = LocalView.current; val density = LocalDensity.current
    // Asked while the keyboard is still on its way: it comes up afterwards, for nobody. So it is watched for a moment.
    fun noKeys() { focusManager.clearFocus(); board?.hide(); scope.launch { val ime = android.view.WindowInsets.Type.ime(); var came = false; val until = SystemClock.uptimeMillis() + KEYS_LATE_MS
        while (!focused && SystemClock.uptimeMillis() < until) { val up = view.rootWindowInsets?.isVisible(ime) == true; if (came && !up) return@launch
            if (up) { came = true; view.windowInsetsController?.hide(ime); context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(view.windowToken, 0) }; delay(TYPING_MS) } } }
    fun ask(words: String) { val clean = words.trim(); if (clean.isEmpty()) return
        noKeys(); if (kind == Found.All || clean != asked) watchLinkOf(clean)?.takeIf { it !is WatchLink.Search && it != WatchLink.Home }?.let { WatchInbox.value = it; return }
        shortIn(clean)?.let { nav.openShort(WatchShort(it, "")); return }; val video = linkedVideo(clean); if (video != null) { model.play(WatchVideo(video, string(R.string.watch_video))); return }
        if (clean.lowercase() in gone) { gone = gone - clean.lowercase(); keepGone(context, whose, gone) }
        if (clean != asked) sift = SearchSift(); field.setTextAndPlaceCursorAtEnd(clean); asked = clean; if (!model.choices.on(WatchSwitch.Private)) { keep(listOf(clean) + recent); model.catalog.past.again(clean) } }
    LaunchedEffect(nav.seeks) { nav.seeks?.let { nav.seeks = null; ask(it) } }
    val voice = remember(context) { VoiceSearchController(context) }; DisposableEffect(voice) { onDispose { voice.close() } }; fun listen() = voice.start { ask(it) }
    val mayListen = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) listen() else voice.permissionDenied() }
    LaunchedEffect(voice.message, voice.listening) { voice.message?.takeIf { !voice.listening }?.let(model.notice) }
    val suggests = model.choices.on(WatchSwitch.Suggestions)
    LaunchedEffect(typed, focused, suggests) { if (!suggests || !focused || typed.isBlank() || typed == asked) offered = emptyList() else { delay(TYPING_MS); offered = model.catalog.suggestions(typed) } }
    // Earlier searches that go with the letters typed so far stand above the suggestions: at once those that are known, then what YouTube still has from before.
    LaunchedEffect(typed, focused, withTheirs) { if (!withTheirs || !focused || typed.isBlank() || typed == asked) fitting = emptyList() else { delay(TYPING_MS); fitting = model.catalog.past.matching(typed).map { it.words }.filter { it.lowercase() !in gone } } }
    val again = remember(before, fitting, typed) { earlierFor(typed, before, fitting) }
    val named = "search:${kind.filter.name}:${sift.params.orEmpty()}:${exact.orEmpty()}:$asked"; val around = model.catalog.places.around[named]
    val feed = if (asked.isEmpty()) null else remember(model, named) { val words = asked; val filter = kind.filter; val with = sift; val only = exact
        model.feed(named) { token -> model.catalog.search(words, filter, token, with, only).map { answer -> if (token == null) model.catalog.places.around[named] = answer.around; answer.page } } }
    LaunchedEffect(feed) { feed?.start() }
    val kept = model.kept(emptyList()) { searches(model.owner) }; val here = hereFor(asked, model); var allHere by remember(asked) { mutableStateOf(false) }
    // The keyboard put away with the back gesture leaves the cursor in the field: that is the end of typing as well.
    val ime = WindowInsets.ime; val keys by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }; var hadKeys by remember { mutableStateOf(false) }
    LaunchedEffect(keys) { if (hadKeys && !keys) focusManager.clearFocus(); hadKeys = keys }
    val list = rememberLazyListState(); feed?.let { LoadsMore(list, it) }; LaunchedEffect(asked, kind, sift) { list.scrollToItem(0) }
    TapAgain(nav, list) { runCatching { focus.requestFocus() } }
    // Nothing was asked yet: the field is ready to be typed in at once, as at YouTube.
    LaunchedEffect(Unit) { if (asked.isEmpty() && nav.seeks == null && !model.open) runCatching { focus.requestFocus() } }
    LaunchedEffect(model.video?.id) { val id = model.video?.id; if (id != null && asked.isNotEmpty() && !model.choices.on(WatchSwitch.Private) && feed?.page?.videos.orEmpty().any { it.id == id }) keepPicture(context, whose, asked, id, recent) }
    val typing = focused && typed.isNotBlank() && typed != asked; val hidden = model.kept(emptySet()) { hidden(model.owner) }; val results = feed != null && !typing && !(focused && typed.isBlank())
    val seen = LocalWatchPlaces.current; val preview = rememberPreview(model, list, model.open || !results || playsNow(model), rememberMovable(feed?.page?.videos))
    val sieve = model.choices.sieve(WatchIn.Search); val cameBack = remember(feed?.page, hidden, sieve) { feed?.page?.without(hidden)?.sifted(sieve)?.items.orEmpty() }
    val found = remember(cameBack, kind, if (kind == Found.Unseen) seen else null) { cameBack.filter { kind != Found.Unseen || it is WatchVideo && maxOf(seen[it.id] ?: 0, it.watched) == 0 } }
    CompositionLocalProvider(LocalPreview provides preview) { UnderBars(list, padding, WatchLook.bar + if (results) WatchLook.touch else RiffShell.none, stays = !results, bars = {
        Row(Modifier.fillMaxWidth().height(WatchLook.bar).padding(start = WatchLook.gap, end = WatchLook.badgePadV), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(WatchLook.seekField).clip(CircleShape).background(WatchLook.pill).padding(start = WatchLook.inset), verticalAlignment = Alignment.CenterVertically) { val name = string(R.string.watch_search_field)
                BasicTextField(field, Modifier.weight(1f).focusRequester(focus).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = name }.testTag("watch_field"), textStyle = WatchLook.name.copy(color = White, fontWeight = FontWeight.Normal), cursorBrush = SolidColor(WatchLook.accent), lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), onKeyboardAction = { ask(typed) }, decorator = { inner -> if (typed.isEmpty()) Text(if (voice.listening) voice.message ?: string(R.string.listening) else name, color = WatchLook.dim, style = WatchLook.name.copy(fontWeight = FontWeight.Normal), maxLines = 1); inner() })
                Pops(typed.isNotEmpty()) { Box(Modifier.requiredSize(WatchLook.touch).clickableRound(string(R.string.clear_search), "watch_field_clear") { field.clearText(); asked = ""; kind = Found.All; sift = SearchSift(); runCatching { focus.requestFocus() } }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Close, null, tint = White, modifier = Modifier.size(WatchLook.roundIcon)) } }
            }
            Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.voice_search), "watch_voice") { if (voice.listening) voice.cancel() else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen() else mayListen.launch(Manifest.permission.RECORD_AUDIO) }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(WatchLook.seekField).background(shade(if (voice.listening) WatchLook.accent else WatchLook.pill), CircleShape), contentAlignment = Alignment.Center) { Icon(WatchSigns.Mic, null, tint = if (voice.listening) WatchLook.onAccent else White, modifier = Modifier.size(WatchLook.roundIcon)) } }
            if (results) { WatchCast(model); WatchRound(WatchSigns.DotsUp, string(R.string.watch_options), "watch_search_more") { more = true } }
        }
        if (results) WatchChips(Found.entries, kind, "watch_filter", { string(it.label) }) { kind = it; sift = SearchSift() }
    }) { under -> @Composable fun Page() = LazyColumn(Modifier.fillMaxSize().comesIn(if (typing) "typing" else if (results) kind else "before", if (results) kind.ordinal else null) { with(density) { under.calculateTopPadding().toPx() } }.testTag("watch_search"), list, under) {
        if (typing) { items(again, { "e:$it" }) { Box(arrives()) { WordsRow(WatchSigns.Before, added(it, typed), it, null, onHold = if (it in before) ({ forgets = it }) else null, onAsk = { ask(it) }) { field.setTextAndPlaceCursorAtEnd("$it ") } } }
            items(offered.filter { one -> again.none { it.equals(one, ignoreCase = true) } }, { "o:$it" }) { Box(arrives()) { WordsRow(WatchSigns.Seek, added(it, typed), it, null, onAsk = { ask(it) }) { field.setTextAndPlaceCursorAtEnd("$it ") } } }; return@LazyColumn }
        if (!results || feed == null) {
            item("explore") { ExploreRow(nav) }
            if (kept.isNotEmpty()) { item("kept") { WatchHeading(string(R.string.watch_searches), "watch_searches", WatchSigns.BellRing) }
                items(kept, { "k:${it.id}" }) { one -> Row(Modifier.fillMaxWidth().then(arrives()).heightIn(min = WatchLook.touch).clickable(role = Role.Button) { uiHaptic(); if (one.fresh > 0) model.change { keep(model.owner, one.looked().thing()) }; ask(one.words); if (one.fresh > 0) sift = NEWEST }.padding(start = WatchLook.edge).testTag("watch_kept_search:${one.id}"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
                    Text(one.words, color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); if (one.fresh > 0) Text(quantity(R.plurals.watch_search_fresh, one.fresh), color = WatchLook.accent, style = WatchLook.small)
                    WatchRound(WatchSigns.Close, string(R.string.watch_remove_x, one.words), "watch_kept_search_drop:${one.id}") { model.keepSearch(one.words, false) } } } }
            if (withTheirs && model.catalog.past.missing) item("missing") { Row(Modifier.fillMaxWidth().then(arrives()).heightIn(min = WatchLook.touch).padding(start = WatchLook.edge, end = WatchLook.badgePadV), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
                Text(string(R.string.watch_searches_missing), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.weight(1f).testTag("watch_searches_missing")); Blue(string(R.string.watch_searches_again), "watch_searches_again") { model.asksSearched(again = true) } } }
            if (before.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_search_empty), Modifier.padding(horizontal = WatchLook.edge)) }
            else { val stills = wordPictures(context, whose); itemsIndexed(before, { _, it -> "r:$it" }) { i, words -> Box(arrives().then(if (i == 0) Modifier.testTag("watch_recent") else Modifier)) { WordsRow(WatchSigns.Before, AnnotatedString(words), words, stills[words], onHold = { forgets = words }, onAsk = { ask(words) }) { field.setTextAndPlaceCursorAtEnd("$words ") } } } }
            return@LazyColumn
        }
        around?.help?.forEachIndexed { at, panel -> item("help:$at") { HelpCard(panel, model) } }
        around?.correction?.let { fix -> item("correction") { CorrectionPart(fix, ::ask) { exact = it } } }
        if (kind == Found.All && !sift.any) around?.card?.let { card -> item("card") { Box(arrives()) { SearchCardPart(card, model, nav, onMenu, ::ask) } } }
        if (kind == Found.All && !sift.any) { item("server") { WatchServerFound(asked, nav) }; hereRows(here, allHere, model, onMenu) { allHere = true } }
        if (watchFirst(feed)) return@LazyColumn
        val shorts = found.filterIsInstance<WatchShort>()
        if (found.isEmpty() && (around?.card == null || kind != Found.All || sift.any)) item("empty") { ContentEmpty(string(R.string.watch_search_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
        if (kind == Found.Shorts) { shortsWall("found", found.mapNotNull { when (it) { is WatchShort -> it; is WatchVideo -> WatchShort(it.id, it.title, it.views, it.channelId); else -> null } }.distinctBy { it.id }, onMenu, nav::openShort); watchTail(feed); return@LazyColumn }
        // Who stands on the card stands not below it as well.
        val rest = found.filter { it !is WatchShort && !(it is WatchChannel && kind == Found.All && !sift.any && it.id == around?.card?.channel?.id) }; val first = if (shorts.isEmpty()) rest.size else minOf(SHORTS_AFTER, rest.size)
        fun part(some: List<WatchItem>) = items(some, { it.key }, { if (it is WatchVideo) "card" else it::class }) { Box(arrives()) { WatchAny(it, model, nav, onMenu) } }
        part(rest.take(first))
        if (shorts.isNotEmpty()) item("shorts") { WatchHeading(string(R.string.watch_shorts), "watch_search_shorts", WatchSigns.ShortsOn) { kind = Found.Shorts }
            LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), modifier = Modifier.padding(bottom = WatchLook.under)) { items(shorts, { it.key }) { WatchShortCard(it, onMenu = onMenu, onOpen = nav::openShort) } } }
        if (kind == Found.All && !sift.any && !around?.refine.isNullOrEmpty()) item("refine") { SearchRefined(around!!.refine, model, nav, ::ask) }
        part(rest.drop(first)); watchTail(feed)
    }
        // Only what was found can be asked for again; over the field's words there is nothing to pull.
        if (results && feed != null) WatchRefresh(feed.loading, { feed.start(again = true) }, under) { Page() } else Page()
    } }
    if (more) WatchFloatingMenu(string(R.string.watch_options), { more = false }) { close -> WatchMenuRow(null, string(R.string.watch_filters), "watch_search_filters") { close(); sifting = true }
        val told = kept.any { it.id == asked.lowercase() }; WatchMenuRow(if (told) WatchSigns.BellOff else WatchSigns.Bell, string(if (told) R.string.watch_search_untell else R.string.watch_search_tell), "watch_search_keep") { close(); model.keepSearch(asked, !told) } }
    if (sifting) SiftWindow(sift, { sifting = false }) { sifting = false; kind = Found.All; sift = it }
    forgets?.let { words -> WatchFloatingMenu(words, { forgets = null }) { close -> WatchMenuRow(WatchSigns.Close, string(R.string.watch_remove_x, words), "watch_forget:$words") { close(); forget(words) } } }
}
private const val TYPING_MS = 180L; private const val SHORTS_AFTER = 3
private const val KEYS_LATE_MS = 3_000L
/** Words that can be asked again; the arrow puts them into the field instead. */
@Composable private fun WordsRow(icon: ImageVector, shown: AnnotatedString, words: String, picture: String?, onHold: (() -> Unit)? = null, onAsk: () -> Unit, onUse: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).combinedClickable(role = Role.Button, onLongClick = onHold?.let { hold -> { uiHaptic(HapticCue.Peek); hold() } }) { uiHaptic(); onAsk() }.padding(start = WatchLook.edge).testTag("watch_words:$words"), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)); Text(shown, color = White, style = WatchLook.name, fontWeight = FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = WatchLook.menuIcon, end = WatchLook.gap, top = WatchLook.headingTop, bottom = WatchLook.headingTop))
    if (picture != null) WatchStill(picture, Modifier.width(WatchLook.wordsPicture).aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.headingTop)), large = false)
    Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.watch_use_words), "watch_use:$words") { uiHaptic(); onUse() }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Use, null, tint = White, modifier = Modifier.size(WatchLook.roundIcon)) } }
