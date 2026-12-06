package com.musicglass.personal

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * "How long have you got?": a ruler of minutes with a mark for every episode at its real length. It is pulled to the time one has;
 * the episodes that fill it best stand up and are listed below.
 */
@Composable internal fun PodcastRuler(all: List<Episode>, places: Map<String, EpisodePlace>, onPlay: (Episode) -> Unit) {
    val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current; val perMinute = with(LocalDensity.current) { RiffPodcast.minute.toPx() }
    var kept by rememberSaveable { mutableIntStateOf(FIRST) }; val at = remember { Animatable(kept.toFloat()) }; var going by remember { mutableStateOf<Job?>(null) }
    val minutes by remember { derivedStateOf { at.value.roundToInt().coerceIn(RULER_LEAST, RULER_MOST) } }
    LaunchedEffect(minutes) { kept = minutes }
    val picks = remember(all, minutes) { rulerPicks(all, minutes) }; val fits = remember(all, minutes) { rulerFits(all, minutes) }
    val span = episodeSpan(minutes * 60); val fitWords = if (fits == 0) string(R.string.nothing_this_short) else quantity(R.plurals.n_episodes_fit, fits); val label = string(R.string.minutes_you_have)
    fun go(to: Int) { going?.cancel(); going = scope.launch { at.animateTo(to.coerceIn(RULER_LEAST, RULER_MOST).toFloat(), GlassMotion.thrown(motion)) } }
    Column(Modifier.fillMaxWidth().testTag("podcast_ruler")) {
        PodcastHead(string(R.string.how_long_have_you_got))
        Row(Modifier.fillMaxWidth().padding(horizontal = RiffPodcast.edge), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            // The numbers large, their units small.
            Text(buildAnnotatedString { span.split(' ').forEachIndexed { i, word -> if (word.any(Char::isDigit)) append(if (i > 0) " $word" else word) else withStyle(SpanStyle(fontSize = RiffPodcast.unit)) { append(" $word") } } }, color = White, style = RiffPodcast.minutes, maxLines = 1, modifier = Modifier.testTag("ruler_minutes"))
            Text(fitWords, color = PageColour.dim, style = RiffArtist.small, modifier = Modifier.padding(bottom = RiffSpace.item).testTag("ruler_fits"))
        }
        val measurer = rememberTextMeasurer(); val style = RiffPodcast.tick
        val words = remember(measurer, style) { (15..RULER_MOST step 15).associateWith { m -> measurer.measure(if (m < 60) m.toString() else "${m / 60}h" + (if (m % 60 == 0) "" else m % 60), style) } }
        val rise = remember { Animatable(1f) }; var were by remember { mutableStateOf<Set<String>>(emptySet()) }; var are by remember { mutableStateOf<Set<String>>(emptySet()) }
        LaunchedEffect(picks) { val now = picks.mapTo(HashSet()) { it.id }; if (now == are) return@LaunchedEffect; were = are; are = now; rise.snapTo(0f); rise.animateTo(1f, GlassMotion.pop(motion)) }
        Box(Modifier.fillMaxWidth().height(RiffPodcast.ruler)
            .semantics { contentDescription = label; stateDescription = "$span, $fitWords"; progressBarRangeInfo = ProgressBarRangeInfo(minutes.toFloat(), RULER_LEAST.toFloat()..RULER_MOST.toFloat(), (RULER_MOST - RULER_LEAST) / 5 - 1); setProgress { go(it.roundToInt()); true } }
            .testTag("ruler")
            .draggable(rememberDraggableState { dx -> scope.launch { at.snapTo((at.value - dx / perMinute).coerceIn(RULER_LEAST.toFloat(), RULER_MOST.toFloat())) } }, Orientation.Horizontal, onDragStarted = { going?.cancel() },
                onDragStopped = { v -> go((at.value - v / perMinute * COAST).roundToInt()) })
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent { drawRuler(all, at.value, words, were, are, rise.value)
                drawRect(Brush.horizontalGradient(0f to Color.Transparent, .18f to Color.Black, .82f to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn) })
        Column(Modifier.fillMaxWidth().heightIn(min = RiffPodcast.row * RULER_PICKS)) { picks.forEach { e -> key(e.id) { EpisodeRow(e, episodeSpan(e.seconds), e.show, places[e.id], "ruler_pick") { onPlay(e) } } } }
    }
}
private const val FIRST = 45
/** A push goes on for this part of a second. */
private const val COAST = .2f

private fun DrawScope.drawRuler(all: List<Episode>, at: Float, words: Map<Int, TextLayoutResult>, were: Set<String>, are: Set<String>, rise: Float) {
    val minute = RiffPodcast.minute.toPx(); val zero = size.width / 2 - at * minute; val ground = size.height - RiffPodcast.tickUnder.toPx(); val wide = RiffPodcast.mark.toPx()
    for (m in RULER_LEAST..RULER_MOST step 5) { val x = zero + m * minute; if (x < -minute * 10 || x > size.width + minute * 10) continue
        val long = m % 15 == 0; val high = (if (long) RiffPodcast.tickLong else RiffPodcast.tickShort).toPx()
        drawRect(Color.White.copy(alpha = if (long) .75f else .35f), Offset(x - wide / 2, ground - high), Size(wide, high))
        words[m]?.let { drawText(it, topLeft = Offset(x - it.size.width / 2, size.height - it.size.height - wide)) } }
    val foot = size.height - RiffPodcast.markUnder.toPx(); val bar = RiffPodcast.markWide.toPx(); val low = RiffPodcast.markLow.toPx(); val tall = RiffPodcast.markTall.toPx()
    fun mark(e: Episode, up: Float) { val x = zero + e.seconds / 60f * minute; if (x < -bar || x > size.width + bar) return; val high = low + (tall - low) * up
        drawRoundRect(lerp(MARK, Pink, up.coerceIn(0f, 1f)), Offset(x - bar / 2, foot - high), Size(bar, high), CornerRadius(bar / 2)) }
    all.forEach { if (it.id !in are) mark(it, if (it.id in were) 1f - rise.coerceIn(0f, 1f) else 0f) }
    all.forEach { if (it.id in are) mark(it, if (it.id in were) 1f else rise) }
    val needle = RiffPodcast.needle.toPx(); drawRoundRect(Pink, Offset(size.width / 2 - needle / 2, wide), Size(needle, ground - wide), CornerRadius(needle / 2))
}
private val MARK = Color.White.copy(alpha = .6f)

/** A section's name on the Podcasts pages. */
@Composable internal fun PodcastHead(title: String) = Text(title, color = White, style = RiffPodcast.head, modifier = Modifier.fillMaxWidth().padding(start = RiffPodcast.edge, end = RiffPodcast.edge, top = RiffPodcast.between, bottom = RiffPodcast.gap).semantics { heading() })
