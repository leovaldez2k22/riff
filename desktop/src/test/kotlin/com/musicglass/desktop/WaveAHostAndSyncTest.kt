package com.musicglass.desktop

import com.musicglass.data.ListeningSpan
import com.musicglass.data.Scopes
import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.data.TrackRecord
import com.musicglass.desktop.sync.DesktopSyncStore
import com.musicglass.sync.SyncKind
import com.musicglass.sync.SyncRecord
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.util.date.GMTDate
import io.ktor.util.date.Month
import io.ktor.util.date.WeekDay
import io.ktor.utils.io.ByteReadChannel
import java.io.File
import java.sql.DriverManager
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave A of the 0.50.0 desktop plan: crash-safe host startup and actor loops (BOOT-11), the preloaded settings read
 * (BOOT-02), listening-history buffer pressure (HOST-03), one durable sync transaction (DATA-05), lyrics HTTP body
 * release (NET-05) and bounded quarantined update data (HOST-09).
 */
class WaveAHostAndSyncTest {
    @get:Rule val folder = TemporaryFolder()

    /** An actor executor the test runs itself, so a fatal error can be observed without losing the host object. */
    private class ManualExecutor : java.util.concurrent.Executor {
        private val pending = java.util.concurrent.ConcurrentLinkedQueue<Runnable>()
        override fun execute(command: Runnable) { pending.add(command) }
        fun runAll() {
            while (true) {
                val next = pending.poll() ?: break
                next.run()
            }
        }
    }

    private fun quit(context: HostContext, executor: ManualExecutor) {
        // The actor is stopped before close(), so close() does not wait on a task this executor will never run.
        runCatching {
            context.enqueue { context.handle(DesktopCommand.Quit) }
            executor.runAll()
            context.close()
        }
    }

    @Test fun aLinkageErrorDuringStartupStillOpensTheShellWithANotice() {
        val dir = folder.newFolder("boot11-start")
        val bridge = testAudioBridge(dir)
        val executor = ManualExecutor()
        val context = HostContext(
            audioBridge = bridge,
            directory = dir,
            executor = executor,
            audioExecutor = java.util.concurrent.Executor { it.run() },
            enableDataLayer = true,
            searchProvider = { emptyList() },
            scrobbleFactory = { _, _ -> throw NoClassDefFoundError("com/musicglass/Missing") },
        )
        try {
            executor.runAll()
            assertTrue(context.snapshot.initialized, "the shell must open even when startup hit a linkage error")
            val notice = assertNotNull(context.snapshot.notificationMessage)
            assertTrue(notice.startsWith("Could not finish starting"), "notice was: $notice")
            assertTrue(notice.contains("Missing"), "the notice names the failure type: $notice")
        } finally {
            quit(context, executor)
            bridge.close()
            dir.deleteRecursively()
        }
    }

    @Test fun aFatalJvmErrorAtStartupIsNoticedThenRethrown() {
        val dir = folder.newFolder("boot11-start-fatal")
        val bridge = testAudioBridge(dir)
        val executor = ManualExecutor()
        val context = HostContext(
            audioBridge = bridge,
            directory = dir,
            executor = executor,
            audioExecutor = java.util.concurrent.Executor { it.run() },
            enableDataLayer = true,
            searchProvider = { emptyList() },
            scrobbleFactory = { _, _ -> throw OutOfMemoryError("wave-a-fatal") },
        )
        try {
            assertFailsWith<OutOfMemoryError> { executor.runAll() }
            assertTrue(context.snapshot.initialized, "state is published before a fatal error is rethrown")
            assertTrue(assertNotNull(context.snapshot.notificationMessage).contains("wave-a-fatal"))
        } finally {
            quit(context, executor)
            bridge.close()
            dir.deleteRecursively()
        }
    }

    @Test fun aLinkageErrorInsideTheActorClearsBusyAndPostsANotice() {
        val dir = folder.newFolder("boot11-actor")
        val bridge = testAudioBridge(dir)
        val executor = ManualExecutor()
        val context = HostContext(
            audioBridge = bridge,
            directory = dir,
            executor = executor,
            audioExecutor = java.util.concurrent.Executor { it.run() },
            enableDataLayer = false,
            searchProvider = { emptyList() },
        )
        try {
            executor.runAll()
            context.mutableState.value = context.snapshot.copy(busy = true)
            context.enqueue { throw NoClassDefFoundError("com/musicglass/ActorMissing") }
            executor.runAll()
            assertFalse(context.snapshot.busy, "a failed actor action must not leave the host busy")
            assertTrue(assertNotNull(context.snapshot.notificationMessage).contains("ActorMissing"))
        } finally {
            quit(context, executor)
            bridge.close()
            dir.deleteRecursively()
        }
    }

    @Test fun aFatalJvmErrorInsideTheActorIsNoticedThenRethrown() {
        val dir = folder.newFolder("boot11-actor-fatal")
        val bridge = testAudioBridge(dir)
        val executor = ManualExecutor()
        val context = HostContext(
            audioBridge = bridge,
            directory = dir,
            executor = executor,
            audioExecutor = java.util.concurrent.Executor { it.run() },
            enableDataLayer = false,
            searchProvider = { emptyList() },
        )
        try {
            executor.runAll()
            context.mutableState.value = context.snapshot.copy(busy = true)
            assertFailsWith<OutOfMemoryError> {
                context.enqueue { throw OutOfMemoryError("wave-a-actor-fatal") }
                executor.runAll()
            }
            assertFalse(context.snapshot.busy)
            assertTrue(assertNotNull(context.snapshot.notificationMessage).contains("wave-a-actor-fatal"))
        } finally {
            quit(context, executor)
            bridge.close()
            dir.deleteRecursively()
        }
    }

    @Test fun preloadedSettingsAreConsumedWithoutAReadOfTheFile() {
        val dir = folder.newFolder("boot02-settings")
        val bridge = testAudioBridge(dir)
        val executor = ManualExecutor()
        val context = HostContext(
            audioBridge = bridge,
            directory = dir,
            executor = executor,
            audioExecutor = java.util.concurrent.Executor { it.run() },
            enableDataLayer = false,
            searchProvider = { emptyList() },
            preloadedSettings = SettingsLoad.Loaded(DesktopSettings(boostPercent = 175)),
        )
        try {
            executor.runAll()
            assertEquals(175, context.snapshot.boostPercent, "the bootstrap's settings reached the host")
            // A second settingsStore.load() would have found no file (Missing) and written one.
            assertFalse(File(dir, SettingsStore.FILE_NAME).exists(), "settings.json must not be read or written again")
        } finally {
            quit(context, executor)
            bridge.close()
            dir.deleteRecursively()
        }
    }

    @Test fun aFloodOfHeardSpansDropsTheOldestAndCountsThem() {
        val dir = folder.newFolder("host03-heard")
        val bridge = testAudioBridge(dir)
        try {
            DesktopLibraryController(dir, bridge, {}, {}).use { library ->
                val song = FixtureTracks.all.first().copy(scope = Scopes.LOCAL)
                repeat(4_000) { index ->
                    // The writer has real SQLite work per span; offering 4,000 at once must not throw into the caller.
                    library.queueHeard(
                        song,
                        ListeningSpan(song.scope, "span-$index", "occurrence-$index", song.id, 1_000L + index, 1_000L),
                        0L,
                    )
                }
                assertTrue(
                    library.droppedHeardSpans.get() > 0L,
                    "a full channel must report dropped spans instead of failing the playback clock handler",
                )
            }
        } finally {
            bridge.close()
            dir.deleteRecursively()
        }
    }

    @Test fun fourHundredSyncRecordsCommitInOneDurableBatch() {
        val dir = folder.newFolder("data05-batch")
        SqliteLibraryRepository(dir).use { db ->
            val now = 1_700_000_000_000L
            val store = DesktopSyncStore(db, "laptop-wave-a", clock = { now })
            db.upsert(
                TrackRecord(
                    scope = Scopes.GUEST,
                    id = "youtube:abcdefghijk",
                    title = "Song",
                    artist = "Artist",
                    durationMs = 180_000,
                    sourceKind = "youtube",
                ),
            )
            fun batch(offset: Int): List<SyncRecord> = (0 until 400).map { index ->
                val event = "event-%04d".format(offset + index)
                val body = """{"t":"play","e":"$event","id":"yt:abcdefghijk","title":"Song","artist":"Artist","at":$now,"dur":180000}"""
                SyncRecord(SyncKind.History.key, "guest", event, now, "phone-wave-a", false, body.toByteArray(Charsets.UTF_8))
            }
            // The first batch pays the per-scope Encore rollup setup; the steady state is what the plan budgets.
            // It takes some rounds to get there: 375, 179, 134 ... 92 ms (25 December 2026), so ten, within the same limit.
            val times = (0 until 10).map { round ->
                val records = batch(round * 400)
                val started = System.nanoTime()
                store.apply(records)
                (System.nanoTime() - started) / 1_000_000L
            }
            assertEquals(4_000, store.allActiveRecords().size, "every record of every batch was logged")
            assertTrue(
                times.min() < 150L,
                "400 records took ${times.min()} ms (runs $times); they must share one outer durable transaction",
            )
            // The cached SQL snapshot HOST-01 keeps must agree with a full snapshot after the batched applies: only
            // the host-owned history setting is new, then nothing at all.
            assertEquals(1, store.refresh(now + 1_000L), "the SQL snapshot matches what the batched applies wrote")
            assertEquals(0, store.refresh(now + 2_000L))
        }
    }

    /** Returns a 404 with a body channel that is already readable; the transport must not consume or hold it. */
    private class NotFoundEngine : HttpClientEngineBase("wave-a-404") {
        override val config = HttpClientEngineConfig()
        override val supportedCapabilities = setOf(io.ktor.client.plugins.HttpTimeoutCapability)
        @OptIn(io.ktor.utils.io.InternalAPI::class)
        override suspend fun execute(data: HttpRequestData): HttpResponseData = HttpResponseData(
            statusCode = HttpStatusCode.NotFound,
            requestTime = GMTDate(0, 0, 0, WeekDay.MONDAY, 0, 0, Month.JANUARY, 0, 0L),
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
            version = HttpProtocolVersion.HTTP_1_1,
            body = ByteReadChannel(ByteArray(2)),
            callContext = kotlinx.coroutines.Job() + dispatcher,
        )
    }

    @Test fun repeatedNotFoundResponsesReturnImmediatelyAndReleaseTheirBodies() {
        val transport = LyricsHttpTransport(NotFoundEngine(), LyricsRequestGates(spacingMs = 0L))
        try {
            runBlocking {
                val started = System.nanoTime()
                repeat(50) {
                    assertNull(
                        transport.request(
                            "https://lrclib.net/api/get",
                            mapOf("artist_name" to "Artist", "track_name" to "Song"),
                        ),
                        "a 404 is an answered miss, not a body",
                    )
                }
                val elapsedMs = (System.nanoTime() - started) / 1_000_000L
                assertTrue(elapsedMs < 5_000L, "50 answered misses took $elapsedMs ms")
            }
        } finally {
            transport.close()
        }
    }

    @Test fun cleanupKeepsTheNewestQuarantinedGenerationAndDeletesOlderOnes() {
        val root = folder.newFolder("host09-generations")
        val data = CompatibleDataGenerationStore(root, usableSpace = { Long.MAX_VALUE })
        val source = File(folder.root, "live.db")
        DriverManager.getConnection("jdbc:sqlite:${source.absolutePath}").use { connection ->
            connection.createStatement().use { it.execute("CREATE TABLE t(v)") }
        }
        val olderQuarantined = data.prepareCandidate(source, null, 7).also { data.quarantine(it.id) }
        val newerQuarantined = data.prepareCandidate(source, null, 8).also { data.quarantine(it.id) }
        val olderAccepted = data.prepareCandidate(source, null, 7).also { data.accept(it.id) }
        val accepted = data.prepareCandidate(source, null, 8).also { data.accept(it.id) }

        val removed = data.cleanup(setOf(accepted.id))

        assertEquals(setOf(olderQuarantined.id, olderAccepted.id), removed.toSet())
        assertEquals(setOf(newerQuarantined.id, accepted.id), data.all().map { it.id }.toSet())
        assertTrue(newerQuarantined.directory.isDirectory, "the newest quarantined generation is kept for diagnosis")
        assertFalse(olderQuarantined.directory.exists())
        assertTrue(removed.all { id -> !File(File(root, "generations"), id).exists() }, "only deleted generations are reported")
    }
}
