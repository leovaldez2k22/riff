package com.musicglass.desktop

import com.musicglass.data.encore.SongUse
import java.time.LocalDate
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
        assertEquals(rule, smartRuleFromJson(rule.toJson())); assertNull(smartRuleFromJson(rule.copy(name = " ").toJson())); assertNull(smartRuleFromJson(rule.copy(id = "x").toJson()))
    }
    @Test fun aGreyedOutRowIsUnavailableAndARepeatIsKept() {
        fun row(id: String, entry: String, more: String = "") = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id","playlistSetVideoId":"$entry"}$more,
            "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Title $id","navigationEndpoint":{"watchEndpoint":{"videoId":"$id"}}}]}}},
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Band"}]}}}]}}"""
        val page = parseDesktopCatalogPage(Json.parseToJsonElement("""{"contents":{"musicPlaylistShelfRenderer":{"contents":[${row("aaaaaaaaaaa", "E1")},${row("bbbbbbbbbbb", "E2", ""","musicItemRendererDisplayPolicy":"MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT"""")},${row("aaaaaaaaaaa", "E3")}]}}}"""))
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb", "aaaaaaaaaaa"), page.cards.map { it.videoId }); assertEquals(listOf(false, true, false), page.cards.map { it.unavailable })
        assertEquals(listOf(true, false, true), page.cards.map { it.song("guest").available })
    }
}
