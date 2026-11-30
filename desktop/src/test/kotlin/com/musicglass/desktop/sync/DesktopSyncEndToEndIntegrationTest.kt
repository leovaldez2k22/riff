package com.musicglass.desktop.sync

import com.musicglass.data.PlaylistRepository
import com.musicglass.data.Scopes
import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.data.SyncDataBridge
import com.musicglass.data.TrackRecord
import com.musicglass.desktop.key
import com.musicglass.sync.FrameLink
import com.musicglass.sync.MemorySyncStore
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.QueuedFrameLink
import com.musicglass.sync.SYNC_MAX_FRAME
import com.musicglass.sync.SYNC_PATH
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.SyncKind
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.SyncSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Behavioral end-to-end integration test exercising real loopback WebSockets ([SyncListener]),
 * [DesktopWifiSyncController], [DesktopSyncStore], real SQLite ([SqliteLibraryRepository]), and a
 * phone-side [SyncSession] + [MemorySyncStore]: bidirectional edits, live SQLite merge (DESK-SYNC-02),
 * deletions, >1 MiB bounded playlists (DESK-DATA-02), and reconnects.
 */
class DesktopSyncEndToEndIntegrationTest {
    @get:Rule val temp = TemporaryFolder()

    private fun openClientLink(port: Int): Pair<FrameLink, WebSocket> {
        val partial = ByteArrayOutputStream()
        lateinit var link: QueuedFrameLink
        val ws = HttpClient.newHttpClient().newWebSocketBuilder()
            .buildAsync(URI("ws://127.0.0.1:$port$SYNC_PATH"), object : WebSocket.Listener {
                override fun onOpen(webSocket: WebSocket) { webSocket.request(1) }
                override fun onBinary(webSocket: WebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*>? {
                    val bytes = ByteArray(data.remaining()); data.get(bytes)
                    partial.write(bytes)
                    if (last) {
                        val full = partial.toByteArray()
                        partial.reset()
                        link.deliver(full)
                    }
                    webSocket.request(1)
                    return null
                }
                override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletionStage<*> {
                    link.closed(); return CompletableFuture.completedFuture(null)
                }
                override fun onError(webSocket: WebSocket, error: Throwable) { link.closed() }
            }).get(5, TimeUnit.SECONDS)
        link = QueuedFrameLink(
            sender = { frame ->
                try {
                    ws.sendBinary(ByteBuffer.wrap(frame), true).get(5, TimeUnit.SECONDS)
                } catch (_: Throwable) {
                    throw SyncFailure.Closed()
                }
            },
            closer = {
                runCatching { ws.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(2, TimeUnit.SECONDS) }
                runCatching { ws.abort() }
            },
        )
        return link to ws
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, detail: () -> String = { "" }, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out waiting for sync condition ${detail()}" }
            Thread.sleep(15)
        }
    }

    @Test fun bidirectionalEditsLiveMergeDeletionsOversizePlaylistAndReconnect() {
        val dir = temp.newFolder()
        val now = AtomicLong(1_732_800_000_000L)
        SqliteLibraryRepository(dir).use { db ->
            val syncStore = DesktopSyncStore(db, deviceId = "laptop-e2e", clock = now::get)
            val controller = DesktopWifiSyncController(
                directory = dir,
                port = 0,
                addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
                clock = now::get,
            )
            controller.syncStore = syncStore
            try {
                controller.requestEnable()
                val port = checkNotNull(controller.state.value.boundPort) { "listener must bind a real loopback port" }
                assertTrue(port > 0, "listener must bind a real loopback port")

                // 1. Pair phone over real socket
                val code = checkNotNull(controller.openPairing()) { "pairing code must open" }
                val phoneId = SyncIdentity("phone-e2e", "Pixel")
                val (pairLink, _) = openClientLink(port)
                val pairedLaptop = PhoneSync.pair(pairLink, phoneId, code)
                pairLink.close()

                val phoneStore = MemorySyncStore()

                fun connectPhone(): Pair<SyncSession, Thread> {
                    val (link, _) = openClientLink(port)
                    val (channel, _) = PhoneSync.connect(link, phoneId, pairedLaptop)
                    val session = SyncSession(pairedLaptop.id, channel, link, phoneStore, object : SyncPeerHandler {})
                    val thread = Thread({ session.run() }, "phone-e2e-session").apply { isDaemon = true; start() }
                    waitUntil { phoneId.id in controller.state.value.connectedPhoneIds }
                    return session to thread
                }

                // 2. Connect & test desktop -> phone edit via notifyLocalDataChanged()
                val (phoneSession1, thread1) = connectPhone()
                val playlists = PlaylistRepository(db)
                val track1 = TrackRecord(Scopes.GUEST, "youtube:dQw4w9WgXcQ", "Track One", artist = "Artist A", sourceKind = "youtube")
                db.upsert(track1)
                val pl1Id = playlists.create(Scopes.GUEST, "Road Trip")
                playlists.add(Scopes.GUEST, pl1Id, track1)
                now.addAndGet(1_000L)
                controller.notifyLocalDataChanged()

                waitUntil { phoneStore.current(SyncKind.Playlist.key, "guest", pl1Id)?.deleted == false }
                val receivedPl1 = phoneStore.current(SyncKind.Playlist.key, "guest", pl1Id)!!
                assertEquals("Road Trip", Json.parseToJsonElement(receivedPl1.body.toString(Charsets.UTF_8)).jsonObject["name"]!!.jsonPrimitive.content)

                // 3. Test phone -> desktop edit
                val phonePlId = "phone-pl-1"
                val phoneBody = """{"name":"From Phone","at":${now.addAndGet(1_000L)},"songs":[{"t":"phone_song","pid":"$phonePlId","id":"dQw4w9WgXcQ","title":"Track One","artist":"Artist A"}]}""".toByteArray(Charsets.UTF_8)
                phoneStore.apply(listOf(SyncRecord(SyncKind.Playlist.key, "guest", phonePlId, now.get(), phoneId.id, false, phoneBody)))
                phoneSession1.push()

                waitUntil { playlists.list(Scopes.GUEST).any { it.id == phonePlId && it.title == "From Phone" } }

                // 4. DESK-SYNC-02: live SQLite edit WITHOUT calling refresh() beats older phone edit on merge
                playlists.rename(Scopes.GUEST, pl1Id, "Road Trip Desktop Newer")
                val olderTimestamp = now.get() - 500L
                val olderPhoneBody = """{"name":"Road Trip Stale Phone","at":$olderTimestamp,"songs":[]}""".toByteArray(Charsets.UTF_8)
                now.addAndGet(5_000L) // Desktop's live refresh will stamp the newer rename at now.get()
                phoneStore.apply(listOf(SyncRecord(SyncKind.Playlist.key, "guest", pl1Id, olderTimestamp, phoneId.id, false, olderPhoneBody)))
                phoneSession1.push()
                Thread.sleep(200)
                assertEquals("Road Trip Desktop Newer", playlists.list(Scopes.GUEST).first { it.id == pl1Id }.title,
                    "DESK-SYNC-02: live SQLite merge must keep newer desktop edit over older phone record")

                // 5. Deletion propagation: desktop deletes pl1 -> phone receives tombstone
                playlists.delete(Scopes.GUEST, pl1Id)
                now.addAndGet(1_000L)
                controller.notifyLocalDataChanged()
                waitUntil { phoneStore.current(SyncKind.Playlist.key, "guest", pl1Id)?.deleted == true }

                // 6. DESK-DATA-02: >1 MiB playlist is bounded safely under SYNC_MAX_FRAME and syncs cleanly
                val hugePlId = playlists.create(Scopes.GUEST, "Massive 4500 Track List")
                val longTitle = "Very Long Song Title For Frame Budget Testing ".repeat(3)
                val longArtist = "Featured Artist Collective Name ".repeat(3)
                val hugeTracks = (0 until 4500).map { i ->
                    val vid = String.format("vid%08d", i)
                    TrackRecord(Scopes.GUEST, "youtube:$vid", "$longTitle$i", artist = longArtist, sourceKind = "youtube")
                }
                db.transaction {
                    for (t in hugeTracks) {
                        playlists.add(Scopes.GUEST, hugePlId, t)
                    }
                }
                now.addAndGet(1_000L)
                controller.notifyLocalDataChanged()
                waitUntil(timeoutMs = 10_000L) { phoneStore.current(SyncKind.Playlist.key, "guest", hugePlId)?.deleted == false }
                val hugeRecord = phoneStore.current(SyncKind.Playlist.key, "guest", hugePlId)!!
                assertTrue(hugeRecord.body.size <= SyncDataBridge.MAX_SYNC_PLAYLIST_BYTES, "playlist body must stay within byte budget: ${hugeRecord.body.size}")
                assertTrue(hugeRecord.body.size < SYNC_MAX_FRAME, "playlist body must stay below SYNC_MAX_FRAME")
                val hugeBody = Json.parseToJsonElement(hugeRecord.body.toString(Charsets.UTF_8)).jsonObject
                val hugeSongs = hugeBody["songs"]!!.jsonArray
                assertTrue(hugeSongs.size in 500..4499, "only part of the playlist fits one record: ${hugeSongs.size}")
                // Audit revision, 30 November 2026: the record says it is partial, so no receiver replaces its copy with it.
                assertEquals("4500", hugeBody["n"].toString(), "the record declares the playlist's full song count")

                // 7. Reconnect: close first phone session, wait for server teardown, reconnect on a fresh socket, and sync a new edit
                val oldServerSession = controller.activeSession(phoneId.id)
                phoneSession1.close()
                thread1.join(3_000L)
                waitUntil { controller.activeSession(phoneId.id) !== oldServerSession }
                val (phoneSession2, thread2) = connectPhone()
                waitUntil { val s = controller.activeSession(phoneId.id); s != null && s !== oldServerSession && s.open }
                val plAfterReconnectId = playlists.create(Scopes.GUEST, "After Reconnect")
                now.addAndGet(1_000L)
                // An incoming merge can refresh SQLite before the local-change notification arrives.
                syncStore.refresh(now.get())
                val afterRecord = syncStore.current(SyncKind.Playlist.key, "guest", plAfterReconnectId)
                controller.notifyLocalDataChanged()
                val serverCursor = syncStore.cursor(phoneId.id)
                val serverSession2 = controller.activeSession(phoneId.id)
                waitUntil(detail = {
                    val s2 = controller.activeSession(phoneId.id)
                    val pending = syncStore.changesSince(syncStore.cursor(phoneId.id), 20).records.map { "${it.kind}/${it.id}" }
                    "cursor=${syncStore.cursor(phoneId.id)} pending=$pending serverOpen=${s2?.open} serverSettled=${s2?.settled(0L)} phoneOpen=${phoneSession2.open} phoneSettled=${phoneSession2.settled(0L)} phoneThread=${thread2.state} lastErr=${controller.state.value.pairedPhones.firstOrNull()?.lastError}"
                }) { phoneStore.current(SyncKind.Playlist.key, "guest", plAfterReconnectId)?.deleted == false }
                assertNotNull(afterRecord)
                assertTrue(serverCursor >= 0L && serverSession2 != null)
                assertNotNull(phoneStore.current(SyncKind.Playlist.key, "guest", plAfterReconnectId))

                phoneSession2.close()
                thread2.join(3_000L)
            } finally {
                controller.close()
            }
        }
    }

    @Test
    fun `unapplied host pin is not logged as tombstone and syncNow tracks exact acknowledged count`() {
        val dir = temp.newFolder("e2e-host-ack")
        val now = AtomicLong(1_730_000_000_000L)
        SqliteLibraryRepository(dir).use { db ->
            val acceptedPins = mutableListOf<com.musicglass.desktop.ProviderHomeCard>()
            var rejectPins = true
            val bridge = object : DesktopSyncHostBridge {
                override fun speedDialPins() = acceptedPins.toList()
                override fun applyPin(card: com.musicglass.desktop.ProviderHomeCard): Boolean {
                    if (rejectPins) return false
                    acceptedPins += card
                    return true
                }
            }
            val store = DesktopSyncStore(db, "desk-ack", bridge, now::get)
            // Prime baseline local setting record before testing rejected incoming host pin.
            store.refresh(now.get())
            val pinCard = com.musicglass.desktop.ProviderHomeCard(
                title = "Pin Song",
                subtitle = "Artist",
                artworkUrl = null,
                videoId = "dQw4w9WgXcQ",
                kind = com.musicglass.desktop.CatalogKind.Song,
            )
            val pinId = pinCard.key()
            val pinBody = DesktopSyncStore.encodePin(pinCard)!!
            val incomingPin = SyncRecord(SyncKind.Pin.key, "device", pinId, now.get(), "phone-1", false, pinBody)

            // When host rejects/fails applyPin, DesktopSyncStore must NOT log it (avoiding false tombstones on refresh).
            store.apply(listOf(incomingPin))
            assertNull(store.current(SyncKind.Pin.key, "device", pinId))
            assertEquals(0, store.refresh(now.addAndGet(1_000L)))

            // Once host commits synchronously before returning true, the pin is logged and survives refresh without tombstone.
            rejectPins = false
            store.apply(listOf(incomingPin))
            assertEquals(1, acceptedPins.size)
            assertEquals(false, store.current(SyncKind.Pin.key, "device", pinId)?.deleted)
            assertEquals(0, store.refresh(now.addAndGet(1_000L)))
            assertEquals(false, store.current(SyncKind.Pin.key, "device", pinId)?.deleted)
        }
    }

    @Test
    fun `C6-01 signed-in account syncs bidirectionally between Android s2 wire key and desktop account scope`() {
        val dir = temp.newFolder("e2e-c601-alias")
        val now = AtomicLong(1_732_900_000_000L)
        val stableId = "108456789012345678901"
        val desktopScope = com.musicglass.desktop.musicScopeFor(stableId)
        val androidWire = SyncDataBridge.androidWireAccountForStableId(stableId)
        val otherAndroidWire = "s2_" + "e".repeat(64)
        SqliteLibraryRepository(dir).use { db ->
            val playlists = PlaylistRepository(db)
            val deskPlId = playlists.create(desktopScope, "Desktop Signed-In List")
            val syncStore = DesktopSyncStore(db, deviceId = "laptop-c601", clock = now::get)
            assertEquals(androidWire, syncStore.bridge.registerVerifiedAccount(stableId, desktopScope))

            val controller = DesktopWifiSyncController(
                directory = dir,
                port = 0,
                addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
                clock = now::get,
            )
            controller.syncStore = syncStore
            try {
                controller.requestEnable()
                val port = checkNotNull(controller.state.value.boundPort)
                val code = checkNotNull(controller.openPairing())
                val phoneId = SyncIdentity("phone-c601", "Pixel")
                val (pairLink, _) = openClientLink(port)
                val pairedLaptop = PhoneSync.pair(pairLink, phoneId, code)
                pairLink.close()

                val phoneStore = MemorySyncStore()
                val phonePlBody = """{"name":"Phone Signed-In List","at":${now.get()},"songs":[]}""".toByteArray(Charsets.UTF_8)
                phoneStore.apply(listOf(SyncRecord(SyncKind.Playlist.key, androidWire, "phone-signed-pl", now.get(), phoneId.id, false, phonePlBody)))
                val otherBody = """{"name":"Other Account List","at":${now.get()},"songs":[]}""".toByteArray(Charsets.UTF_8)
                phoneStore.apply(listOf(SyncRecord(SyncKind.Playlist.key, otherAndroidWire, "other-acct-pl", now.get(), phoneId.id, false, otherBody)))

                val (link, _) = openClientLink(port)
                val (channel, _) = PhoneSync.connect(link, phoneId, pairedLaptop)
                val phoneSession = SyncSession(pairedLaptop.id, channel, link, phoneStore, object : SyncPeerHandler {})
                val thread = Thread({ phoneSession.run() }, "phone-c601-session").apply { isDaemon = true; start() }

                // Desktop's existing signed-in playlist arrives on phone under Android's s2_* key.
                waitUntil { phoneStore.current(SyncKind.Playlist.key, androidWire, deskPlId)?.deleted == false }
                // Phone's signed-in playlist merges directly into desktop's real signed-in scope (not orphaned account_android_*).
                waitUntil { playlists.list(desktopScope).any { it.id == "phone-signed-pl" && it.title == "Phone Signed-In List" } }
                // Unrelated second account stays isolated and never leaks into desktopScope.
                assertTrue(playlists.list(desktopScope).none { it.id == "other-acct-pl" })
                // Original desktop playlist stays intact in desktopScope.
                assertTrue(playlists.list(desktopScope).any { it.id == deskPlId && it.title == "Desktop Signed-In List" })

                phoneSession.close()
                thread.join(3_000L)
            } finally {
                controller.close()
            }
        }
    }
}
