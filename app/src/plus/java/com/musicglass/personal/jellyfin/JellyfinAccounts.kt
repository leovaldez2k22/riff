package com.musicglass.personal.jellyfin

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.KeystoreTokenSeal
import com.musicglass.personal.TokenSeal
import com.musicglass.personal.watch.get
import com.musicglass.personal.watch.list
import com.musicglass.personal.watch.string
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A server the user is signed in to. [token] is null when Android can no longer open it: they sign in again then. */
internal data class JellyfinAccount(val server: JellyfinServer, val userId: String, val user: String, val admin: Boolean, val token: String?) { val key get() = server.id }

/** The servers signed in to, one of which is in use. Tokens are sealed; nothing here leaves the phone in a backup. */
internal class JellyfinAccounts(private val prefs: SharedPreferences, private val seal: TokenSeal) {
    var all by mutableStateOf(read()); private set
    private var chosen by mutableStateOf(prefs.getString(ACTIVE, null))
    /** The one in use. */
    val active: JellyfinAccount? get() = all.firstOrNull { it.key == chosen } ?: all.firstOrNull()
    /** The made-up name this phone has with every server; a server ends the old session when it sees it again. */
    val device: String = prefs.getString(DEVICE, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(DEVICE, it).apply() }
    /** Whether songs from a server may stand in one queue with YouTube Music's. */
    var mixed by mutableStateOf(prefs.getBoolean(MIXED, true)); private set
    fun mix(on: Boolean) { mixed = on; prefs.edit().putBoolean(MIXED, on).apply() }

    /** Keeps the sign-in and uses that server. False when the token could not be sealed: nothing is kept then. */
    fun add(server: JellyfinServer, user: JellyfinUser): Boolean {
        val sealed = seal.seal(user.token) ?: return false
        val now = JellyfinAccount(server, user.id, user.name, user.admin, user.token); val at = all.indexOfFirst { it.key == now.key }
        all = if (at < 0) all + now else all.toMutableList().also { it[at] = now }; write(now.key to sealed); use(now.key); return true
    }
    fun use(key: String) { chosen = key; prefs.edit().putString(ACTIVE, key).apply() }
    fun remove(key: String) { all = all.filterNot { it.key == key }; prefs.edit().remove(TOKEN + key).apply(); write(null); if (chosen == key) { chosen = all.firstOrNull()?.key; prefs.edit().putString(ACTIVE, chosen).apply() } }

    private fun write(sealed: Pair<String, String>?) = prefs.edit().apply { if (sealed != null) putString(TOKEN + sealed.first, sealed.second)
        putString(SERVERS, buildJsonArray { all.forEach { a -> add(buildJsonObject { put("id", a.server.id); put("name", a.server.name); put("url", a.server.url); put("version", a.server.version); put("userId", a.userId); put("user", a.user); put("admin", a.admin) }) } }.toString()) }.apply()
    private fun read(): List<JellyfinAccount> = runCatching { Json.parseToJsonElement(prefs.getString(SERVERS, null) ?: return emptyList()) }.getOrNull().list.mapNotNull { a: JsonElement ->
        val id = a["id"].string ?: return@mapNotNull null; val url = a["url"].string ?: return@mapNotNull null
        JellyfinAccount(JellyfinServer(id, a["name"].string.orEmpty(), url, a["version"].string.orEmpty()), a["userId"].string ?: return@mapNotNull null, a["user"].string.orEmpty(), a["admin"].string == "true", prefs.getString(TOKEN + id, null)?.let(seal::open)) }

    companion object {
        private const val SERVERS = "servers"; private const val ACTIVE = "active"; private const val DEVICE = "device"; private const val MIXED = "mixed_queue"; private const val TOKEN = "token_"
        @Volatile private var shared: JellyfinAccounts? = null
        fun get(context: Context) = shared ?: synchronized(this) { shared ?: JellyfinAccounts(context.applicationContext.getSharedPreferences("jellyfin", Context.MODE_PRIVATE), KeystoreTokenSeal("riff_jellyfin_tokens")).also { shared = it } }
        @Volatile private var addresses: Map<String, String> = emptyMap()
        /** At the app's start: the addresses alone, so a saved queue's covers are known before any token is opened. */
        fun started(context: Context) { val saved = context.applicationContext.getSharedPreferences("jellyfin", Context.MODE_PRIVATE).getString(SERVERS, null) ?: return
            addresses = runCatching { Json.parseToJsonElement(saved) }.getOrNull().list.mapNotNull { (it["id"].string ?: return@mapNotNull null) to (it["url"].string ?: return@mapNotNull null) }.toMap() }
        /** The picture of [id] ("jf:server:item"), upright or the wide one behind it; it needs no sign-in. Null for a server the phone does not know. */
        fun picture(id: String, wide: Boolean): String? = com.musicglass.personal.keep.KeepStore.picture(id, wide) ?: JellyfinId.of(id)?.let { of -> (shared?.all?.firstOrNull { it.key == of.server }?.server?.url ?: addresses[of.server])?.let { "$it/Items/${of.item}/Images/${if (wide) "Backdrop/0?maxWidth=1280" else "Primary?maxWidth=720"}&quality=90" } }
        /** Whether [url] is a picture on a server signed in to. */
        fun owns(url: String): Boolean = "/Items/" in url && (addresses.values.any { url.startsWith("$it/Items/") } || shared?.all.orEmpty().any { url.startsWith(it.server.url + "/Items/") })
        @Volatile private var talks: JellyfinApi? = null
        fun api(context: Context) = talks ?: synchronized(this) { talks ?: JellyfinApi(JellyfinDevice(get(context).device, Build.MODEL.orEmpty(), BuildConfig.VERSION_NAME)).also { talks = it } }
    }
}

/** Asks the Wi-Fi which Jellyfin servers there are, for [ms]; blocks. What answers is only an address to look at: [JellyfinApi.find] then asks it. */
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

/** One answer from the Wi-Fi, or null for anything that is not one. */
internal fun jellyfinAnswer(text: String): JellyfinServer? { val a = runCatching { Json.parseToJsonElement(text) }.getOrNull()
    val url = a["Address"].string?.let { if ("://" in it) jellyfinAddresses(it).firstOrNull() else null } ?: return null
    return JellyfinServer(a["Id"].string?.takeIf { it.isNotBlank() } ?: return null, a["Name"].string?.trim()?.take(80).orEmpty().ifEmpty { url }, url, "") }
