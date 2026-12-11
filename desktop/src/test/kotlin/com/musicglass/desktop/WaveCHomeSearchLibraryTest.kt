package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import com.musicglass.data.RecentSearchRepository
import com.musicglass.data.Scopes
import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.data.TrackSort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.yield
import org.junit.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Riff Desktop 0.50.0 Wave C (T6.5 / T6.6):
 * - Home's 0.50.0 header, mood tint, cover-tile moods, Quick picks pages and Forgotten favourites' reveal, with no
 *   Wrapped, Toybox, recap card, banner or story ring anywhere;
 * - Search's All-page pill index, Best Match "Also called …" versions, artist links and the rich recent-find store;
 * - Library's Drift field beside List/Table, Liked songs' deduplication and the 48 dp signed-out "All" pill.
 *
 * Everything is headless: [ImageComposeScene] and pure helpers only, no window, provider or audio.
 */
class WaveCHomeSearchLibraryTest {
    private class Rig(val scene: ImageComposeScene, val calls: MutableList<DesktopCommand> = mutableListOf()) {
        private var frame = 0L
        suspend fun settle(frames: Int = 24) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun texts(label: String) = nodes().filter { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
        }
        fun text(label: String) = texts(label).firstOrNull()
        fun described(label: String, role: Role? = null) = nodes().firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.toString() == label } &&
                (role == null || node.config.getOrNull(SemanticsProperties.Role) == role)
        }
        fun tagged(tag: String) = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
        /** Clicks through the semantics action, which is stable for pop-ups and lazy rows. */
        fun activate(node: SemanticsNode) {
            val action = node.config.getOrNull(SemanticsActions.OnClick)?.action ?: error("no onClick on ${node.config}")
            action()
        }
    }

    // --- T6.5: Home -----------------------------------------------------------------------------------------------

    private val moods = listOf(
        HomeMood("Chill", "FEmusic_moods_chill", null),
        HomeMood("Focus", "FEmusic_moods_focus", null))
    private fun song(index: Int, title: String = "Song $index") =
        ProviderHomeCard(title, "Artist $index", "https://example.invalid/cover$index.jpg",
            videoId = "vid${index.toString().padStart(8, '0')}")
    private fun album(index: Int, title: String = "Album $index") =
        ProviderHomeCard(title, "Artist $index", "https://example.invalid/cover$index.jpg",
            browseId = "MPRE$index", kind = CatalogKind.Album)
    private fun section(title: String, cards: List<ProviderHomeCard>) = ProviderHomeSection(title, cards)
    private fun homeState(shelves: List<ProviderHomeSection> = emptyList(), mood: HomeMood? = null,
        moods: List<HomeMood> = this.moods) =
        HomeScreenState(PageState.Ready(shelves), moods, mood, emptyList(), true, emptyList())

    private fun homeScene(ui: kotlinx.coroutines.CoroutineDispatcher, state: HomeScreenState,
        tint: ShellPageTint? = null, calls: MutableList<DesktopCommand> = mutableListOf()) =
        ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null, LocalShellPageTint provides tint) {
                    HomeStage(state, { calls += it }, null)
                }
            }
        }

    @Test fun homePutsItsTitleOverTheGreetingAndMoodsWithNoWrappedOrToybox() = withOffscreenUi { ui ->
        val state = homeState(shelves = listOf(section("Mixes for you", (1..6).map(::song)),
            section("Quick picks", (1..9).map(::song))))
        val scene = homeScene(ui, state)
        val rig = Rig(scene)
        try {
            rig.settle()
            val title = assertNotNull(rig.tagged("home_title"), "the Home title")
            val greeting = assertNotNull(rig.tagged("home_greeting"), "the greeting")
            val button = assertNotNull(rig.tagged("home_moods"), "the Moods button")
            assertTrue(title.boundsInRoot.bottom <= greeting.boundsInRoot.top + 1f,
                "Home sits above the greeting: ${title.boundsInRoot} / ${greeting.boundsInRoot}")
            assertTrue(greeting.boundsInRoot.top < button.boundsInRoot.bottom &&
                greeting.boundsInRoot.bottom > button.boundsInRoot.top, "Moods sits beside the greeting")
            val text = scene.renderedText()
            for (word in listOf("Wrapped", "Toybox", "Your year", "recap", "story ring", "banner")) {
                assertFalse(text.any { it.contains(word, ignoreCase = true) }, "no $word on Home: $text")
            }
            assertTrue(text.contains("Home") && text.contains("Moods"))
        } finally { scene.close() }
    }

    @Test fun anActiveMoodSharesItsToneWithTheShellAndNoMoodLeavesItDark() = withOffscreenUi { ui ->
        val tint = ShellPageTint()
        val mood = moods.first()
        val scene = homeScene(ui, homeState(shelves = listOf(section("Chill mix", listOf(song(1, "Levitating")))), mood = mood), tint)
        val rig = Rig(scene)
        try {
            rig.settle()
            assertNotNull(tint.color, "an active mood tints the shell from its cover")
        } finally { scene.close() }

        val dark = ShellPageTint()
        val plain = homeScene(ui, homeState(shelves = listOf(section("Quick picks", (1..4).map(::song)))), dark)
        val plainRig = Rig(plain)
        try {
            plainRig.settle()
            assertNull(dark.color, "the default Home leaves the shell to its Dark glow")
        } finally { plain.close() }
    }

    @Test fun theMoodsSheetShowsCoverTilesAndPicksOne() = withOffscreenUi { ui ->
        val calls = mutableListOf<DesktopCommand>()
        val scene = homeScene(ui, homeState(shelves = listOf(section("Chill mix", listOf(song(1))))), calls = calls)
        val rig = Rig(scene, calls)
        try {
            rig.settle()
            rig.activate(assertNotNull(rig.tagged("home_moods"), "the Moods button"))
            rig.settle()
            assertNotNull(rig.text("What mood?"), "the cover-tile sheet is open: ${scene.renderedText()}")
            val chill = assertNotNull(rig.tagged("home_mood:Chill"), "Chill's cover tile")
            assertNotNull(rig.tagged("home_mood:Focus"), "Focus's cover tile")
            assertEquals("Chill", chill.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().firstOrNull()?.let {
                it.substringBefore(",")
            })
            rig.activate(chill)
            rig.settle()
            assertTrue(calls.any { it is DesktopCommand.SelectHomeMood && it.mood?.title == "Chill" }, "picking Chill: $calls")
        } finally { scene.close() }
    }

    @Test fun theMoodsSheetDrawsKnownMoodCoversAsTiles() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(900, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null) {
                    HomeMoodsSheet(moods, null, mapOf("Chill" to "https://example.invalid/chill.jpg"), onPick = {}, onDismiss = {})
                }
            }
        }
        val rig = Rig(scene)
        try {
            rig.settle()
            assertNotNull(rig.tagged("home_mood:Chill"), "the Chill tile: ${scene.renderedText()}")
            assertNotNull(rig.tagged("home_mood_cover:Chill"), "the mood's own cover is drawn on its tile")
            assertNull(rig.tagged("home_mood_cover:Focus"), "no cover is invented for a mood that has none")
        } finally { scene.close() }
    }

    @Test fun quickPicksGroupInPagesOfFourRowsWithPlayAll() = withOffscreenUi { ui ->
        val picks = (1..9).map(::song)
        assertEquals(listOf(4, 4, 1), homePickColumns(picks).map { it.size })
        assertTrue(isPicksShelf(section("Quick picks", picks)))
        assertFalse(isPicksShelf(section("Albums for you", picks)))
        // The phone's shelf order puts the mixes, picks, forgotten favourites and albums first.
        val ordered = homeOrderedShelves(listOf(section("Discovery", picks), section("Albums for you", picks),
            section("Forgotten favourites", picks), section("Quick picks", picks), section("Mixes for you", picks)))
        assertEquals(listOf("Mixes for you", "Quick picks", "Forgotten favourites", "Albums for you", "Discovery"),
            ordered.map { it.title })

        val calls = mutableListOf<DesktopCommand>()
        // Listen again fills the speed dial (27 songs), so Quick picks keeps its own nine.
        val state = homeState(shelves = listOf(section("Listen again", (100 until 127).map(::song)),
            section("Quick picks", picks)))
        val scene = homeScene(ui, state, calls = calls)
        val rig = Rig(scene, calls)
        try {
            rig.settle()
            assertEquals(3, rig.nodes().count { it.config.getOrNull(SemanticsProperties.TestTag) == "pick_column" },
                "nine songs make columns of 4, 4 and 1: ${scene.renderedText()}")
            assertNotNull(rig.text("Play all"), "Quick picks carries Play all")
            rig.activate(assertNotNull(rig.described("Play all of Quick picks"), "the Play all pill"))
            rig.settle()
            assertTrue(calls.any { it is DesktopCommand.PlayCollection && it.tracks.size == 9 }, "Play all plays every pick: $calls")
        } finally { scene.close() }
    }

    @Test fun forgottenFavouritesStayMutedUntilThePageReachesThem() = withOffscreenUi { ui ->
        assertFalse(forgottenMuted(true))
        assertTrue(forgottenMuted(false))
        assertTrue(shelfReachedAt(10, 800), "an item at the top of the viewport is looked at")
        assertFalse(shelfReachedAt(600, 800), "an item below 49 % is not yet looked at")

        val forgottenFirst = homeScene(ui, homeState(shelves = listOf(section("Forgotten favourites", (1..4).map(::album)))))
        val shown = Rig(forgottenFirst)
        try {
            shown.settle()
            val shelf = assertNotNull(shown.tagged("home_forgotten"), "the Forgotten favourites shelf")
            assertEquals("shown", shelf.config.getOrNull(SemanticsProperties.StateDescription))
        } finally { forgottenFirst.close() }

        // A taller Mixes fan-card band (410 dp) above it pushes Forgotten favourites (~664 dp) below the 49 % line (392 dp) of an 800 dp window.
        val below = ImageComposeScene(1200, 800, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null) {
                    HomeStage(homeState(shelves = listOf(section("Mixes for you", (1..12).map(::album)),
                        section("Forgotten favourites", (1..4).map(::album)))), {}, null)
                }
            }
        }
        val muted = Rig(below)
        try {
            muted.settle()
            val shelf = assertNotNull(muted.tagged("home_forgotten"), "the shelf is composed below the fold")
            assertEquals("muted", shelf.config.getOrNull(SemanticsProperties.StateDescription), "still grey until reached")
        } finally { below.close() }
    }

    // --- T6.6: Search ---------------------------------------------------------------------------------------------

    @Test fun theSearchLandingShowsRichRecentFindsFromTheStore() { withOffscreenUi { ui ->
        val directory = Files.createTempDirectory("riff-wave-c-finds").toFile()
        try {
            SqliteLibraryRepository(directory).use { store ->
                val repository = RecentSearchRepository(store)
                repository.record(searchRecentRecord(Scopes.GUEST, "levitating",
                    ProviderHomeCard("Levitating", "Dua Lipa", "https://example.invalid/levitating.jpg",
                        videoId = "aaaaaaaaaaa", kind = CatalogKind.Song)))
                val state = SearchScreenState("", DesktopCatalog(), SearchSuggestions(), emptyList(), null, null, emptyList())
                val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
                    RiffTheme(true) {
                        CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                            LocalArtworkRepository provides null, LocalRecentSearches provides repository) {
                            SearchPage(state, {})
                        }
                    }
                }
                val rig = Rig(scene)
                try {
                    var found = false
                    repeat(60) {
                        if (!found) { rig.settle(4); found = scene.renderedText().contains("Recent finds") }
                    }
                    assertTrue(found, "the stored find reaches the landing: ${scene.renderedText()}")
                    assertNotNull(rig.tagged("recent_find:Levitating"), "the find is a cover card")
                } finally { scene.close() }
            }
        } finally { directory.deleteRecursively() }
    } }

    @Test fun aPillFindsItsShelfHeadingInTheAllPage() {
        val blocks = listOf("Artists", "Albums", "Playlists")
        assertEquals(1, searchShelfItemIndex(top = true, alsoCalled = false, songs = true, blocks = blocks, target = "Songs"))
        assertEquals(2, searchShelfItemIndex(top = true, alsoCalled = false, songs = true, blocks = blocks, target = "Artists"))
        assertEquals(3, searchShelfItemIndex(top = true, alsoCalled = false, songs = true, blocks = blocks, target = "Albums"))
        assertEquals(4, searchShelfItemIndex(top = true, alsoCalled = false, songs = true, blocks = blocks, target = "Playlists"))
        assertEquals(3, searchShelfItemIndex(top = true, alsoCalled = true, songs = true, blocks = blocks, target = "Albums"))
        assertEquals(3, searchShelfItemIndex(top = false, alsoCalled = false, songs = true, blocks = blocks, target = "Albums"))
        assertNull(searchShelfItemIndex(top = true, alsoCalled = false, songs = true, blocks = blocks, target = "Videos"),
            "a kind with no All shelf falls back to narrowing the page")

        val cards = listOf(
            ProviderHomeCard("Night Visions", "Imagine Dragons", null, browseId = "MPREb_nv", kind = CatalogKind.Album),
            ProviderHomeCard("Imagine Dragons", "Artist", null, browseId = "UC_art", kind = CatalogKind.Artist),
            ProviderHomeCard("Smoke", "Imagine Dragons", null, browseId = "VL_smoke", kind = CatalogKind.Playlist))
        assertEquals(listOf("Artists", "Albums", "Playlists"), searchShelfBlocks(cards, top = null).map { it.label })
    }

    @Test fun theBestMatchCallsOutSameNameVersions() {
        val top = ProviderHomeCard("Levitating", "Dua Lipa", null, videoId = "aaaaaaaaaaa", durationMs = 203_000)
        val live = top.copy(title = "Levitating (Live)", videoId = "bbbbbbbbbbb")
        val remaster = top.copy(title = "Levitating - Remastered", videoId = "ccccccccccc")
        val unrelated = top.copy(title = "Don't Start Now", videoId = "ddddddddddd")
        assertEquals(listOf("Levitating (Live)", "Levitating - Remastered"),
            alsoCalled(top, listOf(top, live, remaster, unrelated)).map { it.title })
        assertTrue(alsoCalled(null, listOf(live)).isEmpty(), "no best match, nothing to disambiguate")

        withOffscreenUi { ui ->
            val state = SearchScreenState("levitating", DesktopCatalog(), SearchSuggestions(), emptyList(), null, top,
                listOf(top, live, remaster, unrelated))
            val real = ImageComposeScene(1200, 900, Density(1f), ui) {
                RiffTheme(true) {
                    CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                        LocalArtworkRepository provides null) {
                        SearchStage(state, {})
                    }
                }
            }
            val rig = Rig(real)
            try {
                rig.settle()
                val line = assertNotNull(rig.tagged("search_also_called"), "the Also called heading: ${real.renderedText()}")
                assertTrue(rig.texts("Levitating (Live)").isNotEmpty(), "the other version is listed")
                assertTrue(line.boundsInRoot.top >= 0f)
            } finally { real.close() }
        }
    }

    @Test fun clickingAnArtistNameOpensTheArtistPage() = withOffscreenUi { ui ->
        val calls = mutableListOf<DesktopCommand>()
        val song = ProviderHomeCard("Levitating", "Dua Lipa", null, videoId = "aaaaaaaaaaa",
            kind = CatalogKind.Song, artistId = "UC-dua")
        val state = SearchScreenState("dua", DesktopCatalog(), SearchSuggestions(), emptyList(), null, song, listOf(song))
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null) {
                    SearchStage(state, { calls += it })
                }
            }
        }
        val rig = Rig(scene, calls)
        try {
            rig.settle()
            val link = assertNotNull(rig.described("Open Dua Lipa"), "every artist name is a button: ${scene.renderedText()}")
            rig.activate(link)
            rig.settle()
            assertTrue(calls.any { it is DesktopCommand.OpenArtistDetail && it.artistId == "UC-dua" },
                "the artist name opens ArtistPage: $calls")
        } finally { scene.close() }

        // A name without an id still leads somewhere: Search asks for the artist.
        val fallback = mutableListOf<DesktopCommand>()
        openSearchArtist("Dua Lipa", null, { fallback += it })
        assertTrue(fallback.any { it is DesktopCommand.SubmitSearch && it.query == "Dua Lipa" }, "$fallback")
    }

    @Test fun richRecentFindsRoundTripThroughSqliteAndKeepThirtyPerScope() {
        val directory = Files.createTempDirectory("riff-wave-c-recents").toFile()
        try {
            SqliteLibraryRepository(directory).use { store ->
                val repository = RecentSearchRepository(store)
                val cards = (0 until 31).map { index ->
                    ProviderHomeCard("Song $index", "Artist $index", "https://example.invalid/$index.jpg",
                        videoId = "vid${index.toString().padStart(8, '0')}", kind = CatalogKind.Song, artistId = "UC-artist")
                }
                cards.forEachIndexed { index, card ->
                    repository.record(searchRecentRecord(Scopes.LOCAL, "query $index", card, now = 1_000L + index))
                }
                val stored = repository.list(Scopes.LOCAL)
                assertEquals(RecentSearchRepository.MAX_PER_SCOPE, stored.size, "the newest thirty stay")
                assertTrue(stored.none { it.title == "Song 0" }, "the oldest find was dropped")
                val newest = stored.first()
                assertEquals("Song 30", newest.title)
                assertEquals("https://example.invalid/30.jpg", newest.artworkUrl)
                assertTrue(newest.queryKey.contains("|Song|vid00000030"), newest.queryKey)
                val card = assertNotNull(searchRecentCard(newest), "the row rebuilds the card it came from")
                assertEquals("Song 30", card.title)
                assertEquals(CatalogKind.Song, card.kind)
                assertEquals("vid00000030", card.videoId)
                assertEquals("https://example.invalid/30.jpg", card.artworkUrl)

                repository.record(searchRecentRecord(Scopes.GUEST, "other", cards.first(), now = 9_000))
                assertEquals(RecentSearchRepository.MAX_PER_SCOPE, repository.list(Scopes.LOCAL).size)
                assertEquals(1, repository.list(Scopes.GUEST).size, "scopes stay apart")
                repository.remove(Scopes.LOCAL, newest.queryKey)
                assertEquals(29, repository.list(Scopes.LOCAL).size)
                repository.clear(Scopes.LOCAL)
                assertTrue(repository.list(Scopes.LOCAL).isEmpty())
            }
        } finally { directory.deleteRecursively() }
    }

    // --- T6.6: Library --------------------------------------------------------------------------------------------

    private val table = object : LibraryPageSource {
        override val revisions = MutableStateFlow(0L)
        override fun identities(sort: TrackSort, descending: Boolean) = FixtureTracks.all.map { it.id }
        override fun page(sort: TrackSort, descending: Boolean, offset: Int, limit: Int) =
            FixtureTracks.all.drop(offset).take(limit).map { LibraryTableRecord(it, 0L) }
        override fun tracks(ids: List<String>) = FixtureTracks.all.filter { it.id in ids }
    }
    private val libraryCatalog = DesktopCatalog(FixtureTracks.all, emptyList(),
        listOf(PlaylistItem("pl-one", "Morning mix", "A local playlist", RiffColors.pink, FixtureTracks.all)))
    private fun libraryState(account: AccountLibraryView = AccountLibraryView(), available: Boolean = account.owner != null) =
        LibraryScreenState(libraryCatalog, emptyList(), null, table, null, account, available)

    @Test fun libraryOffersDriftFieldAndListSwitch() { withOffscreenUi { ui ->
        assertEquals(listOf(LibraryViewMode.List, LibraryViewMode.Table, LibraryViewMode.Drift), libraryViewModes(true))
        assertEquals(listOf(LibraryViewMode.List, LibraryViewMode.Drift), libraryViewModes(false))

        val played = mutableListOf<Any>()
        val scene = ImageComposeScene(1280, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null) {
                    // Owner, 11 December 2026: the Library holds albums, artists and playlists; an album's cover plays it.
                    LibraryStage(libraryState(), { if (it is DesktopCommand.PlayCollection) played += it }, onPlayTrack = { played += it }, modifier = Modifier.fillMaxSize(), initialTab = "Albums")
                }
            }
        }
        val rig = Rig(scene)
        try {
            rig.settle()
            assertNotNull(rig.tagged("library_view_field"), "Field switch button stays")
            assertNotNull(rig.tagged("library_view_list"), "List switch button stays")
            val field = assertNotNull(rig.tagged("drift_field"), "Library opens in widened DriftField: ${scene.renderedText()}")
            rig.activate(field)
            rig.settle()
            assertTrue(played.isNotEmpty(), "the front cover plays: $played")
            rig.activate(assertNotNull(rig.tagged("library_view_list"), "List switch"))
            rig.settle()
            assertNotNull(rig.tagged("library_list"), "List view opens cleanly")
        } finally { scene.close() }
    } }

    @Test fun likedSongsAreDeduplicatedAndTheLikedPlaylistIsNotRepeated() = withOffscreenUi { ui ->
        val owner = "account_" + "a".repeat(64)
        val song = ProviderHomeCard("Cinnamon Girl", "Lana Del Rey", null, videoId = "aaaaaaaaaaa", kind = CatalogKind.Song)
        val account = AccountLibraryView(owner = owner, pages = mapOf(
            AccountLibraryKind.Favorites to PageState.Ready(listOf(song, song.copy(subtitle = "Lana Del Rey")))),
            connected = true)
        assertEquals(1, deduplicatedLikedSongs(account).size, "the provider's repeat holds once")
        assertEquals(listOf("VL1"), libraryPlaylistTiles(listOf(
            LibraryTile("VLLM", "Liked songs", "", null), LibraryTile("VL1", "Mix", "", null))).map { it.key })

        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null) {
                    LibraryStage(libraryState(account), {}, onPlayTrack = {}, modifier = Modifier.fillMaxSize(), initialTab = "Liked songs")
                }
            }
        }
        val rig = Rig(scene)
        try {
            rig.settle()
            assertEquals(1, rig.texts("Cinnamon Girl").size, "Liked songs lists it once: ${scene.renderedText()}")
        } finally { scene.close() }
    }

    @Test fun theSignedOutAllPillIsWideEnoughAndInOrder() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(1280, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null) {
                    LibraryStage(libraryState(AccountLibraryView(), available = false), {}, onPlayTrack = {},
                        modifier = Modifier.fillMaxSize())
                }
            }
        }
        val rig = Rig(scene)
        try {
            rig.settle()
            val pills = libraryChips.map { label ->
                label to assertNotNull(rig.described(label, Role.Tab), "the $label pill: ${scene.renderedText()}")
            }
            pills.forEach { (label, node) ->
                assertTrue(node.boundsInRoot.width >= 47f, "$label is wide enough to hit: ${node.boundsInRoot}")
                assertTrue(node.boundsInRoot.height >= 39f, "$label is a 40 dp pill tall: ${node.boundsInRoot}")
            }
            val all = pills.first { it.first == "All" }.second
            val albums = pills.first { it.first == "Albums" }.second
            assertTrue(albums.boundsInRoot.center.x - all.boundsInRoot.center.x >= 48f,
                "All and Albums keep clean separation: ${all.boundsInRoot} / ${albums.boundsInRoot}")
            assertTrue(pills.zipWithNext().all { (a, b) -> a.second.boundsInRoot.left < b.second.boundsInRoot.left },
                "the chips keep the locked order")
        } finally { scene.close() }
    }
}
