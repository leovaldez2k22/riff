package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A show: its cover, what it is about, the newest episode large, and the others with their lengths as bars, 20 a page. */
@Composable internal fun PodcastShowPage(model: ShellModel, bottom: Dp, id: String, routeTitle: String, provider: YouTubeMusicProvider, playback: PlaybackGateway) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val shows = remember(provider) { PodcastShows.get(provider) }
    val memory = remember(context) { AppContainer.get(context).episodePlaces }; LaunchedEffect(memory) { AppContainer.get(context).followEpisodePlaces() }; val places = memory.shown
    var page by remember(id) { mutableStateOf(provider.cachedCollection(id)) }; var loading by remember(id) { mutableStateOf(page == null) }
    var error by remember(id) { mutableStateOf<String?>(null) }; var moreError by remember(id) { mutableStateOf<String?>(null) }; var more by remember(id) { mutableStateOf(false) }; var retry by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id, provider.authRevision, retry) { if (page != null) return@LaunchedEffect
        loading = true; error = null; provider.browseCatalog(id).fold(onSuccess = { page = it; shows.took(id, it) }, onFailure = { error = it.message ?: string(R.string.youtube_music_is_unavailable) }); loading = false }
    val shown = page; val known = shows.show(id); val title = shown?.title?.ifBlank { null } ?: known?.title?.ifBlank { null } ?: routeTitle; val cover = shown?.artworkUrl ?: known?.cover
    val episodes = remember(shown) { shown?.cards.orEmpty().mapNotNull { it.of(id, title).episode() }.distinctBy { it.id } }
    val longest = remember(episodes) { episodes.maxOfOrNull { it.seconds } ?: 0 }
    val tone = rememberPageGround(cover); val list = rememberLazyListState(); val plays = EpisodePlays(playback, scope, model)
    fun start(episode: Episode) { uiHaptic(); plays.start(context, episode, null, null) }
    fun older() { val from = page ?: return; val token = from.next ?: return; more = true; moreError = null
        scope.launch { provider.browseCatalog(id, token).fold(onSuccess = { next -> page = from.copy(cards = (from.cards + next.cards).distinctBy { it.key() }, next = next.next?.takeUnless { it == token || next.cards.isEmpty() }) }, onFailure = { moreError = it.message ?: string(R.string.could_not_load_more) }); more = false } }
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize().background(RiffPodcast.ground).drawBehind { drawRect(Brush.verticalGradient(0f to tone.value, .36f to lerp(RiffPodcast.ground, tone.value, .55f), .7f to RiffPodcast.ground)) }) {
        LazyColumn(Modifier.fillMaxSize().testTag("podcast_show_list"), list, PaddingValues(bottom = bottom + RiffSpace.screenEdge)) {
            item("head") { ShowHead(title, shown?.artistName ?: known?.author.orEmpty(), cover, id, shown?.description.orEmpty(), status) }
            if (loading) item("state:loading") { Box(lively().padding(horizontal = RiffPodcast.edge)) { ListSkeleton(string(R.string.loading)) } }
            error?.let { item("state:problem") { Box(Modifier.padding(horizontal = RiffPodcast.edge)) { ContentProblem(it, onRetry = { retry++ }, onSignIn = { model.push(Route.Account) }) } } }
            if (!loading && error == null && episodes.isEmpty()) item("state:empty") { Box(Modifier.padding(horizontal = RiffPodcast.edge)) { ContentEmpty(string(R.string.nothing_here_yet)) } }
            episodes.firstOrNull()?.let { newest -> item("newest") { Lively { NewestEpisode(newest, places[newest.id], provider, { model.sheet.isEmpty() && !list.isScrollInProgress }) { start(newest) } } } }
            itemsIndexed(episodes.drop(1), key = { _, e -> e.id }) { _, e -> val place = places[e.id]
                Lively { EpisodeRow(e, "", listOfNotNull(episodeSpan(e.seconds).takeIf { e.seconds > 0 }, e.age).joinToString(" · "), place, "show_episode", { if (e.seconds > 0 && longest > 0) LengthBar(e.seconds.toFloat() / longest, place?.part ?: 0f) }) { start(e) } } }
            if (shown?.next != null || moreError != null) item("older") { Column { moreError?.let { Text(it, color = White, style = RiffPodcast.line, modifier = Modifier.padding(horizontal = RiffPodcast.edge).padding(top = RiffSpace.block).testTag("load_more_problem")) }
                PodcastMore(null, string(if (more) R.string.loading else R.string.older_episodes), "load_more", Icons.Rounded.KeyboardArrowDown, enabled = !more) { older() } } }
        }
        Box(Modifier.padding(start = RiffSpace.rowPad, top = status)) { RoomButton(Icons.AutoMirrored.Rounded.ArrowBack, string(R.string.back), "show_back", ground = Color.Black.copy(alpha = .36f), size = RiffSpace.touch, iconSize = RiffSpace.icon) { uiHaptic(); model.back() } }
    }
}

@Composable private fun ShowHead(title: String, author: String, cover: String?, id: String, about: String, status: Dp) {
    var open by rememberSaveable(id) { mutableStateOf(false) }; var longer by remember(about) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = RiffPodcast.edge).padding(top = status + RiffPodcast.showTop, bottom = RiffPodcast.findPad)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            CatalogArtwork(cover, id, modifier = Modifier.size(RiffPodcast.showCover).clip(RoundedCornerShape(RiffPodcast.cardCorner)).background(PageColour.slot))
            Column(Modifier.weight(1f)) { Text(title, color = White, style = RiffPodcast.showTitle, maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }.testTag("show_title"))
                if (author.isNotBlank() && author != title) Text(author, color = PageColour.dim, style = RiffArtist.small, modifier = Modifier.padding(top = RiffSpace.tight)) }
        }
        if (about.isNotBlank()) { Text(about, color = White.copy(alpha = .88f), style = RiffPodcast.about, maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!open) longer = it.hasVisualOverflow }, modifier = Modifier.padding(top = RiffSpace.block).testTag("show_about"))
            if (longer || open) Box(Modifier.heightIn(min = RiffSpace.touch).widthIn(min = RiffSpace.touch).clickable(role = Role.Button) { uiHaptic(); open = !open }.testTag("show_more"), contentAlignment = Alignment.CenterStart) { Text(string(if (open) R.string.less else R.string.more), color = White, style = RiffArtist.title) } }
    }
}

/** The newest one large; its pictures go by while nothing covers them. */
@Composable private fun NewestEpisode(episode: Episode, place: EpisodePlace?, provider: YouTubeMusicProvider, moving: () -> Boolean, onPlay: () -> Unit) {
    val film = rememberFilm(episode, provider); val length = episode.seconds * 1000L; val motion = LocalMotionPolicy.current; val owner = LocalLifecycleOwner.current; val may by rememberUpdatedState(moving)
    var at by remember(episode.id) { mutableLongStateOf(0L) }; var started by remember(episode.id) { mutableStateOf(false) }
    if (film != null && !film.still && !motion.reduced && rememberMayFetchFilms()) LaunchedEffect(film) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (isActive) { kotlinx.coroutines.delay(STEP_MS); if (may()) { at = (at + length / FILM_FRAMES) % length; started = true } } } }
    Column(Modifier.padding(horizontal = RiffPodcast.edge).fillMaxWidth().widthIn(max = RiffPodcast.cardWide).cardPeek(remember(episode) { episode.card() }, RiffPodcast.newestCorner, onPlay).padding(bottom = RiffSpace.block).testTag("show_newest")) {
        Box(Modifier.fillMaxWidth().aspectRatio(EPISODE_WIDE).clip(RoundedCornerShape(RiffPodcast.newestCorner))) { EpisodePicture(episode, Modifier.fillMaxSize()); if (started) FilmPicture(film, length, "newest_picture") { at }; PlaceBar(place) }
        Text(episode.title, color = White, style = RiffPodcast.newest, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffPodcast.gap))
        Text(listOfNotNull(string(R.string.newest), episodeSpan(episode.seconds).takeIf { episode.seconds > 0 }, episode.age).joinToString(" · "), color = PageColour.dim, style = RiffArtist.small, modifier = Modifier.padding(top = RiffSpace.progressLine))
    }
}
private const val STEP_MS = 1_700L
/** An episode's length beside the longest one's, and how much of it was heard. */
@Composable private fun LengthBar(share: Float, heard: Float) = Box(Modifier.padding(top = RiffSpace.item).fillMaxWidth(share.coerceIn(.04f, 1f)).height(RiffPodcast.bar).clip(RoundedCornerShape(RiffPodcast.bar)).background(White.copy(alpha = .26f))) { if (heard > 0f) Box(Modifier.fillMaxWidth(heard).fillMaxHeight().background(Pink)) }
