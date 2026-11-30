package com.musicglass.personal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.sync.MemorySyncStore
import com.musicglass.sync.SyncKind
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.mergeRecord
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Wi-Fi sync Phase 2 on the phone: the stores read as records, changes logged once, and the laptop's records written back without echo. */
@RunWith(RobolectricTestRunner::class)
class WifiSyncStoresTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val owner = "s2_" + "a".repeat(64)
    private var now = 1_800_000_000_000L
    private val db = LibraryStateDb(context, null)
    private val history = HistoryRepository(db, ScopeEpochs(db).also { it.warm() }, { now })
    private val log = WifiSyncLog(context, null)
    private val stores = WifiSyncStores(context, db, history, { listOf(owner) }, wallTime = { now })
    private val phone = PhoneSyncStore(log, stores, "phone", { now })

    @After fun tearDown() { log.close(); db.close() }

    private fun play(id: String, at: Long) = HistoryEntry("yt:$id", "Song $id", "Artist", null, at, true, "event-$id")
    private fun all() = log.changesSince(0, 10_000).records
    private fun take(laptop: MemorySyncStore) {
        val batch = laptop.changesSince(0, 10_000).records
        phone.apply(batch.mapNotNull { mergeRecord(phone.current(it.kind, it.account, it.id), it) })
    }

    @Test fun `what the phone holds is logged once, and a removal is logged as a deletion`() = runBlocking {
        NotInterestedStore.get(context).add(NotInterestedEntry("fxsong00001", "Hidden song"))
        SearchHistory.get(context).importEntries(mapOf(owner to listOf("Night Drive")))
        addToCollections(context, mapOf(owner to mapOf("online_favorites" to listOf(ProviderTrack("fxsong00002", "Liked", "Artist")))))
        NeverPlayStore.get(context).addAll(mapOf(owner to listOf(NeverPlayEntry("fxsong00003", false, "Blocked", now))))
        PhonePlaylistStore.get(context).create(owner, "Road", listOf(ProviderTrack("fxsong00004", "Road song", "Artist")), now)
        db.write { insertHistoryEvent(it, owner, play("fxsong00005", now - 1000)) }

        assertTrue(phone.refresh() >= 7)
        val kinds = all().filter { it.account == owner || it.account == SYNC_ACCOUNT_DEVICE }.map { it.kind }.toSet()
        assertEquals(setOf("hidden", "search", "saved", "never_play", "playlist", "history", "setting"), kinds)
        assertEquals("nothing changed, nothing logged", 0, phone.refresh())

        now += 60_000
        SearchHistory.get(context).removeStored(owner, "night drive")
        assertEquals(1, phone.refresh())
        val gone = log.current(SyncKind.Search.key, owner, "night drive")!!
        assertTrue(gone.deleted); assertEquals(now, gone.changedAt)
        assertFalse(SearchHistory.get(context).stored(owner).any { it.equals("Night Drive", true) })
    }

    @Test fun `the laptop's records are written into the stores and not sent back`() = runBlocking {
        NotInterestedStore.get(context).add(NotInterestedEntry("fxsong00011", "Hidden here"))
        phone.refresh()
        val laptop = MemorySyncStore()
        val later = now + 5_000
        laptop.change(SyncRecord(SyncKind.Search.key, owner, "lofi beats", later, "laptop", body = encodeRecord(DataRecord.Search("Lofi beats")).toByteArray()))
        laptop.change(SyncRecord(SyncKind.Saved.key, owner, syncSavedId("favorites", "fxsong00012"), later, "laptop",
            body = encodeRecord(DataRecord.Saved("online_favorites", ProviderTrack("fxsong00012", "From laptop", "Artist"))).toByteArray()))
        laptop.change(SyncRecord(SyncKind.History.key, owner, "event-fxsong00013", later, "laptop", body = encodeRecord(DataRecord.Play(play("fxsong00013", later - 100))).toByteArray()))
        laptop.change(SyncRecord(SyncKind.Hidden.key, SYNC_ACCOUNT_DEVICE, "fxsong00011", later, "laptop", deleted = true))
        // An account this phone does not hold is kept to pass on, never written and never treated as deleted here.
        laptop.change(SyncRecord(SyncKind.Search.key, "s2_" + "b".repeat(64), "elsewhere", later, "laptop", body = encodeRecord(DataRecord.Search("Elsewhere")).toByteArray()))
        take(laptop)

        assertTrue(SearchHistory.get(context).stored(owner).contains("Lofi beats"))
        assertTrue(storedCollection(context, owner, "online_favorites").any { it.videoId == "fxsong00012" })
        assertEquals(1, history.count(owner))
        assertTrue(NotInterestedStore.get(context).entries.none { it.key == "fxsong00011" })
        assertEquals("the laptop's own changes are not echoed as the phone's", 0, phone.refresh())
        assertTrue(all().filter { it.device == "phone" && it.changedAt > now }.isEmpty())

        // An older change from the laptop loses to what the phone has.
        val stale = SyncRecord(SyncKind.Search.key, owner, "lofi beats", later - 10_000, "laptop", deleted = true)
        assertEquals(null, mergeRecord(phone.current(stale.kind, stale.account, stale.id), stale))
    }

    @Test fun `the one history setting is copied, and a removed saved song leaves its list`() = runBlocking {
        addToCollections(context, mapOf(owner to mapOf("online_playlist" to listOf(ProviderTrack("fxsong00021", "Keep", "Artist"), ProviderTrack("fxsong00022", "Drop", "Artist")))))
        phone.refresh()
        val laptop = MemorySyncStore(); val later = now + 1_000
        laptop.change(SyncRecord(SyncKind.Setting.key, SYNC_ACCOUNT_DEVICE, SYNC_HISTORY_SETTING, later, "laptop", body = syncHistorySetting(true, 90)))
        laptop.change(SyncRecord(SyncKind.Saved.key, owner, syncSavedId("playlist", "fxsong00022"), later, "laptop", deleted = true))
        take(laptop)
        assertEquals(90, historyRetentionDays(context))
        assertEquals(listOf("fxsong00021"), storedCollection(context, owner, "online_playlist").map { it.videoId })
        assertEquals(0, phone.refresh())
    }

    /**
     * C5-01: the issuing counter used to be `MAX(seq) + 1`. Pruning a deletion marker removes the highest row, so the
     * next change reused a number at or below the peer's cursor, and `changesSince` never returned it: an edit the
     * laptop would never see while both apps reported "up to date".
     */
    @Test fun `a change made after a pruned deletion still reaches the laptop`() {
        log.apply(listOf(SyncRecord(SyncKind.Saved.key, owner, "fav-1", 1, "phone", body = "a".toByteArray())))
        log.apply(listOf(SyncRecord(SyncKind.Saved.key, owner, "fav-1", 1, "phone", deleted = true)))
        log.setCursor("laptop", 2)
        log.pruneDeleted(2)
        log.apply(listOf(SyncRecord(SyncKind.Saved.key, owner, "fav-2", 2, "phone", body = "b".toByteArray())))
        assertEquals(listOf("fav-2"), log.changesSince(log.cursor("laptop"), 10).records.map { it.id })
    }

    /**
     * AND-WIFI-01: a record the store dropped (a list at its cap, a failed commit) used to be logged as applied. The
     * next refresh then saw it missing and wrote a deletion tombstone, so every paired device deleted the user's entry.
     */
    @Test fun `a record the stores cannot keep is not logged, so it is never tombstoned`() = runBlocking {
        val cap = COLLECTION_LIMITS.getValue("online_favorites")
        addToCollections(context, mapOf(owner to mapOf("online_favorites" to
            List(cap) { ProviderTrack("fxsong%05d".format(it), "Song $it", "Artist") })))
        phone.refresh()
        val over = "fxsong99999"
        val laptop = MemorySyncStore()
        laptop.change(SyncRecord(SyncKind.Saved.key, owner, syncSavedId("favorites", over), now + 1_000, "laptop",
            body = encodeRecord(DataRecord.Saved("online_favorites", ProviderTrack(over, "Over", "Artist"))).toByteArray()))
        take(laptop)
        assertNull("a full list cannot take it", log.current(SyncKind.Saved.key, owner, syncSavedId("favorites", over)))
        assertEquals("and nothing is tombstoned for it", 0, phone.refresh())
    }

    /**
     * AND-WIFI-02: guards the write path for an account this phone holds but has no data for yet (the scopes the phone
     * syncs now include the signed-in account, not only those with data). The record must be applied and stay, rather
     * than pass through and be tombstoned when the account first plays something.
     */
    @Test fun `an account signed in with no data yet still takes its records`() = runBlocking {
        val fresh = "s2_" + "b".repeat(64)
        val withFresh = WifiSyncStores(context, db, history, { listOf(fresh) }, wallTime = { now })
        val laptop = MemorySyncStore()
        val id = syncSavedId("favorites", "fxsong00777")
        laptop.change(SyncRecord(SyncKind.Saved.key, fresh, id, now, "laptop",
            body = encodeRecord(DataRecord.Saved("online_favorites", ProviderTrack("fxsong00777", "Fresh", "Artist"))).toByteArray()))
        val store = PhoneSyncStore(log, withFresh, "phone", { now })
        store.apply(laptop.changesSince(0, 10_000).records)
        assertEquals(listOf("fxsong00777"), storedCollection(context, fresh, "online_favorites").map { it.videoId })
        // The next pass over the stores must find the record there, not treat it as one that went.
        store.refresh()
        assertFalse("kept, not tombstoned", log.current(SyncKind.Saved.key, fresh, id)!!.deleted)
    }

    /**
     * AND-WIFI-07: the laptop's write went into the preferences, but the shell's `LocalCollections` kept the lists it
     * read at start-up, so the next ordinary save wrote the stale list back and erased the synced favourite everywhere.
     */
    @Test fun `a synced favourite reaches the lists the screens are showing`() = runBlocking {
        val showing = LocalCollections(context, owner)
        showing.refresh()
        assertTrue(showing.onlineFavorites.isEmpty())
        val syncing = PhoneSyncStore(log, stores, "phone", { now }, onChanged = { LocalCollectionsLive.refreshAll() })
        val laptop = MemorySyncStore()
        laptop.change(SyncRecord(SyncKind.Saved.key, owner, syncSavedId("favorites", "fxsong00123"), now, "laptop",
            body = encodeRecord(DataRecord.Saved("online_favorites", ProviderTrack("fxsong00123", "Synced", "Artist"))).toByteArray()))
        syncing.apply(laptop.changesSince(0, 10_000).records)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(listOf("fxsong00123"), showing.onlineFavorites.map { it.videoId })
    }

    @Test fun `syncPlaylistBody sends a huge playlist marked partial, and no receiver applies it`() {
        val longTitle = "Very Long Track Title For Mobile Sync Frame Budget ".repeat(3)
        val longArtist = "Featured Artist Ensemble ".repeat(3)
        val songs = (0 until 4_500).map { i ->
            PhonePlaylistSong(
                "row-$i",
                ProviderTrack("fxpl%07d".format(i), "$longTitle$i", longArtist),
            )
        }
        val huge = PhonePlaylist("pl-huge", "Huge Mobile Playlist", 1_700_000_000_000L, songs)
        val body = syncPlaylistBody(huge)
        assertTrue("playlist body must stay within budget: ${body.size}", body.size <= MAX_SYNC_PLAYLIST_BYTES)
        assertTrue("playlist body must stay under SYNC_MAX_FRAME", body.size < com.musicglass.sync.SYNC_MAX_FRAME)
        val o = org.json.JSONObject(String(body))
        assertEquals("the record declares every song the phone holds", 4_500, o.getInt("n"))
        assertTrue("only part of them fit: ${o.getJSONArray("songs").length()}", o.getJSONArray("songs").length() in 500..4_499)
        // Audit revision, 30 November 2026: applying it would delete the songs it left out on the other device.
        assertEquals(null, parseSyncPlaylist("pl-huge", body, now))
    }

    @Test fun `a whole playlist round-trips with its count`() {
        val songs = (0 until 3).map { PhonePlaylistSong("row-$it", ProviderTrack("fxpl%07d".format(it), "Song $it", "Artist")) }
        val body = syncPlaylistBody(PhonePlaylist("pl-small", "Small", 1_700_000_000_000L, songs))
        assertEquals(3, org.json.JSONObject(String(body)).getInt("n"))
        assertEquals(songs.map { it.track.videoId }, parseSyncPlaylist("pl-small", body, now)!!.songs.map { it.track.videoId })
    }

    @Test fun `an older sender's record without a count still applies unless it could have been cut`() {
        val songs = (0 until 2).map { PhonePlaylistSong("row-$it", ProviderTrack("fxpl%07d".format(it), "Song $it", "Artist")) }
        val legacy = org.json.JSONObject(String(syncPlaylistBody(PhonePlaylist("pl-old", "Old", 1L, songs)))).apply { remove("n") }
        assertEquals(2, parseSyncPlaylist("pl-old", legacy.toString().toByteArray(), now)!!.songs.size)
        val cut = org.json.JSONObject(legacy.toString()).put("songs", org.json.JSONArray().apply {
            repeat(5_000) { put(org.json.JSONObject(legacy.getJSONArray("songs").getJSONObject(0).toString())) }
        })
        assertEquals(null, parseSyncPlaylist("pl-old", cut.toString().toByteArray(), now))
    }
}
