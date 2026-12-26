package com.musicglass.personal.watch

import android.content.Context
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.HapticCue
import com.musicglass.personal.KeepScreenOn
import com.musicglass.personal.LocalAccessibilitySettings
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.LocalPageFont
import com.musicglass.personal.NativeSongVideo
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.PlaybackStatus
import com.musicglass.personal.R
import com.musicglass.personal.RiffTheme
import com.musicglass.personal.White
import com.musicglass.personal.YouTubeMusicProvider
import com.musicglass.personal.activity
import com.musicglass.personal.defaultVideoQuality
import com.musicglass.personal.pictureCame
import com.musicglass.personal.quantity
import com.musicglass.personal.rememberMotionPolicy
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay
import kotlin.math.sin
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.rememberLoopClock
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.musicglass.personal.Edition

/** Watch as a child sees it: the channels and playlists a grown-up chose, one large picture beside the other, and nothing else of YouTube. */
@Composable internal fun KidsWatch(provider: YouTubeMusicProvider, playback: PlaybackGateway, accessibility: AccessibilitySettings, store: WatchStore, extras: WatchExtras = WatchExtras.shared) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val model = remember(provider, playback, provider.authRevision) { WatchModel(context, provider, playback, store, scope, extras) {} }
    val motion = rememberMotionPolicy(accessibility.reduceMotion, accessibility.motionPace); val clock = remember(context) { KidsClock(context) }
    DisposableEffect(model) { model.ready(null, short = false); onDispose { model.unwish(); model.gone(); PlaybackModes.watchDecides = false; PlaybackModes.quality = defaultVideoQuality(context) } }
    // What was asked for from outside is not for a child.
    LaunchedEffect(Unit) { WatchInbox.collect { if (it != null) WatchInbox.value = null } }
    LaunchedEffect(Unit) { if (playback.state.watch || playback.state.playing) playback.pause() }
    CompositionLocalProvider(LocalMotionPolicy provides motion, LocalAccessibilitySettings provides accessibility, LocalWatchChoices provides model.choices, LocalPageFont provides WatchLook.font) { WatchSized { RiffTheme { MaterialTheme(typography = WatchLook.type) {
        KidsPages(model, clock) } } } } }

@Composable private fun KidsPages(model: WatchModel, clock: KidsClock) { val context = LocalContext.current; val playback = model.playback; val picks = model.kept(null as List<KidPick>?) { kidPicks(model.owner) }
    var chosen by rememberSaveable { mutableStateOf("") }; var plays by remember { mutableStateOf<WatchVideo?>(null) }; var grown by remember { mutableStateOf(false) }; var sum by remember { mutableStateOf(false) }
    val most = model.choices.pick(WatchPick.KidsTime); val spent = clock.spent; val over = most > 0 && spent >= most * 60_000L + clock.extra
    // Only a video that is seen to play takes from the time.
    LaunchedEffect(plays) { if (plays != null) while (true) { delay(KIDS_LOOKS_MS); if (playback.state.playing) clock.add(KIDS_LOOKS_MS) } }
    LaunchedEffect(over) { if (over) { playback.pause(); plays = null } }
    LaunchedEffect(model, plays?.id) { val now = plays ?: return@LaunchedEffect; model.play(now); model.askAround(now) }
    fun asks() { if (Unlock.possible(context)) Unlock.ask(context.activity(), string(R.string.watch_kids_grown)) { if (it) grown = true } else sum = true }
    Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.testTag("watch_kids_mode")) { KidsSky()
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))) {
            Row(Modifier.fillMaxWidth().padding(start = WatchLook.inset, end = WatchLook.gap, top = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
                Text(string(R.string.watch_kids_hello), color = White, style = WatchLook.title, modifier = Modifier.weight(1f).semantics { heading() })
                if (most > 0 && !over) Text(quantity(R.plurals.watch_kids_left, minutesLeft(most, spent, clock.extra)), color = White, style = WatchLook.button, modifier = Modifier.clip(CircleShape).background(WatchLook.shade).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.gap).testTag("watch_kids_left"))
                WatchRound(WatchSigns.Lock, string(R.string.watch_kids_grown), "watch_kids_grown") { asks() } }
            if (over) KidsDone() else if (picks == null) Unit else if (picks.isEmpty()) Box(Modifier.fillMaxSize().padding(WatchLook.inset), contentAlignment = Alignment.Center) { Text(string(R.string.watch_kids_empty), color = White, style = WatchLook.heading, textAlign = TextAlign.Center) }
            else { val at = picks.firstOrNull { it.id == chosen }
                LazyRow(Modifier.fillMaxWidth().testTag("watch_kids_faces"), contentPadding = PaddingValues(WatchLook.inset), horizontalArrangement = Arrangement.spacedBy(WatchLook.inset)) {
                    item("all") { KidFace(null, string(R.string.watch_kids_all), at == null, "all") { chosen = "" } }
                    items(picks, { it.id }) { one -> KidFace(one, one.name, one.id == at?.id, one.id) { chosen = one.id } } }
                KidsVideos(model, if (at == null) picks.take(ALL_TAKES) else listOf(at)) { plays = it } } }
        plays?.let { video -> KidsPlayer(video, model) { playback.pause(); plays = null } } }
    if (sum) SumPanel({ sum = false }) { sum = false; grown = true }
    if (grown) WatchPanel({ grown = false }) { PanelName(string(R.string.watch_kids_grown))
        if (most > 0) WatchMenuRow(WatchSigns.Clock, string(R.string.watch_kids_more), "watch_kids_more") { clock.more(most); grown = false }
        WatchMenuRow(WatchSigns.Person, string(R.string.watch_kids_end), "watch_kids_end") { grown = false; playback.pause(); KidsMode.end(context) } }
}
private const val KIDS_LOOKS_MS = 5_000L; private const val ALL_TAKES = 12

/** The videos of [picks], in turn from each. */
@Composable private fun KidsVideos(model: WatchModel, picks: List<KidPick>, onPlay: (WatchVideo) -> Unit) { val hidden = model.kept(emptySet()) { hidden(model.owner) }
    val feeds = remember(model, picks.map { it.id }) { picks.map { model.feed("kid:${it.id}") { token -> model.ofKid(it, token) } } }; LaunchedEffect(feeds) { feeds.forEach { it.start() } }
    val videos = remember(feeds.map { it.page }, hidden) { interleaved(feeds.map { feed -> kidSafe(feed.page?.videos.orEmpty(), hidden) }).distinctBy { it.id } }
    if (videos.isEmpty()) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { if (feeds.any { it.loading }) CircularProgressIndicator(color = White) else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        Text(string(R.string.watch_kids_nothing), color = White, style = WatchLook.heading); PillKid(string(R.string.retry), "watch_kids_again") { feeds.forEach { it.start(again = true) } } } }; return }
    LazyVerticalGrid(GridCells.Adaptive(WatchLook.kidCard), Modifier.fillMaxSize().testTag("watch_kids_videos"), contentPadding = PaddingValues(start = WatchLook.inset, end = WatchLook.inset, top = WatchLook.inset, bottom = WatchLook.touch + WatchLook.inset), horizontalArrangement = Arrangement.spacedBy(WatchLook.inset), verticalArrangement = Arrangement.spacedBy(WatchLook.under)) {
        items(videos, { it.id }) { video -> LaunchedEffect(video.id) { if (feeds.size == 1 && video.id == videos.getOrNull(videos.size - 4)?.id) feeds.first().more() }
            Column(Modifier.clip(RoundedCornerShape(WatchLook.cardCorner)).clickable(role = Role.Button) { uiHaptic(); onPlay(video) }.semantics(mergeDescendants = true) {}.testTag("watch_kids_video:${video.id}"), Arrangement.spacedBy(WatchLook.gap)) {
                WatchStill(video.id, Modifier.fillMaxWidth().aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.cardCorner)))
                Text(video.title, color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = WatchLook.gap).padding(bottom = WatchLook.gap)) } } } }
@Composable private fun PillKid(words: String, tag: String, onClick: () -> Unit) = Text(words, color = WatchLook.onChosen, style = WatchLook.button, modifier = Modifier.clip(CircleShape).background(WatchLook.chosen).clickable(role = Role.Button) { uiHaptic(); onClick() }.padding(horizontal = WatchLook.under, vertical = WatchLook.inset).testTag(tag))
@Composable private fun KidFace(one: KidPick?, name: String, on: Boolean, tag: String, onClick: () -> Unit) = Column(Modifier.width(WatchLook.kidFace).clip(RoundedCornerShape(WatchLook.cardCorner)).clickable(role = Role.Tab) { uiHaptic(HapticCue.Selection); onClick() }.testTag("watch_kids_face:$tag"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterHorizontally) {
    val ring = Modifier.size(WatchLook.kidFace).clip(CircleShape).then(if (on) Modifier.border(WatchLook.dot, White, CircleShape) else Modifier)
    if (one == null || one.list) Box(ring.background(if (one == null) WatchLook.sunLow else WatchLook.soundLow), contentAlignment = Alignment.Center) { Icon(if (one == null) WatchSigns.Star else WatchSigns.List, null, tint = White, modifier = Modifier.size(WatchLook.bigPlayIcon)) } else WatchFace(one.face, one.name, WatchLook.kidFace, ring)
    Text(name, color = White, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = WatchLook.gap)) }

/** The time is up: nothing to press but the grown-ups' lock above. */
@Composable private fun KidsDone() = Column(Modifier.fillMaxSize().padding(WatchLook.inset).testTag("watch_kids_done"), Arrangement.spacedBy(WatchLook.inset, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    RestScene(true); Text(string(R.string.watch_kids_done), color = White, style = WatchLook.title, textAlign = TextAlign.Center); Text(string(R.string.watch_kids_done_more), color = White, style = WatchLook.name, textAlign = TextAlign.Center) }

/** A video over the whole screen, with few and large controls. A tap brings them up. */
@Composable private fun KidsPlayer(video: WatchVideo, model: WatchModel, onClose: () -> Unit) { val playback = model.playback; val mine = playback.state.mediaId == mediaIdOf(video.id); val wants = mine && playback.state.wantsPlayback; val ended = mine && playback.state.playback.status == PlaybackStatus.Ended
    val activity = LocalContext.current.activity(); var shows by remember(video.id) { mutableStateOf(true) }; var touched by remember { mutableIntStateOf(0) }; BackHandler(onBack = onClose); KeepScreenOn(wants && !ended); SkipsParts(model.skipper, playback, mediaIdOf(video.id))
    DisposableEffect(activity) { val before = activity?.requestedOrientation; val bars = activity?.let { WindowCompat.getInsetsController(it.window, it.window.decorView) }; activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; bars?.hide(WindowInsetsCompat.Type.systemBars()); onDispose { before?.let { activity.requestedOrientation = it }; bars?.show(if (Edition.statusBar) WindowInsetsCompat.Type.systemBars() else WindowInsetsCompat.Type.navigationBars()) } }
    LaunchedEffect(shows, touched, wants, ended) { if (shows && wants && !ended) { delay(KIDS_STAY_MS); shows = false } }; LaunchedEffect(ended) { if (ended) shows = true }
    val part by produceState(0f, video.id, playback) { while (true) { val long = playback.state.durationMs; value = if (playback.state.mediaId == mediaIdOf(video.id) && long > 0) (playback.currentPositionMs().toFloat() / long).coerceIn(0f, 1f) else 0f; delay(PLACE_LOOKS_MS) } }
    fun jump(by: Long) { touched++; val long = playback.state.durationMs; if (mine && long > 0) playback.seekTo((playback.currentPositionMs() + by).coerceIn(0L, long - 500)) }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { shows = !shows } }.testTag("watch_kids_player"), contentAlignment = Alignment.Center) {
        if (mine && PlaybackModes.watch) NativeSongVideo(playback, Modifier.fillMaxSize()); if (!pictureCame(playback, mediaIdOf(video.id), mine && PlaybackModes.picture)) WatchStill(video.id, Modifier.fillMaxSize())
        if (shows || !wants) Box(Modifier.fillMaxSize().background(WatchLook.shade).windowInsetsPadding(WindowInsets.safeDrawing).padding(WatchLook.inset)) {
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), Arrangement.spacedBy(WatchLook.inset), Alignment.CenterVertically) { KidButton(WatchSigns.Back, string(R.string.back), WatchLook.bigPlay, "watch_kids_back", onClick = onClose); Text(video.title, color = White, style = WatchLook.page, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(WatchLook.bigPlayIcon), Alignment.CenterVertically) { JumpButton(-KIDS_JUMP, "watch_kids_less", WatchLook.kidFace) { jump(-KIDS_JUMP * 1000L) }
                KidButton(if (ended) WatchSigns.Again else if (wants) WatchSigns.Pause else WatchSigns.Play, string(if (ended) R.string.watch_replay else if (wants) R.string.pause else R.string.play), WatchLook.heart, "watch_kids_play", WatchLook.accent) { touched++; if (ended) { playback.seekTo(0); playback.resume() } else if (mine) playback.toggle() else model.play(video) }
                JumpButton(KIDS_JUMP, "watch_kids_ahead", WatchLook.kidFace) { jump(KIDS_JUMP * 1000L) } }
            Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(WatchLook.badgeEdge)) { val y = center.y; val thick = size.height; val from = thick / 2; val to = size.width - from
                drawLine(White.copy(alpha = .3f), Offset(from, y), Offset(to, y), thick, androidx.compose.ui.graphics.StrokeCap.Round); if (part > 0f) drawLine(WatchLook.accent, Offset(from, y), Offset(from + (to - from) * part, y), thick, androidx.compose.ui.graphics.StrokeCap.Round) } }
        else if (model.failed) Text(string(R.string.watch_could_not_play), color = White, style = WatchLook.heading) } }
private const val KIDS_STAY_MS = 4_000L; private const val PLACE_LOOKS_MS = 500L; private const val KIDS_JUMP = 10
@Composable private fun KidButton(icon: androidx.compose.ui.graphics.vector.ImageVector, words: String, size: androidx.compose.ui.unit.Dp, tag: String, ground: Color = WatchLook.shade, onClick: () -> Unit) = Box(Modifier.size(size).clip(CircleShape).background(ground).clickable(role = Role.Button) { uiHaptic(); onClick() }.testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, words, tint = if (ground == WatchLook.accent) WatchLook.onAccent else White, modifier = Modifier.size(size / 2)) }

/** A warm evening sky with balloons that rise slowly; they hang still for who asked for less motion. */
@Composable private fun KidsSky() { val clock = rememberLoopClock()
    Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(SKY)); val t = clock() / 1000f
        BALLOONS.forEachIndexed { i, (x, big, color) -> val turn = ((t * (.012f + .004f * (i % 3)) + i * .37f) % 1.3f); val at = Offset(size.width * (x + .02f * sin(t * .5f + i)), size.height * (1.15f - turn)); val r = size.minDimension * big
            drawCircle(Brush.radialGradient(listOf(Color(color).copy(alpha = .55f), Color(color).copy(alpha = .22f)), at - Offset(r * .3f, r * .3f), r * 1.3f), r, at); drawCircle(White.copy(alpha = .35f), r * .16f, at - Offset(r * .38f, r * .4f)) } } }
private val SKY = listOf(Color(0xFF23115C), Color(0xFF5A2A8C), Color(0xFFB2478A), Color(0xFFF08A5D))
private val BALLOONS = listOf(Triple(.12f, .09f, 0xFFFF7AD1), Triple(.82f, .13f, 0xFF5FE39A), Triple(.45f, .07f, 0xFFFFE27A), Triple(.66f, .1f, 0xFF7CC7FF), Triple(.28f, .12f, 0xFFFF9F43), Triple(.93f, .06f, 0xFFC9A7FF))
