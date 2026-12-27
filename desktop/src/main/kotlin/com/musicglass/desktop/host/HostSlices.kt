package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy

/**
 * State split (11 December 2026, docs/desktop/state-split-plan-2026-12-11.md): the part of the host state one region
 * shows. The region reads the returned [State], so it reruns only when [select]'s result changes (by `equals`), not on
 * every change to any of the snapshot's fields.
 */
@Composable
internal fun <T> rememberSlice(state: State<HostSnapshot>, vararg keys: Any?, select: (HostSnapshot) -> T): State<T> =
    remember(state, *keys) { derivedStateOf(structuralEqualityPolicy()) { select(state.value) } }

/** What the workspace's frame decides its layout from. */
internal data class WorkspaceFrame(
    val windowMode: WindowMode,
    val navigationEntry: NavEntry,
    val currentRoute: WorkspaceRoute,
    val playerOpen: Boolean,
    val navigationKeys: Set<String>,
    val initialized: Boolean,
    val signedIn: Boolean,
)

internal fun workspaceFrame(s: HostSnapshot) = WorkspaceFrame(s.windowMode, s.navigationEntry, s.currentRoute, s.playerOpen,
    s.navigationKeys, s.initialized, s.accountState is AccountState.SignedIn)

/**
 * D2 and D3 (23 December 2026): the state with everything only pages show taken out. The window, the player bar and the
 * players read a great many fields but none of these, and these are the ones that change while the app loads, searches,
 * downloads and scans; compared this way, none of that reruns them. `FrameStateTest` keeps the shell from reading one.
 */
internal fun HostSnapshot.withoutPages(): HostSnapshot = copy(
    exploreMoods = emptyList(), exploreNewReleases = emptyList(), chartsData = NO_PAGES.chartsData, radioRooms = emptyList(),
    episodeProgress = emptyList(), scrobbling = NO_PAGES.scrobbling, musicSignIn = NO_PAGES.musicSignIn, savedAccounts = emptyList(),
    playlistImport = NO_PAGES.playlistImport, playlistLink = NO_PAGES.playlistLink, dataTransfer = NO_PAGES.dataTransfer, diagnostics = NO_PAGES.diagnostics,
    diagnosticsStatus = null, downloads = emptyList(), libraryTracks = emptyList(), libraryCount = 0, collectionHeader = null,
    collectionTracks = emptyList(), collectionState = NO_PAGES.collectionState, collectionKind = null, collectionId = null,
    collectionCount = 0, searchStatus = null, searchUpdating = false, searchOwner = null, suggestions = NO_PAGES.suggestions,
    recentSearches = emptyMap(), searchResults = emptyList(), searchCards = emptyList(), searchTopResult = null,
    searchQuery = "", searchKind = SearchKindPage(), searchCorrection = null, exploreFailed = false, lyricsSearchHits = emptyList(), catalogPage = NO_PAGES.catalogPage, catalogArtwork = null,
    catalogSubtitle = "", catalogHeaderSongCount = null, catalogTruncation = null, catalogSections = emptyList(), catalogTitle = "", catalogFacts = CatalogFacts(),
    podcastFeed = NO_PAGES.podcastFeed, radioFeed = NO_PAGES.radioFeed, radioCheck = null, followedShows = emptyList(), episodeNames = emptyMap(), podcastShow = null, encoreMixes = emptyList(), homeRecent = null, songVersions = emptyMap(), knownSongs = null, homeChart = emptyList(), smartPlaylists = emptyList(), homeFeed = NO_PAGES.homeFeed,
    homeMoods = emptyList(), homePicksRefill = NO_PAGES.homePicksRefill, homeMixesRefill = NO_PAGES.homeMixesRefill,
    accountLibrary = NO_PAGES.accountLibrary, savedPodcasts = emptyList(), watchedFolders = emptyList(),
    localTrackMetadata = emptyMap(), scanStatus = null, scanIssues = emptyList(), encore = null, encoreSeen = emptySet(),
)
private val NO_PAGES = HostSnapshot()

/** The state for a region that shows none of the pages' own content: it is a new one only when something else changed. */
internal fun frameState(state: State<HostSnapshot>): State<HostSnapshot> =
    derivedStateOf(object : androidx.compose.runtime.SnapshotMutationPolicy<HostSnapshot> {
        override fun equivalent(a: HostSnapshot, b: HostSnapshot) = a === b || a.withoutPages() == b.withoutPages()
    }) { state.value }

/** What an album's or artist's page of this PC reads. */
internal fun collectionFields(s: HostSnapshot): List<Any?> =
    listOf(s.collectionId, s.collectionKind, s.collectionHeader, s.collectionTracks, s.collectionState, s.collectionCount, s.currentTrack.id)

/**
 * State split step 2: one page's branch of the workspace, rerun only when one of [fields] changes (compared with `equals`,
 * which checks identity first, so unchanged lists cost nothing).
 */
@Composable
internal fun HostSlice(state: State<HostSnapshot>, fields: (HostSnapshot) -> List<Any?>, content: @Composable (HostSnapshot) -> Unit) {
    val sliced = remember(state) {
        derivedStateOf(object : androidx.compose.runtime.SnapshotMutationPolicy<HostSnapshot> {
            override fun equivalent(a: HostSnapshot, b: HostSnapshot) = a === b || fields(a) == fields(b)
        }) { state.value }
    }
    content(sliced.value)
}
