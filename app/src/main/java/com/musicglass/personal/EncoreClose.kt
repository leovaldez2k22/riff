package com.musicglass.personal

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** A cover up close: what it is, where it came from ([heap]: out of the heap, where it is missing meanwhile), and its place among the others. */
@Stable internal class CloseUp(val item: EncoreItem, val from: CoverSpot?, val place: Int?, val heap: Boolean = false)

/** A day as "3 Dec", with its year when that is another one. */
internal fun encoreShortDay(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String =
    day.format(if (day.year == today.year) DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM"), locale) else DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

/** Remembers where on the screen something is, for a cover that flies up from it. */
internal class SpotHolder { var at: LayoutCoordinates? = null
    fun spot(angle: Float = 0f): CoverSpot? = at?.takeIf { it.isAttached }?.let { c -> val a = c.localToScreen(Offset.Zero); val b = c.localToScreen(Offset(c.size.width.toFloat(), c.size.height.toFloat()))
        CoverSpot((a + b) / 2f, b.x - a.x, angle) } }
internal fun Modifier.spot(holder: SpotHolder) = onGloballyPositioned { holder.at = it }

/** The cover comes from its place to the middle of the screen, with its numbers under it. */
@Composable internal fun EncoreCloseUp(close: CloseUp, first: LocalDate?, whole: String, onPlay: (() -> Unit)?, onOpen: (() -> Unit)?, onHistory: (() -> Unit)?, onGone: () -> Unit) {
    val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current; val density = LocalDensity.current; val item = close.item; val shown = remember { Animatable(0f) }; var going by remember { mutableStateOf(false) }
    fun leave(then: () -> Unit = {}) { if (!going) { going = true; scope.launch { shown.animateTo(0f, GlassMotion.exit(GlassMotion.ambientMs / 2, motion)); onGone(); then() } } }
    val away = statusBarAway()
    Dialog({ leave() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        KeepStatusBarAway(away)
        val view = LocalView.current
        SideEffect { (view.parent as? DialogWindowProvider)?.window?.run { setDimAmount(0f); setWindowAnimations(0) } }
        var sheet by remember { mutableIntStateOf(0) }; val origin = remember { mutableStateOf(Offset.Zero) }
        LaunchedEffect(sheet > 0) { if (sheet > 0) shown.animateTo(1f, GlassMotion.settle(motion)) }
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { origin.value = it.positionOnScreen() }.testTag("encore_close_up")) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value.coerceIn(0f, 1f) }.background(RiffEncorePage.shade).clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.close)) { leave() })
            val beside = maxWidth > maxHeight && maxWidth > RiffEncorePage.sheetWidest * 1.5f; val edge = RiffEncorePage.sheetEdge; val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(); val under = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val sheetWide = if (beside) maxWidth / 2 - edge else minOf(maxWidth - edge * 2, RiffEncorePage.sheetWidest)
            val roomHigh = maxHeight - top - (if (beside) under else with(density) { sheet.toDp() } + edge + under); val roomWide = if (beside) maxWidth / 2 else maxWidth
            val size = minOf(RiffEncorePage.close, roomHigh - edge * 2, roomWide - edge * 2)
            if (size >= RiffEncorePage.closeLeast && sheet > 0) {
                val middle = with(density) { Offset((roomWide / 2).toPx(), (top + roomHigh / 2).toPx()) }; val px = with(density) { size.toPx() }
                Box(Modifier.size(size).graphicsLayer { val p = shown.value; val from = close.from; val start = from?.let { it.middle - origin.value } ?: middle; val at = start + (middle - start) * p
                    translationX = at.x - px / 2; translationY = at.y - px / 2; val s = (from?.let { it.size / px } ?: .8f).let { it + (1 - it) * p }; scaleX = s; scaleY = s; rotationZ = (from?.angle ?: 0f) * 57.29578f * (1 - p)
                    if (from == null) alpha = p.coerceIn(0f, 1f); shadowElevation = RiffSpace.section.toPx() * p.coerceIn(0f, 1f); shape = if (item.kind == EncoreKind.ARTIST) CircleShape else RoundedCornerShape(RiffEncorePage.closeCorner); clip = true }) {
                    CatalogArtwork(item.artwork, item.key, Modifier.fillMaxSize()) }
            }
            Column(Modifier.align(if (beside) Alignment.CenterEnd else Alignment.BottomCenter).padding(bottom = edge + under, end = if (beside) edge else Dp.Hairline, top = top + edge).width(sheetWide).onSizeChanged { sheet = it.height }
                .graphicsLayer { translationY = (1 - shown.value) * (this.size.height + (edge + under).toPx()) }.clip(RoundedCornerShape(RiffEncorePage.sheetCorner)).background(RiffEncorePage.sheet)
                .clickable(remember { MutableInteractionSource() }, null, enabled = false) { }.verticalScroll(rememberScrollState()).padding(RiffSpace.section)) {
                Text(item.title, color = White, style = RiffEncorePage.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                val place = close.place?.let { string(R.string.encore_number_in, it, whole) }
                listOfNotNull(item.subtitle.takeIf { it.isNotBlank() && item.kind != EncoreKind.ARTIST }, place).takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(" · "), color = RiffEncorePage.soft, style = RiffEncorePage.detail, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.tight)) }
                val figures = listOfNotNull(encoreDuration(item.listenedMs) to string(R.string.encore_listened), item.plays.toString() to quantity(R.plurals.encore_plays_word, item.plays),
                    if (item.kind != ENCORE_GENRE_KIND) (first?.let { encoreShortDay(it, LocalDate.now()) } ?: "") to string(R.string.encore_first_played) else null)
                if (density.fontScale > RiffQueuePage.largeText) Column(Modifier.padding(vertical = RiffSpace.block)) { figures.forEach { (value, name) -> Text(value, color = White, style = RiffEncorePage.stat); Text(name, color = RiffEncorePage.soft, style = RiffEncorePage.number, modifier = Modifier.padding(bottom = RiffSpace.chipGap)) } }
                else Row(Modifier.fillMaxWidth().padding(vertical = RiffSpace.block).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) { figures.forEach { (value, name) -> Figure(value, name) } }
                if (onPlay != null || onOpen != null || onHistory != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    if (onPlay != null) Do(string(R.string.play), "encore_close_play", Icons.Rounded.PlayArrow, light = true) { uiHaptic(); leave(); onPlay() }
                    if (onOpen != null) Do(string(R.string.open), "encore_close_open") { uiHaptic(); leave(onOpen) }
                    else if (onHistory != null) Do(string(R.string.encore_history_button), "encore_close_history") { uiHaptic(); leave(onHistory) }
                }
            }
        }
    }
}

@Composable private fun RowScope.Figure(value: String, name: String) = Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(RiffEncorePage.tile)).background(White.copy(alpha = .08f)).padding(RiffSpace.rowGap).semantics(mergeDescendants = true) { }) {
    Text(value, color = White, style = RiffEncorePage.stat); Text(name, color = RiffEncorePage.soft, style = RiffEncorePage.number) }

@Composable private fun RowScope.Do(label: String, tag: String, icon: ImageVector? = null, light: Boolean = false, onClick: () -> Unit) =
    Row(Modifier.weight(1f).heightIn(min = RiffEncorePage.button).clip(CircleShape).background(if (light) White else White.copy(alpha = .13f)).clickable(role = Role.Button, onClick = onClick).testTag(tag), Arrangement.spacedBy(RiffSpace.chipGap, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        val ink = if (light) Color.Black else White; if (icon != null) Icon(icon, null, tint = ink); Text(label, color = ink, style = RiffArtist.button) }
