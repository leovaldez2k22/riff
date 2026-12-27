package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.encore.SongUse
import com.musicglass.desktop.automix.songMoods
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.*

/** Step 10 of the revamp (25 December 2026): what is kept between starts, check-up, files and smart playlists. */
class PlaylistToolsTest {
    private fun song(n: Int, title: String = "Song $n", artist: String = "Band", ms: Long = 200_000) =
        FixtureTracks.cinnamonGirl.copy(id = "youtube:" + "$n".padStart(11, 'x'), title = title, artist = artist, album = "Album $n", durationMs = ms, scope = "guest", sourcePath = null)

    @Test fun choicesKeepTheNewestAndTheLastPage() {
        var kept = emptyMap<String, String>()
        repeat(KEPT_CHOICES + 5) { kept = kept.keeping("order:$it", "Title") }
        assertEquals(KEPT_CHOICES, kept.size); assertFalse("order:0" in kept)
        assertEquals("order:7", kept.keeping("order:7", "Artist").keys.last()); assertSame(kept, kept.keeping("", "x")); assertSame(kept, kept.keeping("a", "bad\u0000"))
        assertEquals(WorkspaceRoute.Library, keptPage(mapOf(PAGE_CHOICE to "Library")))
        assertNull(keptPage(mapOf(PAGE_CHOICE to "AlbumDetail")), "a page that needs an answer first is not opened"); assertNull(keptPage(emptyMap()))
    }
    @Test fun theCheckUpFindsRepeatsAndSongsThatAreGoneAndLeavesVersionsAlone() {
        val songs = listOf(song(1, "Creep"), song(2, "Karma Police"), song(3, "Creep"), song(4, "Creep", ms = 260_000), song(5, "Lost").copy(available = false), song(2, "Karma Police"), song(6, "Creep", "Other band"))
        val found = checkPlaylist(songs)
        assertEquals(listOf(2, 4, 5), found.map { it.index })
        assertEquals(CheckReason.Repeat(1), found[0].reason); assertEquals(CheckReason.Unavailable, found[1].reason); assertEquals(CheckReason.Repeat(2), found[2].reason)
        assertEquals("2 repeats, 1 unavailable.", checkSummary(found)); assertEquals("No repeats, and every song can be played.", checkSummary(checkPlaylist(songs.take(2))))
    }
    @Test fun aSavedFileComesBackThroughRiffsOwnImport() {
        val songs = listOf(song(1, "Say \"hi\", now"), song(2, "=SUM(A1)", "A - B"))
        val m3u = readM3uImport("x", m3uFile("My: list", songs)); val csv = readCsvImport("x", csvFile(songs))
        assertEquals("My: list", m3u.name)
        for (list in listOf(m3u, csv)) {
            assertEquals(songs.map { it.id.removePrefix("youtube:") }, list.rows.map { it.videoId }); assertEquals(0, list.unreadable)
            assertEquals(songs[0].title, list.rows[0].title); assertEquals(200_000, list.rows[0].durationMs)
        }
        assertTrue(csvFile(songs).lines()[2].startsWith("\"'=SUM"), "a title is never a formula")
        assertEquals("a b.m3u8", playlistFileName("a/b", ".m3u8")); assertEquals("Playlist.csv", playlistFileName("...", ".csv"))
    }
    @Test fun aSmartPlaylistFollowsItsRules() {
        val today = LocalDate.of(2026, 12, 25)
        fun use(plays: Int, daysAgo: Long) = SongUse("t", "a", plays, plays * 1000L, today.minusDays(200), today.minusDays(daysAgo))
        val history = mapOf("a" to use(10, 100), "b" to use(12, 2), "c" to use(5, 60), "d" to use(30, 40), "e" to use(2, 90))
        val rule = SmartRule(newSmartId(), "Rested", plays = 5, rest = 30)
        fun ids(rule: SmartRule, bpm: Map<String, Double> = emptyMap(), gone: Set<String> = emptySet()) =
            smartPlaylist(rule, history, today, { id -> if (id in gone) null else song(id[0].code).copy(id = id) }, { bpm[it.id] }).let { it.songs.map(SongItem::id) to it.untimed }
        assertEquals(listOf("d", "a", "c") to 0, ids(rule)); assertEquals(listOf("a", "c") to 0, ids(rule, gone = setOf("d")))
        assertEquals(listOf("a", "c", "d") to 0, ids(rule.copy(order = SmartOrder.Rested)))
        val fast = SmartTempo.entries.last { it.range != null }; val speed = checkNotNull(fast.range).start + 1
        assertEquals(listOf("a") to 2, ids(rule.copy(tempo = fast), mapOf("a" to speed)), "a song without a known tempo is left out and counted")
        assertEquals(listOf("e") to 0, ids(rule.copy(plays = 2, playsTo = 4, rest = 0))); assertEquals(listOf("b") to 0, ids(rule.copy(rest = 0, within = 7)))
        assertEquals(listOf("d", "a") to 0, ids(rule.copy(most = 2))); assertEquals(listOf("b", "d", "c", "a") to 0, ids(rule.copy(rest = 0, order = SmartOrder.Latest)))
        val mixed = ids(rule.copy(order = SmartOrder.Mixed)); assertEquals(mixed, ids(rule.copy(order = SmartOrder.Mixed)), "the same all day"); assertEquals(setOf("a", "c", "d"), mixed.first.toSet())
        assertEquals(rule, smartRuleFromJson(rule.toJson())); assertNull(smartRuleFromJson(rule.copy(name = " ").toJson())); assertNull(smartRuleFromJson(rule.copy(id = "x").toJson()))
    }
    @Test fun artistsYearsAndMoodsNarrowASmartPlaylistAndWhatIsUnknownIsCounted() {
        val today = LocalDate.of(2026, 12, 27)
        fun use(artist: String) = SongUse("t", artist, 5, 5000L, today.minusDays(9), today.minusDays(3))
        val history = linkedMapOf("a" to use("ABBA"), "b" to use("Kendrick Lamar & SZA"), "c" to use("Someone"))
        val years = mapOf("a" to 1976, "b" to 2018); val asked = mutableListOf<String>()
        fun list(rule: SmartRule) = smartPlaylist(rule, history, today, { id -> song(id[0].code).copy(id = id) }, { null }, { if (it.id == "a") setOf("calm") else null }, { years[it.id] }, { asked += it.id })
        val every = SmartRule(newSmartId(), "All", plays = 1)
        assertEquals(listOf("b"), list(every.copy(artists = listOf("sza"))).songs.map { it.id }); assertEquals(listOf("a"), list(every.copy(artists = listOf("Abba", "Nobody"))).songs.map { it.id })
        val old = list(every.copy(years = setOf(SmartYears.Older, SmartYears.Nineties))); assertEquals(listOf("a") to 1, old.songs.map { it.id } to old.untimed); assertEquals(listOf("c"), asked)
        val calm = list(every.copy(mood = SmartMood.Calm)); assertEquals(listOf("a") to 2, calm.songs.map { it.id } to calm.untimed)
    }
    @Test fun moodsFollowThePhonesFormula() {
        assertNull(songMoods(null, null, true)); assertEquals(setOf("calm", "chill", "sleep", "moody"), songMoods(70.0, -20.0, true)); assertEquals(setOf("energetic", "workout", "upbeat", "bright"), songMoods(128.0, -7.0, false))
        assertTrue("mellow" in checkNotNull(songMoods(100.0, -15.0, true)))
    }
    @Test fun aSmartPlaylistReadsThePhonesOwnRules() {
        fun read(text: String) = smartRuleFromJson(Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject)
        val phone = read("""{"id":"smart:x","name":"Evening","artists":["SZA","sza",""],"years":["Tens","Future"],"mood":"Calm","plays":"Few","last":"NotHalf","order":"Longest","most":25}""")
        assertEquals(SmartRule("smart:x", "Evening", 2, 180, SmartTempo.Any, SmartOrder.Rested, 4, 0, listOf("SZA"), setOf(SmartYears.Tens), SmartMood.Calm, 25), phone)
        assertEquals(phone, smartRuleFromJson(checkNotNull(phone).toJson()))
        assertEquals(1 to null, read("""{"id":"smart:x","name":"All","artists":[],"years":[],"order":"Most","most":50}""")!!.let { it.plays to it.playsTo })
        assertEquals("Played 2 to 4 times, by SZA, from the 2010s, calm, not in 6 months", phone.words())
        assertEquals("how it sounds or when it came out", unknownRules(phone))
    }
    @Test fun yearsAreAskedOnceAndKept() = kotlinx.coroutines.runBlocking {
        val folder = java.nio.file.Files.createTempDirectory("riff-years").toFile()
        try {
            val file = java.io.File(folder, "song-years.tsv"); val requests = mutableListOf<List<String>>(); val ids = (1..60).map { "song%07d".format(it) }
            val years = SongYears(file); assertTrue(years.learn(ids) { some -> requests += some; mapOf(ids[0] to 1999) }); assertEquals(listOf(50, 10), requests.map { it.size })
            val again = SongYears(file); assertEquals(1999, again.of(ids[0])); assertNull(again.of(ids[1])); assertFalse(again.learn(ids) { error("asked twice") })
            val answer = """{"contents":[{"playlistPanelVideoRenderer":{"videoId":"song0000001","longBylineText":{"runs":[{"text":"SZA"},{"text":" • "},{"text":"1999"},{"text":" • "},{"text":"2017"}]}}},{"playlistPanelVideoRenderer":{"videoId":"song0000002","longBylineText":{"runs":[{"text":"SZA"},{"text":" • "},{"text":"5M views"}]}}}]}"""
            assertEquals(mapOf("song0000001" to 2017), readSongYears(Json.parseToJsonElement(answer)))
        } finally { folder.deleteRecursively() }
    }
    @Test fun aGreyedOutRowIsUnavailableAndARepeatIsKept() {
        fun row(id: String, entry: String, more: String = "") = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id","playlistSetVideoId":"$entry"}$more,
            "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Title $id","navigationEndpoint":{"watchEndpoint":{"videoId":"$id"}}}]}}},
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Band"}]}}}]}}"""
        val page = parseDesktopCatalogPage(Json.parseToJsonElement("""{"contents":{"musicPlaylistShelfRenderer":{"contents":[${row("aaaaaaaaaaa", "E1")},${row("bbbbbbbbbbb", "E2", ""","musicItemRendererDisplayPolicy":"MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT"""")},${row("aaaaaaaaaaa", "E3")}]}}}"""))
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb", "aaaaaaaaaaa"), page.cards.map { it.videoId }); assertEquals(listOf(false, true, false), page.cards.map { it.unavailable })
        assertEquals(listOf(true, false, true), page.cards.map { it.song("guest").available })
    }
    /** The rules once stood in the window without any height, so nobody could have set them. */
    @Test fun theRulesAndTheSaveButtonStandInTheWindow(): Unit = withOffscreenUi { ui ->
        for (height in listOf(600, 860)) {
            val scene = ImageComposeScene(1280, height, Density(1f), ui) { RiffTheme(true) { SmartPlaylistDialog(null, {}) {} } }
            try {
                repeat(60) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime()).close(); delay(15) }
                fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
                val nodes = scene.semanticsOwners.toList().flatMap { all(it.rootSemanticsNode) }
                val rules = nodes.single { it.config.getOrNull(SemanticsProperties.TestTag) == "smart_rules" }.boundsInWindow
                assertTrue(rules.height > 300f, "the rules are $rules in a window of $height")
                assertTrue("Artists" in scene.renderedText(), scene.renderedText().toString())
                if (height > 800) { val save = nodes.first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Save" } }.boundsInWindow; assertTrue(save.height > 0f && save.top >= rules.bottom, "$save under $rules") }
            } finally { scene.close() }
        }
    }
}
