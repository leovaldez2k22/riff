package com.musicglass.personal

import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 0.46.0 item 8: the Library as a field and as a list. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class LibraryPageTest {
    @get:Rule val compose = createComposeRule()
    private fun card(name: String, kind: CatalogKind, id: String = name) = ProviderHomeCard(name, "by $name", null, browseId = id, kind = kind)
    private fun albums(range: IntRange) = range.map { card("Album $it", CatalogKind.Album, "MPREb_$it") }
    private val liked = card("Liked songs", CatalogKind.Playlist, LIKED_MUSIC); private val phone = card("On this phone", CatalogKind.Playlist, PHONE_PLAYLISTS)
    private val sent = ProviderHomeCard("Liked Music", "Auto playlist • 2,117 songs", null, browseId = LIKED_MUSIC, kind = CatalogKind.Playlist)
    private fun keys(v: LibraryView) = v.cards.map { it.key() }

    // ---- what is shown

    @Test fun likedSongsStandsOnceWhetherYouTubeSendsItOrNotAndFirstAmongPlaylists() {
        val mix = card("Mix", CatalogKind.Playlist, "VLPLmix")
        for (kind in listOf("All", "Playlists")) {
            val with = libraryView(kind, listOf(mix, sent), true, null, liked, null, emptyList()); val without = libraryView(kind, listOf(mix), true, null, liked, null, emptyList())
            val want = if (kind == "All") listOf("VLPLmix", LIKED_MUSIC) else listOf(LIKED_MUSIC, "VLPLmix")
            assertEquals(want, keys(with)); assertEquals(want, keys(without))
            val it = with.cards.first { c -> c.browseId == LIKED_MUSIC }; assertEquals("Liked songs", it.title); assertEquals("its count is YouTube's", "Auto playlist • 2,117 songs", it.subtitle)
        }
        assertEquals("only there", listOf("MPREb_1"), keys(libraryView("Albums", albums(1..1), true, null, liked, null, emptyList())))
        assertEquals(listOf(LIKED_MUSIC, PHONE_PLAYLISTS, "VLPLmix"), keys(libraryView("Playlists", listOf(sent, mix), true, listOf(sent, mix), liked, phone, emptyList())))
    }

    @Test fun aDeletedPlaylistGoesAndANewOneComesWithoutUpsettingTheOrder() {
        val old = card("Old", CatalogKind.Playlist, "VLold"); val kept = card("Kept", CatalogKind.Playlist, "VLkept"); val new = card("New", CatalogKind.Playlist, "VLnew")
        val loaded = albums(1..1) + old + albums(2..2) + kept
        assertEquals(listOf("MPREb_1", "MPREb_2", "VLkept", "VLnew"), keys(libraryView("All", loaded, true, listOf(new, kept), null, null, emptyList())))
        assertEquals("more is to come, perhaps with it", listOf("MPREb_1", "MPREb_2", "VLkept"), keys(libraryView("All", loaded, false, listOf(new, kept), null, null, emptyList())))
        assertEquals(listOf("VLnew", "VLkept"), keys(libraryView("Playlists", listOf(old, kept), true, listOf(new, kept), null, null, emptyList())))
    }

    @Test fun songsOnlyOnThePhoneFollowAndAreMarkedOnce() {
        val a = ProviderTrack("aaaaaaaaaaa", "A", "X"); val b = ProviderTrack("bbbbbbbbbbb", "B", "Y")
        val v = libraryView("Favorites", listOf(a.homeCard()), true, null, liked, null, listOf(a, b, b))
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), keys(v)); assertEquals(setOf("bbbbbbbbbbb"), v.onPhone)
    }

    @Test fun aToZLeavesOutArticlesAndSearchLooksAtBothLines() {
        val cards = listOf("The Beatles", "ABBA", "A Perfect Circle", "Zappa", "An Horse", "björk", "A", "The").map { card(it, CatalogKind.Artist) }
        assertEquals(listOf("A", "ABBA", "The Beatles", "björk", "An Horse", "A Perfect Circle", "The", "Zappa"), libraryRows(cards, "", true).map { it.title })
        assertEquals(cards, libraryRows(cards, "", false))
        assertEquals(listOf("björk"), libraryRows(cards, "bjork", false).map { it.title }); assertEquals(listOf("Zappa"), libraryRows(cards, "by zap", true).map { it.title })
    }

    @Test fun everyPageIsFetchedOnceAndAFailedOneStopsAndGoesOn() = runBlocking {
        val asked = mutableListOf<String?>(); var broken = true
        val source = LibraryItems(0) { _, t -> asked += t; if (t == "3" && broken) Result.failure(IllegalStateException("No")) else { val n = t?.toInt() ?: 1
            Result.success(CatalogPage(albums((n - 1) * 100 + 1..n * 100), if (n < 20) "${n + 1}" else null)) } }["Albums"]
        source.refresh(); source.fill()
        assertEquals(200, source.cards!!.size); assertEquals("No", source.moreProblem); assertFalse(source.filling)
        broken = false; source.more(); source.fill()
        assertEquals(2000, source.cards!!.size); assertNull(source.next); assertEquals(21, asked.size)
        // Coming back asks for the first page only; the rest stays.
        source.refresh(); assertEquals(2000, source.cards!!.size); assertEquals(22, asked.size)
    }

    // ---- the page

    private val did = mutableListOf<String>()
    private lateinit var items: LibraryItems
    private var kind by mutableStateOf("All")
    private val stands = HashMap<String, String>()
    private fun show(list: Boolean, signedIn: Boolean = true, local: List<ProviderTrack> = emptyList(), load: suspend (String, String?) -> Result<CatalogPage>) {
        items = LibraryItems(0, load)
        compose.setContent {
            var retry by remember { mutableIntStateOf(0) }
            val source = items[kind]
            LaunchedEffect(source, retry) { if (signedIn) source.refresh() }
            val view = remember(kind, source.cards, source.next) { libraryView(kind, source.cards.orEmpty(), source.next == null, null, if (source.cards != null) liked else null, null, local) }
            LibraryPage(kind, view, source, stands, signedIn, 0.dp, "", "", false, null, initialList = list, shortcuts = { LibraryShortcutRow("7 songs", "Allow access", "1 h 34 m") { did += "$it" } }, onList = { did += "list $it" },
                onKind = { kind = it }, onOpen = { did += "open ${it.title}" }, onPlay = { did += "play ${it.title}" }, onShuffle = { did += "shuffle" }, onNewPlaylist = { did += "new" }, onHistory = { did += "history" }, onSearch = { did += "search" },
                onSignIn = { did += "sign in" }) { retry++ }
        }
        compose.waitForIdle()
    }
    private fun title() = compose.onNodeWithTag("drift_title", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].first().text
    private val library: suspend (String, String?) -> Result<CatalogPage> = { k, t -> when {
        k == "All" && t == null -> Result.success(CatalogPage(albums(1..30) + card("ABBA", CatalogKind.Artist, "UCabba"), "two"))
        k == "All" -> Result.success(CatalogPage(albums(25..60)))
        k == "Artists" -> Result.success(CatalogPage(listOf(card("ABBA", CatalogKind.Artist, "UCabba"), card("Björk", CatalogKind.Artist, "UCbjork"))))
        else -> Result.success(CatalogPage(emptyList())) } }

    @Test fun theFieldGathersEachKindAndStandsWhereItWasLeft() {
        show(false, load = library)
        assertEquals("Album 1", title())
        compose.onNodeWithTag("library_filter_artists").performClick(); compose.waitForIdle()
        assertEquals("ABBA", title())
        compose.onNodeWithTag("drift_field").performSemanticsAction(SemanticsActions.OnClick); assertEquals("open ABBA", did.last())
        compose.onNodeWithTag("drift_play").performClick(); assertEquals("play ABBA", did.last())
        compose.onNodeWithTag("library_filter_albums").performClick(); compose.waitForIdle()
        compose.onNodeWithTag("content_empty").assertExists(); compose.onNodeWithTag("library_search").performClick(); assertEquals("search", did.last())
        compose.onNodeWithTag("library_filter_all").performClick(); compose.waitForIdle(); assertEquals("Album 1", title())
    }

    @Test fun comingBackTheFieldStandsOnTheItemOpenedLast() {
        stands["All"] = "MPREb_12"
        show(false, load = library); assertEquals("Album 12", title())
    }

    @Test fun theListFindsSortsPlaysAndLoadsTheRest() {
        show(true, load = library)
        compose.onNodeWithText("Album 1").assertIsDisplayed()
        compose.onNodeWithTag("library_find").performTextInput("album 55"); compose.waitForIdle()
        compose.onNodeWithText("Album 55").assertIsDisplayed()
        compose.onAllNodesWithTag("library_play").onFirst().performClick(); assertEquals("play Album 55", did.last())
        compose.onNodeWithText("Album 55").performClick(); assertEquals("open Album 55", did.last())
        compose.onNodeWithTag("library_find").performTextInput("xyz"); compose.waitForIdle(); compose.onNodeWithTag("library_none").assertExists()
        compose.onNodeWithTag("library_find_clear").performClick(); compose.onNodeWithTag("library_order").performClick(); compose.waitForIdle()
        compose.onNodeWithText("ABBA").assertIsDisplayed()
        compose.onNodeWithTag("library_view").performClick(); compose.waitForIdle(); assertEquals("list false", did.last()); compose.onNodeWithTag("drift_field").assertExists()
    }

    @Test fun aFailedFirstPageTriesAgainAndAFailedSearchSaysThatPartIsMissing() {
        var broken = true
        show(true) { k, t -> if (broken && (t != null || k == "Albums")) Result.failure(IllegalStateException("Not now")) else library(k, t) }
        compose.onNodeWithTag("library_find").performTextInput("album 55"); compose.waitForIdle()
        compose.onNodeWithText("Part of your library could not be loaded").assertExists()
        broken = false; compose.onNodeWithTag("library_load_more").performClick(); compose.waitForIdle(); compose.onNodeWithText("Album 55").assertIsDisplayed()
        broken = true; compose.onNodeWithTag("library_filter_albums").performClick(); compose.waitForIdle()
        compose.onNodeWithTag("content_problem").assertExists(); broken = false
        compose.onNodeWithTag("content_problem_action").performClick(); compose.waitForIdle(); compose.onNodeWithTag("content_empty").assertExists()
    }

    @Test fun signedOutItShowsWhatIsOnThePhoneAndTheWayIn() {
        show(false, signedIn = false, local = listOf(ProviderTrack("aaaaaaaaaaa", "Kept", "Someone"))) { _, _ -> error("asks nothing") }
        assertEquals("Kept", title()); compose.onNodeWithTag("drift_line", useUnmergedTree = true).assertTextContains("Saved on this phone", substring = true)
        compose.onNodeWithTag("library_sign_in").performClick(); assertEquals("sign in", did.last())
        compose.onNodeWithTag("library_device").performClick(); assertEquals("${Route.DeviceAudio}", did.last())
    }

    @Test @Config(qualifiers = "w800dp-h360dp-land") fun onItsSideTheListHasTheHeadInIt() {
        show(false, load = library)
        compose.onNodeWithTag("library_view").assertDoesNotExist(); compose.onNodeWithTag("library_list").performScrollToNode(hasText("Album 4")); compose.onNodeWithText("Album 4").assertIsDisplayed()
    }

    @Test fun oneThingInTheLibrary() {
        show(false) { _, _ -> Result.success(CatalogPage(emptyList())) }
        assertEquals("Liked songs", title())
    }
}
