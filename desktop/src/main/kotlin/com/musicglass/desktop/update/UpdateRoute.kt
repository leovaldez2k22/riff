package com.musicglass.desktop

import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

/** PLAN.md Task 11.4: why an update fetch stopped. Every failure is one of these; none becomes a success. */
internal enum class UpdateTransportError {
    BAD_URL, HOST_NOT_ALLOWED, PRIVATE_ADDRESS, ROUTE_CHANGED, TOO_MANY_REDIRECTS, HTTP_STATUS, BAD_ENCODING, PROTOCOL,
    SIZE_LIMIT, SIZE_MISMATCH, HASH_MISMATCH, DISK_FULL, STAGE_CHANGED, TLS, NETWORK, NOT_SIGNED, BAD_SIGNATURE,
    PUBLISHER_MISMATCH, UNAVAILABLE
}

internal class UpdateTransportException(val code: UpdateTransportError, message: String = code.name, cause: Throwable? = null) :
    IOException(message, cause)

/**
 * The update transport's route rules (report F2): HTTPS on 443 (or a configured port) to an allow-listed host, with no
 * credentials, fragment or over-long URL, and only public addresses. [development] is the separate local-testing
 * configuration: it also allows plain HTTP and loopback, never private LAN addresses, and is never the default.
 */
internal class UpdateRoutePolicy(
    hosts: Set<String>,
    val port: Int = 443,
    val development: Boolean = false,
    val maxUrlLength: Int = 2048,
    private val resolver: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
) {
    val hosts: Set<String> = hosts.map { it.lowercase() }.toSet()

    fun checkUri(uri: URI): URI {
        fun bad(why: String): Nothing = throw UpdateTransportException(UpdateTransportError.BAD_URL, why)
        if (uri.toString().length > maxUrlLength) bad("URL too long")
        if (!uri.isAbsolute || uri.isOpaque) bad("not an absolute URL")
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && !(development && scheme == "http")) bad("scheme $scheme")
        if (uri.rawUserInfo != null) bad("credentials in URL")
        if (uri.rawFragment != null) bad("fragment in URL")
        val host = uri.host?.lowercase() ?: bad("no host")
        if (host !in hosts) throw UpdateTransportException(UpdateTransportError.HOST_NOT_ALLOWED, host)
        val effectivePort = if (uri.port == -1) (if (scheme == "https") 443 else 80) else uri.port
        if (effectivePort != port) bad("port $effectivePort")
        return uri
    }

    /** Resolves once; the caller connects to exactly these addresses, so a second lookup cannot rebind the route. */
    fun resolve(host: String): List<InetAddress> {
        val all = try { resolver(host) } catch (error: IOException) {
            throw UpdateTransportException(UpdateTransportError.NETWORK, "cannot resolve $host", error)
        }
        if (all.isEmpty()) throw UpdateTransportException(UpdateTransportError.NETWORK, "no address for $host")
        all.forEach(::checkAddress)
        return all
    }

    fun checkAddress(address: InetAddress) {
        if (!allowed(address)) throw UpdateTransportException(UpdateTransportError.PRIVATE_ADDRESS, address.hostAddress)
    }

    private fun allowed(address: InetAddress): Boolean {
        val bytes = address.address
        // An IPv4-mapped or -compatible IPv6 address is judged as the IPv4 address it carries.
        if (address is Inet6Address && bytes.size == 16 && bytes.take(10).all { it == 0.toByte() } &&
            ((bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()) || (bytes[10] == 0.toByte() && bytes[11] == 0.toByte() && bytes.drop(12).any { it != 0.toByte() })))
            return allowed(InetAddress.getByAddress(bytes.copyOfRange(12, 16)))
        if (address.isLoopbackAddress) return development
        if (address.isAnyLocalAddress || address.isLinkLocalAddress || address.isSiteLocalAddress || address.isMulticastAddress) return false
        if (address is Inet4Address) {
            val a = bytes[0].toInt() and 0xFF; val b = bytes[1].toInt() and 0xFF
            if (a == 0 || a == 10 || a == 127 || a >= 224) return false
            if (a == 100 && b in 64..127) return false // carrier-grade NAT
            if (a == 169 && b == 254) return false
            if (a == 172 && b in 16..31) return false
            if (a == 192 && b == 168) return false
            if (a == 198 && (b == 18 || b == 19)) return false // benchmarking
        } else {
            val first = bytes[0].toInt() and 0xFF
            if (first and 0xFE == 0xFC) return false // unique local fc00::/7
            if (first == 0x20 && (bytes[1].toInt() and 0xFF) == 0x01 && (bytes[2].toInt() and 0xFF) == 0x0D && (bytes[3].toInt() and 0xFF) == 0xB8) return false // documentation
        }
        return true
    }
}
