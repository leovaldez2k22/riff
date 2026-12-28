package com.musicglass.personal

import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** The collection the screen being drawn was opened for. Null outside a collection screen. */
internal val LocalCollectionRoute = androidx.compose.runtime.compositionLocalOf<Route.Collection?> { null }

/** The tabs from first to last, so a change of tab moves the way the finger went. */
private val TAB_ORDER = listOf("Home", "Podcasts", "Radio", "Library", "Search")

@Composable
internal fun ShellScene(model: ShellModel, compact: Boolean, showChrome: Boolean,
    playback: PlaybackGateway, collections: LocalCollections, provider: YouTubeMusicProvider,
    ambient: androidx.compose.runtime.State<AmbientPalette>,
    onNotice: (String) -> Unit,
    onCategoryBounds: (String, androidx.compose.ui.geometry.Rect?) -> Unit = { _, _ -> },
    /** Feature 30: room for the rail and the player pane on a wide window; there the bottom holds the mini player at most. */
    insets: ShellInsets = ShellInsets(RiffShell.none, RiffShell.none), bottomTabs: Boolean = true, showMini: Boolean = model.miniVisible) {
    DisposableEffect(playback,model) {
        (playback as? MusicPlaybackGateway)?.onLivePlay={track->
            model.sheet="mini"
        }
        onDispose {(playback as? MusicPlaybackGateway)?.onLivePlay=null}
    }
    WifiSyncLinkHost(playback, onNotice)
    LaunchedEffect(model.tab,provider.authRevision) {
        provider.checkFeedWindow()
        if(model.tab=="Library" && provider.signedIn) provider.scanLibraryPlaylists().onFailure {onNotice(it.message?:string(R.string.could_not_check_playlists))}
    }
    val holder = rememberSaveableStateHolder()
    val navigationInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val link = wifiSyncLink
    val showRemoteBanner = showChrome && !playback.state.playing && link?.controllingLaptop == false &&
        link.connected != null && link.handler.laptopPlaying?.playing == true
    val chromePaddingTarget = if (!bottomTabs) { if (showChrome && showMini) RiffShell.miniOnly else RiffShell.bare }
    else if (!showChrome) RiffShell.bare else if (showMini) {
        if (compact) RiffShell.compactChrome else RiffShell.regularChrome
    } else if (compact) RiffShell.compactTabs else RiffShell.regularTabs
    val linkedInset = if (showRemoteBanner) RiffShell.linkedPlaybackInset else RiffShell.none
    val motion = LocalMotionPolicy.current
    val chromePadding by animateDpAsState(chromePaddingTarget + linkedInset,
        GlassMotion.timed(GlassMotion.selectionMs, motion), label = "chrome inset")
    val totalBottomPadding = chromePadding + navigationInset
    Box(Modifier.fillMaxSize()) {
        ShellBackdrop(LocalAccessibilitySettings.current.background, { playback.state.artworkUrl?.takeUnless { playback.state.video || playback.state.live } }, ambient,
            LocalPageBackdrop.current?.let { Modifier.riffBackdropSource(it) } ?: Modifier)
        // Dismissing hides the expired-session banner until the account or session changes.
        var expiredBannerDismissed by remember(provider.authRevision, provider.sessionState) { mutableStateOf(false) }
        AnimatedContent(targetState = model.screen,
            transitionSpec = {
                if (motion.reduced) EnterTransition.None togetherWith ExitTransition.None
                else if (initialState.route is Route.Settings && targetState.route is Route.Settings && initialState.tab == targetState.tab) {
                    // Between Settings' pages (owner, 30 Oct): the page opened grows out of the one behind it, which
                    // grows past the eye and fades; back, the other way round.
                    val deeper = targetState.depth >= initialState.depth
                    (fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) +
                        scaleIn(GlassMotion.timed(GlassMotion.screenMs, motion), initialScale = if (deeper) .9f else 1.05f) +
                        slideInVertically(GlassMotion.timed(GlassMotion.screenMs, motion)) { if (deeper) it / 24 else -it / 40 }) togetherWith
                        (fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion)) +
                            scaleOut(GlassMotion.exit(GlassMotion.screenMs, motion), targetScale = if (deeper) 1.05f else .92f))
                } else {
                    // Deeper slides in from the end, back slides the other way; another tab comes a little from its own side.
                    val part = if (initialState.tab != targetState.tab) 24 else 12
                    val direction = when {
                        initialState.tab != targetState.tab -> (TAB_ORDER.indexOf(targetState.tab) - TAB_ORDER.indexOf(initialState.tab)).coerceIn(-1, 1)
                        targetState.depth >= initialState.depth && targetState.depth > 0 -> 1
                        else -> -1
                    }
                    (fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) +
                        slideInHorizontally(GlassMotion.timed(GlassMotion.screenMs, motion)) {
                            it * direction / part
                        }) togetherWith
                        (fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion)) +
                            slideOutHorizontally(GlassMotion.exit(GlassMotion.screenMs, motion)) {
                                -it * direction / part
                            })
                }
            }, label = "scene navigation", modifier = Modifier.fillMaxSize().padding(start = insets.start, end = insets.end)) { screen ->
        val tab = screen.tab; val route = screen.wire
        // Declared before the state holder below, so it is disposed after the holder has saved: a screen
        // that was closed, not just covered, has what it remembered dropped once it has left.
        DisposableEffect(screen.key) { onDispose { if (screen.key !in model.screenKeys) holder.removeState(screen.key) } }
        holder.SaveableStateProvider(screen.key) {
        // A screen draws the collection it was opened for, also while it slides away under the next one.
        androidx.compose.runtime.CompositionLocalProvider(LocalCollectionRoute provides screen.collection) {
        androidx.compose.runtime.key(if(route.isEmpty()) model.rootRevisions[tab]?:0 else 0) {
        // The typed route this name stands for; a collection carries its id in the model.
        when (Route.plain(route)) {
            Route.Account -> AccountScreen(model, provider, collections, playback, onNotice)
            Route.DeviceAudio -> OnDeviceScreen(model, totalBottomPadding, playback)
            Route.Downloads -> DownloadsScreen(model,totalBottomPadding,playback,onNotice)
            Route.Settings(SettingsSection.Main) -> SettingsScreen(model,totalBottomPadding,provider,collections,onNotice)
            Route.Settings(SettingsSection.Sound), Route.Settings(SettingsSection.Playback), Route.Settings(SettingsSection.Devices),
            Route.Settings(SettingsSection.Look), Route.Settings(SettingsSection.Lyrics),
            Route.Settings(SettingsSection.Downloads), Route.Settings(SettingsSection.Library), Route.Settings(SettingsSection.About),
            Route.Settings(SettingsSection.Moods) -> SettingsSectionScreen(model, (Route.plain(route) as Route.Settings).section, totalBottomPadding, onNotice)
            Route.Encore -> EncoreScreen(model,totalBottomPadding,provider,playback,onNotice)
            Route.PhonePlaylists -> PhonePlaylistsScreen(model,totalBottomPadding,provider,playback,onNotice)
            Route.PlaylistLink -> Edition.PlaylistLinkPage(model,totalBottomPadding,provider,onNotice)
            Route.Settings(SettingsSection.NotInterested) -> NotInterestedScreen(model,totalBottomPadding,playback,onNotice)
            Route.Settings(SettingsSection.Scrobbling) -> ScrobblingScreen(model,totalBottomPadding,onNotice)
            Route.Settings(SettingsSection.Storage) -> StorageScreen(model,totalBottomPadding,onNotice)
            Route.Settings(SettingsSection.WifiSync) -> WifiSyncScreen(model,totalBottomPadding,onNotice)
            Route.Settings(SettingsSection.WifiSyncRemote) -> WifiSyncRemoteScreen(model,totalBottomPadding,provider,onNotice)
            Route.Settings(SettingsSection.Jellyfin) -> Edition.JellyfinPage(model,totalBottomPadding,onNotice)
            Route.Settings(SettingsSection.JellyfinManage) -> Edition.JellyfinManagePage(model,totalBottomPadding,onNotice)
            Route.Settings(SettingsSection.Appearance) -> Edition.AppearancePage(model,totalBottomPadding)
            Route.Settings(SettingsSection.EarlierData) -> EarlierDataScreen(model,totalBottomPadding,provider,playback,onNotice)
            Route.Settings(SettingsSection.Diagnostics) -> DiagnosticsScreen(model,totalBottomPadding,onNotice=onNotice)
            Route.Settings(SettingsSection.Equalizer) -> Edition.EqualizerPage(model,totalBottomPadding,playback)
            Route.Settings(SettingsSection.GlassGallery) -> GlassGalleryScreen(model,totalBottomPadding)
            Route.Settings(SettingsSection.PrivacyData) -> {
                val accessibility=LocalAccessibilitySettings.current
                PrivacyDataScreen(model,totalBottomPadding,provider,collections,playback,onNotice,onSettingsImported=accessibility::reload)
            }
            Route.ListeningHistory -> SongSelectionHost(screen.key,provider,playback,onNotice) {ListeningHistoryScreen(model,totalBottomPadding,provider,playback,onNotice,onCleared=collections::refresh)}
            else -> if (route == "collection") SongSelectionHost(screen.key,provider,playback,onNotice) {CatalogDetailScreen(model,totalBottomPadding,provider,playback,onNotice)}
            else if (screen.route is Route.ArtistShelf) ArtistShelfScreen(model,totalBottomPadding,screen.route,provider,playback,onNotice)
            else if (screen.route is Route.OwnServer) Edition.OwnServerPage(model,totalBottomPadding,screen.route,playback,onNotice)
            else if (screen.route is Route.EncoreDetail) EncoreDetailScreen(model,totalBottomPadding,screen.route,provider,playback,onNotice)
            else androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                when (tab) {
                    "Radio" -> RadioPage(model, totalBottomPadding, provider, playback, onNotice)
                    "Podcasts" -> PodcastPage(model, totalBottomPadding, provider, playback)
                    "Search" -> SongSelectionHost(screen.key,provider,playback,onNotice) {CatalogSearchScreen(model,totalBottomPadding,playback,provider,onNotice)}
                    "Library" -> SongSelectionHost(screen.key,provider,playback,onNotice) {AccountLibraryScreen(model,totalBottomPadding,collections,playback,provider,onNotice)}
                    else -> HomeFeedScreen(model, totalBottomPadding, playback, collections, provider, onNotice)
                }
                // W5: Home and Library are where an expired session shows first (empty Library, failing likes).
                androidx.compose.animation.AnimatedVisibility((tab == "Home" || tab == "Library") && provider.sessionState == SessionState.Expired && !expiredBannerDismissed,
                    enter = if (motion.reduced) EnterTransition.None else slideInVertically(GlassMotion.settle(motion)) { -it } + fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)),
                    exit = if (motion.reduced) ExitTransition.None else slideOutVertically(GlassMotion.exit(GlassMotion.selectionMs, motion)) { -it } + fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)))
                { SessionExpiredBanner(onSignIn = { model.push(Route.Account) }, onDismiss = { expiredBannerDismissed = true }) }
            }
        }
        }
        }
        }
        }
    }
}
