package com.musicglass.desktop

import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/** YouTube's real chart through the song lookup, signed out. Runs only when RIFF_SONG_PROBE is set, never in the ordinary suite. */
class SongVersionsProbe {
    @Test fun `the real chart fills three pages of Speed dial with songs`() {
        val country = System.getenv("RIFF_SONG_PROBE")?.takeIf(String::isNotBlank) ?: return
        val directory = Files.createTempDirectory("riff-song-probe").toFile()
        try {
            DesktopProvider(directory).use { provider -> runBlocking {
                val chart = provider.charts(country); val videos = provider.chartList(checkNotNull(chart.topSongsList)).map { it.card }.filter { it.kind == CatalogKind.Song }
                val started = System.nanoTime(); val missed = mutableListOf<String>()
                val songs = videos.take(40).mapNotNull { video ->
                    val found = provider.searchKind(songSearchWords(video), "Songs").first
                    found.take(5).withIndex().firstOrNull { songOfVideo(video, it.value, it.index) }?.value.also { if (it == null) missed += "${video.title} | ${video.subtitle} ${video.durationMs} => ${found.take(2).map { "${it.title} | ${it.subtitle} ${it.durationMs}" }}" }
                }
                println("RIFF_SONG_PROBE videos=${videos.count { it.musicVideo }}/${videos.size} found=${songs.size}/40 withAlbum=${songs.count { it.album.isNotBlank() }} withLength=${songs.count { it.durationMs != null }} ms=${TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)}")
                missed.forEach { println("RIFF_SONG_PROBE missed $it") }
                assertTrue(songs.size >= SPEED_DIAL_SIZE); assertTrue(songs.none { it.musicVideo })
            } }
        } finally { directory.deleteRecursively() }
    }
}
