package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.MutationUnconfirmed
import com.musicglass.personal.ProviderWorld
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Changing a playlist: what its page says, what YouTube is asked, and what stands there after a yes and after a no. All of it is made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchListEditTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    @After fun close() { world?.close() }
    private fun acts(signedIn: Boolean = true, route: (ProviderWorld.Call) -> ProviderWorld.Reply): WatchActs { val w = ProviderWorld(context, signedIn).also { world = it }; w.route = route; return WatchActs(w.provider.sessionManager) }
    private val last get() = world!!.calls.last()
    private val act get() = last.body["actions"].list.single()
    private val done = """{"status":"STATUS_SUCCEEDED"}"""
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)
    private fun row(id: String) = ListRow(WatchVideo(id.repeat(11).take(11), id.uppercase()), "set-$id")
    private val abc = listOf(row("a"), row("b"), row("c"))
    private fun keys(edit: ListEdit) = edit.list?.rows.orEmpty().map { it.key.removePrefix("set-") }.joinToString("")

    // ---- what the page says

    @Test fun anOldPageOfOnesOwnListTellsItsPlacesAndOrders() {
        val own = readOwnList(json(OLD_PAGE)); assertEquals("Boats", own.name); assertEquals("All of them", own.about); assertTrue(own.facts.mine); assertTrue(own.facts.moves); assertEquals("UNLISTED", own.facts.privacy)
        assertEquals(listOf("set-a", "set-b"), own.rows.map { it.setId }); assertEquals("more", own.next)
        assertEquals(listOf("Manual", "Newest first"), own.facts.sorts.map { it.title }); assertTrue(own.facts.sorts[0].own); assertTrue(own.facts.sorts[1].chosen); assertFalse("It stands in another order now", own.facts.ownOrder); assertNull(own.facts.clears)
    }
    @Test fun aNewPageNamesThePlacesInTheMenusOfItsRows() {
        val own = readOwnList(json(NEW_PAGE)); assertTrue(own.facts.mine); assertEquals(listOf("set-a"), own.rows.map { it.setId }); assertEquals("What YouTube proposes is not in the list", 1, own.rows.size); assertTrue(own.facts.ownOrder)
    }
    @Test fun someoneElsesListIsNotOnesOwn() {
        val root = json(javaClass.getResource("/watch/playlist.json")!!.readText()); val own = readOwnList(root); assertFalse(own.facts.mine); assertTrue(own.rows.size >= 4 && own.rows.all { it.setId == null }); assertNull("What stands apart from the videos does not go on with them", own.next)
        assertEquals(false, readPage(root).own?.mine); assertNull(readPage(json("""{"contents":{}}""")).own); assertFalse(readOwnList(json("{}")).facts.mine)
    }
    @Test fun aLongListGoesOnInTheNewShapeToo() {
        assertEquals("next100", readPage(json("""{"contents":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[${more("next100")}]}},${more("other")}]}}}""")).next)
        assertEquals("next200", readPage(json("""{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[${more("next200")}]}}]}""")).next)
    }
    private fun more(token: String) = """{"continuationItemViewModel":{"trigger":"SHOWN","continuationCommand":{"innertubeCommand":{"continuationCommand":{"token":"$token"}}}}}"""

    // ---- what YouTube is asked

    @Test fun eachChangeIsOneCommandForThatList() = runBlocking {
        val acts = acts { ProviderWorld.Reply(done) }
        assertTrue(acts.renameList("VLPL1", " Ships ").isSuccess); assertEquals("browse/edit_playlist", last.endpoint); assertEquals("PL1", last.field("playlistId")); assertEquals("ACTION_SET_PLAYLIST_NAME", act["action"].string); assertEquals("Ships", act["playlistName"].string)
        acts.describeList("PL1", ""); assertEquals("ACTION_SET_PLAYLIST_DESCRIPTION", act["action"].string); assertEquals("", act["playlistDescription"].string)
        acts.showList("PL1", "UNLISTED"); assertEquals("ACTION_SET_PLAYLIST_PRIVACY", act["action"].string); assertEquals("UNLISTED", act["playlistPrivacy"].string)
        acts.takeOut("PL1", listOf(row("a"))); assertEquals("ACTION_REMOVE_VIDEO", act["action"].string); assertEquals("set-a", act["setVideoId"].string)
        acts.takeOut("PL1", listOf(row("a").copy(setId = null))); assertEquals("ACTION_REMOVE_VIDEO_BY_VIDEO_ID", act["action"].string); assertEquals("aaaaaaaaaaa", act["removedVideoId"].string)
        acts.moveInList("PL1", "set-c", "set-a", "set-b"); assertEquals("ACTION_MOVE_VIDEO_AFTER", act["action"].string); assertEquals("set-c", act["setVideoId"].string); assertEquals("set-a", act["movedSetVideoIdPredecessor"].string)
        acts.moveInList("PL1", "set-c", null, "set-a"); assertEquals("ACTION_MOVE_VIDEO_BEFORE", act["action"].string); assertEquals("set-a", act["movedSetVideoIdSuccessor"].string)
        assertTrue(acts.deleteList("PL1").isSuccess); assertEquals("playlist/delete", last.endpoint); assertEquals("PL1", last.field("playlistId"))
    }
    @Test fun anOrderIsAskedForWithTheCommandThatCame() = runBlocking {
        val acts = acts { ProviderWorld.Reply(done) }; assertTrue(acts.obey("PL1", readOwnList(json(OLD_PAGE)).facts.sorts[1].command).isSuccess)
        assertEquals("PL1", last.field("playlistId")); assertEquals("sorted", last.field("params")); assertEquals("ACTION_SET_PLAYLIST_VIDEO_ORDER", act["action"].string); assertEquals("1", act["playlistVideoOrder"].string)
    }
    @Test fun aNoIsANoAndSignedOutNothingIsAsked() = runBlocking {
        assertTrue(acts { ProviderWorld.Reply("""{"status":"STATUS_FAILED"}""") }.renameList("PL1", "x").isFailure); assertEquals(1, world!!.calls.size); world!!.close()
        assertTrue(acts(signedIn = false) { error("asked") }.deleteList("PL1").isFailure); assertTrue(world!!.calls.isEmpty())
    }
    @Test fun aVideoTakenOutOfTheLikedOnesIsNotLikedAnyMore() = runBlocking {
        val acts = acts { ProviderWorld.Reply(done) }; val gone = mutableListOf<String>(); val list = SiteList(LIKED_LIST, WatchCatalog(world!!.provider.sessionManager), acts) { gone += it }
        assertTrue(list.remove(listOf(row("a"))).isSuccess); assertEquals("like/removelike", last.endpoint); assertEquals(listOf("aaaaaaaaaaa"), gone)
    }

    // ---- what stands there meanwhile and afterwards

    private inner class Paper(val rows: List<ListRow> = abc, val pages: List<List<ListRow>> = emptyList(), val facts: ListFacts = ListFacts(true, true)) : ListPlace {
        val asked = mutableListOf<String>(); var refuses = emptySet<String>(); var silent = false; var loads = 0
        private fun answer(what: String): Result<Unit> { asked += what; return if (what in refuses) Result.failure(if (silent) MutationUnconfirmed("No answer") else IOException("No")) else Result.success(Unit) }
        override suspend fun load(token: String?): Result<OwnList> { loads++; val at = token?.toInt() ?: 0; return Result.success(OwnList("Boats", "", facts, if (at == 0) rows else pages[at - 1], "${at + 1}".takeIf { at < pages.size })) }
        override suspend fun rename(name: String) = answer("name $name"); override suspend fun describe(about: String) = answer("about $about"); override suspend fun show(to: String) = answer("who $to")
        override suspend fun remove(rows: List<ListRow>) = answer("remove ${rows.joinToString("") { it.key.removePrefix("set-") }}")
        override suspend fun shift(key: String, rows: List<ListRow>) = answer("move ${key.removePrefix("set-")} ${rows.joinToString("") { it.key.removePrefix("set-") }}")
        override suspend fun obey(command: JsonObject) = answer("obey"); override suspend fun throwAway() = answer("delete")
        override suspend fun lost(rows: List<ListRow>) = Result.success(rows.filter { it.key.removePrefix("set-") in gone }); var gone = emptySet<String>()
    }
    private val notes = mutableListOf<String>()
    private suspend fun CoroutineScope.opened(place: Paper): ListEdit { val edit = ListEdit(place, this) { notes += it }; edit.start(); while (edit.list == null) yield(); return edit }

    @Test fun aMoveShowsAtOnceAndStays() { val paper = Paper(); lateinit var edit: ListEdit
        runBlocking { edit = opened(paper); edit.move("set-c", null); assertEquals("Shown at once", "cab", keys(edit)); assertTrue(paper.asked.isEmpty()); edit.move("set-c", "set-a"); assertEquals("acb", keys(edit)); edit.move("set-c", "set-a") }
        assertEquals("acb", keys(edit)); assertEquals("What changes nothing is not asked for", listOf("move c cab", "move c acb"), paper.asked); assertTrue(notes.isEmpty()) }
    @Test fun whatIsRefusedGoesBackAndWhatWasDoneSinceStays() { val paper = Paper().apply { refuses = setOf("move c cab", "name Ships") }; lateinit var edit: ListEdit
        runBlocking { edit = opened(paper); edit.move("set-c", null); edit.remove(listOf(row("a"))); edit.rename("Ships"); assertEquals("cb", keys(edit)); assertEquals("Ships", edit.list!!.name) }
        assertEquals("bc", keys(edit)); assertEquals("Boats", edit.list!!.name); assertEquals("Each is said once", 2, notes.size); assertEquals("Nothing is tried twice", 3, paper.asked.size); assertEquals(1, paper.loads) }
    @Test fun withoutAnAnswerTheListIsLookedAtAgainAndNothingIsSentAgain() { val paper = Paper().apply { refuses = setOf("remove a"); silent = true }
        runBlocking { opened(paper).remove(listOf(row("a"))) }; assertEquals(listOf("remove a"), paper.asked); assertEquals(2, paper.loads); assertEquals(listOf("No answer"), notes) }
    @Test fun theBottomOfALongListIsItsRealEnd() { val paper = Paper(pages = listOf(listOf(row("d")), listOf(row("e")))); lateinit var edit: ListEdit
        runBlocking { edit = opened(paper); edit.toBottom("set-a") }; assertEquals("bcdea", keys(edit)); assertEquals(listOf("move a bcdea"), paper.asked) }
    @Test fun whatWasWatchedLeavesTogether() { val seen = row("a").let { it.copy(video = it.video.copy(watched = 100)) }; val paper = Paper(listOf(seen, row("b"), row("c"))); var none = 0
        runBlocking { val edit = opened(paper); edit.removeWatched(setOf(row("c").video.id)) { none++ }; repeat(20) { yield() }; assertEquals("b", keys(edit)); edit.removeWatched(emptySet()) { none++ } }
        assertEquals(listOf("remove ac"), paper.asked); assertEquals(1, none) }
    @Test fun aListIsOnlyGoneOnceYouTubeSaysSo() { val paper = Paper().apply { refuses = setOf("delete") }; var gone = 0
        runBlocking { val edit = opened(paper); edit.delete { gone++ }; assertTrue(edit.going) }; assertEquals(0, gone); paper.refuses = emptySet(); runBlocking { opened(paper).delete { gone++ } }; assertEquals(1, gone) }

    // ---- the orders Riff makes itself, and the search

    @Test fun riffSortsWhatYouTubeDoesNot() {
        fun one(id: String, views: String, age: String, at: Long = 0) = ListRow(WatchVideo(id, id, "Harbour", views = views, age = age), at = at)
        val rows = listOf(one("B", "9K views", "2 years ago", 2), one("C", "1.2M views", "3 days ago", 3), one("A", "", "", 1))
        fun ListOrder.said() = of(rows).joinToString("") { it.video.id }
        assertEquals("BCA", ListOrder.Own.said()); assertEquals("CBA", ListOrder.Popular.said()); assertEquals("CBA", ListOrder.New.said()); assertEquals("BCA", ListOrder.Old.said()); assertEquals("ABC", ListOrder.Name.said()); assertEquals("CBA", ListOrder.Added.said()); assertEquals("ABC", ListOrder.AddedOld.said())
        assertFalse(ListOrder.Popular in ListOrder.offered(phone = true)); assertFalse(ListOrder.Added in ListOrder.offered(phone = false)); ListOrder.keep(context, "PL1", ListOrder.New); assertEquals(ListOrder.New, ListOrder.kept(context, "PL1")); assertEquals(ListOrder.Own, ListOrder.kept(context, "PL2"))
    }
    @Test fun aListIsSearchedByNameAndByChannel() { val all = listOf(WatchVideo("a", "Old boats", "Harbour"), WatchVideo("b", "Trains", "Harbour")); assertEquals(all, all.having("  ")); assertEquals(listOf("a"), all.having("harb BOATS").map { it.id }); assertTrue(all.having("planes").isEmpty()) }

    // ---- lists of this phone

    @Test fun aListOfThePhoneKeepsItsOrderAndNewVideosComeFirst() = runBlocking { val store = WatchStore(context, null); val (a, b, c) = abc.map { it.video }; store.makeList("me", "phone:1", "Boats", 1); listOf(a, b, c).forEachIndexed { at, one -> store.save("me", "phone:1", one, true, at + 2L) }
        val list = PhoneList("phone:1", store, "me", "Boats"); val now = list.load(null).getOrThrow(); assertEquals(listOf(c, b, a), now.rows.map { it.video }); assertEquals(4L, now.rows.first().at); assertTrue(now.facts.mine && now.facts.moves && now.facts.deletes)
        list.shift(a.id, now.rows.moved(a.id, null)); assertEquals(listOf(a, c, b), store.inList("me", "phone:1")); store.save("me", "phone:1", WatchVideo("ddddddddddd", "D"), true, 9); assertEquals("D", store.inList("me", "phone:1").first().title); assertTrue(store.lists("me").single().picture!!.contains("ddddddddddd"))
        list.rename(" Ships "); list.describe("Mine"); assertEquals("Ships" to "Mine", store.listAbout("me", "phone:1")); assertFalse(PhoneList(LATER, store, "me", "Watch later").load(null).getOrThrow().facts.deletes)
        list.throwAway(); assertNull(store.listAbout("me", "phone:1")); store.close() }
    @Test fun listsFromBeforeKeepEverythingWhenTheyLearnToBeOrdered() {
        context.deleteDatabase("before.db"); context.openOrCreateDatabase("before.db", Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE watched(scope TEXT NOT NULL,id TEXT NOT NULL,title TEXT NOT NULL,channel TEXT NOT NULL,channel_id TEXT,place INTEGER NOT NULL,length INTEGER NOT NULL,at INTEGER NOT NULL,PRIMARY KEY(scope,id))")
            db.execSQL("CREATE TABLE lists(scope TEXT NOT NULL,id TEXT NOT NULL,name TEXT NOT NULL,at INTEGER NOT NULL,PRIMARY KEY(scope,id))")
            db.execSQL("CREATE TABLE saved(scope TEXT NOT NULL,list TEXT NOT NULL,id TEXT NOT NULL,title TEXT NOT NULL,channel TEXT NOT NULL,channel_id TEXT,seconds INTEGER NOT NULL,at INTEGER NOT NULL,PRIMARY KEY(scope,list,id))")
            db.execSQL("INSERT INTO lists VALUES('me','phone:1','Boats',1)"); db.execSQL("INSERT INTO saved VALUES('me','phone:1','aaaaaaaaaaa','A','One',NULL,60,2)"); db.execSQL("INSERT INTO saved VALUES('me','phone:1','bbbbbbbbbbb','B','One',NULL,60,3)"); db.version = 2 }
        val store = WatchStore(context, "before.db"); assertEquals(listOf("B", "A"), store.inList("me", "phone:1").map { it.title }); assertEquals("Boats" to "", store.listAbout("me", "phone:1"))
        store.orderList("me", "phone:1", listOf("aaaaaaaaaaa", "bbbbbbbbbbb")); assertEquals(listOf("A", "B"), store.inList("me", "phone:1").map { it.title }); store.close(); context.deleteDatabase("before.db")
    }

    // ---- downloads

    @Test fun theLastDownloadStandsReadyAndTheSettingsGoFirst() {
        assertEquals(KeepChoice(false, 1080), firstChoice(-1, null, null)); assertEquals(KeepChoice(true, 480), firstChoice(-1, true, 480)); assertEquals(0, firstChoice(-1, true, 480).lines)
        assertEquals(KeepChoice(true, 1080), firstChoice(0, false, null)); assertEquals(KeepChoice(false, 720), firstChoice(720, false, 2160))
    }
    @Test fun theSizeIsThatOfThePictureAndItsSound() {
        val sizes = readWeights(json("""{"streamingData":{"adaptiveFormats":[{"mimeType":"video/mp4","qualityLabel":"1080p","contentLength":"1000"},{"mimeType":"video/webm","qualityLabel":"1080p60","contentLength":"800"},{"mimeType":"video/mp4","qualityLabel":"360p","contentLength":"100"},{"mimeType":"audio/mp4","contentLength":"20"},{"mimeType":"audio/webm","contentLength":"30"},{"mimeType":"video/mp4","qualityLabel":"720p"}]}}"""))
        assertEquals(mapOf(0 to 30L, 1080 to 1030L, 360 to 130L), sizes); assertEquals(30L, weightOf(sizes, 0)); assertEquals("No more than it has", 1030L, weightOf(sizes, 2160)); assertEquals(130L, weightOf(sizes, 720)); assertEquals("The smallest there is", 130L, weightOf(sizes, 240)); assertNull(weightOf(emptyMap(), 720)); assertTrue(readWeights(json("{}")).isEmpty())
    }

    /** A row as [old], but with no place in the list: what YouTube proposes for it. */
    private fun proposal(id: String) = """{"playlistVideoRenderer":{"videoId":"${id.repeat(11)}","title":{"runs":[{"text":"${id.uppercase()}"}]},"lengthText":{"simpleText":"4:05"}}}"""
    private fun leads(token: String) = """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"$token"}}}}"""
    private fun listPage(rows: String, vararg sections: String) = json("""{"metadata":{"playlistMetadataRenderer":{"title":"Boats"}},"contents":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[{"playlistVideoListRenderer":{"playlistId":"PL1","contents":[$rows]}}]}}${sections.joinToString("") { ",$it" }}]}}}""")
    @Test fun whatLeadsToProposalsIsNotMoreOfTheList() {
        val long = readPage(listPage("${old("a")},${old("b")},${leads("rest")}", leads("aside"))); assertEquals("rest", long.next); assertEquals("aside", long.proposedOn); assertEquals(2, long.videos.size)
        val short = readPage(listPage(old("a"), leads("aside"))); assertNull("The list ends here", short.next); assertEquals("aside", short.proposedOn)
        val feed = readPage(json("""{"contents":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[${proposal("a")}]}},${leads("more")}]}}}""")); assertEquals("Any other page goes on there", "more", feed.next); assertNull(feed.proposedOn)
    }
    @Test fun proposalsOnThePageItselfAreKeptApart() {
        val page = readPage(listPage("${old("a")},${old("b")}", """{"itemSectionRenderer":{"contents":[${proposal("c")},${proposal("d")}]}}""")); assertEquals(listOf("A", "B"), page.videos.map { it.title }); assertEquals(listOf("C", "D"), page.proposed.map { it.title })
        val foreign = readPage(listPage("${proposal("a")},${proposal("b")}")); assertEquals("Where no video says its place all belong to it", 2, foreign.videos.size); assertTrue(foreign.proposed.isEmpty())
    }

    private companion object {
        fun old(id: String) = """{"playlistVideoRenderer":{"videoId":"${id.repeat(11)}","title":{"runs":[{"text":"${id.uppercase()}"}]},"lengthText":{"simpleText":"4:05"},"setVideoId":"set-$id","menu":{"menuRenderer":{"items":[{"menuServiceItemRenderer":{"text":{"runs":[{"text":"Remove"}]},"serviceEndpoint":{"playlistEditEndpoint":{"playlistId":"PL1","actions":[{"action":"ACTION_REMOVE_VIDEO","setVideoId":"set-$id"}]}}}}]}}}}"""
        fun order(title: String, number: Int, chosen: Boolean) = """{"title":"$title","selected":$chosen,"serviceEndpoint":{"playlistEditEndpoint":{"playlistId":"PL1","params":"sorted","actions":[{"action":"ACTION_SET_PLAYLIST_VIDEO_ORDER","playlistVideoOrder":$number}]}}}"""
        val OLD_PAGE = """{"metadata":{"playlistMetadataRenderer":{"title":"Boats","description":"All of them"}},"header":{"playlistHeaderRenderer":{"playlistId":"PL1","privacy":"UNLISTED","editableDetails":{"canDelete":true}}},
            "contents":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"header":{"menu":{"sortFilterSubMenuRenderer":{"title":"Sort","subMenuItems":[${order("Manual", 0, false)},${order("Newest first", 1, true)}]}}},
            "contents":[{"playlistVideoListRenderer":{"playlistId":"PL1","isEditable":true,"canReorder":true,"contents":[${old("a")},${old("b")},{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"more"}}}}]}}]}}]}}}"""
        fun new(id: String, menu: String) = """{"lockupViewModel":{"contentId":"${id.repeat(11)}","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","metadata":{"lockupMetadataViewModel":{"title":{"content":"${id.uppercase()}"},"menuButton":{"onTap":$menu}}}}}"""
        val NEW_PAGE = """{"metadata":{"playlistMetadataRenderer":{"title":"Boats"}},"contents":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[
            ${new("a", """{"playlistEditEndpoint":{"playlistId":"PL1","actions":[{"action":"ACTION_REMOVE_VIDEO","setVideoId":"set-a"}]}}""")},
            ${new("z", """{"playlistEditEndpoint":{"playlistId":"WL","actions":[{"action":"ACTION_ADD_VIDEO","addedVideoId":"zzzzzzzzzzz"}]}}""")}]}}]}}}"""
    }
}
