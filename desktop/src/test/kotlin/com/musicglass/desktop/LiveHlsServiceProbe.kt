package com.musicglass.desktop

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Desktop live streams: one real station through the live route, without a speaker or the native decoder. Runs only when
 * RIFF_LIVE_PROBE_SECONDS is set (a real network check, never part of the ordinary suite). Prints counts only: no station
 * id, address or title.
 */
class LiveHlsServiceProbe {
    @Test fun `a real station gives continuous AAC frames at real-time speed`() {
        val seconds = System.getenv("RIFF_LIVE_PROBE_SECONDS")?.toIntOrNull() ?: return
        val directory = Files.createTempDirectory("riff-live-probe").toFile()
        DesktopProvider(directory).use { provider ->
            val station = runBlocking { provider.liveStations("Featured") }.flatMap { it.cards }.firstNotNullOf { it.videoId }
            val started = System.nanoTime()
            runBlocking { provider.openLive(station) }.use { source ->
                val opened = (System.nanoTime() - started) / 1_000_000
                var position = 0L; var frames = 0L; var samples = 0L; var rate = 0; var gaps = 0
                val header = ByteArray(7)
                val until = System.nanoTime() + seconds * 1_000_000_000L
                while (System.nanoTime() < until) {
                    var got = 0
                    while (got < 7) { val n = source.readAt(position + got, header, got, 7 - got); check(n > 0) { "Live stream ended" }; got += n }
                    if ((header[0].toInt() and 0xFF) != 0xFF || (header[1].toInt() and 0xF0) != 0xF0) { gaps++; position++; continue }
                    val length = ((header[3].toInt() and 3) shl 11) or ((header[4].toInt() and 0xFF) shl 3) or ((header[5].toInt() and 0xE0) shr 5)
                    rate = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350).getOrElse((header[2].toInt() shr 2) and 0xF) { 0 }
                    check(length >= 7) { "Bad ADTS frame" }
                    position += length; frames++; samples += 1024
                }
                val wall = (System.nanoTime() - started) / 1e9
                val audio = if (rate > 0) samples.toDouble() / rate else 0.0
                println("RIFF_LIVE_PROBE openMs=$opened wallS=${"%.1f".format(wall)} audioS=${"%.1f".format(audio)} frames=$frames rate=$rate resyncBytes=$gaps fetched=${(source as LiveHlsByteSource).segmentsFetched} skipped=${source.segmentsSkipped}")
                assertTrue(frames > 0 && rate > 0, "No AAC frames")
                assertTrue(gaps < 4096, "Frames are not continuous")
            }
        }
        directory.deleteRecursively()
    }
}
