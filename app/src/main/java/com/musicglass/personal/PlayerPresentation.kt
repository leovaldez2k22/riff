package com.musicglass.personal

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.ui.input.key.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp as lerpFloat
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * Where the player is between the mini bar and the full screen, and the two drags that move it: up from the
 * mini bar and down from the full player. Screen-only state, owned by the composition that shows the player.
 * The service knows nothing of it.
 */
internal class PlayerPresentationState(val morph: PlayerMorphController = PlayerMorphController(), private val haptic: (HapticCue) -> Unit = { uiHaptic(it) }) {
    var draggingMini by mutableStateOf(false)
        private set
    var draggingFull by mutableStateOf(false)
        private set
    /** Set when a release has already started the settle that the sheet change would otherwise start. */
    private var pendingGestureTarget: Boolean? = null
    private val miniDrag = MorphDragTracker()
    private val fullDrag = MorphDragTracker()
    private fun range(areaHeight: Int) = areaHeight.coerceAtLeast(1) * .55f

    /** The app went to the background: any drag ends and the player rests where the sheet says, without animation. */
    fun stopped(open: Boolean) {
        miniDrag.reset(); fullDrag.reset(); draggingMini = false; draggingFull = false
        morph.settle(open, MotionPolicy(true, 0f))
    }
    /** The sheet opened or closed for a reason other than a release handled here. */
    fun sheetChanged(open: Boolean, motion: MotionPolicy) {
        if (pendingGestureTarget == open) pendingGestureTarget = null else morph.settle(open, motion)
    }
    fun dragMini(delta: Float, time: Long, areaHeight: Int) {
        if (!miniDrag.active) { miniDrag.target = morph.position.value; miniDrag.active = true; draggingMini = true }
        miniDrag.update(delta, time, range(areaHeight)); morph.dragTo(miniDrag.target)
    }
    fun dragFull(delta: Float, time: Long, areaHeight: Int) {
        if (!fullDrag.active) { fullDrag.target = morph.position.value; fullDrag.active = true; draggingFull = true }
        fullDrag.update(delta, time, range(areaHeight)); morph.dragTo(fullDrag.target)
    }
    /** Ends a drag from the mini bar. [open] is called, before the settle starts, when the player is to end open. */
    fun releaseMini(sheetOpen: Boolean, motion: MotionPolicy, areaHeight: Int, open: () -> Unit) {
        val target = miniDrag.target; val velocity = miniDrag.velocity
        miniDrag.reset(); draggingMini = false
        settle(target, velocity, sheetOpen, motion, areaHeight) { opening -> if (opening) open() }
    }
    /** Ends a drag from the full player; a real fling's own velocity is used. [close] is called when the player is to end closed. */
    fun releaseFull(flingVelocity: Float, sheetOpen: Boolean, motion: MotionPolicy, areaHeight: Int, close: () -> Unit) {
        val velocity = if (kotlin.math.abs(flingVelocity) > 650f) flingVelocity else fullDrag.velocity
        val target = fullDrag.target
        fullDrag.reset(); draggingFull = false
        settle(target, velocity, sheetOpen, motion, areaHeight) { opening -> if (!opening) close() }
    }
    private fun settle(target: Float, velocity: Float, sheetOpen: Boolean, motion: MotionPolicy, areaHeight: Int, sheet: (Boolean) -> Unit) {
        val opening = playerReleaseOpens(target, velocity)
        if (sheetOpen != opening) { haptic(if (opening) HapticCue.PlayerOpen else HapticCue.PlayerClose); pendingGestureTarget = opening }
        sheet(opening)
        morph.settle(opening, motion, direct = true, fromDrag = target, releaseVelocity = velocity / range(areaHeight))
    }
}

private class MorphDragTracker {
    var active = false
    var target = 0f
    var velocity = 0f
    private val times = LongArray(6)
    private val progress = FloatArray(6)
    private var samples = 0
    fun update(delta: Float, time: Long, range: Float) {
        target = (target - delta / range).coerceIn(0f, 1f)
        val slot = samples % times.size
        times[slot] = time
        progress[slot] = target
        samples++
        val oldest = (samples - times.size).coerceAtLeast(0)
        val firstSlot = oldest % times.size
        val elapsed = time - times[firstSlot]
        if (elapsed > 0L) velocity = (target - progress[firstSlot]) *
            range * 1000f / elapsed
    }
    fun reset() { active = false; velocity = 0f; samples = 0 }
}

/** 5.6.1: what the mini player's second line says instead of the artist while the song is not simply playing or paused. */
internal data class MiniStatus(val text: String, val failed: Boolean, val retry: Boolean = false)

/**
 * The full player's own words (its error and notice), so there is one status vocabulary; "Loading…" while the selected
 * song is looked up, or buffers while it should play. Null when the artist line should show.
 */
internal fun miniPlayerStatus(state: PlaybackUiState): MiniStatus? = when {
    state.error != null -> MiniStatus(state.error, failed = true, retry = state.playback.failure?.actions()?.contains(FailureAction.Retry) == true)
    state.notice != null -> MiniStatus(state.notice, failed = false)
    state.playback.status == PlaybackStatus.Resolving ||
        (state.playback.status == PlaybackStatus.Buffering && state.wantsPlayback) -> MiniStatus(string(R.string.loading_2), failed = false)
    else -> null
}

@Composable
internal fun MiniPlayerContents(playback: PlaybackGateway, onOpen: () -> Unit,
    actionsAlpha: Float = 1f, artworkAlpha: Float = 1f,
    collapseProgress: () -> Float = { 0f },
    onElementBounds: (String, Rect) -> Unit = { _, _ -> }) {
    val state = playback.state
    val songTransition=rememberSongPresentationTransition(state)
    val context = LocalContext.current
    // W1.5: after a crash the queue comes back paused; say why once, until the user plays.
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { CrashNotice.load(context) } }
    LaunchedEffect(state.playing) { if (state.playing) withContext(Dispatchers.IO) { CrashNotice.clear(context) } }
    val crashNotice = CrashNotice.pending
    // Read on its own, so a change of status recomposes only what shows it.
    val status by remember(playback) { derivedStateOf { miniPlayerStatus(playback.state) } }
    // Read while laying out and drawing: a mini player that shrinks is not made anew for each frame of it.
    val latestCollapse by rememberUpdatedState(collapseProgress)
    fun p() = latestCollapse().coerceIn(0f, 1f)
    fun skipFrac() = chromeCollapseSkipFraction(p())
    val skipShown by remember { derivedStateOf { skipFrac() > .01f } }
    val skipWorks by remember { derivedStateOf { skipFrac() > .5f } }
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxSize().movingEnds({ lerp(RiffChromeCollapse.miniExpandedPadH, RiffChromeCollapse.miniCompactPadStart, p()) }, { lerp(RiffChromeCollapse.miniExpandedPadH, RiffChromeCollapse.miniCompactPadEnd, p()) })) {
        // The player's background is ready before the player is drawn up.
        rememberPlayerBackdrop(state.artworkUrl.takeUnless { state.live || state.video })
        songTransition.SongContentFade(Modifier.movingSquare { lerp(RiffChromeCollapse.miniExpandedArt, RiffChromeCollapse.miniCompactArt, p()) }.clip(RoundedCornerShape(RiffChromeCollapse.miniArtCorner))
            .onGloballyPositioned { onElementBounds("art", it.unclippedBoundsInRoot()) }) {song->
        val cover = rememberSteadyCover(coverOf(song.mediaId, song.artworkUrl))
        AsyncImage(model = cover.request, onSuccess = cover.onSuccess,
            contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
                .graphicsLayer { alpha = artworkAlpha }
                .background(Brush.linearGradient(
                    listOf(Color(0xFF655080), Color(0xFF315B75)))))
        }
        songTransition.SongContentFade(Modifier.weight(1f).clickable(onClick = { uiHaptic(HapticCue.PlayerOpen); onOpen() })
            .movingEnds({ lerp(RiffChromeCollapse.miniExpandedTextStart, RiffChromeCollapse.miniCompactTextStart, p()) }).semantics { contentDescription = string(R.string.open_player_x, state.title) }) {
            song->Column {
            Text(song.title, color = White, style = miniTitleStyle(LocalDensity.current.fontScale),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.onGloballyPositioned {
                    if(song.mediaId==state.mediaId) onElementBounds("title", it.unclippedBoundsInRoot()) })
            if (crashNotice)
                // The mini player fits about 20 characters here (checked on a 1080 px phone); the
                // full sentence goes to TalkBack.
                Text(string(R.string.stopped_unexpectedly), color = Pink,
                    style = miniArtistStyle(LocalDensity.current.fontScale), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("mini_crash_notice")
                        .semantics { liveRegion = LiveRegionMode.Polite
                            contentDescription = string(R.string.playback_stopped_unexpectedly_tap_play_to_co) })
            else if (song.mediaId == state.mediaId && status != null) status?.let { shown ->
                // 5.6.1: loading, reconnecting or failed, said where the listener is looking; TalkBack reads it once.
                Text(shown.text, color = if (shown.failed) Pink else Muted, style = miniArtistStyle(LocalDensity.current.fontScale),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.arrives().testTag("mini_status").semantics { liveRegion = LiveRegionMode.Polite }
                        .onGloballyPositioned { onElementBounds("artist", it.unclippedBoundsInRoot()) })
            }
            else if (LocalDensity.current.fontScale < 1.8f) {
                val laptopName = if (playback is LaptopPlayer) wifiSyncLink?.connected?.name else null
                val subtitle = laptopName?.let { string(R.string.wifi_sync_continued_on, it) } ?: playerArtistLabel(song.artist)
                Text(subtitle, color = if (laptopName == null) Muted else Pink, style = miniArtistStyle(LocalDensity.current.fontScale),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.onGloballyPositioned {
                        if(song.mediaId==state.mediaId) onElementBounds("artist", it.unclippedBoundsInRoot()) })
            }
            }
        }
        if (crashNotice && skipShown)
            IconButton(onClick = hapticClick { CrashNotice.clear(context) }, enabled = skipWorks,
                modifier = Modifier.size(RiffChromeCollapse.miniActionTouch).layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val w = (placeable.width * skipFrac()).toInt()
                    layout(w, placeable.height) { placeable.placeRelative((w - placeable.width) / 2, 0) }
                }.graphicsLayer { alpha = actionsAlpha * skipFrac() }.testTag("mini_crash_notice_dismiss")) {
                Icon(Icons.Rounded.Close, contentDescription = string(R.string.dismiss_notice), tint = Muted)
            }
        // 5.6.1: after a failure that can be retried, the play button is the full player's Retry.
        val retry = status?.retry == true
        IconButton(onClick = {
            if (retry) { uiHaptic(HapticCue.Play); playback.retry(); return@IconButton }
            uiHaptic(if (state.playing) HapticCue.Pause else HapticCue.Play)
            StartupDiagnostics.request(StartupDiagnostics.Stage.MiniTap)
            playback.toggle()
        },
            modifier = Modifier.size(RiffChromeCollapse.miniActionTouch).graphicsLayer { alpha = actionsAlpha }
                .testTag("mini_play")) {
            Icon(when { retry -> Icons.Rounded.Refresh; state.playing -> Icons.Rounded.Pause; else -> Icons.Rounded.PlayArrow },
                contentDescription = when { retry -> string(R.string.retry); state.playing -> string(R.string.pause); else -> string(R.string.play) }, tint = White,
                modifier = Modifier.popsWith(retry to state.playing).onGloballyPositioned {
                    onElementBounds("play", it.unclippedBoundsInRoot()) })
        }
        if (skipShown) {
            IconButton(onClick = { uiHaptic(HapticCue.Skip); playback.next() }, enabled = state.queue.size > 1 && skipWorks,
                modifier = Modifier.size(RiffChromeCollapse.miniActionTouch).layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val w = (placeable.width * skipFrac()).toInt()
                    layout(w, placeable.height) { placeable.placeRelative((w - placeable.width) / 2, 0) }
                }.graphicsLayer {
                    alpha = actionsAlpha * skipFrac()
                    val s = lerpFloat(.65f, 1f, skipFrac()); scaleX = s; scaleY = s
                }.testTag("mini_next")) {
                Icon(Icons.Rounded.FastForward, contentDescription = string(R.string.next_track), tint = White,
                    modifier = Modifier.onGloballyPositioned {
                        onElementBounds("next", it.unclippedBoundsInRoot()) })
            }
        }
    }
}

/** Progress after which the flying morph elements hand over to the real player controls. */
private const val morphHandoffStart = .96f
private const val morphHandoffEnd = .98f

/**
 * The mini-player end of the morph: over p 0 to this the flying copies fade in over the real mini player, and
 * nothing moves. They used to travel from the first moment, while the mini player faded out where it was, and the
 * two showed a few dp apart: two titles, a faint second cover (Q18-001).
 */
internal const val MORPH_MINI_HANDOFF_END = .02f

/** How far the surface has grown from the mini player at [p]: not at all until the mini player has handed over. */
internal fun morphGeometry(p: Float): Float = ((p - MORPH_MINI_HANDOFF_END) / (1f - MORPH_MINI_HANDOFF_END)).coerceIn(0f, 1f)

/** How far the flying copies have travelled at [p]: from the mini player's hand-over to the player's. */
internal fun morphTravel(p: Float): Float = ((p - MORPH_MINI_HANDOFF_END) / (morphHandoffStart - MORPH_MINI_HANDOFF_END)).coerceIn(0f, 1f)

/** Above this the player is drawn at all (the morph host is composed). */
internal const val MORPH_SHOWN = .001f

/**
 * How much of each flying copy shows at [p]; the real element shows the rest ([morphHandoff]). Q18-055: at the mini
 * player's end they swap in one frame, never fade: the copies are drawn exactly like the mini player, and two
 * identical layers fading over each other still thicken every edge. At the player's end the real one comes in under the
 * copy, which has arrived by then, and only after that the copy goes: faded over each other, the two let the background
 * through half-way, so the cover flickered and the title and the play button went dim just before the player stood.
 */
internal fun morphCopyAlpha(p: Float): Float = if (p > MORPH_SHOWN) 1f - motionRamp(p, morphHandoffEnd, .998f) else 0f
/** The same for a copy one can see through: it goes as the real one comes, since the two together would be too strong. */
internal fun morphFaintCopyAlpha(p: Float): Float = (if (p > MORPH_SHOWN) 1f else 0f) * (1f - morphHandoff(p))

/**
 * The morph's border at [p]: none at first, a faint edge while it grows, none once it is the player. Since the glass
 * (Feature 1) the mini player's rim is drawn by its glass, which stays under the morph (its graphics layer fades only
 * the contents), so a border of the morph's own at the start doubled that rim: the 0.20.0 device lane saw 5,500 pixels
 * of bright outline the moment the mini player was slid up (Q18-055, Q18-068 again).
 */
internal fun morphBorderAlpha(p: Float) = .10f * p * (1f - p) * 4f

/** How much of the real mini player shows at [p]: all of it at rest, none once its copies are drawn. */
internal fun miniPlayerAlpha(p: Float): Float = if (p > MORPH_SHOWN) 0f else 1f

/** The mini player's title and artist as they are written there; the morph's copies start in exactly these (Q18-055). */
@Composable internal fun miniTitleStyle(fontScale: Float) = LocalTextStyle.current.merge(if (fontScale >= MINI_SMALL_FROM) RiffChromeCollapse.miniTitleSmall else RiffChromeCollapse.miniTitle)
@Composable internal fun miniArtistStyle(fontScale: Float) = LocalTextStyle.current.merge(if (fontScale >= MINI_SMALL_FROM) RiffChromeCollapse.miniArtistSmall else RiffChromeCollapse.miniArtist)
internal const val MINI_SMALL_FROM = 1.6f

/**
 * Q18-055 (Q18-001 again): how far the flying title and artist have turned from the mini player's look into the
 * player's, at travel [t]. They start as exact copies of the mini player's text (its size, weight and width), so
 * over the hand-over they lie on it pixel for pixel; the player's larger bold look takes over once they are moving.
 */
internal fun morphRestyle(t: Float): Float = motionRamp(t, .1f, .45f)

/** How much of the real title, artwork and play buttons shows at [p]. */
internal fun morphHandoff(p: Float): Float = motionRamp(p, morphHandoffStart, morphHandoffEnd)

/** One surface occupies the mini-player bounds and animates into the full player bounds. */
@Composable
internal fun PlayerMorphHost(progress: () -> Float, model: ShellModel, compact: Boolean,
    playback: PlaybackGateway, collections: LocalCollections, bottomInset: Float,
    miniBounds: Rect?, miniElementBounds: Map<String, Rect>, fullDragging: Boolean, provider: YouTubeMusicProvider,
    onFailureAction: (FailureAction) -> Unit, onMorphDrag: (Float, Long) -> Unit,
    onNotice: (String) -> Unit, onArtist: () -> Unit, onAlbum: () -> Unit,
    onMorphRelease: (Float) -> Unit) {
    // 5.2: progress is read only in layout, drawing and layer blocks. Composition sees the three thresholds below,
    // which change a few times per gesture, so a drag no longer recomposes the host or the player every frame.
    val pNow = remember(progress) { { progress().coerceIn(0f, 1f) } }
    val tNow = remember(pNow) { { morphTravel(pNow()) } }
    val shown by remember(pNow) { derivedStateOf { pNow() > .001f } }
    val settled by remember(pNow) { derivedStateOf { pNow() >= .999f } }
    val moving by remember(pNow) { derivedStateOf { pNow().let { it > 0f && it < 1f } } }
    val panelTransport=remember(progress) {{motionRamp(progress(),.68f,1f)}}
    // Flying copies and the real elements swap over a short window once they coincide,
    // so the two are never visible side by side.
    val panelHandoff=remember(pNow) {{morphHandoff(pNow())}}
    val surfaceAlpha=remember(pNow) {{morphSurfaceAlpha(pNow())}}
    val controlsAlpha=remember(pNow) {{morphControlsAlpha(pNow())}}
    val solidControls = LocalAccessibilitySettings.current.solidControls
    val measure = LocalDensity.current
    val fullElementBounds = remember { mutableStateMapOf<String, Rect>() }
    val panelCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("player_morph")) {
        val fullWidth = maxWidth
        val fullHeight = maxHeight
        val miniX = miniBounds?.let { with(measure) { it.left.toDp() } } ?: 16.dp
        val miniY = miniBounds?.let { with(measure) { it.top.toDp() } } ?:
            maxHeight - (bottomInset + 10f).dp -
                (if (compact) 64.dp else 58.dp) - 8.dp - 62.dp
        val miniWidth = miniBounds?.let { with(measure) { it.width.toDp() } } ?: maxWidth - 32.dp
        // The panel's corner at rest (mini) and the artwork's: each read by its shape and by what draws over it.
        val panelCorner = 32.dp; val artCorner = 10.dp
        val miniHeight = miniBounds?.let { with(measure) { it.height.toDp() } } ?: 62.dp
        val fullY = 0.dp
        val miniOrigin = miniBounds ?: Rect(0f, 0f, 0f, 0f)
        fun miniPosition(name: String, fallbackX: androidx.compose.ui.unit.Dp,
            fallbackY: androidx.compose.ui.unit.Dp): Pair<androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp> {
            val bounds = miniElementBounds[name] ?: return fallbackX to fallbackY
            return with(measure) { (bounds.left - miniOrigin.left).toDp() to
                (bounds.top - miniOrigin.top).toDp() }
        }
        // Read from inside layout blocks: a landing spot measured later moves the copy without a recomposition.
        fun fullPosition(name: String, inset: androidx.compose.ui.unit.Dp,
            fallbackX: androidx.compose.ui.unit.Dp,
            fallbackY: androidx.compose.ui.unit.Dp): Pair<androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp> {
            val bounds = fullElementBounds[name] ?: return fallbackX to fallbackY
            return with(measure) { bounds.left.toDp() + inset to bounds.top.toDp() + inset }
        }
        // Measured against the panel's own coordinates in the same layout pass, so the
        // landing spots never lag the animation the way root bounds minus progress() did.
        val reportFullBounds=remember(panelCoordinates) {
            { name:String,coordinates:LayoutCoordinates ->
                            val panel=panelCoordinates[0]
                            if(panel!=null && panel.isAttached && coordinates.isAttached) {
                            val local = panel.localBoundingBoxOf(coordinates, clipBounds = false)
                            val previous = fullElementBounds[name]
                            if (previous == null ||
                                kotlin.math.abs(previous.left - local.left) > 1f ||
                                kotlin.math.abs(previous.top - local.top) > 1f ||
                                kotlin.math.abs(previous.width - local.width) > 1f ||
                                kotlin.math.abs(previous.height - local.height) > 1f)
                                fullElementBounds[name] = local
                            }
            }
        }
        Box(Modifier
            // Size and place in the layout phase: the box grows from the mini player's bounds to the whole screen.
            .layout { measurable, _ ->
                val g = morphGeometry(pNow())
                val w = (miniWidth + (fullWidth - miniWidth) * g).roundToPx().coerceAtLeast(0)
                val h = (miniHeight + (fullHeight - fullY - miniHeight) * g).roundToPx().coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(placeable.width, placeable.height) {
                    placeable.place((miniX * (1f - g)).roundToPx(), (miniY + (fullY - miniY) * g).roundToPx())
                }
            }
            .graphicsLayer { shape = RoundedCornerShape(panelCorner.toPx() * (1f - morphGeometry(pNow()))); clip = true }
            // With solid controls the mini player's glass under it is this same fill: drawn opaque from the start it
            // covered the inner half of that glass's rim, so it comes in only after the hand-over.
            .drawBehind { val p = pNow()
                drawRect(if (solidControls) Color.Black.copy(alpha = motionRamp(p, .02f, .1f)) else Color.Black.copy(alpha = p)) }
            // The rim, as the old one-dp `border` drew it: a stroke inside the rounded edge, over the content.
            .drawWithContent {
                drawContent()
                val p = pNow(); val stroke = 1.dp.toPx(); val half = stroke / 2
                val radius = panelCorner.toPx() * (1f - morphGeometry(p))
                drawRoundRect(White.copy(alpha = morphBorderAlpha(p)), topLeft = Offset(half, half),
                    size = Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius((radius - half).coerceAtLeast(0f)), style = Stroke(stroke))
            }) {
            if (shown) {
                Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                    .requiredWidth(fullWidth).requiredHeight(fullHeight - fullY)
                    .onPlaced { panelCoordinates[0] = it }
                    .then(if (!settled) Modifier.clearAndSetSemantics { } else Modifier)) {
                    NowPlayingPanel(playback, collections, provider,
                        transportAlpha = panelTransport,
                        artworkAlpha = panelHandoff,
                        sharedContentAlpha = panelHandoff,
                        surfaceAlpha = surfaceAlpha, controlsAlpha = controlsAlpha,
                        dragging = fullDragging,
                        onMorphElementBounds = reportFullBounds,
                        interactive = settled,
                        onClose = { PerfTrace.action("player_close"); model.sheet = "" },
                        onSwipeDrag = onMorphDrag,
                        onSwipeRelease = onMorphRelease,
                        onQueue = { PerfTrace.action(if(model.sheet=="queue") "queue_close" else "queue_open"); model.sheet = if(model.sheet=="queue") "mini" else "queue" },
                        queueOpen=model.sheet=="queue",onQueueClose={PerfTrace.action("queue_close");model.sheet="mini"},
                        onLibrary = { model.sheet = "libraryShortcuts" },
                        onEqualizer = { model.sheet = ""; model.push(Route.Settings(SettingsSection.Equalizer)) },
                        onLyrics = { model.sheet = "lyrics" },onArtist=onArtist,onAlbum=onAlbum,
                        onFailureAction = onFailureAction,
                        onNotice = onNotice)
                    if (!settled) {
                        Box(Modifier.fillMaxSize()
                            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null) { }
                            .pointerInput(onMorphDrag, onMorphRelease) {
                                var lastTime = 0L
                                var velocity = 0f
                                detectVerticalDragGestures(onVerticalDrag = { change, amount ->
                                    if (lastTime > 0L) velocity = -amount * 1000f /
                                        (change.uptimeMillis - lastTime).coerceAtLeast(1L)
                                    lastTime = change.uptimeMillis
                                    onMorphDrag(amount, change.uptimeMillis)
                                    change.consume()
                                }, onDragEnd = {
                                    onMorphRelease(velocity)
                                    lastTime = 0L
                                    velocity = 0f
                                }, onDragCancel = {
                                    onMorphRelease(0f)
                                    lastTime = 0L
                                    velocity = 0f
                                })
                            })
                    }
                }
            }
            if (moving) {
                // The flying copies arrive before the hand-over starts and then fade in place. They used to
                // travel until the very end, so during the hand-over each copy and the real element it hands
                // to were both visible a few dp apart: two titles, two play buttons (seen on a phone).
                // Their travel t, size and alpha are read in layout and layer blocks (5.2).
                val (miniArtX, miniArtY) = miniPosition("art", 12.dp, 11.dp)
                // Turned sideways the cover stands on the left over the whole height and melts to its right instead.
                val wide = fullWidth > fullHeight
                val heroHeight = if (wide) fullHeight else fullHeight / 2f
                val heroWidth = if (wide) fullWidth * WIDE_COVER_SHARE else fullWidth
                val artSize = { t: Float -> 40.dp + (heroWidth - 40.dp) * t }
                val artHeight = { t: Float -> 40.dp + (heroHeight - 40.dp) * t }
                val state = playback.state
                val artUrl = coverOf(state.mediaId, state.artworkUrl)
                val artFrame = Modifier
                    .absoluteOffset { val left = morphInset(tNow()); IntOffset((miniArtX * left).roundToPx(), (miniArtY * left).roundToPx()) }
                    .morphSize { val t = tNow(); artSize(t) to artHeight(t) }
                // One cover all the way: the mini player's sharp picture at first (Q18-055), melting into the background at
                // the bottom, as at rest, and at the side where the player is wider than it.
                Box(artFrame.graphicsLayer {
                        shape = RoundedCornerShape((artCorner * morphInset(tNow())).toPx()); clip = true
                        alpha = morphCopyAlpha(pNow()) }.testTag("morph_cover")) {
                    CompositionLocalProvider(LocalCoverFadeSideways provides wide) {
                        PlayerArtwork(artUrl, Modifier.fillMaxSize(), edge = {
                            val p = pNow(); val t = morphTravel(p); val g = morphGeometry(p); val left = morphInset(t)
                            if (wide) morphEdgePx((miniHeight + (fullHeight - miniHeight) * g - miniArtY * left - artHeight(t)).toPx(), size.height, morphMelt(t))
                            else morphEdgePx((miniWidth + (fullWidth - miniWidth) * g - miniArtX * left - artSize(t)).toPx(), size.width, morphMelt(t))
                        }) { morphMelt(tNow()) }
                    }
                }

                val (miniTitleX, miniTitleY) = miniPosition("title", 64.dp, 10.dp)
                val (miniArtistX, miniArtistY) = miniPosition("artist", 64.dp, 31.dp)
                fun fullTitle() = fullPosition("title", 0.dp, 20.dp, heroHeight + 8.dp)
                fun fullArtist() = fullPosition("artist", 0.dp, 20.dp, heroHeight + 38.dp)
                fun clearance(t: Float, baseY: androidx.compose.ui.unit.Dp) =
                    if (wide) RiffShell.none else (artHeight(t) + 6.dp - baseY).coerceAtLeast(0.dp) * ((t - .05f) / .15f).coerceIn(0f, 1f)
                // Both title copies sit at the same spot; so do both artist copies.
                val titleSpot = Modifier.absoluteOffset { val t = tNow(); val (fx, fy) = fullTitle()
                    val baseY = miniTitleY + (fy - miniTitleY) * t
                    IntOffset((miniTitleX + (fx - miniTitleX) * t).roundToPx(), (baseY + clearance(t, baseY)).roundToPx()) }
                val artistSpot = Modifier.absoluteOffset { val t = tNow(); val (fx, fy) = fullArtist()
                    val titleBaseY = miniTitleY + (fullTitle().second - miniTitleY) * t
                    val baseY = miniArtistY + (fy - miniArtistY) * t
                    IntOffset((miniArtistX + (fx - miniArtistX) * t).roundToPx(), (baseY + clearance(t, titleBaseY)).roundToPx()) }
                val fullTextWidth = { name: String -> fullElementBounds[name]?.let { with(measure) { it.width.toDp() } }
                    ?: (fullWidth - 120.dp) }
                val miniTextWidth = { name: String, fallback: androidx.compose.ui.unit.Dp ->
                    miniElementBounds[name]?.let { with(measure) { it.width.toDp() } } ?: fallback }
                val miniTitle = miniTitleStyle(measure.fontScale); val miniArtist = miniArtistStyle(measure.fontScale)
                val titleLine = remember { MorphLine() }; val artistLine = remember { MorphLine() }
                // The mini player's own title and artist, drawn as it draws them, growing towards the player's size.
                Text(state.title, color = White, style = miniTitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { titleLine.small = it.firstBaseline },
                    modifier = titleSpot
                        .width(miniTextWidth("title", miniWidth * .6f)).graphicsLayer {
                            val t = tNow()
                            alpha = morphCopyAlpha(pNow()) * (1f - morphRestyle(t))
                            scaleX = 1f + (RiffPlayer.title.value / miniTitle.fontSize.value - 1f) * t; scaleY = scaleX
                            translationY = titleLine.shift(titleLine.small, scaleX, t)
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                        }.testTag("morph_mini_title"))
                if (measure.fontScale < 1.8f) Text(playerArtistLabel(state.artist), color = Muted,
                    style = miniArtist, maxLines = 1, onTextLayout = { artistLine.small = it.firstBaseline },
                    modifier = artistSpot
                        .width(miniTextWidth("artist", miniWidth * .6f)).graphicsLayer {
                            val t = tNow()
                            alpha = morphCopyAlpha(pNow()) * (1f - morphRestyle(t))
                            scaleX = 1f + (RiffPlayer.artist.value / miniArtist.fontSize.value - 1f) * t; scaleY = scaleX
                            translationY = artistLine.shift(artistLine.small, scaleX, t)
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                        })
                // The player's title and artist, shrunk to the mini player's size, take over once moving.
                Text(state.title, color = White, style = androidx.compose.ui.text.TextStyle(fontFamily = InterDisplayFamily, fontSize = RiffPlayer.title,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = RiffPlayer.titleTracking),
                    onTextLayout = { titleLine.large = it.firstBaseline }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = titleSpot
                        .width(fullTextWidth("title")).graphicsLayer {
                            val t = tNow()
                            alpha = morphCopyAlpha(pNow()) * morphRestyle(t)
                            val start=miniTitle.fontSize.value/RiffPlayer.title.value
                            scaleX=start+(1f-start)*t;scaleY=scaleX
                            translationY=titleLine.shift(titleLine.large,scaleX,t)
                            transformOrigin=androidx.compose.ui.graphics.TransformOrigin(0f,0f)
                        })
                Text(playerArtistLabel(state.artist), color = White.copy(alpha = .55f),
                    fontSize = RiffPlayer.artist, maxLines = 1, onTextLayout = { artistLine.large = it.firstBaseline },
                    overflow = TextOverflow.Ellipsis,
                    modifier = artistSpot
                        .width(fullTextWidth("artist")).graphicsLayer {
                            val t = tNow()
                            scaleX=miniArtist.fontSize.value/RiffPlayer.artist.value*(1f-t)+t;scaleY=scaleX
                            if(measure.fontScale<1.8f) translationY=artistLine.shift(artistLine.large,scaleX,t)
                            transformOrigin=androidx.compose.ui.graphics.TransformOrigin(0f,0f)
                            alpha = if (measure.fontScale >= 1.8f && !miniElementBounds.containsKey("artist"))
                                morphFaintCopyAlpha(pNow()) * t else morphFaintCopyAlpha(pNow()) * morphRestyle(t)
                        })
                val controlHeight = fullHeight - (bottomInset + 10f).dp - heroHeight
                val groupGap = ((controlHeight - 294.dp) / 3f).coerceAtLeast(0.dp)
                val targetCenterY = heroHeight + 148.dp + groupGap * 2f
                val miniIconY = (miniHeight - 24.dp) / 2f
                val (miniPlayX, miniPlayY) = miniPosition("play", miniWidth - 84.dp, miniIconY)
                val (miniNextX, miniNextY) = miniPosition("next", miniWidth - 36.dp, miniIconY)
                fun fullPlay() = fullPosition("play", (RiffPlayer.play - RiffPlayer.playIcon) / 2, fullWidth / 2 - 26.dp, targetCenterY - 26.dp)
                fun fullNext() = fullPosition("next", (RiffPlayer.skip - RiffPlayer.skipIcon) / 2, fullWidth * .70f - 19.dp, targetCenterY - 19.dp)
                val playIcon = if (playback.state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
                Icon(playIcon, contentDescription = null, tint = White,
                    modifier = Modifier
                        .absoluteOffset { val t = tNow(); val (fx, fy) = fullPlay()
                            IntOffset((miniPlayX + (fx - miniPlayX) * t).roundToPx(), (miniPlayY + (fy - miniPlayY) * t).roundToPx()) }
                        .morphSize { val side = 24.dp + (RiffPlayer.playIcon - 24.dp) * tNow(); side to side }
                        .graphicsLayer { alpha = morphCopyAlpha(pNow()) }.popsWith(playIcon))
                val nextDim = if (state.queue.size > 1) 1f else .36f
                Icon(Icons.Rounded.FastForward, contentDescription = null, tint = White,
                    modifier = Modifier
                        .absoluteOffset { val t = tNow(); val (fx, fy) = fullNext()
                            IntOffset((miniNextX + (fx - miniNextX) * t).roundToPx(), (miniNextY + (fy - miniNextY) * t).roundToPx()) }
                        .morphSize { val side = 24.dp + (RiffPlayer.skipIcon - 24.dp) * tNow(); side to side }
                        .graphicsLayer {
                            alpha = if (nextDim < 1f) morphFaintCopyAlpha(pNow()) * nextDim else morphCopyAlpha(pNow())
                        })
            }
        }
    }
}

/** 5.2: a size that follows [size] during layout, so a size that moves every frame does not recompose. */
private fun Modifier.morphSize(size: () -> Pair<androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp>) = layout { measurable, _ ->
    val (w, h) = size()
    val placeable = measurable.measure(Constraints.fixed(w.roundToPx().coerceAtLeast(0), h.roundToPx().coerceAtLeast(0)))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}
