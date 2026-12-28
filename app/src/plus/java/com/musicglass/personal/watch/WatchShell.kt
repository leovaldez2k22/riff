package com.musicglass.personal.watch

import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.Crossfade
import com.musicglass.personal.LocalProblemTint
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.snapshotFlow
import android.content.Context
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.musicglass.personal.*
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.defaultVideoQuality
import com.musicglass.personal.mediaIdOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.musicglass.personal.LocalPictureLook
import com.musicglass.personal.LocalSideDoor
import com.musicglass.personal.VideoWords
import androidx.compose.runtime.MutableState
import com.musicglass.personal.activity

/** Watch, from its own tabs to the video that plays. [onListen] goes back to the music side. */
@Composable internal fun WatchApp(onListen: () -> Unit) {
    val context = LocalContext.current; val view = LocalView.current; val owner = LocalLifecycleOwner.current
    // Listen's account and session, until somebody gives Watch one of its own.
    val accounts = remember(context) { WatchAccounts.get(context) }; val provider = accounts.provider
    val playback = remember(context) { MusicPlaybackGateway(context) }
    val accessibility = remember(context) { AccessibilitySettings(context) }
    DisposableEffect(playback) { onDispose { screenGain.value = 1f; playback.close() } }
    DisposableEffect(view, owner, accessibility) { UiHaptics.bind(view, owner.lifecycle, accessibility, SystemHapticPlayer(context)); onDispose { UiHaptics.unbind(view) } }
    DisposableEffect(owner, playback, accounts) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) { playback.foregrounded(); accounts.seen(); WatchLock.back(WatchChoices(context).pick(WatchPick.Lock)) } else if (event == Lifecycle.Event.ON_STOP) { playback.backgrounded(); accounts.left(); if (context.activity()?.isChangingConfigurations != true) WatchLock.left(); WatchWidgets.refresh(context) }
        }
        owner.lifecycle.addObserver(observer); onDispose { owner.lifecycle.removeObserver(observer) }
    }
    WatchLockSeesSmallWindow(); WatchDataMeter(WatchStore.get(context), provider, playback); PictureSeen(); val said = remember { mutableStateOf<String?>(null) }
    val statusBar = remember { StatusBarRequests() }; StatusBarAppearance(statusBar)
    WatchLinked(playback, accessibility) { said.value = it }; LaunchedEffect(Unit) { withContext(Dispatchers.IO) { publishWatchShortcuts(context) } }
    // A song that Listen left in the player, or that something outside began, goes as soon as Watch is seen.
    val (playsId, playsWatch) = whatPlays(playback); LaunchedEffect(playsId, playsWatch) { if (playback.state.mediaId.isNotEmpty() && !playback.state.watch) playback.stopForSide(watch = true) }
    val pages = rememberSaveableStateHolder(); DisposableEffect(Unit) { WatchLock.back(WatchChoices(context).pick(WatchPick.Lock)); onDispose { WatchLock.left() } }
    if (KidsMode.on(context)) { KidsWatch(provider, playback, accessibility, WatchStore.get(context)); return }
    WatchDoor { pages.SaveableStateProvider("watch") { WatchScreen(provider, playback, accessibility, WatchStore.get(context), accounts = accounts, said = said, onListen = onListen) } }
}

/** What the player holds and whether that is Watch's, without the caller being composed again for every other change of it. */
@Composable private fun whatPlays(playback: PlaybackGateway): Pair<String, Boolean> { val now by remember(playback) { derivedStateOf { playback.state.mediaId to playback.state.watch } }; return now }
private const val LAST_KEPT_MS = 6_000L

/** Everything of Watch that does not belong to the activity, so that tests can show it with a player of their own. */
@Composable internal fun WatchScreen(provider: YouTubeMusicProvider, playback: PlaybackGateway, accessibility: AccessibilitySettings, store: WatchStore, extras: WatchExtras = WatchExtras.shared, accounts: WatchAccounts? = null, said: MutableState<String?>? = null, onListen: () -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val nav = rememberSaveable(saver = WatchNav.Saver) { WatchNav() }
    // Another account means other lists; the video stays with whoever opened it.
    val model = remember(provider, playback, provider.authRevision) { WatchModel(context, provider, playback, store, scope, extras) { scope.launch { snackbar.showSnackbar(it) } } }
    remember(nav, model) { nav.over = model.over; model }
    DisposableEffect(model, context) { model.front = context; onDispose { model.front = null } }; val apart = model.choices.on(WatchSwitch.PartsApart); SideEffect { PartColours.apart = apart }
    val motion = rememberMotionPolicy(accessibility.reduceMotion, accessibility.motionPace)
    // Glass is for the bar and the shrunk video alone, over the pages; everything else in Watch is flat (owner, 24 December).
    val backdrop = rememberRiffBackdrop(); val glass = rememberGlassStyle(accessibility); val flat = remember(glass) { glass.copy(quality = GlassQuality.Solid) }
    val picks = remember(model) { WatchPicks() }; val touch = remember { WatchTouch() }; val stage = remember(model) { WatchStage(model.miniCorner) { model.miniCorner = it } }; val collapse = remember { ChromeCollapseController() }
    var menu by remember { mutableStateOf<WatchVideo?>(null) }
    DisposableEffect(model) { onDispose { model.gone() } }
    // Nothing of Watch is heard any more once it is left, and Listen's own queue comes back paused.
    val door = LocalSideDoor.current; DisposableEffect(door, model) { door?.leaves = { model.twin.close(); model.talk.voice.stop(resumes = false); playback.stopForSide(watch = false, leaving = true) }; door?.stays = { playback.staysOnSide(watch = true) }; onDispose { door?.leaves = null; door?.stays = null } }
    // What plays was asked for in the name of who was signed in, and ends with them; the user's own server knows nothing of YouTube's accounts.
    val whose = remember(provider, provider.authRevision) { provider.storageScopeKey() }; val before = remember { arrayOf(whose) }
    val (playsId, playsWatch) = whatPlays(playback); LaunchedEffect(model, whose, playsId, playsWatch) { val other = before[0] != whose; before[0] = whose
        if (other && playback.state.watch && !ownServer(playback.state.mediaId.removePrefix("yt:"))) { playback.pause(); playback.clearProviderPlayback() } else model.adopt() }
    LaunchedEffect(playback) { snapshotFlow { playback.state.error }.collectLatest { it?.let { if (playback.state.watch) snackbar.showSnackbar(it) } } }
    // Where a video is goes to the cards when it stands or is left; the last of it is written down a moment later.
    LaunchedEffect(model) { snapshotFlow { playback.state.playing to playback.state.mediaId }.collectLatest { (plays, _) -> store.settle(); if (!plays) { delay(LAST_KEPT_MS); store.settle() } } }
    LaunchedEffect(model, model.video?.id) { model.video?.let { model.askAround(it) } }
    LaunchedEffect(model, model.video?.id, PlaybackModes.words, model.words.chosen, model.words.mine, model.choices.revision) { model.video?.let { model.words.follow(it) } }
    val whenQuiet = model.choices.on(WatchSwitch.WordsQuiet); LaunchedEffect(whenQuiet) { if (whenQuiet) watchQuiet(context) }
    LaunchedEffect(model) { model.tellHistory() }
    LaunchedEffect(said?.value) { said?.value?.let { said.value = null; scope.launch { snackbar.showSnackbar(it) } } }
    val keys = remember { WatchKeys() }
    val floating = floats(model, stage)
    LaunchedEffect(model) { model.readiesNext() }
    LaunchedEffect(model) { model.tools.runs() }
    LaunchedEffect(model) { model.keepsLine() }
    // What looks for news by itself is planned as it is asked for; a test has no accounts and plans nothing.
    if (accounts != null) { val digest = model.choices.pick(WatchPick.Digest); val keepsLater = model.choices.on(WatchSwitch.LaterKept); val days = model.choices.pick(WatchPick.KeepDays); LaunchedEffect(model, digest, keepsLater, days) { WatchDaily.plan(context) }
        // Other rules for downloads: what waited may go on now.
        val rules = listOf(WatchSwitch.KeepCharging, WatchSwitch.KeepHours).map(model.choices::on) to listOf(WatchPick.KeepFrom, WatchPick.KeepTo).map(model.choices::pick); LaunchedEffect(rules) { com.musicglass.personal.keep.Keeping.resume(context) } }
    val wordTaps = model.choices.on(WatchSwitch.WordsTap); DisposableEffect(model, wordTaps) { VideoWords.onWord = if (!wordTaps) null else { line, word -> playback.pause(); model.words.ask(line, word, playback.currentPositionMs()) }; onDispose { VideoWords.onWord = null } }
    DisposableEffect(model, model.choices.wordsHigh) { VideoWords.high = model.choices.wordsHigh; onDispose { VideoWords.high = 0f } }
    LaunchedEffect(model) { model.readiesSearched() }
    // Who is signed in was only ever asked for by Listen's Home, so Watch, opened first, did not know.
    val online = provider.sessionState; LaunchedEffect(model, provider.signedIn, online) { if (provider.signedIn && provider.accountProfile == null) provider.profile() }
    LaunchedEffect(model) { drainInbox(WatchInbox) { link -> when (link) {
        is WatchLink.Short -> nav.openShort(WatchShort(link.id, ""))
        is WatchLink.Video -> model.play(WatchVideo(link.id, string(R.string.watch_video)), link.startMs)
        WatchLink.Home -> model.open = false
        is WatchLink.Tab -> { model.open = false; if (nav.root != link.root || nav.route != null) nav.choose(link.root) }
        is WatchLink.Search -> { model.open = false; nav.seek(link.words) }
        is WatchLink.List -> nav.open(WatchRoute.Playlist(link.id, string(R.string.watch_playlist), link.start))
        is WatchLink.Channel -> nav.open(WatchRoute.Channel(link.id, ""))
        is WatchLink.Named -> model.extras.channelAt(link.path)?.let { nav.open(WatchRoute.Channel(it, link.path.substringAfter('/').removePrefix("@"))) } ?: if (link.path.startsWith("@")) { model.open = false; nav.seek(link.path) } else model.notice(string(R.string.watch_link_no_channel))
        is WatchLink.Clip -> model.playClip(link.id, "")
        is WatchLink.Page -> nav.open(link.route) } } }
    LaunchedEffect(model) { snapshotFlow { model.video?.id != null && playback.state.mediaId == mediaIdOf(model.video?.id.orEmpty()) && playback.state.playback.status == PlaybackStatus.Ended }.collect { if (it) model.goOn() } }
    // Listen's own quality comes back when Watch is left.
    DisposableEffect(model) { model.ready(model.video, short = false); onDispose { model.unwish(); PlaybackModes.watchDecides = false; PlaybackModes.quality = defaultVideoQuality(context) } }
    LaunchedEffect(model) { snapshotFlow { PlaybackModes.quality }.collect { model.picked(it) } }
    val watched = model.kept(emptyMap()) { calledSeen(model.owner).associateWith { 100 } + places(model.owner).associate { it.video.id to it.video.watched } }
    SkipsParts(model.skipper, playback, mediaIdOf(model.video?.id.orEmpty()))
    // Read as it changes: with the screen off nothing here is composed again.
    LaunchedEffect(model) { snapshotFlow { PlaybackModes.seen }.collect { seen -> if (!seen && model.video != null && playback.state.watch && !model.choices.on(WatchSwitch.GoesOn)) playback.pause(); if (model.choices.on(WatchSwitch.ShortsDark)) model.circles(seen) } }
    LaunchedEffect(model, model.choices.revision) { model.wish(); if (model.choices.on(WatchSwitch.HideMade)) { val had = MadeChannels.now != null; if (MadeChannels.ready(context) && !had) model.choices.stir() } }
    CompositionLocalProvider(LocalPicks provides picks, LocalFloats provides floating, LocalMotionPolicy provides motion, LocalAccessibilitySettings provides accessibility, LocalWatchChoices provides model.choices, LocalReminds provides model, LocalWatchPlaces provides watched, LocalRiffBackdrop provides backdrop, LocalPageBackdrop provides null, LocalWatchTouch provides touch, LocalWatchAccounts provides accounts, LocalChannelDoor provides remember(model, nav) { ChannelDoor(model, nav) }, LocalGlassStyle provides flat, LocalFlatGlass provides true,
        LocalProblemTint provides WatchLook.accent, LocalFrostedBackdrop provides null, LocalFrostedIntensity provides -1f, LocalPageFont provides WatchLook.font) { WatchSized { RiffTheme { MaterialTheme(typography = WatchLook.type) {
        val density = LocalDensity.current; val ime = WindowInsets.ime; val keyboard by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
        // While a Short plays the video that was watched waits out of sight; it is back in the bar once Shorts are left.
        val shorts = nav.onShorts; val waits = shorts && model.shortPlays && !model.open; val shrunk = model.video != null && !waits
        val bars = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottom = bars + WatchLook.navRise + WatchLook.nav + WatchLook.under + if (shrunk) WatchLook.mini + WatchLook.gap else RiffShell.none
        val folds = accessibility.collapseBottomBar && !model.open && !shorts
        SideEffect { with(density) { collapse.setThresholds(RiffChromeCollapse.collapseThreshold.toPx(), RiffChromeCollapse.expandThreshold.toPx()) }; collapse.enabled = folds }
        LaunchedEffect(nav.root, nav.route, folds) { collapse.reset() }
        val pageBack = RiffBackHandler(nav.canGoBack && !model.open, motion.reduced) { nav.back() }
        val videoBack = remember { arrayOfNulls<PredictiveBackState>(1) }
        videoBack[0] = RiffBackHandler(model.open && !model.full && !model.wide, motion.reduced) { touch.from = null; stage.leftAt = (1f - (videoBack[0]?.progress?.value ?: 0f) * BACK_SHRINKS).takeIf { it < 1f }; model.open = false }
        StageMoves(stage, model)
        // Under a video that fills the screen the pages rest: nothing of them is drawn, and no glass reads them.
        val covered by remember(stage, model) { derivedStateOf { model.open && stage.at >= SETTLED && (videoBack[0]?.progress?.value ?: 0f) == 0f } }
        Box(Modifier.fillMaxSize().background(WatchLook.ground).watchKeys(keys, model, nav).watchTouches(touch, keys::touched).semantics { testTagsAsResourceId = true }.testTag("watch")) {
            Box(Modifier.fillMaxSize().drawWithContent { if (!covered) drawContent() }) {
                GlassScene(backdrop) { Box(Modifier.fillMaxSize().nestedScroll(collapse.connection).pageBackPreview(pageBack)) { WatchPages(model, nav, bottom, onListen, onMenu = { menu = it }) }
                    // Every page but the settings has a bar of its own under the clock.
                    if (!shorts) EdgeFades(accessibility.solidControls, atTop = nav.route is WatchRoute.Settings) } }
            if (!keyboard && !covered && !picks.on && !(shorts && model.shortClear)) CompositionLocalProvider(LocalGlassStyle provides glass, LocalFlatGlass provides false) { WatchChrome(model, nav, stage, collapse, bars + WatchLook.navRise, Modifier.align(Alignment.BottomCenter).padding(horizontal = WatchLook.navEdge).padding(bottom = bars + WatchLook.navRise).widthIn(max = WatchLook.barMost)) }
            // A Short's comments come up over the bar, as far as leaves a good part of it to be seen.
            val talk = model.shortTalk; val lastTalk = remember { arrayOfNulls<String>(1) }; if (talk != null) lastTalk[0] = talk
            if (talk != null) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.close)) { model.shortTalk = null })
            lastTalk[0]?.let { token -> Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(SHORT_TALK)) { WatchRise(talk != null, "watch_talk", { model.shortTalk = null }, Modifier.fillMaxSize(), { model.shortTalkHigh = it }) { pulls -> WatchTalk(token, model, nav, pulls, model.shortAbout, counts = true, maker = model.shortMaker) { model.shortTalk = null } } } }
            CompositionLocalProvider(LocalPictureLook provides seenBy(model.tools.look, model.choices.pick(WatchPick.Sight))) {
            WatchPlayer(stage, model, nav, videoBack[0]!!, keyboard, onMenu = { menu = it })
            // The picture of the page stands just where it does here, on the way in and out ([Widens]).
            AnimatedVisibility(model.full && model.video != null, enter = EnterTransition.None, exit = if (model.open) ExitTransition.None else fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion))) {
                val shown = remember { model.video }; val video = model.video ?: shown ?: return@AnimatedVisibility
                Box(Modifier.graphicsLayer { alpha = if (model.hands) UNDER else 1f }) { WatchFull(video, model.known?.takeIf { it.video.id == video.id }, model, nav, if (ownServer(video.id)) model.line.let { line -> line.drop(line.indexOfFirst { it.id == video.id } + 1) } else model.suggested) }; HandsOver(model) } }
            WatchPictures(model.album)
            RiffBackHandler(picks.on, motion.reduced) { picks.end() }
            PickBar(picks, model, Modifier.align(Alignment.BottomCenter).padding(horizontal = WatchLook.navEdge).padding(bottom = bars + WatchLook.navRise).widthIn(max = WatchLook.barMost))
            WatchTurns(model, stage)
            WatchHabits(model, nav); ChatFloats(model); SaysAloud(model)
            menu?.let { video -> WatchMenu(video, model, nav, context, { message, undo -> scope.launch { snackbar.currentSnackbarData?.dismiss()
                    if (snackbar.showSnackbar(message, string(R.string.undo), duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) undo() } }) { menu = null } }
            model.tuned?.let { OptionsSheet(model, it) { model.tuned = null } }
            // The Short's own page rises as its comments do: from the bottom of the screen, over the picture.
            val info = model.shortInfo; val lastInfo = remember { arrayOfNulls<WatchDetails>(1) }; if (info != null) lastInfo[0] = info
            if (info != null) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.close)) { model.shortInfo = null })
            lastInfo[0]?.let { details -> Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(SHORT_INFO)) { ShortInfoSheet(details, info != null, model, { model.shortInfoHigh = it }) { model.shortInfo = null } } }
            model.options?.let { page -> val video = model.video; if (video == null) SideEffect { model.options = null } else OptionsSheet(model, video, page) { model.options = null } }
            ToolSheets(model)
            WordSheet(model)
            model.why?.let { WhySheet(it, model, nav) { model.why = null } }
            if (model.shortsDay) ShortsDaySheet(model) { model.shortsDay = false }
            if (model.picksHome) HomesSheet(model) { model.picksHome = false }
            model.limits?.let { (of, name) -> LimitSheet(of, name, model) { model.limits = null } }
            model.keeping?.let { WatchKeepSheet(it, model) { model.keeping = null } }
            model.sharing?.let { (video, at) -> ShareSheet(video, at) { model.sharing = null } }
            model.saving?.let { WatchSaveSheet(it, model) { model.saving = null } }
            model.reporting?.let { WatchReportSheet(it, model) { model.reporting = null } }
            model.reminding?.let { WatchRemindSheet(it, model) { model.reminding = null } }
            if (accounts != null) WatchAccountPages(accounts, nav, glass) { scope.launch { snackbar.showSnackbar(it) } }
            LaunchedEffect(nav.root, nav.route, model.open, model.full) { keys.turned() }; KeyRing(keys)
            if (floating) FloatingPicture(model)
            else SnackbarHost(snackbar, Modifier.align(Alignment.TopCenter).padding(WindowInsets.safeDrawing.asPaddingValues()).padding(top = WatchLook.badgeEdge)) { GlassNotice(it, null, WatchLook.accent) }
        }
    } } } }
}

/** How much of the screen a Short's comments take. */
private const val SHORT_TALK = .64f
/** How much of the screen a Short's own page (its title tapped) takes. */
private const val SHORT_INFO = .66f
/** Whether the bar is Listen's liquid one, which also folds; otherwise it is the plain row. */
private fun liquidTabs(motion: MotionPolicy, accessibility: AccessibilitySettings, glass: GlassStyle) = !motion.reduced && !accessibility.solidControls && glass.quality != GlassQuality.Solid

@Composable private fun WatchPages(model: WatchModel, nav: WatchNav, bottom: androidx.compose.ui.unit.Dp, onListen: () -> Unit, onMenu: (WatchVideo) -> Unit) {
    val motion = LocalMotionPolicy.current; val holder = rememberSaveableStateHolder()
    val padding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), bottom = bottom)
    AnimatedContent(Triple(nav.root, nav.stack.size, nav.route), Modifier.fillMaxSize(), label = "watch page", transitionSpec = {
        if (motion.reduced) EnterTransition.None togetherWith ExitTransition.None else {
            // To the side of the tab that is chosen; a page over a tab comes in from the right and leaves the way it came.
            val deeper = initialState.first == targetState.first; val way = if (deeper) { if (targetState.second >= initialState.second) 1 else -1 } else if (targetState.first.ordinal > initialState.first.ordinal) 1 else -1; val far = if (deeper) 5 else 10
            (fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) + slideInHorizontally(GlassMotion.timed(GlassMotion.screenMs, motion)) { it * way / far }) togetherWith
                (fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) + slideOutHorizontally(GlassMotion.exit(GlassMotion.screenMs, motion)) { -it * way / 12 } + scaleOut(GlassMotion.exit(GlassMotion.screenMs, motion), if (deeper && way > 0) .97f else 1f)) }
    }) { (root, deep, route) ->
        holder.SaveableStateProvider("$root:$deep:$route") {
            when (route) {
                is WatchRoute.Channel -> WatchChannelScreen(route, model, nav, padding, onMenu)
                is WatchRoute.Playlist -> WatchPlaylistScreen(route, model, nav, padding, onMenu)
                WatchRoute.History -> WatchHistoryScreen(model, nav, padding, onMenu)
                is WatchRoute.Settings -> SettingsGlass { if (route.group == null) WatchSettingsScreen(model, nav, padding) else WatchSettingsGroup(route.group, route.found, model, nav, padding) }
                WatchRoute.Playlists -> WatchPlaylistWall(model, nav, padding)
                WatchRoute.Channels -> WatchChannelsScreen(model, nav, padding)
                is WatchRoute.Short -> WatchShortsScreen(model, nav, padding, onMenu, WatchShort(route.id, route.title))
                is WatchRoute.Server -> if (route.kind == "kept") WatchKeptScreen(model, nav, padding) else WatchServerScreen(route, model, nav, padding)
                is WatchRoute.More -> WatchMoreScreen(route, model, nav, padding, onMenu)
                null -> when (root) {
                    WatchRoot.Home -> WatchHomeScreen(model, nav, padding, onListen, onMenu)
                    WatchRoot.Shorts -> WatchShortsScreen(model, nav, padding, onMenu)
                    WatchRoot.Subs -> WatchSubsScreen(model, nav, padding, onListen, onMenu)
                    WatchRoot.You -> WatchYouScreen(model, nav, padding, onListen, onMenu)
                    WatchRoot.Search -> WatchSearchScreen(model, nav, padding, onMenu)
                }
            }
        }
    }
}

private class WatchTabLook(val root: WatchRoot, val label: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector, val chosen: androidx.compose.ui.graphics.vector.ImageVector)
private val allTabs = listOf(WatchTabLook(WatchRoot.Home, R.string.home, WatchSigns.Home, WatchSigns.HomeOn), WatchTabLook(WatchRoot.Shorts, R.string.watch_shorts, WatchSigns.Shorts, WatchSigns.ShortsOn), WatchTabLook(WatchRoot.Subs, R.string.watch_subs, WatchSigns.Subs, WatchSigns.SubsOn), WatchTabLook(WatchRoot.You, R.string.watch_you, WatchSigns.Account, WatchSigns.AccountOn))

/** The tabs. Scrolling down they leave the screen to the videos, scrolling up brings them back. */
@Composable private fun WatchChrome(model: WatchModel, nav: WatchNav, stage: WatchStage, collapse: ChromeCollapseController, below: Dp, modifier: Modifier) {
    val motion = LocalMotionPolicy.current; val folded by animateFloatAsState(if (collapse.collapsed) 1f else 0f, GlassMotion.chromeCollapse(motion), label = "watch fold"); SideEffect { stage.folded = { folded } }
    Box(modifier.offset { IntOffset(0, ((WatchLook.nav + below) * folded).roundToPx()) }.fillMaxWidth().height(WatchLook.nav).graphicsLayer { alpha = 1f - motionRamp(stage.at, 0f, .5f) }) { WatchTabs(nav, model.choices.on(WatchSwitch.ShowShorts), { 0f }, collapse::expand) }
}

/** Listen's liquid bar with Watch's tabs; a plain row of glass for who asked for less motion or solid controls. */
@Composable private fun WatchTabs(nav: WatchNav, shorts: Boolean, folded: () -> Float, onUnfold: () -> Unit) {
    val tabs = remember(shorts) { allTabs.filter { shorts || it.root != WatchRoot.Shorts } }
    LaunchedEffect(shorts, nav.root) { if (!shorts && nav.root == WatchRoot.Shorts) nav.choose(WatchRoot.Home) }
    val motion = LocalMotionPolicy.current; val solid = LocalAccessibilitySettings.current.solidControls
    val at = tabs.indexOfFirst { it.root == nav.root }; val scene = LocalRiffBackdrop.current; val layer = scene?.kyant
    if (scene != null && layer != null && liquidTabs(motion, LocalAccessibilitySettings.current, LocalGlassStyle.current)) {
        val liquid = remember(tabs) { tabs.map { LiquidTab(it.root.name, it.icon, "watch_tab:${it.root.name}", it.chosen) { string(it.label) } } + LiquidTab("Search", WatchSigns.Seek, "watch_tab:Search") { string(R.string.search) } }
        KyantLiquidTabBar(liquid, if (at < 0) tabs.size else at, WatchLook.nav, scene, layer, { place -> uiHaptic(HapticCue.Selection); nav.choose(tabs.getOrNull(place)?.root ?: WatchRoot.Search) }, WatchLook.accent, "watch_tabs", "watch_search_tab", folded, onUnfold); return
    }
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
            }) { tabs.forEach { tab -> WatchTabItem(if (nav.root == tab.root) tab.chosen else tab.icon, string(tab.label), nav.root == tab.root, !large, solid, "watch_tab:${tab.root.name}", Modifier.weight(1f)) { nav.choose(tab.root) } } }
        }
        Surface(shape = CircleShape, color = Color.Transparent, modifier = Modifier.size(WatchLook.nav).riffGlass(GlassRole.Button, kyant = true)) {
            WatchTabItem(WatchSigns.Seek, string(R.string.search), nav.root == WatchRoot.Search, false, solid, "watch_tab:Search", Modifier.fillMaxSize()) { nav.choose(WatchRoot.Search) } }
    }
}
@Composable private fun WatchTabItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, chosen: Boolean, words: Boolean, solid: Boolean, tag: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.fillMaxHeight().clip(CircleShape).selectable(chosen, role = Role.Tab) { uiHaptic(HapticCue.Selection); onClick() }.semantics { contentDescription = label }.testTag(tag), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        val motion = LocalMotionPolicy.current; val light = GlassMotion.timed<Color>(GlassMotion.selectionMs, motion)
        val ink by animateColorAsState(if (chosen) WatchLook.accent else White, light, label = "watch tab ink"); val said by animateColorAsState(if (chosen) WatchLook.accent else if (solid) White else WatchLook.dim, light, label = "watch tab words")
        // The sign dips and springs up as its tab is chosen, and fills while it does.
        val dip = remember { Animatable(1f) }; var began by remember { mutableStateOf(false) }
        LaunchedEffect(chosen) { if (!began) { began = true; return@LaunchedEffect }; if (chosen && !motion.reduced) dip.animateTo(.8f, GlassMotion.timed(GlassMotion.pressMs, motion)); dip.animateTo(1f, GlassMotion.pop(motion)) }
        Crossfade(icon, Modifier.graphicsLayer { scaleX = dip.value; scaleY = dip.value }, GlassMotion.timed(GlassMotion.pressMs, motion), label = "watch tab sign") { Icon(it, null, tint = ink, modifier = Modifier.size(WatchLook.navIcon)) }
        if (words) Text(label, color = said, style = WatchLook.tab, maxLines = 1)
    }
}

/** What holding a video offers, or its three dots. */
@Composable private fun WatchMenu(video: WatchVideo, model: WatchModel, nav: WatchNav, context: Context, onUndoable: (String, () -> Unit) -> Unit, onGone: () -> Unit) = WatchFloatingMenu(string(R.string.watch_options), onGone) { onClose ->
    fun hide(id: String, said: Int) { onClose(); model.change { hide(model.owner, id, true) }; val told = model.refuse(video, maker = id != video.id); onUndoable(string(said)) { told?.cancel(); model.change { hide(model.owner, id, false) } } }
    if (nav.onShorts && !model.open) WatchMenuRow(WatchSigns.Gear, string(R.string.watch_options), "watch_menu_options") { onClose(); model.tuned = video }
    if (nav.onShorts && !model.open) WatchMenuRow(WatchSigns.Clear, string(R.string.watch_clear_screen), "watch_short_clear") { onClose(); model.shortClear = true }
    // YouTube's Shorts have no button for it; here it is one step away.
    model.shortNow?.takeIf { nav.onShorts && !model.open && it.video.id == video.id && watchActs }?.let { known -> val down = model.mine.rating(known) == Rating.Down; val many by produceState<VideoVotes?>(null, video.id) { if (model.choices.on(WatchSwitch.Dislikes)) value = model.extras.votes(video.id) }
        WatchMenuRow(if (down) WatchSigns.Disliked else WatchSigns.Dislike, string(R.string.watch_dislike), "watch_short_dislike", ratedCounts(known, many, model.mine.rating(known)).dislikes?.takeIf { model.choices.on(WatchSwitch.ShortsNumbers) }?.let { shortNumber(it) }.orEmpty()) { onClose(); if (!model.signedIn) model.notice(string(R.string.watch_sign_in_like)) else model.mine.rate(known, if (down) Rating.None else Rating.Down) } }
    if (!video.short && !video.upcoming && !nav.onShorts && video.id != model.video?.id) {
        WatchMenuRow(WatchSigns.QueueNext, string(R.string.watch_queue_next), "watch_menu_next") { onClose(); model.queue(video, next = true) }
        WatchMenuRow(WatchSigns.QueueLast, string(R.string.watch_queue_add), "watch_menu_queue") { onClose(); model.queue(video, next = false) }
        if (model.video != null && !ownServer(video.id)) WatchMenuRow(WatchSigns.Copy, string(R.string.watch_twin_open), "watch_menu_twin") { onClose(); model.twin.open(video) } }
    if (!ownServer(video.id) && !video.upcoming && (watchActs || !model.signedIn)) {
        val list = (nav.route as? WatchRoute.Playlist)?.takeIf { !model.open }; val kept = model.kept(emptyList()) { savedIn(model.owner, video.id) }
        val later = if (model.signedIn) model.mine.saved["$LATER|${video.id}"] ?: (list?.id == LATER) else kept.any { it.id == LATER && it.holds }
        WatchMenuRow(WatchSigns.Clock, string(if (later) R.string.watch_not_later else R.string.watch_later), "watch_menu_later") { onClose(); model.save(LATER, video, !later); model.notice(string(if (later) R.string.watch_removed_later else R.string.watch_saved_later)) }
        if (list != null && list.id != LATER && list.id != LIKED_LIST && model.changes(list.id)) WatchMenuRow(WatchSigns.Close, string(R.string.watch_remove_from_x, list.title), "watch_menu_remove") { onClose(); model.save(list.id, video, false) }
        WatchMenuRow(WatchSigns.Save, string(R.string.watch_add_to_list), "watch_menu_lists") { onClose(); model.saving = video }
        val picks = LocalPicks.current; if (picks != null && !nav.onShorts) WatchMenuRow(WatchSigns.Tick, string(R.string.watch_pick_several), "watch_menu_pick") { onClose(); picks.begin(video) } }
    if (!video.live && !video.upcoming) WatchKeepAction(video, model, onClose) { icon, words, tag, onClick -> WatchMenuRow(icon, words, tag, onClick = onClick) }
    if (video.live) WatchTapeAction(video, model, onClose) { icon, words, tag, onClick -> WatchMenuRow(icon, words, tag, onClick = onClick) }
    ShortRows(video, model, nav, onClose)
    if (video.upcoming && !ownServer(video.id)) WatchRemindAction(video, model, onClose) { icon, words, tag, onClick -> WatchMenuRow(icon, words, tag, onClick = onClick) }
    WatchMenuRow(WatchSigns.Share, string(R.string.share), "watch_menu_share") { onClose(); model.share(context, video) }
    video.channelId?.let { id ->
        WatchMenuRow(WatchSigns.Account, string(R.string.watch_open_channel), "watch_menu_channel") { onClose(); nav.open(WatchRoute.Channel(id, video.channel)) } }
    if (model.choices.on(WatchSwitch.Parts) && !ownServer(video.id)) video.channelId?.let { id -> val alone = id in model.choices.alone
        WatchMenuRow(WatchSigns.Next, string(if (alone) R.string.watch_menu_skip_again else R.string.watch_menu_skip_never), "watch_menu_alone") { model.choices.leaveAlone(id, if (alone) null else video.channel); onClose() } }
    if (nav.route == WatchRoute.History && !model.open) WatchMenuRow(WatchSigns.Close, string(R.string.watch_forget), "watch_menu_forget") { onClose(); model.forgetWatched(video) }
    if (nav.route == null && nav.root == WatchRoot.Home && !model.open && !ownServer(video.id)) WatchMenuRow(WatchSigns.Info, string(R.string.watch_why), "watch_menu_why") { onClose(); model.why = video }
    WatchMenuRow(WatchSigns.NotThis, string(R.string.not_interested), "watch_menu_hide") { hide(video.id, R.string.watch_video_hidden) }
    video.channelId?.let { id -> WatchMenuRow(WatchSigns.NotTheirs, string(R.string.watch_hide_channel), "watch_menu_hide_channel") { hide(id, R.string.watch_channel_hidden) } }
    if (!ownServer(video.id)) WatchMenuRow(WatchSigns.Flag, string(R.string.watch_report), "watch_menu_report") { onClose(); model.report(video) }
}
