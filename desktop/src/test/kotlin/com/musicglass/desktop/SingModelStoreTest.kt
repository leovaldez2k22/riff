package com.musicglass.desktop

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*

/** The model in this project; the app itself fetches it. */
internal fun projectSingModel() = listOf(File("../app/src/plusDebug/assets/sing/spleeter-2stems.onnx"), File("app/src/plusDebug/assets/sing/spleeter-2stems.onnx")).first { it.isFile }

class SingModelStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val bytes = ByteArray(200_000) { (it % 251).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun store(at: File, free: Long = Long.MAX_VALUE, open: () -> InputStream) = SingModelStore(at, bytes.size.toLong(), sha, { free }, open)

    @Test fun aCheckedModelStaysUntilItIsDeletedAndIsFetchedOnce() = runBlocking {
        val at = folder.newFolder(); var asked = 0; val seen = mutableListOf<Float>()
        val store = store(at) { asked++; bytes.inputStream() }; assertNull(store.kept())
        assertNull(store.fetch { seen += it }); assertContentEquals(bytes, store.kept()!!.readBytes()); assertEquals(1f, seen.last()); assertEquals(seen.sorted(), seen)
        assertNull(store.fetch {}); assertEquals(1, asked); assertTrue(store.delete()); assertNull(store.kept())
    }
    @Test fun whatIsWrongShortTooLongOrOutOfReachLeavesNothing() = runBlocking {
        val at = folder.newFolder()
        assertEquals(SING_WRONG_FILE, store(at) { ByteArray(bytes.size).inputStream() }.fetch {})
        assertEquals(SING_WRONG_FILE, store(at) { (bytes + 1).inputStream() }.fetch {})
        assertEquals(SING_UNREACHABLE, store(at) { bytes.copyOf(1000).inputStream() }.fetch {})
        assertEquals(SING_UNREACHABLE, store(at) { throw java.io.IOException("offline") }.fetch {})
        assertEquals(SING_NO_SPACE, store(at, free = 10) { error("must not ask") }.fetch {})
        assertTrue(at.listFiles()!!.isEmpty())
    }
    @Test fun stoppingEndsAReadThatWaitsForTheNetwork() = runBlocking {
        val at = folder.newFolder(); val waiting = CountDownLatch(1); val closed = CountDownLatch(1)
        val store = store(at) { object : InputStream() {
            override fun read(): Int = error("whole blocks only")
            override fun read(b: ByteArray, off: Int, len: Int): Int { waiting.countDown(); closed.await(); throw java.io.IOException("closed") }
            override fun close() { closed.countDown() }
        } }
        val job = launch(Dispatchers.IO) { store.fetch {} }; withContext(Dispatchers.IO) { waiting.await() }
        withTimeout(10_000) { job.cancelAndJoin() }; assertTrue(at.listFiles()!!.isEmpty())
    }
    @Test fun thePanelFetchesOffersAgainAndDeletes() {
        val directory = folder.newFolder()
        val host = DesktopHost(directory = directory, audioBridge = testAudioBridge(directory, PcmDecoderFactory { TestDecoderFactory.open(FixtureTracks.all.first().id) }), executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            initialState = HostSnapshot(currentTrack = FixtureTracks.all.first()))
        host.use {
            var works = false; val sing = host.sing; sing.model = store(File(directory, "sing/model")) { if (works) bytes.inputStream() else throw java.io.IOException("offline") }
            val view = { host.snapshot.sing }
            fun waitFor(done: () -> Boolean) { val until = System.nanoTime() + 30_000_000_000L; while (!done()) { check(System.nanoTime() < until) { "did not settle: ${view()}" }; Thread.sleep(5) } }
            host.dispatch(DesktopCommand.OpenSing); assertEquals(SingSongStatus.NoModel, view().status); assertEquals(0L, view().modelBytes)
            host.dispatch(DesktopCommand.Sing(SingPanelAction.Fetch)); waitFor { view().fetch?.failure == SING_UNREACHABLE }
            works = true; host.dispatch(DesktopCommand.Sing(SingPanelAction.Fetch)); waitFor { view().fetch == null && view().status != SingSongStatus.NoModel }; assertEquals(bytes.size.toLong(), view().modelBytes)
            host.dispatch(DesktopCommand.Sing(SingPanelAction.DeleteModel)); waitFor { view().status == SingSongStatus.NoModel }; assertNull(sing.model.kept())
        }
    }
}
