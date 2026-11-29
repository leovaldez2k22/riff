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
import kotlinx.serialization.json.JsonObject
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

    /** Snapshots desktop's stores and logs any local additions, edits, or removals since the last refresh. */
    @Synchronized
    fun refresh(now: Long = clock()): Int {
        val scopes = bridge.scopesByAccount(hostBridge.extraScopes())
        val snapshot = LinkedHashMap<Triple<String, String, String>, ByteArray>()
        snapshot.putAll(bridge.snapshotSql(scopes))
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
        return log.refresh(snapshot, scopes.keys, deviceId, now)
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
        for (r in records) {
            val scope = bridge.scopeForAccount(r.account)
            if (scope == null) {
                // Unknown account format: still keep in change log to relay without corrupting local stores.
                logged += r.toRow()
            } else if (r.deleted) {
                if (applyDeletion(r, scope)) logged += r.toRow()
            } else {
                val canonical = applyAddition(r, scope)
                if (canonical != null) {
                    logged += SyncRecord(r.kind, r.account, r.id, r.changedAt, r.device, false, canonical).toRow()
                }
            }
        }
        if (logged.isNotEmpty()) log.apply(logged)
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
