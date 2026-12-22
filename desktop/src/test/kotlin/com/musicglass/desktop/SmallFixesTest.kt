package com.musicglass.desktop

import com.musicglass.desktop.audio.NightModePreset
import com.musicglass.desktop.audio.DesktopDspControls
import com.musicglass.desktop.audio.VocalClarityLevel
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking

/** Small fixes from the Riff for Windows list (23 December 2026). */
class SmallFixesTest {
    /** L7: a 15-minute timer said 14 min at once, the last minute said 0 min, and a timer that had run out stayed. */
    @Test fun theSleepTimerRoundsUpAndEnds() {
        val now = 1_000_000L
        fun left(ms: Long) = sleepRemainingLabel(SleepPlan(SleepMode.Deadline, now + ms), now)
        assertEquals("15 min", left(15 * 60_000L)); assertEquals("15 min", left(15 * 60_000L - 1)); assertEquals("1 min", left(1))
        assertNull(left(0)); assertNull(left(-60_000))
    }

    /** N16 */
    @Test fun liveAndEmbeddedLinksOpen() {
        val id = "dQw4w9WgXcQ"
        for (url in listOf("https://www.youtube.com/live/$id", "https://www.youtube.com/embed/$id"))
            assertEquals(DesktopSharedTarget.Song(id), parseYouTubeLink(url), url)
    }

    /** M8 */
    @Test fun theSameSongListedTwiceIsTaken() {
        fun candidate(id: String, title: String, ms: Long) = ImportCandidate(ImportTrack(id, title, "Fixture Band"), ms)
        val row = ImportRow(1, "First Light", "Fixture Band", durationMs = 215_000)
        val twice = classifyImport(row, listOf(candidate("song0000001", "First Light", 215_000), candidate("song0000002", "First Light", 215_400)))
        assertEquals(ImportStatus.Matched, twice.status); assertEquals("song0000001", twice.chosen?.videoId)
        val remaster = classifyImport(row.copy(title = "First Light (Remastered)"), listOf(candidate("song0000003", "First Light (Remaster)", 215_000)))
        assertEquals(ImportStatus.Matched, remaster.status)
    }

    /** M7: switching an effect used to jump from one level to another within one sample, which is heard as a click. */
    @Test fun soundEffectsGlideInAndOut() {
        val rate = 48_000; val block = 480
        fun biggestStep(on: DesktopDspControls): Float {
            val dsp = FloatDesktopDsp().apply { volume = 1f; gain = 1f; reset() }
            var time = 0; var before = 0f; var beforeThat = 0f; var worst = 0f
            for (turn in 0 until 60) {
                dsp.applyControls(if (turn in 20 until 40) on else DesktopDspControls(), turn.toLong() + 1)
                val samples = FloatArray(block * 2) { i -> (.5 * sin(2 * Math.PI * 100 * (time + i / 2) / rate)).toFloat() }
                dsp.process(samples, block)
                for (f in 0 until block) {
                    val now = samples[f * 2]
                    if (turn > 0) worst = maxOf(worst, abs(now - 2 * before + beforeThat))
                    beforeThat = before; before = now
                }
                time += block
            }
            return worst
        }
        for (on in listOf(DesktopDspControls(nightMode = NightModePreset.entries.last()), DesktopDspControls(vocalClarity = VocalClarityLevel.entries.last()),
            DesktopDspControls(spatialAudioEnabled = true, headphonesActive = true))) {
            val step = biggestStep(on)
            assertTrue(step < .02f, "$on: a jump of $step")
        }
    }

    /** N7: one lookup that YouTube does not answer must not leave every song without a count for good. */
    @Test fun anUnansweredCountIsAskedAgain() = runBlocking {
        val asked = CopyOnWriteArrayList<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val enricher = PlayCountEnricher(PlayCountFetcher { url, _ -> asked += url; null }, scope)
        val song = ProviderHomeCard("Song", "Artist", null, videoId = "vid00000001", kind = CatalogKind.Song)
        enricher.enrich(listOf(song), false); val first = asked.size
        assertTrue(first > 0)
        enricher.enrich(listOf(song), false)
        assertEquals(first, asked.size, "it rests for a minute first")
        val answered = PlayCountEnricher(PlayCountFetcher { url, _ -> asked += url; "{}" }, scope)
        asked.clear(); answered.enrich(listOf(song), false); val once = asked.size
        answered.enrich(listOf(song), false)
        assertEquals(once, asked.size, "a song YouTube has no count for is not asked again")
        enricher.close(); answered.close()
    }

    /** H15: Windows' folder window can be prepared (it is not shown here). */
    @Test fun windowsFolderWindowIsAvailable() {
        if (!System.getProperty("os.name").startsWith("Windows")) return
        var answer: WindowsFolderPicker.Answer? = null
        Thread { answer = WindowsFolderPicker.pick(null, "Add music folder", java.io.File(System.getProperty("java.io.tmpdir")), show = false) }.apply { start(); join(10_000) }
        assertEquals(WindowsFolderPicker.Answer.Cancelled, answer)
    }

    /** H10 */
    @Test fun hiddenSongsAreKeptInTheSettings() {
        val saved = DesktopSettings(hiddenPcSongs = setOf("local:a", "local:b"))
        assertEquals(saved.hiddenPcSongs, DesktopSettings.fromJson(saved.toJson()).hiddenPcSongs)
        assertEquals(emptySet(), DesktopSettings.fromJson(DesktopSettings().toJson()).hiddenPcSongs)
    }

    private fun chunk(sequence: Int?, startMs: Long, init: Boolean = false) = com.metrolist.innertubex.sabr.SabrChunk(byteArrayOf(1), 0L, init, sequence, startMs, 2_000L)

    /** N8: a download that breaks is asked for again from the piece that was not finished, not left frozen. */
    @Test fun aBrokenVideoDownloadCarriesOn() {
        val asked = CopyOnWriteArrayList<Long>()
        val feed = SabrSegmentFeed({ from -> asked += from; kotlinx.coroutines.flow.flow {
            emit(chunk(null, 0, init = true))
            var at = from
            while (at < 12_000) {
                emit(chunk((at / 2_000).toInt(), at))
                if (asked.size == 1 && at == 4_000L) throw java.io.IOException("connection reset")
                at += 2_000
            }
        } }, 0L, wrap = { _, media -> media }, retryMs = 5L)
        val starts = (1..6).map { assertNotNull(feed.next(5_000), "piece $it").startMs }
        feed.close()
        assertEquals(listOf(0L, 2_000L, 4_000L, 6_000L, 8_000L, 10_000L), starts, "each piece once, in order")
        assertEquals(listOf(0L, 4_000L), asked.toList())
    }

    /** G16: the dropped row stays where it was dropped until the real order comes. */
    @Test fun aDroppedQueueRowStaysPut() {
        val move = QueueMoveInFlight(listOf("a", "b", "c", "d"), 1, 3)
        assertEquals(listOf("a", "c", "d", "b"), move.applyTo(listOf("a", "b", "c", "d")) { it })
        assertEquals(listOf("a", "c", "d", "b"), move.applyTo(listOf("a", "c", "d", "b")) { it }, "the answer has come: nothing is moved twice")
        assertEquals(listOf("b", "c", "d"), move.applyTo(listOf("b", "c", "d")) { it }, "another change wins")
        assertEquals(listOf("a"), (null as QueueMoveInFlight?).applyTo(listOf("a")) { it })
    }

    /** G14 */
    @Test fun songAndEpisodePlayersCrossFade() {
        val swap = PlayerSwap(0)
        swap.turnTo(2, animate = false)
        assertEquals(1f, swap.entering); assertEquals(0, swap.leaving); assertFalse(swap.songUnder)
        swap.turnTo(0, animate = true)
        assertEquals(2, swap.leaving, "the episode fades over the song"); swap.settle(); assertEquals(0, swap.leaving)
        swap.songWasUp = true
        swap.turnTo(1, animate = true)
        assertTrue(swap.songUnder); assertEquals(0f, swap.entering, "the station fades in over the song")
        swap.settle(); assertEquals(1f, swap.entering); assertFalse(swap.songUnder)
        swap.turnTo(2, animate = true)
        assertEquals(1, swap.leaving); assertEquals(1f, swap.entering); assertFalse(swap.songUnder)
    }

    /** N14 */
    @Test fun aClipCanStartAndEndWhereChosen() {
        val song = 200_000L
        assertEquals(ClipCut(42_000, 72_000), movedClip(song, 42_000, 30_000))
        assertEquals(ClipCut(170_000, 200_000), movedClip(song, 195_000, 30_000), "it stays inside the song and keeps its length")
        assertEquals(ClipCut(10_000, 70_000), movedClip(song, 10_000, 90_000)); assertEquals(ClipCut(10_000, 15_000), movedClip(song, 10_000, 1_000))
        assertNull(movedClip(4_000, 0, 30_000))
        val menu = songActions(EmptyDesktopTrack.copy(id = "youtube:song0000001", title = "A", artist = "B", scope = "guest", durationMs = song), ActionContext({}, downloaded = true, onSaveClip = {}))
        assertTrue(menu.any { it.id == "save-clip" })
    }

    /** H6: the mini player's menu window opens under its button, or above it at the foot of the screen. */
    @Test fun theMiniMenuStaysOnTheScreen() {
        val work = java.awt.Rectangle(0, 0, 1920, 1040)
        assertEquals(java.awt.Point(460, 130), miniMenuPosition(java.awt.Rectangle(760, 100, 40, 30), work, 340, 520))
        assertEquals(java.awt.Point(460, 380), miniMenuPosition(java.awt.Rectangle(760, 900, 40, 30), work, 340, 520))
        assertEquals(java.awt.Point(0, 130), miniMenuPosition(java.awt.Rectangle(10, 100, 40, 30), work, 340, 520))
    }
}
