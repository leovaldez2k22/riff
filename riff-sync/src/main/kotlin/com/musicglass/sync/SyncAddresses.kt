package com.musicglass.sync

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Where a found device may be: a private or link-local address on this network, or Tailscale's range (100.64.0.0/10),
 * so an announcement can never point the phone at the internet. An address the user types is theirs to choose and
 * is not checked against this.
 */
fun isLocalAddress(address: InetAddress): Boolean = when (address) {
    is Inet4Address -> {
        val b = address.address.map { it.toInt() and 0xff }
        address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress || (b[0] == 100 && b[1] in 64..127)
    }
    is Inet6Address -> address.isLinkLocalAddress || address.isLoopbackAddress || (address.address[0].toInt() and 0xfe) == 0xfc
    else -> false
}

/** A typed "host:port" or "host" (the default port then), or null when it cannot be one. IPv6 goes in brackets. */
fun parseTypedAddress(text: String, defaultPort: Int = SYNC_DEFAULT_PORT): Pair<String, Int>? {
    val t = text.trim()
    if (t.isEmpty() || t.any { it.isWhitespace() } || t.contains('/')) return null
    val (host, port) = when {
        t.startsWith("[") -> { val end = t.indexOf(']'); if (end < 0) return null
            t.substring(1, end) to t.substring(end + 1).removePrefix(":").ifEmpty { null } }
        t.count { it == ':' } == 1 -> t.substringBefore(':') to t.substringAfter(':')
        t.count { it == ':' } > 1 -> t to null
        else -> t to null
    }
    val number = port?.let { it.toIntOrNull() ?: return null } ?: defaultPort
    if (host.isEmpty() || number !in 1..65535) return null
    return host to number
}

/** The port the laptop listens on unless it announces another. */
const val SYNC_DEFAULT_PORT = 47_120
