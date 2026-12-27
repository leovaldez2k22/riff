package com.musicglass.desktop

import com.musicglass.desktop.audio.*
import com.musicglass.desktop.automix.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.*

/** The last open problems of the 22 December 2026 list: N16, N17, O11, O12 and D6. */
class RemainingProblemsTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    @get:Rule val temporary = TemporaryFolder()

    private fun DesktopHost.context() = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(this) as HostContext
    private fun song(id: String, live: Boolean = false) = EmptyDesktopTrack.copy(id = "youtube:$id", title = id, artist = "Artist", durationMs = 200_000, scope = "guest",
        sourcePath = "youtube:$id", isLive = live)

    // N16: an artist's own address.
    @Test fun anArtistsAddressIsRecognised() {
        for (url in listOf("https://www.youtube.com/@coldplay", "https://music.youtube.com/@coldplay", "https://youtube.com/@coldplay/videos", "https://m.youtube.com/@coldplay?si=tracking"))
            assertEquals(DesktopSharedTarget.Handle("coldplay"), parseYouTubeLink(url), url)
        assertEquals(DesktopSharedTarget.Handle("\u3042\u3044"), parseYouTubeLink("https://www.youtube.com/@%E3%81%82%E3%81%84"))
        for (url in listOf("https://youtu.be/@coldplay", "https://example.com/@coldplay", "https://www.youtube.com/@", "https://www.youtube.com/@a%20b"))
            assertNull(parseYouTubeLink(url), url)
    }

    @Test fun theLookupAsksOnlyAboutTheAddressAndTrustsOnlyAChannel() {
        assertEquals("https://www.youtube.com/@%E3%81%82", handleLookupBody("\u3042")["url"]!!.jsonPrimitive.content)
        assertFailsWith<IllegalArgumentException> { handleLookupBody("a/../b") }
        fun answer(id: String) = Json.parseToJsonElement("""{"endpoint":{"browseEndpoint":{"browseId":"$id","params":"EgC4"}}}""")
        assertEquals("UCDPM_n1atn2ijUwHd0NNRQw", handleBrowseId(answer("UCDPM_n1atn2ijUwHd0NNRQw")))
        assertNull(handleBrowseId(answer("FEmusic_home")))
        assertNull(handleBrowseId(Json.parseToJsonElement("""{"endpoint":{"urlEndpoint":{"url":"https://example.com"}}}""")))
    }

    @Test fun anArtistsAddressOpensTheirPageAndAnUnknownOneSaysSo(): Unit = runBlocking {
        val host = hosts.create()
        host.context().handleLookup = { if (it == "coldplay") "UCDPM_n1atn2ijUwHd0NNRQw" else null }
        host.dispatch(DesktopCommand.OpenYouTubeLink("https://www.youtube.com/@nobodyhere"))
        withTimeout(10_000) { host.state.first { it.notificationMessage == "YouTube Music has no artist at @nobodyhere" } }
        host.dispatch(DesktopCommand.OpenYouTubeLink("https://www.youtube.com/@coldplay"))
        withTimeout(10_000) { host.state.first { it.catalogRequest.id == "UCDPM_n1atn2ijUwHd0NNRQw" } }
    }

    @Test fun anArtistFromTheLibraryOpensTheArtistsPage(): Unit = runBlocking {
        val host = hosts.create()
        host.dispatch(DesktopCommand.BrowseProvider("MPLAUCDPM_n1atn2ijUwHd0NNRQw"))
        withTimeout(10_000) { host.state.first { it.catalogRequest.id == "UCDPM_n1atn2ijUwHd0NNRQw" } }
    }

    // N17: "[offset:+n]" brings the words forward, as other players read it.
    @Test fun aPositiveLyricsOffsetBringsTheWordsForward() {
        val sooner = assertNotNull(parseLrc("[offset:+500]\n[00:02.00]<00:02.00>one <00:03.00>two<00:04.00>", 20_000, "t", "u"))
        assertEquals(1500L, sooner.lines.single().startMs)
        assertEquals(listOf(1500L, 2500L), sooner.lines.single().parts.map { it.startMs })
        assertEquals(2500L, assertNotNull(parseLrc("[offset:-500]\n[00:02.00]one", 20_000, "t", "u")).lines.single().startMs)
        assertEquals(1900L, assertNotNull(parseQrc("[offset:100]\n[2000,2000]one (2000,1000)two(3000,1000)", 20_000)).lines.single().startMs)
    }

    // O11: a dragged song can be dropped again, and is told where.
    @Test fun aDraggedSongSaysWhatLettingGoDoes() {
        val state = SongDragState(); val received = mutableListOf<SongItem>(); val song = song("aaaaaaaaaaa")
        state.register("bar", androidx.compose.ui.geometry.Rect(0f, 100f, 200f, 160f), "Play next") { received += it }
        state.begin(song, androidx.compose.ui.geometry.Offset(10f, 10f))
        assertNull(state.overLabel)
        state.move(androidx.compose.ui.geometry.Offset(50f, 130f))
        assertEquals("Play next", state.overLabel)
        assertTrue(state.drop()); assertEquals(listOf(song), received)
        state.begin(song, androidx.compose.ui.geometry.Offset(10f, 10f))
        assertNull(state.overLabel); assertFalse(state.drop())
    }

    @Test fun aSongAddedToTheQueueSaysSo(): Unit = runBlocking {
        val host = hosts.create(); val before = host.snapshot.queueEntries.size
        host.dispatch(DesktopCommand.AddTrackToQueue(song("bbbbbbbbbbb")))
        withTimeout(10_000) { host.state.first { it.queueEntries.size == before + 1 && it.notificationMessage == "Playing next" } }
    }

    // O12: the calm queue uses what Automix measured, never a guess.
    @Test fun onlyMeasuredSongsAreCalledCalm() {
        val ranked = rankCalmSongs(listOf(CalmCandidate(song("unmeasured"), playCount = 90), CalmCandidate(song("loud"), 138.0, -5.0, 50),
            CalmCandidate(song("mellow"), 74.0, -18.0, 2), CalmCandidate(song("station", live = true), 72.0, -20.0)))
        assertEquals(listOf("mellow", "loud"), ranked.map { it.track.title })
    }

    @Test fun tooFewMeasuredSongsAreFilledFromTheSleepSearches(): Unit = runBlocking {
        val asked = mutableListOf<String>()
        val few = listOf(CalmCandidate(song("mellow"), 74.0, -18.0), CalmCandidate(song("unmeasured")))
        val filled = calmQueue(few) { asked += it; if (asked.size == 1) error("offline") else listOf(song("found"), song("mellow"), song("station", live = true)) }
        assertEquals(SLEEP_MOOD_QUERIES, asked)
        assertEquals(listOf("mellow", "found"), filled.map { it.title })
        val many = (1..CALM_MEASURED_ENOUGH).map { CalmCandidate(song("m$it"), 60.0 + it) }
        assertEquals(CALM_MEASURED_ENOUGH, calmQueue(many) { fail("nothing needs looking up") }.size)
    }

    @Test fun tempoAndLoudnessComeFromAutomixsOwnFiles() {
        val folder = temporary.newFolder("envelopes")
        fun envelope(db: Float, bpm: Double) = TrackEnvelope(0, FloatArray(200) { db }, FloatArray(200) { db }, 60_000, BeatGrid(bpm, LongArray(8) { it * 500L }, longArrayOf(0), 1f, 1f))
        val store = AnalysisStore(folder, version = ANALYSIS_VERSION_MODEL, keys = true)
        store.write("aa:windows-f32-s16-v1:head", envelope(-9f, 120.0)); store.write("aa:windows-f32-s16-v1:tail", envelope(-19f, 70.0))
        store.write("bb:windows-f32-s16-v1:head", TrackEnvelope(0, FloatArray(200) { -12f }, FloatArray(200) { -12f }, 60_000))
        val found = cachedSongMeasures(folder)
        assertEquals(SongMeasures(70.0, -19.0), found["aa"]); assertEquals(SongMeasures(null, -12.0), found["bb"])
        assertEquals(mapOf("aa" to 70.0), cachedDjTempos(folder))
    }

    @Test fun theButtonPlaysTheCalmQueueAndSetsTheTimer(): Unit = runBlocking {
        val host = hosts.create()
        host.context().calmSearch = { query -> if (query == SLEEP_MOOD_QUERIES[0]) listOf(song("ccccccccccc")) else listOf(song("ddddddddddd")) }
        host.dispatch(DesktopCommand.StartCalmSleepQueue)
        val state = withTimeout(10_000) { host.state.first { it.notificationMessage == "Calm sleep queue started (2 songs)" } }
        assertEquals(listOf("ccccccccccc", "ddddddddddd"), state.queueEntries.map { it.song.title })
        assertEquals(SleepMode.Deadline, state.sleep.mode)
    }

    @Test fun withNothingMeasuredAndNoConnectionTheQueueIsLeftAlone(): Unit = runBlocking {
        val host = hosts.create(); val before = host.snapshot.queueEntries
        host.context().calmSearch = { error("offline") }
        host.dispatch(DesktopCommand.StartCalmSleepQueue)
        val state = withTimeout(10_000) { host.state.first { it.notificationMessage == "No calm songs found. Check your connection and try again" } }
        assertEquals(before, state.queueEntries); assertEquals(SleepMode.Off, state.sleep.mode)
    }

    // D6: the installer's step that makes the quick-start file.
    private fun jar(folder: File, name: String, vararg classes: String) = File(folder, name).also { file ->
        ZipOutputStream(file.outputStream()).use { zip -> classes.forEach { zip.putNextEntry(ZipEntry(it)); zip.closeEntry() } }
    }

    @Test fun theAppsClassesComeFirstAndUnusedLibrariesAreLeftOut() {
        val app = jar(temporary.newFolder("app"), "desktop.jar", "org/other/Z.class", "androidx/compose/A.class", "com/ibm/icu/B.class", "com/musicglass/desktop/M.class",
            "META-INF/versions/9/C.class", "module-info.class", "models/x.bin")
        assertEquals(listOf("com.musicglass.desktop.M", "androidx.compose.A", "org.other.Z"), PackagedClassArchive.classNames(listOf(app, File("missing.jar"))))
    }

    @Test fun classesAreLoadedWithoutBeingStartedAndBrokenOnesArePassedOver() {
        val loaded = PackagedClassArchive.load(listOf("com.musicglass.desktop.NoSuchClass", NeverStarted::class.java.name), javaClass.classLoader)
        assertEquals(1, loaded); assertNull(System.getProperty("riff.test.started"), "loading must not run a class's own start-up")
        assertEquals(0, PackagedClassArchive.load(listOf("java.lang.String"), javaClass.classLoader, budgetMs = 0))
    }

    /** 24 December 2026: on one thread the 40 s ran out before every class was loaded, and Search then froze on its first visit. */
    @Test fun severalThreadsShareTheClassesAndEachIsAskedForOnce() {
        val asked = java.util.Collections.synchronizedList(ArrayList<Pair<String, Thread>>())
        val loader = object : ClassLoader(javaClass.classLoader) {
            override fun loadClass(name: String): Class<*> { asked += name to Thread.currentThread(); Thread.sleep(5); return super.loadClass(name) }
        }
        val names = PackagedClassArchive.classNames(System.getProperty("java.class.path").split(File.pathSeparatorChar).map(::File)).take(40)
        assertEquals(names.size, PackagedClassArchive.load(names, loader, threads = 4))
        assertEquals(names.sorted(), asked.map { it.first }.filter { it in names }.sorted()); assertTrue(asked.map { it.second }.distinct().size > 1)
    }

    @Test fun anInstallPreparesOnceAndAnUpdateRunsTheStepAgain() {
        val app = temporary.newFolder("app"); jar(app, "desktop.jar", "java/lang/String.class"); val archive = File(app, "riff-app.jsa"); var again = 0
        fun prepare() = PackagedClassArchive.prepare(archive, { again++ }, app, listOf(File(app, "desktop.jar")), minBytes = 4)
        assertEquals(1, prepare(), "nothing there yet: load, and the JVM writes the file as it exits"); assertEquals(0, again)
        archive.writeBytes(ByteArray(16)); assertEquals(0, prepare()); assertEquals(0, again, "a good file is kept"); assertTrue(archive.isFile)
        jar(app, "desktop.jar", "java/lang/String.class", "java/lang/Integer.class")
        prepare(); assertEquals(1, again, "an update's old file is removed and the step runs in a fresh process"); assertFalse(archive.exists())
    }

    @Test fun theInstallerRunsTheStepAndNeverFailsForIt() {
        val wxs = File("packaging/wix/main.wxs").readText()
        assertTrue("Riff.exe&quot; ${PackagedClassArchive.PREPARE_ARGUMENT}" in wxs)
        val action = Regex("<CustomAction Id=\"RiffPrepareLaunch\"[^>]*>").find(wxs)!!.value
        assertTrue("Return=\"ignore\"" in action && "Execute=\"deferred\"" in action && "Impersonate=\"yes\"" in action, action)
    }

    private object NeverStarted { init { System.setProperty("riff.test.started", "yes") } }
}
