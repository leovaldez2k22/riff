package com.musicglass.desktop.sync

import com.musicglass.data.HistoryRepository
import com.musicglass.data.ListeningSpan
import com.musicglass.data.NeverPlayEntry
import com.musicglass.data.NeverPlayRepository
import com.musicglass.data.PlaylistRepository
import com.musicglass.data.PrivacyPreferences
import com.musicglass.data.Scopes
import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.data.TrackRecord
import com.musicglass.sync.FrameLink
import com.musicglass.sync.MemorySyncStore
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.QueuedFrameLink
import com.musicglass.sync.SYNC_PATH
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.SyncKind
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.SyncSession
import com.musicglass.sync.deletionsSeenBy
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PLAN.md Tasks 14.5 & 14.6: schema-17 change log, MemorySyncStore contract, merge, deletions, and scope isolation. */
class DesktopSyncStoreTest {
    @get:Rule val folder = TemporaryFolder()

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

    private fun noopAnnouncer(): SyncAnnouncer = object : SyncAnnouncer {
        override fun start(name: String, id: String, port: Int): Result<String> = Result.success("Desk")
        override fun stop() {}
    }

    private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(20L)
        }
        assertTrue(predicate(), "Condition timed out after $timeoutMs ms")
    }

    private fun playRecord(eventId: String, videoId: String, title: String, at: Long, device: String, account: String = "guest"): SyncRecord {
        val body = """{"t":"play","e":"$eventId","id":"yt:$videoId","title":"$title","artist":"Artist","at":$at,"dur":180000}"""
        return SyncRecord(SyncKind.History.key, account, eventId, at, device, false, body.toByteArray(Charsets.UTF_8))
    }

    private fun neverPlayRecord(key: String, name: String, at: Long, device: String, deleted: Boolean = false, account: String = "guest"): SyncRecord {
        val body = if (deleted) ByteArray(0) else """{"t":"never_play","key":"$key","artist":false,"name":"$name","at":$at}""".toByteArray(Charsets.UTF_8)
        return SyncRecord(SyncKind.NeverPlay.key, account, "song:$key", at, device, deleted, body)
    }

    private fun playlistRecord(id: String, name: String, videoId: String, at: Long, device: String, deleted: Boolean = false, account: String = "guest"): SyncRecord {
        val body = if (deleted) ByteArray(0) else """{"name":"$name","at":$at,"songs":[{"t":"phone_song","pid":"$id","id":"$videoId","title":"Track","artist":"Artist"}]}""".toByteArray(Charsets.UTF_8)
        return SyncRecord(SyncKind.Playlist.key, account, id, at, device, deleted, body)
    }

    @Test fun schemaSixteenMigrationPreservesExistingLibraryAndAddsSyncTables() {
        val dir = folder.newFolder("schema-16-to-17")
        val playlistId: String
        SqliteLibraryRepository(dir).use { db ->
            val track = TrackRecord(Scopes.GUEST, "youtube:abcdefghijk", "Kept Song", "Artist", sourceKind = "youtube")
            db.upsert(track)
            playlistId = PlaylistRepository(db).create(Scopes.GUEST, "Kept Playlist")
            PlaylistRepository(db).add(Scopes.GUEST, playlistId, track)
            HistoryRepository(db).record(ListeningSpan(Scopes.GUEST, "span-1", "occ-1", track.id, 1_700_000_000_000L, 5_000L))
        }
        // Simulate schema 16 database before upgrade.
        java.sql.DriverManager.getConnection("jdbc:sqlite:${File(dir, "library.sqlite").path}").use { conn ->
            conn.createStatement().use { st ->
                st.execute("DROP INDEX sync_change_log_seq")
                st.execute("DROP TABLE sync_change_log")
                st.execute("DROP TABLE sync_peer_cursor")
                st.execute("DROP TABLE sync_hidden_item")
                st.execute("DROP TRIGGER IF EXISTS track_ai"); st.execute("DROP TRIGGER IF EXISTS track_ad"); st.execute("DROP TRIGGER IF EXISTS track_au"); st.execute("DROP TABLE IF EXISTS track_fts"); st.execute("ALTER TABLE track DROP COLUMN searchable"); st.execute("PRAGMA user_version=16")
            }
        }
        SqliteLibraryRepository(dir).use { db ->
            assertEquals("ok", db.integrity())
            assertEquals("Kept Song", db.get(Scopes.GUEST, "youtube:abcdefghijk")?.title)
            assertEquals(1, PlaylistRepository(db).entries(Scopes.GUEST, playlistId).size)
            val syncStore = DesktopSyncStore(db, "laptop-1")
            assertTrue(syncStore.refresh(1_700_000_100_000L) >= 2)
            assertNotNull(syncStore.current(SyncKind.Playlist.key, "guest", playlistId))
            assertNotNull(syncStore.current(SyncKind.History.key, "guest", "occ-1"))
        }
    }

    @Test fun firstSyncMergesBothWaysKeepsAccountsApartHandlesDeletesAndRelaysBetweenPhones() {
        val dir = folder.newFolder("sync-merge")
        val now = AtomicLong(1_700_000_000_000L)
        SqliteLibraryRepository(dir).use { db ->
            val searches = mutableMapOf<String, MutableList<String>>()
            var privacy = PrivacyPreferences(saveHistory = true, retentionDays = 90)
            val bridge = object : DesktopSyncHostBridge {
                override fun recentSearches(scope: String): List<String> = searches[scope].orEmpty()
                override fun applySearch(scope: String, query: String): Boolean {
                    searches.getOrPut(scope) { mutableListOf() }.add(query)
                    return true
                }
                override fun removeSearch(scope: String, queryLower: String): Boolean {
                    searches[scope]?.removeIf { it.lowercase() == queryLower }
                    return true
                }
                override fun historyPrivacy(): PrivacyPreferences = privacy
                override fun applyHistoryPrivacy(enabled: Boolean, retentionDays: Int?): Boolean {
                    privacy = privacy.copy(saveHistory = enabled, retentionDays = retentionDays ?: privacy.retentionDays)
                    return true
                }
            }
            // Pre-existing desktop data before first sync.
            NeverPlayRepository(db).add(Scopes.GUEST, NeverPlayEntry("deskTrack11", false, "Desk Blocked", now.get()))

            val controller = DesktopWifiSyncController(
                directory = dir,
                port = 0,
                addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
                announcerFactory = ::noopAnnouncer,
                clock = now::get,
            )
            val desktopStore = DesktopSyncStore(db, controller.phones.identity().id, bridge, now::get)
            controller.syncStore = desktopStore
            try {
                controller.confirmFirewallAndEnable()
                val port = assertNotNull(controller.state.value.boundPort)

                // Pair phone 1
                val code1 = assertNotNull(controller.openPairing())
                val phone1Id = SyncIdentity("phone-1", "Pixel 9")
                val laptopKey1 = PhoneSync.pair(openLoopbackLink(port), phone1Id, code1)

                // Phone 1 has data in guest AND in a separate provider account digest.
                val accountB = "s2_" + "b".repeat(64)
                val phone1Store = MemorySyncStore().apply {
                    change(playRecord("play-phone-1", "11111111111", "Phone Song", now.get(), phone1Id.id, "guest"))
                    change(playlistRecord("pl-1", "Phone Mix", "22222222222", now.get(), phone1Id.id, account = "guest"))
                    change(
                        SyncRecord(
                            SyncKind.Search.key,
                            accountB,
                            "ambient",
                            now.get(),
                            phone1Id.id,
                            false,
                            """{"t":"search","q":"ambient"}""".toByteArray(Charsets.UTF_8),
                        ),
                    )
                }

                // First sync: merges both ways without replacing anything.
                val link1 = openLoopbackLink(port)
                val (ch1, _) = PhoneSync.connect(link1, phone1Id, laptopKey1)
                val phone1Session = SyncSession(laptopKey1.id, ch1, link1, phone1Store, object : SyncPeerHandler {})
                val reader1 = thread { phone1Session.run() }
                awaitCondition {
                    phone1Store.current(SyncKind.NeverPlay.key, "guest", "song:deskTrack11") != null &&
                        desktopStore.current(SyncKind.History.key, "guest", "play-phone-1") != null &&
                        desktopStore.current(SyncKind.Playlist.key, "guest", "pl-1") != null &&
                        desktopStore.current(SyncKind.Search.key, accountB, "ambient") != null
                }
                // Account isolation: accountB's search never leaks into guest.
                assertNull(desktopStore.current(SyncKind.Search.key, "guest", "ambient"))
                assertTrue(searches["account_android_" + "b".repeat(64)].orEmpty().contains("ambient"))
                assertTrue(searches[Scopes.GUEST].orEmpty().none { it == "ambient" })
                assertEquals("Phone Mix", PlaylistRepository(db).list(Scopes.GUEST).first { it.id == "pl-1" }.title)

                phone1Session.close()
                reader1.join(3_000)

                // Apart: desktop renames pl-1 at t+1000, phone deletes pl-1 at t+2000 -> deletion wins.
                now.addAndGet(1_000L)
                PlaylistRepository(db).rename(Scopes.GUEST, "pl-1", "Desktop Rename")
                desktopStore.refresh(now.get())
                now.addAndGet(1_000L)
                phone1Store.change(playlistRecord("pl-1", "", "22222222222", now.get(), phone1Id.id, deleted = true))

                // Reconnect phone 1 -> deletion reaches desktop and removes playlist from SQLite.
                val link2 = openLoopbackLink(port)
                val (ch2, _) = PhoneSync.connect(link2, phone1Id, laptopKey1)
                val phone1Session2 = SyncSession(laptopKey1.id, ch2, link2, phone1Store, object : SyncPeerHandler {})
                val reader2 = thread { phone1Session2.run() }
                awaitCondition {
                    // Once the only paired phone has acknowledged the tombstone, pruneDeleted removes the row (null);
                    // either deleted==true (before prune) or null (pruned) with the playlist gone from SQLite proves convergence.
                    desktopStore.current(SyncKind.Playlist.key, "guest", "pl-1")?.deleted != false &&
                        PlaylistRepository(db).list(Scopes.GUEST).none { it.id == "pl-1" }
                }

                // Pair phone 2 while connected -> desktop relays phone 1's play to phone 2!
                val code2 = assertNotNull(controller.openPairing())
                val phone2Id = SyncIdentity("phone-2", "Tablet")
                val laptopKey2 = PhoneSync.pair(openLoopbackLink(port), phone2Id, code2)
                val phone2Store = MemorySyncStore()
                val link3 = openLoopbackLink(port)
                val (ch3, _) = PhoneSync.connect(link3, phone2Id, laptopKey2)
                val phone2Session = SyncSession(laptopKey2.id, ch3, link3, phone2Store, object : SyncPeerHandler {})
                val reader3 = thread { phone2Session.run() }
                awaitCondition {
                    phone2Store.current(SyncKind.History.key, "guest", "play-phone-1") != null &&
                        desktopStore.cursor(phone1Id.id) > 0L &&
                        desktopStore.cursor(phone2Id.id) > 0L
                }

                // Once both phones acknowledged past the deletion, pruning removes the tombstone.
                val seen = deletionsSeenBy(desktopStore, listOf(phone1Id.id, phone2Id.id))
                desktopStore.pruneDeleted(seen)
                assertNull(desktopStore.current(SyncKind.Playlist.key, "guest", "pl-1"))

                phone1Session2.close()
                phone2Session.close()
                reader2.join(3_000)
                reader3.join(3_000)
            } finally {
                controller.close()
            }
        }
    }

    /** Desktop list M6: the switch did nothing until the phone next lost its connection by itself. */
    @Test fun turningAPhonesSyncOffEndsItsOpenConnection() {
        val dir = folder.newFolder("sync-switch")
        SqliteLibraryRepository(dir).use { db ->
            val controller = DesktopWifiSyncController(
                directory = dir,
                port = 0,
                addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
                announcerFactory = ::noopAnnouncer,
            )
            val desktopStore = DesktopSyncStore(db, controller.phones.identity().id)
            controller.syncStore = desktopStore
            try {
                controller.confirmFirewallAndEnable()
                val port = assertNotNull(controller.state.value.boundPort)
                val code = assertNotNull(controller.openPairing())
                val phoneId = SyncIdentity("phone-switch", "Phone")
                val key = PhoneSync.pair(openLoopbackLink(port), phoneId, code)
                awaitCondition { controller.phones.list().any { it.id == phoneId.id } }

                fun open(store: MemorySyncStore): Pair<SyncSession, Thread> {
                    val link = openLoopbackLink(port)
                    val (channel, _) = PhoneSync.connect(link, phoneId, key)
                    val session = SyncSession(key.id, channel, link, store, object : SyncPeerHandler {})
                    return session to thread { runCatching { session.run() } }
                }
                val first = MemorySyncStore().apply { change(neverPlayRecord("whileOn1111", "While on", 200L, phoneId.id)) }
                val (_, reader) = open(first)
                awaitCondition { desktopStore.current(SyncKind.NeverPlay.key, "guest", "song:whileOn1111") != null }
                assertTrue(reader.isAlive)

                controller.setPhoneSyncEnabled(phoneId.id, true) // no change, so nothing is cut
                Thread.sleep(200L)
                assertTrue(reader.isAlive, "the same choice again leaves the connection alone")

                controller.setPhoneSyncEnabled(phoneId.id, false)
                reader.join(3_000)
                assertFalse(reader.isAlive, "the open connection ends with the switch")
                val (again, muted) = open(MemorySyncStore().apply { change(neverPlayRecord("whileOff111", "While off", 300L, phoneId.id)) })
                Thread.sleep(300L)
                assertNull(desktopStore.current(SyncKind.NeverPlay.key, "guest", "song:whileOff111"))
                again.close(); muted.join(3_000)
            } finally {
                controller.close()
            }
        }
    }

    @Test fun perPhoneSyncOffBlocksDataSyncForThatPhone() {
        val dir = folder.newFolder("sync-off")
        SqliteLibraryRepository(dir).use { db ->
            val controller = DesktopWifiSyncController(
                directory = dir,
                port = 0,
                addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
                announcerFactory = ::noopAnnouncer,
            )
            val desktopStore = DesktopSyncStore(db, controller.phones.identity().id)
            desktopStore.recordChange(neverPlayRecord("blocked1111", "Blocked", 100L, "laptop"))
            controller.syncStore = desktopStore
            try {
                controller.confirmFirewallAndEnable()
                val port = assertNotNull(controller.state.value.boundPort)
                val code = assertNotNull(controller.openPairing())
                val phoneId = SyncIdentity("phone-off", "Muted Phone")
                val key = PhoneSync.pair(openLoopbackLink(port), phoneId, code)
                awaitCondition { controller.phones.list().any { it.id == phoneId.id } }
                controller.setPhoneSyncEnabled(phoneId.id, false)

                val phoneStore = MemorySyncStore().apply {
                    change(neverPlayRecord("phoneOnly11", "Phone Only", 200L, phoneId.id))
                }
                val link = openLoopbackLink(port)
                val (ch, _) = PhoneSync.connect(link, phoneId, key)
                val session = SyncSession(key.id, ch, link, phoneStore, object : SyncPeerHandler {})
                val reader = thread { session.run() }
                Thread.sleep(300L)
                // Neither side exchanged data because sync is off for this phone.
                assertNull(phoneStore.current(SyncKind.NeverPlay.key, "guest", "song:blocked1111"))
                assertNull(desktopStore.current(SyncKind.NeverPlay.key, "guest", "song:phoneOnly11"))
                session.close()
                reader.join(3_000)
            } finally {
                controller.close()
            }
        }
    }

    /** 27 December 2026: the library changes on the PC between the look at it and the saving of what the phone sent. */
    @Test fun aChangeOnThePcWhileThePhonesRecordsAreSavedIsNotMissed() {
        SqliteLibraryRepository(folder.newFolder("change-while-saving")).use { db ->
            val now = 1_700_000_000_000L
            val playlists = PlaylistRepository(db)
            val store = DesktopSyncStore(db, "laptop-1", clock = { now })
            val removed = playlists.create(Scopes.GUEST, "Removed on the PC")
            store.refresh(now)

            val made = playlists.create(Scopes.GUEST, "Made on the PC")
            playlists.delete(Scopes.GUEST, removed)
            store.apply(listOf(playlistRecord("from-phone", "From the phone", "abcdefghijk", now, "phone-1")))
            store.refresh(now + 1_000L)

            assertEquals(false, store.current(SyncKind.Playlist.key, "guest", made)?.deleted, "the new playlist is sent")
            assertEquals(true, store.current(SyncKind.Playlist.key, "guest", removed)?.deleted, "the removal is sent")
            assertEquals(false, store.current(SyncKind.Playlist.key, "guest", "from-phone")?.deleted)
        }
    }
}
