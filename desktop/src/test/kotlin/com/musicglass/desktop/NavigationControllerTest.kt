package com.musicglass.desktop

import com.musicglass.data.PageState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

class NavigationControllerTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()

    @Test
    fun backAndForwardRestoreEachDrillDownsArgumentsAndIdentity() {
        val navigation = NavigationController()
        navigation.push(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "album-1"))
        val album = navigation.current
        navigation.push(WorkspaceRoute.ArtistDetail, RouteArgs(artistId = "artist-1"))
        val artist = navigation.current
        navigation.push(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "album-2"))
        val otherAlbum = navigation.current
        assertTrue(navigation.back())
        assertEquals(artist, navigation.current)
        assertTrue(navigation.back())
        assertEquals(album, navigation.current)
        assertTrue(navigation.forward())
        assertEquals(artist, navigation.current)
        assertTrue(navigation.forward())
        assertEquals(otherAlbum, navigation.current)
        assertFalse(navigation.forward())
    }

    @Test
    fun aBranchDropsForwardHistoryAndResetStartsANewStack() {
        val navigation = NavigationController()
        navigation.push(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "album"))
        navigation.push(WorkspaceRoute.ArtistDetail, RouteArgs(artistId = "artist"))
        val retired = navigation.current.scrollKey
        navigation.back()
        navigation.push(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = "playlist"))
        assertFalse(navigation.canForward)
        assertFalse(retired in navigation.retainedKeys)
        navigation.reset(WorkspaceRoute.Library)
        assertEquals(1, navigation.size)
        assertFalse(navigation.back())
        assertFalse(navigation.forward())
        assertEquals(setOf(navigation.current.scrollKey), navigation.retainedKeys)
    }

    @Test
    fun historyIsBoundedAtSixtyFourEntriesWithoutReusingScrollKeys() {
        val navigation = NavigationController()
        val keys = mutableSetOf(navigation.current.scrollKey)
        repeat(100) { index ->
            navigation.push(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "album-$index"))
            assertTrue(keys.add(navigation.current.scrollKey))
        }
        assertEquals(64, navigation.size)
        assertEquals(64, navigation.retainedKeys.size)
        repeat(63) { assertTrue(navigation.back()) }
        assertFalse(navigation.back())
        assertEquals("album-36", navigation.current.args.albumId)
    }

    @Test
    fun miniRestoresTheWholeStackIncludingItsForwardEntries() {
        val navigation = NavigationController()
        navigation.push(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "album"))
        val album = navigation.current
        navigation.push(WorkspaceRoute.ArtistDetail, RouteArgs(artistId = "artist"))
        val artist = navigation.current
        navigation.back()
        val retained = navigation.retainedKeys
        navigation.saveBeforeMini()
        navigation.reset(WorkspaceRoute.Settings)
        navigation.saveBeforeMini()
        assertTrue(retained.all { it in navigation.retainedKeys })
        navigation.restoreAfterMini()
        assertEquals(album, navigation.current)
        assertEquals(retained, navigation.retainedKeys)
        assertTrue(navigation.forward())
        assertEquals(artist, navigation.current)
    }

    @Test
    fun pageArgumentsChangeWithoutReplacingTheEntryOrAddingHistory() {
        val navigation = NavigationController()
        navigation.push(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "album"))
        val key = navigation.current.scrollKey
        navigation.updateArgs { it.copy(collectionOffset = 500) }
        navigation.push(WorkspaceRoute.FocusedPlayer)
        navigation.back()
        assertEquals(key, navigation.current.scrollKey)
        assertEquals(500L, navigation.current.args.collectionOffset)
        assertEquals(3, navigation.size)
    }

    @Test
    fun showMainInMainChangesNothing() {
        val host = hosts.create()
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))
        host.dispatch(DesktopCommand.OpenAlbumDetail("album"))
        val before = host.snapshot
        host.dispatch(DesktopCommand.ShowMain)
        assertEquals(before, host.snapshot)
    }

    @Test
    fun hostBackForwardAndSidebarCommandsUseTheController() {
        val host = hosts.create()
        host.dispatch(DesktopCommand.OpenAlbumDetail("album-1"))
        val album = host.snapshot.navigationEntry
        host.dispatch(DesktopCommand.LocalCollectionPage(500))
        host.dispatch(DesktopCommand.OpenArtistDetail("artist-1"))
        host.dispatch(DesktopCommand.OpenPlaylistDetail("playlist-1"))
        host.dispatch(DesktopCommand.PlaylistPage("playlist-1", 1000))
        host.dispatch(DesktopCommand.NavigateBack)
        assertEquals("artist-1", host.snapshot.activeArtistId)
        assertNull(host.snapshot.activeAlbumId)
        host.dispatch(DesktopCommand.NavigateBack)
        assertEquals("album-1", host.snapshot.activeAlbumId)
        assertEquals(album.scrollKey, host.snapshot.navigationEntry.scrollKey)
        assertEquals(500L, host.snapshot.navigationEntry.args.collectionOffset)
        host.dispatch(DesktopCommand.NavigateForward)
        host.dispatch(DesktopCommand.NavigateForward)
        assertEquals("playlist-1", host.snapshot.activePlaylistId)
        assertEquals(1000L, host.snapshot.navigationEntry.args.playlistOffset)
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings))
        assertTrue(host.snapshot.canNavigateBack)
        assertFalse(host.snapshot.canNavigateForward)
        host.dispatch(DesktopCommand.NavigateBack)
        assertEquals("playlist-1", host.snapshot.activePlaylistId)
    }

    @Test
    fun desktopHistoryTraversesSidebarPlaylistAndSettingsInBothDirections() {
        val host = hosts.create()
        val expected = mutableListOf(host.snapshot.navigationEntry)
        listOf(
            DesktopCommand.SetRoute(WorkspaceRoute.Library),
            DesktopCommand.OpenPlaylistDetail("playlist"),
            DesktopCommand.SetRoute(WorkspaceRoute.Settings),
        ).forEach { command ->
            host.dispatch(command)
            expected += host.snapshot.navigationEntry
        }
        // Section tiles update the Settings entry in place; they are not history steps.
        host.dispatch(DesktopCommand.SetSettingsSection(SettingsSection.Downloads))
        host.dispatch(DesktopCommand.SetSettingsSection(SettingsSection.WifiSync))
        expected[expected.lastIndex] = host.snapshot.navigationEntry
        fun checkEntry(entry: NavEntry) {
            val shown = host.snapshot.navigationEntry
            assertEquals(entry.route, shown.route)
            assertEquals(entry.scrollKey, shown.scrollKey)
            assertEquals(entry.args.playlistId, shown.args.playlistId)
            assertEquals(entry.args.settingsSection, shown.args.settingsSection)
        }
        expected.dropLast(1).asReversed().forEach {
            host.dispatch(DesktopCommand.NavigateBack)
            checkEntry(it)
        }
        assertFalse(host.snapshot.canNavigateBack)
        expected.drop(1).forEach {
            host.dispatch(DesktopCommand.NavigateForward)
            checkEntry(it)
        }
        assertFalse(host.snapshot.canNavigateForward)
    }

    @Test
    fun hostRestoresMiniNavigationAndInspectorFromEitherReturnCommand() {
        val host = hosts.create()
        host.dispatch(DesktopCommand.OpenAlbumDetail("album"))
        val album = host.snapshot.navigationEntry
        host.dispatch(DesktopCommand.OpenArtistDetail("artist"))
        host.dispatch(DesktopCommand.NavigateBack)
        host.dispatch(DesktopCommand.SetPlayerPanel(PlayerPanel.Queue))
        host.dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniCompact))
        host.dispatch(DesktopCommand.OpenPlaylistDetail("mini-playlist"))
        host.dispatch(DesktopCommand.SetPlayerPanel(PlayerPanel.Lyrics))
        host.dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniExpanded))
        host.dispatch(DesktopCommand.ShowMain)
        assertEquals(WindowMode.Main, host.snapshot.windowMode)
        assertEquals(album, host.snapshot.navigationEntry)
        assertEquals(PlayerPanel.Lyrics, host.snapshot.playerPanel)
        assertTrue(host.snapshot.canNavigateForward)
        host.dispatch(DesktopCommand.NavigateForward)
        assertEquals("artist", host.snapshot.activeArtistId)
        host.dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniCompact))
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings))
        host.dispatch(DesktopCommand.SetWindowMode(WindowMode.Main))
        assertEquals("artist", host.snapshot.activeArtistId)
        assertEquals(WorkspaceRoute.ArtistDetail, host.snapshot.currentRoute)
    }
    @Test
    fun providerPaginationReturnsWithItsLoadedRowsAndDoesNotAddHistory() = runBlocking {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val host = hosts.create(catalogGateway = { command ->
            calls.incrementAndGet()
            val title = if (command.cursor == null) "First page" else "Second page"
            DesktopCatalogPage(listOf(ProviderHomeCard(title, "", null)), if (command.cursor == null) "next" else null)
        })
        host.dispatch(DesktopCommand.BrowseProvider("root"))
        withTimeout(5000) { host.state.first { (it.catalogPage as? PageState.Ready)?.items?.size == 1 } }
        val key = host.snapshot.navigationEntry.scrollKey
        host.dispatch(DesktopCommand.BrowseProvider("root", cursor = "next"))
        withTimeout(5000) { host.state.first { (it.catalogPage as? PageState.Ready)?.items?.size == 2 } }
        assertEquals(key, host.snapshot.navigationEntry.scrollKey)
        host.dispatch(DesktopCommand.OpenAlbumDetail("album"))
        host.dispatch(DesktopCommand.NavigateBack)
        assertEquals(listOf("First page", "Second page"), (host.snapshot.catalogPage as PageState.Ready).items.map { it.title })
        assertEquals("next", host.snapshot.catalogRequest.cursor)
        assertEquals(2, calls.get())
        host.dispatch(DesktopCommand.NavigateBack)
        assertEquals(WorkspaceRoute.Home, host.snapshot.currentRoute)
        host.dispatch(DesktopCommand.NavigateForward)
        assertEquals(key, host.snapshot.navigationEntry.scrollKey)
        assertEquals(2, (host.snapshot.catalogPage as PageState.Ready).items.size)
        assertEquals(2, calls.get())
        host.dispatch(DesktopCommand.OpenAlbumDetail("album"))
        host.accounts.signOut()
        host.dispatch(DesktopCommand.NavigateBack)
        withTimeout(5000) { host.state.first { (it.catalogPage as? PageState.Ready)?.items?.size == 1 } }
        assertEquals(3, calls.get(), "a different account generation must reload instead of showing retained provider data")
    }

    @Test
    fun redesignRoutesCommandsOriginSectionAndDiscoverRedirectWork() {
        val host = hosts.create()
        // G7: SetRoute(Discover) redirects to Search.
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Discover))
        assertEquals(WorkspaceRoute.Search, host.snapshot.currentRoute)
        assertEquals(RailSection.Search, railSectionFor(host.snapshot.navigationEntry))

        // Deeper page opened from Search keeps Search lit as origin.
        host.dispatch(DesktopCommand.OpenAlbumDetail("album-from-search"))
        assertEquals(WorkspaceRoute.AlbumDetail, host.snapshot.currentRoute)
        assertEquals(RailSection.Search, railSectionFor(host.snapshot.navigationEntry))

        // OpenCharts, OpenBrowse, OpenSeeAll inherit / carry arguments.
        host.dispatch(DesktopCommand.OpenCharts("IN"))
        assertEquals(WorkspaceRoute.Charts, host.snapshot.currentRoute)
        assertEquals("IN", host.snapshot.navigationEntry.args.countryCode)
        assertEquals(RailSection.Search, railSectionFor(host.snapshot.navigationEntry))

        host.dispatch(DesktopCommand.OpenBrowse("FEmusic_moods_and_genres", params = "chill", title = "Chill", kind = "mood"))
        assertEquals(WorkspaceRoute.Browse, host.snapshot.currentRoute)
        assertEquals("Chill", host.snapshot.navigationEntry.args.browseTitle)
        assertEquals("mood", host.snapshot.navigationEntry.args.browseKind)

        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home))
        host.dispatch(DesktopCommand.OpenSeeAll(title = "Albums for you", source = "Home", browseId = "FEmusic_albums", kind = "albums"))
        assertEquals(WorkspaceRoute.SeeAll, host.snapshot.currentRoute)
        assertEquals("Home", host.snapshot.navigationEntry.args.shelfSource)
        assertEquals(RailSection.Home, railSectionFor(host.snapshot.navigationEntry))

        // Library sub-pages keep Library lit.
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))
        host.dispatch(DesktopCommand.OpenThisPc)
        assertEquals(WorkspaceRoute.ThisPc, host.snapshot.currentRoute)
        assertEquals(RailSection.Library, railSectionFor(host.snapshot.navigationEntry))

        host.dispatch(DesktopCommand.OpenHistory("local"))
        assertEquals(WorkspaceRoute.History, host.snapshot.currentRoute)
        assertEquals("local", host.snapshot.navigationEntry.args.historyScope)
        assertEquals(RailSection.Library, railSectionFor(host.snapshot.navigationEntry))

        // Neutral routes (Settings, WifiSync, Account) light no rail tab.
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings))
        assertNull(railSectionFor(host.snapshot.navigationEntry))
        host.dispatch(DesktopCommand.OpenWifiSync)
        assertEquals(WorkspaceRoute.WifiSync, host.snapshot.currentRoute)
        assertNull(railSectionFor(host.snapshot.navigationEntry))

        // Video player route opens via command.
        host.dispatch(DesktopCommand.OpenVideoPlayer)
        assertEquals(WorkspaceRoute.VideoPlayer, host.snapshot.currentRoute)
    }

    @Test
    fun settingsSectionTilesUpdateTheCurrentEntryWithoutPushing() {
        val host = hosts.create()
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings))
        val settings = host.snapshot.navigationEntry
        host.dispatch(DesktopCommand.SetSettingsSection(SettingsSection.Downloads))
        host.dispatch(DesktopCommand.SetSettingsSection(SettingsSection.WifiSync))
        val shown = host.snapshot.navigationEntry
        assertEquals(WorkspaceRoute.Settings, shown.route)
        assertEquals(SettingsSection.WifiSync, shown.args.settingsSection)
        assertEquals(settings.scrollKey, shown.scrollKey, "the same entry, so the page keeps its scroll")
        assertFalse(host.snapshot.canNavigateForward)
        host.dispatch(DesktopCommand.NavigateBack)
        assertEquals(WorkspaceRoute.Library, host.snapshot.currentRoute, "one Back leaves Settings, not one per tile")
    }

    @Test
    fun theShellBackIsNotDrawnOnSignInSoItCannotCancelASignIn() {
        assertFalse(WorkspaceRoute.SignIn in BACK_BUTTON_ROUTES)
        assertTrue(WorkspaceRoute.Discover in BACK_BUTTON_ROUTES)
    }
}
