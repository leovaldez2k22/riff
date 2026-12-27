package com.musicglass.desktop.os

import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.spi.InetAddressResolver
import java.net.spi.InetAddressResolverProvider
import java.util.stream.Stream

/** Java finds this through `META-INF/services`, in the window's process and in the audio worker's. */
class YouTubeAddressProvider : InetAddressResolverProvider() {
    override fun get(configuration: Configuration): InetAddressResolver = YouTubeAddresses(configuration.builtinResolver())
    override fun name() = "riff-youtube-addresses"
}

/**
 * Owner, 27 December 2026: signed out, no song played that was not on the PC already. Java goes to a server's IPv4 address
 * first, and many internet providers put a crowd of customers behind one such address; YouTube then answers "Sign in to
 * confirm that you're not a bot". The same request over IPv6 was answered. Browsers and the phone use IPv6 where it
 * works, so Riff does too, for YouTube alone: every other name is answered as Java answers it.
 *
 * Java's HTTP client tries only the first address, so IPv6 comes first only after a connection over it has opened.
 */
internal class YouTubeAddresses(
    private val system: InetAddressResolver,
    private val opens: (InetAddress) -> Boolean = ::opensInTime,
    private val now: () -> Long = System::nanoTime,
) : InetAddressResolver {
    private var checkedAt = 0L
    private var works: Boolean? = null

    override fun lookupByName(host: String, policy: InetAddressResolver.LookupPolicy): Stream<InetAddress> {
        val found = system.lookupByName(host, policy)
        if (!ofYouTube(host)) return found
        val (six, four) = found.toList().partition { it is Inet6Address }
        val sixFirst = six.isNotEmpty() && (four.isEmpty() || sixWorks(six.first()))
        return (if (sixFirst) six + four else four + six).stream()
    }

    override fun lookupByAddress(address: ByteArray): String = system.lookupByAddress(address)

    /** One check at a time; its answer holds for ten minutes, or for one when IPv6 did not work. */
    @Synchronized private fun sixWorks(address: InetAddress): Boolean {
        val known = works
        if (known != null && now() - checkedAt < (if (known) WORKS_NS else FAILS_NS)) return known
        return opens(address).also { works = it; checkedAt = now() }
    }

    private companion object {
        const val WORKS_NS = 600_000_000_000L
        const val FAILS_NS = 60_000_000_000L
    }
}

private val YOUTUBE = listOf("youtube.com", "googlevideo.com", "youtubei.googleapis.com")

internal fun ofYouTube(host: String): Boolean = host.trimEnd('.').lowercase().let { name -> YOUTUBE.any { name == it || name.endsWith(".$it") } }

private fun opensInTime(address: InetAddress): Boolean =
    runCatching { Socket().use { it.connect(InetSocketAddress(address, 443), 1_000) } }.isSuccess
