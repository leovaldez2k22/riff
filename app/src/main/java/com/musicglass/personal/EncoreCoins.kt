package com.musicglass.personal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalDate
import kotlin.math.abs

/** Gold, silver, copper and Riff's own pink: from light to dark, then the colour struck into it. */
private enum class Metal(vararg val shades: Long) { Hours(0xFFFFF6C9, 0xFFF1C24B, 0xFFB87A17, 0xFF7D4F0C, 0xFF4A2C02), Plays(0xFFFFFFFF, 0xFFCFD4E2, 0xFF8D93A8, 0xFF5C6175, 0xFF262A38), Artists(0xFFFFE3D2, 0xFFE39A6D, 0xFFA4552D, 0xFF6B3216, 0xFF3D1705), Days(0xFFFFE1EF, 0xFFFF8ABB, 0xFFC23A78, 0xFF7D1D4A, 0xFF4A0A28);
    fun colour(i: Int) = Color(shades[i]) }
private fun CoinKind.word() = string(when (this) { CoinKind.Hours -> R.string.encore_coin_hours; CoinKind.Plays -> R.string.encore_coin_plays; CoinKind.Artists -> R.string.encore_coin_artists; CoinKind.Days -> R.string.encore_coin_days })
private fun amount(value: Int) = NumberFormat.getIntegerInstance().format(value)

/** What has been reached, as coins that turn over to their day, and what comes next, filling up. */
@Composable internal fun EncoreCoinRow(coins: List<EncoreCoin>, today: LocalDate, page: LazyListState) = Column(Modifier.fillMaxWidth().testTag("encore_coins")) {
    val row = rememberLazyListState()
    EncoreHeading(quantity(R.plurals.encore_n_coins, coins.count { it.reached != null }))
    LazyRow(Modifier.fillMaxWidth().padding(top = RiffSpace.item), row, PaddingValues(horizontal = RiffEncorePage.edge, vertical = RiffSpace.section), horizontalArrangement = Arrangement.spacedBy(RiffEncorePage.coinGap)) {
        itemsIndexed(coins, key = { _, it -> it.kind.name + it.mark }) { i, coin ->
            if (coin.reached != null) Struck(coin, coin.reached, today, i) { (row.firstVisibleItemScrollOffset * .18f + row.firstVisibleItemIndex * 70f + page.firstVisibleItemScrollOffset * .13f + i * 40f) % 360f } else Waiting(coin)
        }
    }
}

/** Words on a coin keep their size: the coin does not grow with the text of the phone. */
@Composable private fun Word(text: String, style: TextStyle, colour: Color) { val most = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Text(text, color = colour, style = style.copy(fontSize = style.fontSize / most, lineHeight = style.lineHeight / most), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = RiffEncorePage.coin * .74f)) }
/** The number struck into a coin, on one line. */
@Composable private fun Mark(mark: Int, colour: Color) = amount(mark).let { Word(it, if (it.length > 4) RiffEncorePage.struckLong else RiffEncorePage.struck, colour) }

@Composable private fun Struck(coin: EncoreCoin, day: LocalDate, today: LocalDate, place: Int, light: () -> Float) {
    var over by remember { mutableStateOf(false) }; val motion = LocalMotionPolicy.current; val turn by animateFloatAsState(if (over) 180f else 0f, GlassMotion.pop(motion), label = "coin"); val metal = Metal.valueOf(coin.kind.name); val date = encoreShortDay(day, today)
    val words = string(R.string.encore_coin_reached, amount(coin.mark), coin.kind.word(), date)
    Box(Modifier.size(RiffEncorePage.coin).graphicsLayer { rotationY = turn; cameraDistance = 10f }.drawBehind { val r = size.width / 2; val edge = RiffEncorePage.coinEdge.toPx()
        drawCircle(Brush.radialGradient(.7f to Color.Black.copy(alpha = .45f), 1f to Color.Transparent, center = Offset(r, r + edge * 3), radius = r * 1.16f), r * 1.16f, Offset(r, r + edge * 3)); drawCircle(metal.colour(3), r, Offset(r, r + edge))
        rotate(light()) { drawCircle(Brush.sweepGradient(0f to metal.colour(0), .12f to metal.colour(1), .24f to metal.colour(2), .37f to metal.colour(1), .5f to metal.colour(0), .62f to metal.colour(1), .74f to metal.colour(2), .88f to metal.colour(1), 1f to metal.colour(0)), r) }
        drawCircle(Color.Black.copy(alpha = .2f), r * .85f, style = Stroke(density * 2)); drawCircle(White.copy(alpha = .4f), r * .87f, style = Stroke(density * 1.5f)); drawCircle(White.copy(alpha = .45f), r - density, style = Stroke(density * 1.5f)) }
        .clip(CircleShape).clickable(role = Role.Button) { uiHaptic(HapticCue.Spin); over = !over }.semantics { contentDescription = words }.testTag("encore_coin_$place"), Alignment.Center) {
        val back by remember { derivedStateOf { turn > 90f } }; val ink = metal.colour(4)
        Column(Modifier.graphicsLayer { if (back) scaleX = -1f }, horizontalAlignment = Alignment.CenterHorizontally) {
            if (back) { Word(string(R.string.encore_struck_on), RiffEncorePage.struckWord, ink); Word(date, RiffEncorePage.struckOn, ink) } else { Mark(coin.mark, ink); Word(coin.kind.word(), RiffEncorePage.struckWord, ink) } }
    }
}

@Composable private fun Waiting(coin: EncoreCoin) { val metal = Metal.valueOf(coin.kind.name); val words = string(R.string.encore_coin_waiting, amount(coin.mark), coin.kind.word(), amount(coin.value))
    Column(Modifier.width(RiffEncorePage.coin).semantics(mergeDescendants = true) { contentDescription = words }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(RiffEncorePage.coin).drawBehind { drawCircle(Color.Black.copy(alpha = .3f)); val high = size.height * (coin.value.toFloat() / coin.mark).coerceIn(0f, 1f)
            clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset.Zero, size)) }) { drawRect(Brush.horizontalGradient(listOf(metal.colour(3), metal.colour(1), metal.colour(3))), Offset(0f, size.height - high), Size(size.width, high)); drawRect(metal.colour(0), Offset(0f, size.height - high), Size(size.width, density * 2)) }
            drawCircle(White.copy(alpha = .25f), size.width / 2 - density, style = Stroke(density * 2)) }, Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Mark(coin.mark, White); Word(coin.kind.word(), RiffEncorePage.struckWord, White) } }
        Text(string(R.string.encore_coin_so_far, amount(coin.value)), color = RiffEncorePage.soft, style = RiffEncorePage.line, textAlign = TextAlign.Center, modifier = Modifier.padding(top = RiffSpace.block))
    }
}

/** Covers that are grey until they reach the middle: what used to be loved, or what played on this day. */
@Composable internal fun EncoreMemories(title: String, tag: String, songs: List<Pair<EncoreItem, String>>, onOpen: (EncoreItem, CoverSpot?) -> Unit) = Column(Modifier.fillMaxWidth().testTag(tag)) {
    val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current; val row = rememberLazyListState(if (songs.size > 2) 1 else 0); val at by remember(row, songs) { derivedStateOf { row.middle().coerceIn(songs.indices) } }
    EncoreHeading(title)
    BoxWithConstraints(Modifier.fillMaxWidth()) { val size = minOf(RiffEncorePage.loved, maxWidth * .6f)
        LazyRow(Modifier.fillMaxWidth().padding(top = RiffSpace.item), row, PaddingValues(horizontal = (maxWidth - size) / 2, vertical = RiffSpace.block), horizontalArrangement = Arrangement.spacedBy(RiffEncorePage.lovedOver), flingBehavior = rememberSnapFlingBehavior(row, SnapPosition.Center)) {
            itemsIndexed(songs, key = { _, it -> it.first.key }) { i, (item, line) -> val holder = remember { SpotHolder() }; val order by remember(row) { derivedStateOf { 99f - abs(i - row.middle()) } }
                Box(Modifier.zIndex(order).size(size).graphicsLayer { val d = row.fromMiddle(i).coerceIn(-1f, 1f); rotationY = -d * 38f; cameraDistance = 9f; scaleX = 1 - .16f * abs(d); scaleY = scaleX }.spot(holder).shadow(RiffSpace.section, RoundedCornerShape(RiffEncorePage.closeCorner)).background(RiffEncorePage.plain)
                    .clickable(role = Role.Button) { if (at != i) { uiHaptic(HapticCue.Selection); scope.launch { if (motion.reduced) row.scrollToItem(i) else row.animateScrollToItem(i) } } else { uiHaptic(); onOpen(item, holder.spot()) } }.semantics { contentDescription = item.title + ", " + line }.testTag("${tag}_$i")) {
                    CatalogArtwork(item.artwork, item.key, Modifier.fillMaxSize())
                    // Its colours go as it leaves the middle, and half of its light.
                    Grey(item.artwork, Modifier.fillMaxSize().graphicsLayer { alpha = abs(row.fromMiddle(i)).coerceAtMost(1f) }, .5f)
                } } } }
    val (item, line) = songs[at]
    Column(Modifier.encoreColumn().heightIn(min = RiffEncorePage.lovedWords), horizontalAlignment = Alignment.CenterHorizontally) { Text(item.title, color = White, style = RiffEncorePage.name, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(line, color = RiffEncorePage.soft, style = RiffEncorePage.detail, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
}

/** The end of the page: the top songs fan out as it comes into view, and close up into what plays. */
@Composable internal fun EncoreEnd(songs: List<EncoreItem>, list: LazyListState, itemKey: String, onPlay: () -> Unit, onSave: (() -> Unit)?, onCsv: () -> Unit) = Column(Modifier.fillMaxWidth().testTag("encore_end"), horizontalAlignment = Alignment.CenterHorizontally) {
    val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current; val shut = remember { Animatable(0f) }; val shown = songs.take(ENCORE_FAN)
    EncoreHeading(string(R.string.encore_play_back))
    if (shown.isNotEmpty()) Box(Modifier.fillMaxWidth().height(RiffEncorePage.fan).clipToBounds()) { val n = shown.size
        shown.indices.reversed().forEach { i -> CatalogArtwork(shown[i].artwork, shown[i].key, Modifier.align(Alignment.TopCenter).padding(top = RiffEncorePage.fanTop).size(RiffEncorePage.fanCover).graphicsLayer {
            val info = list.layoutInfo; val top = info.visibleItemsInfo.firstOrNull { it.key == itemKey }?.offset ?: info.viewportEndOffset; val open = if (motion.reduced) 1f else ((info.viewportEndOffset - top - 140 * density) / (330 * density)).coerceIn(0f, 1f) * (1 - shut.value)
            transformOrigin = TransformOrigin(.5f, RiffEncorePage.fanPivot / RiffEncorePage.fanCover); rotationZ = if (n > 1) (i / (n - 1f) - .5f) * minOf(52f, n * 6f) * open else 0f }.shadow(RiffSpace.item, RoundedCornerShape(RiffEncorePage.fanCorner)).background(RiffEncorePage.plain)) } }
    if (shown.size > 1) Row(Modifier.encoreColumn().heightIn(min = RiffEncorePage.play).clip(CircleShape).background(White).clickable(role = Role.Button) { uiHaptic(HapticCue.Play); onPlay(); scope.launch { shut.animateTo(1f, GlassMotion.timed(GlassMotion.ambientMs, motion)); shut.animateTo(0f, GlassMotion.timed(GlassMotion.ambientMs, motion)) } }.testTag("encore_play_top"),
        Arrangement.spacedBy(RiffSpace.item, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black); Text(string(R.string.encore_play_top, shown.size), color = Color.Black, style = RiffEncorePage.button1) }
    Row(Modifier.encoreColumn().padding(top = RiffSpace.item), Arrangement.spacedBy(RiffSpace.item)) {
        if (onSave != null) Other(string(R.string.encore_save_as_playlist), "encore_save_playlist", onSave)
        Other(string(R.string.encore_save_as_csv), "encore_save_csv", onCsv) }
}
internal const val ENCORE_FAN = 25
@Composable private fun RowScope.Other(label: String, tag: String, onClick: () -> Unit) = Box(Modifier.weight(1f).heightIn(min = RiffEncorePage.button).clip(CircleShape).background(RiffEncorePage.chip).clickable(role = Role.Button) { uiHaptic(); onClick() }.padding(horizontal = RiffSpace.item).testTag(tag), Alignment.Center) { Text(label, color = White, style = RiffArtist.title, textAlign = TextAlign.Center) }
