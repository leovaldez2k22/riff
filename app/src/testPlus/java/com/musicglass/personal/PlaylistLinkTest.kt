package com.musicglass.personal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.watch.ListFacts
import com.musicglass.personal.watch.ListRow
import com.musicglass.personal.watch.OwnList
import com.musicglass.personal.watch.WatchVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A pasted playlist: which links count, how it is read, and that its copy holds every song once, whatever YouTube answers. All of it is made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaylistLinkTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    @After fun close() { world?.close() }
    private fun id(n: Int) = "v" + n.toString().padStart(10, '0')
    private fun row(id: String) = ListRow(WatchVideo(id, "Song $id", channel = "Fixture", seconds = 200))
    private fun page(ids: List<String>, next: String? = null, name: String = "Fixture mixtape") = Result.success(OwnList(name, "", ListFacts(false), ids.map(::row), next))

    @Test fun everyWayAPlaylistIsSharedLeadsToIt() {
        for (link in listOf("https://www.youtube.com/playlist?list=PLfixture_1-a", "https://music.youtube.com/playlist?list=PLfixture_1-a&si=xyz", "https://youtu.be/aaaaaaaaaaa?si=q&list=PLfixture_1-a",
            "https://m.youtube.com/watch?v=aaaaaaaaaaa&list=PLfixture_1-a&index=3", "youtube.com/playlist?list=PLfixture_1-a", "Listen to this: https://music.youtube.com/browse/VLPLfixture_1-a.", "(https://www.youtube.com/playlist?list=PLfixture_1-a)"))
            assertEquals(link, PastedLink.Playlist("PLfixture_1-a"), playlistIn(link))
        assertEquals("An album is a playlist too", PastedLink.Playlist("OLAK5uy_fixture"), playlistIn("https://music.youtube.com/playlist?list=OLAK5uy_fixture"))
        assertEquals("One that YouTube Music keeps is no mix", PastedLink.Playlist("RDCLAK5uy_fixture"), playlistIn("https://music.youtube.com/playlist?list=RDCLAK5uy_fixture"))
    }
    @Test fun whatIsNoPlaylistIsSaidToBeNone() {
        for (text in listOf("", "hello", "https://www.youtube.com/watch?v=aaaaaaaaaaa", "https://example.com/playlist?list=PLfixture", "https://notyoutube.com/playlist?list=PLfixture", "https://youtube.com.example.com/playlist?list=PLfixture", "https://www.youtube.com/playlist?list="))
            assertEquals(text, PastedLink.None, playlistIn(text))
        assertEquals(PastedLink.Mix, playlistIn("https://www.youtube.com/watch?v=aaaaaaaaaaa&list=RDaaaaaaaaaaa"))
    }
    @Test fun aLongPlaylistIsReadToItsEndInOrderWithItsRepeats() = runBlocking {
        val asked = ArrayList<String?>()
        val list = readLinked({ token -> asked += token; when (token) { null -> page(listOf(id(1), id(2)), "a"); "a" -> page(listOf(id(1), id(3)), "b", "Not this"); else -> page(listOf(id(4)), "a") } }).getOrThrow()
        assertEquals(listOf(null, "a", "b"), asked); assertEquals("Fixture mixtape", list.name); assertEquals(listOf(1, 2, 1, 3, 4).map(::id), list.rows.map { it.video.id }); assertFalse(list.cut)
    }
    @Test fun whatIsGoneIsCountedAndLeftOut() = runBlocking {
        val lost = ListRow(WatchVideo(id(9), "[Deleted video]")); val list = readLinked({ Result.success(OwnList("L", "", ListFacts(false), listOf(row(id(1)), lost))) }).getOrThrow()
        assertEquals(1, list.rows.size); assertEquals(1, list.lost)
        assertEquals(string(R.string.link_list_lost), readLinked({ Result.success(OwnList("L", "", ListFacts(false), listOf(lost))) }).exceptionOrNull()?.message)
        assertEquals(string(R.string.link_list_hidden), readLinked({ Result.success(OwnList("", "", ListFacts(false), emptyList())) }).exceptionOrNull()?.message)
    }
    @Test fun aPageThatDoesNotComeIsNotAShorterPlaylist() = runBlocking {
        assertTrue(readLinked({ if (it == null) page(listOf(id(1)), "a") else Result.failure(java.io.IOException("gone")) }).isFailure)
    }
    @Test fun aPlaylistPastTheLimitIsCut() = runBlocking {
        var n = 0; val list = readLinked({ page((0 until 100).map { id(n++) }, "t$n") }).getOrThrow(); assertEquals(LINKED_MOST, list.rows.size); assertTrue(list.cut)
    }

    /** YouTube with one playlist in it. [fail]: what goes wrong at the request with that number, and whether it had been carried out. */
    private class Tube(val fail: Map<Int, Pair<Throwable, Boolean>> = emptyMap()) {
        val songs = ArrayList<String>(); var made = 0; var reads = 0; private var n = 0
        private fun put(ids: List<String>): Result<Unit> { val wrong = fail[n++]; if (wrong == null || wrong.second) songs += ids; return wrong?.let { Result.failure(it.first) } ?: Result.success(Unit) }
        val target = LinkTarget({ _, ids -> made++; put(ids).map { "PLnew" } }, { _, ids -> put(ids) }, { reads++; Result.success(songs.toList()) })
    }
    private val many = (0 until 120).map(::id) + id(3)

    @Test fun aCopyIsMadeOnceAndHoldsEverySong() = runBlocking {
        val tube = Tube(); val seen = ArrayList<Int>(); val copy = LinkCopy("L", many, tube.target) { true }
        assertTrue(copy.run { seen += it }.isSuccess); assertEquals(many, tube.songs); assertEquals(1, tube.made); assertEquals(0, tube.reads); assertEquals(listOf(50, 100, 121), seen)
    }
    @Test fun anAnswerThatNeverCameIsLookedUpBeforeAnythingIsSentAgain() = runBlocking {
        for (carriedOut in listOf(true, false)) {
            val tube = Tube(mapOf(1 to (MutationUnconfirmed() to carriedOut))); val copy = LinkCopy("L", many, tube.target) { true }
            assertTrue(copy.run().isFailure); assertEquals("PLnew", copy.made); assertTrue(copy.run().isSuccess)
            assertEquals("$carriedOut", many.sorted(), tube.songs.sorted()); assertEquals(1, tube.reads); assertEquals(1, tube.made)
        }
    }
    @Test fun aPlainNoIsSentAgainWithoutLooking() = runBlocking {
        val tube = Tube(mapOf(2 to (IllegalStateException("no") to false))); val copy = LinkCopy("L", many, tube.target) { true }
        assertEquals("no", copy.run().exceptionOrNull()?.message); assertEquals(100, copy.done); assertTrue(copy.run().isSuccess); assertEquals(many, tube.songs); assertEquals(0, tube.reads)
    }
    @Test fun anotherAccountGetsNothing() = runBlocking {
        var still = true; val tube = Tube(); val copy = LinkCopy("L", many, tube.target) { still }
        val stopped = copy.run { if (it == 50) still = false }; assertEquals(string(R.string.account_changed), stopped.exceptionOrNull()?.message); assertEquals(50, tube.songs.size)
        val none = Tube(); assertTrue(LinkCopy("L", many, none.target) { false }.run().isFailure); assertEquals(0, none.made)
    }
    @Test fun repeatsAreCountedNotJustNamed() { assertEquals(listOf("b", "a"), stillWanted(listOf("a", "b", "a"), listOf("a"))); assertEquals(emptyList<String>(), stillWanted(listOf("a"), listOf("a", "a"))) }

    // ---- the page's state

    private fun desk() = PlaylistLinkDesk(CoroutineScope(Dispatchers.Unconfined))
    @Test fun aPlaylistIsLookedThroughAndSavedWithoutWhatWasLeftOut() {
        val desk = desk(); desk.write("https://youtube.com/playlist?list=PLx1"); desk.look { id -> assertEquals("PLx1", id); { page(listOf(id(1), id(2), id(3))) } }
        assertEquals("Fixture mixtape", desk.name); assertEquals(3, desk.chosen); desk.turn(1); desk.name = " Mine "; var name = ""; var sent = listOf<String>(); var after = 0
        desk.save(LinkTarget({ n, ids -> name = n; sent = ids; Result.success("PLnew") }, { _, _ -> error("one request is enough") }, { error("nothing to look up") }), { true }) { after++ }
        assertEquals("Mine", name); assertEquals(listOf(id(1), id(3)), sent); assertEquals("VLPLnew", desk.saved); assertEquals(1, after)
        desk.save(LinkTarget({ _, _ -> error("not twice") }, { _, _ -> error("") }, { error("") }), { true }) { after++ }; assertEquals(1, after)
    }
    @Test fun aCopyThatWasNeverMadeCanBeChangedAndOneThatWasCannot() {
        val desk = desk(); desk.write("https://youtube.com/playlist?list=PLx1"); desk.look { { page(many) } }
        desk.save(LinkTarget({ _, _ -> Result.failure(IllegalStateException("no")) }, { _, _ -> error("") }, { error("") }), { true }) {}
        assertEquals("no", desk.problem); assertFalse(desk.begun); desk.turn(0); assertEquals(120, desk.chosen); desk.turn(0)
        val tube = Tube(mapOf(1 to (IllegalStateException("full") to false))); desk.save(tube.target, { true }) {}
        assertEquals("full", desk.problem); assertTrue(desk.begun); desk.turn(0); assertEquals(121, desk.chosen); assertNull(desk.saved)
        desk.save(tube.target, { true }) {}; assertNotNull(desk.saved); assertEquals(many, tube.songs)
    }
    @Test fun aMixAndAWrongLinkAskYouTubeNothing() {
        val desk = desk(); for ((text, said) in listOf("https://youtube.com/watch?v=aaaaaaaaaaa&list=RDaaaaaaaaaaa" to R.string.link_mix, "hello" to R.string.link_none)) { desk.write(text); desk.look { error("nothing to read") }; assertEquals(string(said), desk.problem); assertEquals(text, desk.text) }
    }
    @Test fun whatOneAccountOpenedIsGoneForTheNext() {
        val desk = desk(); desk.owner(1); desk.write("https://youtube.com/playlist?list=PLx1"); desk.look { { page(listOf(id(1))) } }; desk.owner(1); assertNotNull(desk.list); desk.owner(2); assertNull(desk.list); assertEquals("", desk.text)
    }

    // ---- what YouTube is asked

    @Test fun theCopyIsPrivateAndKeepsRepeats() = runBlocking {
        val w = ProviderWorld(context).also { world = it }; w.route = { ProviderWorld.Reply(if (it.endpoint == "playlist/create") """{"playlistId":"PLnew"}""" else """{"status":"STATUS_SUCCEEDED"}""") }
        assertTrue(LinkCopy("Mine", many, linkedTarget(w.provider)) { true }.run().isSuccess)
        val asked = w.calls.filter { it.endpoint == "playlist/create" || it.endpoint == "browse/edit_playlist" }; assertEquals(3, asked.size)
        fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.content
        assertEquals("PRIVATE", asked[0].body.text("privacyStatus")); assertEquals("Mine", asked[0].body.text("title")); assertEquals(50, (asked[0].body["videoIds"] as JsonArray).size)
        val last = (asked[2].body["actions"] as JsonArray).map { it as JsonObject }; assertEquals("PLnew", asked[2].body.text("playlistId")); assertEquals(21, last.size)
        assertTrue(last.all { it.text("action") == "ACTION_ADD_VIDEO" && it.text("dedupeOption") == "DEDUPE_OPTION_SKIP" }); assertEquals(id(3), last.last().text("addedVideoId"))
    }
    @Test fun nobodySignedInSavesNothing() = runBlocking {
        val w = ProviderWorld(context, false).also { world = it }; assertTrue(LinkCopy("Mine", many, linkedTarget(w.provider)) { true }.run().isFailure); assertTrue(w.calls.none { it.endpoint == "playlist/create" })
    }
    @Test fun thePageIsFoundAgainAfterARestart() = assertEquals(Route.PlaylistLink, Route.decode(Route.encode(Route.PlaylistLink)))
}
