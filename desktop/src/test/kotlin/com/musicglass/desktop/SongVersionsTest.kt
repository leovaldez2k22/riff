package com.musicglass.desktop

import com.musicglass.data.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** Owner, 27 December 2026: "speed dial still plays audio of the videos". The names are those of YouTube's chart of that day. */
class SongVersionsTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    private fun video(title: String, by: String, seconds: Int, id: String = "video000001") = ProviderHomeCard(title, by, null, videoId = id, musicVideo = true, officialMusicVideo = true, durationMs = seconds * 1000L)
    private fun song(title: String, by: String, seconds: Int, id: String = "audio000001") = ProviderHomeCard(title, by, "https://a/$id", videoId = id, durationMs = seconds * 1000L, album = "Album")

    @Test fun aVideoFindsItsSongAndNoOtherTake() {
        fun same(video: ProviderHomeCard, song: ProviderHomeCard, place: Int = 0) = songOfVideo(video, song, place)
        assertTrue(same(video("Dai Dai", "Shakira & Burna Boy", 241), song("Dai Dai", "Shakira & Burna Boy", 224)))
        assertTrue(same(video("All I Want for Christmas Is You (Make My Wish Come True Edition)", "Mariah Carey", 243), song("All I Want for Christmas Is You", "Mariah Carey", 242)))
        assertTrue(same(video("Kya Baat Hai", "Manisha Sharma, Bintu Pabra & Sihag Muzic", 165), song("Kya Baat Hai (feat. Pranjal Dahiya)", "Bintu Pabra & Manisha Sharma", 161)))
        assertTrue(same(video("KALYANI (Remix) (feat. Shreya Ghoshal)", "ARJN, KDS", 288), song("KALYANI (Remix)", "ARJN, KDS", 270)))
        val cyrillic = video("\u041f\u0435\u0448\u0442\u0430", "Xamdam Sobirov", 181)
        assertTrue(same(cyrillic, song("PESHTA", "Xamdam Sobirov", 178)), "the same song in another script")
        assertFalse(same(cyrillic, song("PESHTA", "Xamdam Sobirov", 178), 1)); assertFalse(same(cyrillic, song("Malohat", "Xamdam Sobirov", 197)))

        val snowman = video("Snowman", "Sia", 173)
        assertTrue(same(video("yung kai - blue (official music video)", "yung kai", 214), song("blue", "yung kai", 214), 1), "the singer in front of the name")
        assertTrue(same(video("Snowman - Sia", "Sia", 173), song("Snowman", "Sia", 166)))
        assertFalse(same(video("Sia - Snowman (Live)", "Sia", 173), song("Snowman", "Sia", 166)))
        assertFalse(same(snowman, song("Snowman", "Somebody", 173)), "another singer")
        assertFalse(same(snowman, song("Snowman (Slowed)", "Sia", 210)), "another take")
        assertFalse(same(snowman, song("Everyday Is Christmas", "Sia", 173)), "another song of the same length")
        assertFalse(same(snowman, video("Snowman", "Sia", 173, "video000002")), "another video")
        assertEquals("Let Me Love You DJ Snake", songSearchWords(video("Let Me Love You (feat. Justin Bieber)", "DJ Snake", 206)))
    }

    @Test fun theCardKeepsItsPlaceAndPlaysTheSong() {
        val clip = video("Snowman", "Sia", 173); val real = song("Snowman", "Sia", 166)
        val card = clip.asSong(mapOf("video000001" to real))
        assertEquals(clip.key(), card.key()); assertFalse(clip.playsSong); assertTrue(card.playsSong)
        val played = card.heard().song()
        assertEquals("youtube:audio000001", played.id); assertFalse(played.isVideo); assertEquals(166_000L, played.durationMs); assertEquals("https://a/audio000001", played.artworkUrl)
        val once = clip.heard().song("me").copy(isVideo = false).asSong(mapOf("video000001" to real))
        assertEquals("youtube:audio000001" to "me", once.id to once.scope)
        val watched = clip.song(); assertSame(watched, watched.asSong(mapOf("video000001" to real)), "a video that is watched stays one")
    }

    /** Owner, 27 December 2026 ("not fixed, still plays video's audios"): the tile kept the card from before its song was found. */
    @Test fun aHeldTilePlaysTheSongFoundSince() {
        val played = listOf(ProviderHomeCard("Dai Dai", "Shakira", null, videoId = "video000001"), ProviderHomeCard("Other", "Star", null, videoId = "real0000001"))
        val held = heldRecent(emptyList(), played)
        assertEquals("youtube:video000001", held.first().heard().song().id)
        val now = heldRecent(held, played.reversed().map { it.asSong(mapOf("video000001" to song("Dai Dai", "Shakira", 224))) })
        assertEquals(listOf("youtube:audio000001", "youtube:real0000001"), now.map { it.heard().song().id }, "the same places, with the song")
    }

    @Test fun speedDialHoldsBackWhatIsNotKnownToBeASong() {
        val played = listOf(ProviderHomeCard("Unasked", "Star", null, videoId = "video000009"), ProviderHomeCard("Real", "Star", null, videoId = "real0000001"),
            ProviderHomeCard("Found", "Star", null, videoId = "video000001").asSong(mapOf("video000001" to song("Found", "Star", 200))))
        assertEquals(listOf("Real", "Found"), played.songsOnly(setOf("real0000001"), asked = true).map { it.title })
        val feed = listOf(video("Clip", "Star", 200), song("Song", "Star", 200), ProviderHomeCard("Mix", "", null, browseId = "VLx", kind = CatalogKind.Playlist))
        assertEquals(listOf("Song", "Mix"), feed.songsOnly(emptySet(), asked = false).map { it.title }, "YouTube's own cards say what they are")
        assertSame(played, played.songsOnly(null, asked = true), "where nothing is asked nothing is held back")
    }

    /** 28 December 2026: Autoplay played a fan's lyric video that YouTube's radio calls "The Scientist" by "Coldplay". */
    @Test fun aRadioPlaysSongsAndNotTheUploadsInIt(): Unit = runBlocking {
        val host = hosts.create(); val versions = host.songVersions
        fun upload(title: String, id: String) = video(title, "Coldplay", 312, id).copy(officialMusicVideo = false)
        val songs = (1..4).map { song("Song $it", "Coldplay", 200, "real000000$it") }
        assertSame(songs, versions.inRadio(songs), "nothing to look for")
        val answer = songs + upload("The Scientist", "upload00001") + upload("Nobody knows this", "upload00002") + video("Clip", "Coldplay", 200, "video000005")
        assertSame(answer, versions.inRadio(answer), "where nothing is asked nothing changes")
        versions.search = { words -> if (words.startsWith("The Scientist")) listOf(song("The Scientist", "Coldplay", 309)) else emptyList() }
        val heard = versions.inRadio(answer)
        assertEquals(songs.map { it.videoId } + "audio000001" + "video000005", heard.map { it.videoId }, "the found song, no unknown upload, and an official video without a song")
        assertTrue(heard.none { it.song().isVideo })
        val remixes = listOf(songs[0], upload("Funk (Slowed)", "upload00003"), upload("Funk 2 (Slowed)", "upload00004"), upload("Funk 3", "upload00005"))
        assertEquals(remixes.map { it.videoId }, versions.inRadio(remixes).map { it.videoId }, "a radio made of uploads keeps them")
        versions.search = { delay(60_000); emptyList() }
        assertEquals(4, withTimeout(5_000) { versions.inRadio(songs + upload("Slow answer", "upload00006"), 100) }.size, "it does not wait for ever")
    }

    @Test fun whatWasFoundIsKeptAndNothingFoundIsAskedAgainLater() {
        val dir = kotlin.io.path.createTempDirectory("riff-versions-").toFile()
        try {
            var now = 1_000_000L; val file = java.io.File(dir, "song-versions.json")
            SongVersions(file) { now }.apply { put("video000001", song("Snowman", "Sia", 166)); put("video000002", null); put("real0000001", null, video = false); setChart("IN", listOf(song("Snowman", "Sia", 166))); save() }
            val back = SongVersions(file) { now }
            assertEquals(166_000L, back.songs().getValue("video000001").durationMs); assertEquals(1, back.songs().size)
            assertTrue(back.isKnown("video000002")); assertEquals(setOf("real0000001"), back.trueSongs()); assertEquals("audio000001", back.chart("IN").single().videoId); assertEquals(emptyList(), back.chart("US"))
            now += 8L * 24 * 3600 * 1000
            assertFalse(back.isKnown("video000002")); assertTrue(back.isKnown("video000001"))
            back.clear(); back.save()
            assertFalse("video000001" in file.readText(), "gone with the history")
            file.writeText("""{"songs":{"video000003":{"at":$now}}}""")
            assertFalse(SongVersions(file) { now }.isKnown("video000003"), "an answer of the build before does not say whether it is a video")
            file.writeText("not json"); assertEquals(emptyMap(), SongVersions(file).songs())
        } finally { dir.deleteRecursively() }
    }

    @Test fun theChartAndPlayedVideosBecomeSongsAndTheNextStartHasThem(): Unit = runBlocking {
        val dir = kotlin.io.path.createTempDirectory("riff-versions-").toFile()
        try {
            val host = hosts.create(directory = dir, enableDataLayer = true)
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            val versions = host.songVersions; val asked = CopyOnWriteArrayList<String>(); val silent = java.util.concurrent.atomic.AtomicBoolean(true)
            versions.search = { words -> asked += words; if (words.startsWith("Hit 7 ")) emptyList() else if (words.startsWith("Hit 8 ") && silent.getAndSet(false)) error("no answer")
                else listOf(song(words.substringBefore(" Star"), "Star", 180, "audio%06d".format(words.filter(Char::isDigit).toInt()))) }
            versions.describe = { ids -> ids.map { if (it == "video000050") video("Hit 50", "Star", 200, it) else song("Real", "Star", 200, it) } }
            suspend fun waitFor(condition: () -> Boolean) = withTimeout(20_000) { while (!condition()) delay(10) }
            val chart = (1..40).map { ChartEntry(it, video("Hit $it", "Star", 200, "video%06d".format(it))) }

            versions.chart(host.snapshot.chartsCountry, chart, emptyList())
            waitFor { host.snapshot.homeChart.size == 38 }
            assertEquals(chart.map { it.card.title } - setOf("Hit 7", "Hit 8"), host.snapshot.homeChart.map { it.title }, "in the chart's order, without those not found")
            assertTrue(host.snapshot.homeChart.none { it.musicVideo } && host.snapshot.homeChart.first().videoId == "audio000001")

            host.dispatch(DesktopCommand.FindSongs(listOf(ProviderHomeCard("Hit 50", "Star", null, videoId = "video000050"), ProviderHomeCard("Real", "Star", null, videoId = "real0000001"))))
            waitFor { "video000050" in host.snapshot.songVersions }
            assertFalse("real0000001" in host.snapshot.songVersions, "a song stays as it is"); assertEquals(setOf("real0000001"), host.snapshot.knownSongs)
            asked.clear(); versions.chart(host.snapshot.chartsCountry, chart, emptyList())
            assertEquals(listOf("Hit 8 Star"), asked.toList(), "only the one that got no answer")
            host.close()

            val again = hosts.create(directory = dir, enableDataLayer = true); again.awaitIdle().get(20, TimeUnit.SECONDS)
            assertEquals(39, again.snapshot.homeChart.size, "Speed dial is full from the first moment")
            assertTrue("video000050" in again.snapshot.songVersions)
            again.dispatch(DesktopCommand.ClearHistory); again.awaitIdle().get(20, TimeUnit.SECONDS)
            assertEquals(emptyMap(), again.snapshot.songVersions)
            again.close()
        } finally { dir.deleteRecursively() }
    }
}
