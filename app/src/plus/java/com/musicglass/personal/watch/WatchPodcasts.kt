package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.musicglass.personal.AppContainer
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.EpisodePlace
import com.musicglass.personal.R
import com.musicglass.personal.string
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * A podcast is one thing for both sides: an episode that was begun in Listen goes on in Watch where it was, and the other way round. Neither
 * writes into what the other keeps; whoever starts one looks at both and takes the later.
 */

/** Where an episode goes on: at the place that was left last. [heard] is Listen's, [seen] Watch's with the time it was written. */
internal fun laterPlace(heard: EpisodePlace?, seen: WatchPlace?): Long = when {
    heard == null -> seen?.takeUnless { it.finished }?.placeMs ?: 0L
    seen == null || heard.heardAt > seen.at -> heard.resumeMs
    else -> if (seen.finished) 0L else seen.placeMs
}
/** Where [id] goes on in Watch. Not on the main thread. */
internal fun sharedPlace(context: Context, store: WatchStore, owner: String, id: String): Long =
    laterPlace(runCatching { AppContainer.get(context).episodePlaces.read(owner)[id] }.getOrNull(), store.placeAt(owner, id))
/** For Listen: where Watch left it and when, if it was the last to play it. */
internal fun placeForListen(context: Context, owner: String, id: String, heardAt: Long): Long? = WatchStore.get(context).placeAt(owner, id)?.takeIf { it.at > heardAt }?.let { if (it.finished) 0L else it.placeMs }

/** An episode as a video of Watch; how much of it was heard is drawn along its picture. */
internal fun EpisodePlace.asVideo() = WatchVideo(id, title, show, seconds = (lengthMs / 1000).toInt(), watched = (part * 100).toInt())
/** The list YouTube has a show under; YouTube Music puts letters of its own before it. */
internal fun showList(id: String?): String? = id?.takeIf { it.startsWith("MPSP") }?.removePrefix("MPSP")?.takeIf { it.isNotBlank() }

/** Every episode that was begun and not finished, on whichever side, and the shows they are of. */
@Composable internal fun WatchPodcastsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val context = LocalContext.current; val list = rememberLazyListState(); var shelf by remember { mutableStateOf<WatchFeed?>(null) }
    val places by produceState<List<EpisodePlace>?>(null, model.owner, model.store) { model.store.follows({ places(model.owner, 1) }) { value = withContext(Dispatchers.IO) { runCatching { AppContainer.get(context).episodePlaces.read(model.owner).values.sortedByDescending { it.heardAt } }.getOrDefault(emptyList()) } } }
    LaunchedEffect(model) { shelf = model.feed("podcasts") { token -> if (token != null) model.catalog.more(token) else model.catalog.search("podcast", WatchFilter.Playlists, null).map { it.page } }.also { it.start() } }
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_podcasts), "watch_podcasts_top", nav::back) }) { under -> LazyColumn(Modifier.fillMaxSize().testTag("watch_podcasts"), list, under) {
        val all = places; if (all == null) { item("wait") { WatchRowsWaiting(3) }; return@LazyColumn }
        val begun = all.filter { !it.finished }.take(BEGUN); val shows = all.mapNotNull { one -> showList(one.showId)?.let { WatchPlaylist(it, one.show) } }.distinctBy { it.id }
        if (begun.isEmpty() && shows.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_podcasts_none), Modifier.padding(horizontal = WatchLook.edge)) }
        if (begun.isNotEmpty()) item("go_on") { WatchHeading(string(R.string.watch_podcasts_go_on), "watch_podcasts_begun") }
        items(begun, { "e:${it.id}" }) { WatchRow(it.asVideo(), model::play, onMenu) }
        if (shows.isNotEmpty()) item("shows") { WatchHeading(string(R.string.watch_podcasts_shows), "watch_podcasts_shows") }
        items(shows, { "s:${it.id}" }) { WatchPlaylistRow(it) { nav.open(it.route) } }
        shelf?.page?.items.orEmpty().filterIsInstance<WatchPlaylist>().filter { one -> shows.none { it.id == one.id } }.let { found -> if (found.isNotEmpty()) { item("more") { WatchHeading(string(R.string.watch_podcasts_more), "watch_podcasts_more") }; items(found, { "f:${it.id}" }) { WatchPlaylistRow(it) { nav.open(it.route) } } } }
    } }
}
private const val BEGUN = 30
