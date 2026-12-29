package com.musicglass.personal.watch

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import com.musicglass.personal.ProviderWorld
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What YouTube puts between the videos of Home in rows of its own: never without a name, and only where it is wanted. Every answer is made up. */
class WatchSectionsTest : WatchOnScreen() {
    private fun id(n: Int) = "aaaaaaaaa%02d".format(n)
    private fun video(n: Int) = """{"richItemRenderer":{"content":{"videoRenderer":{"videoId":"${id(n)}","title":{"runs":[{"text":"Video $n"}]},"ownerText":{"runs":[{"text":"Someone"}]},"lengthText":{"simpleText":"10:00"}}}}}"""
    private fun row(title: String, extra: String, vararg n: Int) = """{"richSectionRenderer":{"content":{"richShelfRenderer":{"title":{"runs":[{"text":"$title"}]}$extra,"contents":[${n.joinToString(",") { video(it) }}]}}}}"""
    private val leadsToNews = ""","endpoint":{"browseEndpoint":{"browseId":"FEnews_destination"}}"""
    private fun home(vararg parts: String) = """{"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"richGridRenderer":{"contents":[${parts.joinToString(",")}]}}}}]}}}"""
    private val whole = home(video(1), video(2), row("Aktuelles", leadsToNews, 11, 12), video(3), row("Boats today", "", 21), video(4))
    private fun read(answer: String) = readPage(Json.parseToJsonElement(answer))

    @Test fun aRowOfItsOwnIsNotLostAmongTheVideos() {
        val parts = read(whole).homeParts(news = true, others = true)
        assertEquals(listOf(1, 2, 3, 4).map(::id), parts.videos.map { it.id }); assertEquals(listOf("Aktuelles", "Boats today"), parts.rows.map { it.title })
        assertEquals("Known as news in any language", listOf(ShelfKind.News, ShelfKind.Other), parts.rows.map { it.kind }); assertEquals(listOf(2, 3), parts.rows.map { it.after }); assertEquals(listOf(id(11), id(12)), parts.rows[0].videos.map { it.id })
    }
    @Test fun whatIsSwitchedOffIsNotShownAnywhere() {
        val quiet = read(whole).homeParts(news = false, others = true); assertEquals(listOf(ShelfKind.Other), quiet.rows.map { it.kind }); assertEquals(4, quiet.videos.size)
        val none = read(whole).homeParts(news = false, others = false); assertTrue(none.rows.isEmpty()); assertEquals(listOf(1, 2, 3, 4).map(::id), none.videos.map { it.id }); assertEquals(HomeParts(emptyList(), emptyList()), null.homeParts(true, true))
    }
    @Test fun theNewsAreAlsoKnownByTheirNameAndTheirSign() {
        fun kind(title: String, extra: String = "") = read(home(video(1), row(title, extra, 11))).homeParts(true, true).rows.single().kind
        assertEquals(ShelfKind.News, kind("Breaking news")); assertEquals(ShelfKind.News, kind("Eil", ""","icon":{"iconType":"NEWS"}""")); assertEquals(ShelfKind.Other, kind("Boats"))
    }
    @Test fun aRowWithoutANameIsStillOneOfItsOwn() { val parts = read(home(video(1), row("", "", 11), video(2))).homeParts(true, true); assertEquals("", parts.rows.single().title); assertEquals(listOf(id(1), id(2)), parts.videos.map { it.id }) }
    @Test fun theHomeOfLastTimeKeepsOnlyItsOwnVideos() { val firsts = FirstPages(File(context.cacheDir, "sections")); firsts.keep("me", "home", read(whole))
        assertEquals(listOf(1, 2, 3, 4).map(::id), firsts.read("me", "home")!!.videos.map { it.id }); firsts.drop("me", "home"); assertNull(firsts.read("me", "home")) }

    private fun open(prefs: android.content.SharedPreferences.Editor.() -> Unit = {}) = show(signedIn = true, prefs = prefs) { call -> if (call.endpoint == "browse" && call.field("browseId") == "FEwhat_to_watch") ProviderWorld.Reply(whole) else null }
    private fun reach(tag: String) = compose.onNodeWithTag("watch_home").performScrollToNode(hasTestTag(tag))
    // Without Shorts: their row comes in later, above these, and would push them out of sight between two looks.
    @Test fun eachRowStandsUnderItsName() {
        open { putBoolean("shorts", false) }; waitFor("watch_card:*"); reach("watch_home_row:News:all"); compose.onNodeWithTag("watch_home_row:News:all").assertTextContains("Aktuelles").assertHasClickAction(); reach("watch_home_row:Other"); compose.onNodeWithTag("watch_home_row:Other").assertTextContains("Boats today")
    }
    @Test fun aRowThatIsSwitchedOffIsGoneFromTheScreen() { open { putBoolean("home_news", false) }; waitFor("watch_card:*"); reach("watch_home_row:Other"); assertEquals(0, count("watch_home_row:News*")); assertEquals(0, count("watch_continue:${id(11)}")) }
}
