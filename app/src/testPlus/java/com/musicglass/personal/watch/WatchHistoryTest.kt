package com.musicglass.personal.watch

import android.content.Context
import android.webkit.CookieManager
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.GUEST_SCOPE_KEY
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.ProviderWorld
import com.musicglass.personal.SavedAccounts
import com.musicglass.personal.UNVERIFIED_SCOPE_KEY
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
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

/** The history of an account: how it is read, joined with the phone's, told to YouTube and added up. Every answer is made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchHistoryTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    @After fun close() { world?.close() }
    private fun world(signedIn: Boolean = true, sync: String = "fixture-sync-A", route: (ProviderWorld.Call) -> ProviderWorld.Reply): ProviderWorld = ProviderWorld(context, signedIn, sync).also { it.route = route; world = it }
    private fun wait(what: () -> Boolean) { val end = System.nanoTime() + 5_000_000_000; while (!what() && System.nanoTime() < end) Thread.sleep(10); assertTrue(what()) }
    private val today = LocalDate.of(2026, 12, 25)

    private fun video(id: String, title: String, length: String = "10:00", watched: Int = 50, token: String? = null) = """{"videoRenderer":{"videoId":"$id","title":{"runs":[{"text":"$title"}]},"lengthText":{"simpleText":"$length"},"thumbnailOverlays":[{"thumbnailOverlayResumePlaybackRenderer":{"percentDurationWatched":$watched}}],
        "menu":{"menuRenderer":{"items":[{"menuServiceItemRenderer":{"icon":{"iconType":"PLAYLIST_ADD"},"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"wrong"}}}}${token?.let { """,{"menuServiceItemRenderer":{"icon":{"iconType":"DELETE"},"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"$it"}}}}""" }.orEmpty()}]}}}}"""
    private fun day(title: String?, vararg items: String) = """{"itemSectionRenderer":{${title?.let { """"header":{"itemSectionHeaderRenderer":{"title":{"runs":[{"text":"$it"}]}}},""" }.orEmpty()}"contents":[${items.joinToString(",")}]}}"""
    private fun more(token: String) = """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"$token"}}}}"""
    private fun button(icon: String, token: String, target: String = "") = """{"buttonRenderer":{"icon":{"iconType":"$icon"},"targetId":"$target","navigationEndpoint":{"confirmDialogEndpoint":{"content":{"confirmDialogRenderer":{"confirmEndpoint":{"feedbackEndpoint":{"feedbackToken":"$token"}}}}}}}}"""
    private fun page(sections: String, beside: String = "") = Json.parseToJsonElement("""{"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[$sections]}}}}],"secondaryContents":{"browseFeedActionsRenderer":{"contents":[$beside]}}}}}""")
    private val short = """{"reelShelfRenderer":{"title":{"runs":[{"text":"Shorts"}]},"items":[{"shortsLockupViewModel":{"onTap":{"innertubeCommand":{"reelWatchEndpoint":{"videoId":"ssssssssss1"}}},"overlayMetadata":{"primaryText":{"content":"A knot"}},"menuOnTap":{"innertubeCommand":{"showSheetCommand":{"x":{"listItemViewModel":{"leadingImage":{"sources":[{"clientResource":{"imageName":"DELETE"}}]},"rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"feedbackEndpoint":{"feedbackToken":"gone-s"}}}}}}}}}}}}]}}"""
    private val beside = listOf(button("DELETE", "clear-w"), button("PAUSE_OUTLINED", "pause-w", "history-watch-pause-resume-toggle"), button("DELETE", "clear-s"), button("PAUSE_OUTLINED", "pause-s", "history-search-pause-resume-toggle")).joinToString(",")

    // ---- Reading

    @Test fun theDaysStayTogetherWithWhatEachEntryIsForgottenBy() {
        val read = readPast(page(listOf(day("Today", short, video("aaaaaaaaaa1", "Sails", token = "gone-a")), day("Yesterday", video("aaaaaaaaaa2", "Ropes")), more("N1")).joinToString(","), beside))
        assertEquals(listOf("Today", "Yesterday"), read.days.map { it.title }); assertEquals(listOf("ssssssssss1", "aaaaaaaaaa1"), read.days[0].entries.map { it.id }); assertEquals(listOf("gone-s", "gone-a"), read.days[0].entries.map { it.forget })
        assertNull("Only what is marked as removing counts", read.days[1].entries.single().forget); assertTrue(read.days[0].entries[0].brief); assertEquals(50, (read.days[0].entries[1].item as WatchVideo).watched); assertEquals("N1", read.next)
        assertEquals("clear-w", read.clear); assertEquals("pause-w", read.pause); assertNull(read.resume)
    }
    @Test fun theButtonsForSearchesAreNeverTakenForThoseOfVideos() {
        val swapped = listOf(button("DELETE", "clear-s"), button("PAUSE_OUTLINED", "pause-s", "history-search-pause-resume-toggle"), button("DELETE", "clear-w"), button("PLAY_OUTLINED", "go-w", "history-watch-pause-resume-toggle")).joinToString(",")
        val read = readPast(page("", swapped)); assertEquals("clear-w", read.clear); assertEquals("go-w", read.resume); assertNull(read.pause)
        assertNull(readPast(page("", listOf(button("DELETE", "clear-s"), button("PAUSE_OUTLINED", "pause-s", "history-search-pause-resume-toggle")).joinToString(","))).clear)
    }
    @Test fun aDayGoesOnInTheNextAnswer() {
        val first = readPast(page(day("Today", video("aaaaaaaaaa1", "A")) + "," + more("N1")))
        val rest = readPast(Json.parseToJsonElement("""{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[${day(null, video("aaaaaaaaaa1", "A"), video("aaaaaaaaaa2", "B"))},${day("Yesterday", video("aaaaaaaaaa1", "A"))},${more("N2")}]}}]}"""))
        val all = first.then(rest); assertEquals(listOf("Today" to 2, "Yesterday" to 1), all.days.map { it.title to it.entries.size }); assertEquals("N2", all.next); assertNull("The same again would never end", all.then(rest).next)
    }
    @Test fun anUnknownAnswerIsAnEmptyPage() { listOf("{}", "[]", """{"contents":{"messageRenderer":{"text":{"simpleText":"x"}}}}""").forEach { assertEquals(PastPage(), readPast(Json.parseToJsonElement(it))) }; assertEquals(PastPage(), readPast(null)) }
    @Test fun theLogTellsNoTitle() { val root = page(day("Today", video("aaaaaaaaaa1", "Secret boats"))); val shape = pastShape(root, readPast(root)); assertTrue(shape, "videos=1" in shape); assertFalse("Secret" in shape || "aaaaaaaaaa1" in shape) }
    @Test fun theNamesOfDaysBecomeDates() {
        assertEquals(today, dayOf("Today", today)); assertEquals(today.minusDays(1), dayOf("Yesterday", today)); assertEquals(LocalDate.of(2026, 12, 21), dayOf("Monday", today)); assertEquals(today.minusDays(7), dayOf("Friday", today))
        assertEquals(LocalDate.of(2026, 12, 14), dayOf("Dec 14", today)); assertEquals(LocalDate.of(2025, 12, 28), dayOf("Dec 28", today)); assertEquals(LocalDate.of(2024, 5, 3), dayOf("May 3, 2024", today)); assertEquals(LocalDate.of(2024, 5, 3), dayOf("3 May 2024", today)); assertNull(dayOf("Long ago", today)); assertNull(dayOf("", today))
    }

    // ---- With the phone's own list

    private val zone: ZoneId = ZoneOffset.UTC
    private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun place(id: String, at: Long, lengthMs: Long = 600_000) = WatchPlace(WatchVideo(id, id), 60_000, lengthMs, at)
    private fun entry(id: String) = PastEntry(WatchVideo(id, id), "gone-$id")
    @Test fun whatWasJustWatchedStandsOnTopOnce() {
        val theirs = listOf(PastDay("Today", listOf(entry("b"), entry("a"))), PastDay("Yesterday", listOf(entry("c")))); val here = listOf(place("a", at(today, 12)), place("new", at(today, 11)), place("b", at(today, 8)), place("c", at(today.minusDays(1), 9)))
        val all = mergedPast(theirs, here, since = at(today, 10), today, zone); assertEquals(listOf("a", "new", "b"), all[0].entries.map { it.id }); assertEquals("gone-a", all[0].entries[0].forget); assertEquals(theirs[1], all[1]); assertEquals(2, all.size)
        val before = listOf(PastDay("Yesterday", listOf(entry("a")))); val added = mergedPast(before, here, at(today, 10), today, zone); assertEquals(listOf("a", "new", "b"), added[0].entries.map { it.id }); assertEquals(before, added.drop(1)); assertEquals(theirs, mergedPast(theirs, emptyList(), 0, today, zone))
    }
    @Test fun aSearchKeepsTheDaysThatHoldIt() {
        val days = listOf(PastDay("Today", listOf(PastEntry(WatchVideo("a", "Sailing north", "Boats")), PastEntry(WatchShort("s", "Sailing")))), PastDay("Yesterday", listOf(entry("c"))))
        assertEquals(listOf("a"), days.fitting("boats sail", null, true).single().entries.map { it.id }); assertEquals(listOf("s"), days.fitting("", true, true).single().entries.map { it.id }); assertEquals(2, days.fitting("", null, false).size)
    }

    // ---- Whose it is

    @Test fun whatWasWatchedBeforeTheAccountWasKnownMovesToItAlone() { val store = WatchStore(context, null); val prefs = context.getSharedPreferences("settle", Context.MODE_PRIVATE); prefs.edit().clear().commit()
        fun saw(scope: String, id: String, at: Long) = store.watched(scope, ProviderTrack(id, id, "", null), 60_000, 600_000, at)
        fun has(scope: String) = store.places(scope).map { it.video.id }.sorted()
        saw(UNVERIFIED_SCOPE_KEY, "old00000001", 50); assertEquals(0, store.settleOwner(prefs, UNVERIFIED_SCOPE_KEY, "one", 100)); saw(UNVERIFIED_SCOPE_KEY, "new00000001", 150)
        assertEquals("Another sign-in gets nothing", 0, store.settleOwner(prefs, "account-b", "two", 200)); assertEquals(emptyList<String>(), has("account-b")); assertEquals(0, store.settleOwner(prefs, GUEST_SCOPE_KEY, "one", 200)); assertEquals(0, store.settleOwner(prefs, "account-a", null, 200))
        assertEquals(1, store.settleOwner(prefs, "account-a", "one", 200)); assertEquals(listOf("new00000001"), has("account-a")); assertEquals(listOf("old00000001"), has(UNVERIFIED_SCOPE_KEY)); assertEquals("Only once", 0, store.settleOwner(prefs, "account-a", "one", 300)); store.close()
    }
    @Test fun theLaterOfTwoEntriesIsKept() { val store = WatchStore(context, null); fun saw(scope: String, id: String, at: Long) = store.watched(scope, ProviderTrack(id, id, "", null), 60_000, 600_000, at)
        saw("a", "x0000000001", 10); saw("b", "x0000000001", 20); saw("a", "y0000000001", 40); saw("b", "y0000000001", 30); store.move("a", "b", 0); assertEquals(mapOf("x0000000001" to 20L, "y0000000001" to 40L), store.places("b").associate { it.video.id to it.at }); assertTrue(store.places("a").isEmpty()); store.close() }

    // ---- Told to YouTube

    @Test fun onlyWhatWasSeenIsAPart() { val parts = SeenParts(); parts.goes(0, 0); for (s in 1..10) parts.goes(s * 1_000L, s * 1_000L); parts.goes(300_000, 11_000); parts.goes(301_000, 12_000); parts.goes(301_000, 60_000); parts.goes(303_000, 62_000)
        assertEquals(13_000L, parts.seenMs); assertEquals(listOf(SeenPart(0, 10_000), SeenPart(300_000, 303_000)), parts.take()); assertEquals(emptyList<SeenPart>(), parts.take()); parts.goes(305_000, 64_000); assertEquals(listOf(SeenPart(303_000, 305_000)), parts.take()) }
    @Test fun aFasterPaceIsNoJump() { val parts = SeenParts(); parts.goes(60_000, 0, 2f); parts.goes(70_000, 5_000, 2f); assertEquals(listOf(SeenPart(60_000, 70_000)), parts.take()); parts.drop(); parts.goes(80_000, 9_000); assertEquals(emptyList<SeenPart>(), parts.take()) }
    @Test fun thePlayersNumberIsTheKeptOneOrADay() { assertEquals(20_801, playerStamp("""{"a":1,"signatureTimestamp":20801}""", 0)); assertEquals(20_801, playerStamp("""{"signatureTimestamp":20801123}""", 0)); assertEquals(20_810, playerStamp(null, 20_812 * 86_400_000L)) }

    private val tracking = """{"playabilityStatus":{"status":"OK"},"playbackTracking":{"videostatsPlaybackUrl":{"baseUrl":"https://s.youtube.com/api/stats/playback?docid=a"},"videostatsWatchtimeUrl":{"baseUrl":"https://s.youtube.com/api/stats/watchtime?docid=a"}}}"""
    private fun report(w: ProviderWorld) = WatchTold(WatchActs(w.provider.sessionManager), CoroutineScope(Dispatchers.Unconfined), { 20_801 })
    private fun ProviderWorld.stats(what: String) = calls.filter { it.endpoint == "/api/stats/$what" }
    @Test fun aVideoIsToldWhenItBeganAndWhatWasSeenOfItWhenItIsLeft() { val w = world { ProviderWorld.Reply(if (it.endpoint == "player") tracking else "") }; val report = report(w); fun tick(s: Int, id: String? = "aaaaaaaaaa1") = report.tick(id, s * 1_000L, 200_000, true, 1f, s * 1_000L)
        for (s in 0..9) tick(s); assertTrue("A wrong tap is not told", w.calls.isEmpty()); tick(10); wait { w.stats("playback").size == 1 }; val asked = w.calls.first(); assertEquals("20801", asked.body["playbackContext"]["contentPlaybackContext"]["signatureTimestamp"].string); assertEquals("www.youtube.com", w.stats("playback").single().host); Thread.sleep(100)
        for (s in 11..15) tick(s); tick(15, null); wait { w.stats("watchtime").size == 1 }; val told = w.stats("watchtime").single(); assertEquals("0.000", told.query["st"]); assertEquals("15.000", told.query["et"]); assertEquals("200.000", told.query["len"]); assertEquals("1", told.query["final"]); assertEquals(w.stats("playback").single().query["cpn"], told.query["cpn"])
    }
    @Test fun nothingIsToldInPrivate() { val w = world { ProviderWorld.Reply(tracking) }; val report = report(w); for (s in 0..30) report.tick("aaaaaaaaaa1", s * 1_000L, 200_000, true, 1f, s * 1_000L, why = "private"); report.tick(null, 0, 0, false, 1f, 31_000); Thread.sleep(100); assertTrue(w.calls.isEmpty()) }
    @Test fun whatWasSeenUnderOneSignInIsNotToldToTheNext() { var signIn = 1; val w = world { ProviderWorld.Reply(if (it.endpoint == "player") tracking else "") }; val report = WatchTold(WatchActs(w.provider.sessionManager), CoroutineScope(Dispatchers.Unconfined), { 20_801 }, revision = { signIn }); fun tick(s: Int) = report.tick("aaaaaaaaaa1", s * 1_000L, 200_000, true, 1f, s * 1_000L)
        for (s in 0..9) tick(s); signIn = 2; for (s in 10..18) tick(s); Thread.sleep(100); assertTrue(w.calls.isEmpty()); tick(19); tick(20); wait { w.stats("playback").size == 1 } }
    @Test fun aReportNamesItsChannelAndNeverGoesToAnother() = runBlocking {
        fun asked(who: String): Pair<ProviderWorld, WatchActs> = world(sync = "123") { ProviderWorld.Reply(if (it.endpoint == "player") """{"responseContext":{"mainAppWebResponseContext":{"datasyncId":"$who"}},""" + tracking.drop(1) else "") }.let { it to WatchActs(it.provider.sessionManager) }
        val (w, acts) = asked("123||9"); assertTrue(acts.begun(acts.ticket("aaaaaaaaaa1", 20_801).getOrThrow(), 0).isSuccess); assertEquals("123", w.stats("playback").single().headers.first { it.first == "X-Goog-PageId" }.second)
        // The address names the account too, as YouTube's own player does: the headers alone left it with the first one.
        assertEquals("123", w.stats("playback").single().query["pageid"]); assertEquals("0", w.stats("playback").single().query["authuser"]); w.close()
        val (first, own) = asked("123||"); assertNull(own.ticket("aaaaaaaaaa1", 20_801).getOrThrow().page); first.close()
        val (other, theirs) = asked("9||"); assertTrue(theirs.ticket("aaaaaaaaaa1", 20_801).isFailure); assertEquals(1, other.calls.size)
    }
    @Test fun aWatchedVideoIsForgottenOnlyWhenYouTubeSaysSo() = runBlocking { var answer = """{"feedbackResponses":[{"isProcessed":true}]}"""; val w = world { ProviderWorld.Reply(answer) }; val acts = WatchActs(w.provider.sessionManager)
        assertTrue(acts.past("gone").isSuccess); assertEquals("feedback", w.calls.last().endpoint); assertEquals("gone", w.calls.last().body["feedbackTokens"].list.single().string); answer = "{}"; assertTrue(acts.past("gone").isFailure); assertEquals("Never tried twice", 2, w.calls.size) }

    // ---- Earlier searches

    private fun site(index: String = "0", brand: String? = null, sync: String? = "123", token: String = "TOK") = """<html>${sync?.let { "\"DATASYNC_ID\":\"$it||\"," }.orEmpty()}${brand?.let { "\"DELEGATED_SESSION_ID\":\"$it\"," }.orEmpty()}"SBOX_SETTINGS":{"PSUGGEST_TOKEN":"$token","SESSION_INDEX":"$index"},"x":{}"""
    private val own = """x(["",[["Sails",0,[39]]]])"""
    private fun ProviderWorld.asked() = calls.filter { it.endpoint.endsWith("search") }
    private fun ProviderWorld.Call.cookie() = headers.firstOrNull { it.first == "Cookie" }?.second.orEmpty()
    @Test fun cookiesAloneWithThePagesTokenAreEnough() = runBlocking { val w = world(sync = "123") { ProviderWorld.Reply(if (it.endpoint.endsWith("search")) own else site()) }; val past = WatchPast(w.provider.sessionManager)
        assertEquals(listOf("Sails"), past.asked().map { it.words }); assertFalse(past.missing); assertEquals(listOf("/account", "/complete/search"), w.calls.map { it.endpoint }); assertTrue(w.calls.all { it.host == "www.youtube.com" }); assertNull(w.calls.last().headers.firstOrNull { it.first == "Authorization" }); assertEquals("TOK", w.calls.last().query["tok"])
        assertEquals("The first account is named too", listOf("0", "0"), w.calls.map { it.query["authuser"] })
        val address = checkNotNull(past.forgetting(AskedBefore("Sails"))); assertTrue(WatchActs(w.provider.sessionManager).forgetSearch(address).isSuccess); assertEquals("/complete/deleteitems", w.calls.last().endpoint); assertEquals("Sails", w.calls.last().query["delq"]); assertEquals("TOK", w.calls.last().query["tok"]); past.forgot("sails"); assertTrue(past.last.isEmpty()) }
    @Test fun whatIsTypedFindsSearchesFromLongAgo() = runBlocking { val w = world(sync = "123") { ProviderWorld.Reply(if (it.endpoint.endsWith("search")) (if (it.query["q"] == "kn") """x(["kn",[["knots",35,[]],["knitting",0,[512]]]])""" else own) else site()) }; val past = WatchPast(w.provider.sessionManager)
        assertTrue("Nobody is asked before it is known whose they are", past.matching("kn").isEmpty()); assertTrue(w.calls.isEmpty()); past.asked()
        assertEquals("Only the account's own", listOf("knots"), past.matching(" kn").map { it.words }); assertEquals("2", w.calls.last().query["cp"]); assertEquals("TOK", w.calls.last().query["tok"]); assertEquals(3, w.calls.size) }
    private fun asks(range: Iterable<Int>) = range.map { AskedBefore("s$it") }
    @Test fun olderSearchesStayBehindTheLatestFew() {
        val was = asks(4..20)
        assertEquals(asks(3..20), withOlder(asks(3..12), was)); assertEquals("A short answer is all there is", asks(3..4), withOlder(asks(3..4), was)); assertEquals("Nothing in common", asks(30..39), withOlder(asks(30..39), was))
        assertEquals("What was deleted at YouTube goes", asks(listOf(3) + (5..13)), withOlder(asks(listOf(3) + (5..11)), asks(4..13)))
        assertEquals(listOf("knots", "old knees"), earlierFor("Kn", listOf("boats", "knots", "kn"), listOf("Knots", "old knees"))); assertTrue(earlierFor(" ", listOf("a"), listOf("b")).isEmpty())
    }
    /** Of another place in the cookies, of another channel, and one that does not say whose it is. */
    @Test fun onlyAPageThatProvesToBeThisAccountsIsEverUsed() = runBlocking { for (page in listOf(site("2"), site("0", "999"), site(sync = "9"), site(sync = null))) { val w = world(sync = "123") { ProviderWorld.Reply(if (it.endpoint.endsWith("search")) own else page) }; val past = WatchPast(w.provider.sessionManager)
        assertTrue(past.asked().isEmpty()); assertTrue(page, w.asked().isEmpty()); assertTrue(past.missing); assertNull(past.forgetting(AskedBefore("Sails"))); val before = w.calls.size; past.asked(); assertEquals("Nor is it asked for again at once", before, w.calls.size)
        w.route = { ProviderWorld.Reply(if (it.endpoint.endsWith("search")) own else site()) }; assertEquals("Unless the user wants it", listOf("Sails"), past.asked(again = true).map { it.words }); assertFalse(past.missing); w.close() } }
    /** What happened on the owner's phone: with two accounts YouTube showed the pages of the one it had seen last. */
    @Test fun whereYouTubeRemembersTheOtherAccountItIsAskedWithoutThatMemory() = runBlocking { fun remembers(call: ProviderWorld.Call) = "LOGIN_INFO" in call.cookie()
        val w = world(sync = "123") { ProviderWorld.Reply(if (it.endpoint.endsWith("search")) (if (it.query["client"] == "youtube" && it.headers.none { h -> h.first == "Authorization" }) """x(["",[],{}])""" else own).replace("Sails", if (it.query["tok"] == "TOK" && !remembers(it)) "Sails" else "Theirs") else if (remembers(it)) site(sync = "9", token = "THEIRS") else site()) }
        CookieManager.getInstance().setCookie("https://music.youtube.com", "LOGIN_INFO=other"); w.provider.sessionManager.refreshAccount(); val past = WatchPast(w.provider.sessionManager)
        assertEquals(listOf("Sails"), past.asked().map { it.words }); assertTrue("The usual question came first", remembers(w.calls.first())); assertTrue("Also the signed ones", w.asked().size > 1); assertTrue(w.asked().all { it.query["tok"] == "TOK" && !remembers(it) && "SAPISID" in it.cookie() }) }
    @Test fun anAccountsOtherChannelIsAskedForByItsName() = runBlocking { val w = world(sync = "123") { ProviderWorld.Reply(if (it.endpoint.endsWith("search")) own else if (it.query["pageid"] == "123") site(brand = "123", sync = "123") else site(sync = "9")) }; val past = WatchPast(w.provider.sessionManager)
        assertEquals(listOf("Sails"), past.asked().map { it.words }); assertEquals("123", w.calls.last().headers.first { it.first == "X-Goog-PageId" }.second); assertEquals("123", past.page) }
    @Test fun thePageMayNotLeadElsewhereWithTheCookies() = runBlocking { val w = world(sync = "123") { ProviderWorld.Reply("", if (it.endpoint.endsWith("search")) 200 else 302, headers = mapOf("Location" to "https://accounts.example.org/in")) }; WatchPast(w.provider.sessionManager).asked(); assertTrue(w.calls.all { it.host.endsWith("youtube.com") }) }
    @Test fun eachAccountsSearchesAreKeptApartAndGoWithTheSignIn() { val keep = PastKeep(context); fun held(words: String) = PastHeld(FieldKeys("T", null, "0", null, "1", bare = true), 5, listOf(AskedBefore(words)))
        keep.keep("aa.one", held("Boats")); keep.keep("aa.two", held("Knots")); assertEquals("Boats", keep.of("aa.one")!!.lines.single().words); assertEquals("Knots", keep.of("aa.two")!!.lines.single().words); assertTrue(keep.of("aa.two")!!.keys!!.bare); assertNull(keep.of("aa.three"))
        keep.wipe("aa.two"); assertNull(keep.of("aa.two")); assertNotNull(keep.of("aa.one")); assertNull("Another sign-in", keep.of("bb.one")); assertNull("What was the old one's is gone", keep.of("aa.one")) }
    @Test fun whatIsSearchedForInRiffStaysWithItsAccount() { val w = world(sync = "123") { ProviderWorld.Reply("{}") }; val session = w.provider.sessionManager; val kept = context.getSharedPreferences("watch", Context.MODE_PRIVATE); kept.edit().clear().commit()
        val first = settledWords(context, "account-a", session); keepWords(context, first, listOf("Boats")); keepGone(context, first, listOf("rain")); keepPicture(context, first, "Boats", "aaaaaaaaaaa", listOf("Boats"))
        val second = settledWords(context, "account-b", session); assertTrue(recentWords(context, second).isEmpty() && goneWords(context, second).isEmpty() && wordPictures(context, second).isEmpty()); assertEquals(listOf("Boats"), recentWords(context, settledWords(context, "account-a", session)))
        val unknown = settledWords(context, UNVERIFIED_SCOPE_KEY, session); assertFalse(unknown == UNVERIFIED_SCOPE_KEY); keepWords(context, unknown, listOf("Early")); assertEquals(listOf("Early", "Boats"), recentWords(context, settledWords(context, "account-a", session))); assertTrue(recentWords(context, unknown).isEmpty()) }
    @Test fun theOneListOfAllGoesToAnOnlyAccountAndElseToNobody() { val w = world(sync = "123") { ProviderWorld.Reply("{}") }; val session = w.provider.sessionManager; val kept = context.getSharedPreferences("watch", Context.MODE_PRIVATE); val accounts = SavedAccounts(context)
        kept.edit().clear().putString("searches", "Boats\nKnots").commit(); assertEquals(listOf("Boats", "Knots"), recentWords(context, settledWords(context, "account-a", session))); assertFalse(kept.contains("searches"))
        listOf("one", "two").forEach { accounts.used(it, it, null, 1) }; kept.edit().clear().putString("searches", "Boats").commit(); assertTrue(recentWords(context, settledWords(context, "account-a", session)).isEmpty()); assertFalse(kept.contains("searches")) }

    // ---- Time watched

    @Test fun youTubesOwnNumbersAreReadFromItsWords() {
        fun text(said: String) = """{"x":{"runs":[{"text":"$said"}]}}"""
        val root = Json.parseToJsonElement("""{"contents":[${listOf("Time watched", "Today", "1 hr, 5 min", "Yesterday", "45 min", "Last 7 days", "8 hours 10 minutes", "Daily average", "1h 10m").joinToString(",") { text(it) }}]}"""); val time = checkNotNull(readTimeWatched(root))
        assertEquals(65 * 60_000L, time.today); assertEquals(45 * 60_000L, time.yesterday); assertEquals(490 * 60_000L, time.week); assertEquals(70 * 60_000L, time.average); assertEquals(TimeFrom.YouTube, time.from); assertFalse(time.guessed)
        assertNull(readTimeWatched(Json.parseToJsonElement("{}"))); assertNull("One number may be anything", readTimeWatched(Json.parseToJsonElement("""[${text("Today")},${text("5 min")}]"""))); assertNull(spentIn("7 days")); assertEquals(0L, spentIn("30 sec"))
    }
    @Test fun theHistoryIsAddedUpByDay() {
        val days = listOf(PastDay("Today", listOf(PastEntry(WatchVideo("a", "a", seconds = 600, watched = 50)), PastEntry(WatchShort("s", "s")))), PastDay("Yesterday", listOf(PastEntry(WatchVideo("b", "b", seconds = 100, watched = 100)), PastEntry(WatchVideo("l", "l", live = true)))), PastDay("Dec 10", listOf(PastEntry(WatchVideo("c", "c", seconds = 900, watched = 100)))))
        val sums = estimated(days, today); assertEquals(listOf(0L, 0L, 0L, 0L, 0L, 100_000L, 330_000L), sums); assertTrue(coversWeek(days, today)); assertFalse(coversWeek(days.take(2), today))
        val time = timeOf(sums, TimeFrom.Estimate); assertEquals(430_000L, time.week); assertEquals(100_000L, time.yesterday); assertTrue(time.guessed); assertNotNull(time.days)
    }
}
