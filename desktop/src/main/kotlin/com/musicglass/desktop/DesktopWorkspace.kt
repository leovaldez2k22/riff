@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.*

/**
 * The main window's workspace below the title bar: sidebar, stage and inspector over the dock, or the mini player.
 * PLAN.md Task 3.4 moved it out of `main()` unchanged, so [ShellRecompositionTest] can compose it offscreen. The
 * position is a [State] read only by the composables that show time (Task 3.2); [recompositionProbe] marks each
 * region for that test.
 */
@Composable
internal fun ColumnScope.DesktopWorkspace(host: DesktopHost, hostSnapshot: HostSnapshot, playbackPosition: State<Long>, constraints: WorkspaceConstraints, searchFocusRequester: FocusRequester, searchFocusGeneration: Int, loadedMs: State<Long?>? = null) =
    DesktopWorkspace(host, rememberUpdatedState(hostSnapshot), playbackPosition, constraints, searchFocusRequester, searchFocusGeneration, loadedMs)

/**
 * State split step 1 (11 December 2026): the window passes the host state as a [State], and each part of the frame reads
 * only its own slice of it ([rememberSlice]), so a change to a field the frame does not show no longer reruns it.
 */
@Composable
internal fun ColumnScope.DesktopWorkspace(host: DesktopHost, hostState: State<HostSnapshot>, playbackPosition: State<Long>, constraints: WorkspaceConstraints, searchFocusRequester: FocusRequester, searchFocusGeneration: Int, loadedMs: State<Long?>? = null) {
    recompositionProbe("shell")
    val frame by rememberSlice(hostState, select = ::workspaceFrame)
    val libraryPages=remember(host,frame.initialized){host.libraryPages}
    val collectionPages=remember(host,frame.initialized){host.collectionPages}
    // State split (11 December 2026): the catalog is read only by the pages that show it. Read here, each of its updates
    // (many a second while the library syncs) reran the frame of every kept page.
    val navigationStateHolder = rememberNavigationStateHolder(frame.navigationKeys)
    val signedIn=frame.signedIn
    LaunchedEffect(signedIn){if(signedIn)host.dispatch(DesktopCommand.LoadAccountLibrary)}
    val windowNarrow=WorkspaceLayoutCalculator.narrowWindow(constraints.windowWidth)
    // Main Workspace View vs Mini-Player Mode
    if (frame.windowMode == WindowMode.Main) {
        val dockInset=RiffSidebar.dockInset
        val clearance=if(windowNarrow)RiffRedesignShell.narrowContentLeft else RiffRedesignShell.contentLeft
        val activeRailSection=railSectionFor(frame.navigationEntry)
        val showChrome=frame.currentRoute!=WorkspaceRoute.VideoPlayer
        var radioRoomOpen by remember { mutableStateOf(false) }
        val stationOpen = LocalStationOpen.current
        LaunchedEffect(radioRoomOpen, stationOpen) { stationOpen?.value = radioRoomOpen }
        val encoreCloseupState = remember { mutableStateOf<EncoreCloseupRequest?>(null) }
        var encoreCloseup by encoreCloseupState
        if (frame.currentRoute != WorkspaceRoute.Radio && radioRoomOpen) {
            radioRoomOpen = false
        }
        if (frame.currentRoute != WorkspaceRoute.Encore && encoreCloseup != null) {
            encoreCloseup = null
        }
        val showPlayerBar = showChrome && !radioRoomOpen
        Box(Modifier.weight(1f).fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxSize().notesInput(LocalPageWarmUp.current)) {
            // T1.4: The floating glass rail and Search button sit first in focus order (Tab starts at Home)
            // and paint above the scrolling stage via zIndex so Kyant glass bends the live page behind them.
            // Track 13: hide the rail on Radio Room; Full Player overlays the workspace with its own opaque surface.
            // A8 (23 December 2026): the rail, the Back button and the bar slide and fade instead of blinking in and out.
            val chromeMotion = LocalMotionPolicy.current
            ShellPart(showChrome && !radioRoomOpen, Modifier.zIndex(RiffRedesignShell.railZIndex), chromeMotion, fromX = -1) {
                RiffRailAndSearch(
                    activeSection = LocalPageWarmUp.current?.rehearsedSection ?: activeRailSection,
                    onNavigate = { route ->
                        val live = hostState.value
                        if (live.blend.phase != BlendPhase.Idle) host.dispatch(DesktopCommand.Blend(BlendAction.Close))
                        if (live.playerOpen) host.dispatch(DesktopCommand.CloseFocusedPlayer)
                        host.dispatch(DesktopCommand.SetRoute(route))
                    },
                    modifier = Modifier.zIndex(RiffRedesignShell.railZIndex),
                )
            }
            ShellPart(showChrome && frame.currentRoute in BACK_BUTTON_ROUTES && !frame.playerOpen && !radioRoomOpen,
                Modifier.zIndex(RiffRedesignShell.playerBarZIndex), chromeMotion, fromX = -1) {
                BackButton(
                    onClick = { host.dispatch(DesktopCommand.NavigateBack) },
                    icon = RiffIcons.Back,
                    modifier = Modifier.zIndex(RiffRedesignShell.playerBarZIndex),
                )
            }
            // Center Main Stage
            val pageGroundHost = remember { ShellPageGroundHost() }
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                CompositionLocalProvider(
                    LocalShellPageGround provides pageGroundHost,
                ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // R4.3: the stage records itself for glass pop-ups (and the dock), only while one reads it.
                    val shellBackdrop=LocalRiffBackdrop.current
                    // The owner wants the page visible behind the player bar: it overlays the content instead of
                    // reserving a black strip above it.
                    Box(Modifier.fillMaxSize()
                        .then(if(shellBackdrop!=null)Modifier.kyantPageSource(shellBackdrop) else Modifier)) {
                    PageGround(pageGroundHost.spec, Modifier.fillMaxSize(), coversShell = true)
                    Column(Modifier.fillMaxSize()) {
                    SessionBannerSlot(host, hostState, clearance)
                    // Task 13.13 (D36a): move focus to the page title only on a route change, never on start, refresh, or while typing in Search.
                    var lastFocusedRoute by remember { mutableStateOf(frame.navigationEntry.route) }
                    var titleFocusGen by remember { mutableIntStateOf(0) }
                    val activeRoute = frame.navigationEntry.route
                    if (activeRoute != lastFocusedRoute) {
                        lastFocusedRoute = activeRoute
                        // Search gives its focus to the field: the title took it a moment later, and typing went nowhere.
                        if (activeRoute != WorkspaceRoute.Search) {
                            titleFocusGen++
                        }
                    }
                    val titleFocusClaim = remember(titleFocusGen) { PageTitleFocusClaim(titleFocusGen) }
                    CompositionLocalProvider(LocalPageTitleFocus provides titleFocusClaim) {
                    // Lag audit (11 December 2026): each page reads the state RouteHost gives it (held while a kept page
                    // is hidden), which shadows the workspace's own.
                    RouteHost(frame.navigationEntry,hostState) {shownEntry,pageState->
                    navigationStateHolder.SaveableStateProvider(shownEntry.scrollKey) {
                    // State split step 2: the frame around a page reads only what places it; each branch below reads its own fields.
                    val underDock by rememberSlice(pageState, shownEntry.route) { runsUnderDock(shownEntry.route, it.catalogRequest, it.catalogPage) }
                    // Redesign v2 (G2, §6): pages start at y = 0 under the transparent 32 dp strip, content from 140 (124 narrow) to edge 40.
                    StagePageFrame(underDock,clearance,
                        if(shownEntry.route in FULL_WIDTH_ROUTES)androidx.compose.ui.unit.Dp.Unspecified else constraints.mainContentMaxWidth,
                        top=RiffDesktop.zero) {
                        // Feature 34: songs are picked, dragged and right-clicked the same way on every page.
                        RiffShelfPicking(shownEntry.scrollKey, host::dispatch) {
                        when (shownEntry.route) {
                            WorkspaceRoute.Home -> HostSlice(pageState, {s->listOf(s.accountState,s.accountToken,s.currentTrack.id,s.encoreMixes,s.homeRecent,s.exploreNewReleases,s.chartsData.trending,s.songVersions,s.knownSongs,s.homeChart,if(s.homeOffline)s.downloads else null,s.homeFeed,s.homeFeedScope,s.homeMixesRefill,s.homeMood,s.homeMoods,s.homeOffline,s.homePicksRefill,s.initialized,s.libraryTracks,s.moodFiltersEnabled,s.notInterestedEntries,s.speedDialPins)}) { hostSnapshot ->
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
                                    url?.let { host.artworkRepository?.cachedKeyInMemory(it) ?: it }
                                }
                                val homeMixOwner = hostSnapshot.accountToken?.scope ?: "guest"
                                val homeStarters = remember(
                                    hostSnapshot.homeRecent, hostSnapshot.exploreNewReleases, hostSnapshot.homeChart, hostSnapshot.songVersions,
                                    hostSnapshot.chartsData.trending,
                                    hostSnapshot.homeMoods, hostSnapshot.homeOffline, hostSnapshot.downloads.takeIf { hostSnapshot.homeOffline }, notInterestedKeys,
                                ) {
                                    val playedSongs = hostSnapshot.homeRecent?.map { it.asSong(hostSnapshot.songVersions) }?.distinctBy { it.id }
                                    HomeStarters(
                                        recent = playedSongs,
                                        releases = hostSnapshot.exploreNewReleases.withoutNotInterested(notInterestedKeys),
                                        charts = hostSnapshot.homeChart.withoutNotInterested(notInterestedKeys),
                                        trending = hostSnapshot.chartsData.withSongs(hostSnapshot.songVersions).trending.map { it.card }.withoutNotInterested(notInterestedKeys),
                                        moods = hostSnapshot.homeMoods,
                                        recentCards = hostSnapshot.homeRecent.orEmpty().mapNotNull { it.dialCard()?.asSong(hostSnapshot.songVersions) }.withoutNotInterested(notInterestedKeys),
                                        downloaded = if (!hostSnapshot.homeOffline) emptySet() else hostSnapshot.downloads
                                            .filter { it.job.state == com.musicglass.data.DownloadState.Complete }.mapTo(HashSet()) { it.song.id },
                                    )
                                }
                                val homeState = remember(
                                    filteredHomeFeed, hostSnapshot.homeMoods, hostSnapshot.homeMood,
                                    filteredSpeedPins, hostSnapshot.moodFiltersEnabled, hostSnapshot.libraryTracks,
                                    hostSnapshot.homeFeedScope, hostSnapshot.encoreMixes, homeMixOwner,
                                    hostSnapshot.initialized, hostSnapshot.homeOffline, homeAccountName,
                                    hostSnapshot.accountState, homeAvatarKey, hostSnapshot.homePicksRefill,
                                    hostSnapshot.homeMixesRefill, hostSnapshot.currentTrack.id, homeStarters, hostSnapshot.songVersions, hostSnapshot.knownSongs,
                                ) {
                                    HomeScreenState(
                                        filteredHomeFeed, hostSnapshot.homeMoods, hostSnapshot.homeMood,
                                        filteredSpeedPins, hostSnapshot.moodFiltersEnabled, hostSnapshot.libraryTracks,
                                        hostSnapshot.homeFeedScope, hostSnapshot.encoreMixes.withSongs(hostSnapshot.songVersions), homeMixOwner,
                                        hostSnapshot.initialized, hostSnapshot.homeOffline,
                                        accountName = homeAccountName, account = hostSnapshot.accountState,
                                        avatarKey = homeAvatarKey, picksRefill = hostSnapshot.homePicksRefill,
                                        mixesRefill = hostSnapshot.homeMixesRefill,
                                        playingTrackId = hostSnapshot.currentTrack.id,
                                        starters = homeStarters, songs = hostSnapshot.songVersions, knownSongs = hostSnapshot.knownSongs,
                                    )
                                }
                                HomeStage(homeState, host::dispatch, host.moodPhotos)
                            }
                            WorkspaceRoute.Search -> HostSlice(pageState, {s->listOf(s.searchQuery,s.suggestions,s.recentSearches,s.searchStatus,s.searchTopResult,s.searchCards,s.searchKind,s.searchCorrection,s.exploreFailed,s.searchMode,s.lyricsSearchHits,s.searchUpdating,s.searchResults,s.homeMoods,s.accountState,s.exploreMoods,s.exploreNewReleases,s.chartsData,s.songVersions,s.chartsCountry,s.currentTrack.id)}) { hostSnapshot ->
                                val searchCatalog = LocalDesktopCatalog.current
                                val searchState = remember(
                                    hostSnapshot.searchQuery, hostSnapshot.suggestions, hostSnapshot.recentSearches,
                                    hostSnapshot.searchStatus, hostSnapshot.searchTopResult, hostSnapshot.searchCards, hostSnapshot.searchKind, hostSnapshot.searchCorrection, hostSnapshot.exploreFailed,
                                    hostSnapshot.searchMode, hostSnapshot.lyricsSearchHits, hostSnapshot.searchUpdating,
                                    hostSnapshot.searchResults, hostSnapshot.homeMoods, hostSnapshot.accountState,
                                    hostSnapshot.exploreMoods, hostSnapshot.exploreNewReleases, hostSnapshot.chartsData, hostSnapshot.songVersions,
                                    hostSnapshot.chartsCountry, hostSnapshot.currentTrack.id, searchCatalog,
                                ) { searchScreenState(host, hostSnapshot, searchCatalog) }
                                SearchPage(
                                    searchState,
                                    host::dispatch,
                                    searchFocus = searchFocusRequester,
                                    focusGeneration = searchFocusGeneration,
                                )
                            }
                            WorkspaceRoute.Discover -> CatalogBrowserStage()
                            WorkspaceRoute.Library -> HostSlice(pageState, {s->listOf(s.accountLibrary,s.accountState,s.currentTrack.id,s.currentTrack.album,s.downloads,s.encore?.weekMs,s.pendingDownloadRemoval,s.primaryLibraryFolderName,s.queueSourcePlaylistId,s.savedPodcasts,s.speedDialPins,s.smartPlaylists,s.smartRules)}) { hostSnapshot ->
                                val libAccountName = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.name
                                    ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.name
                                val libAvatarKey = remember(hostSnapshot.accountState) {
                                    val url = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.avatarUrl
                                        ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.avatarUrl
                                    url?.let { host.artworkRepository?.cachedKeyInMemory(it) ?: it }
                                }
                                val libCatalog = LocalDesktopCatalog.current
                                val libPlayingFrom = remember(hostSnapshot.queueSourcePlaylistId, hostSnapshot.currentTrack.album, libCatalog.playlists, hostSnapshot.accountLibrary) {
                                    val plId = hostSnapshot.queueSourcePlaylistId
                                    if (plId != null) {
                                        libCatalog.playlists.firstOrNull { it.id == plId }?.name
                                            ?: (hostSnapshot.accountLibrary.pages[AccountLibraryKind.Playlists] as? com.musicglass.data.PageState.Ready)?.items
                                                ?.firstOrNull { it.browseId == plId }?.title
                                            ?: plId
                                    } else {
                                        hostSnapshot.currentTrack.album
                                    }
                                }
                                val libPinnedKeys = remember(hostSnapshot.speedDialPins) {
                                    hostSnapshot.speedDialPins.flatMap { listOfNotNull(it.browseId, it.title) }.toSet()
                                }
                                val libState = remember(
                                    libCatalog, hostSnapshot.downloads, hostSnapshot.pendingDownloadRemoval,
                                    libraryPages, collectionPages, hostSnapshot.accountLibrary, hostSnapshot.accountState,
                                    libAccountName, libAvatarKey, hostSnapshot.currentTrack.id, libPlayingFrom,
                                    hostSnapshot.primaryLibraryFolderName, hostSnapshot.encore?.weekMs,
                                    libPinnedKeys, hostSnapshot.savedPodcasts,
                                ) {
                                    LibraryScreenState(smart=smartShown(hostSnapshot.smartRules,hostSnapshot.smartPlaylists),
                                        catalog = libCatalog,
                                        downloads = hostSnapshot.downloads,
                                        pendingRemoval = hostSnapshot.pendingDownloadRemoval,
                                        pages = libraryPages,
                                        collections = collectionPages,
                                        account = hostSnapshot.accountLibrary,
                                        accountAvailable = hostSnapshot.accountState is AccountState.SignedIn || hostSnapshot.accountState is AccountState.Expired,
                                        accountState = hostSnapshot.accountState,
                                        accountName = libAccountName,
                                        avatarKey = libAvatarKey,
                                        playingTrackId = hostSnapshot.currentTrack.id,
                                        playingFromTitle = libPlayingFrom,
                                        primaryFolderName = hostSnapshot.primaryLibraryFolderName,
                                        encoreWeekMs = hostSnapshot.encore?.weekMs ?: 0L,
                                        pinnedKeys = libPinnedKeys,
                                        podcasts = hostSnapshot.savedPodcasts,
                                    )
                                }
                                val onLibPlayTrack: (SongItem) -> Unit = remember(host) { { track -> host.dispatch(DesktopCommand.PlayTrack(track)) } }
                                val onLibOpenAlbum: (String) -> Unit = remember(host) { { id -> host.dispatch(DesktopCommand.OpenAlbumDetail(id)) } }
                                val onLibOpenArtist: (String) -> Unit = remember(host) { { id -> host.dispatch(DesktopCommand.OpenArtistDetail(id)) } }
                                val onLibOpenPlaylist: (String) -> Unit = remember(host) { { id -> host.dispatch(DesktopCommand.OpenPlaylistDetail(id)) } }
                                LibraryStage(
                                    libState,
                                    host::dispatch,
                                    onPlayTrack = onLibPlayTrack,
                                    onOpenAlbum = onLibOpenAlbum,
                                    onOpenArtist = onLibOpenArtist,
                                    onOpenPlaylist = onLibOpenPlaylist,
                                )
                            }
                            WorkspaceRoute.Downloads -> HostSlice(pageState, {s->listOf(s.currentTrack.id,s.downloadFolder,s.downloads,s.pendingDownloadRemoval,s.pendingDownloadRemovals)}) { hostSnapshot -> DownloadsStage(
                                rows = hostSnapshot.downloads,
                                pending = hostSnapshot.pendingDownloadRemoval,
                                pendingMany = hostSnapshot.pendingDownloadRemovals,
                                folder = hostSnapshot.downloadFolder,
                                dispatch = host::dispatch,
                                extra = DownloadsExtraState(playingTrackId = hostSnapshot.currentTrack.id),
                            ) }
                            WorkspaceRoute.Diagnostics -> HostSlice(pageState, {s->listOf(s.diagnostics,s.diagnosticsStatus,s.wifiSync,s.lastPlayTold)}) { hostSnapshot -> DiagnosticsStage(hostSnapshot.diagnostics,hostSnapshot.diagnosticsStatus,host::dispatch,wifiSync=hostSnapshot.wifiSync,playTold=hostSnapshot.lastPlayTold) }
                            WorkspaceRoute.Podcasts -> HostSlice(pageState, {s->listOf(s.accountState,s.podcastFeed,s.podcastFeedScope,s.podcastGenre)}) { hostSnapshot ->
                                val podAccountName = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.name
                                    ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.name
                                val podAvatarKey = remember(hostSnapshot.accountState) {
                                    val url = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.avatarUrl
                                        ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.avatarUrl
                                    url?.let { host.artworkRepository?.cachedKeyInMemory(it) ?: it }
                                }
                                PodcastsStage(
                                    feed = hostSnapshot.podcastFeed,
                                    dispatch = host::dispatch,
                                    genre = hostSnapshot.podcastGenre,
                                    personalized = hostSnapshot.podcastFeedScope != "guest",
                                    owner = hostSnapshot.podcastFeedScope,
                                    account = hostSnapshot.accountState,
                                    accountName = podAccountName,
                                    avatarKey = podAvatarKey,
                                )
                            }
                            WorkspaceRoute.Radio -> HostSlice(pageState, {s->listOf(s.accountState,s.radioCategory,s.radioFeed)}) { hostSnapshot ->
                                val radioAccountName = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.name
                                    ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.name
                                val radioAvatarKey = remember(hostSnapshot.accountState) {
                                    val url = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.avatarUrl
                                        ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.avatarUrl
                                    url?.let { host.artworkRepository?.cachedKeyInMemory(it) ?: it }
                                }
                                RadioStage(
                                    feed = hostSnapshot.radioFeed,
                                    category = hostSnapshot.radioCategory,
                                    dispatch = host::dispatch,
                                    account = hostSnapshot.accountState,
                                    accountName = radioAccountName,
                                    avatarKey = radioAvatarKey,
                                    onRoomOpenChanged = { radioRoomOpen = it },
                                )
                            }
                            WorkspaceRoute.AlbumDetail -> HostSlice(pageState, ::collectionFields) { hostSnapshot -> val catalog=LocalDesktopCatalog.current; val album=collectionScreenState(hostSnapshot,catalog,"album",shownEntry.args.albumId.orEmpty())
                                AlbumDetailStage(album,host::dispatch,moreBy=remember(catalog,album.subtitle,album.id){moreByArtist(catalog,album.subtitle,album.id,album.title)}) }
                            WorkspaceRoute.ArtistDetail -> HostSlice(pageState, ::collectionFields) { hostSnapshot -> val catalog=LocalDesktopCatalog.current; ArtistDetailStage(collectionScreenState(hostSnapshot,catalog,"artist",shownEntry.args.artistId.orEmpty()),catalog.albums.filter{it.id in catalog.artists.firstOrNull{artist->artist.id==shownEntry.args.artistId}?.albums.orEmpty()},collectionPages,host::dispatch) }
                            WorkspaceRoute.PlaylistDetail -> if (isSmartPlaylist(shownEntry.args.playlistId.orEmpty())) HostSlice(pageState, {s->listOf(s.smartPlaylists,s.smartRules)}) { smart ->
                                SmartPlaylistStage(smart.smartPlaylists.firstOrNull{it.rule.id==shownEntry.args.playlistId},smart.smartRules.firstOrNull{it.id==shownEntry.args.playlistId},host::dispatch) } else PlaylistDetailStage(LocalDesktopCatalog.current.playlists.firstOrNull{it.id==shownEntry.args.playlistId},host::dispatch)
                            // The player lies over the page; its old page is gone, so a saved history that names it shows Home.
                            WorkspaceRoute.FocusedPlayer -> LaunchedEffect(Unit) { host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home)) }
                            WorkspaceRoute.ImportPlaylist -> HostSlice(pageState, {s->listOf(s.playlistImport,s.playlistLink)}) { hostSnapshot -> ImportStage(hostSnapshot.playlistImport,host::dispatch,link=hostSnapshot.playlistLink) }
                            WorkspaceRoute.Jellyfin -> HostSlice(pageState, {s->listOf(s.currentTrack.id)}) { hostSnapshot -> JellyfinStage(host.jellyfin, shownEntry.args.jellyfin, hostSnapshot.currentTrack.id, host::dispatch) }
                            WorkspaceRoute.Account -> HostSlice(pageState, {s->listOf(s.accountState,s.accountToken,s.musicSignIn,s.savedAccounts)}) { hostSnapshot -> AccountStage(hostSnapshot.accountState,hostSnapshot.musicSignIn,hostSnapshot.accountToken?:host.accounts.token.value,host::dispatch,savedAccounts=hostSnapshot.savedAccounts) }
                            WorkspaceRoute.SignIn -> HostSlice(pageState, {s->listOf(s.musicSignIn)}) { hostSnapshot -> SignInStage(hostSnapshot.musicSignIn,host::dispatch) }
                            WorkspaceRoute.Settings -> HostSlice(pageState, {s->listOf(DesktopSettings.from(s),s.accountState,s.homeMoods,s.homeMood,s.outputDevices,s.dataTransfer,s.neverPlayEntries,s.scrobbling,s.wifiSync)}) { hostSnapshot -> SettingsPage(DesktopSettings.from(hostSnapshot),host::dispatch,
                                account=hostSnapshot.accountState,moods=hostSnapshot.homeMoods,mood=hostSnapshot.homeMood,
                                outputDevices=hostSnapshot.outputDevices,transfer=hostSnapshot.dataTransfer,
                                neverPlay=hostSnapshot.neverPlayEntries,scrobbling=hostSnapshot.scrobbling,
                                wifiSync=hostSnapshot.wifiSync, section=shownEntry.args.settingsSection) }
                            WorkspaceRoute.Encore -> HostSlice(pageState, {s->listOf(s.encoreSeen,s.historyPrivacy,s.initialized,s.encoreGoalHours)}) { hostSnapshot -> EncoreStage(
                                EncoreScreenState(hostSnapshot.initialized, hostSnapshot.historyPrivacy, hostSnapshot.encoreSeen, hostSnapshot.encoreGoalHours),
                                host,
                                host::dispatch,
                                onOpenCloseup = { encoreCloseup = it },
                                externalCloseupOpen = encoreCloseup != null,
                            ) }
                            WorkspaceRoute.Charts -> HostSlice(pageState, {s->listOf(s.accountState,s.chartsData,s.songVersions,s.currentTrack.id)}) { hostSnapshot ->
                                val chartsAccountName = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.name
                                    ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.name
                                val chartsAvatarKey = remember(hostSnapshot.accountState) {
                                    val url = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.avatarUrl
                                        ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.avatarUrl
                                    url?.let { host.artworkRepository?.cachedKeyInMemory(it) ?: it }
                                }
                                ChartsStage(
                                    state = ChartsScreenState(
                                        data = remember(hostSnapshot.chartsData, hostSnapshot.songVersions) { hostSnapshot.chartsData.withSongs(hostSnapshot.songVersions) },
                                        account = hostSnapshot.accountState,
                                        accountName = chartsAccountName,
                                        avatarKey = chartsAvatarKey,
                                        playingTrackId = hostSnapshot.currentTrack.id,
                                    ),
                                    dispatch = host::dispatch,
                                )
                            }
                            WorkspaceRoute.ThisPc -> HostSlice(pageState, {s->listOf(s.accountState,s.currentTrack.id,s.localTrackMetadata,s.watchedFolders,s.hiddenPcSongs,s.scanStatus,s.scanIssues)}) { hostSnapshot ->
                                val pcAccountName = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.name
                                    ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.name
                                val pcAvatarKey = remember(hostSnapshot.accountState) {
                                    val url = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.avatarUrl
                                        ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.avatarUrl
                                    url?.let { host.artworkRepository?.cachedKeyInMemory(it) ?: it }
                                }
                                ThisPcStage(
                                    state = ThisPcScreenState(
                                        catalog = LocalDesktopCatalog.current,
                                        folders = hostSnapshot.watchedFolders,
                                        metadata = hostSnapshot.localTrackMetadata,
                                        pages = libraryPages,
                                        accountState = hostSnapshot.accountState,
                                        accountName = pcAccountName,
                                        avatarKey = pcAvatarKey,
                                        playingTrackId = hostSnapshot.currentTrack.id,
                                        hidden = hostSnapshot.hiddenPcSongs,
                                        scanStatus = hostSnapshot.scanStatus,
                                        scanIssues = hostSnapshot.scanIssues,
                                    ),
                                    dispatch = host::dispatch,
                                    onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) },
                                    onOpenAlbum = { host.dispatch(DesktopCommand.OpenAlbumDetail(it)) },
                                    onOpenArtist = { host.dispatch(DesktopCommand.OpenArtistDetail(it)) },
                                    onOpenPlaylist = { host.dispatch(DesktopCommand.OpenPlaylistDetail(it)) },
                                )
                            }
                            WorkspaceRoute.History -> HostSlice(pageState, {s->listOf(s.accountState,s.accountToken)}) { hostSnapshot ->
                                val histAccountName = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.name
                                    ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.name
                                val histAvatarKey = remember(hostSnapshot.accountState) {
                                    val url = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.avatarUrl
                                        ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.avatarUrl
                                    url?.let { host.artworkRepository?.cachedKeyInMemory(it) ?: it }
                                }
                                HistoryStage(
                                    source = host,
                                    accountScope = hostSnapshot.accountToken?.scope ?: com.musicglass.data.Scopes.GUEST,
                                    accountState = hostSnapshot.accountState,
                                    accountName = histAccountName,
                                    avatarKey = histAvatarKey,
                                    initialScope = shownEntry.args.historyScope,
                                    dispatch = host::dispatch,
                                )
                            }
                            WorkspaceRoute.Browse -> HostSlice(pageState, {s->listOf(s.catalogArtwork,s.catalogHeaderSongCount,s.catalogPage,s.catalogRequest,s.catalogSections,s.catalogSubtitle,s.catalogTitle,s.catalogTruncation,s.catalogFacts)}) { hostSnapshot ->
                                val browseCatalog = CatalogScreenState(
                                    title = hostSnapshot.catalogTitle,
                                    subtitle = hostSnapshot.catalogSubtitle,
                                    artwork = hostSnapshot.catalogArtwork,
                                    sections = hostSnapshot.catalogSections,
                                    page = hostSnapshot.catalogPage,
                                    request = hostSnapshot.catalogRequest,
                                    headerSongCount = hostSnapshot.catalogHeaderSongCount,
                                    truncation = hostSnapshot.catalogTruncation, facts = hostSnapshot.catalogFacts,
                                )
                                BrowseStage(
                                    state = LocalBrowseGalleryOverride.current ?: browseScreenStateFromHost(
                                        args = shownEntry.args,
                                        catalog = browseCatalog,
                                        dispatch = host::dispatch,
                                    ),
                                    dispatch = host::dispatch,
                                )
                            }
                            WorkspaceRoute.SeeAll -> HostSlice(pageState, {s->listOf(s.accountState,s.catalogArtwork,s.catalogHeaderSongCount,s.catalogPage,s.catalogRequest,s.catalogSections,s.catalogSubtitle,s.catalogTitle,s.catalogTruncation,s.catalogFacts)}) { hostSnapshot ->
                                val seeAllAccountName = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.name
                                    ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.name
                                val seeAllAvatarKey = remember(hostSnapshot.accountState) {
                                    val url = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.avatarUrl
                                        ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.avatarUrl
                                    url?.let { host.artworkRepository?.cachedKeyInMemory(it) ?: it }
                                }
                                val seeAllCatalog = CatalogScreenState(
                                    title = hostSnapshot.catalogTitle,
                                    subtitle = hostSnapshot.catalogSubtitle,
                                    artwork = hostSnapshot.catalogArtwork,
                                    sections = hostSnapshot.catalogSections,
                                    page = hostSnapshot.catalogPage,
                                    request = hostSnapshot.catalogRequest,
                                    headerSongCount = hostSnapshot.catalogHeaderSongCount,
                                    truncation = hostSnapshot.catalogTruncation, facts = hostSnapshot.catalogFacts,
                                )
                                SeeAllStage(
                                    state = LocalSeeAllGalleryOverride.current ?: seeAllScreenStateFromHost(
                                        args = shownEntry.args,
                                        catalog = seeAllCatalog,
                                        account = hostSnapshot.accountState,
                                        accountName = seeAllAccountName,
                                        avatarKey = seeAllAvatarKey,
                                        dispatch = host::dispatch,
                                    ),
                                    dispatch = host::dispatch,
                                )
                            }
                            WorkspaceRoute.WifiSync -> HostSlice(pageState, {s->listOf(s.accountState,s.currentTrack,s.encore?.plays,s.pauseOnMute,s.resumeOutput,s.wifiSync)}) { hostSnapshot ->
                                val syncAccountName = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.name
                                    ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.name
                                val syncAvatarKey = remember(hostSnapshot.accountState) {
                                    val url = (hostSnapshot.accountState as? AccountState.SignedIn)?.profile?.avatarUrl
                                        ?: (hostSnapshot.accountState as? AccountState.Expired)?.profile?.avatarUrl
                                    url?.let { host.artworkRepository?.cachedKeyInMemory(it) ?: it }
                                }
                                WifiSyncRedesignPage(
                                    state = hostSnapshot.wifiSync,
                                    resumeOutput = hostSnapshot.resumeOutput,
                                    pauseOnMute = hostSnapshot.pauseOnMute,
                                    currentPcTrack = hostSnapshot.currentTrack,
                                    historyPlayCount = hostSnapshot.encore?.plays?.toInt() ?: 0,
                                    account = hostSnapshot.accountState,
                                    accountName = syncAccountName,
                                    avatarKey = syncAvatarKey,
                                    dispatch = host::dispatch,
                                )
                            }
                            // Owner's bug round, 10 December 2026 (FP2): one video player for music videos and episodes,
                            // the episode player's layout (a picture with an enlarge button into the Theater).
                            WorkspaceRoute.VideoPlayer -> HostSlice(pageState, {s->listOf(s.withoutPages())}) { hostSnapshot -> EpisodePlayerRedesign(
                                snapshot = hostSnapshot,
                                position = playbackPosition,
                                progress = { 1f },
                                dispatch = host::dispatch,
                                watchFirst = true,
                                onClose = {
                                    // Owner (#5): minimizing the video player returns to the previous page with the
                                    // bottom miniplayer visible, and expanding the miniplayer reopens the video player.
                                    if (hostSnapshot.currentTrack.id.isNotBlank()) {
                                        EpisodeWatch.minimizedVideoTrackId = hostSnapshot.currentTrack.id
                                    }
                                    host.dispatch(DesktopCommand.NavigateBack)
                                },
                            ) }
                        }
                        }
                    }
                    }
                    }
                    }
                    }
                    PageEdgeFades(
                        showBottomFade = showPlayerBar && !frame.playerOpen,
                    )
                    }
                }

                Box(Modifier.fillMaxSize().padding(start=clearance,top=RiffDesktop.captionRowHeight)) {
                    BlendSlot(host, hostState)
                }
                }
            }
            }

        WorkspaceDockLayer(host, hostState, playbackPosition, loadedMs, showPlayerBar, dockInset, encoreCloseupState)
        }
    } else {
        // Mini-Player Mode
        MiniWorkspace(host, hostState, playbackPosition)
    }
}

/** A part of the shell that comes and goes: it slides in from the side it lives on ([fromX] or [fromY]) as it fades. */
@Composable
private fun ShellPart(visible: Boolean, modifier: Modifier, motion: MotionPolicy, fromX: Int = 0, fromY: Int = 0, content: @Composable () -> Unit) {
    val enter = GlassMotion.timed<Float>(GlassMotion.screenMs, motion)
    val exit = GlassMotion.leaving<Float>(GlassMotion.menuMs, motion)
    val enterAt = GlassMotion.timed<androidx.compose.ui.unit.IntOffset>(GlassMotion.screenMs, motion)
    val exitAt = GlassMotion.leaving<androidx.compose.ui.unit.IntOffset>(GlassMotion.menuMs, motion)
    val away = with(androidx.compose.ui.platform.LocalDensity.current) { RiffMotionTokens.shellPartTravel.roundToPx() }
        .let { androidx.compose.ui.unit.IntOffset(it * fromX, it * fromY) }
    androidx.compose.animation.AnimatedVisibility(visible, modifier,
        enter = androidx.compose.animation.fadeIn(enter) + androidx.compose.animation.slideIn(enterAt) { away },
        exit = androidx.compose.animation.fadeOut(exit) + androidx.compose.animation.slideOut(exitAt) { away }) { content() }
}

/** State split step 1: the player bar, phone banner and overlays over the stage, reading the host state in their own scope. */
@Composable
private fun BoxScope.WorkspaceDockLayer(host: DesktopHost, hostState: State<HostSnapshot>, playbackPosition: State<Long>, loadedMs: State<Long?>?,
    showPlayerBar: Boolean, dockInset: androidx.compose.ui.unit.Dp, encoreCloseupState: MutableState<EncoreCloseupRequest?>) {
        val hostSnapshot = remember(hostState) { frameState(hostState) }.value
        var encoreCloseup by encoreCloseupState
        var barDeviceSheetOpen by remember { mutableStateOf(false) }
        val remoteOutput = hostSnapshot.remotePhoneOutput()
        val output = remember(hostSnapshot) { fullPlayerState(hostSnapshot, null) }
        val outputPosition = rememberRemotePhonePosition(remoteOutput, hostSnapshot.remoteSeek, playbackPosition)
        val replay = output.replay
        val connected = hostSnapshot.wifiSync.connectedPhoneIds
        val linkedPlayback = remoteOutput != null || connected.any { hostSnapshot.wifiSync.nowPlayingFor(it)?.playing == true }
        // RA3: how far behind the broadcast a paused live station is heard, for its Go live buttons.
        TrackLiveEdge(hostSnapshot.currentTrack.id, hostSnapshot.currentTrack.isLive, hostSnapshot.isPlaying, hostSnapshot.isBuffering)
        val slowStart = rememberSlowStart(host.clock, hostSnapshot.currentEntryId, hostSnapshot.playWhenReady, here = hostSnapshot.remoteTargetPeerId == null && remoteOutput == null)
        val chromeMotion = LocalMotionPolicy.current
        if (showPlayerBar) {
        if (hostSnapshot.currentRoute != WorkspaceRoute.WifiSync) {
            RemotePhoneBanner(hostSnapshot, host::dispatch,
                Modifier.align(Alignment.BottomEnd).zIndex(RiffRedesignShell.playerBarZIndex).padding(end = dockInset, bottom = RiffPlayerBar.float + RiffPlayerBar.height + RiffSpace.tight))
        }
        }
        // Owner, 19 November 2026 (Home picture): the bar runs the full width of the window, sidebar included; since
        // 20 November it floats as a liquid-glass card, the sidebar card's gap from the window's edges.
        ShellPart(showPlayerBar, Modifier.align(Alignment.BottomStart).zIndex(RiffRedesignShell.playerBarZIndex), chromeMotion, fromY = 1) {
        Row(Modifier.fillMaxWidth()
            .padding(start = dockInset, end = dockInset, bottom = RiffPlayerBar.float)
            // O11: the queue moved into the full player, which covers the pages songs are dragged from, so the bar takes them.
            .riffSongDropTarget("Play next") { songs -> host.dispatch(songs.singleOrNull()?.let(DesktopCommand::AddTrackToQueue) ?: DesktopCommand.AddTracksToQueue(songs)) },
            verticalAlignment = Alignment.Bottom) {
            PlayerBar(
                currentTrack = output.track, isPlaying = output.playing,
                isBuffering = output.buffering || slowStart, position = outputPosition, volume = output.volume,
                isShuffle = output.shuffle, repeatMode = output.repeatMode, isSing = output.sing,
                remoteName = output.remoteName, linkedPlayback = linkedPlayback, deviceDispatch = host::dispatch,
                onOpenDeviceSheet = { barDeviceSheetOpen = !barDeviceSheetOpen },
                onPlayHereInstead = {
                    val peer = remoteOutput?.peerId
                    if (peer != null) {
                        host.dispatch(DesktopCommand.WifiSync(com.musicglass.desktop.sync.WifiSyncAction.SendRemote(peer, com.musicglass.sync.RemoteCommand.RequestHandoff)))
                    } else {
                        host.dispatch(DesktopCommand.SetRemoteTarget(null))
                    }
                },
                onTogglePlay = { host.dispatch(DesktopCommand.TogglePlayPause) },
                onNext = { host.dispatch(DesktopCommand.NextTrack) },
                onPrevious = { host.dispatch(DesktopCommand.PreviousTrack) },
                onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) },
                onVolumeChange = { host.dispatch(DesktopCommand.SetVolume(it)) },
                onToggleShuffle = { host.dispatch(DesktopCommand.ToggleShuffle) },
                onToggleRepeat = { host.dispatch(DesktopCommand.ToggleRepeat) },
                onOpenFocusedPlayer = { host.dispatch(DesktopCommand.OpenFocusedPlayer) },
                onLyrics = { host.dispatch(DesktopCommand.OpenPlayerPanel(PlayerPanel.Lyrics)) },
                onQueue = { host.dispatch(DesktopCommand.OpenPlayerPanel(PlayerPanel.Queue)) },
                onSing = { host.dispatch(DesktopCommand.OpenSing) },
                modifier = Modifier.weight(1f),
                replay = replay, onReplayJump = { replay?.let { host.dispatch(DesktopCommand.JumpToReplayPeak(it)) } },
                seekLyric = { ms -> val s = host.state.value; seekLyricLine((s.lyricsState as? LyricsLoadState.Loaded)?.takeIf { s.lyricsTrackId == s.currentTrack.id }, ms) },
                loadedMs = if (remoteOutput == null) loadedMs else remember { mutableStateOf<Long?>(null) },
                playbackFailure = hostSnapshot.playbackFailure.takeIf { remoteOutput == null })
        }
        }
        // They leave under the player bar, where they stood.
        LeavingPartsHost(RiffRedesignEncore.closeOverlayZIndex) {
        if (hostSnapshot.currentRoute == WorkspaceRoute.WifiSync && !hostSnapshot.playerOpen) {
            WifiSyncPairDialogOverlay(hostSnapshot.wifiSync, host::dispatch)
        }
        val activeEncoreCloseup = if (hostSnapshot.currentRoute == WorkspaceRoute.Encore && !hostSnapshot.playerOpen) {
            LocalEncoreGalleryOverride.current?.closeup?.let { EncoreCloseupRequest(it, null, {}, { host.dispatch(DesktopCommand.OpenHistory()) }) }
                ?: encoreCloseup
        } else null
        if (activeEncoreCloseup != null) {
            EncoreCloseupOverlay(
                closeup = activeEncoreCloseup.closeup,
                onPlay = {
                    val src = activeEncoreCloseup.source
                    encoreCloseup = null
                    if (src != null) activeEncoreCloseup.onOpenItem(src)
                },
                onOpenAlbum = {
                    val src = activeEncoreCloseup.source
                    encoreCloseup = null
                    if (src != null) activeEncoreCloseup.onOpenItem(src)
                },
                onHistory = {
                    encoreCloseup = null
                    activeEncoreCloseup.onOpenHistory()
                },
                onDismiss = { encoreCloseup = null },
            )
        }
        if (!hostSnapshot.playerOpen) {
            BarRedesignDeviceSheetOverlay(barDeviceSheetOpen, hostSnapshot, host::dispatch) { barDeviceSheetOpen = false }
        }
        hostSnapshot.songHistory?.let { song -> SongHistoryDialog(song, host, host::dispatch) }
        }
}

/** State split step 1: the mini player, reading the host state in its own scope. */
@Composable
private fun MiniWorkspace(host: DesktopHost, hostState: State<HostSnapshot>, playbackPosition: State<Long>) {
        val hostSnapshot = remember(hostState) { frameState(hostState) }.value
        MiniPlayerContent(currentTrack = hostSnapshot.currentTrack, isPlaying = hostSnapshot.playWhenReady, isBuffering = hostSnapshot.isBuffering || rememberSlowStart(host.clock, hostSnapshot.currentEntryId, hostSnapshot.playWhenReady, here = hostSnapshot.remoteTargetPeerId == null), position = playbackPosition, volume = hostSnapshot.volume, isExpanded = hostSnapshot.windowMode == WindowMode.MiniExpanded, isAlwaysOnTop = hostSnapshot.isAlwaysOnTop,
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
/** What the Search page and the top bar's field read. */
internal fun searchScreenState(host:DesktopHost,s:HostSnapshot,catalog:DesktopCatalog):SearchScreenState {
    val accountName = (s.accountState as? AccountState.SignedIn)?.profile?.name
        ?: (s.accountState as? AccountState.Expired)?.profile?.name
    val avatarUrl = (s.accountState as? AccountState.SignedIn)?.profile?.avatarUrl
        ?: (s.accountState as? AccountState.Expired)?.profile?.avatarUrl
    val avatarKey = avatarUrl?.let { host.artworkRepository?.cachedKeyInMemory(it) ?: it }
    return SearchScreenState(
        query = s.searchQuery,
        catalog = catalog,
        suggestions = s.suggestions,
        recent = s.recentSearches[host.accounts.token.value.scope].orEmpty(),
        status = s.searchStatus,
        top = s.searchTopResult,
        cards = s.searchCards,
        mode = s.searchMode,
        lyricHits = s.lyricsSearchHits,
        updating = s.searchUpdating,
        matches = s.searchResults,
        moods = s.homeMoods.filterNot { it.title == "All" || it.title == "Speed dial" },
        account = s.accountState,
        accountName = accountName,
        avatarKey = avatarKey,
        exploreMoods = s.exploreMoods,
        newReleases = s.exploreNewReleases,
        charts = s.chartsData.withSongs(s.songVersions),
        chartsCountry = s.chartsCountry,
        playingTrackId = s.currentTrack.id,
        kindPage = s.searchKind,
        correction = s.searchCorrection,
        exploreFailed = s.exploreFailed,
    )
}

/** Owner, 21 November 2026 (markups): pages that use the window's full width instead of the 1280 dp column. */
internal val FULL_WIDTH_ROUTES = setOf(WorkspaceRoute.Home, WorkspaceRoute.Search, WorkspaceRoute.Podcasts, WorkspaceRoute.Radio,
    WorkspaceRoute.Library, WorkspaceRoute.Downloads, WorkspaceRoute.Encore, WorkspaceRoute.Settings,
    WorkspaceRoute.Charts, WorkspaceRoute.ThisPc, WorkspaceRoute.History, WorkspaceRoute.Browse,
    WorkspaceRoute.SeeAll, WorkspaceRoute.WifiSync, WorkspaceRoute.VideoPlayer, WorkspaceRoute.Jellyfin)

/** Non-rail pages that display the dedicated floating BackButton at (38, 34). */
internal val BACK_BUTTON_ROUTES = setOf(
    WorkspaceRoute.Charts,
    WorkspaceRoute.ThisPc,
    WorkspaceRoute.Jellyfin,
    WorkspaceRoute.Downloads,
    WorkspaceRoute.History,
    WorkspaceRoute.AlbumDetail,
    WorkspaceRoute.PlaylistDetail,
    WorkspaceRoute.ArtistDetail,
    WorkspaceRoute.SeeAll,
    WorkspaceRoute.Browse,
    WorkspaceRoute.WifiSync,
    WorkspaceRoute.Encore,
    WorkspaceRoute.Settings,
    WorkspaceRoute.Account,
    WorkspaceRoute.Diagnostics,
    WorkspaceRoute.ImportPlaylist,
    WorkspaceRoute.Discover,
)

/** Pages whose artwork or canvas runs edge-to-edge under the floating rail; they keep words clear via [LocalSidebarClearance]. */
internal val FULL_BLEED_ROUTES = setOf(
    WorkspaceRoute.AlbumDetail,
    WorkspaceRoute.PlaylistDetail,
    WorkspaceRoute.ArtistDetail,
    WorkspaceRoute.Downloads,
    WorkspaceRoute.Radio,
    WorkspaceRoute.Encore,
    WorkspaceRoute.VideoPlayer,
)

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
internal fun StagePageFrame(
    fullBleed: Boolean,
    clearance: androidx.compose.ui.unit.Dp,
    maxWidth: androidx.compose.ui.unit.Dp,
    top: androidx.compose.ui.unit.Dp = RiffDesktop.zero,
    end: androidx.compose.ui.unit.Dp = RiffRedesignShell.edge,
    content: @Composable () -> Unit,
) {
    // Redesign v2 §6: every page starts at y = 0; framed pages span contentLeft (140 / 124 narrow) to edge (40);
    // scrolling pages clear RiffPlayerBar.clearance + 24 dp at the bottom.
    CompositionLocalProvider(LocalPageBottomClearance provides RiffRedesignShell.pageBottomClearance) {
        if (fullBleed) {
            CompositionLocalProvider(
                LocalSidebarClearance provides clearance,
                LocalPageTopInset provides RiffDesktop.captionRowHeight,
            ) {
                Box(Modifier.fillMaxSize()) { content() }
            }
        } else {
            Box(
                Modifier.fillMaxSize().padding(start = clearance, top = top, end = end),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(
                    (if (maxWidth != androidx.compose.ui.unit.Dp.Unspecified) Modifier.widthIn(max = maxWidth) else Modifier.fillMaxWidth())
                        .fillMaxHeight(),
                ) { content() }
            }
        }
    }
}

/** State split step 1: the expired-session banner over Home and Library, in its own scope. */
@Composable
private fun SessionBannerSlot(host: DesktopHost, hostState: State<HostSnapshot>, clearance: androidx.compose.ui.unit.Dp) {
    val expired by rememberSlice(hostState) { s ->
        (s.accountState as? AccountState.Expired)?.takeIf { !s.sessionBannerDismissed && s.currentRoute in setOf(WorkspaceRoute.Home, WorkspaceRoute.Library) }
    }
    // B5: it opens a gap and closes it, so the page under it moves instead of jumping.
    val motion = LocalMotionPolicy.current
    val last = remember { arrayOfNulls<AccountState.Expired>(1) }
    expired?.let { last[0] = it }
    androidx.compose.animation.AnimatedVisibility(expired != null,
        enter = androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) + androidx.compose.animation.expandVertically(GlassMotion.timed(GlassMotion.screenMs, motion)),
        exit = androidx.compose.animation.fadeOut(GlassMotion.leaving(GlassMotion.menuMs, motion)) + androidx.compose.animation.shrinkVertically(GlassMotion.leaving(GlassMotion.menuMs, motion))) {
        last[0]?.let { Box(Modifier.padding(start=clearance,end=RiffRedesignShell.edge,top=RiffDesktop.captionRowHeight,bottom=RiffSpace.item)){SessionExpiredBanner(it.reason,host::dispatch)} }
    }
}

/** State split step 1: the Blend layer, in its own scope. */
@Composable
private fun BlendSlot(host: DesktopHost, hostState: State<HostSnapshot>) {
    val blend by rememberSlice(hostState) { it.blend }
    BlendStage(blend, host::dispatch)
}
