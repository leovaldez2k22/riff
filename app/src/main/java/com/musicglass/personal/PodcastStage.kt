package com.musicglass.personal

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The newest episode of each show as wide pictures in a loop. Under the front one runs its film: pulling it looks inside, and
 * Listen and Watch start where it was left. [moving]: whether the front picture may play through its film by itself.
 */
@Composable internal fun PodcastStage(episodes: List<Episode>, shows: PodcastShows, places: Map<String, EpisodePlace>, provider: YouTubeMusicProvider, moving: () -> Boolean, onFront: (Episode) -> Unit, onShow: (String, String) -> Unit, onPlay: (Episode, Boolean?, Long?) -> Unit) {
    val n = episodes.size; val scope = rememberCoroutineScope(); val density = LocalDensity.current; val motion = LocalMotionPolicy.current
    // Shows that are found later come in at the end, so the one in front stays.
    val pos = remember { Animatable(0f) }; val pulled = remember { floatArrayOf(0f) }; var going by remember { mutableStateOf<Job?>(null) }
    val front by remember(n) { derivedStateOf { shelfFront(pos.value, n) } }
    val episode = episodes[front]; val known = places[episode.id]
    // Where the film stands, and whether it was put there.
    var look by remember(episode.id) { mutableLongStateOf(known?.resumeMs ?: 0L) }; var picked by remember(episode.id) { mutableStateOf((known?.resumeMs ?: 0L) > 0) }; var held by remember { mutableStateOf(false) }
    val film = rememberFilm(episode, provider); val length = episode.seconds * 1000L; val parts = remember(episode.id) { chapters(episode.about, length) }
    LaunchedEffect(episode.id) { onFront(episode) }
    fun go(to: Float, velocity: Float = 0f) { going?.cancel(); going = scope.launch { pos.animateTo(to, GlassMotion.thrown(motion), velocity) } }
    fun step(by: Int) { uiHaptic(HapticCue.Selection); go(shelfRest(pos.targetValue.roundToInt() + by.toFloat(), n)) }
    fun start(watch: Boolean?) = onPlay(episode, watch, if (picked) look.coerceAtLeast(1) else null)

    val owner = LocalLifecycleOwner.current; val mayFetch = rememberMayFetchFilms(); val may by rememberUpdatedState(moving)
    var previewing by remember(episode.id) { mutableStateOf(false) }
    if (film != null && !film.still && !picked && !held && !motion.reduced && mayFetch) LaunchedEffect(film) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        delay(BEFORE_MS); var last = withFrameNanos { it }
        while (isActive) { withFrameNanos { now -> val passed = (now - last) / 1_000_000; last = now
            if (may()) { previewing = true; look = (look + passed * length / THROUGH_MS).let { if (it >= length - 1000) 0 else it } } }
            delay(if (may()) CALM_SLEEP_MS else COVERED_MS) } } }

    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = min(if (maxWidth > RiffPodcast.roomy) RiffPodcast.cardWide else RiffPodcast.card, maxWidth * CARD_SHARE); val high = wide / EPISODE_WIDE
            val perCard = with(density) { (wide * DRAG).toPx() }
            Box(Modifier.fillMaxWidth().height(high).testTag("podcast_stage")
                .onPreviewKeyEvent { e -> if (e.type != KeyEventType.KeyDown || e.key != Key.DirectionLeft && e.key != Key.DirectionRight) false else { step(if (e.key == Key.DirectionRight) 1 else -1); true } }
                .draggable(rememberDraggableState { dx -> pulled[0] -= dx / perCard; val to = shelfPull(pulled[0], n); scope.launch { pos.snapTo(to) } }, Orientation.Horizontal, enabled = n > 1,
                    onDragStarted = { going?.cancel(); pulled[0] = pos.value }, onDragStopped = { v -> go(shelfRest(pos.value + shelfFlick(-v / perCard), n), -v / perCard) }), contentAlignment = Alignment.TopCenter) {
                val near by remember(n) { derivedStateOf { (0 until n).filter { abs(shelfOff(it, pos.value, n)) <= FAR } } }
                near.forEach { i -> val card = episodes[i]; key(card.id) { val isFront = i == front
                    StageCard(card, isFront, places[card.id], { shelfOff(i, pos.value, n) }, Modifier.size(wide, high), ::step, onTap = { if (isFront) start(null) else step(shelfOff(i, pos.value.roundToInt().toFloat(), n).roundToInt()) }) {
                        if (isFront && (picked || previewing)) FilmPicture(film, length, "stage_picture") { look } }
                } }
            }
        }
        FilmStrip(film, length, parts, string(R.string.look_inside), "stage_film", { look }, onStart = { held = true; picked = true }, onEnd = { held = false }) { look = it }
        InsideLine(picked, film?.still == true, parts, { look }) { picked = false; previewing = false; look = 0 }
        Column(Modifier.padding(horizontal = RiffPodcast.edge).semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(episode.title, color = White, style = RiffPodcast.episode, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("stage_title"))
            val show = shows.show(episode.showId)
            Row(Modifier.fillMaxWidth().heightIn(min = RiffPodcast.who).clip(RoundedCornerShape(RiffPodcast.smallCorner)).clickable(enabled = episode.showId != null, role = Role.Button) { uiHaptic(); episode.showId?.let { onShow(it, episode.show) } }.testTag("stage_show"), verticalAlignment = Alignment.CenterVertically) {
                CatalogArtwork(show?.cover, episode.showId ?: episode.id, modifier = Modifier.size(RiffPodcast.showSmall).clip(RoundedCornerShape(RiffPodcast.smallCorner)))
                Column(Modifier.weight(1f).padding(horizontal = RiffPodcast.gap)) {
                    Text(episode.show, color = White, style = RiffArtist.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(episodeSpan(episode.seconds).takeIf { episode.seconds > 0 }, episode.age, episode.views).joinToString(" · "), color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (episode.showId != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = White)
            }
            Row(Modifier.fillMaxWidth().padding(top = RiffSpace.tight), horizontalArrangement = Arrangement.spacedBy(RiffPodcast.gap)) {
                StartButton(Icons.Rounded.Headphones, R.string.listen, "stage_listen", true, Modifier.weight(1f)) { start(false) }
                if (film?.still != true) StartButton(Icons.Rounded.Visibility, R.string.watch, "stage_watch", false, Modifier.weight(1f)) { start(true) }
            }
        }
    }
}
/** The front picture rests before it starts to move, and then shows its whole film in this time. */
private const val BEFORE_MS = 900L; private const val THROUGH_MS = 34_000L; private const val COVERED_MS = 400L
internal const val EPISODE_WIDE = 16f / 9f
private const val CARD_SHARE = .8f; private const val DRAG = .8f; private const val FAR = 2.3f; private const val CAMERA = 12f
/** How far the neighbours stand to the side, of a card's width, and those behind them after that; how they turn, shrink and darken. */
private const val BESIDE = .754f; private const val BEHIND = .224f; private const val TURN = 38f; private const val SMALLER = .1f; private const val DARKER = .42f; private const val DARKEST = .6f

@Composable private fun StageCard(episode: Episode, front: Boolean, place: EpisodePlace?, off: () -> Float, size: Modifier, onStep: (Int) -> Unit, onTap: () -> Unit, picture: @Composable () -> Unit) {
    val next = string(R.string.next_episode); val before = string(R.string.episode_before)
    Box(Modifier.layout { measurable, limits -> val it = measurable.measure(limits); layout(it.width, it.height) { it.place(0, 0, ON_TOP - abs(off())) } }
        .then(size).graphicsLayer { val d = off(); val q = d.coerceIn(-1f, 1f); val scale = 1f / (1f + SMALLER * minOf(abs(d), 2f)); scaleX = scale; scaleY = scale
            translationX = (q * BESIDE + (d - q) * BEHIND) * this.size.width * scale; rotationY = -q * TURN; cameraDistance = CAMERA }
        .drawWithContent { drawContent(); val dark = (abs(off()) * DARKER).coerceAtMost(DARKEST); if (dark > 0f) drawRect(Color.Black.copy(alpha = dark)) }
        .semantics { if (front) customActions = listOf(CustomAccessibilityAction(next) { onStep(1); true }, CustomAccessibilityAction(before) { onStep(-1); true }) }
        .cardPeek(remember(episode) { episode.card() }, RiffPodcast.cardCorner, onTap).background(Color.Black).testTag(if (front) "stage_front" else "stage_side")) {
        EpisodePicture(episode, Modifier.fillMaxSize(), episode.title); picture()
        PlaceBar(place)
    }
}
private const val ON_TOP = 50f
/** How far it has been heard, along the bottom of its picture. */
@Composable internal fun BoxScope.PlaceBar(place: EpisodePlace?) { if (place != null && place.part > 0f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(place.part).height(RiffPodcast.bar).background(Pink)) }
/** An episode's wide picture; a dark place while it loads and without one. */
@Composable internal fun EpisodePicture(episode: Episode, modifier: Modifier, label: String? = null) =
    AsyncImage(episode.picture ?: "https://i.ytimg.com/vi/${episode.id}/hqdefault.jpg", label, modifier.background(PageColour.slot), contentScale = ContentScale.Crop)

@Composable internal fun StartButton(icon: ImageVector, label: Int, tag: String, light: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Row(modifier.heightIn(min = RiffArtist.action).clip(CircleShape).background(if (light) White else White.copy(alpha = .2f)).clickable(role = Role.Button) { uiHaptic(); onClick() }.testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.CenterHorizontally)) {
        val ink = if (light) Color.Black else White; Icon(icon, null, tint = ink, modifier = Modifier.size(RiffRadio.choiceIcon)); Text(string(label), color = ink, style = RiffArtist.button, maxLines = 1) }

/** Under the film: the moment in front, its chapter, and the way back to the start. */
@Composable private fun InsideLine(picked: Boolean, still: Boolean, chapters: List<Chapter>, at: () -> Long, onStart: () -> Unit) {
    val now by rememberUpdatedState(at); val second by remember { derivedStateOf { now() / 1000 } }
    Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).padding(horizontal = RiffPodcast.edge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Text(string(if (picked && second > 0) R.string.starts_at_x else R.string.inside_x, episodeClock(second * 1000)), color = White, style = RiffPodcast.moment, maxLines = 1, modifier = Modifier.testTag("stage_moment"))
        Text(chapters.getOrNull(chapterAt(chapters, second * 1000))?.title ?: if (still) string(R.string.sound_only) else "", color = White.copy(alpha = .9f), style = RiffPodcast.line, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (picked && second > 0) Box(Modifier.heightIn(min = RiffSpace.touch).clickable(role = Role.Button) { uiHaptic(); onStart() }.testTag("stage_from_start"), contentAlignment = Alignment.Center) { Text(string(R.string.from_the_start), color = White, style = RiffPodcast.moment, maxLines = 1) }
    }
}

/** The stage's place while it loads: the front episode, the two beside it as they turn away, and the film. */
@Composable internal fun Bones.PodcastStageBones() = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val wide = min(if (maxWidth > RiffPodcast.roomy) RiffPodcast.cardWide else RiffPodcast.card, maxWidth * CARD_SHARE); val high = wide / EPISODE_WIDE
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(high), Alignment.TopCenter) {
            floatArrayOf(-1f, 1f).forEach { q -> Slab(Modifier.size(wide, high).graphicsLayer { val scale = 1f / (1f + SMALLER); scaleX = scale; scaleY = scale; alpha = 1f - DARKER
                translationX = q * BESIDE * this.size.width * scale; rotationY = -q * TURN; cameraDistance = CAMERA }, RiffPodcast.cardCorner) }
            // The front one stands before them.
            Box(Modifier.size(wide, high).clip(RoundedCornerShape(RiffPodcast.cardCorner)).background(RiffPodcast.celluloid)); Slab(Modifier.size(wide, high), RiffPodcast.cardCorner)
        }
        Slab(Modifier.fillMaxWidth().height(RiffPodcast.film), Dp.Hairline)
    }
}
