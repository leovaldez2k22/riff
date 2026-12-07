@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.musicglass.desktop

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.*
import androidx.compose.foundation.window.WindowDraggableArea
import java.awt.Dimension
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/**
 * The main window's workspace below the title bar: sidebar, stage and inspector over the dock, or the mini player.
 * PLAN.md Task 3.4 moved it out of `main()` unchanged, so [ShellRecompositionTest] can compose it offscreen. The
 * position is a [State] read only by the composables that show time (Task 3.2); [recompositionProbe] marks each
 * region for that test.
 */
@Composable
internal fun ColumnScope.DesktopWorkspace(host: DesktopHost, hostSnapshot: HostSnapshot, playbackPosition: State<Long>, constraints: WorkspaceConstraints, searchFocusRequester: FocusRequester, searchFocusGeneration: Int, loadedMs: State<Long?>? = null) {
    recompositionProbe("shell")
    val libraryPages=remember(host,hostSnapshot.initialized){host.libraryPages}
    val collectionPages=remember(host,hostSnapshot.initialized){host.collectionPages}
    val catalog=LocalDesktopCatalog.current
    var sidebarPreview by remember {mutableStateOf<androidx.compose.ui.unit.Dp?>(null)}
    var inspectorPreview by remember {mutableStateOf<androidx.compose.ui.unit.Dp?>(null)}
    val resizedConstraints=if(sidebarPreview!=null||inspectorPreview!=null)WorkspaceLayoutCalculator.calculate(
        constraints.windowWidth,constraints.windowHeight,hostSnapshot.inspectorTab,
        sidebarPreview?.let{WorkspaceLayoutCalculator.sidebarPreview(it,constraints.isCompactRail)}?:hostSnapshot.sidebarWidthDp.dp,
        inspectorPreview?:hostSnapshot.inspectorWidthDp.dp) else constraints
    val navigationStateHolder = rememberNavigationStateHolder(hostSnapshot.navigationKeys)
    // Recovery R4.6: the local playlists, then the account's Ready playlist page. No request is made here; the account
    // rows appear once the account library has loaded. Every playlist is listed (the list is lazy), with the two facts
    // the rows show: what it is and how many songs it holds, or the owner YouTube Music gives.
    // Owner, 22 November 2026: "my playlists aren't showing in the sidebar": the account library loaded only when the
    // Library page opened. A signed-in account now reads it (the saved copy first) once the window opens.
    val signedIn=hostSnapshot.accountState is AccountState.SignedIn
    LaunchedEffect(signedIn){if(signedIn)host.dispatch(DesktopCommand.LoadAccountLibrary)}
    val accountPlaylistPage=hostSnapshot.accountLibrary.pages[AccountLibraryKind.Playlists]
    val openPlaylistId=hostSnapshot.navigationEntry.args.playlistId
        .takeIf{hostSnapshot.currentRoute==WorkspaceRoute.PlaylistDetail}
    val sidebarPlaylists=remember(hostSnapshot.libraryPlaylists,accountPlaylistPage,hostSnapshot.queueSourcePlaylistId,
        openPlaylistId){
        fun songs(count:Long)=counted(count, "song")
        buildList {
            hostSnapshot.libraryPlaylists.forEach{p->
                add(SidebarPlaylist(p.id,p.name,p.scope!=com.musicglass.data.Scopes.LOCAL,
                    "Playlist \u00b7 ${songs(p.trackCount)}",p.dominantColor,
                    artwork=p.tracks.firstOrNull()?.let{t->t.artworkKey?:t.artworkUrl},
                    playing=p.id==hostSnapshot.queueSourcePlaylistId,open=p.id==openPlaylistId))
            }
            (accountPlaylistPage as? com.musicglass.data.PageState.Ready)?.items.orEmpty().forEach{card->
                card.browseId?.let{id->add(SidebarPlaylist(id,card.title,true,card.subtitle,RiffColors.raised,artwork=card.artworkUrl,
                    playing=id==hostSnapshot.queueSourcePlaylistId))}
            }
        }.distinctBy{it.id}
    }
    // R4.6 (M11): the width animates between the wide panel and the 72 dp rail, and the labels fade with it.
    val motionPolicy=LocalMotionPolicy.current
    val narrow=resizedConstraints.isCompactRail
    val wideSidebar=resizedConstraints.sidebarWidth
    // Audit S4: one animated fraction drives the width, the labels and the switch to the centred rail. The last wide
    // width is kept while collapsing, since the compact layout already reports the rail's width.
    val lastWide=remember{mutableStateOf(wideSidebar)}
    SideEffect{if(!narrow)lastWide.value=wideSidebar}
    val narrowProgress by androidx.compose.animation.core.animateFloatAsState(if(narrow)1f else 0f,
        GlassMotion.timed(GlassMotion.selectionMs,motionPolicy),label="sidebar collapse")
    val sidebarWidth=sidebarWidthAt(if(narrow)lastWide.value else wideSidebar,narrowProgress)
    // Main Workspace View vs Mini-Player Mode
    if (hostSnapshot.windowMode == WindowMode.Main) {
        // R4.7: the player bar floats over the page inside this box, clear of the sidebar.
        Box(Modifier.weight(1f).fillMaxWidth()) {
        // Workspace Middle Area (Sidebar + Divider + Stage + Divider + Inspector)
        // Owner, 20 November 2026 (concept B): the sidebar floats as a glass card over the stage, which now runs the full
        // width. Pages stay clear of the card; album and playlist covers run under it.
        val dockInset=RiffSidebar.dockInset
        val clearance=dockInset+sidebarWidth+dockInset
        Box(
            modifier = Modifier
                .fillMaxSize()
                // R4.5: everything starts below the title bar's buttons; the bar's gradient floats over the page. Owner,
                // 20 November 2026: album, playlist and artist pages start at the window's top edge instead, so their
                // colour and cover run under the arrows with no band; each child below keeps the bar's height itself.
        ) {
            // Center Main Stage
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // R4.3: the stage records itself for glass pop-ups (and the dock), only while one reads it.
                    val shellBackdrop=LocalRiffBackdrop.current
                    // The owner wants the page visible behind the player bar: it overlays the content instead of
                    // reserving a black strip above it.
                    Column(Modifier.fillMaxSize()
                        .then(if(shellBackdrop!=null)Modifier.kyantPageSource(shellBackdrop) else Modifier)) {
                    if(hostSnapshot.accountState is AccountState.Expired&&!hostSnapshot.sessionBannerDismissed&&hostSnapshot.currentRoute in setOf(WorkspaceRoute.Home,WorkspaceRoute.Library))
                        Box(Modifier.padding(start=clearance,top=RiffDesktop.titleBarHeight)){SessionExpiredBanner(hostSnapshot.accountState.reason,host::dispatch)}
                    // Task 13.13 (D36a): move focus to the page title only on a route change, never on start, refresh, or while typing in Search.
                    var lastFocusedRoute by remember { mutableStateOf(hostSnapshot.navigationEntry.route) }
                    var titleFocusGen by remember { mutableIntStateOf(0) }
                    val activeRoute = hostSnapshot.navigationEntry.route
                    if (activeRoute != lastFocusedRoute) {
                        lastFocusedRoute = activeRoute
                        if (!(activeRoute == WorkspaceRoute.Search && hostSnapshot.searchQuery.isNotBlank())) {
                            titleFocusGen++
                        }
                    }
                    val titleFocusClaim = remember(titleFocusGen) { PageTitleFocusClaim(titleFocusGen) }
                    CompositionLocalProvider(LocalPageTitleFocus provides titleFocusClaim) {
                    RouteHost(hostSnapshot.navigationEntry) {shownEntry->
                    navigationStateHolder.SaveableStateProvider(shownEntry.scrollKey) {
                    val bannerShown=hostSnapshot.accountState is AccountState.Expired&&!hostSnapshot.sessionBannerDismissed&&hostSnapshot.currentRoute in setOf(WorkspaceRoute.Home,WorkspaceRoute.Library)
                    // Owner, 21 November 2026 (Home markup, change 1): Home's shelves use the whole width instead of a
                    // centred 1280 dp column, so a 1920 px window shows seven tiles, not five and a half.
                    StagePageFrame(runsUnderDock(shownEntry.route,hostSnapshot.catalogRequest,hostSnapshot.catalogPage),clearance,
                        if(shownEntry.route in FULL_WIDTH_ROUTES)androidx.compose.ui.unit.Dp.Unspecified else resizedConstraints.mainContentMaxWidth,
                        top=if(bannerShown)RiffDesktop.zero else RiffDesktop.titleBarHeight) {
                        when (shownEntry.route) {
                            WorkspaceRoute.Home -> {
                                // Lag audit Fix 6 (27 November 2026): memoize not-interested filtering and HomeScreenState
                                // so unrelated snapshot updates let HomeStage skip cleanly.
                                val notInterestedKeys = remember(hostSnapshot.notInterestedEntries) {
                                    hostSnapshot.notInterestedEntries.mapTo(HashSet()) { it.key }
                                }
                                val filteredHomeFeed = remember(hostSnapshot.homeFeed, notInterestedKeys) {
                                    hostSnapshot.homeFeed.withoutNotInterested(notInterestedKeys)
                                }
                                val filteredSpeedPins = remember(hostSnapshot.speedDialPins, filteredHomeFeed, notInterestedKeys) {
                                    val feedArtByKey = (filteredHomeFeed as? com.musicglass.data.PageState.Ready)?.items.orEmpty()
                                        .flatMap { it.cards }
                                        .mapNotNull { card -> card.artworkUrl?.let { card.key() to it } }
                                        .toMap()
                                    hostSnapshot.speedDialPins.withoutNotInterested(notInterestedKeys).map { pin ->
                                        if (pin.artworkUrl != null) pin
                                        else pin.copy(artworkUrl = feedArtByKey[pin.key()] ?: pin.videoId?.let(::providerArtworkUrl))
                                    }
                                }
                                val homeAccountName = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.name
                                    ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.name
                                val homeAvatarKey = remember(hostSnapshot.accountState) {
                                    val url = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.avatarUrl
                                        ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.avatarUrl
                                    url?.let { host.artworkRepository?.cachedKeyForUrl(it) ?: it }
                                }
                                val homeMixOwner = hostSnapshot.accountToken?.scope ?: "guest"
                                val homeState = remember(
                                    filteredHomeFeed, hostSnapshot.homeMoods, hostSnapshot.homeMood,
                                    filteredSpeedPins, hostSnapshot.moodFiltersEnabled, hostSnapshot.libraryTracks,
                                    hostSnapshot.homeFeedScope, hostSnapshot.encoreMixes, homeMixOwner,
                                    hostSnapshot.initialized, hostSnapshot.homeOffline, homeAccountName,
                                    hostSnapshot.accountState, homeAvatarKey, hostSnapshot.homePicksRefill,
                                    hostSnapshot.homeMixesRefill,
                                ) {
                                    HomeScreenState(
                                        filteredHomeFeed, hostSnapshot.homeMoods, hostSnapshot.homeMood,
                                        filteredSpeedPins, hostSnapshot.moodFiltersEnabled, hostSnapshot.libraryTracks,
                                        hostSnapshot.homeFeedScope, hostSnapshot.encoreMixes, homeMixOwner,
                                        hostSnapshot.initialized, hostSnapshot.homeOffline,
                                        accountName = homeAccountName, account = hostSnapshot.accountState,
                                        avatarKey = homeAvatarKey, picksRefill = hostSnapshot.homePicksRefill,
                                        mixesRefill = hostSnapshot.homeMixesRefill,
                                    )
                                }
                                HomeStage(homeState, host::dispatch, host.moodPhotos)
                            }
                            WorkspaceRoute.Search -> SearchPage(searchScreenState(host,hostSnapshot,LocalDesktopCatalog.current),host::dispatch)
                            WorkspaceRoute.Discover -> CatalogBrowserStage()
                            WorkspaceRoute.Library -> LibraryStage(LibraryScreenState(LocalDesktopCatalog.current,hostSnapshot.downloads,hostSnapshot.pendingDownloadRemoval,libraryPages,collectionPages,hostSnapshot.accountLibrary,hostSnapshot.accountState is AccountState.SignedIn||hostSnapshot.accountState is AccountState.Expired),host::dispatch,onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) }, onOpenAlbum = { host.dispatch(DesktopCommand.OpenAlbumDetail(it)) }, onOpenArtist = { host.dispatch(DesktopCommand.OpenArtistDetail(it)) }, onOpenPlaylist = { host.dispatch(DesktopCommand.OpenPlaylistDetail(it)) })
                            WorkspaceRoute.Downloads -> DownloadsStage(hostSnapshot.downloads,hostSnapshot.pendingDownloadRemoval,hostSnapshot.downloadFolder,host::dispatch)
                            WorkspaceRoute.Diagnostics -> DiagnosticsStage(hostSnapshot.diagnostics,hostSnapshot.diagnosticsStatus,host::dispatch,wifiSync=hostSnapshot.wifiSync)
                            WorkspaceRoute.Podcasts -> PodcastsStage(hostSnapshot.podcastFeed,host::dispatch,genre=hostSnapshot.podcastGenre,personalized=hostSnapshot.podcastFeedScope!="guest",owner=hostSnapshot.podcastFeedScope)
                            WorkspaceRoute.Radio -> RadioStage(hostSnapshot.radioFeed,hostSnapshot.radioCategory,host::dispatch)
                            WorkspaceRoute.AlbumDetail -> { val album=collectionScreenState(hostSnapshot,catalog,"album",shownEntry.args.albumId.orEmpty())
                                AlbumDetailStage(album,host::dispatch,moreBy=remember(catalog,album.subtitle,album.id){moreByArtist(catalog,album.subtitle,album.id,album.title)}) }
                            WorkspaceRoute.ArtistDetail -> ArtistDetailStage(collectionScreenState(hostSnapshot,catalog,"artist",shownEntry.args.artistId.orEmpty()),catalog.albums.filter{it.id in catalog.artists.firstOrNull{artist->artist.id==shownEntry.args.artistId}?.albums.orEmpty()},collectionPages,host::dispatch)
                            WorkspaceRoute.PlaylistDetail -> PlaylistDetailStage(catalog.playlists.firstOrNull{it.id==shownEntry.args.playlistId},host::dispatch)
                            WorkspaceRoute.FocusedPlayer -> NowPlayingStage(nowPlayingState(hostSnapshot),playbackPosition,host::dispatch)
                            WorkspaceRoute.ImportPlaylist -> ImportStage(hostSnapshot.playlistImport,host::dispatch)
                            WorkspaceRoute.Account -> AccountStage(hostSnapshot.accountState,hostSnapshot.musicSignIn,hostSnapshot.accountToken?:host.accounts.token.value,host::dispatch,savedAccounts=hostSnapshot.savedAccounts)
                            WorkspaceRoute.SignIn -> SignInStage(hostSnapshot.musicSignIn,host::dispatch)
                            WorkspaceRoute.Settings -> SettingsPage(DesktopSettings.from(hostSnapshot),host::dispatch,
                                account=hostSnapshot.accountState,moods=hostSnapshot.homeMoods,mood=hostSnapshot.homeMood,
                                outputDevices=hostSnapshot.outputDevices,transfer=hostSnapshot.dataTransfer,
                                neverPlay=hostSnapshot.neverPlayEntries,scrobbling=hostSnapshot.scrobbling,
                                wifiSync=hostSnapshot.wifiSync, section=shownEntry.args.settingsSection)
                            WorkspaceRoute.Encore -> EncoreStage(EncoreScreenState(hostSnapshot.initialized,hostSnapshot.historyPrivacy,hostSnapshot.encoreSeen),host,host::dispatch)
                            WorkspaceRoute.Charts -> RedesignRoutePlaceholder(WorkspaceRoute.Charts.label) { host.dispatch(DesktopCommand.NavigateBack) }
                            WorkspaceRoute.ThisPc -> RedesignRoutePlaceholder(WorkspaceRoute.ThisPc.label) { host.dispatch(DesktopCommand.NavigateBack) }
                            WorkspaceRoute.History -> RedesignRoutePlaceholder(WorkspaceRoute.History.label) { host.dispatch(DesktopCommand.NavigateBack) }
                            WorkspaceRoute.Browse -> RedesignRoutePlaceholder(shownEntry.args.browseTitle?.takeIf { it.isNotBlank() } ?: WorkspaceRoute.Browse.label) { host.dispatch(DesktopCommand.NavigateBack) }
                            WorkspaceRoute.SeeAll -> RedesignRoutePlaceholder(shownEntry.args.shelfTitle?.takeIf { it.isNotBlank() } ?: WorkspaceRoute.SeeAll.label) { host.dispatch(DesktopCommand.NavigateBack) }
                            WorkspaceRoute.WifiSync -> RedesignRoutePlaceholder(WorkspaceRoute.WifiSync.label) { host.dispatch(DesktopCommand.NavigateBack) }
                            WorkspaceRoute.VideoPlayer -> RedesignRoutePlaceholder(WorkspaceRoute.VideoPlayer.label) { host.dispatch(DesktopCommand.NavigateBack) }
                        }
                    }
                    }
                    }
                    }
                    }
                }

                Box(Modifier.fillMaxSize().padding(start=clearance,top=RiffDesktop.titleBarHeight)) {
                    BlendStage(hostSnapshot.blend,host::dispatch)
                }
            }

            // The floating dock, over the stage.
            val windowNarrow=WorkspaceLayoutCalculator.narrowWindow(constraints.windowWidth)
            CompositionLocalProvider(LocalNavArgs provides hostSnapshot.navigationEntry.args) {
                NavigationSidebar(currentRoute = hostSnapshot.currentRoute, isCompactRail = narrow,
                    onNavigate = { route ->
                        if(hostSnapshot.blend.phase!=BlendPhase.Idle)host.dispatch(DesktopCommand.Blend(BlendAction.Close))
                        host.dispatch(DesktopCommand.SetRoute(route))
                    },
                    modifier = Modifier.padding(start = dockInset, top = RiffDesktop.titleBarHeight + dockInset, bottom = RiffPlayerBar.footprint + dockInset)
                        .width(sidebarWidth), account = hostSnapshot.accountState,
                    accountName = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.name
                        ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.name,
                    avatarKey = remember(hostSnapshot.accountState) {
                        val url = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.avatarUrl
                            ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.avatarUrl
                        url?.let { host.artworkRepository?.cachedKeyForUrl(it) ?: it }
                    },
                    accountColor = LocalAccent.current, playlists = sidebarPlaylists,
                    onAccount = { host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
                    onOpenPlaylist = { id ->
                        val playlist = sidebarPlaylists.firstOrNull { it.id == id }
                        if (playlist?.account == true) host.dispatch(DesktopCommand.BrowseProvider(id,
                            accountScope = hostSnapshot.accountToken?.scope ?: "guest"))
                        else host.dispatch(DesktopCommand.OpenPlaylistDetail(id))
                    },
                    onPlayPlaylist = { host.dispatch(DesktopCommand.PlayPlaylist(it)) },
                    narrowProgress = narrowProgress, sort = SidebarSort.of(hostSnapshot.sidebarPlaylistSort),
                    onSort = { host.dispatch(DesktopCommand.SetSidebarPlaylistSort(it.key)) },
                    onCreatePlaylist = { host.dispatch(DesktopCommand.CreatePlaylist(it)) },
                    onToggleCollapse = if (windowNarrow) null else ({
                        host.dispatch(DesktopCommand.SetSidebarWidth(dockToggleWidth(narrow, lastWide.value).value))
                    }),
                    readsPage = true)

            }

            // Audit F5: the divider stays whenever the window is wide enough, so a rail collapsed by hand can be reopened.
            // It sits on the dock's right edge, the full height of the card.
            if (!windowNarrow) {
                val collapsed = constraints.isCompactRail
                WorkspaceDivider(
                    label = "Sidebar",
                    currentWidth = resizedConstraints.sidebarWidth,
                    minWidth = WorkspaceLayoutCalculator.RAIL_WIDTH.dp,
                    maxWidth = WorkspaceLayoutCalculator.SIDEBAR_MAX_WIDTH.dp,
                    defaultWidth = WorkspaceLayoutCalculator.SIDEBAR_DEFAULT_WIDTH.dp,
                    isLeftAnchor = true,
                    onWidthChange = { host.dispatch(DesktopCommand.SetSidebarWidth(
                        WorkspaceLayoutCalculator.sidebarCommit(it, collapsed).value)) },onPreviewWidthChange={sidebarPreview=it},
                    modifier = Modifier.offset(x = dockInset + sidebarWidth - RiffDesktop.smallRadius / 2)
                        .padding(top = RiffDesktop.titleBarHeight + dockInset + RiffSidebar.dockCorner, bottom = RiffPlayerBar.footprint + dockInset + RiffSidebar.dockCorner)
                )
            }

            // R4.9: no inspector column; the queue and the lyrics live in the full player.
            }

        val remoteOutput = hostSnapshot.remotePhoneOutput()
        val output = fullPlayerState(hostSnapshot, null)
        val outputPosition = rememberRemotePhonePosition(remoteOutput, hostSnapshot.remoteSeek, playbackPosition)
        val replay = output.replay
        val connected = hostSnapshot.wifiSync.connectedPhoneIds
        val linkedPlayback = remoteOutput != null || connected.any { hostSnapshot.wifiSync.nowPlayingFor(it)?.playing == true }
        RemotePhoneBanner(hostSnapshot, host::dispatch,
            Modifier.align(Alignment.BottomEnd).padding(end = dockInset, bottom = RiffPlayerBar.float + RiffPlayerBar.height + RiffSpace.tight))
        // Owner, 19 November 2026 (Home picture): the bar runs the full width of the window, sidebar included; since
        // 20 November it floats as a liquid-glass card, the sidebar card's gap from the window's edges.
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .padding(start = dockInset, end = dockInset, bottom = RiffPlayerBar.float),
            verticalAlignment = Alignment.Bottom) {
            PlayerBar(
                currentTrack = output.track, isPlaying = output.playing,
                isBuffering = output.buffering, position = outputPosition, volume = output.volume,
                isShuffle = output.shuffle, repeatMode = output.repeatMode, isSing = output.sing,
                remoteName = output.remoteName, linkedPlayback = linkedPlayback, deviceDispatch = host::dispatch,
                onTogglePlay = { host.dispatch(DesktopCommand.TogglePlayPause) },
                onNext = { host.dispatch(DesktopCommand.NextTrack) },
                onPrevious = { host.dispatch(DesktopCommand.PreviousTrack) },
                onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) },
                onVolumeChange = { host.dispatch(DesktopCommand.SetVolume(it)) },
                onToggleShuffle = { host.dispatch(DesktopCommand.ToggleShuffle) },
                onToggleRepeat = { host.dispatch(DesktopCommand.ToggleRepeat) },
                onOpenFocusedPlayer = { host.dispatch(DesktopCommand.OpenFocusedPlayer) },
                onLyrics = { host.dispatch(DesktopCommand.OpenPlayerPanel(PlayerPanel.Lyrics)) },
                onSing = { host.dispatch(DesktopCommand.OpenSing) },
                modifier = Modifier.weight(1f),
                replay = replay, onReplayJump = { replay?.let { host.dispatch(DesktopCommand.JumpToReplayPeak(it)) } },
                seekLyric = { ms -> val s = host.state.value; seekLyricLine((s.lyricsState as? LyricsLoadState.Loaded)?.takeIf { s.lyricsTrackId == s.currentTrack.id }, ms) },
                loadedMs = if (remoteOutput == null) loadedMs else remember { mutableStateOf<Long?>(null) },
                playbackFailure = hostSnapshot.playbackFailure.takeIf { remoteOutput == null })
        }
        }
    } else {
        // Mini-Player Mode
        MiniPlayerContent(currentTrack = hostSnapshot.currentTrack, isPlaying = hostSnapshot.playWhenReady, isBuffering = hostSnapshot.isBuffering, position = playbackPosition, volume = hostSnapshot.volume, isExpanded = hostSnapshot.windowMode == WindowMode.MiniExpanded, isAlwaysOnTop = hostSnapshot.isAlwaysOnTop,
            isSaved = hostSnapshot.isCurrentTrackSaved, onTogglePlay = { host.dispatch(DesktopCommand.TogglePlayPause) }, onNext = { host.dispatch(DesktopCommand.NextTrack) }, onPrevious = { host.dispatch(DesktopCommand.PreviousTrack) }, onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) }, onVolumeChange = { host.dispatch(DesktopCommand.SetVolume(it)) }, onToggleAlwaysOnTop = { host.dispatch(DesktopCommand.SetAlwaysOnTop(!hostSnapshot.isAlwaysOnTop)) }, onToggleExpand = {
                val nextMode = if (hostSnapshot.windowMode == WindowMode.MiniExpanded) {
                    WindowMode.MiniCompact
                } else {
                    WindowMode.MiniExpanded
                }
                host.dispatch(DesktopCommand.SetWindowMode(nextMode))
            }, onRestoreMain = {
                // The vision: back to full returns with the full player open.
                host.dispatch(DesktopCommand.SetWindowMode(WindowMode.Main))
                host.dispatch(DesktopCommand.OpenFocusedPlayer)
            }, onToggleLike = {
                val track = hostSnapshot.currentTrack
                val token = hostSnapshot.accountToken
                if (track.id.isNotBlank()) host.dispatch(
                    if (canLikeOnAccount(track, hostSnapshot) && token != null)
                        DesktopCommand.AccountWrite(AccountWriteAction.Like(track, !hostSnapshot.isCurrentTrackSaved, token))
                    else DesktopCommand.ToggleSavedTrack(track))
            })
    }
}
/** What the Search page and the top bar's field read. */
internal fun searchScreenState(host:DesktopHost,s:HostSnapshot,catalog:DesktopCatalog)=SearchScreenState(s.searchQuery,catalog,
    s.suggestions,s.recentSearches[host.accounts.token.value.scope].orEmpty(),s.searchStatus,s.searchTopResult,s.searchCards,
    s.searchMode,s.lyricsSearchHits,s.searchUpdating,s.searchResults,
    s.homeMoods.filterNot{it.title=="All"||it.title=="Speed dial"})

/** Owner, 21 November 2026 (markups): pages that use the window's full width instead of the 1280 dp column. */
internal val FULL_WIDTH_ROUTES = setOf(WorkspaceRoute.Home, WorkspaceRoute.Search, WorkspaceRoute.Podcasts, WorkspaceRoute.Radio,
    WorkspaceRoute.Library, WorkspaceRoute.Downloads, WorkspaceRoute.Encore, WorkspaceRoute.Settings,
    WorkspaceRoute.Charts, WorkspaceRoute.ThisPc, WorkspaceRoute.History, WorkspaceRoute.Browse,
    WorkspaceRoute.SeeAll, WorkspaceRoute.WifiSync, WorkspaceRoute.VideoPlayer)

@Composable
private fun RedesignRoutePlaceholder(title: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(start = RiffRedesignShell.edge, end = RiffRedesignShell.edge, top = RiffRedesignShell.topRowMarginTop)) {
        RiffText(title, style = RiffRedesignShell.pageTitleStyle, tracked = false, isPageTitle = true)
    }
}

/** Pages whose artwork runs under the floating dock; they keep their words clear of it with [LocalSidebarClearance]. */
internal val FULL_BLEED_ROUTES = setOf(WorkspaceRoute.AlbumDetail, WorkspaceRoute.PlaylistDetail, WorkspaceRoute.ArtistDetail)

/**
 * Owner, 20 November 2026: the sidebar lies over album, playlist and artist pages instead of pushing them aside, the
 * YouTube Music ones (shown through Discover) as much as the library ones.
 */
internal fun runsUnderDock(route: WorkspaceRoute, request: DesktopCommand.BrowseProvider,
    page: com.musicglass.data.PageState<ProviderHomeCard>): Boolean =
    route in FULL_BLEED_ROUTES || (route == WorkspaceRoute.Discover && page is com.musicglass.data.PageState.Ready &&
        providerDetailKind(request) in setOf("album", "playlist", "artist"))

/**
 * One page in the stage. A full-bleed page gets the whole width and the dock's clearance to keep its words clear; every
 * other page starts past the dock, centred within the content's maximum width as before.
 */
@Composable
internal fun StagePageFrame(fullBleed:Boolean,clearance:androidx.compose.ui.unit.Dp,maxWidth:androidx.compose.ui.unit.Dp,
    top:androidx.compose.ui.unit.Dp=RiffDesktop.titleBarHeight,content:@Composable ()->Unit) {
    // A full-bleed page starts at the window's top edge (owner, 20 November 2026: no band over album, playlist and artist
    // pages); its words and lists keep the bar's height through [LocalPageTopInset].
    CompositionLocalProvider(LocalPageBottomClearance provides RiffPlayerBar.clearance) {
    if(fullBleed) CompositionLocalProvider(LocalSidebarClearance provides clearance,LocalPageTopInset provides RiffDesktop.titleBarHeight) {
        Box(Modifier.fillMaxSize()) { content() }
    } else Box(Modifier.fillMaxSize().padding(start=clearance,top=top),contentAlignment=Alignment.TopCenter) {
        Box((if(maxWidth!=androidx.compose.ui.unit.Dp.Unspecified)Modifier.widthIn(max=maxWidth) else Modifier.fillMaxWidth())
            .fillMaxHeight()) { content() }
    }
    }
}

/** The width the dock's button asks for: the rail, or back to the last wide width (the default if there was none). */
internal fun dockToggleWidth(collapsed:Boolean,lastWide:androidx.compose.ui.unit.Dp):androidx.compose.ui.unit.Dp=when {
    !collapsed -> WorkspaceLayoutCalculator.RAIL_WIDTH.dp
    lastWide.value > WorkspaceLayoutCalculator.SIDEBAR_MIN_WIDTH -> lastWide
    else -> WorkspaceLayoutCalculator.SIDEBAR_DEFAULT_WIDTH.dp
}

/** Audit S4: the sidebar's width [progress] of the way from [wide] to the 72 dp rail. */
internal fun sidebarWidthAt(wide:androidx.compose.ui.unit.Dp,progress:Float):androidx.compose.ui.unit.Dp=
    androidx.compose.ui.unit.lerp(maxOf(wide,RiffSidebar.narrowWidth),RiffSidebar.narrowWidth,progress.coerceIn(0f,1f))
