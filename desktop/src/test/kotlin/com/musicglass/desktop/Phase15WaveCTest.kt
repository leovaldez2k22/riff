package com.musicglass.desktop

import com.musicglass.data.AndroidBackupImporter
import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.desktop.sync.AnnounceState
import com.musicglass.desktop.sync.DesktopWifiSyncController
import com.musicglass.desktop.sync.SyncAnnouncer
import com.musicglass.sync.FrameLink
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.QueueEdit
import com.musicglass.sync.QueueEditResult
import com.musicglass.sync.QueueEntry as SyncQueueEntry
import com.musicglass.sync.QueueSnapshot
import com.musicglass.sync.QueuedFrameLink
import com.musicglass.sync.SYNC_PATH
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncSession
import com.musicglass.sync.SyncSong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * PLAN.md Phase 15 Wave C verification (all strictly offline against stand-ins & recorded replies):
 * - Task 15.10: Edit the phone's queue from the laptop (switch off, switch on, Jump/PlayNext/Move/Remove, concurrent GONE/REFUSED)
 * - Task 15.7: "Not interested" feedback token + dislike fallback + Hidden items import from phone backup
 * - Task 15.8: Rename, delete, reorder YouTube Music playlists and save/unsave albums including refusal + rollback
 */
class Phase15WaveCTest {
    @get:Rule val temp = TemporaryFolder()

    private object IdleAnnouncer : SyncAnnouncer {
        override fun start(name: String, id: String, port: Int): Result<String> = Result.success(name)
        override fun stop() = Unit
    }

    private fun openLoopbackLink(port: Int): FrameLink {
        val client = HttpClient.newHttpClient()
        lateinit var link: QueuedFrameLink
        val wsRef = arrayOfNulls<WebSocket>(1)
        link = QueuedFrameLink(
            sender = { frame ->
                val ws = wsRef[0] ?: throw SyncFailure.Closed()
                try {
                    ws.sendBinary(ByteBuffer.wrap(frame), true).get(10, TimeUnit.SECONDS)
                } catch (_: Throwable) {
                    throw SyncFailure.Closed()
                }
            },
            closer = {
                wsRef[0]?.let { runCatching { it.sendClose(WebSocket.NORMAL_CLOSURE, "").get(2, TimeUnit.SECONDS) } }
                wsRef[0]?.abort()
            },
        )
        val buffer = java.io.ByteArrayOutputStream()
        val ws = client.newWebSocketBuilder()
            .buildAsync(
                URI("ws://127.0.0.1:$port$SYNC_PATH"),
                object : WebSocket.Listener {
                    override fun onBinary(webSocket: WebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*> {
                        val chunk = ByteArray(data.remaining())
                        data.get(chunk)
                        buffer.write(chunk)
                        if (last) {
                            link.deliver(buffer.toByteArray())
                            buffer.reset()
                        }
                        webSocket.request(1)
                        return CompletableFuture.completedFuture(null)
                    }

                    override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String?): CompletionStage<*> {
                        link.closed()
                        return CompletableFuture.completedFuture(null)
                    }

                    override fun onError(webSocket: WebSocket, error: Throwable?) {
                        link.closed()
                    }
                },
            )
            .get(10, TimeUnit.SECONDS)
        wsRef[0] = ws
        return link
    }

    // --- Task 15.10: Reverse touch remote (laptop edits phone's queue) ---

    @Test
    fun task15_10_laptopWatchesAndEditsPhoneQueueIncludingSwitchOffAndConcurrentEdits() {
        val dir = temp.newFolder("wifi-reverse-queue")
        val phoneIdentity = SyncIdentity("phone-reverse-1", "Pixel Phone")
        val controller = DesktopWifiSyncController(
            directory = dir,
            port = 0,
            addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
            announcerFactory = { IdleAnnouncer },
        )
        controller.use {
            controller.confirmFirewallAndEnable()
            val port = assertNotNull(controller.state.value.boundPort)
            val code = assertNotNull(controller.openPairing())

            val key = PhoneSync.pair(openLoopbackLink(port), phoneIdentity, code)
            waitUntil { controller.state.value.pairedPhones.isNotEmpty() }
            val phoneId = controller.state.value.pairedPhones.single().id

            val phoneSwitchOn = AtomicBoolean(false)
            val phoneBlendLocked = AtomicBoolean(false)
            val phoneRev = AtomicLong(1L)
            val phoneEntries = mutableListOf(
                SyncQueueEntry("q-1", SyncSong("AbCdEfGhIj1", "First", "Artist A", "", 180_000L)),
                SyncQueueEntry("q-2", SyncSong("AbCdEfGhIj2", "Second", "Artist B", "", 200_000L)),
                SyncQueueEntry("q-3", SyncSong("AbCdEfGhIj3", "Third", "Artist C", "", 210_000L)),
            )
            var phoneCurrent = "q-1"
            val phoneLock = Any()

            fun currentSnap(): QueueSnapshot = synchronized(phoneLock) {
                QueueSnapshot(phoneRev.get(), phoneEntries.toList(), phoneCurrent)
            }

            val link = openLoopbackLink(port)
            val (channel, _) = PhoneSync.connect(link, phoneIdentity, key)
            lateinit var phoneSession: SyncSession
            val handler = object : SyncPeerHandler {
                override fun onQueueWatch(on: Boolean): Boolean {
                    if (!phoneSwitchOn.get()) return false
                    if (on) phoneSession.sendQueue(currentSnap())
                    return true
                }
                override fun onQueueEdit(edit: QueueEdit): QueueEditResult = synchronized(phoneLock) {
                    if (!phoneSwitchOn.get()) return QueueEditResult.off(edit)
                    if (phoneBlendLocked.get()) return QueueEditResult(edit.requestId, QueueEditResult.Status.REFUSED, phoneRev.get())
                    val idx = phoneEntries.indexOfFirst { it.entryId == edit.entryId }
                    if (idx < 0) return QueueEditResult(edit.requestId, QueueEditResult.Status.GONE, phoneRev.get())
                    when (edit) {
                        is QueueEdit.Jump -> phoneCurrent = edit.entryId
                        is QueueEdit.Remove -> phoneEntries.removeAt(idx)
                        is QueueEdit.PlayNext -> {
                            val moved = phoneEntries.removeAt(idx)
                            val curIdx = phoneEntries.indexOfFirst { it.entryId == phoneCurrent }.coerceAtLeast(0)
                            phoneEntries.add((curIdx + 1).coerceAtMost(phoneEntries.size), moved)
                        }
                        is QueueEdit.Move -> {
                            val moved = phoneEntries.removeAt(idx)
                            val target = if (edit.afterEntryId == null) 0 else {
                                val afterIdx = phoneEntries.indexOfFirst { it.entryId == edit.afterEntryId }
                                if (afterIdx < 0) return QueueEditResult(edit.requestId, QueueEditResult.Status.GONE, phoneRev.get())
                                afterIdx + 1
                            }
                            phoneEntries.add(target.coerceIn(0, phoneEntries.size), moved)
                        }
                    }
                    val nextRev = phoneRev.incrementAndGet()
                    phoneSession.sendQueue(currentSnap())
                    QueueEditResult(edit.requestId, QueueEditResult.Status.OK, nextRev)
                }
            }
            phoneSession = SyncSession(key.id, channel, link, null, handler)
            val phoneThread = thread(isDaemon = true) { phoneSession.run() }

            waitUntil { phoneId in controller.state.value.connectedPhoneIds }

            // 1) Switch OFF: laptop sees nothing new (queue stays null and peer marked unavailable)
            assertTrue(controller.watchPhoneQueue(phoneId, true))
            waitUntil { phoneId in controller.state.value.phoneQueueUnavailable }
            assertNull(controller.state.value.queueForPhone(phoneId))

            // 2) Switch ON: laptop receives phone queue snapshot and edits it
            phoneSwitchOn.set(true)
            assertTrue(controller.watchPhoneQueue(phoneId, true))
            waitUntil { controller.state.value.queueForPhone(phoneId)?.entries?.size == 3 }
            assertEquals("q-1", controller.state.value.queueForPhone(phoneId)?.currentEntryId)

            // PlayNext q-3 -> order becomes q-1, q-3, q-2
            val rev1 = controller.state.value.queueForPhone(phoneId)!!.revision
            assertTrue(controller.editPhoneQueue(phoneId, QueueEdit.PlayNext("req-1", rev1, "q-3")))
            waitUntil { controller.state.value.queueForPhone(phoneId)?.entries?.map { it.entryId } == listOf("q-1", "q-3", "q-2") }

            // Jump to q-3
            val rev2 = controller.state.value.queueForPhone(phoneId)!!.revision
            assertTrue(controller.editPhoneQueue(phoneId, QueueEdit.Jump("req-2", rev2, "q-3")))
            waitUntil { controller.state.value.queueForPhone(phoneId)?.currentEntryId == "q-3" }

            // 3) Concurrent edit: phone removes q-2 locally before laptop tries to remove q-2 -> GONE notice + refresh
            synchronized(phoneLock) {
                phoneEntries.removeIf { it.entryId == "q-2" }
                phoneRev.incrementAndGet()
            }
            val rev3 = controller.state.value.queueForPhone(phoneId)!!.revision
            assertTrue(controller.editPhoneQueue(phoneId, QueueEdit.Remove("req-3", rev3, "q-2")))
            waitUntil {
                controller.state.value.phoneQueueNotice?.contains("already left") == true &&
                    controller.state.value.queueForPhone(phoneId)?.entries?.map { it.entryId } == listOf("q-1", "q-3")
            }

            // 4) Blend lock refusal -> REFUSED notice + refresh
            phoneBlendLocked.set(true)
            val rev4 = controller.state.value.queueForPhone(phoneId)!!.revision
            assertTrue(controller.editPhoneQueue(phoneId, QueueEdit.Remove("req-4", rev4, "q-1")))
            waitUntil { controller.state.value.phoneQueueNotice?.contains("couldn't edit") == true }

            phoneSession.close()
            phoneThread.join(3_000)
        }
    }

    // --- Task 15.7: "Not interested" feedback/dislike & Hidden items backup import ---

    @Test
    fun task15_7_notInterestedUsesFeedbackTokenOrDislikeFallbackAndImportsHiddenItems() = runBlocking {
        val menuJson = Json.parseToJsonElement(
            """{
              "items": [
                {"menuServiceItemRenderer": {"text": {"runs": [{"text": "Start radio"}]}, "icon": {"iconType": "MIX"}, "serviceEndpoint": {"feedbackEndpoint": {"feedbackToken": "WRONG_TOKEN"}}}},
                {"menuServiceItemRenderer": {"text": {"runs": [{"text": "Not interested"}]}, "icon": {"iconType": "NOT_INTERESTED"}, "serviceEndpoint": {"feedbackEndpoint": {"feedbackToken": "NI_TOKEN_123"}}}}
              ]
            }""",
        )
        assertEquals("NI_TOKEN_123", notInterestedToken(menuJson))

        val recorded = mutableListOf<String>()
        val fakeClient = object : AccountMutationClient {
            override suspend fun rating(id: String): Boolean? = false
            override suspend fun rate(id: String, liked: Boolean) = MutationReply(200, """{"responseContext":{}}""")
            override suspend fun append(playlist: String, id: String) = MutationReply(200, """{"status":"STATUS_SUCCEEDED"}""")
            override suspend fun create(title: String) = MutationReply(200, """{"playlistId":"PLnew"}""")
            override suspend fun feedback(tokens: List<String>): MutationReply {
                recorded += "feedback:${tokens.joinToString(",")}"
                return MutationReply(200, """{"responseContext":{}}""")
            }
            override suspend fun nextForFeedback(id: String): MutationReply {
                recorded += "next:$id"
                return MutationReply(200, """{"contents":{}}""")
            }
            override suspend fun dislike(id: String): MutationReply {
                recorded += "dislike:$id"
                return MutationReply(200, """{"responseContext":{}}""")
            }
        }
        val token = AccountToken("account_test", 1L, "Test")
        val lib = ProviderLibrary(token, 1L, { DesktopCatalogPage(emptyList(), null) }, { true }, fakeClient)

        val resFeedback = lib.sendNotInterested("AbCdEfGhIjK", "NI_TOKEN_123")
        assertEquals(NotInterestedSent.Feedback, resFeedback.getOrThrow())
        assertEquals(listOf("feedback:NI_TOKEN_123"), recorded)

        recorded.clear()
        val resDislike = lib.sendNotInterested("AbCdEfGhIjK", null)
        assertEquals(NotInterestedSent.Disliked, resDislike.getOrThrow())
        assertEquals(listOf("next:AbCdEfGhIjK", "dislike:AbCdEfGhIjK"), recorded)

        val dbDir = temp.newFolder("backup-hidden-db")
        val backupFile = temp.newFile("phone-backup.jsonl")
        backupFile.writeText(
            """
            {"riff":"local-data","schema":1}
            {"t":"owner","kind":"device"}
            {"t":"hidden","key":"AbCdEfGhIjK","title":"Skip Me","subtitle":"Some Artist","song":true,"at":1700000000000}
            {"t":"hidden","key":"VLPLhidden01","title":"Bad Mix","subtitle":"Playlist","song":false,"at":1700000001000}
            {"t":"end"}
            """.trimIndent() + "\n",
        )
        SqliteLibraryRepository(File(dbDir, "library.db")).use { repo ->
            val importer = AndroidBackupImporter(repo)
            val preview = importer.preview(backupFile)
            assertTrue(preview.valid, "Expected valid preview: ${preview.problems}")
            assertEquals(2, preview.counts["hidden"])
            assertTrue("hidden" !in preview.notImported, "Hidden items must no longer be deferred")
            val result = importer.import(preview)
            val hidden = result.deviceRecords.filter { it.type == "hidden" }
            assertEquals(2, hidden.size)

            val store = NotInterestedStore(File(dbDir, "not-interested.json"))
            val added = store.addAll(
                hidden.map { rec ->
                    NotInterestedEntry(
                        key = rec.value["key"]!!.textOrNull!!,
                        title = rec.value["title"]!!.textOrNull!!,
                        subtitle = rec.value["subtitle"]!!.textOrNull!!,
                        song = rec.value["song"].toString() == "true",
                        at = rec.value["at"].toString().toLong(),
                    )
                },
            )
            assertEquals(2, added)
            assertTrue("AbCdEfGhIjK" in store)
            assertTrue("VLPLhidden01" in store)
        }
    }

    // --- Task 15.8: Edit YouTube Music playlists & albums with refusal + rollback ---

    @Test
    fun task15_8_editRemotePlaylistsAndAlbumsHandlesSuccessAndRefusalRollback() = runBlocking {
        val calls = mutableListOf<String>()
        val refuseNext = AtomicBoolean(false)
        val fakeClient = object : AccountMutationClient {
            override suspend fun rating(id: String): Boolean? = null
            override suspend fun rate(id: String, liked: Boolean) = MutationReply(200, """{"responseContext":{}}""")
            override suspend fun append(playlist: String, id: String) = MutationReply(200, """{"status":"STATUS_SUCCEEDED"}""")
            override suspend fun create(title: String) = MutationReply(200, """{"playlistId":"PLnew"}""")
            override suspend fun renamePlaylist(playlist: String, title: String): MutationReply {
                calls += "rename:$playlist:$title"
                return if (refuseNext.get()) MutationReply(403, """{"error":{"code":403}}""") else MutationReply(200, """{"status":"STATUS_SUCCEEDED"}""")
            }
            override suspend fun deletePlaylist(playlist: String): MutationReply {
                calls += "delete:$playlist"
                return if (refuseNext.get()) MutationReply(403, """{"error":{"code":403}}""") else MutationReply(200, """{"responseContext":{}}""")
            }
            override suspend fun movePlaylistSong(playlist: String, setVideoId: String, successorSetVideoId: String?): MutationReply {
                calls += "move:$playlist:$setVideoId:${successorSetVideoId.orEmpty()}"
                return if (refuseNext.get()) MutationReply(200, """{"status":"STATUS_FAILED"}""") else MutationReply(200, """{"status":"STATUS_SUCCEEDED"}""")
            }
            override suspend fun saveAlbum(playlistId: String, saved: Boolean): MutationReply {
                calls += "album:$playlistId:$saved"
                return if (refuseNext.get()) MutationReply(403, """{"error":{"code":403}}""") else MutationReply(200, """{"responseContext":{}}""")
            }
        }
        val token = AccountToken("account_test", 1L, "Test")
        val albumBrowseRaw = """{"header":{"musicResponsiveHeaderRenderer":{"playlistId":"OLAK5uy_album123"}}}"""
        val lib = ProviderLibrary(
            token,
            1L,
            { req -> DesktopCatalogPage(emptyList(), null, title = "Road Trip", raw = if (req.id == "MPREb_test") albumBrowseRaw else null) },
            { true },
            fakeClient,
        )

        // Happy paths
        assertTrue(lib.renamePlaylist("VLPLabc123", "Late Night Mix").success)
        assertTrue(lib.reorderPlaylistSong("VLPLabc123", "set-2", "set-1").success)
        assertTrue(lib.setAlbumSaved("MPREb_test", saved = true).success)
        assertTrue(lib.setAlbumSaved("MPREb_test", saved = false).success)
        assertTrue(lib.deletePlaylist("VLPLabc123").success)
        assertEquals(
            listOf(
                "rename:VLPLabc123:Late Night Mix",
                "move:VLPLabc123:set-2:set-1",
                "album:OLAK5uy_album123:true",
                "album:OLAK5uy_album123:false",
                "delete:VLPLabc123",
            ),
            calls,
        )

        // Refusal paths return failure cleanly
        refuseNext.set(true)
        assertFalse(lib.renamePlaylist("VLPLabc123", "Rejected Name").success)
        assertFalse(lib.reorderPlaylistSong("VLPLabc123", "set-2", "set-1").success)
        assertFalse(lib.setAlbumSaved("MPREb_test", saved = true).success)
        assertFalse(lib.deletePlaylist("VLPLabc123").success)

        // End-to-end optimistic rollback through DesktopHost
        val hostDir = temp.newFolder("host-album-rollback")
        val vault = FakeMusicVault()
        val restored = CompletableDeferred<Unit>()
        val observed = object : MusicSessionVault by vault {
            override fun load(scope: String, kind: String): ByteArray? =
                vault.load(scope, kind).also { if (kind == "music_active") restored.complete(Unit) }
        }
        lateinit var runtime: DesktopAccountRuntime
        DesktopHost(
            directory = hostDir,
            audioBridge = testAudioBridge(hostDir, PcmDecoderFactory { TestDecoderFactory.open(FixtureTracks.all.first().id) }),
            executor = java.util.concurrent.Executor { it.run() },
            audioExecutor = java.util.concurrent.Executor { it.run() },
            enableDataLayer = true,
            lyricsLookup = LocalOnlyTestLyricsLookup,
            searchProvider = { emptyList() },
            accountRuntimeFactory = { d, a, s -> runtime = DesktopAccountRuntime(d, a, s, FakeMusicBrowser(), observed, acceptingMusicProbe); runtime },
            accountMutationFactory = { fakeClient },
            catalogGateway = { req ->
                DesktopCatalogPage(emptyList(), null, title = "Road Trip", raw = if (req.id == "MPREb_test") albumBrowseRaw else null)
            },
        ).use { host ->
            restored.await()
            assertTrue(runtime.sessions.accept(fakeMusicSession("wave-c-rollback")))
            waitUntil { host.snapshot.accountState is AccountState.SignedIn && host.snapshot.accountToken == host.accounts.token.value }
            val activeToken = host.accounts.token.value

            // Refusal rolls back optimistic album save
            refuseNext.set(true)
            host.dispatch(DesktopCommand.AccountWrite(AccountWriteAction.SetAlbumSaved("MPREb_test", true, activeToken, playlistId = "OLAK5uy_album123")))
            waitUntil {
                "MPREb_test" !in host.state.value.savedAccountAlbums &&
                    host.state.value.notificationMessage != null
            }
            assertFalse("MPREb_test" in host.state.value.savedAccountAlbums)

            // Accepted album save persists in snapshot
            refuseNext.set(false)
            host.dispatch(DesktopCommand.AccountWrite(AccountWriteAction.SetAlbumSaved("MPREb_test", true, activeToken, playlistId = "OLAK5uy_album123")))
            waitUntil { host.state.value.savedAccountAlbums["MPREb_test"] == true }
            assertEquals(true, host.state.value.savedAccountAlbums["MPREb_test"])
        }
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(20)
        }
        assertTrue(predicate(), "Timed out waiting for condition after ${timeoutMs}ms")
    }
}
