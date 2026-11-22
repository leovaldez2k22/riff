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
}
