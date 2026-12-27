package com.musicglass.desktop

import com.musicglass.data.Scopes
import com.musicglass.data.SqliteLibraryRepository
import java.io.File
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.*

/** A server the user is signed in to. [token] is null when Windows can no longer open it: they sign in again then. */
internal data class JellyfinAccount(val server: JellyfinServer, val userId: String, val user: String, val token: String?) {
    val key get() = server.id
    override fun toString() = "JellyfinAccount($key, ${if (token == null) "signed out" else "signed in"})"
}
/** The servers signed in to, one of which is in use, and whether their songs may stand in one queue with the others. */
internal data class JellyfinState(val all: List<JellyfinAccount> = emptyList(), val chosen: String? = null, val mixed: Boolean = true) {
    val active: JellyfinAccount? get() = all.firstOrNull { it.key == chosen } ?: all.firstOrNull()
}

/**
 * Kept in the profile's `jellyfin` folder: names and addresses as they are, the tokens sealed for this Windows user. The
 * sound program reads the same folder. Nothing here is part of a backup or of Wi-Fi sync.
 */
internal class JellyfinServers(private val directory: File) {
    private val file = File(directory, "servers.json")
    private val vault by lazy { DpapiCredentialVault(File(directory, "keys")) }
    private val mutable = MutableStateFlow(JellyfinState()); val state: StateFlow<JellyfinState> = mutable
    /** The made-up name this PC has with every server; a server ends the old session when it sees it again. */
    var device: String = ""; private set
    init { read() }

    /** Keeps the sign-in and uses that server. False when the token could not be sealed: nothing is kept then. */
    @Synchronized fun add(server: JellyfinServer, user: JellyfinUser): Boolean {
        try { vault.store(Scopes.GUEST, kind(server.id), user.token.toByteArray()) } catch (_: Exception) { return false }
        val now = JellyfinAccount(server, user.id, user.name, user.token); val old = state.value
        return try { keep(old.copy(all = if (old.all.any { it.key == now.key }) old.all.map { if (it.key == now.key) now else it } else old.all + now, chosen = now.key)); true }
            catch (_: IOException) { runCatching { vault.delete(Scopes.GUEST, kind(server.id)) }; mutable.value = old; false }
    }
    @Synchronized fun use(key: String) = keep(state.value.copy(chosen = key))
    @Synchronized fun mix(on: Boolean) = keep(state.value.copy(mixed = on))
    @Synchronized fun remove(key: String) { runCatching { vault.delete(Scopes.GUEST, kind(key)) }; val old = state.value; keep(old.copy(all = old.all.filterNot { it.key == key }, chosen = old.chosen.takeIf { it != key })) }

    /** Whether [url] is a picture on a server signed in to. Jellyfin gives pictures to anyone who knows their address. */
    fun owns(url: String): Boolean = "/Items/" in url && state.value.all.any { url.startsWith(it.server.url + "/Items/") }

    private fun keep(next: JellyfinState) {
        mutable.value = next; directory.mkdirs(); val part = File(directory, "${file.name}.tmp")
        part.writeText(buildJsonObject { put("version", 1); put("device", device); next.chosen?.let { put("chosen", it) }; put("mixed", next.mixed)
            put("servers", buildJsonArray { next.all.forEach { a -> add(buildJsonObject { put("id", a.server.id); put("name", a.server.name); put("url", a.server.url); put("version", a.server.version); put("userId", a.userId); put("user", a.user) }) } }) }.toString())
        // The sound program may be reading the file just then; Windows refuses the change for that moment.
        var tries = 0
        while (true) try { Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); return } catch (e: IOException) { if (++tries == 5) throw e; Thread.sleep(40) }
    }
    private fun read() {
        val saved = runCatching { if (file.isFile && file.length() < 256 * 1024) Json.parseToJsonElement(Files.readAllBytes(file.toPath()).toString(Charsets.UTF_8)) else null }.getOrNull()
        device = saved.at("device").said?.takeIf(JellyfinApi.ID::matches) ?: UUID.randomUUID().toString()
        val all = saved.at("servers").all.mapNotNull { a ->
            val id = a.at("id").said?.takeIf(JellyfinApi.ID::matches) ?: return@mapNotNull null; val url = a.at("url").said?.takeIf { jellyfinAddresses(it) == listOf(it) } ?: return@mapNotNull null
            val token = runCatching { vault.load(Scopes.GUEST, kind(id))?.toString(Charsets.UTF_8) }.getOrNull()
            JellyfinAccount(JellyfinServer(id, a.at("name").said.orEmpty(), url, a.at("version").said.orEmpty()), a.at("userId").said?.takeIf(JellyfinApi.ID::matches) ?: return@mapNotNull null, a.at("user").said.orEmpty(), token)
        }
        mutable.value = JellyfinState(all, saved.at("chosen").said, saved.at("mixed").said != "false")
    }
    fun api() = JellyfinApi(JellyfinDevice(device, System.getenv("COMPUTERNAME").orEmpty(), DesktopBuildIdentity.version()?.toString() ?: "0"))

    companion object {
        fun folder(profile: File) = File(profile, "jellyfin")
        /** The vault takes letters only in a name. */
        private fun kind(id: String) = "jellyfin_" + SqliteLibraryRepository.digest("jellyfin:$id").take(30).map { 'a' + it.digitToInt(16) }.joinToString("")
    }
}

/** Asks the network at home which Jellyfin servers there are, for [ms]; blocks. What answers is only an address to look at. */
internal fun jellyfinNearby(ms: Int = 2_000): List<JellyfinServer> = try {
    DatagramSocket().use { socket ->
        socket.broadcast = true; socket.soTimeout = 300; val ask = "Who is JellyfinServer?".toByteArray(); val found = LinkedHashMap<String, JellyfinServer>()
        val all = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast } + InetAddress.getByName("255.255.255.255")
        all.distinct().forEach { to -> try { socket.send(DatagramPacket(ask, ask.size, to, 7359)) } catch (_: IOException) { } }
        val end = System.nanoTime() + ms * 1_000_000L; val room = ByteArray(4096)
        while (System.nanoTime() < end && found.size < 20) try { val got = DatagramPacket(room, room.size); socket.receive(got); jellyfinAnswer(String(got.data, 0, got.length))?.let { found[it.id] = it } } catch (_: SocketTimeoutException) { }
        found.values.toList()
    }
} catch (_: IOException) { emptyList() } // No network: nothing is near.

/** One answer from the network, or null for anything that is not one. */
internal fun jellyfinAnswer(text: String): JellyfinServer? { val a = runCatching { Json.parseToJsonElement(text) }.getOrNull()
    val url = a.at("Address").said?.let { if ("://" in it) jellyfinAddresses(it).firstOrNull() else null } ?: return null
    return JellyfinServer(a.at("Id").said?.takeIf(JellyfinApi.ID::matches) ?: return null, a.at("Name").said?.trim()?.take(80).orEmpty().ifEmpty { url }, url, "") }
