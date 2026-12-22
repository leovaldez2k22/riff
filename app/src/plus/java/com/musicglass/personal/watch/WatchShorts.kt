package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.HapticCue
import com.musicglass.personal.KeepScreenOn
import com.musicglass.personal.NativeSongVideo
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.pictureCame
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay

/** Shorts one under another, each filling the screen and playing round. Swipe up for the next; a tap pauses. */
@Composable internal fun WatchShortsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val feed = remember(model) { model.feed("shorts") { token -> model.catalog.shorts(token) } }; LaunchedEffect(feed) { feed.start() }
    val hidden = model.kept(emptySet()) { hidden(model.owner) }; val shorts = remember(feed.page, hidden) { feed.page?.without(hidden)?.items.orEmpty().filterIsInstance<WatchShort>() }
    val pager = rememberPagerState { shorts.size }; val playback = model.playback; var talk by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pager.currentPage, shorts.size) { if (shorts.isNotEmpty() && pager.currentPage >= shorts.size - 4) feed.more() }
    // Only the Short the finger has settled on is asked for, so flicking through many costs nothing.
    val at = shorts.getOrNull(pager.settledPage)
    LaunchedEffect(at?.id) { if (at != null) { delay(SETTLE_MS); model.playShort(at) } }
    LaunchedEffect(pager.settledPage) { talk = null }
    DisposableEffect(model) { onDispose { model.leaveShorts() } }
    val playing by remember(playback) { derivedStateOf { playback.state.watch && playback.state.playing } }; KeepScreenOn(playing)
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("watch_shorts")) {
        if (shorts.isEmpty()) Box(Modifier.fillMaxSize().padding(padding).padding(horizontal = WatchLook.edge), contentAlignment = Alignment.Center) { if (feed.failure != null) ContentProblem(feed.failure?.message, feed::retry) else CircularProgressIndicator(color = Color.White, modifier = Modifier.size(WatchLook.bigPlayIcon)) }
        else VerticalPager(pager, Modifier.fillMaxSize(), key = { shorts[it].id }) { page -> Short(shorts[page], page == pager.settledPage, model, nav, padding) { talk = it } }
        talk?.let { token -> Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxSize(.68f).padding(bottom = padding.calculateBottomPadding())) { WatchTalk(token, model, nav) { talk = null } } }
    }
}
private const val SETTLE_MS = 150L

@Composable private fun Short(short: WatchShort, here: Boolean, model: WatchModel, nav: WatchNav, padding: PaddingValues, onTalk: (String) -> Unit) {
    val playback = model.playback; val context = LocalContext.current
    val mine by remember(playback, short.id) { derivedStateOf { playback.state.mediaId == "yt:${short.id}" } }; val wants by remember(playback) { derivedStateOf { playback.state.wantsPlayback } }
    var details by remember(short.id) { mutableStateOf<WatchDetails?>(null) }; LaunchedEffect(short.id, here) { if (here && details == null) details = model.catalog.details(short.id).getOrNull() }
    val came = pictureCame(playback, "yt:${short.id}", here && mine && PlaybackModes.picture); var upright by remember(short.id) { mutableStateOf(true) }
    Box(Modifier.fillMaxSize().pointerInput(short.id) { detectTapGestures(onTap = { uiHaptic(if (playback.state.wantsPlayback) HapticCue.Pause else HapticCue.Play); playback.toggle() }) }.testTag("watch_short_page:${short.id}")) {
        if (here && mine) NativeSongVideo(playback, Modifier.fillMaxSize(), fill = true)
        if (!came) AsyncImage(if (upright) short.picture else watchPicture(short.id), null, Modifier.fillMaxSize().background(Color.Black), contentScale = ContentScale.Crop, onError = { upright = false })
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = .35f), .18f to Color.Transparent, .6f to Color.Transparent, 1f to Color.Black.copy(alpha = .8f))))
        if (here && mine && !wants) Icon(Icons.Rounded.PlayArrow, null, tint = Color.White.copy(alpha = .9f), modifier = Modifier.align(Alignment.Center).size(WatchLook.channelFace))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = WatchLook.edge, end = WatchLook.gap, bottom = padding.calculateBottomPadding()), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f).padding(bottom = WatchLook.gap), verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
                details?.channel?.let { channel -> Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); nav.open(WatchRoute.Channel(channel.id, channel.name)) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
                    WatchFace(channel.avatar, channel.name, WatchLook.avatar); Text(channel.name, color = Color.White, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)); FollowButton(channel, model) } }
                Text(details?.video?.title ?: short.title, color = Color.White, style = WatchLook.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
                details?.likes?.takeIf { it.isNotBlank() }?.let { Side(Icons.Rounded.ThumbUp, it, string(R.string.watch_likes_x, it), "watch_short_likes", null) }
                details?.comments?.let { token -> Side(Icons.Rounded.ChatBubble, string(R.string.watch_comments), string(R.string.watch_comments), "watch_short_comments") { onTalk(token) } }
                Side(Icons.Rounded.Share, string(R.string.share), string(R.string.share), "watch_short_share") { shareVideo(context, short.id, details?.video?.title ?: short.title) }
            }
        }
        if (here && mine) Box(Modifier.align(Alignment.BottomStart).padding(bottom = padding.calculateBottomPadding() - WatchLook.gap).fillMaxWidth().height(WatchLook.badgePadV).drawBehind {
            drawRect(Color.White.copy(alpha = .25f)); val length = playback.state.durationMs; if (length > 0) drawRect(Color.White, Offset.Zero, Size(size.width * (playback.positionMs.toFloat() / length).coerceIn(0f, 1f), size.height)) })
    }
}
@Composable private fun Side(icon: ImageVector, label: String, spoken: String, tag: String, onClick: (() -> Unit)?) = Column(Modifier.size(WatchLook.nav).clip(CircleShape).then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button) { uiHaptic(); onClick() }).semantics(mergeDescendants = true) { contentDescription = spoken }.testTag(tag), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    Icon(icon, null, tint = Color.White, modifier = Modifier.size(WatchLook.menuIcon)); Text(label, color = Color.White, style = WatchLook.tab, maxLines = 1) }
