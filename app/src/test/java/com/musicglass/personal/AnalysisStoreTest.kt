package com.musicglass.personal

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Automix stage A: a song's analysis kept on the phone, read back as it was written. */
class AnalysisStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private fun envelope(beats: Boolean = true) = TrackEnvelope(181_000, FloatArray(450) { -20f - it % 7 }, FloatArray(450) { -30f + it % 3 }, 226_000,
        if (beats) BeatGrid(122.0, longArrayOf(181_200, 181_692, 182_184), longArrayOf(181_200), .62f, .41f) else null)

    @Test fun whatIsWrittenIsReadBack() {
        val store = AnalysisStore(folder.root)
        store.write("yt:abc:tail", envelope())
        val read = store.read("yt:abc:tail")!!
        val wrote = envelope()
        assertEquals(wrote.startMs, read.startMs); assertEquals(wrote.durationMs, read.durationMs)
        assertArrayEquals(wrote.loudnessDb, read.loudnessDb, 0f); assertArrayEquals(wrote.lowDb, read.lowDb, 0f)
        assertEquals(122.0, read.beats!!.bpm, 0.0); assertArrayEquals(wrote.beats!!.beatsMs, read.beats!!.beatsMs)
        assertArrayEquals(wrote.beats!!.downbeatsMs, read.beats!!.downbeatsMs); assertEquals(.41f, read.beats!!.downbeatConfidence, 0f)
        assertEquals(wrote.audibleEndMs(), read.audibleEndMs())
    }

    @Test fun aSongWithoutAPulseKeepsNone() {
        val store = AnalysisStore(folder.root)
        store.write("local:7:head", envelope(beats = false))
        assertNull(store.read("local:7:head")!!.beats)
    }

    @Test fun theModelsBeatsAreNeverTakenFromAnAnalysisWithoutIt() {
        // A build with the model; Smart wrote the song with stage 2's tracker (the model runs only for Automix).
        val store = AnalysisStore(folder.root, version = ANALYSIS_VERSION_MODEL)
        store.write("yt:s:tail", envelope(), beatModel = false)
        assertNull("Automix wants the model's", store.read("yt:s:tail"))
        assertNotNull("kept for Smart until the model's replaces it", store.read("yt:s:tail", beatModel = false))
        store.write("yt:s:tail", envelope())
        assertNotNull("the model's serves both", store.read("yt:s:tail", beatModel = false))
        assertNotNull(store.read("yt:s:tail"))
        // A build without the model has only the one kind.
        val plain = AnalysisStore(folder.newFolder())
        plain.write("yt:p:tail", envelope(), beatModel = false)
        assertNotNull(plain.read("yt:p:tail"))
    }

    @Test fun switchingToLightReusesTheEnvelopeAndPreservesModelBytesForTheReturn() {
        val key = "yt:shared:tail"
        val plus = AnalysisStore(folder.root, version = ANALYSIS_VERSION_MODEL)
        plus.write(key, envelope())
        val file = folder.root.listFiles()!!.single()
        val original = file.readBytes()
        val riff = AnalysisStore(folder.root, version = ANALYSIS_VERSION)
        val light = riff.read(key, beatModel = false)!!
        assertArrayEquals(envelope().loudnessDb, light.loudnessDb, 0f)
        assertNull("the light reader uses the envelope without learned beats", light.beats)
        assertArrayEquals("reading never rewrites the model analysis", original, file.readBytes())
        assertNotNull("returning to Plus still has its beat grid", plus.read(key)!!.beats)
    }

    @Test fun anUnsupportedModelRequestDoesNotDeleteAValidOtherEditionCache() {
        val key = "yt:shared:head"
        AnalysisStore(folder.root, version = ANALYSIS_VERSION_MODEL).write(key, envelope())
        val riff = AnalysisStore(folder.root)
        assertNull(riff.read(key, beatModel = true))
        assertNotNull(riff.read(key, beatModel = false))
        assertNotNull(AnalysisStore(folder.root, version = ANALYSIS_VERSION_MODEL).read(key))
    }

    @Test fun missingOtherKeysAndOtherVersionsReadAsNothing() {
        val store = AnalysisStore(folder.root)
        assertNull(store.read("yt:none:tail"))
        val bytes = encodeEnvelope(envelope(), "yt:a:tail")
        assertNull("another key", decodeEnvelope(bytes, "yt:b:tail"))
        val older = bytes.copyOf().also { it[7] = (ANALYSIS_VERSION + 1).toByte() }
        assertNull("another analysis", decodeEnvelope(older, "yt:a:tail"))
        assertNull("cut short", decodeEnvelope(bytes.copyOf(bytes.size / 2), "yt:a:tail"))
    }

    @Test fun theLeastRecentlyUsedGoFirst() {
        val store = AnalysisStore(folder.root, keep = 3)
        listOf("a", "b", "c").forEachIndexed { i, id ->
            store.write("yt:$id:tail", envelope())
            setAge(store, "yt:$id:tail", i)
        }
        store.read("yt:a:tail"); setAge(store, "yt:a:tail", 10)
        store.write("yt:d:tail", envelope())
        assertNull("b was the oldest", store.read("yt:b:tail"))
        assertNotNull(store.read("yt:a:tail")); assertNotNull(store.read("yt:c:tail")); assertNotNull(store.read("yt:d:tail"))
    }

    /** Files written in one test share a second; give each its own age. */
    private fun setAge(store: AnalysisStore, key: String, order: Int) {
        val f = folder.root.listFiles()!!.single { decodeEnvelope(it.readBytes(), key) != null }
        f.setLastModified(1_000_000_000_000L + order * 10_000L)
    }

    @Test fun theOldSmartSwitchIsReadAsTheChoice() {
        assertEquals(BlendMode.Crossfade, blendMode(null, smart = false))
        assertEquals(BlendMode.Smart, blendMode(null, smart = true))
        assertEquals(BlendMode.Automix, blendMode("automix", smart = false))
        assertEquals("an unknown value", BlendMode.Smart, blendMode("dj", smart = true))
    }

    @Test fun classicalBlendsPlainlyByItsArtistsGenres() {
        assertEquals(listOf("Yo-Yo Ma", "Kathryn Stott"), artistNames("Yo-Yo Ma & Kathryn Stott"))
        assertEquals(listOf("Calvin Harris", "Dua Lipa"), artistNames("Calvin Harris, Dua Lipa"))
        assertEquals(emptyList<String>(), artistNames(null))
        assertEquals(true, classicalGenres(listOf("Classical")))
        assertEquals(true, classicalGenres(listOf("modern classical", "piano")))
        assertEquals(true, classicalGenres(listOf("opera")))
        assertEquals(false, classicalGenres(listOf("pop", "dance")))
    }

    // Automix plan 2.5.
    @Test fun aKeyIsKeptWhereTheEditionReadsKeys() {
        val keyed = envelope().let { TrackEnvelope(it.startMs, it.loudnessDb, it.lowDb, it.durationMs, it.beats, it.kDb, KeyGuess(9, true, .71f)) }
        val plus = AnalysisStore(folder.root, keys = true)
        plus.write("yt:k:tail", keyed)
        assertEquals(KeyGuess(9, true, .71f), plus.read("yt:k:tail")!!.key)
        assertEquals("Riff reads a file with a key block", 181_000L, AnalysisStore(folder.root).read("yt:k:tail")!!.startMs)
        plus.write("yt:none:tail", envelope())
        assertNotNull("read, and no key sure", plus.read("yt:none:tail"))
        assertNull(plus.read("yt:none:tail")!!.key)
        AnalysisStore(folder.root).write("yt:old:tail", keyed)
        assertNull("no key block (Riff's, or before 2.5): read again in Riff+", plus.read("yt:old:tail"))
    }

    // Automix plan 2.6.
    @Test fun theVocalLaneIsKeptToHalfADecibel() {
        val lane = FloatArray(450) { -60f + it % 40 + .3f }
        val sung = envelope().let { TrackEnvelope(it.startMs, it.loudnessDb, it.lowDb, it.durationMs, it.beats, it.kDb, null, lane) }
        val plus = AnalysisStore(folder.root, keys = true)
        plus.write("yt:v:tail", sung)
        assertArrayEquals(lane, plus.read("yt:v:tail")!!.vocalDb, .26f)
        plus.write("yt:w:tail", envelope())
        assertNull(plus.read("yt:w:tail")!!.vocalDb)
    }

    // Automix plan 2.1.
    @Test fun aPartialHeadIsNotKept() {
        val store = AnalysisStore(folder.root)
        store.write("yt:abc:head:partial", envelope())
        assertNull(store.read("yt:abc:head:partial"))
        assertEquals("nothing on disk", 0, folder.root.walk().count { it.isFile })
    }

    @Test fun aPrefixIsTheUnbrokenRunFromTheStart() {
        assertEquals(0L, cachedPrefixBytes(emptyList()))
        assertEquals(0L, cachedPrefixBytes(listOf(1_000L to 500L)))
        assertEquals("touching and overlapping spans, in any order", 3_000L, cachedPrefixBytes(listOf(1_000L to 2_000L, 0L to 1_000L, 500L to 100L, 4_000L to 9_000L)))
    }

    @Test fun aPartialHeadIsReadAgainAsThePreloadGrows() {
        assertFalse("not even the header", partialHeadDue(CACHED_HEAD_BYTES - 1, null, null))
        assertTrue(partialHeadDue(CACHED_HEAD_BYTES, null, null))
        assertFalse("grown by less than a quarter", partialHeadDue(1_200_000, 1_000_000, 12_000))
        assertTrue(partialHeadDue(1_250_000, 1_000_000, 12_000))
        assertFalse("the head is whole", partialHeadDue(2_000_000, 1_000_000, 29_500))
    }

    @Test fun aPartialHeadIsUsedFromEightSecondsAndItsBeatsFromTwelve() {
        fun head(blocks: Int) = TrackEnvelope(0, FloatArray(blocks) { -12f }, FloatArray(blocks) { -20f }, 200_000,
            BeatGrid(120.0, longArrayOf(500, 1_000, 1_500), longArrayOf(500), .9f, .7f))
        assertNull(partialHead(head(79)))
        assertNull("eight seconds: no beats", partialHead(head(80))!!.beats)
        assertNotNull(partialHead(head(120))!!.beats)
    }

    @Test fun aStreamsHeadIsReadFromAsMuchOfItsStartAsThirtySecondsTake() {
        // A 4 MB, 240 s stream: 32 s and a quarter more, never less than the container's header.
        assertEquals((4_000_000.0 * (30_000 * 1.25 + 2_000) / 240_000).toLong(), cachedHeadBytes(4_000_000, 240_000))
        assertEquals(CACHED_HEAD_BYTES, cachedHeadBytes(1_000_000, 600_000))
        assertEquals("a short song is read whole", 300_000L, cachedHeadBytes(300_000, 20_000))
    }

    @Test fun smartKeepsStageOnesTimingAndAutomixMovesItOntoTheBeat() {
        val beats = BeatGrid(120.0, LongArray(100) { 180_000 + it * 500L }, LongArray(25) { 180_000 + it * 2_000L }, .9f, .9f)
        val tail = TrackEnvelope(180_000, FloatArray(450) { if (it < 380) -12f else -80f }, FloatArray(450) { -20f }, 226_000, beats)
        val head = TrackEnvelope(0, FloatArray(300) { -12f }, FloatArray(300) { -20f }, 200_000,
            BeatGrid(120.0, LongArray(60) { 250 + it * 500L }, LongArray(15) { 250 + it * 2_000L }, .9f, .9f))
        val smart = planSmartTransition(tail, head, 6_000, onBeat = false)!!
        val automix = planSmartTransition(tail, head, 6_000)!!
        assertEquals(false, smart.onBeat); assertEquals(true, automix.onBeat)
        assertEquals(0L, (automix.startMs - 180_000) % 2_000)
    }
}
