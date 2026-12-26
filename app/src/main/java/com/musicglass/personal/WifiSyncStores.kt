package com.musicglass.personal

import android.content.Context
import androidx.core.content.edit
import com.musicglass.sync.FrameLink
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncKind
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.SyncSession
import com.musicglass.sync.SyncStore
import com.musicglass.sync.deletionsSeenBy
import com.musicglass.sync.mergeRecord
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * Wi-Fi sync Phase 2 on the phone: Riff's own stores read as synced records ([snapshot]) and written from records the
 * laptop sent ([write]). A record's body is its line in the export file ([encodeRecord]), so the laptop reads it as it
 * reads the phone's backup; a playlist travels whole ([syncPlaylistBody]). Downloads, settings other than the history
 * one, and YouTube Music's own data do not sync (plan, "Left out on purpose").
 */
internal class WifiSyncStores(context: Context, private val db: LibraryStateDb, private val history: HistoryRepository,
    private val owners: suspend () -> List<String>, private val searches: () -> SearchHistory = { SearchHistory.get(context) },
    private val hidden: () -> NotInterestedStore = { NotInterestedStore.get(context) }, private val neverPlay: () -> NeverPlayStore = { NeverPlayStore.get(context) },
    private val phoneLists: () -> PhonePlaylistStore = { PhonePlaylistStore.get(context) }, private val pins: () -> SpeedDialPins = { SpeedDialPins.get(context) },
    private val wallTime: () -> Long = System::currentTimeMillis, private val side: () -> SideData? = { Edition.sideData(context) }) {
    private val app = context.applicationContext

    /** The account every device files [scope]'s records under. */
    fun account(scope: String): String = when (scope) {
        DEVICE_LOCAL_SCOPE_KEY -> SYNC_ACCOUNT_DEVICE
        GUEST_SCOPE_KEY -> SYNC_ACCOUNT_GUEST
        else -> exportScopeDigest(app, scope)
    }

    /** The scopes this phone holds, by account; an account the phone does not hold is not here. */
    suspend fun scopes(): Map<String, String> { val own = (listOf(DEVICE_LOCAL_SCOPE_KEY, GUEST_SCOPE_KEY) + owners()).filter { it != UNVERIFIED_SCOPE_KEY }.distinct()
        val beside = side()?.let { (own + it.owners()).filter { key -> key != UNVERIFIED_SCOPE_KEY && key != DEVICE_LOCAL_SCOPE_KEY }.distinct() }.orEmpty()
        return own.associateBy(::account) + beside.associateBy { sideAccount(account(it)) } }

    /** Every synced record as the stores hold it now. */
    suspend fun snapshot(scopes: Map<String, String>): Map<Triple<String, String, String>, ByteArray> {
        val out = LinkedHashMap<Triple<String, String, String>, ByteArray>()
        fun put(kind: SyncKind, account: String, id: String, body: ByteArray) { out[Triple(kind.key, account, id)] = body }
        fun line(record: DataRecord) = encodeRecord(record).toByteArray()
        for ((account, scope) in scopes) {
            if (account.startsWith(sideAccount(""))) { side()?.all(scope)?.forEach { (id, body) -> out[Triple(SIDE_RECORD, account, id)] = body.toByteArray() }; continue }
            if (scope == DEVICE_LOCAL_SCOPE_KEY) {
                hidden().entries.forEach { put(SyncKind.Hidden, account, it.key, line(DataRecord.Hidden(it))) }
                pins().cards.forEach { put(SyncKind.Pin, account, it.key(), pinRecord(it).toString().toByteArray()) }
                put(SyncKind.Setting, account, SYNC_HISTORY_SETTING, syncHistorySetting(historyEnabled(app), historyRetentionDays(app)))
                continue
            }
            for ((name, pref) in SYNC_SAVED_LISTS) storedCollection(app, scope, pref).forEach { put(SyncKind.Saved, account, syncSavedId(name, it.videoId), line(DataRecord.Saved(pref, it))) }
            searches().stored(scope).forEach { put(SyncKind.Search, account, it.lowercase(), line(DataRecord.Search(it))) }
            neverPlay().entries(scope).forEach { put(SyncKind.NeverPlay, account, syncNeverPlayId(it), line(DataRecord.NeverPlay(it))) }
            phoneLists().lists(scope).forEach { put(SyncKind.Playlist, account, it.id, syncPlaylistBody(it)) }
            var cursor: HistoryCursor? = null
            do {
                val page = history.page(scope, cursor, limit = 500)
                page.entries.forEach { if (validHistoryEvent(it) && !ownServer(it.mediaId)) put(SyncKind.History, account, it.eventId, line(DataRecord.Play(it))) }
                cursor = page.next
            } while (cursor != null)
        }
        return out
    }

    /**
     * Writes records that won the merge into the stores. Returns each as it is logged: with this phone's own encoding of
     * what was stored, so the next [snapshot] matches it and it is not sent back as a change. A record the store did not
     * actually keep is **not** returned: logging it as applied made the next [WifiSyncLog.refresh] see it missing and
     * write a deletion tombstone every paired device applied (AND-WIFI-01).
     */
    suspend fun write(records: List<SyncRecord>, scopes: Map<String, String>): List<SyncRecord> {
        val now = wallTime(); var plays = false
        val logged = ArrayList<SyncRecord>(records.size)
        for (r in records) {
            val scope = scopes[r.account]
            if (scope == null) {
                // An account this phone does not hold: keep the record as the laptop made it, so it can be passed on,
                // and touch no store. [WifiSyncLog.refresh] only compares accounts in [scopes], so this row is never
                // mistaken for a deletion either way (AND-WIFI-02).
                logged += r
                continue
            }
            if (r.deleted) {
                remove(r, scope)
                logged += r
                continue
            }
            val stored: ByteArray? = try {
                add(r, scope, now)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (stored == null) continue
            if (r.kind == SyncKind.History.key) plays = true
            logged += SyncRecord(r.kind, r.account, r.id, r.changedAt, r.device, false, stored)
        }
        if (plays) history.changed()
        return logged
    }

    private fun parsed(r: SyncRecord, now: Long): DataRecord? = runCatching {
        parseRecord(when (r.account) { SYNC_ACCOUNT_DEVICE -> OwnerKind.Device; SYNC_ACCOUNT_GUEST -> OwnerKind.Guest; else -> OwnerKind.Provider }, JSONObject(String(r.body)), now)
    }.getOrNull()

    /**
     * Stores one record and says how this phone encodes it, or null when the store dropped it: a list at its cap, a
     * failed commit, a record that does not parse. The read-back is what tells the difference (AND-WIFI-01).
     */
    private suspend fun add(r: SyncRecord, scope: String, now: Long): ByteArray? = if (r.kind == SIDE_RECORD) side()?.let { if (it.put(scope, r.id, String(r.body))) it.one(scope, r.id)?.toByteArray() else null } else when (SyncKind.of(r.kind)) {
        SyncKind.Saved -> (parsed(r, now) as? DataRecord.Saved)?.let { s ->
            addToCollections(app, mapOf(scope to mapOf(s.list to listOf(s.track))))
            if (storedCollection(app, scope, s.list).none { it.videoId == s.track.videoId }) null else encodeRecord(s).toByteArray()
        }
        SyncKind.Search -> (parsed(r, now) as? DataRecord.Search)?.let { s ->
            searches().importEntries(mapOf(scope to listOf(s.query)))
            if (searches().stored(scope).none { it.equals(s.query, ignoreCase = true) }) null else encodeRecord(s).toByteArray()
        }
        SyncKind.NeverPlay -> (parsed(r, now) as? DataRecord.NeverPlay)?.let { n ->
            neverPlay().remove(scope, n.entry.key, n.entry.artist); neverPlay().addAll(mapOf(scope to listOf(n.entry)))
            // Cache reduction, rule 7: what is blocked leaves the cache, as on an import.
            cleanNeverPlay(app, scope, listOf(n.entry))
            if (neverPlay().entries(scope).none { it.key == n.entry.key && it.artist == n.entry.artist }) null
            else encodeRecord(n).toByteArray()
        }
        SyncKind.Hidden -> (parsed(r, now) as? DataRecord.Hidden)?.let { h ->
            hidden().remove(h.entry.key); hidden().addAll(listOf(h.entry))
            if (hidden().entries.none { it.key == h.entry.key }) null else encodeRecord(h).toByteArray()
        }
        SyncKind.Pin -> (parsed(r, now) as? DataRecord.Pin)?.let { p ->
            pins().addAll(listOf(p.card))
            if (pins().cards.none { it.key() == p.card.key() }) null else pinRecord(p.card).toString().toByteArray()
        }
        SyncKind.Playlist -> parseSyncPlaylist(r.id, r.body, now)?.let { list ->
            val store = phoneLists()
            val here = store.lists(scope).firstOrNull { it.id == r.id }
            if (here == null) store.importAll(mapOf(scope to listOf(list))) else store.update(scope, r.id) { list.copy(remoteId = it.remoteId, copied = it.copied) }
            store.lists(scope).firstOrNull { it.id == r.id }?.let(::syncPlaylistBody)
        }
        SyncKind.History -> (parsed(r, now) as? DataRecord.Play)?.takeIf { historyEnabled(app) }?.let { p ->
            db.write { d -> if (insertHistoryEvent(d, scope, p.entry)) encoreRecordPlay(d, scope, p.entry) }
            encodeRecord(p).toByteArray()
        }
        SyncKind.Setting -> if (r.id == SYNC_HISTORY_SETTING) runCatching {
            val o = JSONObject(String(r.body))
            app.getSharedPreferences("music_collections", Context.MODE_PRIVATE).edit(commit = true) { putBoolean("history_enabled", o.getBoolean("on")) }
            setHistoryRetentionDays(app, o.optInt("days").takeIf { it > 0 })
            if (historyEnabled(app) != o.getBoolean("on")) null else syncHistorySetting(historyEnabled(app), historyRetentionDays(app))
        }.getOrNull() else null
        null -> null
    }

    private suspend fun remove(r: SyncRecord, scope: String) {
        if (r.kind == SIDE_RECORD) { side()?.drop(scope, r.id); return }
        when (SyncKind.of(r.kind)) {
            SyncKind.Saved -> SYNC_SAVED_LISTS[r.id.substringBefore(':')]?.let { removeFromCollection(app, scope, it, r.id.substringAfter(':')) }
            SyncKind.Search -> searches().removeStored(scope, r.id)
            SyncKind.NeverPlay -> neverPlay().remove(scope, r.id.substringAfter(':'), r.id.startsWith("artist:"))
            SyncKind.Hidden -> hidden().remove(r.id)
            SyncKind.Pin -> pins().unpin(r.id)
            SyncKind.Playlist -> phoneLists().delete(scope, r.id)
            // Plays and the history setting are never deleted by sync.
            SyncKind.History, SyncKind.Setting, null -> Unit
        }
    }
}

/** Which saved lists sync, by the export file's names. */
internal val SYNC_SAVED_LISTS = mapOf("favorites" to "online_favorites", "playlist" to "online_playlist", "recents" to "online_history")

/** Removes one song from a saved list of [owner], as stored; the screen picks it up on its next reload. */
@android.annotation.SuppressLint("UseKtx", "ApplySharedPref")
internal fun removeFromCollection(context: Context, owner: String, name: String, videoId: String): Boolean {
    val prefs = context.applicationContext.getSharedPreferences("music_collections", Context.MODE_PRIVATE)
    val key = "account_${owner}_$name"
    val kept = runCatching { JSONArray(prefs.getString(key, "[]")) }.getOrDefault(JSONArray())
    val next = JSONArray().apply { for (i in 0 until kept.length()) kept.optJSONObject(i)?.takeIf { it.optString("id") != videoId }?.let(::put) }
    return next.length() == kept.length() || prefs.edit().putString(key, next.toString()).commit()
}

/**
 * The phone's [SyncStore]: the change log, brought up to date with the stores before each batch is read, and writing
 * what the laptop sends into the stores. [onChanged] runs after records were written, for screens to reload.
 */
internal class PhoneSyncStore(private val log: WifiSyncLog, private val stores: WifiSyncStores, private val device: String,
    private val clock: () -> Long = System::currentTimeMillis, private val onChanged: () -> Unit = {}) : SyncStore by log {
    /** One merge at a time, so a second link cannot decide a record against a log this one is about to change. */
    private val mergeLock = Any()

    /** Logs what changed in the stores since the last time. Called before each sync starts and on Sync now, not per batch: it reads every store. */
    fun refresh(): Int = runBlocking { val scopes = stores.scopes(); log.refresh(stores.snapshot(scopes), scopes.keys, device, clock()) }

    override fun apply(records: List<SyncRecord>) { synchronized(mergeLock) { commit(records, decide = false) } }

    /**
     * Merges what the laptop sent against the log and writes only the winners into the stores. The read, the decision
     * and the write happen under [mergeLock] so two sessions sharing this store cannot let an older record land last.
     */
    override fun merge(incoming: List<SyncRecord>): List<SyncRecord> = synchronized(mergeLock) { commit(incoming, decide = true) }

    private fun commit(records: List<SyncRecord>, decide: Boolean): List<SyncRecord> {
        val winners = if (decide) records.mapNotNull { mergeRecord(log.current(it.kind, it.account, it.id), it) } else records
        if (winners.isEmpty()) return emptyList()
        val written = runBlocking { stores.write(winners, stores.scopes()) }
        log.apply(written)
        onChanged()
        return winners
    }
}

/** Human-readable summary of what a sync moved (plan item 17). */
internal fun syncChangeSummary(sent: Int, taken: Int, kinds: Collection<String> = emptyList()): String {
    val base = when {
        sent <= 0 && taken <= 0 -> string(R.string.wifi_sync_up_to_date)
        sent > 0 && taken > 0 -> string(R.string.wifi_sync_summary_both, sent, taken)
        sent > 0 -> string(R.string.wifi_sync_summary_sent, sent)
        else -> string(R.string.wifi_sync_summary_taken, taken)
    }
    val labels = kinds.distinct().mapNotNull { kind ->
        when (SyncKind.of(kind)) {
            SyncKind.History -> "plays"
            SyncKind.Playlist -> "playlists"
            SyncKind.Saved -> "saved"
            SyncKind.NeverPlay -> "never-play"
            SyncKind.Hidden -> "hidden"
            SyncKind.Pin -> "pins"
            SyncKind.Search -> "searches"
            SyncKind.Setting -> "history setting"
            null -> if (kind == SIDE_RECORD) "videos" else null
        }
    }
    return if (labels.isEmpty()) base else "$base (${labels.joinToString(", ")})"
}

/**
 * Sync now (plan 2.10 / item 17): connects to [laptop], sends this phone's changes and takes the laptop's, and closes
 * once both sides have gone quiet for [quietMs]. Blocking: call on I/O. Returns how many of the laptop's records were
 * taken, and records the change summary or error on [store].
 */
internal fun syncWithLaptop(store: WifiSyncStore, laptop: PairedLaptop, found: FoundLaptop?, data: PhoneSyncStore,
    open: (String, Int) -> FrameLink = WifiSyncSocket::open, quietMs: Long = 1_500, limitMs: Long = 120_000): Int {
    if (!store.canSync(laptop.id)) return 0
    val host = found?.host ?: laptop.host ?: run { val e = SyncUnreachable(null); store.recordError(laptop.id, wifiSyncProblem(e)); throw e }
    val port = found?.port ?: laptop.port ?: run { val e = SyncUnreachable(null); store.recordError(laptop.id, wifiSyncProblem(e)); throw e }
    val peer = store.peer(laptop.id) ?: run { val e = SyncFailure.UnknownDevice(); store.recordError(laptop.id, wifiSyncProblem(e)); throw e }
    val link = try { open(host, port) } catch (e: Exception) { store.recordError(laptop.id, wifiSyncProblem(e)); throw e }
    try {
        val (channel, name) = PhoneSync.connect(link, store.identity(), peer)
        store.connected(laptop.id, name, host, port)
        data.refresh()
        val sentKinds = java.util.Collections.synchronizedList(mutableListOf<String>())
        val sent = java.util.concurrent.atomic.AtomicInteger()
        val takenKinds = java.util.Collections.synchronizedList(mutableListOf<String>())
        val taken = java.util.concurrent.atomic.AtomicInteger(); val problem = java.util.concurrent.atomic.AtomicReference<SyncFailure?>()
        val session = SyncSession(laptop.id, channel, link, data, object : SyncPeerHandler {
            override fun onSent(count: Int, kinds: List<String>) {
                sent.addAndGet(count)
                sentKinds.addAll(kinds)
            }
            override fun onSynced(applied: List<SyncRecord>) {
                taken.addAndGet(applied.size)
                applied.forEach { takenKinds.add(it.kind) }
            }
            override fun onClosed(failure: SyncFailure?) { problem.set(failure) }
        })
        val reader = thread(name = "riff-wifi-sync") { session.run() }
        val until = System.currentTimeMillis() + limitMs
        while (session.open && !session.settled(quietMs) && System.currentTimeMillis() < until) Thread.sleep(100)
        val timedOut = session.open && !session.settled(quietMs) && problem.get() == null
        session.close(); reader.join(5_000)
        problem.get()?.let { throw it }
        if (timedOut) throw SyncFailure.Timeout()
        val sentCount = sent.get()
        val kinds = ArrayList<String>(sentKinds.size + takenKinds.size).apply { addAll(sentKinds); addAll(takenKinds) }
        store.recordSync(laptop.id, sentCount, taken.get(), syncChangeSummary(sentCount, taken.get(), kinds))
        // A deletion every paired laptop has seen is no longer needed (plan 2.5).
        data.pruneDeleted(deletionsSeenBy(data, store.laptops().map { it.id }))
        return taken.get()
    } catch (e: Exception) {
        store.recordError(laptop.id, wifiSyncProblem(e))
        throw e
    } finally { link.close() }
}

private var sharedSyncLog: WifiSyncLog? = null
internal fun phoneSyncLog(context: Context): WifiSyncLog = synchronized(WifiSyncLog::class) { sharedSyncLog ?: WifiSyncLog(context).also { sharedSyncLog = it } }

/** The phone's sync data, over the app's own stores. One change log for the process. */
internal fun phoneSyncStore(context: Context): PhoneSyncStore {
    val app = AppContainer.get(context)
    val log = phoneSyncLog(context)
    // Every account this phone holds, including one signed in now with no data of its own yet: leaving it out let a
    // record for it pass through unapplied and be tombstoned the moment the account first played something
    // (AND-WIFI-02).
    val signedIn = runCatching { YouTubeMusicProvider.shared(context).storageScopeKey() }.getOrNull()
    val stores = WifiSyncStores(context, app.libraryState, app.history, {
        (app.localTransfer.inventory().map { it.key } + listOfNotNull(signedIn)).distinct()
    })
    return PhoneSyncStore(log, stores, WifiSyncStore.get(context).identity().id,
        // What the laptop wrote must reach the lists the screens already hold (AND-WIFI-07).
        onChanged = { LocalCollectionsLive.refreshAll() })
}
