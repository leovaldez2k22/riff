package com.musicglass.personal.watch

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

/** The moving picture over a card's still, faded in with its first frame. */
@Composable internal fun MovingStill(preview: WatchPreview, id: String) {
    if (preview.of != id) return
    val seen by animateFloatAsState(if (preview.moves) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "preview")
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().alpha(seen).testTag("watch_moves"), contentAlignment = Alignment.Center) {
        val wide = maxOf(maxWidth, maxHeight * preview.ratio)
        AndroidView({ TextureView(it).also(preview::onto) }, Modifier.requiredSize(wide, wide / preview.ratio), onRelease = preview::off)
    }
}
