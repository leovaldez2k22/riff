package com.musicglass.personal.watch

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.KeepStatusBarAway
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.RiffSheet
import com.musicglass.personal.hapticClick
import com.musicglass.personal.motionRamp
import com.musicglass.personal.statusBarAway
import com.musicglass.personal.string

/** White as Watch's pages use it: a little softer than Riff's. */
internal val White = Color(0xFFF1F1F1)

/** Watch's own signs, drawn in thin lines on 24 squares; a filled one says that it is so already. */
internal object WatchSigns {
    private const val LINE = 1.6f
    private const val THUMB = "M6.7 10.2H4.5a1.1 1.1 0 0 0-1.1 1.1v7.4a1.1 1.1 0 0 0 1.1 1.1h12.3a2 2 0 0 0 1.9-1.6l1.4-6.2a1.9 1.9 0 0 0-1.8-2.3h-5.1l.8-3.5c.3-1.4-.7-2.7-2.1-2.7z"
    private const val HEART = "M12 20.3 4.5 12.9a4.75 4.75 0 0 1 6.7-6.7l.8.8.8-.8a4.75 4.75 0 0 1 6.7 6.7z"
    private const val MARK = "M7 3.9h10a1.2 1.2 0 0 1 1.2 1.2v15.2L12 16l-6.2 4.3V5.1A1.2 1.2 0 0 1 7 3.9z"
    private fun sign(name: String, path: String, filled: Boolean = false, flipped: Boolean = false): Lazy<ImageVector> = lazy { ImageVector.Builder("Watch.$name", WatchLook.signGrid, WatchLook.signGrid, 24f, 24f).apply {
        if (flipped) addGroup(pivotX = 12f, pivotY = 12f, scaleY = -1f)
        addPath(addPathNodes(path), fill = if (filled) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black), strokeLineWidth = LINE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        if (flipped) clearGroup() }.build() }
    val Like by sign("Like", THUMB); val Liked by sign("Liked", THUMB, filled = true)
    val Dislike by sign("Dislike", THUMB, flipped = true); val Disliked by sign("Disliked", THUMB, filled = true, flipped = true)
    val Heart by sign("Heart", HEART); val Hearted by sign("Hearted", HEART, filled = true)
    val Save by sign("Save", MARK); val Saved by sign("Saved", MARK, filled = true)
    val Share by sign("Share", "M13.4 5v4.2C7.5 9.6 4.2 13 3.2 19c2.6-3.3 5.7-4.7 10.2-4.7v4.2l7.5-6.8z")
    val Load by sign("Load", "M12 4v11.4M6.9 10.6l5.1 5.1 5.1-5.1M4.8 19.8h14.4")
    val Talk by sign("Talk", "M5 4.4h14a1.5 1.5 0 0 1 1.5 1.5v14.3l-3.6-3.1H5a1.5 1.5 0 0 1-1.5-1.5V5.9A1.5 1.5 0 0 1 5 4.4z")
    val Seek by sign("Seek", "M10.6 4.1a6.5 6.5 0 1 1 0 13 6.5 6.5 0 0 1 0-13zM15.4 15.4l4.9 4.9")
    /** Riff's own mark, cut to its edges. */
    val Riff: ImageVector by lazy { ImageVector.Builder("Watch.Riff", WatchLook.markWide, WatchLook.signGrid, 54f, 48f).apply { addGroup(translationX = -27f, translationY = -30f)
        addPath(addPathNodes("M27,49 C37,57 43,41 51,34 C61,25 71,30 78,41 C66,34 61,43 53,51 C43,61 34,60 27,49 Z M29,64 C41,73 47,59 55,52 C66,41 76,46 81,56 C68,49 64,63 56,70 C46,80 36,76 29,64 Z"), fill = SolidColor(Color.Black)); clearGroup() }.build() }
    val Plays by sign("Plays", "M7.5 5.2v13.6L18.4 12z")
}

/** "697K views" as a card says it: "697K". What is watched right now keeps its word. */
internal fun cardViews(views: String, live: Boolean = false): String { val words = views.trim().split(' '); return if (live || words.size < 2 || words.last().any(Char::isDigit) || words.first().none(Char::isDigit)) views.trim() else words.dropLast(1).joinToString(" ") }
/** "4 months ago" as YouTube's app says it: "4mo ago". Another language stays as it came. */
internal fun shortAge(age: String): String = AGE.replace(age) { found -> found.groupValues[1] + SHORT_AGE.getValue(found.groupValues[2]) + " ago" }
private val AGE = Regex("(\\d+) (second|minute|hour|day|week|month|year)s? ago"); private val SHORT_AGE = mapOf("second" to "s", "minute" to "m", "hour" to "h", "day" to "d", "week" to "w", "month" to "mo", "year" to "y")

/** Under a title: whose it is, how often it was seen, behind a small sign, and how old it is. */
@Composable internal fun CardFacts(channel: String, views: String, age: String, live: Boolean, modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(WatchLook.badgeRise), Alignment.CenterVertically) {
    if (channel.isNotBlank()) Text(channel, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    if (views.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) { Icon(WatchSigns.Plays, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.chipEdge)); Text(cardViews(views, live), color = WatchLook.dim, style = WatchLook.small, maxLines = 1) }
    if (age.isNotBlank()) Text(shortAge(age), color = WatchLook.dim, style = WatchLook.small, maxLines = 1)
}

/** The three dots, flat on the page; standing up on a post and in a list of days. */
@Composable internal fun WatchDots(tag: String, modifier: Modifier = Modifier, upright: Boolean = false, onClick: () -> Unit) = Box(modifier.size(WatchLook.dotsWide, WatchLook.touch).clip(CircleShape).clickable(role = Role.Button, onClick = hapticClick(onClick)).testTag(tag), contentAlignment = Alignment.TopCenter) {
    Icon(Icons.Rounded.MoreHoriz, string(R.string.watch_options), tint = White, modifier = Modifier.size(WatchLook.roundIcon).graphicsLayer { if (upright) rotationZ = 90f }) }

/** What is too long for its line fades out at the end instead of breaking off. */
internal fun Modifier.fadesOut(over: Boolean = true): Modifier = if (!over) this else graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); val wide = WatchLook.touch.toPx()
    val ends = if (layoutDirection == LayoutDirection.Rtl) Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = wide) else Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - wide, endX = size.width)
    drawRect(ends, blendMode = BlendMode.DstIn) }
/** One line that fades out where it is longer than its place. */
@Composable internal fun FadingLine(text: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier, color: Color = White) { var over by remember(text) { mutableStateOf(false) }
    Text(text, modifier.fadesOut(over), color = color, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, onTextLayout = { over = it.hasVisualOverflow }) }

/** Plain words side by side; a white line lies under the chosen one, a hairline under all. The chosen one comes to the middle. */
@Composable internal fun <T> WordTabs(all: List<T>, chosen: T, tag: String, label: (T) -> String, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    val scroll = rememberScrollState(); val places = remember(all) { HashMap<Int, Pair<Int, Int>>() }; var wide by remember { mutableStateOf(0) }; val at = all.indexOf(chosen); val motion = LocalMotionPolicy.current
    LaunchedEffect(at, wide) { places[at]?.let { (from, long) -> scroll.animateScrollTo((from + long / 2 - wide / 2).coerceAtLeast(0), GlassMotion.timed(GlassMotion.selectionMs, motion)) } }
    Row(modifier.fillMaxWidth().onSizeChanged { wide = it.width }.drawBehind { val high = WatchLook.thinLine.toPx(); drawRect(WatchLook.soft, Offset(0f, size.height - high), Size(size.width, high)) }.horizontalScroll(scroll).testTag(tag)) {
        all.forEachIndexed { i, one -> val on = one == chosen; Box(Modifier.height(WatchLook.touch).onSizeChanged { size -> places[i] = 0 to size.width; var from = 0; for (n in all.indices) { val long = places[n]?.second ?: break; places[n] = from to long; from += long } }
            .selectable(on, role = Role.Tab, onClick = hapticClick { onChoose(one) }).testTag("$tag:${label(one)}").drawBehind { if (on) { val high = WatchLook.badgePadV.toPx(); val in_ = WatchLook.edge.toPx(); drawRect(White, Offset(in_, size.height - high), Size(size.width - in_ * 2, high)) } }.padding(horizontal = WatchLook.edge), contentAlignment = Alignment.Center) {
            Text(label(one), color = if (on) White else WatchLook.dim, style = WatchLook.name, maxLines = 1) } } }
}

/** What there is to choose: a black panel that floats a little above the lower edge, over the darkened page. [full]: at its whole height at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun WatchPanel(onClose: () -> Unit, full: Boolean = false, content: @Composable ColumnScope.() -> Unit) { val away = statusBarAway()
    ModalBottomSheet(onClose, sheetMaxWidth = if (LocalConfiguration.current.screenWidthDp > 600) WatchLook.panelMost else Dp.Unspecified, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = full), containerColor = Color.Transparent, scrimColor = Color.Black.copy(alpha = .6f), shape = RoundedCornerShape(WatchLook.panelCorner), dragHandle = null, contentWindowInsets = { WindowInsets(0) }) {
        KeepStatusBarAway(away)
        Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.gap).navigationBarsPadding().padding(bottom = WatchLook.gap).clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.sheet)) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(vertical = WatchLook.badgeRise).size(RiffSheet.handle).clip(CircleShape).background(WatchLook.handle)); content() } } }
/** One of several in a panel: a tick before the one that counts. */
@Composable internal fun WatchChoiceRow(label: String, chosen: Boolean, tag: String, help: String = "", onClick: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).selectable(chosen, role = Role.RadioButton, onClick = hapticClick(onClick)).padding(horizontal = WatchLook.edge, vertical = WatchLook.headingTop).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(WatchLook.menuIcon)) { if (chosen) Icon(Icons.Rounded.Check, null, tint = White) }
    Column(Modifier.padding(start = WatchLook.edge)) { Text(label, color = White, style = WatchLook.menu); if (help.isNotBlank()) Text(help, color = WatchLook.dim, style = WatchLook.small) } }
/** A hairline between two parts of a menu. */
@Composable internal fun WatchHairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(WatchLook.thinLine).background(WatchLook.soft))

/** The small black menu beside the dots that were tapped, over a page that stays bright. */
@Composable internal fun WatchDotsMenu(open: Boolean, anchor: IntRect?, name: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val motion = LocalMotionPolicy.current; val come = remember { Animatable(0f) }; val density = LocalDensity.current; val window = LocalWindowInfo.current.containerSize; var origin by remember { mutableStateOf(TransformOrigin(1f, 0f)) }
    val top = WindowInsets.statusBars.getTop(density); val bottom = WindowInsets.navigationBars.getBottom(density); val margin = with(density) { WatchLook.gap.roundToPx() }
    LaunchedEffect(open, motion) { if (motion.reduced) come.snapTo(if (open) 1f else 0f) else come.animateTo(if (open) 1f else 0f, if (open) GlassMotion.timed(GlassMotion.selectionMs, motion) else GlassMotion.exit(GlassMotion.selectionMs, motion)) }
    val place = remember(anchor, top, bottom, margin) { object : PopupPositionProvider { override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val from = anchor ?: anchorBounds; return watchMenuPosition(from, windowSize, popupContentSize, margin, top, bottom).also { at -> origin = TransformOrigin(((from.center.x - at.x).toFloat() / popupContentSize.width.coerceAtLeast(1)).coerceIn(0f, 1f), ((from.center.y - at.y).toFloat() / popupContentSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)) } } } }
    Popup(place, onClose, PopupProperties(focusable = true)) { Column(Modifier.width(WatchLook.menuWide).heightIn(max = with(density) { (window.height - top - bottom - 2 * margin).coerceAtLeast(1).toDp() }).testTag("player_action_menu").semantics { paneTitle = name; testTagsAsResourceId = true }
        .graphicsLayer { val at = come.value; transformOrigin = origin; scaleX = .86f + .14f * at; scaleY = scaleX; alpha = motionRamp(at, 0f, .7f); shape = RoundedCornerShape(WatchLook.panelCorner); clip = true; shadowElevation = WatchLook.gap.toPx() * at }.background(WatchLook.sheet).verticalScroll(rememberScrollState()).padding(vertical = WatchLook.gap), content = content) }
}

/** A still with the edge of another card looking out behind it, as lists are drawn at YouTube, in [stack]'s colour. On it how many there are, or what kind of list it is. */
@Composable internal fun Stacked(picture: String?, stack: Int?, icon: ImageVector, wide: Dp = WatchLook.listPicture, count: String = "") = Box(Modifier.width(wide)) {
    Box(Modifier.fillMaxWidth().padding(horizontal = WatchLook.gap).height(WatchLook.under).clip(RoundedCornerShape(WatchLook.rowCorner)).background(stack?.let { Color(it).copy(alpha = 1f) } ?: WatchLook.stack))
    Box(Modifier.padding(top = WatchLook.badgePadH).background(WatchLook.ground, RoundedCornerShape(WatchLook.rowCorner)).padding(top = WatchLook.badgePadV).fillMaxWidth().aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.raised)) {
        if (picture == null) { Icon(icon, null, tint = WatchLook.dim, modifier = Modifier.align(Alignment.Center).size(WatchLook.jumpIcon)); return@Box }
        AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Row(Modifier.align(Alignment.BottomEnd).padding(WatchLook.badgePadH).clip(RoundedCornerShape(WatchLook.badgeCorner)).background(WatchLook.badge).padding(horizontal = WatchLook.badgePadH, vertical = WatchLook.badgePadV), Arrangement.spacedBy(WatchLook.badgePadV), Alignment.CenterVertically) { Icon(icon, null, tint = White, modifier = Modifier.size(WatchLook.inset)); if (count.isNotBlank()) Text(count, color = White, style = WatchLook.length) } } }
