package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import com.musicglass.data.EpisodeProgressRecord
import com.musicglass.data.PageState
import com.musicglass.data.Scopes
import kotlin.math.roundToInt

/**
 * 0.50.0 Phase 7.2 (T7.2), ported from the phone's `PodcastStage.kt`, `PodcastFilm.kt`, `PodcastRuler.kt`,
 * `PodcastShowPage.kt` and `EpisodePlayer.kt`.
 *
 * The Film Stage sits over the catalogue: the newest episode of each show as a wide picture that wraps round
 * endlessly, its 20-picture film strip under it (drag it to look inside, or to choose where to start), the "Carry on"
 * shelf from the stored checkpoints, and "How long have you got?" - a ruler of minutes with a mark for every episode.
 * A show's page lists its episodes with their lengths and their progress bars. When an episode plays, its own player
 * adds `-15 / +30`, the film as a seek bar with chapter ticks, speed and the room's output and volume. The catalogue
 * keeps the page's old chips and end link underneath.
 */
internal val podcastChips = listOf("For you", "Tech", "True crime", "Politics", "Science", "History", "Comedy",
    "Business", "Health", "Education", "Sports")

@Composable internal fun PodcastsStage(feed: PageState<ProviderHomeSection>, dispatch: HostCommandSink, modifier: Modifier = Modifier,
    personalized: Boolean = false, owner: String = "guest", genre: String = "For you") {
    val selected = podcastChips.indexOf(genre).coerceAtLeast(0)
    val episodes = remember(feed) { episodeCards((feed as? PageState.Ready)?.items.orEmpty()) }
    val progress = collectHostSlice(emptyList<EpisodeProgressRecord>()) { it.episodeProgress }
    val places = remember(progress, episodes) {
        val byId = episodes.associateBy { it.id }
        recentPlaces(progress).mapValues { (id, place) -> byId[id]?.let { place.with(it) } ?: place }
    }
    val track = collectHostSlice(PodcastTrack(false, false, "", "", "", 0L, 0L, false)) { snap ->
        // The position itself comes from the host's clock below; the snapshot's checkpoint is not read here.
        PodcastTrack(snap.currentTrack.isEpisode, snap.isPlaying, snap.currentTrack.id.removePrefix("youtube:"),
            snap.currentTrack.title, snap.currentTrack.artist, 0L, snap.currentTrack.durationMs,
            snap.currentTrack.isVideo)
    }
    val host = LocalDesktopHost.current
    val clockState = if (host != null) host.clock.collectAsState() else null
    val clock = clockState?.value
    val position = clock?.positionAt(System.nanoTime()) ?: track.positionMs
    var front by remember(episodes) { mutableIntStateOf(0) }
    var look by remember { mutableLongStateOf(0L) }
    var show by remember { mutableStateOf<String?>(null) }
    var theater by remember { mutableStateOf(false) }
    val currentEpisode = remember(episodes, track) { episodes.firstOrNull { it.id == track.id } ?: if (track.episode && track.id.isNotBlank())
        Episode(track.id, track.title, track.show) else null }

    fun start(episode: Episode, from: Long? = null) {
        dispatch(DesktopCommand.PlayTrack(episode.card().song(owner)))
        if (from != null && from > 0) dispatch(DesktopCommand.SeekTo(from))
    }

    Column(modifier.fillMaxSize()) {
        if (episodes.isNotEmpty()) {
            PodcastFilmStage(episodes = episodes, places = places, owner = owner, front = front,
                onFront = { front = it }, look = look, onLook = { look = it },
                onPlay = { episode, from -> if (episode.id == track.id) dispatch(DesktopCommand.SetPlaying(true)) else start(episode, from) },
                onShow = { id -> show = if (show == id) null else id }, shownShow = show,
                onSeekLook = { episode, ms -> dispatch(DesktopCommand.SeekTo(ms)); if (!track.playing) dispatch(DesktopCommand.SetPlaying(true)) })
        }
        if (currentEpisode != null) {
            EpisodePlayerCard(episode = currentEpisode, track = track.copy(positionMs = position), place = places[currentEpisode.id],
                dispatch = dispatch, owner = owner, onFullScreen = { theater = true })
        }
        show?.let { id -> PodcastShowPage(episodes = episodes.filter { it.showId == id || it.show == episodes.firstOrNull { it.showId == id }?.show },
            places = places, title = episodes.firstOrNull { it.showId == id }?.show.orEmpty(), onPlay = { start(it) },
            onClose = { show = null }) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            CatalogPage(title = "Podcasts", subtitle = "Shows and episodes for you", chips = podcastChips, selected = selected,
                onChip = { index -> dispatch(DesktopCommand.LoadPublicFeed(true, podcastChips[index])) },
                feed = feed, dispatch = dispatch, retry = DesktopCommand.LoadPublicFeed(true, podcastChips[selected]),
                endLink = "Find a podcast",
                onEndLink = {
                    dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))
                    dispatch(DesktopCommand.SubmitSearch("podcasts"))
                }, modifier = Modifier.fillMaxSize(), owner = owner,
                empty = CatalogEmpty("shows", "Search podcasts", "Try another category, or search for a show."))
        }
    }
    if (theater) {
        val length = currentEpisode?.lengthMs ?: track.durationMs
        val about = currentEpisode?.about.orEmpty()
        val parts = remember(currentEpisode, about, length) { chapters(about, length) }
        val quality = collectHostSlice(DEFAULT_VIDEO_QUALITY_KEY) { it.videoQuality }
        val volume = collectHostSlice(.8f) { it.volume }
        val speed = collectHostSlice(1f) { it.episodePlaybackRate }
        FullScreenPlayer(title = currentEpisode?.title ?: track.title, subtitle = currentEpisode?.show ?: track.show,
            isLive = false, positionMs = position, durationMs = length, playing = track.playing,
            chapters = parts, episode = currentEpisode, speed = speed, volume = volume, quality = quality,
            captions = false, soundOnly = !track.video, videoUrl = null,
            onPlayPause = { dispatch(DesktopCommand.SetPlaying(!track.playing)) },
            onSeek = { dispatch(DesktopCommand.SeekTo(it)) }, onVolume = { dispatch(DesktopCommand.SetVolume(it)) },
            onSpeed = { dispatch(DesktopCommand.SetPlaybackSpeed(it)) },
            onQuality = { dispatch(DesktopCommand.SetVideoQuality(it)) },
            onSoundOnly = { theater = false },
            onSleep = { minutes -> if (minutes > 0) dispatch(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Deadline,
                System.currentTimeMillis() + minutes * 60_000L))) else dispatch(DesktopCommand.SetSleepTimer(SleepPlan())) },
            onClose = { theater = false }) {
            currentEpisode?.let { episode ->
                val density = LocalDensity.current
                val pixels = remember(density.density) { artworkRequestPixels(with(density) { Riff050.Podcasts.coverPixels.toPx() }) }
                Box(Modifier.matchParentSize().background(Color.Black)) {
                    Box(Modifier.matchParentSize().trackArtwork(episode.card().song(owner), pixels))
                }
            }
        }
    }
}

/** What the episode player needs from the host, collected narrowly. */
private data class PodcastTrack(val episode: Boolean, val playing: Boolean, val id: String, val title: String, val show: String,
    val positionMs: Long, val durationMs: Long, val video: Boolean)

/**
 * The Film Stage: the newest episode of each show as a 320x180 picture, its film strip, Carry on, the ruler and the
 * show's page.
 */
@Composable private fun PodcastFilmStage(episodes: List<Episode>, places: Map<String, EpisodePlace>, owner: String, front: Int,
    onFront: (Int) -> Unit, look: Long, onLook: (Long) -> Unit, onPlay: (Episode, Long?) -> Unit, onShow: (String) -> Unit,
    shownShow: String?, onSeekLook: (Episode, Long) -> Unit) {
    val newest = remember(episodes) { newestPerShow(episodes) }
    val episode = newest.getOrNull(front.mod(newest.size.coerceAtLeast(1))) ?: return
    val place = places[episode.id]
    val parts = remember(episode) { chapters(episode.about, episode.lengthMs) }
    val tone = rememberArtworkTone(episode.card().song(owner))
    val accent = LocalAccent.current
    ShareToneWithShell(tone.value)
    Column(Modifier.fillMaxWidth().padding(start = RiffSpace.screenEdge, end = RiffSpace.screenEdge, top = RiffSpace.item)
        .testTag("podcast_stage"), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            RiffText("Podcasts", style = RiffPage.title, color = RiffColors.white, modifier = Modifier.weight(1f))
            if (newest.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffButton("‹", { onFront(front - 1) }, emphasis = ButtonEmphasis.Quiet, modifier = Modifier.testTag("stage_prev"))
                RiffText("${front.mod(newest.size) + 1} / ${newest.size}", style = RiffText.subtitle, color = RiffColors.muted)
                RiffButton("›", { onFront(front + 1) }, emphasis = ButtonEmphasis.Quiet, modifier = Modifier.testTag("stage_next"))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.block), verticalAlignment = Alignment.Top) {
            val density = LocalDensity.current
            val pixels = remember(density.density) { artworkRequestPixels(with(density) { Riff050.Podcasts.frontWidth.toPx() }) }
            Box(Modifier.width(Riff050.Podcasts.frontWidth).height(Riff050.Podcasts.frontHeight).clip(RoundedCornerShape(RiffRadius.card)).background(Color.Black)
                .semantics { contentDescription = episode.title }
                .riffClickable(role = Role.Button, label = episode.title, hover = HoverKind.None, onClick = { onPlay(episode, null) })
                .testTag("stage_front")) {
                Box(Modifier.matchParentSize().trackArtwork(episode.card().song(owner), pixels))
                Box(Modifier.matchParentSize().background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = Riff050.Podcasts.frontScrim)))))
                if (place != null && place.part > 0f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(place.part).height(Riff050.Podcasts.progressHeight).background(accent))
                RiffText(if (parts.isEmpty()) "" else episodeSpan(episode.seconds), style = RiffText.subtitle, color = RiffColors.white,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(RiffSpace.item))
            }
            val showId = episode.showId
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffText(episode.title, style = RiffText.sectionHeading, color = RiffColors.white, maxLines = 2)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffText(listOf(episode.show, episodeSpan(episode.seconds).takeIf { episode.seconds > 0 }, episode.age, episode.views)
                        .filterNotNull().filter { it.isNotBlank() }.joinToString(" · "), style = RiffText.subtitle, color = RiffColors.muted,
                        maxLines = 1, modifier = Modifier.weight(1f))
                    if (showId != null) RiffLink(if (shownShow == showId) "Hide show" else "Open show", { onShow(showId) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffButton("Listen", { onPlay(episode, places[episode.id]?.resumeMs) }, emphasis = ButtonEmphasis.Primary,
                        modifier = Modifier.testTag("stage_listen"))
                    RiffButton("Watch", { onPlay(episode, places[episode.id]?.resumeMs) },
                        modifier = Modifier.testTag("stage_watch"))
                }
            }
        }
        FilmStrip(episode = episode, chapters = parts, look = look, onLook = onLook, onSeek = { onSeekLook(episode, it) },
            modifier = Modifier.fillMaxWidth().height(Riff050.Podcasts.filmHeight).testTag("stage_film"))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(if (look > 0) "Starts at " + episodeClock(look) else "Look inside", style = RiffText.rowTitle, color = RiffColors.white,
                modifier = Modifier.testTag("stage_moment"))
            RiffText(chapterFor(parts, look)?.title.orEmpty(), style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1,
                modifier = Modifier.weight(1f))
            if (look > 0) RiffLink("From the start", { onLook(0) })
        }
        val carry = remember(episodes, places) { carryOn(places, episodes) }
        if (carry.isNotEmpty()) {
            RiffText("Carry on", style = RiffText.sectionHeading, color = RiffColors.white, modifier = Modifier.padding(top = RiffSpace.tight))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("carry_on"),
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                carry.take(4).forEach { place -> CarryOnCard(place, owner) { onPlay(place.episode, place.resumeMs) } }
            }
        }
        PodcastRuler(episodes = episodes, onPlay = { onPlay(it, places[it.id]?.resumeMs) })
    }
}

/** A "Carry on" card: the episode, its show and how far it was heard. */
@Composable private fun CarryOnCard(place: EpisodePlace, owner: String, onPlay: () -> Unit) {
    val density = LocalDensity.current
    val accent = LocalAccent.current
    val pixels = remember(density.density) { artworkRequestPixels(with(density) { Riff050.Podcasts.carryArt.toPx() }) }
    Row(Modifier.width(Riff050.Podcasts.carryWidth).height(Riff050.Podcasts.carryHeight).clip(RoundedCornerShape(RiffRadius.card)).background(RiffColors.white.copy(alpha = RiffOpacity.card))
        .riffClickable(role = Role.Button, label = "Carry on " + place.title, hover = HoverKind.None, onClick = onPlay)
        .padding(RiffSpace.item).testTag("carry_on_item"), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(Riff050.Podcasts.carryCover).clip(RoundedCornerShape(RiffRadius.card)).background(Color.Black)) {
            Box(Modifier.matchParentSize().trackArtwork(place.episode.card().song(owner), pixels))
        }
        Column(Modifier.weight(1f)) {
            RiffText(place.title, style = RiffText.rowTitle, color = RiffColors.white, maxLines = 1)
            RiffText(listOf(place.show, episodeClock(place.leftMs) + " left").filter { it.isNotBlank() }.joinToString(" · "),
                style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
            Box(Modifier.fillMaxWidth().height(Riff050.Podcasts.progressTrack).clip(RoundedCornerShape(Riff050.Podcasts.barCorner)).background(RiffColors.white.copy(alpha = Riff050.Podcasts.progressTrackVeil))) {
                Box(Modifier.fillMaxWidth(place.part).fillMaxHeight().background(accent))
            }
        }
    }
}

/**
 * The 20 pictures of the episode's film as a strip under a fixed needle. Dragging looks inside; letting go seeks there
 * when [onSeek] is given. Chapter starts are marked, and an episode that only has a cover says so in its still tint.
 */
@Composable private fun FilmStrip(episode: Episode, chapters: List<Chapter>, look: Long, onLook: (Long) -> Unit, onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val accent = LocalAccent.current
    val pixels = remember(density.density, episode.id) { artworkRequestPixels(with(density) { Riff050.Podcasts.framePixels.toPx() }) }
    var width by remember { mutableFloatStateOf(1f) }
    var dragged by remember { mutableStateOf(false) }
    var draggedTo by remember { mutableLongStateOf(look) }
    val length = episode.lengthMs
    Box(modifier.clip(RoundedCornerShape(RiffRadius.card)).background(Riff050.Podcasts.filmBase)
        .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
        .pointerInput(episode.id, length) {
            detectHorizontalDragGestures(
                onDragStart = { dragged = true; draggedTo = look },
                onDragEnd = { dragged = false; if (length > 0) onSeek(draggedTo.coerceIn(0L, (length - 1000).coerceAtLeast(0))) },
                onDragCancel = { dragged = false },
                onHorizontalDrag = { change, amount ->
                    change.consume()
                    if (length > 0) {
                        draggedTo = (draggedTo + (amount / width * length).toLong()).coerceIn(0L, length)
                        onLook(draggedTo)
                    }
                },
            )
        }
        .pointerInput(episode.id, length) {
            detectTapGestures { offset -> if (length > 0) onSeek((offset.x / width * length).toLong().coerceIn(0L, length)) }
        }
        .testTag("film_strip")) {
        Row(Modifier.fillMaxSize()) {
            repeat(FILM_FRAMES) { index ->
                Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = Riff050.Podcasts.frameGap, vertical = Riff050.Podcasts.framePad)
                    .clip(RoundedCornerShape(Riff050.Podcasts.barCorner)).background(Riff050.Podcasts.frameBase)) {
                    Box(Modifier.matchParentSize().trackArtwork(episode.card().song(), pixels))
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = if (dragged) Riff050.Podcasts.frameDimHeld else Riff050.Podcasts.frameDim)))
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val part = if (length > 0) (look.toFloat() / length).coerceIn(0f, 1f) else 0f
            chapters.forEach { chapter ->
                if (chapter.startMs > 0 && length > 0) {
                    val x = chapter.startMs.toFloat() / length * size.width
                    drawRect(Color.Black.copy(alpha = Riff050.Podcasts.chapterTick), Offset(x - 1.5f, 0f), Size(3f, size.height))
                }
            }
            val middle = size.width / 2
            drawRect(accent.copy(alpha = Riff050.Podcasts.needleHalo), Offset(middle - 9f, 0f), Size(18f, size.height))
            drawRoundRect(accent, Offset(middle - 1.5f, 0f), Size(3f, size.height), CornerRadius(1.5f))
            // The look position as a small marker, so dragging the strip shows where it is.
            drawCircle(RiffColors.white.copy(alpha = Riff050.Podcasts.lookMarkerVeil), Riff050.Podcasts.lookMarker.toPx(),
                Offset((part * size.width).coerceIn(0f, size.width), size.height - Riff050.Podcasts.lookMarkerLift.toPx()))
        }
    }
}

/**
 * "How long have you got?": a ruler of minutes with the episode marks at their real lengths. Drag it to the time you
 * have; the longest episodes that fit stand first.
 */
@Composable private fun PodcastRuler(episodes: List<Episode>, onPlay: (Episode) -> Unit) {
    var minutes by remember { mutableIntStateOf(RULER_FIRST) }
    val picks = remember(episodes, minutes) { rulerPicks(episodes, minutes, 3) }
    val fits = remember(episodes, minutes) { rulerFits(episodes, minutes) }
    val density = LocalDensity.current
    val accent = LocalAccent.current
    val perMinute = with(density) { Riff050.Podcasts.rulerPerMinute.toPx() }
    Column(Modifier.fillMaxWidth().testTag("podcast_ruler"), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            RiffText("How long have you got?", style = RiffText.sectionHeading, color = RiffColors.white, modifier = Modifier.weight(1f))
            RiffText(episodeSpan(minutes * 60), style = RiffText.rowTitle, color = RiffColors.white,
                modifier = Modifier.testTag("ruler_minutes"))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RiffText(if (fits == 0) "Nothing this short" else (counted(fits, "episode") + " fit"),
                style = RiffText.subtitle, color = RiffColors.muted, modifier = Modifier.testTag("ruler_fits"))
            Spacer(Modifier.weight(1f))
            if (fits > 0) RiffText(picks.firstOrNull()?.let { episodeSpan(it.seconds) } ?: "", style = RiffText.subtitle, color = RiffColors.muted)
        }
        Box(Modifier.fillMaxWidth().height(Riff050.Podcasts.rulerHeight)
            .pointerInput(episodes) {
                detectHorizontalDragGestures { change, amount ->
                    change.consume()
                    minutes = (minutes + (amount / perMinute * .5f).roundToInt()).coerceIn(RULER_LEAST, RULER_MOST)
                }
            }
            .pointerInput(episodes) {
                detectTapGestures { offset -> minutes = (RULER_LEAST + (offset.x / size.width * (RULER_MOST - RULER_LEAST))).roundToInt().coerceIn(RULER_LEAST, RULER_MOST) }
            }
            .testTag("ruler")) {
            Canvas(Modifier.fillMaxSize()) {
                val marks = RULER_MOST - RULER_LEAST
                val y = size.height - Riff050.Podcasts.rulerBase.toPx()
                for (m in RULER_LEAST..RULER_MOST step 5) {
                    val x = (m - RULER_LEAST).toFloat() / marks * size.width
                    val long = m % 15 == 0
                    drawRect(Color.White.copy(alpha = if (long) Riff050.Podcasts.rulerOn else Riff050.Podcasts.rulerOff),
                        Offset(x - 1f, if (long) y - Riff050.Podcasts.rulerLong.toPx() else y - Riff050.Podcasts.rulerShort.toPx()),
                        Size(2f, if (long) Riff050.Podcasts.rulerLong.toPx() else Riff050.Podcasts.rulerShort.toPx()))
                }
                episodes.forEach { episode ->
                    if (episode.seconds > 0) {
                        val x = (episode.seconds / 60f - RULER_LEAST).coerceIn(0f, marks.toFloat()) / marks * size.width
                        val up = if (episode.seconds <= minutes * 60) 1f else .35f
                        drawRoundRect(if (up > .5f) accent else Color.White.copy(alpha = Riff050.Podcasts.rulerOffVeil),
                            Offset(x - 1.5f, y - Riff050.Podcasts.episodeMark.toPx() - Riff050.Podcasts.rulerLong.toPx() * up),
                            Size(3f, Riff050.Podcasts.episodeMark.toPx() + Riff050.Podcasts.rulerLong.toPx() * up), CornerRadius(1.5f))
                    }
                }
                val needle = (minutes - RULER_LEAST).toFloat() / marks * size.width
                drawRoundRect(accent, Offset(needle - 2f, Riff050.Podcasts.needleTop.toPx()),
                    Size(4f, size.height - Riff050.Podcasts.needleBottom.toPx()), CornerRadius(2f))
            }
        }
        if (picks.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            picks.forEach { episode ->
                RiffButton(episode.title, { onPlay(episode) }, emphasis = ButtonEmphasis.Secondary,
                    modifier = Modifier.widthIn(max = Riff050.Podcasts.pickMax).testTag("ruler_pick"))
            }
        }
    }
}

/** A show's page: its episodes with a bar for their length and how much of each was heard. */
@Composable private fun PodcastShowPage(episodes: List<Episode>, places: Map<String, EpisodePlace>, title: String, onPlay: (Episode) -> Unit, onClose: () -> Unit) {
    val longest = remember(episodes) { episodes.maxOfOrNull { it.seconds } ?: 0 }
    val accent = LocalAccent.current
    Column(Modifier.fillMaxWidth().padding(start = RiffSpace.screenEdge, end = RiffSpace.screenEdge, top = RiffSpace.tight)
        .clip(RoundedCornerShape(RiffRadius.card)).background(RiffColors.white.copy(alpha = RiffOpacity.card)).padding(RiffSpace.block)
        .testTag("podcast_show_page"), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RiffText(title.ifBlank { "Show" }, style = RiffText.sectionHeading, color = RiffColors.white, modifier = Modifier.weight(1f))
            RiffLink("Close", onClose)
        }
        episodes.forEach { episode ->
            val place = places[episode.id]
            Column(Modifier.fillMaxWidth().heightIn(min = Riff050.Podcasts.showRow).clip(RoundedCornerShape(RiffRadius.card))
                .riffClickable(role = Role.Button, label = episode.title, hover = HoverKind.None, onClick = { onPlay(episode) })
                .padding(horizontal = RiffSpace.item, vertical = Riff050.Podcasts.showRowPad).testTag("show_episode")) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RiffText(episode.title, style = RiffText.rowTitle, color = RiffColors.white, maxLines = 1, modifier = Modifier.weight(1f))
                    RiffText(listOf(episodeSpan(episode.seconds).takeIf { episode.seconds > 0 }, episode.age).filterNotNull().joinToString(" · "),
                        style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                }
                Box(Modifier.fillMaxWidth(lengthShare(episode.seconds, longest)).height(Riff050.Podcasts.progressHeight).padding(top = Riff050.Podcasts.showBarTop)
                    .clip(RoundedCornerShape(Riff050.Podcasts.barCorner)).background(RiffColors.white.copy(alpha = Riff050.Podcasts.progressTrackVeil))) {
                    if (place != null && place.part > 0f) Box(Modifier.fillMaxWidth(place.part).fillMaxHeight().background(accent))
                }
            }
        }
    }
}

/**
 * The episode's own player, below the Film Stage: `-15 / +30`, the film as a seek bar with chapter ticks, speed, the
 * room's output and volume, and the Listen/Watch pill. A still film reads "Sound only", as the phone does.
 */
@Composable private fun EpisodePlayerCard(episode: Episode, track: PodcastTrack, place: EpisodePlace?, dispatch: HostCommandSink,
    owner: String, onFullScreen: () -> Unit) {
    val length = episode.lengthMs.takeIf { it > 0 } ?: track.durationMs
    val parts = remember(episode, length) { chapters(episode.about, length) }
    val position = if (track.id == episode.id) track.positionMs else place?.placeMs ?: 0L
    val playing = track.id == episode.id && track.playing
    val speed = collectHostSlice(1f) { it.episodePlaybackRate }
    val volume = collectHostSlice(.8f) { it.volume }
    val output = collectHostSlice("This computer") { snap ->
        snap.outputDevices.endpoints.firstOrNull { it.id == snap.outputDeviceId }?.name ?: "This computer"
    }
    var mode by remember(episode.id) { mutableStateOf(PlaybackMode.Listen) }
    // The phone's automatic "Sound only": once the episode plays and its stream carries no video track, Watch is not
    // offered and the player says so. Desktop's `isVideo` is false until Track 8's decoder supplies a picture.
    LaunchedEffect(track.id, track.video, track.playing) {
        if (track.id == episode.id && track.playing && !track.video) mode = PlaybackMode.SoundOnly
    }
    val density = LocalDensity.current
    val pixels = remember(density.density, episode.id) { artworkRequestPixels(with(density) { Riff050.Podcasts.playerArt.toPx() }) }
    Row(Modifier.fillMaxWidth().padding(start = RiffSpace.screenEdge, end = RiffSpace.screenEdge, top = RiffSpace.item)
        .clip(RoundedCornerShape(RiffRadius.card)).background(RiffColors.white.copy(alpha = RiffOpacity.card)).padding(RiffSpace.item)
        .testTag("episode_player"), horizontalArrangement = Arrangement.spacedBy(RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(Riff050.Podcasts.playerArt).clip(RoundedCornerShape(RiffRadius.card)).background(Color.Black)) {
            Box(Modifier.matchParentSize().trackArtwork(episode.card().song(), pixels))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    RiffText(episode.title, style = RiffText.rowTitle, color = RiffColors.white, maxLines = 1)
                    RiffText(listOf(episode.show, chapterFor(parts, position)?.title, "on " + output).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                        style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                }
                RiffText(episodeClock(position) + " / " + episodeClock(length), style = RiffText.subtitle, color = RiffColors.muted)
            }
            EpisodeSeekStrip(length = length, position = position, chapters = parts,
                onSeek = { dispatch(DesktopCommand.SeekTo(it)) })
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffButton("−15 s", { dispatch(DesktopCommand.SeekTo((position - 15_000).coerceAtLeast(0))) },
                    emphasis = ButtonEmphasis.Quiet, modifier = Modifier.testTag("episode_back"))
                Box(Modifier.size(Riff050.Podcasts.playerPlay).clip(CircleShape).background(RiffColors.white)
                    .riffClickable(role = Role.Button, label = if (playing) "Pause" else "Play", hover = HoverKind.None, onClick = {
                        if (playing) dispatch(DesktopCommand.SetPlaying(false)) else dispatch(DesktopCommand.PlayTrack(episode.card().song(owner)))
                    }).testTag("episode_play"), contentAlignment = Alignment.Center) {
                    RiffIcon(if (playing) RiffIcons.Pause else RiffIcons.Play, tint = RiffColors.ink, modifier = Modifier.size(Riff050.Podcasts.playerPlayGlyph))
                }
                RiffButton("+30 s", { dispatch(DesktopCommand.SeekTo((position + 30_000).coerceAtMost(length.takeIf { it > 0 } ?: Long.MAX_VALUE))) },
                    emphasis = ButtonEmphasis.Quiet, modifier = Modifier.testTag("episode_forward"))
                RiffButton(speedLabel(speed), { dispatch(DesktopCommand.SetPlaybackSpeed(nextSpeed(speed))) }, emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("episode_speed"))
                if (mode == PlaybackMode.SoundOnly) {
                    RiffText("Sound only", style = RiffText.subtitle, color = RiffColors.muted, modifier = Modifier.testTag("episode_sound_only"))
                } else {
                    RiffButton(if (mode == PlaybackMode.Watch) "Watch" else "Listen", {
                        mode = if (mode == PlaybackMode.Watch) PlaybackMode.Listen else PlaybackMode.Watch
                    }, emphasis = ButtonEmphasis.Quiet, modifier = Modifier.testTag("episode_mode"))
                }
                Spacer(Modifier.weight(1f))
                RiffButton("Full screen", onFullScreen, emphasis = ButtonEmphasis.Quiet, modifier = Modifier.testTag("episode_full"))
                RiffSlider(label = "Volume", value = volume, range = 0f..1f, onChange = { dispatch(DesktopCommand.SetVolume(it)) },
                    modifier = Modifier.width(Riff050.Podcasts.volumeWidth).testTag("episode_volume"), step = .01f, valueText = { "${(it * 100).roundToInt()}%" })
            }
        }
    }
}

/** The film as the seek bar: the pictures' cells, the chapter starts and the needle; click or drag to seek. */
@Composable private fun EpisodeSeekStrip(length: Long, position: Long, chapters: List<Chapter>, onSeek: (Long) -> Unit) {
    var width by remember { mutableFloatStateOf(1f) }
    var dragged by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val fraction = if (length > 0) (position.toFloat() / length).coerceIn(0f, 1f) else 0f
    fun at(x: Float) = if (length <= 0 || width <= 0f) 0L else ((x.coerceIn(0f, width) / width) * length).toLong().coerceIn(0L, length)
    Box(Modifier.fillMaxWidth().height(Riff050.Podcasts.seekStrip).onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
        .pointerInput(length, chapters) {
            detectHorizontalDragGestures(
                onDragStart = { offset -> dragging = true; dragged = offset.x },
                onDragEnd = { dragging = false; onSeek(at(dragged)) },
                onDragCancel = { dragging = false },
                onHorizontalDrag = { change, _ -> change.consume(); dragged = change.position.x },
            )
        }
        .pointerInput(length) { detectTapGestures { offset -> onSeek(at(offset.x)) } }
        .testTag("episode_film")) {
        Canvas(Modifier.fillMaxSize()) {
            val bar = Riff050.Podcasts.seekBar.toPx(); val top = (size.height - bar) / 2
            drawRoundRect(Color.White.copy(alpha = Riff050.Podcasts.seekTrack), Offset(0f, top), Size(size.width, bar), CornerRadius(bar / 2))
            if (fraction > 0f) drawRoundRect(accent, Offset(0f, top), Size(size.width * fraction, bar), CornerRadius(bar / 2))
            if (length > 0) chapters.drop(1).forEach { chapter ->
                val x = (chapter.startMs.toFloat() / length).coerceIn(0f, 1f) * size.width
                drawRect(Color.Black, Offset(x - 1f, top), Size(2f, bar))
            }
            val shown = if (dragging) at(dragged) else position
            val where = if (length > 0) (shown.toFloat() / length).coerceIn(0f, 1f) else fraction
            drawCircle(accent, Riff050.Podcasts.seekThumb.toPx(), Offset(where * size.width, size.height / 2))
        }
    }
}

/** The Show page's episodes from the feed: the same show id, or the same name when YouTube sent no id. */
internal fun showEpisodes(all: List<Episode>, showId: String?, show: String): List<Episode> =
    all.filter { (showId != null && it.showId == showId) || (showId == null && it.show == show) }
