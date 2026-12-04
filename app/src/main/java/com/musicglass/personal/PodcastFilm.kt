package com.musicglass.personal

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt

/** The film of [episode]; null until it is there, and where there is none. One request for an episode, never for one that only passes by. */
@Composable internal fun rememberFilm(episode: Episode?, provider: YouTubeMusicProvider): EpisodeFilm? {
    val store = provider.films; val id = episode?.id; var film by remember(id) { mutableStateOf(id?.let(store::known)) }
    LaunchedEffect(id) { if (film == null && episode != null) { kotlinx.coroutines.delay(PASSING_MS); film = store.film(episode.id, episode.seconds * 1000L) } }
    return film
}
private const val PASSING_MS = 350L

/**
 * An episode as a strip of its own pictures that runs under a fixed mark: dragging it looks inside, or moves in what plays. Without
 * pictures it is the same strip, empty, with its chapters marked.
 */
@Composable internal fun FilmStrip(film: EpisodeFilm?, lengthMs: Long, chapters: List<Chapter>, label: String, tag: String, at: () -> Long, modifier: Modifier = Modifier, onStart: () -> Unit = {}, onEnd: () -> Unit = {}, onMove: (Long) -> Unit) {
    val density = LocalDensity.current; val frame = with(density) { RiffPodcast.frame.toPx() }; val whole = frame * FILM_FRAMES
    val pictures = remember(film) { mutableStateMapOf<Int, ImageBitmap>() }
    val now by rememberUpdatedState(at); val move by rememberUpdatedState(onMove); val length by rememberUpdatedState(lengthMs)
    if (film != null) LaunchedEffect(film) { snapshotFlow { frameAt(now(), lengthMs) }.collectLatest { middle ->
        // From the middle out: what is on screen first.
        (0..AROUND).flatMap { listOf(middle + it, middle - it) }.distinct().filter { it in 0 until FILM_FRAMES && it !in pictures }.forEach { k -> film.picture(k, large = false)?.let { pictures[k] = it } } } }
    val second by remember(lengthMs) { derivedStateOf { (now() / 1000).toInt() } }
    val words = episodeClock(second * 1000L).let { time -> chapters.getOrNull(chapterAt(chapters, second * 1000L))?.let { string(R.string.x_comma_x, time, it.title) } ?: time }
    val held = remember { longArrayOf(0L) }; val rest = remember { floatArrayOf(0f) }
    Box(modifier.fillMaxWidth().height(RiffPodcast.film).clipToBounds()
        .semantics { contentDescription = label; stateDescription = words; progressBarRangeInfo = ProgressBarRangeInfo(second.toFloat(), 0f..(lengthMs / 1000f).coerceAtLeast(1f)); setProgress { to -> onStart(); move((to * 1000).toLong().coerceIn(0, lengthMs)); onEnd(); true } }
        .testTag(tag)
        .draggable(rememberDraggableState { dx -> rest[0] -= dx / whole * length; move((held[0] + rest[0].toLong()).coerceIn(0, (length - 1000).coerceAtLeast(0))) }, Orientation.Horizontal, enabled = lengthMs > 0,
            onDragStarted = { onStart(); held[0] = now(); rest[0] = 0f }, onDragStopped = { onEnd() })
        .drawBehind { drawFilm(pictures, if (lengthMs > 0) now().toFloat() / lengthMs else 0f, frame, film?.still == true, chapters, lengthMs) })
}
/** Pictures to each side of the middle that are fetched: what a phone shows. */
private const val AROUND = 4

private fun DrawScope.drawFilm(pictures: Map<Int, ImageBitmap>, part: Float, frame: Float, still: Boolean, chapters: List<Chapter>, lengthMs: Long) {
    drawRect(RiffPodcast.celluloid)
    val start = size.width / 2 - part * frame * FILM_FRAMES; val top = RiffPodcast.holes.toPx(); val high = size.height - 2 * top; val gap = RiffPodcast.frameGap.toPx()
    for (k in 0 until FILM_FRAMES) { val x = start + k * frame; if (x > size.width || x + frame < 0) continue
        val place = IntOffset((x + gap).roundToInt(), top.roundToInt()); val room = IntSize((frame - 2 * gap).roundToInt(), high.roundToInt())
        val picture = pictures[k]
        if (picture != null) drawImage(picture, dstOffset = place, dstSize = room, alpha = if (still) STILL_LIGHT else 1f, filterQuality = FilterQuality.Medium)
        else drawRect(PageColour.slot, Offset(place.x.toFloat(), place.y.toFloat()), Size(room.width.toFloat(), room.height.toFloat())) }
    // The holes run with the film.
    val step = RiffPodcast.holeStep.toPx(); val hole = Size(RiffPodcast.hole.toPx(), RiffPodcast.holeHigh.toPx()); val edge = RiffPodcast.holeEdge.toPx()
    var x = (start % step + step) % step - step
    while (x < size.width) { if (x + hole.width > start && x < start + frame * FILM_FRAMES) { drawRect(HOLE, Offset(x, edge), hole); drawRect(HOLE, Offset(x, size.height - edge - hole.height), hole) }; x += step }
    if (lengthMs > 0) chapters.forEach { c -> if (c.startMs > 0) { val at = start + c.startMs.toFloat() / lengthMs * frame * FILM_FRAMES; val wide = RiffPodcast.mark.toPx()
        drawRect(Color.Black.copy(alpha = .4f), Offset(at - wide, 0f), Size(wide * 2, size.height)); drawRect(Color.White.copy(alpha = .8f), Offset(at - wide / 2, 0f), Size(wide, size.height)) } }
    val needle = RiffPodcast.needle.toPx(); val middle = size.width / 2
    drawRect(Pink.copy(alpha = .28f), Offset(middle - needle * 1.5f, 0f), Size(needle * 3, size.height))
    drawRoundRect(Pink, Offset(middle - needle / 2, 0f), Size(needle, size.height), CornerRadius(needle / 2))
}
private const val STILL_LIGHT = .55f
private val HOLE = Color.White.copy(alpha = .34f)

/** The large picture of the moment [at], one fading into the next. Nothing until the first is there. */
@Composable internal fun FilmPicture(film: EpisodeFilm?, lengthMs: Long, tag: String, at: () -> Long) {
    if (film == null || film.still) return
    val now by rememberUpdatedState(at); val k by remember(film) { derivedStateOf { frameAt(now(), lengthMs) } }
    var shown by remember(film) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(film, k) { film.picture(k, large = true)?.let { shown = it } }
    if (shown != null) Crossfade(shown, Modifier.fillMaxSize().testTag(tag), GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "film picture") { it?.let { picture -> Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
}

/** "1:02:03", "4:05". */
internal fun episodeClock(ms: Long) = trackLength(ms.coerceAtLeast(0))
/** "28 min", "1 h 5 min", "2 h". */
internal fun episodeSpan(seconds: Int): String { val minutes = maxOf(1, (seconds + 30) / 60)
    return when { minutes < 60 -> string(R.string.collection_length_minutes, minutes); minutes % 60 == 0 -> string(R.string.n_h, minutes / 60); else -> string(R.string.collection_length_hours, minutes / 60, minutes % 60) } }
/** No moving pictures on mobile data or with Data Saver: they are fetched only when a finger asks for one. */
@Composable internal fun rememberMayFetchFilms(): Boolean { val context = LocalContext.current; return remember(context) { !MeteredNetwork.metered(context) && !dataSaverOn(context) } }
