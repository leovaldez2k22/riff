package com.musicglass.personal.watch

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.R
import com.musicglass.personal.hapticClick
import com.musicglass.personal.httpsAddressOn
import com.musicglass.personal.string
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

/*
 * Films and games: things with an upright picture, which YouTube keeps to itself. A game is played on its own page
 * ([WatchGameScreen]); a film is protected, so Riff offers its trailer and the way to YouTube's page.
 */

@Composable internal fun postersAcross(): Int = (LocalConfiguration.current.screenWidthDp / WatchLook.POSTER_EVERY).coerceIn(3, 8)
/** Under a name they stand in a row to push along; the main list fills the page. */
internal fun LazyListScope.posters(at: Int, title: String, all: List<WatchPlaylist>, across: Int, model: WatchModel, nav: WatchNav, onAll: (() -> Unit)?) {
    if (title.isNotEmpty()) { item("shelf:$at") { WatchHeading(title, "watch_shelf", onAll = onAll)
        LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), modifier = Modifier.padding(bottom = WatchLook.under)) { items(all, { it.key }) { UprightCard(it, model, nav, Modifier.width(WatchLook.poster)) } } }; return }
    items(all.chunked(across), { "posters:${it.first().key}" }, { "posters" }) { row -> Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.inset), Arrangement.spacedBy(WatchLook.badgeEdge)) {
        row.forEach { UprightCard(it, model, nav, Modifier.weight(1f)) }; repeat(across - row.size) { Box(Modifier.weight(1f)) } } }
}
private const val POSTER_SHAPE = .7f

/** The upright picture of a film or a game, its name and what is known of it. */
@Composable private fun UprightCard(one: WatchPlaylist, model: WatchModel, nav: WatchNav, modifier: Modifier) { var asks by remember(one.id) { mutableStateOf(false) }
    Column(modifier.clickable(role = Role.Button, onClick = hapticClick { if (one.id.startsWith(GAME_ID)) nav.open(gameRoute(one)) else asks = true }).semantics(mergeDescendants = true) { contentDescription = listOf(one.title, one.channel, one.count).filter { it.isNotBlank() }.joinToString(", ") }.testTag("watch_upright:${one.id}")) {
        Box(Modifier.fillMaxWidth().aspectRatio(POSTER_SHAPE).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.slot)) { if (one.picture != null) AsyncImage(one.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Text(one.title, color = White, style = WatchLook.button, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = WatchLook.gap))
        one.count.ifBlank { one.channel }.takeIf { it.isNotBlank() }?.let { Text(it, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    if (asks) FilmPanel(one, model) { asks = false }
}
private fun gameRoute(one: WatchPlaylist) = WatchRoute.More(WatchPageKind.Game, one.id.removePrefix(GAME_ID), one.title)

/** A hashtag, a film or a game that stands among other things. */
@Composable internal fun SpecialRow(one: WatchPlaylist, model: WatchModel, nav: WatchNav) { var asks by remember(one.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button, onClick = hapticClick { when {
        one.id.startsWith(HASHTAG_ID) -> hashtagRoute(one.id.removePrefix(HASHTAG_ID))?.let(nav::open); one.id.startsWith(GAME_ID) -> nav.open(gameRoute(one)); else -> asks = true } }).padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeRise).testTag("watch_special:${one.id}"), Arrangement.spacedBy(WatchLook.chipEdge), Alignment.CenterVertically) {
        Box(Modifier.width(WatchLook.face).then(if (one.upright) Modifier.aspectRatio(POSTER_SHAPE) else Modifier.aspectRatio(1f)).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.pill), contentAlignment = Alignment.Center) {
            if (one.picture != null) AsyncImage(one.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Text(one.title.take(1), color = White, style = WatchLook.title) }
        Column(Modifier.weight(1f)) { Text(one.title, color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis); listOf(one.channel, one.count).filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotEmpty() }?.let { Text(it, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    }
    if (asks) FilmPanel(one, model) { asks = false }
}

/** What can be done with a film here, and what cannot. */
@Composable private fun FilmPanel(film: WatchPlaylist, model: WatchModel, onClose: () -> Unit) = WatchPanel(onClose) { val context = LocalContext.current; val scope = rememberCoroutineScope(); val id = film.id.removePrefix(FILM_ID); var looks by remember { mutableStateOf(false) }
    Text(film.title, color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.card).semantics { heading() }.testTag("watch_film_title"))
    listOf(film.channel, film.count).filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotEmpty() }?.let { Text(it, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.card)) }
    Text(string(R.string.watch_film_help), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
    WatchMenuRow(WatchSigns.Play, string(if (looks) R.string.watch_film_looks else R.string.watch_film_trailer), "watch_film_trailer") { if (!looks) { looks = true; scope.launch { val found = model.catalog.trailer(id, film.title); looks = false
        found.fold({ if (it == null) model.notice(string(R.string.watch_film_no_trailer)) else { onClose(); model.play(it) } }, { model.notice(it.message.orEmpty()) }) } } }
    WatchMenuRow(WatchSigns.Open, string(R.string.watch_places_on_youtube), "watch_film_open") { if (!openAtYouTube(context, "https://www.youtube.com/watch?v=$id")) model.notice(string(R.string.watch_places_on_youtube_none)); onClose() }
    Box(Modifier.padding(WatchLook.gap))
}

/** The trailer YouTube names for a film, in either of the two places seen so far. */
internal fun readTrailer(root: JsonElement?): List<String> = listOfNotNull((root.first("trailerVideoId").string ?: root.first("playerLegacyDesktopYpcTrailerRenderer").first("videoId").string)?.takeIf { isVideoId(it) })
/** Among what a search for a trailer found: one that calls itself so, speaks of the film and is as short as trailers are. */
internal fun trailerAmong(found: List<WatchVideo>, title: String): WatchVideo? = found.firstOrNull { one -> !one.live && one.seconds in 1..TRAILER_LONGEST && one.title.holds("trailer") && title.split(' ').filter { it.length > 2 }.all { one.title.contains(it, ignoreCase = true) } }
private const val TRAILER_LONGEST = 360
/** The trailer of a film; null when there is none that is surely its own. */
private suspend fun WatchCatalog.trailer(id: String, title: String): Result<WatchVideo?> {
    from("player", ::readTrailer) { put("videoId", id) }.getOrNull()?.firstOrNull()?.let { placeLog { "trailer told" }; return Result.success(WatchVideo(it, title)) }
    return search("$title official trailer", WatchFilter.Videos).map { trailerAmong(it.page.videos, title) }.onSuccess { found -> placeLog { "trailer sought found=${found != null}" } }
}

private const val YOUTUBE_APP = "com.google.android.youtube"
/** A page of YouTube outside Riff: in YouTube's own app, or else in the browser. An ordinary link would come straight back here. False when the phone has neither. */
internal fun openAtYouTube(context: Context, url: String): Boolean { val page: Uri = httpsAddressOn(url, listOf("youtube.com")) ?: return false
    return listOf(Intent(Intent.ACTION_VIEW, page).setPackage(YOUTUBE_APP), Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER).setData(page)).any { asked ->
        try { context.startActivity(asked.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false } } }
