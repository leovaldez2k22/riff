package com.musicglass.desktop.sync

import com.musicglass.data.SyncDataBridge
import com.musicglass.sync.SyncKind
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.backupsToKeep
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal data class SyncBackupEntry(
    val phoneId: String,
    val date: LocalDate,
    val file: File,
    val bytes: Long,
)

/**
 * PLAN.md Task 14.7: dated backups of each paired phone's synced data in Android schema-1 JSONL format,
 * pruned with `:riff-sync`'s [backupsToKeep] schedule (daily for 7 days, weekly up to 30 days).
 * Restoring converts a chosen dated backup's lines back into [SyncRecord]s stamped now, sent as a normal
 * sync push — never a raw file copy.
 */
internal class SyncBackups(
    private val rootDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dateRegex = Regex("""^\d{4}-\d{2}-\d{2}\.jsonl$""")

    /** Writes today's snapshot for [phoneId] atomically and prunes backups outside [backupsToKeep]. */
    @Synchronized
    fun writeBackup(phoneId: String, records: List<SyncRecord>, date: LocalDate = LocalDate.now()): SyncBackupEntry {
        val dir = phoneDir(phoneId)
        check(dir.mkdirs() || dir.isDirectory) { "Cannot create backup folder for $phoneId" }
        val active = records.filterNot { it.deleted }
        val target = File(dir, "$date.jsonl")
        val tmp = File.createTempFile("backup-", ".tmp", dir)
        var writtenCount = 0
        try {
            tmp.bufferedWriter(Charsets.UTF_8).use { out ->
                fun emit(obj: JsonObject) {
                    out.write(obj.toString())
                    out.write("\n")
                }
                emit(
                    buildJsonObject {
                        put("riff", "local-data")
                        put("schema", 1)
                        put("exported_at", clock())
                        put("app", "Riff Desktop Wi-Fi Sync")
                    },
                )
                val byAccount = active.groupBy { it.account }.toSortedMap(
                    compareBy<String> {
                        when (it) {
                            SyncDataBridge.ACCOUNT_DEVICE -> 0
                            SyncDataBridge.ACCOUNT_GUEST -> 1
                            else -> 2
                        }
                    }.thenBy { it },
                )
                for ((account, accountRecords) in byAccount) {
                    emit(ownerHeader(account))
                    for (rec in accountRecords) {
                        writtenCount += emitRecordLines(rec, ::emit)
                    }
                }
                emit(
                    buildJsonObject {
                        put("t", "end")
                        put("records", writtenCount)
                    },
                )
            }
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            tmp.delete()
        }
        prune(phoneId, date)
        return SyncBackupEntry(phoneId, date, target, target.length())
    }

    /** Deletes dated backups for [phoneId] that fall outside [backupsToKeep] as of [today]. */
    @Synchronized
    fun prune(phoneId: String, today: LocalDate) {
        val existing = listBackups(phoneId)
        if (existing.isEmpty()) return
        val keep = backupsToKeep(existing.map { it.date }, today)
        existing.filter { it.date !in keep }.forEach { it.file.delete() }
    }

    /** Lists available dated backups for [phoneId], newest first. */
    @Synchronized
    fun listBackups(phoneId: String): List<SyncBackupEntry> {
        val dir = phoneDir(phoneId)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles().orEmpty()
            .filter { it.isFile && dateRegex.matches(it.name) }
            .mapNotNull { file ->
                val date = runCatching { LocalDate.parse(file.name.removeSuffix(".jsonl")) }.getOrNull()
                    ?: return@mapNotNull null
                SyncBackupEntry(phoneId, date, file, file.length())
            }
            .sortedByDescending { it.date }
    }

    /** Deletes all stored backups for a forgotten phone. */
    @Synchronized
    fun deletePhoneBackups(phoneId: String) {
        phoneDir(phoneId).deleteRecursively()
    }

    /**
     * Reads a dated backup JSONL file and produces fresh [SyncRecord]s stamped at [nowMs] by [deviceId],
     * so applying them to [DesktopSyncStore] pushes every restored record to the phone via normal sync.
     */
    fun readRestoreRecords(file: File, deviceId: String, nowMs: Long = clock()): List<SyncRecord> {
        require(file.isFile) { "Backup file does not exist" }
        val lines = file.readLines(Charsets.UTF_8).filter(String::isNotBlank)
        require(lines.isNotEmpty()) { "Backup file is empty" }
        val header = Json.parseToJsonElement(lines.first()).jsonObject
        require(header.str("riff") == "local-data" && (header.num("schema") ?: 0L) == 1L) {
            "Not a supported Riff schema-1 backup"
        }
        val out = mutableListOf<SyncRecord>()
        var currentAccount: String? = null
        val playlistMeta = linkedMapOf<Pair<String, String>, Pair<String, Long>>()
        val playlistSongs = linkedMapOf<Pair<String, String>, MutableList<JsonObject>>()
        var historyEnabled: Boolean? = null
        var historyDays: Int? = null
        var sawEnd = false

        for (raw in lines.drop(1)) {
            val obj = Json.parseToJsonElement(raw).jsonObject
            when (val type = obj.str("t")) {
                "end" -> {
                    sawEnd = true
                    break
                }
                "owner" -> {
                    val kind = obj.str("kind")
                    currentAccount = when (kind) {
                        "device" -> SyncDataBridge.ACCOUNT_DEVICE
                        "guest" -> SyncDataBridge.ACCOUNT_GUEST
                        "provider" -> obj.str("id").takeIf(String::isNotBlank)
                        else -> null
                    }
                }
                "play" -> {
                    val acc = currentAccount ?: continue
                    val id = obj.str("e").takeIf(String::isNotBlank) ?: continue
                    out += SyncRecord(SyncKind.History.key, acc, id, nowMs, deviceId, false, obj.toString().toByteArray(Charsets.UTF_8))
                }
                "track" -> {
                    val acc = currentAccount ?: continue
                    val list = obj.str("list").takeIf(String::isNotBlank) ?: continue
                    val vid = obj.str("id").takeIf(String::isNotBlank) ?: continue
                    out += SyncRecord(SyncKind.Saved.key, acc, "$list:$vid", nowMs, deviceId, false, obj.toString().toByteArray(Charsets.UTF_8))
                }
                "never_play" -> {
                    val acc = currentAccount ?: continue
                    val key = obj.str("key").takeIf(String::isNotBlank) ?: continue
                    val artist = obj["artist"]?.jsonPrimitive?.booleanOrNull ?: false
                    val id = (if (artist) "artist:" else "song:") + key
                    out += SyncRecord(SyncKind.NeverPlay.key, acc, id, nowMs, deviceId, false, obj.toString().toByteArray(Charsets.UTF_8))
                }
                "hidden" -> {
                    val acc = currentAccount ?: continue
                    val key = obj.str("key").ifBlank { obj.str("id") }.takeIf(String::isNotBlank) ?: continue
                    out += SyncRecord(SyncKind.Hidden.key, acc, key, nowMs, deviceId, false, obj.toString().toByteArray(Charsets.UTF_8))
                }
                "pin" -> {
                    val acc = currentAccount ?: continue
                    val key = obj.str("id").ifBlank { obj.str("browse") }.takeIf(String::isNotBlank) ?: continue
                    out += SyncRecord(SyncKind.Pin.key, acc, key, nowMs, deviceId, false, obj.toString().toByteArray(Charsets.UTF_8))
                }
                "search" -> {
                    val acc = currentAccount ?: continue
                    val q = obj.str("q").trim().takeIf(String::isNotBlank) ?: continue
                    out += SyncRecord(SyncKind.Search.key, acc, q.lowercase(), nowMs, deviceId, false, obj.toString().toByteArray(Charsets.UTF_8))
                }
                "phone_list" -> {
                    val acc = currentAccount ?: continue
                    val pid = obj.str("pid").takeIf(String::isNotBlank) ?: continue
                    val name = obj.str("name").ifBlank { "Playlist" }
                    val at = obj.num("at") ?: nowMs
                    playlistMeta[acc to pid] = name to at
                }
                "phone_song" -> {
                    val acc = currentAccount ?: continue
                    val pid = obj.str("pid").takeIf(String::isNotBlank) ?: continue
                    playlistSongs.getOrPut(acc to pid) { mutableListOf() }.add(obj)
                }
                "setting" -> {
                    when (obj.str("k")) {
                        "music_collections.history_enabled" -> historyEnabled = obj["v"]?.jsonPrimitive?.booleanOrNull
                        "music_collections.history_retention_days" -> historyDays = obj["v"]?.jsonPrimitive?.intOrNull
                    }
                }
            }
        }
        require(sawEnd) { "Backup file is truncated (missing end marker)" }

        for ((key, meta) in playlistMeta) {
            val (acc, pid) = key
            val (name, at) = meta
            val songs = playlistSongs[key].orEmpty()
            val body = buildJsonObject {
                put("name", name)
                put("at", at)
                put("songs", buildJsonArray { songs.forEach(::add) })
            }.toString().toByteArray(Charsets.UTF_8)
            out += SyncRecord(SyncKind.Playlist.key, acc, pid, nowMs, deviceId, false, body)
        }
        if (historyEnabled != null || historyDays != null) {
            out += SyncRecord(
                SyncKind.Setting.key,
                SyncDataBridge.ACCOUNT_DEVICE,
                SYNC_HISTORY_SETTING_ID,
                nowMs,
                deviceId,
                false,
                DesktopSyncStore.encodeHistorySetting(historyEnabled ?: true, historyDays ?: 90),
            )
        }
        return out
    }

    private fun phoneDir(phoneId: String): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(phoneId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(32)
        return File(rootDir, hash)
    }

    private fun ownerHeader(account: String): JsonObject = buildJsonObject {
        put("t", "owner")
        when (account) {
            SyncDataBridge.ACCOUNT_DEVICE -> put("kind", "device")
            SyncDataBridge.ACCOUNT_GUEST -> put("kind", "guest")
            else -> {
                put("kind", "provider")
                put("id", account)
            }
        }
    }

    private fun emitRecordLines(rec: SyncRecord, emit: (JsonObject) -> Unit): Int {
        val obj = runCatching { Json.parseToJsonElement(String(rec.body, Charsets.UTF_8)).jsonObject }.getOrNull()
            ?: return 0
        return when (SyncKind.of(rec.kind)) {
            SyncKind.Playlist -> {
                val name = obj.str("name").ifBlank { return 0 }
                val at = obj.num("at") ?: rec.changedAt
                emit(buildJsonObject { put("t", "phone_list"); put("pid", rec.id); put("name", name); put("at", at) })
                var count = 1
                val songs = runCatching { obj["songs"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                for (el in songs) {
                    val song = runCatching { el.jsonObject }.getOrNull() ?: continue
                    emit(song)
                    count++
                }
                count
            }
            SyncKind.Setting -> if (rec.id == SYNC_HISTORY_SETTING_ID) {
                var count = 0
                obj["on"]?.jsonPrimitive?.booleanOrNull?.let { on ->
                    emit(buildJsonObject { put("t", "setting"); put("k", "music_collections.history_enabled"); put("v", on) })
                    count++
                }
                obj["days"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }?.let { days ->
                    emit(buildJsonObject { put("t", "setting"); put("k", "music_collections.history_retention_days"); put("v", days) })
                    count++
                }
                count
            } else 0
            SyncKind.History, SyncKind.Saved, SyncKind.NeverPlay, SyncKind.Hidden, SyncKind.Pin, SyncKind.Search -> {
                emit(obj)
                1
            }
            null -> 0
        }
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

    private fun JsonObject.num(key: String): Long? =
        (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
}
