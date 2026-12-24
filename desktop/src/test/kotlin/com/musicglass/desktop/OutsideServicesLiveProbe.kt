package com.musicglass.desktop

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/** The real services of step 13, asked a handful of times and decoded without a speaker. Runs only when RIFF_OUTSIDE_PROBE is set. */
class OutsideServicesLiveProbe {
    @Test fun `stations are found and decoded, sleeves and talk parts are read`() {
        if (System.getenv("RIFF_OUTSIDE_PROBE") == null) return
        val data = OpenData(); val radio = WorldRadio(data::read)
        runBlocking {
            println("PROBE countries=${radio.countries().size} servers=${StationServers.all()}")
            var heard = 0; var tried = 0
            for (query in listOf(StationQuery(), StationQuery("IN"), StationQuery("GB", "Rock"), StationQuery(genre = "Jazz"))) {
                val list = radio.stations(query)
                println("PROBE $query -> ${list.size} ${list.groupingBy { it.codec }.eachCount()}")
                for (station in list.take(4)) {
                    tried++; val from = System.nanoTime()
                    val said = runCatching {
                        FfmpegPcmDecoder(StationByteSource(java.net.URI(radio.address(station.id)), stallMs = 12_000)).use { decoder ->
                            val pcm = FloatArray(4_096 * 2); var frames = 0L; var loud = 0f; var ready = 0L
                            while (frames < 48_000 * 5) { val n = decoder.read(pcm, 4_096); check(n > 0) { "ended after $frames" }; if (ready == 0L) ready = (System.nanoTime() - from) / 1_000_000; frames += n; loud = maxOf(loud, pcm.maxOf { kotlin.math.abs(it) }) }
                            heard++; "ok first=${ready}ms all=${(System.nanoTime() - from) / 1_000_000}ms peak=$loud kind=${decoder.sourceKind}"
                        }
                    }.getOrElse { "FAILED ${it::class.simpleName} ${it.message?.take(90)}" }
                    println("PROBE   ${station.codec} ${station.bitrate} ${station.name.take(30)}: $said")
                }
            }
            println("PROBE heard $heard of $tried")
            val folder = Files.createTempDirectory("sleeves").toFile(); val http = MetadataHttp()
            val books = AlbumBooklets(folder, { MusicBrainzGate.shared.awaitTurn(); http.read(it) }, data::read)
            for ((title, artist, tracks) in listOf(Triple("Parachutes", "Coldplay", 10), Triple("The Dark Side of the Moon", "Pink Floyd", 10), Triple("Random Access Memories", "Daft Punk", 13), Triple("Discovery", "Daft Punk", 14),
                Triple("Abbey Road (Remastered)", "The Beatles", 17), Triple("folklore", "Taylor Swift", 16), Triple("After Hours", "The Weeknd", 14), Triple("OK Computer", "Radiohead", 12)))
                println("PROBE sleeve $title: " + runCatching { books.find(title, artist, tracks).groupingBy { it.kind }.eachCount().toString() }.getOrElse { "FAILED ${it.message}" })
            println("PROBE talk " + runCatching { data.read(talkPartsAddress("dQw4w9WgXcQ"))?.let { talkParts(it, "dQw4w9WgXcQ", 212_000) } }.getOrElse { "FAILED ${it.message}" })
            assertTrue(heard > 0); folder.deleteRecursively()
        }
        data.close()
    }

    /** Step 14: real songs' families, and how many of their songs YouTube Music has. Two groups so they can run side by side. */
    @Test fun `families are read and found on YouTube Music`() {
        val group = System.getenv("RIFF_FAMILY_PROBE")?.toIntOrNull() ?: return
        val folder = Files.createTempDirectory("family").toFile(); val http = MetadataHttp()
        val families = SongFamilies(folder) { MusicBrainzGate.shared.awaitTurn(); http.read(it) }
        DesktopProvider(folder).use { provider -> runBlocking {
            for ((title, artist, seconds) in listOf(Triple("Hung Up", "Madonna", 338), Triple("Hurt", "Johnny Cash", 218), Triple("Bitter Sweet Symphony", "The Verve", 358), Triple("Hallelujah", "Jeff Buckley", 414),
                Triple("I Will Always Love You", "Whitney Houston", 271), Triple("Paper Planes", "M.I.A.", 205), Triple("Harder, Better, Faster, Stronger", "Daft Punk", 225), Triple("Yellow", "Coldplay", 267),
                Triple("Tainted Love", "Soft Cell", 161), Triple("Crazy in Love (feat. JAY-Z)", "Beyonc\u00e9", 236)).drop(group * 5).take(5)) {
                val family = runCatching { families.find(title, artist, seconds * 1000L) }.getOrElse { println("PROBE $title FAILED ${it.message}"); null } ?: continue
                println("PROBE $title: ${familyWords(family)}")
                for ((name, songs) in listOf("samples" to family.samples, "original" to listOfNotNull(family.original), "sampledBy" to family.sampledBy.take(4), "covers" to family.covers.take(6))) for (wanted in songs) {
                    val found = runCatching { familyMatch(wanted, provider.searchResults("${wanted.title} ${wanted.artist}").tracks) }.getOrNull()
                    println("PROBE    $name ${wanted.title} / ${wanted.artist} ${wanted.lengthMs / 1000}s -> ${found?.let { "${it.title} / ${it.artist} ${it.durationMs / 1000}s" } ?: "-"}")
                    kotlinx.coroutines.delay(700)
                }
            }
        } }
        folder.deleteRecursively()
    }

    /** Step 3: from asking to YouTube's answer, signed out, with the second search where the first has no clear match. */
    @Test fun `searches are timed`() {
        if (System.getenv("RIFF_SEARCH_PROBE") == null) return
        val folder = Files.createTempDirectory("search").toFile()
        DesktopProvider(folder).use { provider -> runBlocking {
            val took = listOf("warm up", "coldplay yellow", "after dark mr kitty", "arijit singh", "bohemian rhapsody", "lofi", "everything is romantic", "taylor swift lover", "daft punk", "kesariya", "hurt johnny cash").map { words ->
                val from = System.nanoTime(); val found = runCatching { provider.searchResults(words).tracks.size }.getOrElse { -1 }
                ((System.nanoTime() - from) / 1_000_000).also { println("PROBE search $words: $it ms, $found songs"); kotlinx.coroutines.delay(1500) }
            }.drop(1).sorted()
            println("PROBE search median ${took[took.size / 2]} ms, slowest ${took.last()} ms")
        } }
        folder.deleteRecursively()
    }
}
