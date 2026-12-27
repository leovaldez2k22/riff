package com.musicglass.desktop.sync

import com.musicglass.data.PrivacyPreferences
import com.musicglass.data.Scopes
import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.data.SyncDataBridge
import com.musicglass.data.SyncLogRepository
import com.musicglass.data.SyncLogRow
import com.musicglass.desktop.CatalogKind
import com.musicglass.desktop.ProviderHomeCard
import com.musicglass.desktop.key
import com.musicglass.desktop.providerArtworkUrl
import com.musicglass.sync.ChangeBatch
import com.musicglass.sync.SyncKind
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.SyncStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal const val SYNC_HISTORY_SETTING_ID = "history"

/** Host-side hooks for non-SQLite synced preferences: speed-dial pins, recent searches, and history privacy. */
internal interface DesktopSyncHostBridge {
    fun extraScopes(): Collection<String> = emptyList()
    fun speedDialPins(): List<ProviderHomeCard> = emptyList()
    /** Applies [card] and returns true only once the host state has committed it (before sync ack). */
    fun applyPin(card: ProviderHomeCard): Boolean = true
    fun removePin(key: String): Boolean = true
    fun recentSearches(scope: String): List<String> = emptyList()
    fun applySearch(scope: String, query: String): Boolean = true
    fun removeSearch(scope: String, queryLower: String): Boolean = true
    fun historyPrivacy(): PrivacyPreferences = PrivacyPreferences()
    fun applyHistoryPrivacy(enabled: Boolean, retentionDays: Int?): Boolean = true
    fun onRecordsApplied(records: List<SyncRecord>) {}
}

/**
 * PLAN.md Task 14.5: desktop's [SyncStore] backed by schema-17 SQLite (`SyncLogRepository` + `SyncDataBridge`)
 * and optional [DesktopSyncHostBridge]. Every record stays scoped per account (`device`, `guest`, or provider
 * digest), never mixed; every local or received change gets a monotonic sequence number so the laptop relays
 * changes across multiple paired phones; deletion markers stay until every paired device has acknowledged them.
 */
internal class DesktopSyncStore(
    private val db: SqliteLibraryRepository,
    private val deviceId: String,
    private val hostBridge: DesktopSyncHostBridge = object : DesktopSyncHostBridge {},
    private val clock: () -> Long = System::currentTimeMillis,
) : SyncStore {
    internal val log = SyncLogRepository(db)
    internal val bridge = SyncDataBridge(db, now = clock)

    /**
     * HOST-01: the SQLite half of the last snapshot. A session sends up to 400 records per batch and each `merge`
     * used to run every history/playlist join again. The snapshot is reused while no write has committed since it
     * was taken (and the account set is unchanged), and [apply] folds the incoming batch into it so the next merge
     * stays incremental. Host-owned records (pins, searches, the setting) are always re-encoded, as they are cheap
     * and live outside SQLite.
     */
    private var sqlSnapshot: LinkedHashMap<Triple<String, String, String>, ByteArray>? = null
    private var sqlSnapshotRevision = -1L
    private var sqlSnapshotScopes: Set<String>? = null

    /** Snapshots desktop's stores and logs any local additions, edits, or removals since the last refresh. */
    @Synchronized
    fun refresh(now: Long = clock()): Int {
        val scopes = bridge.scopesByAccount(hostBridge.extraScopes())
        val snapshot = LinkedHashMap<Triple<String, String, String>, ByteArray>()
        val revision = db.revisions.value
        val cached = sqlSnapshot
        val fresh = cached != null && revision == sqlSnapshotRevision && sqlSnapshotScopes == scopes.keys
        if (fresh) snapshot.putAll(cached!!)
        else {
            snapshot.putAll(bridge.snapshotSql(scopes))
            sqlSnapshot = LinkedHashMap(snapshot)
            sqlSnapshotScopes = HashSet(scopes.keys)
        }
        for ((account, scope) in scopes) {
            if (scope == Scopes.LOCAL) {
                hostBridge.speedDialPins().forEach { card ->
                    encodePin(card)?.let { bytes ->
                        snapshot[Triple(SyncKind.Pin.key, account, card.key())] = bytes
                    }
                }
                val privacy = hostBridge.historyPrivacy()
                snapshot[Triple(SyncKind.Setting.key, account, SYNC_HISTORY_SETTING_ID)] =
                    encodeHistorySetting(privacy.saveHistory, privacy.retentionDays)
            } else {
                hostBridge.recentSearches(scope).forEach { q ->
                    val clean = q.trim().take(160)
                    if (clean.isNotEmpty()) {
                        val json = buildJsonObject {
                            put("t", "search")
                            put("q", clean)
                        }.toString().toByteArray(Charsets.UTF_8)
                        snapshot[Triple(SyncKind.Search.key, account, clean.lowercase())] = json
                    }
                }
            }
        }
        val written = log.refresh(snapshot, scopes.keys, deviceId, now)
        // `log.refresh` commits (and bumps the store revision) even when it wrote nothing; that commit did not change
        // SQL data, so the cached snapshot is still current. Anything else that committed meanwhile invalidates it.
        if (sqlSnapshot != null && db.revisions.value == revision + 1L) sqlSnapshotRevision = revision + 1L
        else sqlSnapshot = null
        return written
    }

    /** Direct local record insertion (useful for tests and synthetic restore flows). */
    @Synchronized
    fun recordChange(record: SyncRecord) {
        log.apply(listOf(record.toRow()))
    }

    /** All active (non-deleted) records in the change log, e.g. for dated backups (Task 14.7). */
    @Synchronized
    fun allActiveRecords(): List<SyncRecord> = log.all(includeDeleted = false).map { it.toRecord() }

    @Synchronized
    override fun changesSince(after: Long, limit: Int): ChangeBatch {
        val (rows, more) = log.changesSince(after, limit)
        return ChangeBatch(
            records = rows.map { it.toRecord() },
            upto = rows.lastOrNull()?.seq ?: after,
            more = more,
        )
    }

    @Synchronized
    override fun current(kind: String, account: String, id: String): SyncRecord? =
        log.current(kind, account, id)?.toRecord()

    /**
     * DESK-SYNC-02: refresh from live SQLite inside the store lock before comparing incoming records, so a newer
     * desktop edit that has not yet been swept into the change log can never be overwritten by an older peer record.
     */
    @Synchronized
    override fun merge(records: List<SyncRecord>): List<SyncRecord> {
        if (records.isEmpty()) return emptyList()
        refresh()
        val winners = records.filter { incoming -> incoming.beats(current(incoming.kind, incoming.account, incoming.id)) }
        if (winners.isNotEmpty()) apply(winners)
        return winners
    }

    @Synchronized
    override fun apply(records: List<SyncRecord>) {
        if (records.isEmpty()) return
        val logged = ArrayList<SyncLogRow>(records.size)
        val sqlDeltas = LinkedHashMap<Triple<String, String, String>, ByteArray?>(records.size)
        val hostOwned = ArrayList<Pair<SyncRecord, String>>()
        val revisionBefore = db.revisions.value
        // DATA-05: all SQLite records of this batch join one outer durable transaction. Inner per-record writes see
        // `transaction`'s reentrancy (`!connection.autoCommit -> action()`) and do not commit separately.
        bridge.durableBatch {
            for (r in records) {
                val scope = bridge.scopeForAccount(r.account)
                if (scope == null) {
                    // Unknown account format: still keep in change log to relay without corrupting local stores.
                    logged += r.toRow()
                    continue
                }
                val kind = SyncKind.of(r.kind)
                // The snapshot is keyed by the canonical account for the scope, the same mapping `snapshotSql` uses.
                // A hidden item's stored key is bounded to 240 characters, so its cache key is bounded the same way.
                val account = bridge.accountForScope(scope)
                val key = Triple(r.kind, account, if (kind == SyncKind.Hidden) r.id.take(240) else r.id)
                // `snapshotSql` holds hidden items only for the device scope and the other kinds only for the account
                // scopes; a delta must match that, or the cache would keep a record a fresh snapshot would not.
                val inSnapshot = sqlSnapshotScopes?.contains(account) == true && when (kind) {
                    SyncKind.Hidden -> scope == Scopes.LOCAL
                    SyncKind.History, SyncKind.Playlist, SyncKind.Saved, SyncKind.NeverPlay -> scope != Scopes.LOCAL
                    else -> false
                }
                if (r.deleted) {
                    if (kind == SyncKind.Playlist || kind == SyncKind.Saved || kind == SyncKind.NeverPlay || kind == SyncKind.Hidden) {
                        bridge.deleteSqlRecord(r.kind, scope, r.id)
                        if (inSnapshot) sqlDeltas[key] = null
                        logged += r.toRow()
                    } else {
                        // Pins, searches and the one setting are host-owned: their bridge can wait on the host actor,
                        // which in turn may need this database, so they are applied after the transaction commits.
                        hostOwned += r to scope
                    }
                } else if (kind == SyncKind.History || kind == SyncKind.Playlist || kind == SyncKind.Saved || kind == SyncKind.NeverPlay || kind == SyncKind.Hidden) {
                    val canonical = bridge.applySqlRecord(r.kind, scope, r.id, r.body)
                    if (canonical != null) {
                        if (inSnapshot) sqlDeltas[key] = canonical
                        logged += SyncRecord(r.kind, r.account, r.id, r.changedAt, r.device, false, canonical).toRow()
                    }
                } else {
                    hostOwned += r to scope
                }
            }
        }
        val revisionAfterSql = db.revisions.value
        for ((r, scope) in hostOwned) {
            if (r.deleted) {
                if (applyDeletion(r, scope)) logged += r.toRow()
            } else {
                val canonical = applyAddition(r, scope)
                if (canonical != null) {
                    logged += SyncRecord(r.kind, r.account, r.id, r.changedAt, r.device, false, canonical).toRow()
                }
            }
        }
        if (logged.isNotEmpty()) log.apply(logged)
        // HOST-01: keep the session's cached SQL state current with this batch. Any write from outside this apply
        // (the host actor's privacy handler, say) makes the expected revision differ and drops the cache instead.
        // 27 December 2026: so does one between the last refresh and this batch, or it would be missed until the next write.
        val expected = revisionAfterSql + if (logged.isNotEmpty()) 1L else 0L
        val cached = sqlSnapshot
        if (cached == null || sqlSnapshotRevision != revisionBefore || revisionAfterSql != revisionBefore + 1L || db.revisions.value != expected) {
            sqlSnapshot = null
            sqlSnapshotRevision = -1L
        } else {
            for ((key, body) in sqlDeltas) {
                if (body == null) cached.remove(key) else cached[key] = body
            }
            sqlSnapshotRevision = expected
        }
        hostBridge.onRecordsApplied(records)
    }

    @Synchronized
    override fun cursor(peer: String): Long = log.cursor(peer)

    @Synchronized
    override fun setCursor(peer: String, upto: Long) = log.setCursor(peer, upto)

    @Synchronized
    override fun pruneDeleted(upto: Long) = log.pruneDeleted(upto)

    @Synchronized
    fun forgetPeer(peer: String) = log.forgetPeer(peer)

    private fun applyAddition(record: SyncRecord, scope: String): ByteArray? = when (SyncKind.of(record.kind)) {
        SyncKind.History, SyncKind.Playlist, SyncKind.Saved, SyncKind.NeverPlay, SyncKind.Hidden ->
            bridge.applySqlRecord(record.kind, scope, record.id, record.body)
        SyncKind.Pin -> if (scope == Scopes.LOCAL) {
            decodePin(record.body)?.let { card ->
                if (hostBridge.applyPin(card)) encodePin(card) else null
            }
        } else null
        SyncKind.Search -> if (scope != Scopes.LOCAL) {
            val q = runCatching {
                Json.parseToJsonElement(String(record.body, Charsets.UTF_8)).jsonObject["q"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()?.trim()?.take(160)?.takeIf(String::isNotBlank)
            q?.let {
                if (hostBridge.applySearch(scope, it)) {
                    buildJsonObject { put("t", "search"); put("q", it) }.toString().toByteArray(Charsets.UTF_8)
                } else null
            }
        } else null
        SyncKind.Setting -> if (scope == Scopes.LOCAL && record.id == SYNC_HISTORY_SETTING_ID) {
            runCatching {
                val obj = Json.parseToJsonElement(String(record.body, Charsets.UTF_8)).jsonObject
                val enabled = obj["on"]?.jsonPrimitive?.booleanOrNull ?: return null
                // C6-03: the phone sends "keep everything" as 0. Dropping it here substituted this laptop's 90-day
                // default, which was then pushed back and pruned both devices' history. A record without `days` is not
                // applied rather than guessed at.
                val days = obj["days"]?.jsonPrimitive?.intOrNull?.coerceAtLeast(0) ?: return null
                if (hostBridge.applyHistoryPrivacy(enabled, days)) encodeHistorySetting(enabled, days) else null
            }.getOrNull()
        } else null
        null -> null
    }

    private fun applyDeletion(record: SyncRecord, scope: String): Boolean = when (SyncKind.of(record.kind)) {
        SyncKind.Playlist, SyncKind.Saved, SyncKind.NeverPlay, SyncKind.Hidden -> {
            bridge.deleteSqlRecord(record.kind, scope, record.id)
            true
        }
        SyncKind.Pin -> if (scope == Scopes.LOCAL) hostBridge.removePin(record.id) else true
        SyncKind.Search -> if (scope != Scopes.LOCAL) hostBridge.removeSearch(scope, record.id) else true
        // History plays and history settings are never deleted by sync.
        SyncKind.History, SyncKind.Setting, null -> true
    }

    private fun SyncRecord.toRow() = SyncLogRow(kind, account, id, 0L, changedAt, device, deleted, body)

    private fun SyncLogRow.toRecord() = SyncRecord(kind, account, id, changedAt, device, deleted, body)

    companion object {
        internal fun encodeHistorySetting(enabled: Boolean, retentionDays: Int): ByteArray =
            buildJsonObject {
                put("on", enabled)
                put("days", retentionDays.coerceAtLeast(0))
            }.toString().toByteArray(Charsets.UTF_8)

        internal fun encodePin(card: ProviderHomeCard): ByteArray? {
            val videoId = card.videoId?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
            val browseId = card.browseId?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,128}")) }
            if (videoId == null && browseId == null) return null
            return buildJsonObject {
                put("t", "pin")
                put("title", card.title.take(180))
                put("subtitle", card.subtitle.take(180))
                put("kind", card.kind.name)
                videoId?.let { put("id", it) }
                browseId?.let { put("browse", it) }
                val art = card.artworkUrl?.substringBefore('?')?.substringBefore('#')
                    ?.takeIf { it.startsWith("https://") && it.length <= 512 }
                    ?: videoId?.let(::providerArtworkUrl)
                art?.let { put("artwork", it) }
                card.artistId?.takeIf { it.isNotBlank() }?.let { put("artistId", it.take(64)) }
                card.albumId?.takeIf { it.isNotBlank() }?.let { put("albumId", it.take(64)) }
                card.album?.takeIf { it.isNotBlank() }?.let { put("album", it.take(180)) }
            }.toString().toByteArray(Charsets.UTF_8)
        }

        internal fun decodePin(body: ByteArray): ProviderHomeCard? = runCatching {
            val o = Json.parseToJsonElement(String(body, Charsets.UTF_8)).jsonObject
            fun str(k: String, max: Int = 180) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty().take(max)
            val videoId = str("id", 32).takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
            val browseId = str("browse", 128).takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,128}")) }
            if (videoId == null && browseId == null) return null
            val kind = CatalogKind.entries.firstOrNull { it.name == str("kind", 32) }
                ?: if (videoId != null) CatalogKind.Song else CatalogKind.Playlist
            ProviderHomeCard(
                title = str("title", 180),
                subtitle = str("subtitle", 180),
                artworkUrl = str("artwork", 512).takeIf { it.startsWith("https://") } ?: videoId?.let(::providerArtworkUrl),
                videoId = videoId,
                browseId = browseId,
                kind = kind,
                artistId = str("artistId", 64).ifBlank { null },
                albumId = str("albumId", 64).ifBlank { null },
                album = str("album", 180),
            )
        }.getOrNull()
    }
}

/** Human-readable sync summary matching the phone's wording (`WifiSyncStores.syncChangeSummary`). */
internal fun desktopSyncChangeSummary(sent: Int, taken: Int, kinds: Collection<String> = emptyList()): String {
    val base = when {
        sent <= 0 && taken <= 0 -> "Up to date"
        sent > 0 && taken > 0 -> "Sent $sent, received $taken"
        sent > 0 -> "Sent $sent"
        else -> "Received $taken"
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
            null -> null
        }
    }
    return if (labels.isEmpty()) base else "$base (${labels.joinToString(", ")})"
}
