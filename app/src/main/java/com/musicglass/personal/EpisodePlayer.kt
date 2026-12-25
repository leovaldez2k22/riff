package com.musicglass.personal

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Transform that moves and scales a target rect from its mini-player rect [from] to its full rect [to] at [travel]. */
internal data class SharedRectTransform(val translationX: Float, val translationY: Float, val scaleX: Float, val scaleY: Float)

internal fun interpolateSharedRect(from: Rect, to: Rect, travel: Float): SharedRectTransform {
    val t = travel.coerceIn(0f, 1f)
    val sx = if (to.width > 0f) (from.width / to.width) + (1f - from.width / to.width) * t else 1f
    val sy = if (to.height > 0f) (from.height / to.height) + (1f - from.height / to.height) * t else 1f
    return SharedRectTransform(
        translationX = (from.left - to.left) * (1f - t),
        translationY = (from.top - to.top) * (1f - t),
        scaleX = sx,
        scaleY = sy,
    )
}

/**
 * The player of an episode, in the song player's place: the show's cover or the moving picture, the episode's film as its seek bar,
 * back 15 and forward 30, and the chapters. Lyrics, Sing and Automix have no place here.
 */
@Composable internal fun EpisodePlayerHost(progress: () -> Float, model: ShellModel, rooms: RadioRooms, playback: PlaybackGateway, provider: YouTubeMusicProvider, miniBounds: Rect?, miniElementBounds: Map<String, Rect>, onFailureAction: (FailureAction) -> Unit, onNotice: (String) -> Unit, onDrag: (Float, Long) -> Unit, onRelease: (Float) -> Unit) {
    val context = LocalContext.current; val motion = LocalMotionPolicy.current
    // Only the episode and how it plays: where it is, is read where it is drawn.
    val episode by remember(playback) { derivedStateOf { playback.state.let { Episode(it.mediaId.removePrefix("yt:"), it.title, it.artist, it.albumId?.takeIf(::showId), it.artworkUrl, (it.durationMs / 1000).toInt()) } } }
    val shows = remember(provider) { PodcastShows.get(provider) }; val show = shows.show(episode.showId)
    LaunchedEffect(episode.showId) { episode.showId?.let { shows.want(listOf(it)) } }
    val film = rememberFilm(episode.takeIf { it.seconds > 0 }, provider); val length = episode.seconds * 1000L
    var about by remember(episode.id) { mutableStateOf(shows.known(episode.id)?.about.orEmpty()) }
    if (about.isEmpty() && length > 0) LaunchedEffect(episode.id) { about = provider.films.about(episode.id, length) }
    val parts = remember(about, length) { chapters(about, length) }
    val still = film?.still == true; val watch = PlaybackModes.watch && !still
    LaunchedEffect(still, PlaybackModes.watch) { if (still && PlaybackModes.watch) PlaybackModes.watch = false }
    LaunchedEffect(PlaybackModes.failures) { if (PlaybackModes.failures > 0) { onNotice(string(R.string.picture_not_available)); PlaybackModes.failures = 0 } }
    KeepScreenOn(watch && playback.state.playing)
    DisposableEffect(rooms) { onDispose { rooms.full = false } }

    // A finger on the film decides where it stands until it lets go.
    var held by remember(episode.id) { mutableStateOf(false) }; var moment by remember(episode.id) { mutableLongStateOf(0L) }
    val at = remember(episode.id) { { if (held) moment else playback.positionMs } }
    fun seek(to: Long) = playback.seekTo(to.coerceIn(0, (length - 1000).coerceAtLeast(0)))

    val tone = rememberPageTone(show?.cover ?: episode.picture); val scroll = rememberScrollState()
    var area by remember { mutableStateOf(Rect.Zero) }
    var fullTitleBounds by remember { mutableStateOf<Rect?>(null) }
    var fullShowBounds by remember { mutableStateOf<Rect?>(null) }
    val pNow = remember(progress) { { progress().coerceIn(0f, 1f) } }
    val moving by remember(pNow, motion.reduced) { derivedStateOf { !motion.reduced && pNow().let { it > MORPH_SHOWN && it < 1f } } }
    val hasSharedTitle = miniElementBounds["title"] != null && !motion.reduced
    val hasSharedShow = miniElementBounds["artist"] != null && !motion.reduced
    if (rooms.full && watch) {
        Box(Modifier.fillMaxSize().testTag("episode_full")) {
            Edition.FilmFull(FullFilm(episode.title, show?.title ?: episode.show, false, playback, film, parts,
                onSoundOnly = { PlaybackModes.choose(context, station = false, watching = false); rooms.full = false },
                onNotice = onNotice, onClose = { rooms.full = false })) { zoom -> EpisodeScreen(episode, film, length, held, at, playback, zoom = zoom) }
        }
        return
    }
    val drag by rememberUpdatedState(onDrag); val release by rememberUpdatedState(onRelease)
    val pull = remember(scroll) { object : NestedScrollConnection { var down = 0f
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || !(scroll.value == 0 && available.y > 0f || down > 0f)) return Offset.Zero
            val next = (down + available.y).coerceAtLeast(0f); val used = next - down; down = next; drag(used, SystemClock.uptimeMillis()); return Offset(0f, used) }
        override suspend fun onPreFling(available: Velocity): Velocity { if (down > 0f) release(-available.y); down = 0f; return Velocity.Zero } } }
    var menu by remember { mutableStateOf(false) }; var timer by remember { mutableStateOf(false) }; var stats by remember { mutableStateOf(false) }; var speed by remember { mutableStateOf(false) }
    if (timer) SleepTimerDialog(playback) { timer = false }
    if (speed) PlaybackSpeedDialog(playback) { speed = false }
    if (stats) Edition.statsUi?.Panel(playback, onNotice) { stats = false }
    if (menu) PlayerSheet(episode.title, episode.id, playback, onNotice, { menu = false }, { menu = false; timer = true }, { menu = false; stats = true }, { menu = false; model.sheet = ""; model.push(Route.Settings(SettingsSection.Equalizer)) }) {
        if (episode.showId == null) SongActionItem(string(R.string.play_as_a_song)) { uiHaptic(); menu = false; PlaybackModes.choose(context, station = false, watching = false); playback.playSong(episode.track.copy(isMusic = true)) }
        DownloadSongAction(episode.track, onNotice, onDismiss = { menu = false }) }

    val scope = rememberCoroutineScope()
    fun like() { val can = provider.capabilities.like; val liked = provider.songLikes[episode.id] == true
        if (!can.available) onNotice(can.reason ?: CHECKING_ACCOUNT_NOTICE) else scope.launch { provider.setSongLike(episode.id, !liked).fold(onSuccess = { uiHaptic(if (liked) HapticCue.Confirm else HapticCue.Favorite) }, onFailure = { uiHaptic(HapticCue.Reject); onNotice(it.message ?: string(R.string.could_not_save_like)) }) } }
    // A video, not a podcast: its channel line opens the artist (owner, 12 December). The channel's own name often isn't the
    // artist's ("AdelaMusicVEVO"), so the artist is asked for by the video first, then by the name without the channel's words.
    var findingArtist by remember { mutableStateOf(false) }
    fun openArtist() {
        if (findingArtist) return
        findingArtist = true
        val state = playback.state
        scope.launch {
            provider.artistFor(ProviderTrack(episode.id, episode.title, channelArtistName(episode.show), episode.picture, state.artistId)).fold(
                onSuccess = { id -> if (id != null) { model.sheet = ""; model.openCollection(id, channelArtistName(episode.show)) } else onNotice(string(R.string.artist_profile_is_unavailable_for_this_recor)) },
                onFailure = { onNotice(it.message ?: string(R.string.could_not_open_artist)) })
            findingArtist = false
        }
    }
    val channelOpens = episode.showId != null || episode.show.isNotBlank()
    fun window() = (miniBounds ?: Rect(area.left, area.bottom - 1, area.right, area.bottom)).translate(-area.left, -area.top)
    Box(Modifier.fillMaxSize().onGloballyPositioned { area = it.boundsInRoot() }.testTag("episode_player").semantics { paneTitle = episode.title }
        .graphicsLayer { val p = progress().coerceIn(0f, 1f); if (motion.reduced) alpha = p else if (p < 1f) { shape = OpeningShape(window(), p); clip = true } }
        .background(RiffPodcast.ground).drawBehind { drawRect(Brush.verticalGradient(0f to tone.value, .55f to lerp(RiffPodcast.ground, tone.value, .6f), 1f to RiffPodcast.ground)) }) {
        BoxWithConstraints(Modifier.fillMaxSize().nestedScroll(pull)) {
            val high = maxHeight; val wide = min(maxWidth, RiffPodcast.pageWidest); val cover = minOf(RiffPodcast.cover, wide - RiffPodcast.edge * 2, (high * COVER_SHARE).coerceAtLeast(RiffPodcast.coverLeast))
            val bars = WindowInsets.safeDrawing.asPaddingValues()
            Column(Modifier.fillMaxSize().verticalScroll(scroll).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(bars.calculateTopPadding() + RiffPodcast.playerTop))
                EpisodeFront(episode, show, film, length, watch, held, at, playback, if (watch) Modifier.width(min(wide, high * WATCH_SHARE * EPISODE_WIDE)).aspectRatio(EPISODE_WIDE) else Modifier.size(cover), pNow, { area }, { miniElementBounds["art"] }) { uiHaptic(); rooms.full = true }
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.widthIn(max = wide).fillMaxWidth().padding(horizontal = RiffPodcast.edge).padding(top = RiffPodcast.findPad)) {
                        Text(episode.title, color = White, style = RiffPodcast.episode, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.onGloballyPositioned { fullTitleBounds = it.boundsInRoot() }
                                .lyricsSharedBounds("song-title:${episode.id}")
                                .graphicsLayer { alpha = if (hasSharedTitle) morphHandoff(pNow()) else motionRamp(pNow(), .45f, 1f) }
                                .semantics { heading() }.testTag("episode_title"))
                        Row(Modifier.heightIn(min = RiffSpace.touch).onGloballyPositioned { fullShowBounds = it.boundsInRoot() }
                            .lyricsSharedBounds("song-artist:${episode.id}")
                            .graphicsLayer { alpha = if (hasSharedShow) morphHandoff(pNow()) else motionRamp(pNow(), .45f, 1f) }
                            .clickable(enabled = channelOpens, role = Role.Button) { uiHaptic(); val id = episode.showId; if (id != null) { model.sheet = ""; model.openCollection(id, episode.show) } else openArtist() }.testTag("episode_show"), verticalAlignment = Alignment.CenterVertically) {
                            Text(show?.title ?: episode.show, color = PageColour.dim, style = RiffArtist.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (channelOpens) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = PageColour.dim) }
                    }
                    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = motionRamp(pNow(), .45f, 1f) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        FilmStrip(film, length, parts, string(R.string.position), "episode_film", at, onStart = { moment = playback.positionMs; held = true }, onEnd = { seek(moment); held = false }) { moment = it }
                        Clocks(length, parts, at, Modifier.widthIn(max = wide))
                        Controls(playback, length, Modifier.widthIn(max = wide), onSpeed = { speed = true }, onSkip = { seek(playback.positionMs + it * 1000L) }, onQueue = { model.sheet = "queue" })
                        Box(Modifier.widthIn(max = wide).fillMaxWidth().padding(horizontal = RiffPodcast.edge)) {
                            AudioOutputControls(null, null, onNotice) { playback.state.playing }
                        }
                        Column(Modifier.widthIn(max = wide).fillMaxWidth()) {
                            val sleep by remember(playback) { derivedStateOf { playback.state.sleepDeadlineMs } }; val problem by remember(playback) { derivedStateOf { playback.state.let { Triple(it.notice, it.error, it.playback.failure) } } }
                            Column(Modifier.padding(horizontal = RiffPodcast.edge)) { Unfolding(sleep.takeIf { it > 0 }) { SleepTimerCountdown(it) { timer = true } }; PlaybackProblem(problem.first, problem.second, problem.third, onFailureAction) }
                            if (parts.isNotEmpty()) Chapters(parts, length, at) { seek(it); playback.resume() }
                            aboutWithout(about, parts).takeIf { it.isNotBlank() }?.let { SelectionContainer { Text(it, color = White.copy(alpha = .86f), style = RiffPodcast.about, modifier = Modifier.padding(RiffPodcast.edge).testTag("episode_about")) } }
                            Spacer(Modifier.height(bars.calculateBottomPadding() + RiffPodcast.between))
                        }
                    }
                }
            }
            if (moving) EpisodeSharedTextOverlay(episode.title, show?.title ?: episode.show, area, miniElementBounds, fullTitleBounds, fullShowBounds, pNow)
            TopBar(still, watch, scrolled = { scroll.value > 0 }, tone, Modifier.padding(top = bars.calculateTopPadding()), pNow, { PlaybackModes.choose(context, station = false, watching = it) }, { uiHaptic(); model.sheet = "" }) { uiHaptic(); menu = true }
        }
        AnimatedVisibility(model.sheet == "queue", enter = fadeIn(GlassMotion.timed(GlassMotion.playerMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.playerMs, motion))) {
            Box(Modifier.fillMaxSize().background(RiffPodcast.ground).blockTouchesBelow()) { InlineQueue(playback, provider, { model.sheet = "mini" }, onLike = ::like, onMore = { menu = true }) } }
    }
}
private const val COVER_SHARE = .38f; private const val WATCH_SHARE = .62f

/** The text of an episode above its list of chapters. */
internal fun aboutWithout(about: String, chapters: List<Chapter>): String { if (chapters.isEmpty()) return about.trim()
    val lines = about.lines(); val first = lines.indexOfFirst { line -> chapters.first().title in line && line.any(Char::isDigit) }; if (first < 0) return about.trim()
    return lines.take(first).dropLastWhile { it.isBlank() || it.length < HEADING && (it.trimEnd().endsWith(':') || HEADINGS.any { word -> word in it.lowercase() }) }.joinToString("\n").trim() }
private const val HEADING = 40
private val HEADINGS = listOf("chapters", "timestamps", "time stamps", "timecodes")

/** The show's cover, or the moving picture. It flies out of the mini player's little one. */
@Composable private fun EpisodeFront(episode: Episode, show: PodcastShow?, film: EpisodeFilm?, length: Long, watch: Boolean, held: Boolean, at: () -> Long, playback: PlaybackGateway, size: Modifier, progress: () -> Float, area: () -> Rect, miniArt: () -> Rect?, onFull: () -> Unit) {
    val motion = LocalMotionPolicy.current; var place by remember { mutableStateOf(Rect.Zero) }
    Box(Modifier.onGloballyPositioned { place = it.boundsInRoot() }.then(if (motion.reduced) Modifier else Modifier.animateContentSize(GlassMotion.timed(GlassMotion.screenMs, motion))).then(size)
        .graphicsLayer {
            val p = progress().coerceIn(0f, 1f); val from = miniArt()
            if (p >= 1f || motion.reduced || from == null || place.width <= 0f || place.height <= 0f) return@graphicsLayer
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
            val xform = interpolateSharedRect(from, place, morphTravel(p))
            scaleX = xform.scaleX; scaleY = xform.scaleY
            translationX = xform.translationX; translationY = xform.translationY
        }
        .clip(RoundedCornerShape(if (watch) RiffSpace.item else RiffPodcast.coverCorner)).background(Color.Black).testTag("episode_picture")) {
        if (watch) { EpisodeScreen(episode, film, length, held, at, playback)
            Edition.FilmOver(this, playback, onFull) }
        else CatalogArtwork(show?.cover ?: episode.picture, episode.id, modifier = Modifier.fillMaxSize())
    }
}

@Composable internal fun BoxScope.FullOpen(onFull: () -> Unit) = Box(Modifier.align(Alignment.BottomEnd).padding(RiffSpace.rowGap)) { RoomButton(Icons.Rounded.Fullscreen, string(R.string.full_screen), "episode_full_open", ground = Color.Black.copy(alpha = .5f), size = RiffSpace.touch, onClick = onFull) }

/** Flying copies of the mini player's title and show that travel into [EpisodePlayerHost] on open/close (3.3). */
@Composable private fun EpisodeSharedTextOverlay(title: String, showTitle: String, area: Rect, miniElements: Map<String, Rect>, fullTitle: Rect?, fullShow: Rect?, progress: () -> Float) {
    val density = LocalDensity.current
    val miniTitleRect = miniElements["title"]
    val miniShowRect = miniElements["artist"]
    val titleLine = remember { MorphLine() }
    if (miniTitleRect != null && fullTitle != null) {
        val miniTitle = miniTitleStyle(density.fontScale); val miniSize = miniTitle.fontSize
        val fromX = miniTitleRect.left - area.left; val fromY = miniTitleRect.top - area.top
        val toX = fullTitle.left - area.left; val toY = fullTitle.top - area.top
        val spot = Modifier.absoluteOffset {
            val t = morphTravel(progress())
            IntOffset((fromX + (toX - fromX) * t).roundToInt(), (fromY + (toY - fromY) * t).roundToInt())
        }
        Text(title, color = White, style = miniTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, onTextLayout = { titleLine.small = it.firstBaseline },
            modifier = spot.width(with(density) { miniTitleRect.width.toDp() }).graphicsLayer {
                val p = progress(); val t = morphTravel(p)
                alpha = morphCopyAlpha(p) * (1f - morphRestyle(t))
                val s = 1f + (RiffPodcast.episode.fontSize.value / miniSize.value - 1f) * t
                scaleX = s; scaleY = s; translationY = titleLine.shift(titleLine.small, s, t); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
            }.testTag("episode_morph_title"))
        Text(title, color = White, style = RiffPodcast.episode, maxLines = 3, overflow = TextOverflow.Ellipsis, onTextLayout = { titleLine.large = it.firstBaseline },
            modifier = spot.width(with(density) { fullTitle.width.toDp() }).graphicsLayer {
                val p = progress(); val t = morphTravel(p)
                alpha = morphCopyAlpha(p) * morphRestyle(t)
                val start = miniSize.value / RiffPodcast.episode.fontSize.value
                val s = start + (1f - start) * t
                scaleX = s; scaleY = s; translationY = titleLine.shift(titleLine.large, s, t); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
            })
    }
    if (miniShowRect != null && fullShow != null) {
        val fromX = miniShowRect.left - area.left; val fromY = miniShowRect.top - area.top
        val toX = fullShow.left - area.left; val toY = fullShow.top - area.top
        val spot = Modifier.absoluteOffset {
            val t = morphTravel(progress())
            IntOffset((fromX + (toX - fromX) * t).roundToInt(), (fromY + (toY - fromY) * t).roundToInt())
        }
        Text(showTitle, color = PageColour.dim, style = RiffArtist.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = spot.width(with(density) { fullShow.width.toDp() }).graphicsLayer {
                val p = progress(); val t = morphTravel(p)
                alpha = morphFaintCopyAlpha(p)
                val start = RiffChromeCollapse.miniArtist.fontSize.value / RiffArtist.title.fontSize.value
                val s = start + (1f - start) * t
                scaleX = s; scaleY = s; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
            })
    }
}
/** What is watched: its still until the picture moves, and the film's own pictures while a finger looks for a place. */
@Composable private fun BoxScope.EpisodeScreen(episode: Episode, film: EpisodeFilm?, length: Long, held: Boolean, at: () -> Long, playback: PlaybackGateway, zoom: VideoZoom? = null) {
    val moves = playback.state.video && playback.state.mediaId == "yt:" + episode.id
    val came = pictureCame(playback, episode.id, moves)
    if (moves) NativeSongVideo(playback, Modifier.fillMaxSize(), zoom = zoom)
    if (!came) EpisodePicture(episode.copy(picture = null), Modifier.align(Alignment.Center).aspectRatio(EPISODE_WIDE), null)
    val seen by animateFloatAsState(if (held || !came) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "film over the picture")
    if (seen > 0f) Box(Modifier.align(Alignment.Center).aspectRatio(EPISODE_WIDE).graphicsLayer { alpha = seen }) { FilmPicture(film, length, "episode_moment", at) }
}

@Composable private fun TopBar(still: Boolean, watch: Boolean, scrolled: () -> Boolean, tone: State<Color>, modifier: Modifier, progress: () -> Float, onMode: (Boolean) -> Unit, onClose: () -> Unit, onMore: () -> Unit) {
    val away by remember { derivedStateOf(scrolled) }; val shade by animateFloatAsState(if (away) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "episode bar")
    Row(Modifier.fillMaxWidth().graphicsLayer { alpha = motionRamp(progress(), .6f, 1f) }.drawBehind { if (shade > 0f) drawRect(Brush.verticalGradient(0f to tone.value, .8f to tone.value, 1f to Color.Transparent), alpha = shade) }
        .then(modifier).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = RiffSpace.rowPad, vertical = RiffSpace.item), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        val dark = Color.Black.copy(alpha = .28f)
        RoomButton(Icons.Rounded.KeyboardArrowDown, string(R.string.close_player), "episode_close", ground = dark, size = RiffSpace.touch, onClick = onClose)
        if (still) Box(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = .34f)).heightIn(min = RiffPodcast.control).padding(horizontal = RiffPodcast.findPad), contentAlignment = Alignment.Center) { Text(string(R.string.sound_only), color = White, style = RiffArtist.title) }
        else ListenWatch(watch) { uiHaptic(HapticCue.Selection); onMode(it) }
        RoomButton(Icons.Rounded.MoreHoriz, string(R.string.more_episode_options), "episode_more", ground = dark, size = RiffSpace.touch, onClick = onMore)
    }
}

/** Where it is, the chapter that is in, and what is left. */
@Composable private fun Clocks(length: Long, chapters: List<Chapter>, at: () -> Long, modifier: Modifier) {
    val now by rememberUpdatedState(at); val second by remember { derivedStateOf { now() / 1000 } }
    Row(modifier.fillMaxWidth().padding(horizontal = RiffPodcast.edge).padding(top = RiffSpace.item), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
        Text(episodeClock(second * 1000), color = White, style = RiffPodcast.line, maxLines = 1, modifier = Modifier.testTag("episode_at"))
        Text(chapters.getOrNull(chapterAt(chapters, second * 1000))?.title.orEmpty(), color = White, style = RiffPodcast.moment, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).testTag("episode_chapter"))
        Text(if (length > 0) "-" + episodeClock(length - second * 1000) else "", color = White, style = RiffPodcast.line, maxLines = 1, modifier = Modifier.testTag("episode_left"))
    }
}

@Composable private fun Controls(playback: PlaybackGateway, length: Long, modifier: Modifier, onSpeed: () -> Unit, onSkip: (Int) -> Unit, onQueue: () -> Unit) {
    val playing by remember(playback) { derivedStateOf { playback.state.wantsPlayback } }; val speed by remember(playback) { derivedStateOf { playback.state.speed } }
    Row(modifier.fillMaxWidth().padding(horizontal = RiffPodcast.edge, vertical = RiffPodcast.gap), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        val words = string(R.string.playback_speed)
        Box(Modifier.size(RiffPodcast.control).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onSpeed() }.semantics { contentDescription = words }.testTag("episode_speed"), contentAlignment = Alignment.Center) { Text(playbackSpeedLabel(speed), color = White, style = RiffArtist.button, maxLines = 1) }
        Skip(-EPISODE_BACK_S, length > 0, onSkip)
        RoomButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (playing) R.string.pause else R.string.play), "episode_play", ground = White, tint = Color.Black, size = RiffPodcast.play, iconSize = RiffPodcast.playIcon) { uiHaptic(); playback.toggle() }
        Skip(EPISODE_FORWARD_S, length > 0, onSkip)
        RoomButton(Icons.AutoMirrored.Rounded.QueueMusic, string(R.string.queue), "episode_queue", ground = Color.Transparent, size = RiffPodcast.control, onClick = { uiHaptic(); onQueue() })
    }
}
@Composable private fun Skip(seconds: Int, enabled: Boolean, onSkip: (Int) -> Unit) { val back = seconds < 0; val n = kotlin.math.abs(seconds); val words = string(if (back) R.string.back_n_seconds else R.string.forward_n_seconds, n)
    Box(Modifier.size(RiffPodcast.control).clip(CircleShape).clickable(enabled = enabled, role = Role.Button) { uiHaptic(if (back) HapticCue.SkipBack else HapticCue.Skip); onSkip(seconds) }.semantics(mergeDescendants = true) { contentDescription = words }.testTag(if (back) "episode_back" else "episode_forward"), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Replay, null, tint = White, modifier = Modifier.size(RiffPodcast.skipIcon).graphicsLayer { if (!back) scaleX = -1f })
        // The number is part of the icon and does not grow out of it.
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) { Text(n.toString(), color = White, style = RiffPodcast.skip, modifier = Modifier.padding(top = RiffSpace.progressLine)) } } }

/** Every chapter as long as its bar, the one playing filled as far as it was heard. */
@Composable private fun Chapters(chapters: List<Chapter>, length: Long, at: () -> Long, onSeek: (Long) -> Unit) {
    val now by rememberUpdatedState(at); val here by remember(chapters) { derivedStateOf { chapterAt(chapters, now()) } }
    fun end(i: Int) = chapters.getOrNull(i + 1)?.startMs ?: length.coerceAtLeast(chapters[i].startMs + 1)
    val longest = remember(chapters, length) { chapters.indices.maxOf { end(it) - chapters[it].startMs }.coerceAtLeast(1) }
    PodcastHead(string(R.string.chapters))
    chapters.forEachIndexed { i, chapter -> val share = ((end(i) - chapter.startMs).toFloat() / longest).coerceIn(LEAST_BAR, 1f)
        Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).drawBehind { val edge = RiffPodcast.chapterEdge.toPx(); val wide = size.width * share; val high = size.height - 2 * edge
            drawRect(Color.White.copy(alpha = .1f), Offset(0f, edge), Size(wide, high))
            val heard = if (i < here) 1f else if (i > here) 0f else ((now() - chapter.startMs).toFloat() / (end(i) - chapter.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
            if (heard > 0f) drawRect(Color.White.copy(alpha = .17f), Offset(0f, edge), Size(wide * heard, high)) }
            .clickable(role = Role.Button) { uiHaptic(HapticCue.Selection); onSeek(chapter.startMs) }.padding(horizontal = RiffPodcast.edge, vertical = RiffSpace.chipGap).testTag("episode_chapter_row"), verticalAlignment = Alignment.CenterVertically) {
            Text(episodeClock(chapter.startMs), color = White.copy(alpha = .85f), style = RiffPodcast.line, modifier = Modifier.widthIn(min = RiffPodcast.chapterTime))
            Text(chapter.title, color = White, style = if (i == here) RiffPodcast.title else RiffPodcast.chapter, modifier = Modifier.weight(1f).padding(start = RiffSpace.item)) } }
}
private const val LEAST_BAR = .03f
