package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal val PODCAST_GENRES = listOf("For you", "Tech", "True crime", "Politics", "Science", "History", "Comedy", "Business", "Health", "Education", "Sports")

/** Podcasts as film: the newest episode of each show with its own pictures under it, then what one was in, the ruler, shows and topics. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun PodcastPage(model: ShellModel, bottom: Dp, provider: YouTubeMusicProvider, playback: PlaybackGateway) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val genre = model.podcastGenre; val feed = "podcasts:$genre"
    val epoch by provider.feedCache.revision.collectAsStateWithLifecycle()
    val shows = remember(provider) { PodcastShows.get(provider) }; val memory = remember(context) { AppContainer.get(context).episodePlaces }; LaunchedEffect(memory) { AppContainer.get(context).followEpisodePlaces() }
    val places = memory.shown
    var shelves by remember(genre, provider.authRevision) { mutableStateOf(provider.cachedFeed(feed).orEmpty()) }
    var loading by remember(genre, provider.authRevision) { mutableStateOf(shelves.isEmpty()) }; var error by remember(genre) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }; var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(genre, provider.authRevision, epoch, retry) {
        loading = shelves.isEmpty(); error = null
        provider.podcastSections(genre).fold(onSuccess = { found -> shelves = found; found.forEach { s -> s.cards.forEach(shows::met) } }, onFailure = { error = it.message ?: string(R.string.youtube_music_is_unavailable) })
        loading = false; refreshing = false
    }
    val parts by remember(shelves) { derivedStateOf { podcastParts(shelves, shows.latest) } }
    LaunchedEffect(shelves) { shows.want(podcastShowIds(shelves).take(PODCAST_FRONT)) }
    // Heads are read here, so a cover that arrives shows.
    val tiles = parts.showIds.mapNotNull(shows::show)
    val carryOn = remember(places) { places.values.filter { it.resumeMs > 0 }.take(CARRY_ON) }

    val list = rememberLazyListState(); var front by remember { mutableStateOf<Episode?>(null) }; val tone = rememberPageGround(front?.picture)
    val stageSeen by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.any { it.key == "stage" && it.offset * 4 > -it.size } } }
    val playing = EpisodePlays(playback, scope, model)
    fun start(episode: Episode, watch: Boolean?, at: Long?) { uiHaptic(); playing.start(context, episode, watch, at) }
    fun openShow(id: String, title: String) { uiHaptic(); model.openCollection(id, title) }
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(); val pull = rememberPullToRefreshState()
    PullToRefreshBox(isRefreshing = refreshing, state = pull, onRefresh = { uiHaptic(); refreshing = true; provider.feedCache.invalidate(provider.feedKey(feed)); retry++ },
        modifier = Modifier.fillMaxSize().background(RiffPodcast.ground).drawBehind { drawRect(Brush.verticalGradient(0f to tone.value, .55f to lerp(RiffPodcast.ground, tone.value, .72f), 1f to RiffPodcast.ground)) }.testTag("podcast_pull_refresh"),
        indicator = { PullToRefreshDefaults.Indicator(state = pull, isRefreshing = refreshing, color = Pink, modifier = Modifier.align(Alignment.TopCenter).padding(top = status)) }) {
        LazyColumn(Modifier.fillMaxSize().testTag("podcast_list"), list, PaddingValues(top = status, bottom = bottom + RiffSpace.screenEdge)) {
            item("head") { Column {
                Text(string(R.string.podcasts), color = White, style = RiffRadio.title, modifier = Modifier.padding(start = RiffPodcast.edge, end = RiffPodcast.edge, top = RiffPodcast.headTop, bottom = RiffPodcast.gap).semantics { heading() })
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = RiffPodcast.edge), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    PODCAST_GENRES.forEach { g -> ChoiceChip(keyLabel(g), g == genre, "podcast_genre_${g.lowercase().replace(' ', '_')}") { uiHaptic(HapticCue.Selection); model.podcastGenre = g } } }
                Spacer(Modifier.height(RiffPodcast.stageTop))
            } }
            if (parts.front.isNotEmpty()) item("stage") { Lively { key(genre) { PodcastStage(parts.front, shows, places, provider, { stageSeen && model.sheet.isEmpty() }, { front = it }, ::openShow, ::start) } } }
            else if (loading || (error == null && shelves.isNotEmpty() && parts.showIds.any { it !in shows.latest })) item("state:loading") { Lively { StageSkeleton() } }
            if (error != null && !loading) item("state:problem") { Box(Modifier.padding(horizontal = RiffPodcast.edge, vertical = RiffSpace.block)) { ContentProblem(error.orEmpty(), onRetry = { retry++ }, onSignIn = { model.push(Route.Account) }) } }
            if (!loading && error == null && shelves.isEmpty()) item("state:empty") { Box(Modifier.padding(horizontal = RiffPodcast.edge, vertical = RiffSpace.block)) { ContentEmpty(string(R.string.no_recommended_shows_available_yet)) } }
            if (carryOn.isNotEmpty() && genre == PODCAST_GENRES.first()) { item("carry:head") { PodcastHead(string(R.string.carry_on)) }
                items(carryOn, key = { "carry:" + it.id }) { place -> Lively { EpisodeRow(place.episode, string(R.string.x_left, episodeSpan((place.leftMs / 1000).toInt())), place.show, place, "carry_on") { start(place.episode, null, null) } } } }
            if (parts.all.size >= RULER_PICKS) item("ruler") { PodcastRuler(parts.all, places) { start(it, null, null) } }
            if (tiles.isNotEmpty()) item("shows") { Lively { ShowShelf(tiles) { openShow(it.id, it.title) } } }
            parts.topics.forEach { (title, episodes) -> item("topic:$title") { Lively { TopicShelf(title, episodes, places) { start(it, null, null) } } } }
            item("find") { FindPodcast { model.searchQuery = "podcasts"; model.searchFilter = "Podcasts"; model.select("Search") } }
        }
    }
}
private const val CARRY_ON = 3

/** The stage's place while it loads. */
@Composable private fun StageSkeleton() { val words = string(R.string.loading_x, string(R.string.podcasts))
    BoxWithConstraints(Modifier.fillMaxWidth().semantics { contentDescription = words }.testTag("podcast_loading")) { val wide = min(RiffPodcast.card, maxWidth * .8f)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(wide, wide / EPISODE_WIDE).clip(RoundedCornerShape(RiffPodcast.cardCorner)).background(PageColour.slot))
            Box(Modifier.fillMaxWidth().height(RiffPodcast.film).background(RiffPodcast.celluloid))
            Column(Modifier.padding(horizontal = RiffPodcast.edge), verticalArrangement = Arrangement.spacedBy(RiffPodcast.gap)) { listOf(.9f, .6f).forEach { Box(Modifier.fillMaxWidth(it).height(RiffPodcast.gap * 2).clip(RoundedCornerShape(RiffPodcast.smallCorner)).background(PageColour.slot)) } }
        } } }

private const val OPEN_MS = 1_500L
/** Starts an episode: with or without its picture, and from a place or from where it was left. */
internal class EpisodePlays(private val playback: PlaybackGateway, private val scope: CoroutineScope, private val model: ShellModel) {
    fun start(context: android.content.Context, episode: Episode, watch: Boolean?, at: Long?) {
        val same = playback.state.mediaId == "yt:" + episode.id
        if (watch != null) PlaybackModes.choose(context, station = false, watching = watch) else if (!same) PlaybackModes.start(context, station = false)
        if (same) { if (at != null) playback.seekTo(at); playback.resume() }
        else if (at != null) playback.playHandoff(listOf(episode.track), 0, "", at, false, androidx.media3.common.Player.REPEAT_MODE_OFF)
        else playback.playSong(episode.track)
        // The player opens on the episode, not on what played before it.
        scope.launch { withTimeoutOrNull(OPEN_MS) { snapshotFlow { playback.state.mediaId }.first { it == "yt:" + episode.id } }; model.sheet = "mini" }
    }
}
