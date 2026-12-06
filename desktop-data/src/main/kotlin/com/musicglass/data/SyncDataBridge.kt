package com.musicglass.data

import java.time.ZoneId
import com.musicglass.sync.SYNC_PLAYLIST_COUNT_FIELD
import com.musicglass.sync.SYNC_PLAYLIST_MAX_BYTES
import com.musicglass.sync.SYNC_PLAYLIST_MAX_SONGS
import com.musicglass.sync.syncPlaylistComplete
import com.musicglass.sync.syncPlaylistFitting
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * PLAN.md Task 14.5: reads and writes desktop SQLite records in the phone's `DataRecord` JSON format so
 * `DesktopSyncStore` stays decoupled from SQLite internals while matching `AndroidBackupImporter` / `DesktopBackupExporter`.
 */
class SyncDataBridge(
    private val store: SqliteLibraryRepository,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val log = SyncLogRepository(store)
    private val videoRegex = Regex("[A-Za-z0-9_-]{11}")
    private val idRegex = Regex("[A-Za-z0-9_-]{1,128}")
    private val eventRegex = Regex("[A-Za-z0-9-]{1,80}")
    private val savedLists = setOf("favorites", "playlist", "recents")

    /**
     * C6-01 / C6-02: records the verified mapping between a signed-in Music account's `stableId` (Android's
     * `s2_<sha256("riff-account-scope:v2:$stableId")>` wire key) and desktop's existing local `account_*` scope
     * without moving or destroying any existing SQLite rows.
     */
    fun registerVerifiedAccount(stableId: String, localScope: String): String {
        val wireAccount = androidWireAccountForStableId(stableId)
        log.registerAccountAlias(wireAccount, localScope, now())
        return wireAccount
    }

    /** Maps a desktop storage scope to the cross-device sync account key (`device`, `guest`, or provider digest). */
    fun accountForScope(scope: String): String = when (scope) {
        Scopes.LOCAL -> ACCOUNT_DEVICE
        Scopes.GUEST -> ACCOUNT_GUEST
        else -> {
            log.wireAccountForScope(scope) ?: run {
                val androidDigest = scope.removePrefix("account_android_")
                    .takeIf { scope.startsWith("account_android_") && it.matches(Regex("[0-9a-f]{64}|[0-9a-f]{32}")) }
                when {
                    androidDigest == null -> scope
                    androidDigest.length == 64 -> "s2_$androidDigest"
                    else -> androidDigest
                }
            }
        }
    }

    /** Maps a cross-device sync account key back to a valid desktop storage scope. */
    fun scopeForAccount(account: String): String? = when {
        account == ACCOUNT_DEVICE -> Scopes.LOCAL
        account == ACCOUNT_GUEST -> Scopes.GUEST
        else -> log.localScopeForWireAccount(account) ?: when {
            account.startsWith("account_") -> runCatching { Scopes.validate(account) }.getOrNull()
            account.matches(Regex("s2_[0-9a-f]{64}|[0-9a-f]{32}")) -> {
                val clean = "account_android_${account.removePrefix("s2_")}"
                runCatching { Scopes.validate(clean) }.getOrNull()
            }
            else -> null
        }
    }

    /** Every desktop scope currently known in the database, indexed by its cross-device account key. */
    fun scopesByAccount(extraScopes: Collection<String> = emptyList()): Map<String, String> {
        val dbScopes = store.query(
            "SELECT scope FROM history_occurrence UNION SELECT scope FROM playlist UNION SELECT scope FROM never_play UNION SELECT scope FROM privacy_preference",
        ) { it.getString(1) }
        val aliases = log.listAccountAliases()
        val all = (listOf(Scopes.LOCAL, Scopes.GUEST) + dbScopes + extraScopes + aliases.values)
            .mapNotNull { runCatching { Scopes.validate(it) }.getOrNull() }
            .distinct()
        val mapped = LinkedHashMap<String, String>()
        for (scope in all) {
            val account = accountForScope(scope)
            // Always prefer a verified registered alias target over any legacy `account_android_*` fallback bucket.
            val aliasTarget = aliases[account]
            if (aliasTarget == null || scope == aliasTarget) {
                mapped[account] = scope
            }
        }
        return mapped
    }

    /** Snapshots every SQLite-backed sync record (`history`, `playlist`, `saved`, `never_play`, `hidden`). */
    fun snapshotSql(scopes: Map<String, String>): Map<Triple<String, String, String>, ByteArray> {
        val out = LinkedHashMap<Triple<String, String, String>, ByteArray>()
        store.withDatabaseRead {
            store.readSnapshot {
                for ((account, scope) in scopes) {
                    if (scope == Scopes.LOCAL) {
                        log.listHidden().forEach { h ->
                            out[Triple("hidden", account, h.key)] = h.payload.toByteArray(Charsets.UTF_8)
                        }
                        continue
                    }
                    // Never-play
                    NeverPlayRepository(store).entries(scope).forEach { e ->
                        val id = (if (e.artist) "artist:" else "song:") + e.key
                        val json = buildJsonObject {
                            put("t", "never_play")
                            put("key", e.key)
                            put("artist", e.artist)
                            put("name", e.name.take(180))
                            put("at", e.at)
                        }.toString()
                        out[Triple("never_play", account, id)] = json.toByteArray(Charsets.UTF_8)
                    }
                    // Saved lists (android-favorites, android-playlist, android-recents)
                    store.forEachRow(
                        "SELECT p.id AS list_id, t.* FROM playlist p " +
                            "JOIN playlist_entry e ON e.scope=p.scope AND e.playlist_id=p.id " +
                            "JOIN track t ON t.scope=e.scope AND t.id=e.track_id " +
                            "WHERE p.scope=? AND p.id IN('android-favorites','android-playlist','android-recents') " +
                            "ORDER BY p.id, e.ordinal, e.entry_id",
                        scope,
                    ) { r ->
                        val list = r.getString("list_id").removePrefix("android-")
                        val rawTrack = r.getString("id")
                        val vid = rawTrack.removePrefix("youtube:")
                        if (rawTrack.startsWith("youtube:") && vid.matches(videoRegex)) {
                            val json = buildJsonObject {
                                put("t", "track")
                                put("id", vid)
                                put("list", list)
                                put("title", r.getString("title").take(180))
                                put("artist", r.getString("artist").take(180))
                                sanitizeArtwork(r.getString("artwork_url"))?.let { put("artwork", it) }
                                if (r.getInt("is_episode") == 1) put("music", false)
                            }.toString()
                            out[Triple("saved", account, "$list:$vid")] = json.toByteArray(Charsets.UTF_8)
                        }
                    }
                    // Riff local playlists
                    for (p in PlaylistRepository(store).list(scope).filter {
                        it.remoteId == null && it.id !in setOf("android-favorites", "android-playlist", "android-recents")
                    }) {
                        if (!p.id.matches(Regex("[A-Za-z0-9-]{1,64}"))) continue
                        val playlists = PlaylistRepository(store)
                        val total = playlists.count(scope, p.id)
                        val songs = playlists.entries(scope, p.id, SYNC_PLAYLIST_MAX_SONGS).mapNotNull { entry ->
                            val t = entry.track
                            val vid = t.id.removePrefix("youtube:")
                            if (!t.id.startsWith("youtube:") || !vid.matches(videoRegex)) return@mapNotNull null
                            buildJsonObject {
                                put("t", "phone_song")
                                put("pid", p.id)
                                put("id", vid)
                                put("title", t.title.take(180))
                                put("artist", t.artist.take(180))
                                t.artistId?.takeIf { it.matches(idRegex) }?.let { put("artistId", it) }
                            }
                        }
                        // A playlist longer than one record can read is sent marked partial, so no device replaces its copy with it.
                        val declared = if (total > SYNC_PLAYLIST_MAX_SONGS) total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else songs.size
                        out[Triple("playlist", account, p.id)] = encodeBoundedPlaylist(p.title.take(300), p.updatedMs.coerceAtLeast(0L), songs, declared)
                    }
                    // Play history
                    store.forEachRow(
                        "SELECT h.*, t.title, t.artist, t.duration_ms, t.artwork_url, t.is_episode " +
                            "FROM history_occurrence h JOIN track t ON t.scope=h.scope AND t.id=h.track_id " +
                            "WHERE h.scope=? ORDER BY h.started_ms DESC, h.occurrence",
                        scope,
                    ) { r ->
                        val rawTrack = r.getString("track_id")
                        val vid = rawTrack.removePrefix("youtube:")
                        val event = r.getString("occurrence")
                        val at = r.getLong("started_ms")
                        if (rawTrack.startsWith("youtube:") && vid.matches(videoRegex) && event.matches(eventRegex) && at > 0L) {
                            val dur = if (r.getInt("estimated") == 1) {
                                (r.getObject("import_duration_ms") as? Number)?.toLong()
                            } else {
                                r.getLong("duration_ms")
                            }
                            val json = buildJsonObject {
                                put("t", "play")
                                put("e", event)
                                put("id", "yt:$vid")
                                put("title", r.getString("title").take(180))
                                put("artist", r.getString("artist").take(180))
                                put("at", at)
                                dur?.takeIf { it in 0..604_800_000L }?.let { put("dur", it) }
                                sanitizeArtwork(r.getString("artwork_url"))?.let { put("artwork", it) }
                                if (r.getInt("is_episode") == 1) put("music", false)
                            }.toString()
                            out[Triple("history", account, event)] = json.toByteArray(Charsets.UTF_8)
                        }
                    }
                }
            }
        }
        return out
    }

    /**
     * DATA-05: one outer durable transaction for a whole incoming batch. Every inner write ([applySqlRecord],
     * [deleteSqlRecord], never-play, playlist, history and Encore rollups) joins it through
     * `SqliteLibraryRepository.transaction`'s reentrancy, so a 400-record batch pays one `synchronous=FULL` commit
     * instead of ~400 (4.04 ms each, 1.6 s).
     * The action must not wait on another thread that reads this database (the host actor's pin/search handlers are
     * applied outside it for that reason).
     */
    fun <T> durableBatch(action: SyncDataBridge.() -> T): T = store.transaction(durable = true) { this@SyncDataBridge.action() }

    /** Writes a single non-deleted SQLite-backed sync record; returns the canonical body bytes as stored, or null if skipped. */
    fun applySqlRecord(kind: String, scope: String, id: String, body: ByteArray): ByteArray? {
        val obj = runCatching { Json.parseToJsonElement(String(body, Charsets.UTF_8)).jsonObject }.getOrNull() ?: return null
        return when (kind) {
            "history" -> applyPlay(scope, obj)
            "saved" -> applySaved(scope, obj)
            "never_play" -> applyNeverPlay(scope, obj)
            "playlist" -> applyPlaylist(scope, id, obj, body.size)
            "hidden" -> applyHidden(id, obj)
            else -> null
        }
    }

    /** Applies a deletion marker for a SQLite-backed sync record. History is append-only and never deleted by sync. */
    fun deleteSqlRecord(kind: String, scope: String, id: String) {
        when (kind) {
            "saved" -> {
                val list = id.substringBefore(':')
                val vid = id.substringAfter(':', "")
                if (list in savedLists && vid.matches(videoRegex)) {
                    val trackId = "youtube:$vid"
                    val entry = SqliteLibraryRepository.digest(trackId)
                    store.transaction(durable = true) {
                        execute(
                            "DELETE FROM playlist_entry WHERE scope=? AND playlist_id=? AND entry_id=?",
                            scope,
                            "android-$list",
                            entry,
                        )
                    }
                }
            }
            "never_play" -> {
                val isArtist = id.startsWith("artist:")
                val key = id.substringAfter(':', "")
                if (key.isNotBlank()) NeverPlayRepository(store).remove(scope, key, isArtist)
            }
            "playlist" -> {
                if (id.matches(Regex("[A-Za-z0-9-]{1,64}"))) {
                    PlaylistRepository(store).delete(scope, id)
                }
            }
            "hidden" -> log.removeHidden(id)
        }
    }

    private fun applyPlay(scope: String, o: JsonObject): ByteArray? {
        val event = o.str("e", 80).takeIf { it.matches(eventRegex) } ?: return null
        val rawId = o.str("id", 64)
        val isLocal = scope == Scopes.LOCAL && rawId.matches(Regex("local:[0-9]{1,19}"))
        val trackId = if (isLocal) "android:$rawId" else {
            val vid = rawId.removePrefix("yt:")
            if (!rawId.startsWith("yt:") || !vid.matches(videoRegex)) return null
            "youtube:$vid"
        }
        val at = o.num("at")?.takeIf { it in 1L..(now() + 86_400_000L) } ?: return null
        if (!store.privacy(scope).saveHistory) return null
        val dur = o.num("dur")?.takeIf { it in 0L..604_800_000L }
        val title = o.str("title", 180)
        val artist = o.str("artist", 180)
        val art = if (isLocal) null else sanitizeArtwork(o.str("artwork", 512))
        val isEpisode = !(o.bool("music") ?: true)
        store.transaction(durable = true) {
            val prior = query(
                "SELECT track_id FROM history_occurrence WHERE scope=? AND occurrence=?",
                scope,
                event,
            ) { it.getString(1) }.singleOrNull()
            if (prior != null) return@transaction
            val retention = privacy(scope).retentionDays
            if (retention > 0 && at < now() - retention * 86_400_000L) return@transaction
            EncoreRollup(this, zone).ensure(scope)
            if (get(scope, trackId) == null) {
                upsert(
                    TrackRecord(
                        scope = scope,
                        id = trackId,
                        title = title,
                        artist = artist,
                        durationMs = dur ?: 0L,
                        sourceKind = if (isLocal) "local" else "youtube",
                        available = !isLocal,
                        artworkUrl = art,
                        isEpisode = isEpisode,
                    ),
                )
            }
            execute(
                "INSERT INTO history_span VALUES(?,?,?,?,?,?,0)",
                scope,
                "wifi-sync:" + SqliteLibraryRepository.digest(event),
                event,
                trackId,
                at,
                0L,
            )
            execute(
                "INSERT INTO history_occurrence(scope,occurrence,track_id,started_ms,updated_ms,listened_ms,completed,estimated,import_duration_ms) VALUES(?,?,?,?,?,?,0,1,?)",
                scope,
                event,
                trackId,
                at,
                at,
                0L,
                dur,
            )
            EncoreRollup(this, zone).add(checkNotNull(get(scope, trackId)), at, 0L, at)
        }
        return buildJsonObject {
            put("t", "play")
            put("e", event)
            put("id", rawId)
            put("title", title)
            put("artist", artist)
            put("at", at)
            dur?.let { put("dur", it) }
            art?.let { put("artwork", it) }
            if (isEpisode) put("music", false)
        }.toString().toByteArray(Charsets.UTF_8)
    }

    private fun applySaved(scope: String, o: JsonObject): ByteArray? {
        val list = o.str("list", 32).takeIf { it in savedLists } ?: return null
        val vid = o.str("id", 32).takeIf { it.matches(videoRegex) } ?: return null
        val trackId = "youtube:$vid"
        val title = o.str("title", 180)
        val artist = o.str("artist", 180)
        val art = sanitizeArtwork(o.str("artwork", 512))
        val isEpisode = !(o.bool("music") ?: true)
        store.transaction(durable = true) {
            if (get(scope, trackId) == null) {
                upsert(
                    TrackRecord(
                        scope = scope,
                        id = trackId,
                        title = title,
                        artist = artist,
                        sourceKind = "youtube",
                        available = true,
                        artworkUrl = art,
                        isEpisode = isEpisode,
                    ),
                )
            }
            val playlistId = "android-$list"
            execute(
                "INSERT INTO playlist VALUES(?,?,?,?,?,NULL) ON CONFLICT(scope,id) DO NOTHING",
                scope,
                playlistId,
                "Imported Android $list",
                "Synced over Wi-Fi; no account synchronization",
                0L,
            )
            val entryId = SqliteLibraryRepository.digest(trackId)
            val ordinal = query(
                "SELECT COALESCE(max(ordinal),-1)+1 FROM playlist_entry WHERE scope=? AND playlist_id=?",
                scope,
                playlistId,
            ) { it.getLong(1) }.single()
            execute(
                "INSERT INTO playlist_entry VALUES(?,?,?,?,?) ON CONFLICT(scope,playlist_id,entry_id) DO NOTHING",
                scope,
                playlistId,
                entryId,
                ordinal,
                trackId,
            )
        }
        return buildJsonObject {
            put("t", "track")
            put("id", vid)
            put("list", list)
            put("title", title)
            put("artist", artist)
            art?.let { put("artwork", it) }
            if (isEpisode) put("music", false)
        }.toString().toByteArray(Charsets.UTF_8)
    }

    private fun applyNeverPlay(scope: String, o: JsonObject): ByteArray? {
        val key = o.str("key", 64).takeIf { it.isNotBlank() } ?: return null
        val artist = o.bool("artist") ?: false
        val name = o.str("name", 180)
        val at = o.num("at") ?: now()
        val entry = NeverPlayEntry(key, artist, name, at)
        val repo = NeverPlayRepository(store)
        repo.remove(scope, key, artist)
        repo.add(scope, entry)
        return buildJsonObject {
            put("t", "never_play")
            put("key", key)
            put("artist", artist)
            put("name", name)
            put("at", at)
        }.toString().toByteArray(Charsets.UTF_8)
    }

    /**
     * Replaces this playlist with the record's songs, only when the record holds all of them: a partial record (an
     * oversized playlist, or a 0.40.0 sender's cut-short one) is refused, so the songs it left out are not deleted here.
     */
    private fun applyPlaylist(scope: String, id: String, o: JsonObject, bodyBytes: Int): ByteArray? {
        if (!id.matches(Regex("[A-Za-z0-9-]{1,64}"))) return null
        val name = o.str("name", 300).ifBlank { return null }
        val at = (o.num("at") ?: now()).coerceAtLeast(0L)
        val rawSongs = runCatching { o["songs"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
        val declared = o[SYNC_PLAYLIST_COUNT_FIELD]?.let { (it as? JsonPrimitive)?.takeUnless { p -> p.isString }?.longOrNull?.coerceIn(-1L, Int.MAX_VALUE.toLong())?.toInt() ?: -1 }
        if (!syncPlaylistComplete(rawSongs.size, declared, bodyBytes)) return null
        val tracks = rawSongs.mapNotNull { el ->
            val s = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val vid = s.str("id", 32).takeIf { it.matches(videoRegex) } ?: return@mapNotNull null
            TrackRecord(
                scope = scope,
                id = "youtube:$vid",
                title = s.str("title", 180),
                artist = s.str("artist", 180),
                sourceKind = "youtube",
                available = true,
                artistId = s.str("artistId", 64).takeIf { it.matches(idRegex) },
            )
        }
        store.transaction(durable = true) {
            execute(
                "INSERT INTO playlist VALUES(?,?,?,?,?,NULL) ON CONFLICT(scope,id) DO UPDATE SET title=excluded.title, updated_ms=excluded.updated_ms WHERE remote_id IS NULL",
                scope,
                id,
                name,
                "",
                at,
            )
            execute("DELETE FROM playlist_entry WHERE scope=? AND playlist_id=?", scope, id)
            tracks.forEachIndexed { index, track ->
                if (get(scope, track.id) == null) upsert(track)
                execute(
                    "INSERT INTO playlist_entry VALUES(?,?,?,?,?)",
                    scope,
                    id,
                    UUID.randomUUID().toString(),
                    index.toLong(),
                    track.id,
                )
            }
        }
        val canonicalSongObjects = tracks.map { t ->
            val vid = t.id.removePrefix("youtube:")
            buildJsonObject {
                put("t", "phone_song")
                put("pid", id)
                put("id", vid)
                put("title", t.title.take(180))
                put("artist", t.artist.take(180))
                t.artistId?.takeIf { it.matches(idRegex) }?.let { put("artistId", it) }
            }
        }
        return encodeBoundedPlaylist(name, at, canonicalSongObjects, canonicalSongObjects.size)
    }

    /**
     * DESK-DATA-02: bounds serialized playlist payloads well below the 1 MiB sync frame limit so a large playlist
     * never overflows `SYNC_MAX_FRAME` and silently kills desktop->phone sync.
     */
    private fun encodeBoundedPlaylist(name: String, at: Long, songs: List<JsonObject>, declared: Int): ByteArray {
        val headerOverhead = buildJsonObject {
            put("name", name)
            put("at", at)
            put(SYNC_PLAYLIST_COUNT_FIELD, declared)
            put("songs", JsonArray(emptyList()))
        }.toString().toByteArray(Charsets.UTF_8).size
        val fitting = syncPlaylistFitting(headerOverhead, songs.asSequence().map { it.toString().toByteArray(Charsets.UTF_8).size + 1 })
        return buildJsonObject {
            put("name", name)
            put("at", at)
            put(SYNC_PLAYLIST_COUNT_FIELD, declared)
            put("songs", buildJsonArray { songs.take(fitting).forEach(::add) })
        }.toString().toByteArray(Charsets.UTF_8)
    }

    private fun applyHidden(id: String, o: JsonObject): ByteArray? {
        val cleanKey = id.take(240).ifBlank { return null }
        val payload = o.toString()
        log.putHidden(cleanKey, payload, now())
        return payload.toByteArray(Charsets.UTF_8)
    }

    private fun JsonObject.str(key: String, max: Int = 180): String =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty().take(max)

    private fun JsonObject.num(key: String): Long? =
        (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

    private fun sanitizeArtwork(url: String?): String? =
        url?.let { address ->
            runCatching {
                java.net.URI(address).takeIf {
                    it.scheme == "https" && it.rawQuery == null && it.rawFragment == null &&
                        it.rawUserInfo == null && it.port == -1 &&
                        it.host?.let { h ->
                            h in setOf("ytimg.com", "ggpht.com", "googleusercontent.com") ||
                                listOf(".ytimg.com", ".ggpht.com", ".googleusercontent.com").any(h::endsWith)
                        } == true &&
                        address.length <= 512
                }?.toString()
            }.getOrNull()
        }

    companion object {
        const val ACCOUNT_DEVICE = "device"
        const val ACCOUNT_GUEST = "guest"
        /** Safe per-playlist payload ceiling below the 1 MiB encrypted sync frame limit. */
        const val MAX_SYNC_PLAYLIST_BYTES: Int = SYNC_PLAYLIST_MAX_BYTES

        /** Matches Android's `AccountSession.providerScope(stableId)` wire account key byte-for-byte. */
        fun androidWireAccountForStableId(stableId: String): String {
            require(stableId.isNotBlank() && stableId.length <= 512) { "Invalid stableId" }
            return "s2_" + SqliteLibraryRepository.digest("riff-account-scope:v2:$stableId")
        }
    }
}
