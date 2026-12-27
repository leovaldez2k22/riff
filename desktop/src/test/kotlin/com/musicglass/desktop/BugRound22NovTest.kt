package com.musicglass.desktop

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Owner's bug list of 22 November 2026 (lyrics dots, the player's format line, the Gradient backgrounds). */
class BugRound22NovTest {
    @Test fun theFormatLineReadsAsThePhonesStatsLine() {
        val facts = buildJsonObject {
            put("formatEntryId", "e1"); put("formatCodec", "opus"); put("formatSampleRate", 48000)
            put("formatChannels", 2); put("formatKbps", 141)
        }
        assertEquals(AudioFormatLine("e1", "Opus · 48.0 kHz · 141 kbps · Stereo"), audioFormatLine(facts))
        val local = buildJsonObject { put("formatEntryId", "e2"); put("formatCodec", "flac"); put("formatSampleRate", 44100); put("formatChannels", 1); put("formatKbps", 0) }
        assertEquals("FLAC · 44.1 kHz · Mono", audioFormatLine(local)?.text, "no bitrate when the size is unknown")
        assertNull(audioFormatLine(buildJsonObject { put("formatEntryId", JsonPrimitive("e3")); put("formatCodec", "unknown") }), "nothing until the codec is known")
        assertEquals("AAC", audioCodecName("aac")); assertEquals("MP3", audioCodecName("mp3float"))
    }

    @Test fun anInstrumentalStretchIsCurrentOnTheLyricsPage() {
        val lines = withInstrumentalGaps(listOf(
            LyricLine(0, 3_000, "First", knownEnd = true),
            LyricLine(12_000, 15_000, "Second", knownEnd = true)))
        val gap = lines.indexOfFirst { it.gap }
        assertTrue(gap >= 0, "a 9 s break is an instrumental stretch: $lines")
        assertEquals(listOf(gap), activeLyricLinesWithGap(lines, 6_000), "its dots are current while it plays")
        assertEquals(listOf(0), activeLyricLinesWithGap(lines, 1_000), "a sung line is current as before")
    }

    @Test fun theGradientsAreNineDarkMeshes() {
        val gradients = ShellBackground.gradients
        assertEquals(listOf("Nightshade", "Aurora", "Ember", "Lagoon", "Orchid", "Sunset", "Forest", "Wine", "Glacier"), gradients.map { it.label })
        gradients.forEach { g ->
            val mesh = g.mesh!!
            assertEquals(36, mesh.size, "${g.label}: a 6x6 mesh")
            assertTrue(washScrim(mesh, minimum = 0f) < .2f, "${g.label} is dark enough to read on as it is")
            assertEquals(g, ShellBackground.of(g.key), "${g.label} is saved and read back by its key")
        }
        assertNull(ShellBackground.Wash.mesh); assertEquals(ShellBackground.Nightshade, ShellBackground.of("gone"))
        // Owner, 27 December 2026: a new Riff opens with the Nightshade gradient; a choice already saved stays.
        assertEquals(ShellBackground.Nightshade.key, DesktopSettings().shellBackground)
        assertEquals(ShellBackground.Nightshade.key, HostSnapshot().shellBackground)
    }
}
