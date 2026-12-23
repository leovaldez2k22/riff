package com.musicglass.personal.watch

import com.musicglass.personal.GlassRole
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.hapticClick
import com.musicglass.personal.jellyfin.JellyfinAccounts
import com.musicglass.personal.jellyfin.JellyfinException
import com.musicglass.personal.jellyfin.JellyfinField
import com.musicglass.personal.jellyfin.JellyfinFilm
import com.musicglass.personal.jellyfin.JellyfinId
import com.musicglass.personal.jellyfin.JellyfinKind
import com.musicglass.personal.jellyfin.JellyfinPage
import com.musicglass.personal.jellyfin.JellyfinParts
import com.musicglass.personal.jellyfin.JellyfinSeason
import com.musicglass.personal.jellyfin.JellyfinVideos
import com.musicglass.personal.jellyfin.asFilm
import com.musicglass.personal.jellyfin.keptPlace
import com.musicglass.personal.jellyfin.rememberFound
import com.musicglass.personal.jellyfin.toKeep
import com.musicglass.personal.keep.KeepAction
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.KeepSum
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.keep.kept
import com.musicglass.personal.keep.said
import com.musicglass.personal.string
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The films and series of the server in use, or null while none is signed in to. */
@Composable internal fun serverVideos(): JellyfinVideos? { val context = LocalContext.current; val account = remember(context) { JellyfinAccounts.get(context) }.active?.takeIf { it.token != null } ?: return null
    return remember(account) { JellyfinVideos(JellyfinAccounts.api(context), account) } }

/** A film or an episode as Watch shows and plays it. */
internal fun JellyfinFilm.asVideo() = WatchVideo(id, title, channel = listOf(series, episodeWords()).filter(String::isNotBlank).joinToString(" · "), views = if (series.isEmpty()) year else "", seconds = seconds, watched = part)
internal fun JellyfinFilm.episodeWords() = if (kind == JellyfinKind.Episode && episode != null) (if (season != null) string(R.string.jf_episode_x, season, episode) else string(R.string.jf_episode_only, episode)) else ""
/** Where the user left it, from the server: asked when it starts, so another device's place counts. 0 when it does not say. */
internal suspend fun serverPlace(context: Context, id: String): Long = withContext(Dispatchers.IO) { runCatching {
    val at = JellyfinId.of(id)!!; val account = JellyfinAccounts.get(context).all.first { it.key == at.server }
    JellyfinVideos(JellyfinAccounts.api(context), account).one(at.item).placeMs }.getOrNull() } ?: keptPlace(context, id)

/** The parts of a film the server marks; none when it does not answer. */
internal suspend fun serverParts(context: Context, id: String): List<VideoPart> = withContext(Dispatchers.IO) {
    val at = JellyfinId.of(id); val account = JellyfinAccounts.get(context).all.firstOrNull { it.key == at?.server }
    if (at == null || account == null) emptyList() else try { JellyfinVideos(JellyfinAccounts.api(context), account).parts(at.item) } catch (_: JellyfinException) { emptyList() } }

/** "From your Jellyfin", in Watch's search over what YouTube found. Nothing at all where the server has nothing. */
@Composable internal fun WatchServerFound(words: String, nav: WatchNav) { val videos = serverVideos() ?: return
    val found = rememberFound(videos, words, videos::find).orEmpty(); if (found.isEmpty()) return
    Column { WatchHeading(string(R.string.jf_from), "watch_search_server") { nav.open(WatchRoute.Server("find", "", words)) }
        LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), modifier = Modifier.padding(bottom = WatchLook.under)) {
            items(found, { it.id }) { film -> Poster(film, Modifier.width(WatchLook.poster)) { nav.openServer(film) } } } } }

private fun facts(film: JellyfinFilm) = listOf(film.year, if (film.kind == JellyfinKind.Series || film.seconds <= 0) "" else clock(film.seconds), film.rating, if (film.score.isEmpty()) "" else "★ ${film.score}").filter(String::isNotEmpty).joinToString(" · ")
private fun item(id: String) = JellyfinId.of(id)?.item.orEmpty()

@Composable internal fun WatchServerScreen(route: WatchRoute.Server, model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val videos = serverVideos()
    if (videos == null) { WatchGround(null) { LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) { item("top") { WatchTop(string(R.string.jf_name), "watch_server_title", nav::back) }; item("none") { ContentEmpty(string(R.string.jf_signed_out), Modifier.padding(horizontal = WatchLook.edge)) } } }; return }
    when (route.kind) {
        "films" -> Posters(JellyfinKind.Film, videos, nav, padding); "series" -> Posters(JellyfinKind.Series, videos, nav, padding)
        "tv" -> WatchTvPage(model, nav, padding); "together" -> WatchTogetherPage(model, nav, padding); "channel" -> WatchChannelPage(route, model, nav, padding); "videos" -> Posters(JellyfinKind.Video, videos, nav, padding)
        "film" -> OneFilm(route, videos, model, nav, padding); "show" -> OneSeries(route, videos, model, nav, padding)
        else -> Shelves(videos, model, nav, padding, if (route.kind == "find") route.title else "")
    }
}

internal fun WatchNav.openServer(film: JellyfinFilm) = open(WatchRoute.Server(if (film.kind == JellyfinKind.Series) "show" else "film", film.id, film.title))
/** An episode plays with the ones after it; a film by itself. */
private suspend fun playFrom(film: JellyfinFilm, videos: JellyfinVideos, model: WatchModel) {
    val series = film.seriesId
    if (film.kind != JellyfinKind.Episode || series == null) { model.play(film.asVideo()); return }
    val all = withContext(Dispatchers.IO) { runCatching { videos.episodes(series) }.getOrDefault(emptyList()) }.map { it.asVideo() }
    if (all.any { it.id == film.id }) model.playLine(all, film.asVideo()) else model.play(film.asVideo())
}

@Composable private fun Shelves(videos: JellyfinVideos, model: WatchModel, nav: WatchNav, padding: PaddingValues, first: String) {
    val scope = rememberCoroutineScope(); var words by rememberSaveable { mutableStateOf(first) }; val clean = words.trim()
    val found = remember(videos, clean) { JellyfinParts { videos.find(clean).let { JellyfinPage(it, 0) } } }; LaunchedEffect(found) { if (clean.isNotEmpty() && found.items == null) { delay(FIND_MS); found.more() } }; val across = across()
    fun shelf(load: () -> List<JellyfinFilm>) = JellyfinParts { load().let { JellyfinPage(it, 0) } }
    // Made anew when a video is closed: what was watched moves in the first two.
    val going = remember(videos, model.open) { shelf(videos::resume) }; val next = remember(videos, model.open) { shelf(videos::nextUp) }
    val films = remember(videos) { shelf { videos.all(JellyfinKind.Film, limit = SHELF, newest = true).items } }; val series = remember(videos) { shelf { videos.all(JellyfinKind.Series, limit = SHELF, newest = true).items } }
    val others = remember(videos) { shelf { videos.all(JellyfinKind.Video, limit = SHELF, newest = true).items } }; val tv = rememberChannels(serverTv())
    val all = listOf(going, next, films, series, others); all.forEach { one -> LaunchedEffect(one) { if (one.items == null) one.more() } }
    LaunchedEffect(model.told) { if (model.told > 0) { going.again(); next.again() } }
    val kept = kept(); val mine = remember(kept) { kept.values.filter { it.film && it.state == KeepState.Done && com.musicglass.personal.ownServer(it.id) }.sortedWith(compareBy({ it.by }, { it.order }, { it.title })).map { it.asFilm() } }
    var picture by rememberSaveable { mutableStateOf<String?>(null) }; (going.items?.firstOrNull() ?: films.items?.firstOrNull())?.let { picture = watchPicture(it.id, large = false) }
    WatchGround(picture) { LazyColumn(Modifier.fillMaxSize().testTag("watch_server"), contentPadding = padding) {
        item("top") { WatchTop(string(R.string.jf_name), "watch_server_title", nav::back) { WatchRound(Icons.Rounded.Groups, string(R.string.jf_together), "server_together") { nav.open(WatchRoute.Server("together")) } } }
        item("together") { TogetherLine(model) { nav.open(WatchRoute.Server("together")) } }
        item("field") { JellyfinField(words, string(R.string.jf_search), "server_field", Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.badgeEdge)) { words = it } }
        if (clean.isNotEmpty()) { wall(found.items.orEmpty(), across, nav); end(found, R.string.jf_no_match) { scope.launch { found.more() } }; return@LazyColumn }
        fun wide(name: Int, tag: String, list: JellyfinParts<JellyfinFilm>) { val found = list.items.orEmpty(); if (found.isEmpty()) return
            item(tag) { WatchHeading(string(name), tag); LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), modifier = Modifier.padding(bottom = WatchLook.badgeEdge)) {
                items(found, { it.id }) { film -> WatchContinueCard(film.asVideo(), { scope.launch { playFrom(film, videos, model) } }, { nav.openServer(film) }) } } } }
        wide(R.string.jf_continue, "server_continue", going); wide(R.string.jf_next_up, "server_next", next); tvShelf(tv?.items.orEmpty(), model, nav)
        if (mine.isNotEmpty()) item("server_kept") { WatchHeading(string(R.string.keep_done), "server_kept"); LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), modifier = Modifier.padding(bottom = WatchLook.badgeEdge)) {
            items(mine, { it.id }) { film -> WatchContinueCard(film.asVideo(), { scope.launch { playFrom(film, videos, model) } }, { nav.openServer(film) }) } } }
        fun tall(name: Int, tag: String, list: JellyfinParts<JellyfinFilm>, kind: String) { val found = list.items.orEmpty(); if (found.isEmpty()) return
            item(tag) { WatchHeading(string(name), tag) { nav.open(WatchRoute.Server(kind)) }; LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), modifier = Modifier.padding(bottom = WatchLook.under)) {
                items(found, { it.id }) { film -> Poster(film, Modifier.width(WatchLook.poster)) { nav.openServer(film) } } } } }
        tall(R.string.jf_films, "server_films", films, "films"); tall(R.string.jf_series, "server_series", series, "series"); tall(R.string.jf_videos, "server_videos", others, "videos")
        val trouble = all.firstNotNullOfOrNull { it.trouble }
        if (trouble != null) item("trouble") { ContentProblem(string(trouble), { scope.launch { all.filter { it.items == null }.forEach { it.more() } } }, Modifier.padding(horizontal = WatchLook.edge)) }
        else if (all.any { it.items == null }) item("waiting") { WatchRowsWaiting(3) }
        else if (all.all { it.items.orEmpty().isEmpty() } && tv?.items.isNullOrEmpty()) item("empty") { ContentEmpty(string(R.string.jf_no_videos), Modifier.padding(horizontal = WatchLook.edge)) }
        // Photos and books stand here, but do not open yet (owner, 23 December).
        item("later") { Row(Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge).alpha(.45f), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) { Later(Icons.Rounded.PhotoLibrary, R.string.jf_photos, "server_photos"); Later(Icons.AutoMirrored.Rounded.MenuBook, R.string.jf_books, "server_books") } }
    } }
}
@Composable private fun RowScope.Later(icon: ImageVector, name: Int, tag: String) = Row(Modifier.weight(1f).watchGlass(WatchLook.rowCorner, GlassRole.Card).padding(WatchLook.badgeEdge).semantics(mergeDescendants = true) { disabled() }.testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
    Icon(icon, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)); Column { Text(string(name), color = White, style = WatchLook.name); Text(string(R.string.jf_later), color = White, style = WatchLook.small) } }
private const val SHELF = 20; private const val FIND_MS = 250L

/** A film's upright picture, or its name where it has none. */
@Composable private fun Poster(film: JellyfinFilm, modifier: Modifier, onOpen: () -> Unit) {
    var none by remember(film.id) { mutableStateOf(false) }
    Column(modifier.clickable(role = Role.Button, onClick = hapticClick(onOpen)).semantics(mergeDescendants = true) { contentDescription = listOf(film.title, film.year).filter(String::isNotEmpty).joinToString(", ") }.testTag("server_film")) {
        Box(Modifier.fillMaxWidth().aspectRatio(TALL).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.slot), contentAlignment = Alignment.Center) {
            if (none) Text(film.title, color = WatchLook.dim, style = WatchLook.button, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(WatchLook.gap))
            else AsyncImage(watchPicture(film.id, large = false), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { none = true })
            if (film.part in 1..99) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(WatchLook.line).background(Color.White.copy(alpha = .3f))) { Box(Modifier.fillMaxWidth(film.part / 100f).height(WatchLook.line).background(WatchLook.accent)) }
        }
        Text(film.title, color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = WatchLook.gap))
        Text(film.year, color = WatchLook.dim, style = WatchLook.small, maxLines = 1)
    }
}
private const val TALL = 2f / 3f

@Composable private fun across() = (LocalConfiguration.current.screenWidthDp / WatchLook.POSTER_EVERY).coerceIn(3, 8)
private fun LazyListScope.wall(films: List<JellyfinFilm>, across: Int, nav: WatchNav) =
    items(films.chunked(across), { it.first().id }) { row -> Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
            row.forEach { film -> Poster(film, Modifier.weight(1f)) { nav.openServer(film) } }; repeat(across - row.size) { Spacer(Modifier.weight(1f)) } } }

@Composable private fun Posters(kind: JellyfinKind, videos: JellyfinVideos, nav: WatchNav, padding: PaddingValues) {
    val list = remember(videos, kind) { JellyfinParts { videos.all(kind, it) } }; val scope = rememberCoroutineScope(); LaunchedEffect(list) { if (list.items == null) list.more() }
    val across = across()
    WatchGround(null) { LazyColumn(Modifier.fillMaxSize().testTag("watch_server_wall"), contentPadding = padding) {
        item("top") { WatchTop(string(when (kind) { JellyfinKind.Film -> R.string.jf_films; JellyfinKind.Series -> R.string.jf_series; else -> R.string.jf_videos }), "watch_server_title", nav::back) }
        wall(list.items.orEmpty(), across, nav)
        end(list) { scope.launch { list.more() } }
    } }
}
private fun LazyListScope.end(list: JellyfinParts<*>, none: Int = R.string.jf_no_videos, more: () -> Unit) { val trouble = list.trouble
    when { trouble != null -> item("state") { ContentProblem(string(trouble), more, Modifier.padding(horizontal = WatchLook.edge)) }
        list.items == null -> item("state") { WatchRowsWaiting() }
        list.items!!.isEmpty() && list.whole -> item("state") { ContentEmpty(string(none), Modifier.padding(horizontal = WatchLook.edge)) }
        !list.whole -> item("more") { LaunchedEffect(list.items!!.size) { more() }; Box(Modifier.height(WatchLook.touch)) } }
}

/** The wide picture with the name on it, then what is known of it. */
@Composable private fun Top(film: JellyfinFilm?, title: String, id: String, nav: WatchNav, buttons: @Composable () -> Unit) = Column(Modifier.fillMaxWidth()) {
    Box(Modifier.fillMaxWidth().aspectRatio(WIDE)) {
        WatchStill(id, Modifier.fillMaxSize()); Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to WatchLook.ground.copy(alpha = .35f), .4f to Color.Transparent, 1f to WatchLook.ground)))
        WatchTop("", "watch_server_bar", nav::back)
    }
    Text(title, color = White, style = WatchLook.title, modifier = Modifier.padding(horizontal = WatchLook.edge).semantics { heading() }.testTag("watch_server_title"))
    if (film == null) return@Column
    listOf(facts(film), film.genres).filter(String::isNotEmpty).forEach { Text(it, color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge)) }
    buttons()
    if (film.overview.isNotEmpty()) { var whole by remember(film.id) { mutableStateOf(false) }
        Text(film.overview, color = White.copy(alpha = .86f), style = WatchLook.body, maxLines = if (whole) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { whole = !whole }.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap)) }
}
@Composable private fun Press(icon: ImageVector, words: String, strong: Boolean, tag: String, onClick: () -> Unit) { val ink = if (strong) WatchLook.onChosen else White
    Row(Modifier.heightIn(min = WatchLook.touch).then(if (strong) Modifier.clip(CircleShape).background(WatchLook.chosen) else Modifier.watchGlass()).clickable(role = Role.Button, onClick = hapticClick(onClick)).padding(horizontal = WatchLook.edge).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(WatchLook.menuIcon)); Text(words, color = ink, style = WatchLook.name, maxLines = 1) } }
@Composable internal fun ServerPress(words: String, onClick: () -> Unit) = Press(Icons.Rounded.PlayArrow, words, true, "server_play", onClick)
@Composable private fun PlayRow(film: JellyfinFilm, onPlay: () -> Unit, onAgain: () -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
    Press(Icons.Rounded.PlayArrow, if (film.placeMs > 0) string(R.string.jf_go_on_at, clock((film.placeMs / 1000).toInt())) else string(R.string.play), true, "server_play", onPlay)
    KeepPress(film)
    if (film.placeMs > 0) Press(Icons.Rounded.Replay, string(R.string.jf_from_start), false, "server_again", onAgain) }

@Composable private fun KeepPress(film: JellyfinFilm) { val context = LocalContext.current; val ids = listOf(film.id)
    KeepAction(film.title, ids, KeepSum.of(ids, kept()), { Keeping.add(context, listOf(film.toKeep())) }) { icon, words, tag, onClick -> Press(icon, words, false, tag, onClick) } }
/** Why a film is not here, under its buttons. */
@Composable private fun KeepWhy(film: JellyfinFilm) { KeepSum.of(listOf(film.id), kept()).trouble?.let { Text(string(it.said()), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge)) } }

@Composable private fun OneFilm(route: WatchRoute.Server, videos: JellyfinVideos, model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val scope = rememberCoroutineScope(); val one = remember(videos, route, model.open) { JellyfinParts { JellyfinPage(listOf(videos.one(item(route.id))), 0) } }; LaunchedEffect(one) { if (one.items == null) one.more() }
    var kept by remember(route) { mutableStateOf<JellyfinFilm?>(null) }; one.items?.firstOrNull()?.let { kept = it }; val here = kept()[route.id]; val film = (kept ?: here?.takeIf { one.trouble != null }?.asFilm())?.let { known -> model.left[known.id]?.let { known.copy(placeMs = it) } ?: known }
    LaunchedEffect(model.told) { if (model.told > 0) { one.again(); model.left.remove(route.id) } }
    WatchGround(watchPicture(route.id, large = false)) { LazyColumn(Modifier.fillMaxSize().testTag("watch_server_film"), contentPadding = padding) {
        item("top") { Top(film, film?.title ?: route.title, route.id, nav) { if (film != null) { if (film.series.isNotEmpty()) Text(film.asVideo().channel, color = WatchLook.accent, style = WatchLook.body, modifier = Modifier.clickable(role = Role.Button) { film.seriesId?.let { id -> nav.open(WatchRoute.Server("show", film.id.substringBeforeLast(':') + ":$id", film.series)) } }.padding(horizontal = WatchLook.edge))
            PlayRow(film, { scope.launch { playFrom(film, videos, model) } }) { model.play(film.asVideo(), 1) }; KeepWhy(film) } } }
        if (film == null) end(one) { scope.launch { one.more() } }
    } }
}

@Composable private fun OneSeries(route: WatchRoute.Server, videos: JellyfinVideos, model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val scope = rememberCoroutineScope(); val id = item(route.id)
    val one = remember(videos, route) { JellyfinParts { JellyfinPage(listOf(videos.one(id)), 0) } }; val seasons = remember(videos, route) { JellyfinParts { videos.seasons(id).let { JellyfinPage(it, 0) } } }
    LaunchedEffect(one) { if (one.items == null) one.more() }; LaunchedEffect(seasons) { if (seasons.items == null) seasons.more() }
    var chosen by rememberSaveable(route.id) { mutableStateOf<String?>(null) }; val season: JellyfinSeason? = seasons.items?.let { all -> all.firstOrNull { it.id == chosen } ?: all.firstOrNull() }
    val episodes = remember(videos, season, model.open) { JellyfinParts { videos.episodes(id, season?.id).let { JellyfinPage(it, 0) } } }; LaunchedEffect(episodes, season) { if (season != null && episodes.items == null) episodes.more() }
    var kept by remember(season) { mutableStateOf<List<JellyfinFilm>>(emptyList()) }; episodes.items?.let { kept = it }
    WatchGround(watchPicture(route.id, large = false)) { LazyColumn(Modifier.fillMaxSize().testTag("watch_server_show"), contentPadding = padding) {
        item("top") { Top(one.items?.firstOrNull(), one.items?.firstOrNull()?.title ?: route.title, route.id, nav) {
            if (kept.isNotEmpty()) Row(Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge)) { val context = LocalContext.current; val ids = kept.map { it.id }
                KeepAction(season?.name ?: route.title, ids, KeepSum.of(ids, kept()), { Keeping.add(context, kept.map { it.toKeep() }) }) { icon, words, tag, onClick -> Press(icon, words, false, tag, onClick) } } } }
        val all = seasons.items.orEmpty(); if (all.size > 1 && season != null) item("seasons") { WatchChips(all, season, "server_season", { it.name }) { chosen = it.id } }
        items(kept, { it.id }) { film -> Episode(film, { model.playLine(kept.map { it.asVideo() }, film.asVideo()) }) { nav.openServer(film) } }
        if (kept.isEmpty()) { if (seasons.trouble != null) end(seasons) { scope.launch { seasons.more() } } else if (seasons.items?.isEmpty() == true) item("state") { ContentEmpty(string(R.string.jf_no_videos), Modifier.padding(horizontal = WatchLook.edge)) } else end(episodes) { scope.launch { episodes.more() } } }
    } }
}
@Composable private fun Episode(film: JellyfinFilm, onPlay: () -> Unit, onMore: () -> Unit) = Column { WatchRow(film.asVideo().copy(channel = film.episodeWords()), { onPlay() }, { onMore() })
    if (film.overview.isNotEmpty()) Text(film.overview, color = WatchLook.dim, style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap)) }

/** Under the picture while a film or an episode of the server plays: what it is, and the episodes after it. */
internal fun LazyListScope.serverBelow(film: JellyfinFilm?, line: List<WatchVideo>, now: WatchVideo, model: WatchModel, onPlay: (WatchVideo) -> Unit) {
    if (!now.live) item("server_together") { TogetherLine(model, null) }
    item("server_about") { Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge)) {
        Text(now.title, color = White, style = WatchLook.page, modifier = Modifier.semantics { heading() }.testTag("watch_title"))
        listOf(now.channel, film?.let(::facts).orEmpty(), film?.genres.orEmpty()).filter(String::isNotEmpty).forEach { Text(it, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(top = WatchLook.badgePadV)) }
        if (!film?.overview.isNullOrEmpty()) Text(film!!.overview, color = White.copy(alpha = .86f), style = WatchLook.body, modifier = Modifier.padding(top = WatchLook.gap)) } }
    if (now.live) { item("server_guide") { ChannelGuide(now.id, model, most = 12) }; return }
    val after = line.drop(line.indexOfFirst { it.id == now.id } + 1)
    if (after.isNotEmpty()) { item("server_after") { WatchHeading(string(R.string.watch_up_next), "watch_up_next") }; items(after, { it.id }) { WatchRow(it, onPlay, onPlay) } }
}
