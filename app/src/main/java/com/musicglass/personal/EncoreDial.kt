package com.musicglass.personal

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import java.time.DayOfWeek
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The light of each hour. */
private val SKY = listOf(0 to 0xFF2B3A8C, 5 to 0xFF4A4FA5, 7 to 0xFFF08A5D, 10 to 0xFF7CC4F2, 15 to 0xFF86C8EE, 18 to 0xFFFF8A4C, 20 to 0xFFA3509A, 22 to 0xFF3B3F94, 24 to 0xFF2B3A8C)
internal fun encoreSky(hour: Int): Color {
    val i = SKY.indexOfLast { it.first <= hour }.coerceAtMost(SKY.size - 2); val (from, a) = SKY[i]; val (to, b) = SKY[i + 1]
    return lerp(Color(a), Color(b), (hour - from).toFloat() / (to - from))
}

/** The day as a clock, midnight at the top. The ring is turned; the middle shows what was played most at that hour, in its light. */
@Composable internal fun EncoreDial(hours: List<EncoreHour>, week: List<LongArray>?, firstDay: DayOfWeek, onCover: (EncoreItem, CoverSpot?) -> Unit) {
    val best = hours.indices.maxByOrNull { hours[it].ms } ?: return; val top = hours[best].ms.coerceAtLeast(1).toFloat()
    var chosen by rememberSaveable(best) { mutableIntStateOf(best) }; val now = hours[chosen]; var weekShown by rememberSaveable { mutableStateOf(false) }
    val sky by animateColorAsState(encoreSky(chosen), GlassMotion.timed(GlassMotion.ambientMs, LocalMotionPolicy.current), label = "hour sky")
    val words = rememberTextMeasurer(); val whole = android.text.format.DateFormat.is24HourFormat(LocalContext.current); val holder = remember { SpotHolder() }
    val label = encoreHourLabel(chosen); val line = now.most?.let { string(R.string.encore_mostly, encoreDuration(now.ms), it.title) } ?: string(R.string.encore_never_at_hour)
    val glow = Modifier.drawBehind {
        val r = RiffEncorePage.sky.toPx() / 2; val middle = Offset(size.width / 2, RiffEncorePage.between.toPx() + r * .72f)
        drawCircle(Brush.radialGradient(listOf(sky.copy(alpha = .9f), sky.copy(alpha = 0f)), middle, r), r, middle)
    }
    Column(Modifier.fillMaxWidth().then(glow), horizontalAlignment = Alignment.CenterHorizontally) {
        EncoreHeading(string(R.string.encore_your_hour, encoreHourLabel(best)))
        Box(Modifier.padding(top = RiffSpace.section).padding(horizontal = RiffEncorePage.edge).widthIn(max = RiffEncorePage.clock).fillMaxWidth().aspectRatio(1f)
            .pointerInput(hours) {
                awaitEachGesture {
                    val down = awaitFirstDown(); val r = size.width / 2f; val out = down.position - Offset(r, r); val far = hypot(out.x, out.y)
                    if (far / r !in RING_FROM..RING_TO) return@awaitEachGesture
                    fun turn(at: Offset) { val h = Math.floorMod((atan2(at.x - r, r - at.y) / PI * 12).roundToInt(), 24); if (h != chosen) { chosen = h; uiHaptic(HapticCue.Selection) } }
                    // A tap chooses an hour, and a finger that goes along the ring turns it; one that crosses the ring scrolls the page.
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture; if (change.isConsumed) return@awaitEachGesture
                        val by = change.position - down.position
                        if (!change.pressed) { change.consume(); turn(change.position); return@awaitEachGesture }
                        if (by.getDistance() < viewConfiguration.touchSlop) continue
                        if (abs(by.x * out.x + by.y * out.y) > abs(by.x * out.y - by.y * out.x)) return@awaitEachGesture
                        change.consume(); turn(change.position); break
                    }
                    drag(down.id) { it.consume(); turn(it.position) }
                }
            }
            .drawWithContent {
                val k = size.width / 340f
                for (h in 0..23) {
                    val ms = hours[h].ms; val long = if (ms > 0) 3f + 36f * sqrt(ms / top) else 5f; val r = (114f + long / 2) * k
                    drawArc(if (h == chosen) Pink else White.copy(alpha = if (ms > 0) .62f else .2f), h * 15f - 96f, 12f, false, Offset(center.x - r, center.y - r), Size(r * 2, r * 2), style = Stroke(long * k))
                }
                for (h in listOf(0, 6, 12, 18)) {
                    val text = words.measure((if (whole) h else if (h % 12 == 0) 12 else h % 12).toString(), RiffEncorePage.mark.copy(color = White)); val a = h * PI / 12
                    drawText(text, topLeft = Offset(center.x + (164 * k * sin(a)).toFloat() - text.size.width / 2f, center.y - (164 * k * cos(a)).toFloat() - text.size.height / 2f))
                }
                drawContent()
            }
            .semantics { contentDescription = string(R.string.encore_hour_of_day); stateDescription = "$label, $line"; progressBarRangeInfo = ProgressBarRangeInfo(chosen.toFloat(), 0f..23f, 22); setProgress { chosen = it.roundToInt().coerceIn(0, 23); true } }
            .testTag("encore_dial"), Alignment.Center) {
            Box(Modifier.fillMaxSize(MIDDLE).spot(holder).shadow(RiffSpace.section, CircleShape).background(RiffEncorePage.plain)
                .then(now.most?.let { item -> Modifier.clickable(onClickLabel = item.title) { uiHaptic(); onCover(item, holder.spot()) } } ?: Modifier)) { now.most?.let { CatalogArtwork(it.artwork, it.key, Modifier.fillMaxSize()) } }
        }
        Column(Modifier.padding(top = RiffSpace.block).padding(horizontal = RiffEncorePage.edge).heightIn(min = RiffEncorePage.clockWords).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = White, style = RiffEncorePage.hour)
            Text(line, color = RiffEncorePage.soft, style = RiffEncorePage.detail, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
        if (week != null) {
            Box(Modifier.padding(top = RiffSpace.item)) { ChoiceChip(string(R.string.encore_by_weekday), weekShown, "encore_by_weekday", RiffEncorePage.chip) { uiHaptic(HapticCue.Selection); weekShown = !weekShown } }
            if (weekShown) Box(Modifier.encoreColumn().padding(top = RiffSpace.block)) { EncoreWeekHeat(week, firstDay) }
        }
    }
}
/** Where the ring lies, as shares of the clock's radius, and how large its middle is. */
private const val RING_FROM = .64f
private const val RING_TO = 1.1f
private const val MIDDLE = .63f
