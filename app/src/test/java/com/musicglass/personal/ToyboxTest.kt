package com.musicglass.personal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Toybox (0.46.0): the facts of a year from small made-up histories, and what the page may be given and may say. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ToyboxTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val name = "toybox-${UUID.randomUUID()}.db"
    private lateinit var db: LibraryStateDb
    private lateinit var history: HistoryRepository
    private var now = 0L
    private var serial = 0
    private val zone = TimeZone.getDefault()
    private var here: ZoneId = ZoneOffset.UTC

    @Before fun open() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        context.getSharedPreferences("toybox", Context.MODE_PRIVATE).edit().clear().commit()
        db = LibraryStateDb(context, name)
        history = HistoryRepository(db, ScopeEpochs(db).also { it.warm() }, { now })
    }
    @After fun close() { db.close(); context.deleteDatabase(name); TimeZone.setDefault(zone) }

    private fun play(at: LocalDateTime, song: Int, artist: String = "Artist ${song % 7}", minutes: Long = 4, title: String = "Song $song", music: Boolean = true, ended: Int = EncoreEnded.FINISHED, art: String? = "https://lh3.example/cover$song") {
        now = at.toInstant(ZoneOffset.UTC).toEpochMilli()
        val entry = HistoryEntry("yt:song%07d".format(song), title, artist, art, now, music, "e-%06d".format(serial++), 240_000L, album = "Album ${song % 5}", source = EncoreSource.STREAM)
        history.record(entry, history.ticket("owner"))
        history.addListened("owner", entry.eventId, minutes * 60_000L, now)
        history.markEnded("owner", entry.eventId, ended)
    }
    private fun encore() = EncoreRepository(db, { here })
    private fun toybox(genres: Map<String, List<String>> = emptyMap()) = ToyboxRepository(db, encore(), ToyboxMemory(context), { genres }, { here })
    private val end = LocalDateTime.parse("2026-12-20T12:00")
    private fun facts(at: LocalDateTime = end, name: String = "Sam Example"): JsonObject? =
        toybox().facts(listOf("owner"), 2026, at.toInstant(ZoneOffset.UTC).toEpochMilli(), name, sound = true)?.also { Json.parseToJsonElement(it.toString()) }
    private fun JsonObject.number(key: String) = getValue(key).jsonPrimitive.int
    private fun JsonObject.days() = getValue("D").jsonArray.map { it.jsonPrimitive.int }

    /** Songs [from]..: one an hour from [start]'s ten in the morning, [perDay] of them each day. */
    private fun listen(start: String, days: Int, perDay: Int = 6, songs: Int = 40) = repeat(days) { d ->
        repeat(perDay) { i -> play(LocalDate.parse(start).plusDays(d.toLong()).atTime(10 + i, 5), (d * perDay + i) % songs) }
    }

    @Test fun everyTotalIsTheOneTheEncorePageShows() {
        listen("2026-10-03", 50)
        val page = encore().summary(listOf("owner"), EncorePeriod(EncoreRange.Year, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)), end.toInstant(ZoneOffset.UTC).toEpochMilli())
        val facts = facts()!!
        assertEquals((page.listenedMs / 60_000).toInt(), facts.number("total"))
        assertEquals(page.plays, facts.number("playsAll")); assertEquals(page.artists, facts.number("arts"))
        assertEquals(facts.number("total"), facts.days().sum())
        assertEquals(50, facts.days().count { it > 0 })
        assertEquals(50, facts.number("streakN"))
        assertEquals(page.top(EncoreKind.ARTIST).first().title, facts.toyText("art"))
        assertEquals(5, facts.getValue("songs").jsonArray.size)
        assertEquals("Sam", facts.toyText("name"))
    }
    @Test fun someoneWhoJoinedInAutumnIsNotToldOfAWholeYear() {
        listen("2026-10-03", 20)
        val facts = facts()!!
        assertEquals("true", facts.toyText("short")); assertEquals("Since 3 October", facts.toyText("since"))
        assertEquals("null", facts.getValue("eras").toString()); assertEquals("null", facts.getValue("shift").toString()); assertEquals(0, facts.number("newA"))
    }
    @Test fun tooLittleIsNoStoryAtAll() {
        listen("2026-11-01", 2, songs = 12)
        assertNull(facts()); assertFalse(toybox().ready(listOf("owner"), 2026))
        assertFalse("nobody has listened", toybox().ready(listOf("nobody"), 2026))
        listen("2026-11-05", 14)
        assertNotNull(facts()); assertTrue(toybox().ready(listOf("owner"), 2026))
        assertFalse("another year", toybox().ready(listOf("owner"), 2025))
    }
    @Test fun oneLongDayOfOneArtistIsStillAYear() {
        repeat(80) { play(LocalDateTime.parse("2026-12-05T08:00").plusMinutes(it * 5L), it % 35, artist = "Only One") }
        val facts = facts()!!
        assertEquals(1, facts.number("arts")); assertEquals(1, facts.number("streakN")); assertEquals(100, facts.number("share"))
        assertEquals(1, facts.days().count { it > 0 }); assertEquals(emptyList<Any>(), facts.getValue("others").jsonArray.toList())
        assertEquals(listOf(LocalDate.parse("2026-12-05").dayOfYear - 1), facts.getValue("fan").jsonArray.map { it.jsonPrimitive.int })
    }
    @Test fun podcastsAreNotMusic() {
        repeat(60) { play(LocalDateTime.parse("2026-11-01T08:00").plusHours(it * 3L), it, minutes = 30, music = false) }
        assertFalse(toybox().ready(listOf("owner"), 2026)); assertNull(facts())
    }
    @Test fun aMonthWithoutMusicIsAGapNotAFault() {
        listen("2026-01-04", 30); listen("2026-03-10", 30); listen("2026-08-01", 60)
        val facts = facts()!!
        assertEquals("false", facts.toyText("short"))
        val february = facts.days().subList(31, 59)
        assertTrue(february.drop(3).all { it == 0 }); assertEquals(60, facts.number("streakN"))
    }
    @Test fun midnightAndAnotherTimeZoneMoveTheDayNotTheTotal() {
        listen("2026-10-01", 30); play(LocalDateTime.parse("2026-11-20T23:30"), 1); play(LocalDateTime.parse("2026-12-31T23:59"), 2)
        val at = LocalDateTime.parse("2027-01-04T10:00")
        val home = facts(at)!!
        assertTrue(home.days()[LocalDate.parse("2026-11-20").dayOfYear - 1] > 0); assertTrue(home.days().last() > 0)
        here = ZoneId.of("Asia/Kolkata")
        val away = facts(at)!!
        // Encore keeps the day a play was made on, so the total of a year does not change with a journey.
        assertEquals(home.number("total"), away.number("total"))
    }
    @Test fun aLeapYearFitsTheTwelveMonths() {
        repeat(120) { play(LocalDateTime.parse("2028-02-01T08:00").plusDays(it * 3L).coerceAtMost(LocalDateTime.parse("2028-12-31T20:00")), it % 40) }
        val facts = toybox().facts(listOf("owner"), 2028, LocalDateTime.parse("2029-01-02T08:00").toInstant(ZoneOffset.UTC).toEpochMilli(), "", sound = false)!!
        assertEquals(365, facts.days().size); assertEquals(365, facts.getValue("di").jsonArray.size)
    }

    @Test fun awkwardNamesArriveAsTheyAre() {
        val titles = listOf("</script><script>alert(1)</script>", "\"quoted\" \\ back", "नमस्ते दुनिया", "شجرة", "🎈🎈", "a\u2028b", " ", "x".repeat(400))
        repeat(120) { i -> play(LocalDateTime.parse("2026-11-01T08:00").plusHours(i * 5L), i % 40, artist = "<b>A & B</b>", title = titles.getOrNull(i % 40) ?: "Song ${i % 40}") }
        val facts = facts(name = "\"<i>Zoë</i>")!!
        val back = Json.parseToJsonElement(toyboxScript(facts).removePrefix("const FACTS=").removeSuffix(";")).jsonObject
        assertEquals(facts, back)
        fun texts(e: kotlinx.serialization.json.JsonElement): List<String> = when (e) {
            is JsonObject -> e.values.flatMap(::texts); is JsonArray -> e.flatMap(::texts); else -> listOf(e.jsonPrimitive.content) }
        assertTrue(texts(back).all { it.length <= TOY_TEXT })
    }

    /** Every fact the app works out has words in the page, and none of them is a scene that is never shown. */
    @Test fun thePageHasWordsForEveryFact() {
        val source = File("src/main/java/com/musicglass/personal").listFiles()!!.filter { it.name.startsWith("Toybox") }.joinToString("\n") { it.readText() }
        val made = Regex("""(?:put|list)\("([a-z0-9]+)["]""").findAll(source).map { it.groupValues[1] }.toSet()
        val copy = File("src/main/assets/toybox/copy.js").readText()
        val words = Regex("""(?m)^\s*"?([a-z0-9]+)"?:\s*\(f""").findAll(copy).map { it.groupValues[1] }.toSet() +
            Regex("""q\.([a-z0-9]{3,})""").findAll(File("src/main/assets/toybox/cat.js").readText() + File("src/main/assets/toybox/year.js").readText()).map { it.groupValues[1] }
        val never = Regex(""""([a-z0-9]+)":"(?:never|tempo)""").findAll(copy.substringAfter("NEEDS")).map { it.groupValues[1] }.toSet()
        assertTrue("found ${made.size} facts and ${words.size} words", made.size > 60 && words.size > 60 && never.size > 10)
        assertEquals(emptySet<String>(), made - words); assertEquals(emptySet<String>(), made intersect never)
    }
    @Test fun theFilesThePageAsksForAreThereAndNothingElseIsServed() {
        val dir = File("src/main/assets/toybox")
        val asked = listOf("index.html", "plain.html").flatMap { Regex("""(?:src|href)="([^"]+)"""").findAll(File(dir, it).readText()).map { m -> m.groupValues[1] } } +
            Regex("""url\(["']?([^"')]+)""").findAll(dir.listFiles()!!.filter { it.extension == "css" }.joinToString { it.readText() }).map { it.groupValues[1] }
        asked.distinct().filterNot { it.startsWith("data:") }.forEach { assertEquals(it, toyboxFile(TOYBOX_ORIGIN + it)); assertTrue(it, it == "facts.js" || it == "inter.ttf" || File(dir, it).exists()) }
        listOf("https://example.com/index.html", TOYBOX_ORIGIN + "../secret", TOYBOX_ORIGIN, "file:///android_asset/toybox/index.html", TOYBOX_ORIGIN + "index.html?x").forEach { assertNull(it, toyboxFile(it)) }
        dir.listFiles()!!.forEach { assertFalse(it.name, Regex("""https?://(?!www\.w3\.org)""").containsMatchIn(if (it.extension == "woff2") "" else it.readText())) }
    }
    @Test fun whatThePageSaysItShowedIsOnlyShortWords() {
        assertEquals(listOf("mark", "mins") to listOf("mark", "string"), toyboxSeen("mark,mins|mark,string"))
        listOf("", "mark", "mark|", "mark|a b", "mark|<b>", "m".repeat(2_000), "mark|x".plus(",ab".repeat(60))).forEach { assertNull(it, toyboxSeen(it)) }
    }

    @Test fun theStoryIsOutFromDecemberToTheEndOfJanuary() {
        assertEquals(2026, toyboxSeason(LocalDate.of(2026, 12, 1))); assertEquals(2026, toyboxSeason(LocalDate.of(2027, 1, 31)))
        assertNull(toyboxSeason(LocalDate.of(2026, 11, 30))); assertNull(toyboxSeason(LocalDate.of(2027, 2, 1)))
        assertTrue(toyboxOpens(2026, LocalDate.of(2027, 6, 1))); assertFalse(toyboxOpens(2027, LocalDate.of(2027, 6, 1))); assertTrue(toyboxOpens(2027, LocalDate.of(2027, 12, 2)))
    }
    @Test fun eachYearIsRememberedAndTheNextOneKnowsIt() {
        val memory = ToyboxMemory(context)
        val seed = memory.seed(2026); assertEquals(seed, memory.seed(2026)); assertFalse(memory.opened(2026))
        listen("2026-10-03", 30)
        assertEquals(seed, facts()!!.number("seed"))
        memory.seen(2026, listOf("mark", "mins"), listOf("mark", "string"), "studio", 1234)
        assertTrue(memory.opened(2026)); assertEquals("""["mark","mins"]""", facts()!!.getValue("keep").toString())
        listen("2027-03-03", 30)
        val next = toybox().facts(listOf("owner"), 2027, LocalDateTime.parse("2027-12-20T12:00").toInstant(ZoneOffset.UTC).toEpochMilli(), "", sound = true)!!
        assertEquals("""["mark","string"]""", next.getValue("old").toString()); assertEquals(1234, next.getValue("prev").jsonObject.number("total"))
        assertEquals("sea", next.toyText("room")); assertEquals("[]", next.getValue("keep").toString())
        memory.putAway(2026); assertTrue(memory.isPutAway(2026)); assertFalse(memory.isPutAway(2027))
        assertFalse("not ready yet", memory.announce(2026) { false }); assertTrue(memory.announce(2026) { true }); assertFalse("told once", memory.announce(2026) { true })
    }

    @Test fun theStoryKnowsWhereEachRealCoverComesFromAndNoOtherPicture() {
        listen("2026-10-03", 30)
        val facts = facts()!!
        val urls = facts.takeToyCoverUrls().first
        val top = facts.getValue("songs").jsonArray.map { it.jsonArray[0].jsonPrimitive.content }
        assertEquals("https://lh3.example/cover${top[0].removePrefix("Song ")}", urls[ToyCover.SONG])
        (0 until 5).forEach { assertEquals("https://lh3.example/cover${top[it].removePrefix("Song ")}", urls[ToyCover.top(it)]) }
        assertTrue("the top artist has no photo saved, so the cover of one of their songs", urls[ToyCover.ARTIST]!!.startsWith("https://lh3.example/cover"))
        assertEquals("no album was played six songs in a row", null, urls[ToyCover.ALBUM])
        // Each quirk scene that names a track brings that track's picture, by the page's name for the scene.
        val featured = facts.getValue("tr").jsonObject
        assertTrue("the first play is always a scene with a song", "first" in featured.keys)
        assertEquals("Song 0", featured.getValue("first").jsonObject.toyText("t"))
        assertEquals("https://lh3.example/cover0", urls[ToyCover.scene("first")])
        encore().saveArtistPhoto(listOf("owner"), facts.toyText("art"), "https://lh3.example/photo")
        assertEquals("Encore's saved photo comes first", "https://lh3.example/photo", facts()!!.takeToyCoverUrls().first[ToyCover.ARTIST])
    }
    @Test fun thePageGetsOnlyThePicturesThatCameAndNeverAnAddress() {
        val urls = """{"song":"https://a/1","top0":"https://a/1","top1":"https://a/2","artist":"https://a/3","album":"https://a/4"}"""
        ToyboxActivity.factsLoaderForTest = { _, _ -> Json.parseToJsonElement("""{"year":2026,"room":"studio","total":5,"coverUrls":$urls}""").jsonObject }
        val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
        ToyboxActivity.coverFetchForTest = { url -> asked += url; if (url.endsWith("/3")) null else byteArrayOf(1, 2, 3) }
        val controller = org.robolectric.Robolectric.buildActivity(ToyboxActivity::class.java, ToyboxActivity.intent(context, 2026))
        try {
            val activity = controller.setup().get()
            repeat(20) { if (activity.factsScriptForTest == null) { Thread.sleep(50); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() } }
            val script = activity.factsScriptForTest!!
            assertFalse(script, script.contains("https://")); assertFalse(script.contains(TOY_COVER_URLS))
            val cov = Json.parseToJsonElement(script.removePrefix("const FACTS=").removeSuffix(";")).jsonObject.getValue("cov").jsonObject
            assertEquals("cov/song.jpg", cov.toyText("song")); assertEquals("cov/album.jpg", cov.toyText("album")); assertNull("its picture failed", cov["artist"])
            assertEquals("""["cov/top0.jpg","cov/top1.jpg","","",""]""", cov.getValue("top").toString())
            assertEquals("the song of the year is fetched once", 4, asked.size)
        } finally {
            ToyboxActivity.factsLoaderForTest = null; ToyboxActivity.coverFetchForTest = null
            controller.pause().stop().destroy()
        }
    }

    @Test fun toyboxWaitsForSlowProviderAndNeverShowsSampleNumbers() {
        val gate = kotlinx.coroutines.CompletableDeferred<JsonObject?>()
        ToyboxActivity.factsLoaderForTest = { _, _ -> gate.await() }
        val controller = org.robolectric.Robolectric.buildActivity(ToyboxActivity::class.java, ToyboxActivity.intent(context, 2026))
        try {
            val activity = controller.setup().get()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertTrue("Must show loading state while facts are still building", activity.loadingForTest)
            assertNull("WebView must not open before real facts resolve", activity.webForTest)
            assertNull("No placeholder/sample facts before real facts resolve", activity.factsScriptForTest)

            val realFacts = Json.parseToJsonElement("""{"year":2026,"room":"studio","total":9876,"art":"Real Artist"}""").jsonObject
            gate.complete(realFacts)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertFalse("Loading state clears once real facts resolve", activity.loadingForTest)
            val script = activity.factsScriptForTest
            assertNotNull(script)
            assertTrue(script!!.contains("Real Artist"))
            assertTrue(script.contains("9876"))
            assertFalse(script.contains("Nila Voss"))
        } finally {
            ToyboxActivity.factsLoaderForTest = null
            controller.pause().stop().destroy()
        }
    }
}
