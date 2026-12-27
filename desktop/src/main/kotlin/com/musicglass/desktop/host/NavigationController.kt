package com.musicglass.desktop

import com.musicglass.data.PageState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

internal data class RouteArgs(
    val albumId: String? = null,
    val artistId: String? = null,
    val playlistId: String? = null,
    val catalogRequest: DesktopCommand.BrowseProvider? = null,
    val catalogState: CatalogRouteState? = null,
    val settingsSection: SettingsSection? = null,
    val origin: RailSection? = null,
    val browseId: String? = null,
    val browseParams: String? = null,
    val browseTitle: String? = null,
    val browseKind: String? = null,
    val toneArgb: Long? = null,
    val shelfTitle: String? = null,
    val shelfSource: String? = null,
    val shelfKind: String? = null,
    val countryCode: String? = null,
    val historyScope: String? = null,
    val accountScope: String? = null,
    val jellyfin: JellyfinCard? = null,
)

/** Routes that light no rail tab or Search button (IMPLEMENTATION-PLAN §6). */
internal val NEUTRAL_RAIL_ROUTES: Set<WorkspaceRoute> = setOf(
    WorkspaceRoute.Settings,
    WorkspaceRoute.WifiSync,
    WorkspaceRoute.Account,
    WorkspaceRoute.SignIn,
    WorkspaceRoute.Diagnostics,
)

/** The rail section a top-level route directly owns, or null for deeper / neutral routes. */
internal fun topLevelRailSection(route: WorkspaceRoute): RailSection? = when (route) {
    WorkspaceRoute.Home -> RailSection.Home
    WorkspaceRoute.Podcasts -> RailSection.Podcasts
    WorkspaceRoute.Radio -> RailSection.Radio
    WorkspaceRoute.Library -> RailSection.Library
    WorkspaceRoute.Search -> RailSection.Search
    else -> null
}

/** Fallback rail section when a deeper route is opened without an active section. */
internal fun defaultOriginFor(route: WorkspaceRoute): RailSection? = when (route) {
    WorkspaceRoute.Charts, WorkspaceRoute.Browse -> RailSection.Search
    WorkspaceRoute.Downloads, WorkspaceRoute.ThisPc, WorkspaceRoute.History,
    WorkspaceRoute.Encore, WorkspaceRoute.ImportPlaylist, WorkspaceRoute.Jellyfin -> RailSection.Library
    else -> null
}

/** Which rail tab (or Search button) should be lit for [entry] (§6: origin, not route). */
internal fun railSectionFor(entry: NavEntry): RailSection? {
    if (entry.route in NEUTRAL_RAIL_ROUTES) return null
    topLevelRailSection(entry.route)?.let { return it }
    return entry.args.origin ?: defaultOriginFor(entry.route)
}

internal data class CatalogRouteState(
    val token: AccountToken,
    val title: String,
    val page: PageState<ProviderHomeCard>,
    val request: DesktopCommand.BrowseProvider,
    val artwork:String?=null,val subtitle:String="",val sections:List<ProviderHomeSection> = emptyList(),
    val facts:CatalogFacts=CatalogFacts(),val headerSongCount:Int?=null
)

/** How the page being shown was reached (R4.5): a sidebar destination, a push into a detail, or Back. */
internal enum class NavMove { Root, Deeper, Back }

internal data class NavEntry(val route: WorkspaceRoute, val args: RouteArgs, val scrollKey: String,
    val move: NavMove = NavMove.Root)

/** Sidebar destinations: a change between them is a root change and fades. Everything else is deeper. */
internal val ROOT_ROUTES: Set<WorkspaceRoute> = setOf(
    WorkspaceRoute.Home, WorkspaceRoute.Podcasts, WorkspaceRoute.Radio, WorkspaceRoute.Library,
    WorkspaceRoute.Settings, WorkspaceRoute.Account, WorkspaceRoute.Search, WorkspaceRoute.Downloads, WorkspaceRoute.Encore,
)

/** Actor-owned history. Entries retain their own identity when traversed in either direction. */
internal class NavigationController(
    initialRoute: WorkspaceRoute = WorkspaceRoute.Home,
    initialArgs: RouteArgs = RouteArgs(),
    private val maximumEntries: Int = 64
) {
    private var nextKey = 0L
    private val entries = mutableListOf(entry(initialRoute, initialArgs))
    private var index = 0
    private data class Saved(val entries: List<NavEntry>, val index: Int)
    private var beforeMini: Saved? = null

    init { require(maximumEntries >= 1) }

    val current: NavEntry get() = entries[index]
    /** How the page now shown was reached; transient, so history entries keep the move they were created with. */
    var lastMove: NavMove = NavMove.Root
        private set
    val canBack: Boolean get() = index > 0
    val canForward: Boolean get() = index < entries.lastIndex
    val previousRoute: WorkspaceRoute? get() = entries.getOrNull(index - 1)?.route
    val retainedKeys: Set<String> get() = (entries + beforeMini?.entries.orEmpty()).mapTo(linkedSetOf()) { it.scrollKey }
    val size: Int get() = entries.size

    private fun entry(route: WorkspaceRoute, args: RouteArgs, move: NavMove = NavMove.Root) = NavEntry(route, args, "nav-${nextKey++}", move)

    private fun normalize(route: WorkspaceRoute, args: RouteArgs, previous: NavEntry?): Pair<WorkspaceRoute, RouteArgs> {
        // G7: Discover leaves navigation; any bare SetRoute/navigate to Discover opens Search instead.
        val effectiveRoute = if (route == WorkspaceRoute.Discover && args.catalogRequest == null) WorkspaceRoute.Search else route
        val effectiveArgs = when {
            effectiveRoute in NEUTRAL_RAIL_ROUTES -> args.copy(origin = null)
            topLevelRailSection(effectiveRoute) != null -> args.copy(origin = topLevelRailSection(effectiveRoute))
            args.origin != null -> args
            else -> args.copy(origin = previous?.let(::railSectionFor) ?: defaultOriginFor(effectiveRoute))
        }
        return effectiveRoute to effectiveArgs
    }

    fun push(route: WorkspaceRoute, args: RouteArgs = RouteArgs()) {
        val (effectiveRoute, effectiveArgs) = normalize(route, args, current)
        if (current.route == effectiveRoute && current.args == effectiveArgs) return
        entries.subList(index + 1, entries.size).clear()
        // R4.5: a sidebar destination fades in, a detail slides in from the end.
        val move = if (effectiveRoute in ROOT_ROUTES && effectiveArgs.settingsSection == null) NavMove.Root else NavMove.Deeper
        entries.add(entry(effectiveRoute, effectiveArgs, move))
        lastMove = move
        if (entries.size > maximumEntries) entries.removeAt(0)
        index = entries.lastIndex
    }

    fun reset(route: WorkspaceRoute, args: RouteArgs = RouteArgs()) {
        val (effectiveRoute, effectiveArgs) = normalize(route, args, null)
        if (entries.size == 1 && current.route == effectiveRoute && current.args == effectiveArgs) return
        entries.clear()
        entries.add(entry(effectiveRoute, effectiveArgs))
        index = 0
        lastMove = NavMove.Root
    }

    fun updateArgs(transform: (RouteArgs) -> RouteArgs) {
        entries[index] = current.copy(args = transform(current.args))
    }

    fun back(): Boolean {
        if (!canBack) return false
        index--
        lastMove = NavMove.Back
        return true
    }

    fun forward(): Boolean {
        if (!canForward) return false
        index++
        lastMove = NavMove.Deeper
        return true
    }

    fun saveBeforeMini() {
        if (beforeMini == null) beforeMini = Saved(entries.toList(), index)
    }

    fun restoreAfterMini() {
        val saved = beforeMini ?: return
        entries.clear()
        entries.addAll(saved.entries)
        index = saved.index
        beforeMini = null
        // Coming back from mini shows the same page again; the snapshot's entry matches the stored one.
        lastMove = entries[index].move
    }
}

internal fun HostContext.navigate(route: WorkspaceRoute, args: RouteArgs = RouteArgs(), push: Boolean = true) {
    if (push) navigation.push(route, args) else navigation.reset(route, args)
    publishNavigation(loadContent = true)
}

internal fun HostContext.publishNavigation(loadContent: Boolean = false) {
    val entry = navigation.current
    if(entry.route!=WorkspaceRoute.SignIn&&snapshot.musicSignIn.phase in setOf(MusicSignInPhase.Opening,MusicSignInPhase.Open,MusicSignInPhase.Checking))accountRuntime.cancel()
    val restoreCatalog = loadContent && entry.route in setOf(WorkspaceRoute.Discover, WorkspaceRoute.SeeAll, WorkspaceRoute.Browse)
    val savedCatalog = entry.args.catalogState?.takeIf { accounts.isCurrent(it.token) }
    mutableState.value = snapshot.copy(
        currentRoute = entry.route,
        previousRoute = navigation.previousRoute,
        navigationEntry = entry.copy(move = navigation.lastMove),
        navigationKeys = navigation.retainedKeys,
        canNavigateBack = navigation.canBack,
        choices = if (entry.route in KEPT_PAGES) snapshot.choices.keeping(PAGE_CHOICE, entry.route.name) else snapshot.choices,
        canNavigateForward = navigation.canForward,
        activeAlbumId = entry.args.albumId,
        activeArtistId = entry.args.artistId,
        activePlaylistId = entry.args.playlistId,
        catalogArtwork=if(restoreCatalog)savedCatalog?.artwork else snapshot.catalogArtwork,
        catalogSubtitle=if(restoreCatalog)savedCatalog?.subtitle.orEmpty()else snapshot.catalogSubtitle,
        catalogFacts=if(restoreCatalog)savedCatalog?.facts?:CatalogFacts()else snapshot.catalogFacts,
        catalogHeaderSongCount=if(restoreCatalog)savedCatalog?.headerSongCount else snapshot.catalogHeaderSongCount,
        catalogTruncation=if(restoreCatalog)null else snapshot.catalogTruncation,
        catalogSections=if(restoreCatalog)savedCatalog?.sections.orEmpty()else snapshot.catalogSections,
        catalogTitle = if (restoreCatalog) savedCatalog?.title ?: "Discover" else snapshot.catalogTitle,
        catalogPage = if (restoreCatalog) savedCatalog?.page ?: if (entry.args.catalogRequest == null) PageState.Empty else PageState.Loading else snapshot.catalogPage,
        catalogRequest = if (restoreCatalog) savedCatalog?.request ?: entry.args.catalogRequest ?: DesktopCommand.BrowseProvider() else snapshot.catalogRequest
    )
    if (entry.route == WorkspaceRoute.Home) encoreMixes.shown()
    if (loadContent) when (entry.route) {
        WorkspaceRoute.AlbumDetail -> entry.args.albumId?.let { loadCollection("album", it) }
        WorkspaceRoute.ArtistDetail -> entry.args.artistId?.let { loadCollection("artist", it) }
        WorkspaceRoute.PlaylistDetail -> entry.args.playlistId?.let { if (isSmartPlaylist(it)) smartLists.load() else library?.selectPlaylist(it) }
        WorkspaceRoute.Home -> homeFeed.shown()
        WorkspaceRoute.Podcasts -> { publicFeeds.shown(true, snapshot.podcastGenre); podcastShelf.check() }
        WorkspaceRoute.Radio -> publicFeeds.shown(false, snapshot.radioCategory)
        WorkspaceRoute.Library -> { providerLibrary.shown(); smartLists.load() }
        WorkspaceRoute.Charts -> with(providerCommands) { shownCharts() }
        WorkspaceRoute.Search -> with(providerCommands) { shownExplore() }
        WorkspaceRoute.Discover -> {
            if (savedCatalog != null) catalogJob?.cancel()
            else entry.args.catalogRequest?.let { handle(it) }
        }
        WorkspaceRoute.SeeAll, WorkspaceRoute.Browse -> {
            if (savedCatalog != null) catalogJob?.cancel()
            else entry.args.browseId?.let { id -> handle(DesktopCommand.BrowseProvider(id, params = entry.args.browseParams, accountScope = entry.args.accountScope)) }
        }
        else -> Unit
    }
}

/** Keep route scroll states through drill-downs and Mini, and discard entries retired by the bounded history. */
@Composable
internal fun rememberNavigationStateHolder(retainedKeys: Set<String>): SaveableStateHolder {
    val holder = rememberSaveableStateHolder()
    val knownKeys = remember { mutableSetOf<String>() }
    SideEffect {
        (knownKeys - retainedKeys).forEach(holder::removeState)
        knownKeys.clear()
        knownKeys.addAll(retainedKeys)
    }
    return holder
}
