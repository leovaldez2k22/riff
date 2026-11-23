package com.musicglass.desktop

import com.musicglass.data.AndroidBackupSettings
import com.musicglass.data.ScrobbleRepository
import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.data.encore.EncoreEnded
import com.musicglass.data.encore.EncorePlay
import com.musicglass.data.encore.encoreLongestSession
import com.musicglass.desktop.automix.OnsetBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Task 13.8 (M3 bug survey, desktop counterparts): regression tests for every confirmed desktop bug. */
class DesktopM3BugSurveyTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun h12LyricShareSelectionClampsAnchorWhenLyricsShrink() {
        // Previously threw IllegalArgumentException when anchor >= lineCount after a shorter document arrived.
        assertEquals(1..2, lyricShareSelection(anchor = 8, tapped = 1, lineCount = 3))
        assertEquals(0..2, lyricShareSelection(anchor = -2, tapped = 2, lineCount = 3))
        assertEquals(0..0, lyricShareSelection(anchor = 5, tapped = 0, lineCount = 1))
    }

    @Test
    fun h13ParseTtmlKeepsLastWordTimingWhenSpanEndsWithSpace() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="0:01.000" end="0:04.000">
                  <span begin="0:01.000" end="0:02.000">Hello </span><span begin="0:02.000" end="0:03.500">world </span>
                  <span ttm:role="x-bg"><span begin="0:02.500" end="0:03.500">echo </span></span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        val doc = assertNotNull(parseTtml(ttml, durationMs = 10_000L))
        val line = doc.lines.single()
        assertEquals("Hello world", line.text)
        assertEquals(2, line.parts.size, "Main line must keep last word timing when trailing space is trimmed")
        assertEquals("world", line.text.substring(line.parts[1].from, line.parts[1].to))
        val backing = assertNotNull(line.backing)
        assertEquals("echo", backing.text)
        assertEquals(1, backing.parts.size, "Backing line must keep last word timing when trailing space is trimmed")
        assertEquals("echo", backing.text.substring(backing.parts[0].from, backing.parts[0].to))
    }

    @Test
    fun h14ScrobblerTickWaitsForMetadataBeforeClearingFreshFlag() {
        val store = SqliteLibraryRepository(temp.newFolder("scrobble"))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val secrets = object : ScrobbleSecretStore {
                private val map = mutableMapOf<ScrobbleService, String>()
                override fun store(service: ScrobbleService, token: String) { map[service] = token }
                override fun load(service: ScrobbleService) = map[service]
                override fun delete(service: ScrobbleService) { map.remove(service) }
            }
            val repo = ScrobbleRepository(store) { 1_000_000L }
            val settings = ScrobbleSettings(repo, secrets)
            settings.connect(ScrobbleService.ListenBrainz, "user", "tok123")
            val outbox = ScrobbleOutbox(repo)
            val scrobbler = Scrobbler(settings, outbox, scope, historyOn = { true }, wallNow = { 1_000_000L })

            // First tick: duration is 0 (not ready yet) -> eligible() returns null; fresh must stay true.
            val unready = ScrobblePlay("p1", "guest", "dQw4w9WgXcQ", "Song", "Artist", "", 0L, 0L, false)
            scrobbler.tick(1_000L, true, 1_000L) { unready }
            assertNull(scrobbler.meter.play)

            // Next tick: duration is now known (60s -> threshold 30s).
            val ready = unready.copy(durationMs = 60_000L)
            scrobbler.tick(1_000L, true, 2_000L) { ready }
            assertNotNull(scrobbler.meter.play, "Meter must start once metadata arrives")
            for (i in 1..15) scrobbler.tick(2_500L, true, 2_000L + i * 2_500L) { ready }
            assertEquals(1, outbox.rows(ScrobbleService.ListenBrainz).size, "Track must scrobble after threshold")
        } finally {
            scope.cancel()
            store.close()
        }
    }

    @Test
    fun h16ParseYouTubeLinkStripsTrailingPunctuationAndUnwrapsSongLink() {
        assertEquals(
            DesktopSharedTarget.Song("dQw4w9WgXcQ", 0L),
            parseYouTubeLink("Listen to https://music.youtube.com/watch?v=dQw4w9WgXcQ."),
        )
        assertEquals(
            DesktopSharedTarget.Song("dQw4w9WgXcQ", 30_000L),
            parseYouTubeLink("(https://youtu.be/dQw4w9WgXcQ?t=30)!"),
        )
        val universal = assertNotNull(songShareText("Never Gonna Give You Up", "Rick Astley", "dQw4w9WgXcQ", universal = true))
        assertEquals(
            DesktopSharedTarget.Song("dQw4w9WgXcQ", 0L),
            parseYouTubeLink(universal),
            "Riff's own song.link share must parse back cleanly",
        )
        assertNull(parseYouTubeLink("https://evil.example.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test
    fun m23EncoreLongestSessionDoesNotCountInstantSkipsAsThreeMinutes() {
        val base = 1_700_000_000_000L
        val plays = listOf(
            EncorePlay(base, "yt:a", "Song A", listenedMs = 0L, durationMs = 240_000L, ended = EncoreEnded.SKIPPED, source = "local"),
            EncorePlay(base + 1_000L, "yt:b", "Song B", listenedMs = 0L, durationMs = 240_000L, ended = EncoreEnded.SKIPPED, source = "local"),
            EncorePlay(base + 2_000L, "yt:c", "Song C", listenedMs = 90_000L, durationMs = 200_000L, ended = EncoreEnded.FINISHED, source = "local"),
        )
        val (count, timeMs) = encoreLongestSession(plays)
        assertEquals(3, count)
        assertEquals(90_000L, timeMs, "0 ms skipped plays must contribute 0 ms, not 3 minutes each")
    }

    @Test
    fun l8OnsetBuilderHandlesSampleRatesBelow11025HzWithoutDroppingFrames() {
        val sampleRate = 8_000 // < ONSET_RATE (11,025 Hz), so step < 1.0
        val builder = OnsetBuilder(sampleRate, channels = 1, startMs = 0L)
        val seconds = 12
        val pcm = ShortArray(sampleRate * seconds) { i ->
            val t = i.toDouble() / sampleRate
            // Strong 120 BPM (2 Hz) pulse envelope over a 220 Hz tone
            val beatPhase = (t * 2.0) % 1.0
            val env = if (beatPhase < 0.08) 0.9 else 0.05
            (sin(2.0 * PI * 220.0 * t) * env * 30_000.0).toInt().toShort()
        }
        builder.add(pcm)
        val grid = assertNotNull(builder.beats(), "OnsetBuilder must produce a beat grid at 8 kHz")
        assertTrue(grid.bpm in 115.0..125.0 || grid.bpm in 57.0..63.0, "Expected ~120 BPM (got ${grid.bpm})")
    }

    @Test
    fun l16BackupSettingsRejectsNonFiniteEqualizerManualValues() {
        assertNull(AndroidBackupSettings.value("riff_equalizer.manual", JsonPrimitive("0,NaN,0,0,0,0,0")))
        assertNull(AndroidBackupSettings.value("riff_equalizer.manual", JsonPrimitive("0,Infinity,0,0,0,0,0")))
        assertNotNull(AndroidBackupSettings.value("riff_equalizer.manual", JsonPrimitive("1,-2,3,0,-1,2,0")))
    }
}
