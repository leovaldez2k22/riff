package com.musicglass.personal.watch

import com.musicglass.personal.uiHaptic
import com.musicglass.personal.string
import com.musicglass.personal.R
import com.musicglass.personal.HapticCue
import com.musicglass.personal.RiffShell
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.background
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.MeteredNetwork
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal val LocalPreview = staticCompositionLocalOf<WatchPreview?> { null }

/** Whether the card in the middle may move: [answer] is the setting's 0 always, 1 only on Wi-Fi, 2 never. */
internal fun previewsNow(answer: Int, metered: Boolean, busy: Boolean) = !busy && (answer == 0 || answer == 1 && !metered)
/** The key of the card nearest the middle of a list from [start] to [end]; each is its key, where it begins and how tall it is. */
internal fun middleCard(cards: List<Triple<Any, Int, Int>>, start: Int, end: Int): Any? = cards.filter { (_, at, tall) -> at + tall / 2 in start..end }.minByOrNull { (_, at, tall) -> abs(at + tall / 2 - (start + end) / 2) }?.first

private const val REST_MS = 900L
/** Follows [list]: once it rests, the card in its middle begins to move. [videos] says which keys can. */
@Composable internal fun rememberPreview(model: WatchModel, list: LazyListState, busy: Boolean, videos: (Any) -> String?): WatchPreview? {
    val context = LocalContext.current.applicationContext; val scope = rememberCoroutineScope(); val owner = LocalLifecycleOwner.current
    val answer = model.choices.pick(WatchPick.Previews); if (answer == 2 || LocalMotionPolicy.current.reduced) return null
    val preview = remember(model) { WatchPreview(context, model.provider, scope) }; DisposableEffect(preview) { onDispose { preview.close() } }
    val ids by rememberUpdatedState(videos); val held by rememberUpdatedState(busy)
    LaunchedEffect(preview, list, answer) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { try {
        snapshotFlow { if (list.isScrollInProgress || !previewsNow(answer, MeteredNetwork.metered(context), held)) null else list.layoutInfo.let { all -> middleCard(all.visibleItemsInfo.filter { it.contentType == "card" }.map { it.asCard() }, all.viewportStartOffset + all.beforeContentPadding, all.viewportEndOffset - all.afterContentPadding) }?.let(ids) }
            .collectLatest { id -> if (id != preview.of) preview.show(null); if (id != null) { delay(REST_MS); preview.show(id) } } } finally { preview.stop() } } }
    return preview
}
private fun LazyListItemInfo.asCard() = Triple(key, offset, size)

/** The moving picture over a card's still, faded in with its first frame, with its sound and its place in the video. */
@Composable internal fun BoxScope.MovingStill(preview: WatchPreview, id: String) {
    if (preview.of != id) return
    val seen by animateFloatAsState(if (preview.moves) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "preview")
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().alpha(seen).testTag("watch_moves"), contentAlignment = Alignment.Center) {
        val wide = maxOf(maxWidth, maxHeight * preview.ratio)
        AndroidView({ TextureView(it).also(preview::onto) }, Modifier.requiredSize(wide, wide / preview.ratio), onRelease = preview::off)
    }
    if (!preview.moves) return
    Box(Modifier.align(Alignment.TopEnd).size(WatchLook.touch).clickableRound(string(if (preview.quiet) R.string.watch_sound_on else R.string.watch_sound_off), "watch_preview_sound") { preview.hush(!preview.quiet) }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(WatchLook.chip).clip(CircleShape).background(WatchLook.badge), contentAlignment = Alignment.Center) { Icon(if (preview.quiet) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, null, tint = Color.White, modifier = Modifier.size(WatchLook.card)) } }
    PreviewLine(preview, Modifier.align(Alignment.BottomStart))
}
/** How far it is; a finger drawn along it moves through it. */
@Composable private fun PreviewLine(preview: WatchPreview, modifier: Modifier) {
    var to by remember { mutableStateOf<Float?>(null) }; val left by remember(preview) { derivedStateOf { ((preview.lengthMs - (to?.let { (it * preview.lengthMs).toLong() } ?: preview.atMs)) / 1000).toInt() } }
    if (preview.lengthMs <= 0) return; val held = to != null
    Box(modifier.fillMaxWidth()) {
        Text(if (held) "${clock((preview.lengthMs / 1000).toInt() - left)} / ${clock((preview.lengthMs / 1000).toInt())}" else clock(left), color = Color.White, style = if (held) WatchLook.name else WatchLook.length, modifier = Modifier.align(if (held) Alignment.TopCenter else Alignment.BottomEnd)
            .padding(end = if (held) RiffShell.none else WatchLook.badgeEdge, bottom = if (held) WatchLook.seekTouch else WatchLook.badgeRise).clip(RoundedCornerShape(WatchLook.badgeCorner)).background(WatchLook.badge).padding(horizontal = WatchLook.badgePadH, vertical = WatchLook.badgePadV).testTag("watch_preview_time"))
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(WatchLook.seekTouch).testTag("watch_preview_line")
            .pointerInput(preview) { detectHorizontalDragGestures(onDragStart = { to = (it.x / size.width).coerceIn(0f, 1f); uiHaptic(HapticCue.Selection) }, onDragCancel = { to = null }, onDragEnd = { to?.let { preview.seek((it * preview.lengthMs).toLong()) }; to = null }) { change, by -> change.consume(); to = ((to ?: 0f) + by / size.width).coerceIn(0f, 1f) } }
            .drawBehind { val high = WatchLook.line.toPx() * if (held) 1.6f else 1f; val top = size.height - high; val part = (to ?: (preview.atMs.toFloat() / preview.lengthMs.coerceAtLeast(1))).coerceIn(0f, 1f)
                drawRect(Color.White.copy(alpha = .35f), Offset(0f, top), Size(size.width, high)); drawRect(WatchLook.accent, Offset(0f, top), Size(size.width * part, high)); if (held) drawCircle(WatchLook.accent, WatchLook.seekDot.toPx(), Offset(size.width * part, top + high / 2)) })
    }
}
