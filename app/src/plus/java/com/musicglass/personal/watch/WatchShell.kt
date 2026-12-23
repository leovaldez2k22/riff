package com.musicglass.personal.watch

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.runtime.snapshotFlow
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.musicglass.personal.*
import com.musicglass.personal.NativeSongVideo
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.defaultVideoQuality
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.pictureCame
import kotlinx.coroutines.launch

/** Watch, from its own tabs to the video that plays. [onListen] goes back to the music side. */
@Composable internal fun WatchApp(onListen: () -> Unit) {
    val context = LocalContext.current; val view = LocalView.current; val owner = LocalLifecycleOwner.current
    val provider = remember(context) { YouTubeMusicProvider.shared(context) }
    val playback = remember(context) { MusicPlaybackGateway(context) }
    val accessibility = remember(context) { AccessibilitySettings(context) }
    DisposableEffect(playback) { onDispose { screenGain.value = 1f; playback.close() } }
    DisposableEffect(view, owner, accessibility) { UiHaptics.bind(view, owner.lifecycle, accessibility, SystemHapticPlayer(context)); onDispose { UiHaptics.unbind(view) } }
    DisposableEffect(owner, playback) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) { playback.foregrounded(); provider.warmStreams() } else if (event == Lifecycle.Event.ON_STOP) { playback.backgrounded(); provider.appLeft() }
        }
        owner.lifecycle.addObserver(observer); onDispose { owner.lifecycle.removeObserver(observer) }
    }
    PictureSeen()
    val statusBar = remember { StatusBarRequests() }; StatusBarAppearance(statusBar)
    WatchScreen(provider, playback, accessibility, WatchStore.get(context), onListen = {
        // Listen's own queue comes back paused; nothing starts by itself.
        if (playback.state.watch) playback.pause()
        if (playback.state.watch) playback.restoreSavedQueue { loaded -> if (!loaded) playback.clearProviderPlayback(); onListen() } else onListen()
    })
}

/** Everything of Watch that does not belong to the activity, so that tests can show it with a player of their own. */
@Composable internal fun WatchScreen(provider: YouTubeMusicProvider, playback: PlaybackGateway, accessibility: AccessibilitySettings, store: WatchStore, extras: WatchExtras = WatchExtras.shared, onListen: () -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val nav = rememberSaveable(saver = WatchNav.Saver) { WatchNav() }
    // Another account means other lists; the video stays with whoever opened it.
    val model = remember(provider, playback, provider.authRevision) { WatchModel(context, provider, playback, store, scope, extras) { scope.launch { snackbar.showSnackbar(it) } } }
    val motion = rememberMotionPolicy(accessibility.reduceMotion, accessibility.motionPace)
    val backdrop = rememberRiffBackdrop(); val glass = rememberGlassStyle(accessibility)
    var menu by remember { mutableStateOf<WatchVideo?>(null) }
    DisposableEffect(model) { onDispose { model.gone() } }
    LaunchedEffect(model, playback.state.mediaId, playback.state.watch) { model.adopt() }
    LaunchedEffect(playback.state.error) { playback.state.error?.let { if (playback.state.watch) snackbar.showSnackbar(it) } }
    LaunchedEffect(model, model.video?.id) { model.video?.let { model.askAround(it) } }
    LaunchedEffect(model, model.video?.id, PlaybackModes.words, model.words.chosen, model.choices.revision) { model.video?.let { model.words.follow(it) } }
    val whenQuiet = model.choices.on(WatchSwitch.WordsQuiet); LaunchedEffect(whenQuiet) { if (whenQuiet) watchQuiet(context) }
    LaunchedEffect(model) { model.tellHistory() }
    LaunchedEffect(model) { drainInbox(WatchInbox) { link -> when (link) {
        is WatchLink.Video -> model.play(WatchVideo(link.id, string(R.string.watch_video)), link.startMs)
        WatchLink.Home -> model.open = false
        WatchLink.Settings -> { model.open = false; nav.open(WatchRoute.Settings()) }
        is WatchLink.List -> { model.open = false; nav.open(WatchRoute.Playlist(link.id, string(R.string.watch_playlist))) }
        is WatchLink.Channel -> { model.open = false; nav.open(WatchRoute.Channel(link.id, "")) } } } }
    LaunchedEffect(model) { snapshotFlow { model.video?.id != null && playback.state.mediaId == mediaIdOf(model.video?.id.orEmpty()) && playback.state.playback.status == PlaybackStatus.Ended }.collect { if (it) model.goOn() } }
    // Listen's own quality comes back when Watch is left.
    DisposableEffect(model) { model.ready(model.video, short = false); onDispose { model.unwish(); PlaybackModes.watchDecides = false; PlaybackModes.quality = defaultVideoQuality(context) } }
    LaunchedEffect(model) { snapshotFlow { PlaybackModes.quality }.collect { model.picked(it) } }
    val watched = model.kept(emptyMap()) { places(model.owner).associate { it.video.id to it.video.watched } }
    SkipsParts(model.skipper, playback, mediaIdOf(model.video?.id.orEmpty()))
    BackHandler(nav.canGoBack && !model.open) { nav.back() }
    BackHandler(model.open && !model.full) { model.open = false }
    val floating = floats(model)
    // Read as it changes: with the screen off nothing here is composed again.
    LaunchedEffect(model) { snapshotFlow { PlaybackModes.seen }.collect { seen -> if (!seen && model.video != null && playback.state.watch && !model.choices.on(WatchSwitch.GoesOn)) playback.pause(); if (model.choices.on(WatchSwitch.ShortsDark)) model.circles(seen) } }
    LaunchedEffect(model, model.choices.revision) { model.wish(); if (model.choices.on(WatchSwitch.HideMade)) { val had = MadeChannels.now != null; if (MadeChannels.ready(context) && !had) model.choices.stir() } }
    CompositionLocalProvider(LocalFloats provides floating, LocalMotionPolicy provides motion, LocalAccessibilitySettings provides accessibility, LocalWatchChoices provides model.choices, LocalWatchPlaces provides watched, LocalRiffBackdrop provides backdrop, LocalPageBackdrop provides null, LocalGlassStyle provides glass,
        LocalFrostedIntensity provides if (accessibility.solidControls) -1f else accessibility.frostedIntensity) { RiffTheme {
        val density = LocalDensity.current; val keyboard = WindowInsets.ime.getBottom(density) > 0
        val shrunk = model.video != null && !model.open
        val bars = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottom = bars + WatchLook.navRise + WatchLook.nav + WatchLook.under + if (shrunk) WatchLook.mini + WatchLook.gap else RiffShell.none
        Box(Modifier.fillMaxSize().background(WatchLook.ground).semantics { testTagsAsResourceId = true }.testTag("watch")) {
            GlassScene(backdrop) { WatchPages(model, nav, bottom, onListen, onMenu = { menu = it }) }
            if (!keyboard) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = WatchLook.navEdge).padding(bottom = bars + WatchLook.navRise), verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
                AnimatedVisibility(shrunk, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) { WatchMini(model) }
                WatchTabs(nav, model.choices.on(WatchSwitch.ShowShorts))
            }
            AnimatedVisibility(model.open && model.video != null, enter = if (motion.reduced) fadeIn() else slideInVertically(GlassMotion.timed(GlassMotion.playerMs, motion)) { it }, exit = if (motion.reduced) fadeOut() else slideOutVertically(GlassMotion.exit(GlassMotion.playerMs, motion)) { it }) {
                WatchVideoPage(model, nav, onMenu = { menu = it }) }
            menu?.let { video -> WatchMenu(video, model, nav, context, { message, undo -> scope.launch { snackbar.currentSnackbarData?.dismiss()
                if (snackbar.showSnackbar(message, string(R.string.undo), duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) undo() } }) { menu = null } }
            model.saving?.let { WatchSaveSheet(it, model) { model.saving = null } }
            if (floating) FloatingPicture(model)
            else SnackbarHost(snackbar, Modifier.align(Alignment.TopCenter).padding(WindowInsets.safeDrawing.asPaddingValues()).padding(top = WatchLook.badgeEdge)) { GlassNotice(it) }
        }
    } }
}

@Composable private fun WatchPages(model: WatchModel, nav: WatchNav, bottom: androidx.compose.ui.unit.Dp, onListen: () -> Unit, onMenu: (WatchVideo) -> Unit) {
    val motion = LocalMotionPolicy.current; val holder = rememberSaveableStateHolder()
    val padding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), bottom = bottom)
    AnimatedContent(Triple(nav.root, nav.stack.size, nav.route), Modifier.fillMaxSize(), label = "watch page", transitionSpec = {
        if (motion.reduced) EnterTransition.None togetherWith ExitTransition.None else {
            val way = when { initialState.first != targetState.first -> 0; targetState.second >= initialState.second -> 1; else -> -1 }
            (fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) + slideInHorizontally(GlassMotion.timed(GlassMotion.screenMs, motion)) { it * way / 12 }) togetherWith
                (fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion)) + slideOutHorizontally(GlassMotion.exit(GlassMotion.screenMs, motion)) { -it * way / 12 }) }
    }) { (root, deep, route) ->
        holder.SaveableStateProvider("$root:$deep:$route") {
            when (route) {
                is WatchRoute.Channel -> WatchChannelScreen(route, model, nav, padding, onMenu)
                is WatchRoute.Playlist -> WatchPlaylistScreen(route, model, nav, padding, onMenu)
                WatchRoute.History -> WatchHistoryScreen(model, nav, padding, onMenu)
                is WatchRoute.Settings -> if (route.group == null) WatchSettingsScreen(model, nav, padding, onListen) else WatchSettingsGroup(route.group, route.found, model, nav, padding)
                WatchRoute.Playlists -> WatchPlaylistWall(model, nav, padding)
                is WatchRoute.Server -> if (route.kind == "kept") WatchKeptScreen(model, nav, padding) else WatchServerScreen(route, model, nav, padding)
                null -> when (root) {
                    WatchRoot.Home -> WatchHomeScreen(model, nav, padding, onListen, onMenu)
                    WatchRoot.Shorts -> WatchShortsScreen(model, nav, padding, onMenu)
                    WatchRoot.Subs -> WatchSubsScreen(model, nav, padding, onMenu)
                    WatchRoot.You -> WatchYouScreen(model, nav, padding, onListen, onMenu)
                    WatchRoot.Search -> WatchSearchScreen(model, nav, padding, onMenu)
                }
            }
        }
    }
}

private class WatchTabLook(val root: WatchRoot, val label: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector)
private val allTabs = listOf(WatchTabLook(WatchRoot.Home, R.string.home, NavIcons.Home), WatchTabLook(WatchRoot.Shorts, R.string.watch_shorts, WatchIcons.Shorts), WatchTabLook(WatchRoot.Subs, R.string.watch_subs, WatchIcons.Subs), WatchTabLook(WatchRoot.You, R.string.watch_you, WatchIcons.You))

/** The glass bar with its round Search button, as Listen's. */
@Composable private fun WatchTabs(nav: WatchNav, shorts: Boolean) {
    val tabs = remember(shorts) { allTabs.filter { shorts || it.root != WatchRoot.Shorts } }
    LaunchedEffect(shorts, nav.root) { if (!shorts && nav.root == WatchRoot.Shorts) nav.choose(WatchRoot.Home) }
    val motion = LocalMotionPolicy.current; val solid = LocalAccessibilitySettings.current.solidControls
    val at = tabs.indexOfFirst { it.root == nav.root }
    val pill = remember { Animatable((if (at < 0) tabs.lastIndex else at).toFloat()) }; var held by remember { mutableStateOf(false) }; val scope = rememberCoroutineScope()
    LaunchedEffect(at, held, tabs.size) { if (!held) pill.animateTo((if (at < 0) tabs.lastIndex else at).toFloat(), GlassMotion.settle(motion)) }
    val lift by animateFloatAsState(if (held) 1f else 0f, GlassMotion.settle(motion), label = "watch tab lift"); val lit by animateFloatAsState(if (at < 0 && !held) 0f else 1f, GlassMotion.timed(GlassMotion.selectionMs, motion), label = "watch tab light")
    val large = LocalDensity.current.fontScale >= 1.6f
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // A finger drawn along the bar takes the light with it; where it is let go is chosen, Search included.
    Row(Modifier.fillMaxWidth().height(WatchLook.nav).pointerInput(tabs, rtl) {
        val slot = (size.width - size.height - WatchLook.gap.toPx()) / tabs.size; fun place(x: Float) = (if (rtl) size.width - x else x) / slot
        var over = -1; fun end(choose: Boolean) { held = false; if (choose && over >= 0) nav.choose(tabs.getOrNull(over)?.root ?: WatchRoot.Search); over = -1 }
        detectHorizontalDragGestures(onDragStart = { held = true }, onDragEnd = { end(true) }, onDragCancel = { end(false) }) { change, _ -> change.consume(); val x = place(change.position.x); val now = x.toInt().coerceIn(0, tabs.size)
            if (now != over) { if (over >= 0) uiHaptic(HapticCue.Selection); over = now }; scope.launch { pill.snapTo((x - .5f).coerceIn(0f, tabs.lastIndex.toFloat())) } }
    }, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        Surface(shape = RoundedCornerShape(WatchLook.nav / 2), color = Color.Transparent, modifier = Modifier.weight(1f).fillMaxHeight().riffGlass(GlassRole.Bar, kyant = true).testTag("watch_tabs")) {
            Row(Modifier.fillMaxSize().drawBehind {
                val slot = size.width / tabs.size; val inset = RiffLiquidTabs.pillInset.toPx() * (1f - lift); val high = size.height - inset * 2
                val left = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - slot * (pill.value + 1) else slot * pill.value
                drawRoundRect(Color.White.copy(alpha = (.14f + .08f * lift) * lit), Offset(left + inset, inset), Size(slot - inset * 2, high), CornerRadius(high / 2))
            }) { tabs.forEach { tab -> WatchTabItem(tab.icon, string(tab.label), nav.root == tab.root, !large, solid, "watch_tab:${tab.root.name}", Modifier.weight(1f)) { nav.choose(tab.root) } } }
        }
        Surface(shape = CircleShape, color = Color.Transparent, modifier = Modifier.size(WatchLook.nav).riffGlass(GlassRole.Button, kyant = true)) {
            WatchTabItem(NavIcons.Search, string(R.string.search), nav.root == WatchRoot.Search, false, solid, "watch_tab:Search", Modifier.fillMaxSize()) { nav.choose(WatchRoot.Search) } }
    }
}
@Composable private fun WatchTabItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, chosen: Boolean, words: Boolean, solid: Boolean, tag: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.fillMaxHeight().clip(CircleShape).selectable(chosen, role = Role.Tab) { uiHaptic(HapticCue.Selection); onClick() }.semantics { contentDescription = label }.testTag(tag), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        val ink = if (chosen) WatchLook.accent else White
        Icon(icon, null, tint = ink, modifier = Modifier.size(WatchLook.navIcon)); if (words) Text(label, color = if (chosen || solid) ink else WatchLook.dim, style = WatchLook.tab, maxLines = 1)
    }
}

/** The video shrunk to a bar: its still, its name, play and close. */
@Composable private fun WatchMini(model: WatchModel) {
    val video = model.video ?: return; val playback = model.playback
    val playing by remember(playback) { derivedStateOf { playback.state.watch && playback.state.wantsPlayback } }
    val mine = playback.state.mediaId == mediaIdOf(video.id) && PlaybackModes.watch && !LocalFloats.current; val came = pictureCame(playback, mediaIdOf(video.id), mine && PlaybackModes.picture)
    Surface(shape = RoundedCornerShape(WatchLook.miniCorner), color = Color.Transparent, modifier = Modifier.fillMaxWidth().height(WatchLook.mini).riffGlass(GlassRole.Bar, kyant = true, cornerRadius = WatchLook.miniCorner).testTag("watch_mini")) {
        Box(Modifier.fillMaxSize().drawBehind {
            val length = playback.state.durationMs; if (length <= 0) return@drawBehind
            val high = WatchLook.badgePadV.toPx(); drawRect(WatchLook.accent, Offset(0f, size.height - high), Size(size.width * (playback.positionMs.toFloat() / length).coerceIn(0f, 1f), high))
        }) {
            Row(Modifier.fillMaxSize().clickable(onClickLabel = string(R.string.watch_open_video)) { uiHaptic(HapticCue.PlayerOpen); model.open = true }.padding(start = WatchLook.gap), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(WatchLook.miniPicture).aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.miniPictureCorner))) { if (mine) NativeSongVideo(playback, Modifier.fillMaxSize(), fill = true, words = false); if (!came) WatchStill(video.id, Modifier.fillMaxSize(), large = false) }
                Column(Modifier.weight(1f).padding(start = WatchLook.badgeEdge)) { Text(shownTitle(video.id, video.title), color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (video.channel.isNotEmpty()) Text(video.channel, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Box(Modifier.size(WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(if (playing) HapticCue.Pause else HapticCue.Play); playback.toggle() }.testTag("watch_mini_play"), contentAlignment = Alignment.Center) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (playing) R.string.pause else R.string.play), tint = White) }
                Box(Modifier.size(WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(HapticCue.Dismiss); model.close() }.testTag("watch_mini_close"), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, string(R.string.close), tint = White) }
            }
        }
    }
}

/** What holding a video offers, or its three dots. */
@Composable private fun WatchMenu(video: WatchVideo, model: WatchModel, nav: WatchNav, context: Context, onUndoable: (String, () -> Unit) -> Unit, onClose: () -> Unit) = GlassSheet(onClose) {
    Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(WatchLook.sheetPicture).aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.miniPictureCorner))) { WatchStill(video.id, Modifier.fillMaxSize(), large = false) }
        Column(Modifier.weight(1f)) { Text(video.title, color = White, style = WatchLook.button, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(watchLine(video), color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    fun hide(id: String, said: Int) { onClose(); model.change { hide(model.owner, id, true) }; val told = if (id == video.id) model.refuse(video) else null; onUndoable(string(said)) { told?.cancel(); model.change { hide(model.owner, id, false) } } }
    if (nav.root == WatchRoot.Shorts && nav.route == null && !model.open) WatchMenuRow(Icons.Rounded.Tune, string(R.string.watch_options), "watch_menu_options") { onClose(); model.tuned = video }
    if (!ownServer(video.id) && !video.upcoming && (watchActs || !model.signedIn)) {
        val list = (nav.route as? WatchRoute.Playlist)?.takeIf { !model.open }; val kept = model.kept(emptyList()) { savedIn(model.owner, video.id) }
        val later = if (model.signedIn) model.mine.saved["$LATER|${video.id}"] ?: (list?.id == LATER) else kept.any { it.id == LATER && it.holds }
        WatchMenuRow(Icons.Rounded.WatchLater, string(if (later) R.string.watch_not_later else R.string.watch_later), "watch_menu_later") { onClose(); model.save(LATER, video, !later); model.notice(string(if (later) R.string.watch_removed_later else R.string.watch_saved_later)) }
        if (list != null && list.id.startsWith(ON_PHONE)) WatchMenuRow(Icons.Rounded.Close, string(R.string.watch_remove_from_x, list.title), "watch_menu_remove") { onClose(); model.save(list.id, video, false) }
        WatchMenuRow(Icons.Rounded.Add, string(R.string.watch_add_to_list), "watch_menu_lists") { onClose(); model.saving = video } }
    if (!video.live && !video.upcoming) WatchKeepAction(video, model) { icon, words, tag, onClick -> WatchMenuRow(icon, words, tag, onClick = onClick) }
    WatchMenuRow(Icons.Rounded.Share, string(R.string.share), "watch_menu_share") { onClose(); shareVideo(context, video.id, video.title) }
    video.channelId?.let { id ->
        WatchMenuRow(Icons.Rounded.Subscriptions, string(R.string.watch_open_channel), "watch_menu_channel") { onClose(); model.open = false; nav.open(WatchRoute.Channel(id, video.channel)) } }
    if (model.choices.on(WatchSwitch.Parts) && !ownServer(video.id)) video.channelId?.let { id -> val alone = id in model.choices.alone
        WatchMenuRow(Icons.Rounded.SkipNext, string(if (alone) R.string.watch_menu_skip_again else R.string.watch_menu_skip_never), "watch_menu_alone") { model.choices.leaveAlone(id, if (alone) null else video.channel); onClose() } }
    WatchMenuRow(Icons.Rounded.Block, string(R.string.not_interested), "watch_menu_hide") { hide(video.id, R.string.watch_video_hidden) }
    video.channelId?.let { id -> WatchMenuRow(Icons.Rounded.PersonOff, string(R.string.watch_hide_channel), "watch_menu_hide_channel") { hide(id, R.string.watch_channel_hidden) } }
    Box(Modifier.height(WatchLook.gap))
}
