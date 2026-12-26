package com.musicglass.personal

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performTextInput
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 0.46.0, item 10: what shares a name, the order of the page, the recent finds with their pictures, and the page itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class SearchPageTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    @After fun close() { world?.close() }
    private fun song(title: String, artist: String, id: String, album: String = "", video: Boolean = false) = ProviderHomeCard(title, artist, null, videoId = id.padEnd(11, '0'), album = album, musicVideo = video)
    private fun card(title: String, kind: CatalogKind, id: String) = ProviderHomeCard(title, "", null, browseId = id, kind = kind)

    // ---- names

    @Test fun aNameIsComparedWithoutItsVersion() {
        listOf("Hello", "hello", "Hello (Live at the Royal Albert Hall)", "Hello [Remastered]", "Hello - 2011 Remaster", "Hélló!", "HELLO (feat. Someone)", "Hello（ライブ）").forEach { assertEquals(it, "hello", nameKey(it)) }
        listOf("Hello Hello", "Hello It's Me", "Othello").forEach { assertNotEquals(it, "hello", nameKey(it)) }
        assertEquals("stay", nameKey("Stay (with Justin Bieber)")); assertEquals(nameKey("STAY"), nameKey("Stay"))
        assertEquals("A hyphen inside a word is no dash", "anti hero", nameKey("Anti-Hero"))
        assertEquals("(I Can't Get No) Satisfaction", bareName("(I Can't Get No) Satisfaction"))
    }
    @Test fun otherScriptsKeepTheirLetters() {
        assertEquals(nameKey("夜に駆ける"), nameKey("夜に駆ける (Live)")); assertNotEquals("A voiced sign is another letter", nameKey("かき"), nameKey("がき"))
        assertEquals("привет", nameKey("Привет!")); assertNotEquals(nameKey("사랑"), nameKey("사람")); assertNotEquals(nameKey("!!!"), nameKey("???"))
    }
    @Test fun theVersionIsWhatTheNameLeavesOut() {
        assertEquals("Live", versionOf("Hello (Live)")); assertEquals("2011 Remaster", versionOf("Hello - 2011 Remaster")); assertEquals("Remix", versionOf("Stay [Remix]"))
        assertNull(versionOf("Hello")); assertNull(versionOf("(I Can't Get No) Satisfaction"))
    }

    // ---- the order of the page

    @Test fun songsThatShareANameComeFirstOnceTwoArtistsDo() {
        val adele = song("Hello", "Adele", "a"); val richie = song("Hello", "Lionel Richie", "b", "Can't Slow Down"); val live = song("Hello (Live)", "Adele", "c"); val other = song("Hello Hello", "Elton John", "d")
        val album = card("Hello", CatalogKind.Album, "MPREb1"); val artist = card("Hello", CatalogKind.Artist, "UC1"); val video = song("Hello", "Adele", "e", video = true)
        val view = searchView(listOf(adele, album, live, richie, video, artist, other))
        assertEquals(adele, view.best); assertEquals(listOf(live, richie), view.sameName)
        assertEquals(listOf(SearchShelf.Songs, SearchShelf.Albums, SearchShelf.Artists, SearchShelf.Videos), view.shelves.map { it.first })
        assertEquals(listOf(other), view.shelves.first().second)
        val alone = searchView(listOf(adele, live, other))
        assertTrue("One artist's own versions are no confusion", alone.sameName.isEmpty()); assertEquals(listOf(live, other), alone.shelves.single().second)
        assertTrue("An artist shares no song's name", searchView(listOf(artist, adele, richie)).sameName.isEmpty())
        assertEquals(SearchView(null, emptyList(), emptyList()), searchView(emptyList()))
    }
    @Test fun theLineUnderASongNamesWhatTellsItApart() {
        assertEquals("Adele · 25", songLine(song("Hello", "Adele", "a", "25"))); assertEquals("The album that is the song itself is left out", "Dacla", songLine(song("Hello", "Dacla", "b", "Hello")))
        assertEquals("Live · 25", sameNameLine(song("Hello (Live)", "Adele", "c", "25")))
    }
    @Test fun aToZLeavesArticlesAndAccentsAside() =
        assertEquals(listOf("Abba", "The Beatles", "Élan", "Zoo"), searchByName(listOf("Zoo", "The Beatles", "Élan", "Abba").map { card(it, CatalogKind.Artist, "UC$it") }).map { it.title })
    @Test fun theTypedWordsStandOutInTheirLine() {
        val marked = markedWords("Ooh, the Corazón beats", "corazon BEATS")
        assertEquals("Corazón beats", marked.spanStyles.last().let { marked.text.substring(it.start, it.end) })
        assertEquals("Words found over two lines are left as they are", 1, markedWords("one / two", "nothing here").spanStyles.size)
    }

    // ---- recent finds

    private val prefs get() = context.getSharedPreferences("search_history", Context.MODE_PRIVATE)
    private fun fresh() = SearchHistory(context, Dispatchers.Unconfined)
    private val currents = ProviderHomeCard("Currents", "Album • Tame Impala", "https://lh3.googleusercontent.com/x=w544-h544", browseId = "MPREb_currents", kind = CatalogKind.Album, artistId = "UCtame")
    private val brat = card("Brat", CatalogKind.Album, "MPREb_brat")

    @Test fun whatWasOpenedIsKeptWithItsPictureAndItsText() = runBlocking {
        val searches = fresh(); searches.bind("owner-a")
        searches.record("tame", currents); searches.record("rainy day"); searches.record("brat", brat)
        assertEquals(listOf("brat", "rainy day", "tame"), searches.entries)
        val restarted = fresh(); restarted.bind("owner-a")
        assertEquals(listOf(SearchFind("brat", brat), SearchFind("tame", currents)), restarted.finds)
        restarted.bind("owner-b"); assertTrue("Another account's finds are its own", restarted.finds.isEmpty())
        assertEquals("What leaves the phone is the text alone", listOf("brat", "rainy day", "tame"), restarted.stored("owner-a"))
    }
    @Test fun aTextAndItsPictureGoTogether() = runBlocking {
        val searches = fresh(); searches.bind("owner-a")
        searches.record("tame", currents); searches.record("charli", brat); searches.record("charli", currents.copy(title = "Crash", browseId = "MPREb_crash"))
        searches.remove(searches.finds.first { it.card == brat })
        assertEquals("Its text led to something else as well", listOf("charli", "tame"), searches.entries)
        searches.remove(searches.finds.first { it.text == "charli" }); assertEquals(listOf("tame"), searches.entries)
        searches.record("second", brat)
        // Wi-Fi sync takes a text away, in any case.
        searches.removeStored("owner-a", "TAME"); assertEquals(listOf("second"), searches.finds.map { it.text })
        val restarted = fresh(); restarted.bind("owner-a"); assertEquals(listOf("second"), restarted.finds.map { it.text })
        restarted.remove("second"); assertTrue(restarted.finds.isEmpty())
        restarted.record("tame", currents); restarted.clear(); assertTrue(restarted.finds.isEmpty())
        val last = fresh(); last.bind("owner-a"); assertTrue(last.finds.isEmpty() && last.entries.isEmpty())
        last.record("tame", currents); last.clearOwner("owner-a"); assertFalse(prefs.contains("finds_owner-a"))
    }
    @Test fun searchesOfEarlierVersionsHaveNoPicture() = runBlocking {
        prefs.edit().putString("queries_owner-a", JSONArray(listOf("old one", "old two")).toString()).commit()
        val searches = fresh(); searches.bind("owner-a")
        assertEquals(listOf("old one", "old two"), searches.entries); assertTrue(searches.finds.isEmpty())
        assertTrue(readFinds("nonsense").isEmpty() && readFinds(null).isEmpty())
        assertEquals("One broken entry does not cost the rest", 1, readFinds("""[{"text":"x","kind":"Nothing","title":"y"},${writeFinds(listOf(SearchFind("a", brat))).removeSurrounding("[", "]")}]""").size)
    }
    @Test fun aThingFoundTwiceIsShownOnceAndAtMostThirty() {
        val many = (1..40).map { SearchFind("t$it", card("A$it", CatalogKind.Album, "MPREb$it")) }
        assertEquals(SEARCH_HISTORY_LIMIT, findsOf(many, many.map { it.text }).size)
        assertEquals(listOf(SearchFind("new", brat)), findsOf(listOf(SearchFind("new", brat), SearchFind("old", brat)), listOf("new", "old")))
    }

    // ---- the page

    private val player = RecordingGateway()
    private fun page(model: ShellModel, route: (ProviderWorld.Call) -> ProviderWorld.Reply): ProviderWorld {
        val w = ProviderWorld(context).also { world = it }; w.route = route
        compose.setContent { CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) { RiffTheme { CatalogSearchScreen(model, 0.dp, player.gateway, w.provider) {} } } }
        return w
    }

    @Test fun everythingIsFoundByKindAndSeeAllAsksForThatKind() {
        val model = ShellModel().apply { searchQuery = "fixture" }
        val w = page(model) { reply(if (it.field("params") == null) "search-mixed.json" else "search-albums.json") }
        compose.awaitTag("search_top_result")
        compose.onNodeWithTag("search_play").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("search_list").performScrollToNode(hasText("Albums"))
        compose.onNode(hasTestTag("see_all") and hasAnySibling(hasText("Albums"))).performClick()
        compose.waitUntil(5_000) { model.searchFilter == "Albums" && compose.count("search_sort") == 1 }
        assertTrue(w.calls.last { it.endpoint == "search" }.field("params") != null)
        // One kind is laid out a row of tiles per list item (not every tile in one item), at the list's width.
        compose.awaitTag("catalog_album_MPREb_fixtureAlbum01")
        val tile = compose.onNodeWithTag("catalog_album_MPREb_fixtureAlbum01").fetchSemanticsNode().boundsInRoot
        val list = compose.onNodeWithTag("search_list").fetchSemanticsNode().boundsInRoot
        assertTrue("Two tiles fit across 393 dp, so one tile takes under half the list: $tile in $list", tile.width < list.width / 2f && tile.left > list.left)
    }
    @Test fun aTypingMistakeIsSaidAndTheTypedWordsCanStillBeSearched() {
        val note = """{"showingResultsForRenderer":{"correctedQueryEndpoint":{"searchEndpoint":{"query":"fixture"}}}}"""
        val model = ShellModel().apply { searchQuery = "fixtrue" }
        val w = page(model) { call -> when (call.field("params")) {
            null -> ProviderWorld.Reply("""{"note":$note,"answer":${providerFixture("search-mixed.json")}}""")
            "QgIIAQ==" -> reply("search-mixed.json")
            else -> reply("search-songs.json")
        } }
        compose.awaitTag("search_corrected"); compose.onNodeWithText("Showing results for “fixture”").assertExists()
        assertEquals("The songs are asked for beside everything", 2, w.calls.count { it.endpoint == "search" })
        compose.onNodeWithTag("search_exact").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.count("search_corrected") == 0 && compose.count("search_top_result") == 1 }
        assertTrue("The words went out as they were typed", w.calls.any { it.field("params") == "QgIIAQ==" && it.field("query") == "fixtrue" })
    }
    @Test fun nothingFoundUnderOneKindOffersEveryKind() {
        val model = ShellModel().apply { searchQuery = "fixture"; searchFilter = "Songs" }
        page(model) { reply("search-empty.json") }
        compose.awaitTag("search_everything"); compose.onNodeWithTag("search_everything").performClick()
        compose.waitUntil(5_000) { model.searchFilter == "All" && compose.count("search_everything") == 0 && compose.count("content_empty") == 1 }
    }
    @Test fun theLastAnswerWinsHoweverFastTheKeysCome() {
        val model = ShellModel().apply { searchFilter = "Songs" }
        val w = page(model) { reply("search-songs.json") }
        compose.waitForIdle()
        listOf("f", "fi", "fix", "fixt", "fixture").forEach { typed -> compose.runOnIdle { model.searchQuery = typed }; compose.mainClock.advanceTimeBy(100) }
        compose.awaitTag("catalog_song_fxsong00001")
        assertEquals("Only the words that stood were searched", listOf("fixture"), w.calls.filter { it.endpoint == "search" }.map { it.field("query") }.distinct())
        assertTrue("Reading results is no search of its own", SearchHistory.get(context).entries.none { it == "fixture" })
        compose.onNodeWithTag("search_input").performClick(); compose.onNodeWithTag("search_input").performImeAction()
        compose.waitUntil(5_000) { SearchHistory.get(context).entries == listOf("fixture") }
    }
    /** A real keyboard: the field got the focus in the same frame as its words changed, and the older kind of field crashed. */
    @Test fun theFieldTakesWordsAndTheFocusAtOnceAndLosesNoLetter() {
        val model = ShellModel().apply { searchFilter = "Songs"; searchQuery = "fixture" }; page(model) { reply("search-songs.json") }; compose.awaitTag("search_clear")
        val field = compose.onNodeWithTag("search_input"); compose.onNodeWithTag("search_clear").performClick(); compose.waitForIdle(); field.assertIsFocused(); assertEquals("", model.searchQuery)
        "knots and boats".forEach { field.performTextInput(it.toString()) }; compose.waitForIdle(); assertEquals("knots and boats", model.searchQuery); field.assertTextContains("knots and boats")
        compose.runOnIdle { model.searchQuery = "sails" }; compose.waitForIdle(); field.assertTextContains("sails"); field.performTextInput("x".repeat(600)); compose.waitForIdle(); assertEquals(ShellSavedState.MAX_QUERY, model.searchQuery.length)
    }
    @Test fun openingAResultKeepsItForNextTime() {
        val model = ShellModel().apply { searchQuery = "fixture"; searchFilter = "Songs" }
        page(model) { reply("search-songs.json") }
        compose.awaitTag("catalog_song_fxsong00001"); compose.onNodeWithTag("catalog_song_fxsong00001").performClick()
        compose.waitUntil(5_000) { SearchHistory.get(context).finds.singleOrNull()?.card?.videoId == "fxsong00001" }
        compose.onNodeWithTag("search_clear").performClick()
        compose.awaitTag("search_find"); compose.onNodeWithText("You typed “fixture”").assertExists()
        compose.onNodeWithTag("search_forget").performClick()
        compose.waitUntil(5_000) { compose.count("search_find") == 0 && SearchHistory.get(context).entries.isEmpty() }
    }

    @Test fun tappingArtistNameOpensArtistPageOrSearchesWithoutId() {
        val model = ShellModel()
        val withId = ProviderHomeCard("Hello", "Adele", null, videoId = "aaaaaaaaaaa", album = "25", artistId = "UCadele123")
        val withoutId = ProviderHomeCard("Dreams", "Fleetwood Mac", null, videoId = "bbbbbbbbbbb", album = "Rumours")
        val recentArtist = SearchFind("tame", currents)
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme {
                    androidx.compose.foundation.layout.Column {
                        SearchBest(withId, large = true, beside = true, top = 0.dp, actions = BestActions(false, false, false, {}, {}),
                            onArtist = { name, id -> openSearchArtist(model, name, id) }) {}
                        SearchSongRow(withId, withId.title, songLine(withId), now = false, playing = false, dim = false,
                            onArtist = { name, id -> openSearchArtist(model, name, id) }) {}
                        SearchSongRow(withoutId, withoutId.title, songLine(withoutId), now = false, playing = false, dim = false,
                            onArtist = { name, id -> openSearchArtist(model, name, id) }) {}
                        SearchFinds(listOf(recentArtist), 160.dp, onFront = {}, onOpen = {}, onRemove = {},
                            onArtist = { name, id -> openSearchArtist(model, name, id) })
                    }
                }
            }
        }
        compose.onNodeWithTag("search_artist_${withId.key()}").performClick()
        compose.waitForIdle()
        assertEquals(Route.Collection("UCadele123", "Adele"), model.current)

        model.back()
        compose.onNodeWithTag("search_best_artist_${withId.key()}").performClick()
        compose.waitForIdle()
        assertEquals(Route.Collection("UCadele123", "Adele"), model.current)

        model.back()
        compose.onNodeWithTag("search_artist_${currents.key()}").performClick()
        compose.waitForIdle()
        assertEquals(Route.Collection("UCtame", "Tame Impala"), model.current)

        model.back()
        compose.onNodeWithTag("search_artist_${withoutId.key()}").performClick()
        compose.waitForIdle()
        assertEquals("Fleetwood Mac", model.searchQuery)
        assertEquals("Artists", model.searchFilter)
    }

    @Test fun searchUsesDefaultShellBackground() {
        assertFalse(SEARCH_USES_COVER_BACKGROUND)
    }
}
