package com.musicglass.desktop.sync

import com.musicglass.sync.SYNC_VERSION
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.WString
import com.sun.jna.ptr.LongByReference
import java.io.File

/** Current state of the local-network `_riff._tcp` announcement (PLAN.md Task 14.2). */
internal sealed interface AnnounceState {
    data object Stopped : AnnounceState
    data class Active(val instanceName: String, val port: Int) : AnnounceState
    data class Failed(val reason: String, val connectAddresses: List<String>, val port: Int) : AnnounceState
}

/** Announces `_riff._tcp` on the local network while [SyncListener] is running, and withdraws on [stop]. */
internal interface SyncAnnouncer : AutoCloseable {
    fun start(name: String, id: String, port: Int): Result<String>
    fun stop()
    override fun close() = stop()
}

/** Sanitizes a laptop display name into a valid single DNS-SD label (no dots/control chars, <= 63 UTF-8 bytes). */
internal fun sanitizeMdnsInstanceName(name: String): String {
    val cleaned = buildString {
        for (ch in name.trim()) {
            if (ch == '.' || ch.code < 0x20 || ch.code == 0x7f) append(' ') else append(ch)
        }
    }.replace(Regex("\\s+"), " ").trim().ifEmpty { "Riff PC" }
    val out = StringBuilder()
    var bytes = 0
    for (ch in cleaned) {
        val len = ch.toString().toByteArray(Charsets.UTF_8).size
        if (bytes + len > 63) break
        out.append(ch)
        bytes += len
    }
    return out.toString().trim().ifEmpty { "Riff PC" }
}

/** Formats the fallback Connect-by-address message when Windows mDNS announcement is unavailable. */
internal fun announceFailureFallbackText(addresses: List<String>, port: Int): String {
    val targets = addresses.map { host ->
        if (host.contains(':')) "[$host]:$port" else "$host:$port"
    }
    return if (targets.isEmpty()) {
        "Could not announce this PC on the local network. Connect by address on port $port once on Wi-Fi or Tailscale."
    } else {
        "Could not announce this PC on the local network. Use Connect by address on your phone: ${targets.joinToString(", ")}."
    }
}

/** Windows DNS-SD announcer backed by `DnsServiceRegister` / `DnsServiceDeRegister` in `riff_windows.dll`. */
internal class WindowsSyncAnnouncer(
    private val nativeApi: NativeMdnsApi = JnaMdnsApi,
) : SyncAnnouncer {
    internal interface NativeMdnsApi {
        fun register(instanceName: String, id: String, version: String, displayName: String, port: Int): Result<Long>
        fun unregister(handle: Long): Result<Unit>
        fun activeCount(): Int
    }

    private val lock = Any()
    private var handle: Long = 0L

    override fun start(name: String, id: String, port: Int): Result<String> = synchronized(lock) {
        require(port in 1..65535) { "Invalid port: $port" }
        require(id.isNotBlank() && id.length <= 64) { "Invalid sync id" }
        stopLocked()
        val instanceName = sanitizeMdnsInstanceName(name)
        val displayName = name.trim().take(80).ifEmpty { instanceName }
        nativeApi.register(instanceName, id, SYNC_VERSION.toString(), displayName, port).map { registered ->
            handle = registered
            instanceName
        }
    }

    override fun stop() = synchronized(lock) { stopLocked() }

    private fun stopLocked() {
        val active = handle
        if (active != 0L) {
            handle = 0L
            runCatching { nativeApi.unregister(active) }
        }
    }

    internal object JnaMdnsApi : NativeMdnsApi {
        private interface Api : Library {
            fun rw_mdns_register(
                instanceName: WString,
                id: WString,
                version: WString,
                displayName: WString,
                port: Short,
                out: LongByReference,
            ): Int

            fun rw_mdns_unregister(handle: Long): Int
            fun rw_mdns_count(): Int
        }

        private val api: Api by lazy {
            val dir = System.getProperty("riff.windows.native.dir")
                ?: System.getProperty("riff.native.dir")
                ?: "desktop/build/native"
            Native.load(File(dir, "riff_windows.dll").absolutePath, Api::class.java)
        }

        override fun register(
            instanceName: String,
            id: String,
            version: String,
            displayName: String,
            port: Int,
        ): Result<Long> = runCatching {
            check(com.musicglass.desktop.DesktopOs.isWindows) { "Windows mDNS is unavailable on this operating system" }
            val out = LongByReference()
            val hr = api.rw_mdns_register(
                WString(instanceName),
                WString(id),
                WString(version),
                WString(displayName),
                port.toShort(),
                out,
            )
            check(hr >= 0 && out.value != 0L) { "Windows mDNS registration failed (0x${hr.toUInt().toString(16)})" }
            out.value
        }

        override fun unregister(handle: Long): Result<Unit> = runCatching {
            val hr = api.rw_mdns_unregister(handle)
            check(hr >= 0) { "Windows mDNS deregistration failed (0x${hr.toUInt().toString(16)})" }
        }

        override fun activeCount(): Int = runCatching { api.rw_mdns_count() }.getOrDefault(-1)
    }
}
