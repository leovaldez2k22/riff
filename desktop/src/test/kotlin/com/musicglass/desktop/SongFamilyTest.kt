package com.musicglass.desktop

import com.musicglass.data.encore.*
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Step 14 of the revamp (25 December 2026): the song family tree and the year's pictures. */
class SongFamilyTest {
    private fun id(n: Int) = "00000000-0000-0000-0000-" + n.toString().padStart(12, '0')
    private fun credit(artist: String) = """"artist-credit":[{"name":"$artist","joinphrase":"","artist":{"name":"$artist"}}]"""
    private fun recording(n: Int, title: String, artist: String, length: Long, releases: Int = 1, score: Int = 100) =
        """{"id":"${id(n)}","score":$score,"title":"$title","length":$length,${credit(artist)},"releases":[${List(releases) { "{}" }.joinToString(",")}]}"""
    private fun performance(title: String, artist: String, vararg marks: String, length: Long = 200_000) =
        """{"type":"performance","attributes":[${marks.joinToString(",") { "\"$it\"" }}],"recording":{"title":"$title","length":$length,${credit(artist)}}}"""

    private val search = """{"recordings":[${recording(1, "Hung Up", "Madonna", 337_000)},${recording(2, "Hung Up", "Madonna", 338_000, releases = 9)},${recording(3, "Hung Up", "Madonna", 410_000, releases = 20)},
        ${recording(4, "Hung Up", "Someone", 338_000)},${recording(5, "Hung Up On You", "Madonna", 338_000)}]}"""

    @Test fun `only recordings of this song in this length are read, the most released first`() {
        assertEquals(listOf(id(2), id(1)), familyRecordings(search, "Hung Up (Official Video)", "Madonna", 336_000))
        assertTrue(familyRecordings(search, "Hung Up", "Madonna", 0).isEmpty())
        assertTrue(metadataDestination(java.net.URI(familySearch("Hung \"Up\"", "Madonna & Friends"))))
    }

    @Test fun `samples go both ways and a cover is known as one`() {
        val links = familyLinks("""{"relations":[{"type":"samples material","direction":"forward","recording":{"title":"Gimme!","length":290000,${credit("ABBA")}}},
            {"type":"samples material","direction":"backward","recording":{"title":"Mash","length":null,${credit("DJ")}}},{"type":"performance","attributes":["cover"],"work":{"id":"${id(9)}"}}]}""")
        assertEquals(listOf(FamilySong("Gimme!", "ABBA", 290_000)), links.samples); assertEquals("DJ", links.sampledBy.single().artist)
        assertEquals(id(9), links.work); assertTrue(links.isCover)
    }

    @Test fun `the first singer is named only when it is clear, and covers come once per artist`() {
        val work = """{"relations":[${performance("Hurt", "Nine Inch Nails", length = 373_000)},${performance("Hurt", "Nine Inch Nails", "live")},${performance("Hurt", "Johnny Cash", "cover")},
            ${performance("Hurt", "Sevendust", "cover")},${performance("Hurt", "Mumford", "cover", "live", length = 1)},${performance("Hurt", "Mumford", "cover", length = 286_000)},${performance("Hurt", "Party", "cover", "karaoke")}]}"""
        val (original, covers, count) = familyCovers(work, "Johnny Cash", isCover = true)
        assertEquals(FamilySong("Hurt", "Nine Inch Nails", 373_000), original)
        assertEquals(listOf("Mumford" to 286_000L, "Sevendust" to 200_000L), covers.map { it.artist to it.lengthMs }); assertEquals(2, count)
        assertNull(familyCovers(work, "Nine Inch Nails", isCover = false).first)
        val unclear = """{"relations":[${performance("A", "One")},${performance("A", "One")},${performance("A", "Two")},${performance("A", "Two")}]}"""
        assertNull(familyCovers(unclear, "Me", isCover = true).first)
    }

    @Test fun `a song found on YouTube Music must have the name, the artist and the length`() {
        fun song(title: String, artist: String, length: Long) = FixtureTracks.cinnamonGirl.copy(id = "youtube:$title$length", title = title, artist = artist, durationMs = length)
        val wanted = FamilySong("Déjà Vu", "Beyoncé feat. JAY-Z", 240_000)
        assertEquals(241_000L, familyMatch(wanted, listOf(song("Deja Vu", "Other", 240_000), song("Deja Vu", "Beyonce", 300_000), song("Déjà vu (feat. Jay-Z)", "Beyoncé, JAY-Z", 241_000)))?.durationMs)
        assertNull(familyMatch(wanted, listOf(song("Deja Vu Live", "Beyoncé", 240_000)))); assertNull(familyMatch(FamilySong("!!!", "!!!"), listOf(song("???", "???", 0))))
    }

    @Test fun `a family is read once and then kept`() = runBlocking {
        val asked = ArrayList<String>(); val folder = Files.createTempDirectory("family").toFile()
        val families = SongFamilies(folder) { uri ->
            asked += uri.path
            when {
                uri.query.startsWith("query=") -> search
                "/work/" in uri.path -> """{"relations":[${performance("Hung Up", "Glee Cast", "cover")}]}"""
                uri.path.endsWith(id(2)) -> """{"relations":[{"type":"performance","attributes":[],"work":{"id":"${id(9)}"}}]}"""
                else -> """{"relations":[{"type":"samples material","direction":"forward","recording":{"title":"Gimme!","length":290000,${credit("ABBA")}}}]}"""
            }
        }
        val first = families.find("Hung Up", "Madonna", 337_000)
        assertEquals("ABBA", first.samples.single().artist); assertEquals("Glee Cast", first.covers.single().artist); assertEquals(1, first.coverCount)
        assertEquals(first, families.find("Hung Up", "Madonna", 337_000)); assertEquals(4, asked.size)
        assertEquals("Samples \u201cGimme!\u201d by ABBA, covered by 1 artist", familyWords(first))
        folder.deleteRecursively(); Unit
    }

    // --- the year in pictures

    private fun item(kind: String, n: Int) = EncoreItem(kind, "$kind$n", "$kind $n", "Artist $n", null, 50 - n, (50 - n) * 180_000L)
    private fun year(plays: Int = 900, ms: Long = 80 * 3_600_000L, start: LocalDate = LocalDate.of(2025, 11, 1), items: Int = 6) = EncoreSummary(
        EncorePeriod(EncoreRange.Year, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)), ms, false, plays, 200, 80, 60, null, emptyList(), LongArray(24), null,
        mapOf(EncoreSort.Minutes to listOf(EncoreKind.SONG, EncoreKind.ARTIST, EncoreKind.ALBUM).associateWith { kind -> List(items) { item(kind, it + 1) } }),
        EncoreHabits(12, 10, 1, null, null, "Again", 9, emptyMap()), mapOf(LocalDate.of(2026, 3, 8) to 5 * 3_600_000L), 22, null, emptyList(), start, running = true)

    @Test fun `a thin year gets no pictures`() {
        val today = LocalDate.of(2026, 12, 25)
        assertTrue(yearReady(year(), today))
        assertFalse(yearReady(year(plays = 20), today)); assertFalse(yearReady(year(ms = 3_600_000L), today))
        assertFalse(yearReady(year(start = LocalDate.of(2026, 11, 20)), today)); assertFalse(yearReady(year(), LocalDate.of(2026, 1, 20)))
    }

    @Test fun `each picture stands only on something that was played`() {
        val cards = yearCards(year())
        assertEquals(listOf("2026 so far", "Song of the year", "Top songs", "Top artists", "Album of the year", "Your habits"), cards.map { it.heading })
        assertEquals("80 hours", cards.first().big); assertTrue(cards.last().lines.any { it.title == "Most music around 10 at night" }); assertTrue(cards.last().lines.any { it.title == "8 March" })
        assertEquals(listOf("2026 so far", "Your habits"), yearCards(year(items = 0)).map { it.heading })
    }

    @Test fun `a picture is drawn at its full size`() = runBlocking {
        yearCards(year()).forEachIndexed { at, card ->
            val bytes = renderYearCard(card, emptyMap(), androidx.compose.ui.graphics.Color(0xFFFF7DBD.toInt()))
            org.jetbrains.skia.Image.makeFromEncoded(bytes).use { assertEquals(YEAR_CARD_WIDTH to YEAR_CARD_HEIGHT, it.width to it.height) }
            System.getenv("RIFF_YEAR_CARDS_OUT")?.let { File(it, "year-$at.png").writeBytes(bytes) }
        }
    }
}
