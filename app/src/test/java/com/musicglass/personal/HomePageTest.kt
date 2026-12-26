package com.musicglass.personal

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** 0.46.0, item 7: which shelf is which, their order and lines, the greeting, moods, and the page with its states. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class HomePageTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    @After fun close() { world?.close() }
    private fun song(id: String, video: Boolean = false) = ProviderHomeCard("Song $id", "Artist", null, videoId = id.padEnd(11, '0'), musicVideo = video)
    private fun card(kind: CatalogKind, id: String) = ProviderHomeCard(id, "", null, browseId = id, kind = kind)
    private fun shelf(title: String, vararg cards: ProviderHomeCard) = ProviderHomeSection(title, cards.toList())

    @Test fun aShelfIsKnownByItsNameOnlyWhereItsCardsFit() {
        val songs = arrayOf(song("a"), song("b"), song("c")); val lists = arrayOf(card(CatalogKind.Playlist, "VL1"), card(CatalogKind.Playlist, "VL2"))
        assertEquals(HomeShelfKind.QuickPicks, homeShelfKind(shelf("Quick picks", *songs)))
        assertEquals(HomeShelfKind.Forgotten, homeShelfKind(shelf("Forgotten favorites", *songs))); assertEquals(HomeShelfKind.Forgotten, homeShelfKind(shelf("Forgotten favourites", *songs)))
        assertEquals("Playlists are no rows of songs, whatever the shelf is called", HomeShelfKind.Covers, homeShelfKind(shelf("Quick picks", *lists)))
        assertEquals(HomeShelfKind.Mixes, homeShelfKind(shelf("Mixed for you", *lists)))
        assertEquals(HomeShelfKind.Albums, homeShelfKind(shelf("Albums for you", card(CatalogKind.Album, "MPREb1"))))
        assertEquals("An unknown shelf goes by its content", HomeShelfKind.Songs, homeShelfKind(shelf("Something new", *songs)))
        assertEquals(HomeShelfKind.Wide, homeShelfKind(shelf("Music videos for you", song("a", true), song("b", true), song("c"))))
        assertEquals(HomeShelfKind.Covers, homeShelfKind(shelf("Cosy season", *lists, song("a"))))
    }
    @Test fun theKnownShelvesComeFirstAndTheRestKeepYouTubesOrder() {
        val sent = listOf("Trending", "Albums for you", "Mixed for you", "Cosy season", "Forgotten favourites", "Quick picks").map { shelf(it) }
        assertEquals(listOf("Mixed for you", "Quick picks", "Forgotten favourites", "Albums for you", "Trending", "Cosy season"), orderedHomeShelves(sent, ownMixes = false).map { it.title })
        assertEquals("Riff+ has mixes of its own in front", listOf("Quick picks", "Forgotten favourites", "Albums for you", "Trending", "Mixed for you", "Cosy season"), orderedHomeShelves(sent, ownMixes = true).map { it.title })
    }
    @Test fun aShoutedLineIsCalmedAndAWrittenOneIsLeftAlone() {
        assertEquals("Snug music that feels like a hug", shelfLine("SNUG MUSIC THAT FEELS LIKE A HUG")); assertEquals("From the Cure to ABBA", shelfLine(" From the Cure to ABBA ")); assertEquals("", shelfLine(""))
    }
    @Test fun aShelfKeepsTheLineOverItsName() {
        fun shelf(title: String, line: String) = """{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"$title"}]}$line}},"contents":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"List"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"VLPL1$title"}}}}]}}"""
        val read = parseHomeSections(Json.parseToJsonElement("""{"contents":[${shelf("Cosy", ""","strapline":{"runs":[{"text":"SNUG"}]}""")},${shelf("Plain", "")},{"musicCarouselShelfRenderer":{"contents":[]}}]}"""))
        assertEquals(listOf("Cosy" to "SNUG", "Plain" to ""), read.map { it.title to it.line })
    }
    @Test fun theGreetingKnowsTheHourAndTheFirstName() {
        assertEquals("Good morning, Sam", homeGreeting(5, "Sam Rivers")); assertEquals("Good afternoon", homeGreeting(12, "  ")); assertEquals("Good evening", homeGreeting(17, null))
        assertEquals("Good evening, Ana", homeGreeting(3, "Ana"))
    }
    @Test fun thePhotographsOfEarlierVersionsAreTakenAway() = runBlocking {
        val photos = File(context.filesDir, "mood_photos").apply { mkdirs() }; File(photos, "a.jpg").writeText("x")
        context.getSharedPreferences("daily_mood_photos", Context.MODE_PRIVATE).edit().putString("a", "b").commit()
        retireMoodPhotos(context)
        assertFalse(photos.exists()); assertTrue(context.getSharedPreferences("daily_mood_photos", Context.MODE_PRIVATE).all.isEmpty())
    }
    @Test fun aMoodIsLeftWithBackBeforeTheApp() {
        val model = ShellModel(); model.homeMood = "Relax"; model.push(Route.Encore)
        model.back(); assertEquals("First the page over it goes", "Relax", model.homeMood)
        model.back(); assertEquals("", model.homeMood); assertEquals("Home", model.tab)
    }

    // ---- shelves

    private val opened = ArrayList<String>(); private val played = ArrayList<String>()
    private fun show(vararg shelves: ProviderHomeSection, reached: Boolean = true) = compose.setContent { CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) { RiffTheme {
        androidx.compose.foundation.layout.Column { shelves.forEach { HomeShelf(it, false, "", false, { reached }, {}, { s -> played += s.title }) { card -> opened += card.title } } } } } }

    @Test fun quickPicksStandInPagesOfFourAndPlayTogether() {
        show(shelf("Quick picks", *(1..9).map { song("s$it") }.toTypedArray()))
        compose.onNodeWithTag("catalog_song_s1000000000").assertIsDisplayed(); compose.onNodeWithTag("catalog_song_s4000000000").assertIsDisplayed()
        val first = compose.onNodeWithTag("catalog_song_s1000000000").getUnclippedBoundsInRoot(); val fifth = compose.onNodeWithTag("catalog_song_s5000000000").getUnclippedBoundsInRoot()
        assertEquals("The fifth starts the next page, level with the first", first.top, fifth.top); assertTrue(fifth.left > first.left)
        compose.onNodeWithTag("home_play_all").assertHeightIsAtLeast(48.dp).performClick(); assertEquals(listOf("Quick picks"), played)
        compose.onNodeWithTag("catalog_song_s2000000000").performClick(); assertEquals(listOf("Song s2"), opened)
    }
    @Test fun aShelfOfCoversShowsTwelveAtMostAndHasNothingToPlay() {
        show(ProviderHomeSection("Cosy season", (1..20).map { card(CatalogKind.Playlist, "VL$it") }, line = "SNUG MUSIC"))
        compose.onNodeWithText("Snug music").assertIsDisplayed(); compose.onAllNodesWithTag("home_play_all").assertCountEquals(0)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(11); compose.onNodeWithText("VL12").assertExists()
        assertThrows(IllegalArgumentException::class.java) { compose.onNode(hasScrollToIndexAction()).performScrollToIndex(12) }
    }

    // ---- the page

    private val player = RecordingGateway()
    private fun page(model: ShellModel, route: (ProviderWorld.Call) -> ProviderWorld.Reply): ProviderWorld {
        val w = ProviderWorld(context).also { world = it }; w.route = route
        compose.setContent { CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) { RiffTheme {
            HomeFeedScreen(model, 0.dp, player.gateway, LocalCollections(context), w.provider) {} } } }
        return w
    }
    @Test fun aFeedThatDoesNotLoadSaysSoAndCanBeTriedAgain() {
        page(ShellModel()) { ProviderWorld.Reply("{}", 503) }
        compose.awaitTag("content_problem"); compose.onNodeWithTag("home_moods").assertDoesNotExist()
        // Its room is kept, or everything below would jump when the button comes.
        compose.onNodeWithTag("home_greeting").assertHeightIsAtLeast(48.dp); compose.onNodeWithTag("home_settings").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Retry").assertExists()
    }
    @Test fun theButtonOfAMoodLeavesIt() {
        val model = ShellModel().apply { homeMood = "Relax" }
        page(model) { ProviderWorld.Reply("{}", 503) }
        compose.awaitTag("home_moods"); compose.onNodeWithTag("home_moods").assertHeightIsAtLeast(48.dp); compose.onNodeWithContentDescription("Leave Relax").performClick()
        compose.waitUntil(5_000) { model.homeMood.isEmpty() }
    }

    @Test fun homeSubtitleColorUsesThemeSecondaryGreyWithReadableContrast() {
        assertEquals(Muted, HOME_SUBTITLE_COLOR)
        assertTrue(contrastRatio(HOME_SUBTITLE_COLOR, Ink) >= 4.5)
        assertTrue(contrastRatio(HOME_SUBTITLE_COLOR, Raised) >= 4.5)
    }

    @Test fun homeShowsTitleAboveGreetingAndMoodsButton() {
        val model = ShellModel().apply { homeMood = "Relax" }
        page(model) { ProviderWorld.Reply("{}", 503) }
        compose.awaitTag("home_title")
        val title = compose.onNodeWithTag("home_title").assertIsDisplayed().getUnclippedBoundsInRoot()
        val greeting = compose.onNodeWithTag("home_greeting").assertIsDisplayed().getUnclippedBoundsInRoot()
        val moods = compose.onNodeWithTag("home_moods").assertIsDisplayed().assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
        assertTrue("Greeting sits below Home title: title.bottom=${title.bottom}, greeting.top=${greeting.top}", greeting.top >= title.bottom)
        assertTrue("Moods sits below Home title: title.bottom=${title.bottom}, moods.top=${moods.top}", moods.top >= title.bottom)
    }

    @Test @Config(sdk = [36], qualifiers = "w360dp-h640dp", fontScale = 2f)
    fun homeHeaderDoesNotOverlapAtLargeTextOnSmallPhone() {
        val model = ShellModel().apply { homeMood = "Relax" }
        page(model) { ProviderWorld.Reply("{}", 503) }
        compose.awaitTag("home_title")
        val title = compose.onNodeWithTag("home_title").assertIsDisplayed().getUnclippedBoundsInRoot()
        val settings = compose.onNodeWithTag("home_settings").assertIsDisplayed().assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
        val greeting = compose.onNodeWithTag("home_greeting").assertIsDisplayed().getUnclippedBoundsInRoot()
        val moods = compose.onNodeWithTag("home_moods").assertIsDisplayed().assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
        assertTrue("Title does not overlap settings", title.right <= settings.left)
        assertTrue("Greeting below title", greeting.top >= title.bottom)
        assertTrue("Moods does not overlap greeting", moods.top >= greeting.bottom || moods.left >= greeting.right)
    }

    @Test fun homeUsesDefaultDarkGlowUnlessAMoodIsChosen() {
        assertFalse(homeUsesMoodTint(""))
        assertFalse(homeUsesMoodTint("   "))
        assertTrue(homeUsesMoodTint("Relax"))
    }

    private fun homePageJson(shelves: List<Pair<String, String>>, nextToken: String? = null, moodChip: String? = null): String {
        val shelfNodes = shelves.joinToString(",") { (title, id) ->
            """{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"$title"}]}}},"contents":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"$title Item"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}}}]}}"""
        }
        val cont = nextToken?.let { ""","continuations":[{"nextContinuationData":{"continuation":"$it"}}]""" }.orEmpty()
        val chips = moodChip?.let { ""","header":{"chipCloudRenderer":{"chips":[{"chipCloudChipRenderer":{"text":{"runs":[{"text":"$it"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"FEmusic_moods_and_genres_category","params":"ggMPOg1uX1JOQWZFeDByc2Jm"}}}}]}}""" }.orEmpty()
        return """{"contents":[$shelfNodes]$cont$chips}"""
    }

    @Test fun homeLoadsAdditionalContinuationShelvesOnScrollAndUpdatesCache() {
        val seenContinuations = mutableListOf<String?>()
        val w = page(ShellModel()) { call ->
            if (call.endpoint == "browse" && call.browseId == "FEmusic_moods_and_genres") return@page ProviderWorld.Reply("{}")
            val token = call.continuation
            seenContinuations += token
            when (token) {
                null -> ProviderWorld.Reply(homePageJson(listOf("Forgotten favourites" to "VLFF1", "Category One" to "VLC1"), nextToken = "ctok_2"))
                "ctok_2" -> ProviderWorld.Reply(homePageJson(listOf("Category Two" to "VLC2"), nextToken = "ctok_3"))
                "ctok_3" -> ProviderWorld.Reply(homePageJson(listOf("Category Three" to "VLC3"), nextToken = null))
                else -> ProviderWorld.Reply("{}")
            }
        }
        compose.waitUntil(5_000) { w.provider.cachedFeed("home:")?.any { it.title == "Category Three" } == true }
        assertFalse(w.provider.homeHasMore(""))
        assertEquals(listOf("Forgotten favourites", "Category One", "Category Two", "Category Three"), w.provider.cachedFeed("home:")?.map { it.title })
        assertTrue("Requested continuations beyond page 1: $seenContinuations", listOf("ctok_2", "ctok_3").all { it in seenContinuations })
    }

    @Test fun homeContinuationFailureOffersRetryAndResumesLoading() {
        val failSecond = java.util.concurrent.atomic.AtomicBoolean(true)
        val w = page(ShellModel()) { call ->
            if (call.endpoint == "browse" && call.browseId == "FEmusic_moods_and_genres") return@page ProviderWorld.Reply("{}")
            when (call.continuation) {
                null -> ProviderWorld.Reply(homePageJson(listOf("Forgotten favourites" to "VLFF1", "Shelf A" to "VLA1"), nextToken = "ctok_retry"))
                "ctok_retry" -> if (failSecond.get()) ProviderWorld.Reply("{}", 400) else ProviderWorld.Reply(homePageJson(listOf("Shelf B" to "VLB1"), nextToken = null))
                else -> ProviderWorld.Reply("{}")
            }
        }
        compose.awaitTag("home_load_more_retry")
        assertTrue(w.provider.homeHasMore(""))
        failSecond.set(false)
        compose.onNodeWithTag("home_list").performScrollToNode(hasTestTag("home_load_more_retry"))
        compose.onNodeWithTag("home_load_more_retry").performClick()
        compose.waitForIdle()
        compose.waitUntil(5_000) { w.provider.cachedFeed("home:")?.any { it.title == "Shelf B" } == true }
        assertTrue("Expected retry call; calls=${w.calls.map { "${it.endpoint}:${it.browseId}:${it.continuation}" }}, cached=${w.provider.cachedFeed("home:")?.map { it.title }}",
            w.provider.cachedFeed("home:")?.any { it.title == "Shelf B" } == true)
        assertFalse(w.provider.homeHasMore(""))
    }

    @Test fun homeShowsItsFirstPageAtOnceAndLooksForForgottenFavouritesBehindIt() = runBlocking {
        val w = ProviderWorld(context).also { world = it }
        w.route = { call ->
            when {
                call.browseId == "FEmusic_moods_and_genres" -> ProviderWorld.Reply("{}")
                call.continuation == null -> ProviderWorld.Reply(homePageJson(listOf("Shelf 1" to "VLS1"), nextToken = "tok_2"))
                call.continuation == "tok_2" -> ProviderWorld.Reply(homePageJson(listOf("Shelf 2" to "VLS2"), nextToken = "tok_3"))
                call.continuation == "tok_3" -> ProviderWorld.Reply(homePageJson(listOf("Forgotten favourites" to "VLFF1"), nextToken = "tok_4"))
                else -> error("Asked on after they were found: ${call.continuation}")
            }
        }
        fun pages() = w.calls.count { it.continuation != null }
        assertEquals(listOf("Shelf 1"), w.provider.homeSections().getOrThrow().map { it.title })
        assertEquals("One answer is enough to show Home", 0, pages())
        assertEquals(listOf("Shelf 1", "Shelf 2", "Forgotten favourites"), w.provider.homeWithForgotten().getOrThrow().map { it.title })
        assertEquals(2, pages())
        w.provider.homeWithForgotten().getOrThrow()
        assertEquals("Found once, not asked for again", 2, pages()); assertTrue("The rest of Home is still to come", w.provider.homeHasMore(""))
    }

    @Test fun moodFeedPreservesContinuationAndLoadsMoreShelves() = runBlocking {
        val w = ProviderWorld(context).also { world = it }
        w.route = { call ->
            when {
                call.browseId == "FEmusic_home" -> ProviderWorld.Reply(homePageJson(listOf("Forgotten favourites" to "VLFF1"), moodChip = "Focus"))
                call.browseId == "FEmusic_moods_and_genres" -> ProviderWorld.Reply("{}")
                call.continuation == null -> ProviderWorld.Reply(homePageJson(listOf("Focus Page 1" to "VLF1"), nextToken = "mood_tok_2"))
                call.continuation == "mood_tok_2" -> ProviderWorld.Reply(homePageJson(listOf("Focus Page 2" to "VLF2"), nextToken = null))
                else -> ProviderWorld.Reply("{}")
            }
        }
        val first = w.provider.homeSections("Focus").getOrThrow()
        assertEquals(listOf("Focus Page 1"), first.map { it.title })
        assertTrue(w.provider.homeHasMore("Focus"))
        val second = w.provider.loadMoreHomeSections("Focus").getOrThrow()
        assertEquals(listOf("Focus Page 1", "Focus Page 2"), second.map { it.title })
        assertFalse(w.provider.homeHasMore("Focus"))
    }
}
