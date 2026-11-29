package com.musicglass.data

/**
 * PLAN.md Task 14.5: SQLite persistence for Wi-Fi sync's change log (`sync_change_log`), per-peer cursors
 * (`sync_peer_cursor`), and synced hidden items (`sync_hidden_item`), living in schema 17 of `library.sqlite`.
 */
data class SyncLogRow(
    val kind: String,
    val account: String,
    val id: String,
    val seq: Long,
    val changedAt: Long,
    val device: String,
    val deleted: Boolean,
    val body: ByteArray,
)

data class HiddenItemRow(
    val key: String,
    val payload: String,
    val updatedMs: Long,
)

class SyncLogRepository(private val store: SqliteLibraryRepository) {
    private val columns = "kind, account, id, seq, changed_at, device, deleted, body"

    private fun readRow(rs: java.sql.ResultSet) = SyncLogRow(
        kind = rs.getString(1),
        account = rs.getString(2),
        id = rs.getString(3),
        seq = rs.getLong(4),
        changedAt = rs.getLong(5),
        device = rs.getString(6),
        deleted = rs.getInt(7) != 0,
        body = rs.getBytes(8) ?: ByteArray(0),
    )

    /**
     * C5-01: allocates strictly monotonic sequence numbers from `sync_seq` rather than `MAX(seq) + 1`, so pruning
     * deleted tombstones can never cause sequence reuse below a peer's cursor.
     */
    private fun reserveSeqLocked(count: Int): Long {
        if (count <= 0) return 0L
        val current = store.query("SELECT next FROM sync_seq") { it.getLong(1) }.firstOrNull() ?: 1L
        val maxExisting = store.query("SELECT COALESCE(MAX(seq), 0) FROM sync_change_log") { it.getLong(1) }.single()
        val first = maxOf(current, maxExisting + 1L)
        if (store.query("SELECT count(*) FROM sync_seq") { it.getLong(1) }.single() == 0L) {
            store.execute("INSERT INTO sync_seq(next) VALUES(?)", first + count)
        } else {
            store.execute("UPDATE sync_seq SET next = ?", first + count)
        }
        return first
    }

    private fun putLocked(row: SyncLogRow, seq: Long) {
        store.execute(
            "INSERT INTO sync_change_log(kind, account, id, seq, changed_at, device, deleted, body) VALUES(?,?,?,?,?,?,?,?) " +
                "ON CONFLICT(kind, account, id) DO UPDATE SET seq=excluded.seq, changed_at=excluded.changed_at, " +
                "device=excluded.device, deleted=excluded.deleted, body=excluded.body",
            row.kind,
            row.account,
            row.id,
            seq,
            row.changedAt,
            row.device,
            if (row.deleted) 1 else 0,
            row.body,
        )
    }

    fun changesSince(after: Long, limit: Int): Pair<List<SyncLogRow>, Boolean> {
        require(limit >= 1)
        val rows = store.query(
            "SELECT $columns FROM sync_change_log WHERE seq > ? ORDER BY seq LIMIT ?",
            after,
            limit + 1,
            map = ::readRow,
        )
        return rows.take(limit) to (rows.size > limit)
    }

    fun current(kind: String, account: String, id: String): SyncLogRow? =
        store.query(
            "SELECT $columns FROM sync_change_log WHERE kind=? AND account=? AND id=?",
            kind,
            account,
            id,
            map = ::readRow,
        ).singleOrNull()

    fun all(includeDeleted: Boolean = false): List<SyncLogRow> =
        if (includeDeleted) {
            store.query("SELECT $columns FROM sync_change_log ORDER BY seq", map = ::readRow)
        } else {
            store.query("SELECT $columns FROM sync_change_log WHERE deleted=0 ORDER BY seq", map = ::readRow)
        }

    fun apply(rows: List<SyncLogRow>) {
        if (rows.isEmpty()) return
        store.transaction(durable = true) {
            var seq = reserveSeqLocked(rows.size)
            rows.forEach { putLocked(it, seq++) }
        }
    }

    fun cursor(peer: String): Long =
        store.query("SELECT upto FROM sync_peer_cursor WHERE peer=?", peer) { it.getLong(1) }.singleOrNull() ?: 0L

    fun setCursor(peer: String, upto: Long) {
        store.transaction(durable = true) {
            execute(
                "INSERT INTO sync_peer_cursor(peer, upto) VALUES(?, ?) " +
                    "ON CONFLICT(peer) DO UPDATE SET upto=MAX(upto, excluded.upto)",
                peer,
                upto,
            )
        }
    }

    fun forgetPeer(peer: String) {
        store.transaction(durable = true) {
            execute("DELETE FROM sync_peer_cursor WHERE peer=?", peer)
        }
    }

    fun pruneDeleted(upto: Long) {
        if (upto <= 0L) return
        store.transaction(durable = true) {
            execute("DELETE FROM sync_change_log WHERE deleted=1 AND seq<=?", upto)
        }
    }

    /**
     * Compares [snapshot] (key = Triple(kind, account, id) -> body bytes) with the stored log for [accounts].
     * New/modified records get new sequence numbers; missing records (except append-only `history`) become
     * deletion markers. Accounts outside [accounts] are untouched so relayed phone records are preserved.
     */
    fun refresh(
        snapshot: Map<Triple<String, String, String>, ByteArray>,
        accounts: Set<String>,
        device: String,
        now: Long,
    ): Int = store.transaction(durable = true) {
        val known = HashMap<Triple<String, String, String>, Pair<Boolean, ByteArray>>()
        query("SELECT kind, account, id, deleted, body FROM sync_change_log") { rs ->
            val account = rs.getString(2)
            if (account in accounts) {
                known[Triple(rs.getString(1), account, rs.getString(3))] =
                    (rs.getInt(4) != 0) to (rs.getBytes(5) ?: ByteArray(0))
            }
        }
        val toWrite = ArrayList<SyncLogRow>()
        for ((key, body) in snapshot) {
            val existing = known[key]
            if (existing == null || existing.first || !existing.second.contentEquals(body)) {
                toWrite += SyncLogRow(key.first, key.second, key.third, 0L, now, device, false, body)
            }
        }
        for ((key, existing) in known) {
            if (!existing.first && key !in snapshot && key.first != "history") {
                toWrite += SyncLogRow(key.first, key.second, key.third, 0L, now, device, true, ByteArray(0))
            }
        }
        if (toWrite.isNotEmpty()) {
            var seq = reserveSeqLocked(toWrite.size)
            toWrite.forEach { putLocked(it, seq++) }
        }
        toWrite.size
    }

    fun listHidden(): List<HiddenItemRow> =
        store.query("SELECT key, payload, updated_ms FROM sync_hidden_item ORDER BY updated_ms DESC, key") {
            HiddenItemRow(it.getString(1), it.getString(2), it.getLong(3))
        }

    fun putHidden(key: String, payload: String, now: Long) {
        require(key.isNotBlank() && key.length <= 240 && payload.length <= 16_384)
        store.transaction(durable = true) {
            execute(
                "INSERT INTO sync_hidden_item(key, payload, updated_ms) VALUES(?,?,?) " +
                    "ON CONFLICT(key) DO UPDATE SET payload=excluded.payload, updated_ms=excluded.updated_ms",
                key,
                payload,
                now,
            )
        }
    }

    fun removeHidden(key: String) {
        store.transaction(durable = true) {
            execute("DELETE FROM sync_hidden_item WHERE key=?", key)
        }
    }

    /**
     * C6-01 / C6-02: non-destructive mapping between Android's wire account key (`s2_<sha256>`) and desktop's
     * existing verified local Music scope (`account_<sha256>`), preserving all pre-existing desktop SQLite rows.
     */
    fun registerAccountAlias(wireAccount: String, localScope: String, now: Long) {
        require(wireAccount.matches(Regex("s2_[0-9a-f]{64}"))) { "Invalid wire account key" }
        Scopes.validate(localScope)
        require(localScope.startsWith("account_")) { "Alias target must be a provider account scope" }
        store.transaction(durable = true) {
            execute("DELETE FROM sync_account_alias WHERE local_scope=? AND wire_account!=?", localScope, wireAccount)
            execute(
                "INSERT INTO sync_account_alias(wire_account, local_scope, updated_ms) VALUES(?,?,?) " +
                    "ON CONFLICT(wire_account) DO UPDATE SET local_scope=excluded.local_scope, updated_ms=excluded.updated_ms",
                wireAccount,
                localScope,
                now,
            )
        }
    }

    fun wireAccountForScope(localScope: String): String? =
        store.query("SELECT wire_account FROM sync_account_alias WHERE local_scope=?", localScope) { it.getString(1) }
            .singleOrNull()

    fun localScopeForWireAccount(wireAccount: String): String? =
        store.query("SELECT local_scope FROM sync_account_alias WHERE wire_account=?", wireAccount) { it.getString(1) }
            .singleOrNull()

    fun listAccountAliases(): Map<String, String> =
        store.query("SELECT wire_account, local_scope FROM sync_account_alias") { it.getString(1) to it.getString(2) }
            .toMap()
}
