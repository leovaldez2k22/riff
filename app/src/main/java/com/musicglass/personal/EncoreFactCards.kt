package com.musicglass.personal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.rememberAsyncImagePainter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle as DayStyle
import java.util.Locale
import kotlin.math.min

/** A day inside a sentence: its weekday in a week, its date in anything longer. */
internal fun encoreFactDay(day: LocalDate, range: EncoreRange, today: LocalDate, locale: Locale = Locale.getDefault()) =
    if (range == EncoreRange.Week) day.dayOfWeek.getDisplayName(DayStyle.FULL, locale) else encoreShortDay(day, today, locale)

/** What a card says. */
internal fun encoreFactWords(fact: EncoreFact, range: EncoreRange, today: LocalDate): String = when (fact) {
    is EncoreFact.Repeat -> if (range == EncoreRange.Day) string(R.string.encore_fact_repeat_day, fact.song.title, fact.times) else string(R.string.encore_fact_repeat_on, fact.song.title, fact.times, encoreFactDay(fact.day, range, today))
    is EncoreFact.Late -> string(R.string.encore_fact_late, fact.song.title)
    is EncoreFact.Session -> (if (range == EncoreRange.Day) string(R.string.encore_fact_session_day, fact.songs) else string(R.string.encore_fact_session_on, fact.songs, encoreFactDay(fact.day, range, today))) + " " +
        if (fact.first == fact.last) string(R.string.encore_fact_session_same, fact.first) else string(R.string.encore_fact_session_from, fact.first, fact.last)
    is EncoreFact.Skipped -> string(R.string.encore_fact_skipped, fact.song.title, fact.times)
    is EncoreFact.Met -> string(R.string.encore_fact_met, fact.artist.title, encoreDuration(fact.ms))
    is EncoreFact.Finished -> string(R.string.encore_fact_finished)
    is EncoreFact.Streak -> string(R.string.encore_fact_streak)
    is EncoreFact.Kind -> string(R.string.encore_fact_kind, encorePersonalityName(fact.personality), encorePersonalityRule(fact.personality))
}

/** Cards that slide over one another: each stops under the top of the page and the next one covers it. */
@Composable internal fun EncoreFactCards(facts: List<EncoreFact>, range: EncoreRange, today: LocalDate, list: LazyListState, itemKey: String, top: Dp, onOpen: (EncoreItem, CoverSpot?) -> Unit) {
    val density = LocalDensity.current; val high = RiffEncorePage.fact + RiffEncorePage.factWords * density.fontScale.coerceAtLeast(1f)
    val step = with(density) { (high + RiffEncorePage.factGap).toPx() }; val card = with(density) { high.toPx() }; val peek = with(density) { RiffEncorePage.factPeek.toPx() }; val from = with(density) { (top + RiffEncorePage.factTop).toPx() }
    val start = remember { mutableFloatStateOf(0f) }
    // Where the first card lies on the screen, from the page's own list.
    fun lies() = (list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == itemKey }?.offset ?: 0) + list.layoutInfo.beforeContentPadding + start.floatValue
    val motion = LocalMotionPolicy.current
    val near by remember(list, facts) { derivedStateOf { val at = ((from - lies()) / step).toInt(); at - 1..at + 3 } }
    val whole = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(Modifier.fillMaxWidth().onPlaced { whole[0] = it }) { Column(Modifier.fillMaxWidth().padding(top = RiffEncorePage.between)) {
        EncoreHeading(string(R.string.encore_only_you))
        Column(Modifier.encoreColumn().padding(top = RiffEncorePage.factGap).onPlaced { start.floatValue = whole[0]?.localPositionOf(it, Offset.Zero)?.y ?: 0f }, verticalArrangement = Arrangement.spacedBy(RiffEncorePage.factGap)) {
            facts.forEachIndexed { i, fact -> val holder = remember(i) { SpotHolder() }
                Box(Modifier.fillMaxWidth().graphicsLayer {
                    // Only where a whole card can be read above the player and the tabs.
                    val room = list.layoutInfo.run { viewportSize.height - afterContentPadding }; val whole = facts.size * step; val mine = i * step
                    if (motion.reduced || room < from + card) return@graphicsLayer
                    fun held(j: Int) = (from + j * peek - lies() - j * step).coerceIn(0f, whole - step - j * step + 0f)
                    translationY = held(i)
                    // The card behind steps back a little as the next one covers it.
                    if (i < facts.lastIndex) { val apart = (i + 1) * step + held(i + 1) - mine - translationY; val k = (1 - apart / step).coerceIn(0f, 1f); scaleX = 1 - .06f * k; scaleY = scaleX; transformOrigin = TransformOrigin(.5f, 0f) }
                }.spot(holder)) { FactCard(fact, encoreFactWords(fact, range, today), high, i in near, i) { fact.song?.let { item -> uiHaptic(); onOpen(item, holder.spot()?.let { CoverSpot(it.middle, it.size * .6f) }) } } }
            }
        }
    } }
}

@Composable private fun FactCard(fact: EncoreFact, words: String, high: Dp, near: Boolean, place: Int, onOpen: () -> Unit) {
    val night = fact is EncoreFact.Late || (fact as? EncoreFact.Kind)?.personality == EncorePersonality.NightOwl; val morning = (fact as? EncoreFact.Kind)?.personality == EncorePersonality.EarlyBird
    val url = fact.song?.artwork; val tone = pageTone(rememberArtworkTargetColorState(url).value)
    val ground = when { night -> NIGHT; morning -> MORNING; else -> Brush.linearGradient(listOf(lerp(tone, Color.White, .14f), lerp(tone, Color.Black, .2f))) }; val shape = RoundedCornerShape(RiffEncorePage.factCorner)
    // Kept as one picture while it slides: the covers on it, each turned and with a shadow, are too much to draw again in every frame.
    BoxWithConstraints(Modifier.fillMaxWidth().height(high).shadow(RiffSpace.item, shape).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.background(ground).clickable(enabled = fact.song != null, role = Role.Button, onClick = onOpen).testTag("encore_fact_$place")) {
        val wide = maxWidth; val k = min(wide.value / 353f, 1.25f)
        if (near) Box(Modifier.fillMaxWidth().height(RiffEncorePage.factStage)) { if (night) Light(MOON, .5f, k) else if (morning) Light(SUN, .7f, k); Stage(fact, k, wide) }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = RiffEncorePage.factEdge, vertical = RiffSpace.section), Alignment.BottomStart) { Text(words, color = White, style = RiffEncorePage.says, maxLines = 4, overflow = TextOverflow.Ellipsis) }
    }
}
private val NIGHT = Brush.radialGradient(0f to Color(0xFF4F63B8), .46f to Color(0xFF1B2350), 1f to Color(0xFF0D1128), center = Offset(760f, 220f), radius = 1300f)
private val MORNING = Brush.verticalGradient(listOf(Color(0xFF2B3A6B), Color(0xFF9A4A5C), Color(0xFF8A4A22)))
private val MOON = listOf(Color(0xFFFFFDF2), Color(0xFFD9DCF2))
private val SUN = listOf(Color(0xFFFFF3C4), Color(0xFFFFB84D))

@Composable private fun BoxScope.Light(colours: List<Color>, glow: Float, k: Float) = Canvas(Modifier.align(Alignment.TopEnd).padding(top = (34 * k).dp, end = (34 * k).dp).size(RiffEncorePage.moon)) {
    val r = size.width / 2; drawCircle(Brush.radialGradient(listOf(colours.last().copy(alpha = glow), Color.Transparent), center, r * 3.2f), r * 3.2f); drawCircle(Brush.radialGradient(colours, Offset(r * .72f, r * .72f), r * 1.2f), r) }

/** A picture of the stage, at its place in a card 353 wide. */
@Composable private fun BoxScope.Pic(url: String?, key: String, size: Float, x: Float, y: Float, turn: Float = 0f, alpha: Float = 1f, dark: Float = 0f, shape: Shape = RoundedCornerShape(RiffEncorePage.picture), lift: Dp = RiffSpace.section, layer: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {}) =
    CatalogArtwork(url, key, Modifier.offset(x.dp, y.dp).size(size.dp).graphicsLayer { rotationZ = turn; this.alpha = alpha; layer() }.shadow(lift, shape).background(RiffEncorePage.plain).drawWithContent { drawContent(); if (dark > 0f) drawRect(Color.Black.copy(alpha = dark)) })
@Composable private fun Says(text: String, style: TextStyle, k: Float) = Text(text, color = White, style = style, maxLines = 2, modifier = Modifier.padding(start = (24 * k).dp, top = (20 * k).dp))

/** The picture of a fact, acting out what the words say. */
@Composable private fun BoxScope.Stage(fact: EncoreFact, k: Float, wide: Dp) { val w = wide.value
    when (fact) {
        is EncoreFact.Repeat -> { val n = min(fact.times, 7); repeat(n) { j -> val s = if (n > 1) j / (n - 1f) else 0f; Pic(fact.song.artwork, fact.song.key, 188 * k, (14 + s * 136) * k, (34 + s * 62) * k, -15 + s * 22) } }
        is EncoreFact.Late -> { Says(fact.time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)).replace(' ', ' ').replace(' ', '\n'), RiffEncorePage.late, k); Pic(fact.song.artwork, fact.song.key, 184 * k, w - 214 * k, 128 * k, 5f, dark = .18f) }
        // The songs stand behind one another into the distance, the first in front.
        is EncoreFact.Session -> fact.pics.indices.reversed().forEach { j -> val near = 700f / (700f + j * 118f); val pic = fact.pics[j]; Pic(pic.url, pic.key, 214 * k * near, (22 + j * 50 * near) * k + (1 - near) * 60 * k, (92 - j * 52 * near) * k + (1 - near) * 130 * k, dark = min(.6f, j * .05f)) { rotationY = -14f; cameraDistance = 12f } }
        is EncoreFact.Skipped -> { val n = min(fact.times + 1, 6); (n - 1 downTo 0).forEach { j -> Pic(fact.song.artwork, fact.song.key, 196 * k, (24 + j * 46) * k, (56 + j * j * 2) * k, j * 8f, if (j == 0) 1f else .62f * (1 - j / n.toFloat())) } }
        is EncoreFact.Met -> Halo(fact.artist.artwork, fact.artist.key, k, w)
        is EncoreFact.Finished -> { val x = w - 248 * k; Grey(fact.song.artwork, Modifier.offset(x.dp, (84 * k).dp).size((222 * k).dp).clip(RoundedCornerShape(RiffEncorePage.picture)), .4f)
            CatalogArtwork(fact.song.artwork, fact.song.key, Modifier.offset(x.dp, (84 * k).dp).size((222 * k).dp).drawWithContent { clipRect(right = size.width * fact.percent / 100f) { this@drawWithContent.drawContent() } }.clip(RoundedCornerShape(RiffEncorePage.picture)))
            Says(encorePercent(fact.percent / 100f), RiffEncorePage.huge, k) }
        is EncoreFact.Streak -> { fact.pics.forEachIndexed { j, pic -> Pic(pic.url, pic.key, 150 * k, (22 + j * (w / k - 172) / (fact.pics.size - 1).coerceAtLeast(1)) * k, (126 + (j % 2) * 18) * k, if (j % 2 == 0) -4f else 4f) }; Says(quantity(R.plurals.encore_n_days, fact.days), RiffEncorePage.late, k) }
        is EncoreFact.Kind -> when (fact.personality) {
            EncorePersonality.Loyal -> fact.pics.firstOrNull()?.let { Halo(it.url, it.key, k, w) }
            EncorePersonality.Explorer -> fact.pics.forEachIndexed { j, pic -> val n = fact.pics.size; Pic(pic.url, pic.key, 128 * k, (w - 128 * k) / 2 + (j - (n - 1) / 2f) * 58 * k, (if (j % 2 == 0) 60 else 130) * k, shape = CircleShape) }
            else -> fact.pics.firstOrNull()?.let { Pic(it.url, it.key, 200 * k, (w - 200 * k) / 2 - 30 * k, 96 * k, -5f, dark = if (fact.personality == EncorePersonality.NightOwl) .18f else 0f) }
        }
    }
}
@Composable private fun BoxScope.Halo(url: String?, key: String, k: Float, w: Float) = Box(Modifier.offset(((w - 236 * k) / 2).dp, (50 * k).dp).size((236 * k).dp).drawBehind { val r = size.width / 2; val d = density * k
    drawCircle(Brush.radialGradient(listOf(White.copy(alpha = .4f), Color.Transparent), center, r * 1.7f), r * 1.7f); drawCircle(White.copy(alpha = .07f), r + 26 * d); drawCircle(White.copy(alpha = .12f), r + 10 * d) }) { CatalogArtwork(url, key, Modifier.fillMaxSize().clip(CircleShape).background(RiffEncorePage.plain)) }

/** A cover without its colours, [dark] of its brightness left. */
@Composable internal fun Grey(url: String?, modifier: Modifier, dark: Float = 1f) {
    val filter = remember(dark) { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f); for (row in 0..2) for (column in 0..2) this[row, column] *= dark }) }
    Image(rememberAsyncImagePainter(url), null, modifier, contentScale = ContentScale.Crop, colorFilter = filter)
}
