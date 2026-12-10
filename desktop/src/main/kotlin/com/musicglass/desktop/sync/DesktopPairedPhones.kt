package com.musicglass.desktop.sync

import com.musicglass.data.Scopes
import com.musicglass.desktop.DpapiCredentialVault
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PairedPhones
import com.musicglass.sync.SyncIdentity
import java.io.File
import java.net.InetAddress
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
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

/** Metadata for one paired phone (non-secret; its 32-byte SPAKE2 key lives only in the DPAPI vault). */
internal data class PairedPhoneRecord(
    val id: String,
    val name: String,
    val pairedAt: Long,
    val connectedAt: Long = 0L,
    val syncedAt: Long = 0L,
    val syncEnabled: Boolean = true,
    val lastSent: Int = 0,
    val lastTaken: Int = 0,
    val lastSummary: String = "",
    val lastError: String = "",
)

/** Abstraction over Windows DPAPI key sealing so tests can also inject failure cases alongside real DPAPI tests. */
internal interface SyncKeySeal {
    fun store(phoneId: String, key: ByteArray)
    fun load(phoneId: String): ByteArray?
    fun delete(phoneId: String)
}

/**
 * Seals each paired phone's 32-byte SPAKE2 key with current-user Windows DPAPI using [DpapiCredentialVault]
 * and an explicit per-phone entropy domain. Keys never appear in clear text on disk.
 */
internal class DpapiSyncKeySeal(directory: File) : SyncKeySeal {
    private val vault = DpapiCredentialVault(directory)

    override fun store(phoneId: String, key: ByteArray) {
        require(key.size == 32) { "Pairing key must be 32 bytes" }
        vault.store(Scopes.LOCAL, keyKind(phoneId), key)
    }

    override fun load(phoneId: String): ByteArray? =
        runCatching { vault.load(Scopes.LOCAL, keyKind(phoneId)) }
            .getOrNull()
            ?.takeIf { it.size == 32 }

    override fun delete(phoneId: String) {
        runCatching { vault.delete(Scopes.LOCAL, keyKind(phoneId)) }
    }

    companion object {
        /**
         * Encodes the first 16 bytes of SHA-256([phoneId]) into 32 lowercase letters `'a'..'p'`, prefixed with
         * `"sync_"` (37 chars), matching [DpapiCredentialVault]'s `[a-z_]{1,40}` kind contract.
         */
        internal fun keyKind(phoneId: String): String {
            val hash = MessageDigest.getInstance("SHA-256").digest("riff-sync-key:v1:$phoneId".toByteArray(Charsets.UTF_8))
            val chars = CharArray(32)
            for (i in 0 until 16) {
                val b = hash[i].toInt() and 0xFF
                chars[i * 2] = ('a'.code + (b ushr 4)).toChar()
                chars[i * 2 + 1] = ('a'.code + (b and 0x0F)).toChar()
            }
            return "sync_" + String(chars)
        }
    }
}

internal fun defaultLaptopDisplayName(): String {
    val env = System.getenv("COMPUTERNAME")?.trim().orEmpty()
    // Owner, 11 December 2026 (start-up time): the host name is a name lookup (0.1 s or more on the UI thread at
    // start-up); it is only needed when Windows gives no computer name.
    val raw = env.ifBlank { runCatching { InetAddress.getLocalHost().hostName?.trim().orEmpty() }.getOrDefault("") }.ifBlank { "Riff PC" }
    return raw.filterNot(Char::isISOControl).trim().take(80).ifBlank { "Riff PC" }
}

/**
 * PLAN.md Tasks 14.3–14.4: persistent desktop store for this PC's stable [SyncIdentity], Wi-Fi sync preferences,
 * and paired phones. Implements `:riff-sync`'s [PairedPhones]. Every 32-byte pairing key is sealed only through
 * Windows DPAPI; [STATE_FILE] holds non-secret metadata only.
 */
internal class DesktopPairedPhones(
    private val directory: File,
    private val seal: SyncKeySeal = DpapiSyncKeySeal(File(directory, "keys")),
    private val deviceName: () -> String = ::defaultLaptopDisplayName,
    private val clock: () -> Long = System::currentTimeMillis,
) : PairedPhones {
    private val lock = Any()
    private val stateFile = File(directory, STATE_FILE)
    private val mutableChanges = MutableStateFlow(0)
    val changes: StateFlow<Int> = mutableChanges

    private var state: StoredSyncState = loadState()

    init {
        check(directory.mkdirs() || directory.isDirectory) { "Cannot create wifi-sync directory" }
    }

    /** Stable random device id created once per install, paired with this PC's current display name. */
    fun identity(): SyncIdentity = synchronized(lock) {
        val id = state.identityId?.takeIf { it.isNotBlank() && it.length <= 64 } ?: SyncIdentity.newId().also { created ->
            state = state.copy(identityId = created)
            saveStateLocked()
        }
        SyncIdentity(id, deviceName().take(80).ifBlank { "Riff PC" })
    }

    fun isEnabled(): Boolean = synchronized(lock) { state.enabled }

    fun setEnabled(enabled: Boolean) = synchronized(lock) {
        if (state.enabled == enabled) return
        state = state.copy(enabled = enabled)
        saveStateLocked()
    }

    fun firewallNoticeSeen(): Boolean = synchronized(lock) { state.firewallNoticeSeen }

    fun markFirewallNoticeSeen() = synchronized(lock) {
        if (state.firewallNoticeSeen) return
        state = state.copy(firewallNoticeSeen = true)
        saveStateLocked()
    }

    /** PLAN.md Task 14.12 (D39): inactive touch-remote switch, off by default and not shown in 0.40.0 Settings. */
    fun isTouchRemoteEnabled(): Boolean = synchronized(lock) { state.touchRemoteEnabled }

    fun setTouchRemoteEnabled(enabled: Boolean) = synchronized(lock) {
        if (state.touchRemoteEnabled == enabled) return
        state = state.copy(touchRemoteEnabled = enabled)
        saveStateLocked()
    }

    fun list(): List<PairedPhoneRecord> = synchronized(lock) { state.phones.toList() }

    fun canSync(id: String): Boolean = synchronized(lock) {
        state.enabled && state.phones.firstOrNull { it.id == id }?.syncEnabled == true
    }

    override fun find(id: String): PairedPeer? = synchronized(lock) {
        val record = state.phones.firstOrNull { it.id == id } ?: return null
        val key = seal.load(id) ?: return null
        PairedPeer(record.id, record.name, key)
    }

    override fun add(peer: PairedPeer) = synchronized(lock) {
        require(peer.key.size == 32) { "Pairing key must be 32 bytes" }
        seal.store(peer.id, peer.key)
        val now = clock()
        val cleanName = peer.name.filterNot(Char::isISOControl).trim().take(80).ifBlank { "Phone" }
        val existing = state.phones.firstOrNull { it.id == peer.id }
        val updated = PairedPhoneRecord(
            id = peer.id,
            name = cleanName,
            pairedAt = now,
            connectedAt = now,
            syncedAt = existing?.syncedAt ?: 0L,
            syncEnabled = existing?.syncEnabled ?: true,
        )
        state = state.copy(phones = state.phones.filterNot { it.id == peer.id } + updated)
        saveStateLocked()
    }

    fun forget(id: String): Boolean = synchronized(lock) {
        val existed = state.phones.any { it.id == id }
        seal.delete(id)
        if (!existed) return false
        state = state.copy(phones = state.phones.filterNot { it.id == id })
        saveStateLocked()
        true
    }

    fun recordConnected(id: String, name: String? = null) = synchronized(lock) {
        val now = clock()
        updatePhoneLocked(id) { phone ->
            val clean = name?.filterNot(Char::isISOControl)?.trim()?.take(80)?.takeIf(String::isNotBlank)
            phone.copy(name = clean ?: phone.name, connectedAt = now, lastError = "")
        }
    }

    fun recordSynced(id: String, sent: Int, taken: Int, summary: String) = synchronized(lock) {
        val now = clock()
        updatePhoneLocked(id) { phone ->
            phone.copy(
                syncedAt = now,
                lastSent = sent,
                lastTaken = taken,
                lastSummary = summary.take(200),
                lastError = "",
            )
        }
    }

    fun recordError(id: String, error: String) = synchronized(lock) {
        updatePhoneLocked(id) { it.copy(lastError = error.take(240)) }
    }

    fun setPhoneSyncEnabled(id: String, enabled: Boolean) = synchronized(lock) {
        updatePhoneLocked(id) { it.copy(syncEnabled = enabled) }
    }

    private fun updatePhoneLocked(id: String, transform: (PairedPhoneRecord) -> PairedPhoneRecord) {
        if (state.phones.none { it.id == id }) return
        state = state.copy(phones = state.phones.map { if (it.id == id) transform(it) else it })
        saveStateLocked()
    }

    private fun loadState(): StoredSyncState {
        if (!stateFile.isFile) return StoredSyncState()
        val root = runCatching { Json.parseToJsonElement(stateFile.readText(Charsets.UTF_8)).jsonObject }.getOrNull()
            ?: return StoredSyncState()
        fun prim(obj: JsonObject, key: String): JsonPrimitive? = runCatching { obj[key]?.jsonPrimitive }.getOrNull()
        val phones = runCatching { root["phones"]?.jsonArray }.getOrNull().orEmpty().mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = prim(obj, "id")?.contentOrNull?.takeIf { it.isNotBlank() && it.length <= 64 } ?: return@mapNotNull null
            val name = prim(obj, "name")?.contentOrNull?.take(80)?.ifBlank { "Phone" } ?: "Phone"
            PairedPhoneRecord(
                id = id,
                name = name,
                pairedAt = prim(obj, "pairedAt")?.longOrNull ?: 0L,
                connectedAt = prim(obj, "connectedAt")?.longOrNull ?: 0L,
                syncedAt = prim(obj, "syncedAt")?.longOrNull ?: 0L,
                syncEnabled = prim(obj, "syncEnabled")?.booleanOrNull ?: true,
                lastSent = prim(obj, "lastSent")?.intOrNull ?: 0,
                lastTaken = prim(obj, "lastTaken")?.intOrNull ?: 0,
                lastSummary = prim(obj, "lastSummary")?.contentOrNull?.take(200).orEmpty(),
                lastError = prim(obj, "lastError")?.contentOrNull?.take(240).orEmpty(),
            )
        }
        return StoredSyncState(
            identityId = prim(root, "identityId")?.contentOrNull?.takeIf { it.isNotBlank() && it.length <= 64 },
            enabled = prim(root, "enabled")?.booleanOrNull ?: true,
            firewallNoticeSeen = prim(root, "firewallNoticeSeen")?.booleanOrNull ?: false,
            touchRemoteEnabled = prim(root, "touchRemoteEnabled")?.booleanOrNull ?: false,
            phones = phones,
        )
    }

    private fun saveStateLocked() {
        check(directory.mkdirs() || directory.isDirectory)
        val payload = buildJsonObject {
            put("version", 1)
            state.identityId?.let { put("identityId", it) }
            put("enabled", state.enabled)
            put("firewallNoticeSeen", state.firewallNoticeSeen)
            put("touchRemoteEnabled", state.touchRemoteEnabled)
            put(
                "phones",
                buildJsonArray {
                    state.phones.forEach { phone ->
                        add(
                            buildJsonObject {
                                put("id", phone.id)
                                put("name", phone.name)
                                put("pairedAt", phone.pairedAt)
                                put("connectedAt", phone.connectedAt)
                                put("syncedAt", phone.syncedAt)
                                put("syncEnabled", phone.syncEnabled)
                                put("lastSent", phone.lastSent)
                                put("lastTaken", phone.lastTaken)
                                put("lastSummary", phone.lastSummary)
                                put("lastError", phone.lastError)
                            },
                        )
                    }
                },
            )
        }.toString() + "\n"
        val tmp = File.createTempFile("wifi-sync-", ".tmp", directory)
        try {
            tmp.writeText(payload, Charsets.UTF_8)
            try {
                Files.move(tmp.toPath(), stateFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), stateFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            tmp.delete()
        }
        mutableChanges.update { it + 1 }
    }

    private data class StoredSyncState(
        val identityId: String? = null,
        val enabled: Boolean = true,
        val firewallNoticeSeen: Boolean = false,
        val touchRemoteEnabled: Boolean = false,
        val phones: List<PairedPhoneRecord> = emptyList(),
    )

    companion object {
        const val STATE_FILE = "wifi-sync.json"
    }
}
