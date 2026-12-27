package com.musicglass.desktop

import com.musicglass.desktop.os.YouTubeAddressProvider
import com.musicglass.desktop.os.YouTubeAddresses
import com.musicglass.desktop.os.ofYouTube
import java.net.InetAddress
import java.net.spi.InetAddressResolver
import java.net.spi.InetAddressResolverProvider
import java.util.ServiceLoader
import java.util.stream.Stream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class YouTubeAddressesTest {
    private val four = InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, 1))
    private val six = InetAddress.getByAddress(ByteArray(16).also { it[0] = 0x20; it[1] = 1; it[15] = 1 })
    private val both = InetAddressResolver.LookupPolicy.of(InetAddressResolver.LookupPolicy.IPV4 or InetAddressResolver.LookupPolicy.IPV6)

    private fun system(vararg found: InetAddress) = object : InetAddressResolver {
        override fun lookupByName(host: String, policy: InetAddressResolver.LookupPolicy): Stream<InetAddress> = found.toList().stream()
        override fun lookupByAddress(address: ByteArray) = "name"
    }

    private fun YouTubeAddresses.ask(host: String) = lookupByName(host, both).toList()

    @Test fun youTubeIsReachedOverIpv6WhereItWorks() {
        val addresses = YouTubeAddresses(system(four, six), opens = { it == six })
        assertEquals(listOf(six, four), addresses.ask("music.youtube.com"))
        assertEquals(listOf(six, four), addresses.ask("rr3---sn-abc.googlevideo.com"))
    }

    @Test fun aNetworkWithoutWorkingIpv6KeepsIpv4() {
        assertEquals(listOf(four, six), YouTubeAddresses(system(six, four), opens = { false }).ask("www.youtube.com"))
        assertEquals(listOf(four), YouTubeAddresses(system(four), opens = { error("nothing to check") }).ask("www.youtube.com"))
        assertEquals(listOf(six), YouTubeAddresses(system(six), opens = { error("nothing to choose") }).ask("www.youtube.com"))
    }

    @Test fun otherNamesAreAnsweredAsBefore() {
        val addresses = YouTubeAddresses(system(four, six), opens = { error("not YouTube") })
        for (host in listOf("localhost", "api.listenbrainz.org", "notyoutube.com", "youtube.com.example.org")) {
            assertFalse(ofYouTube(host), host)
            assertEquals(listOf(four, six), addresses.ask(host), host)
        }
        assertTrue(ofYouTube("YouTube.com."))
    }

    @Test fun theCheckIsRepeatedOnlyAfterAWhile() {
        var at = 0L; var checks = 0; var works = false
        val addresses = YouTubeAddresses(system(four, six), opens = { checks++; works }, now = { at })
        addresses.ask("youtube.com"); addresses.ask("youtube.com")
        assertEquals(1, checks)
        works = true; at += 61_000_000_000
        assertEquals(listOf(six, four), addresses.ask("youtube.com"))
        at += 599_000_000_000; addresses.ask("youtube.com")
        assertEquals(2, checks)
        at += 2_000_000_000; addresses.ask("youtube.com")
        assertEquals(3, checks)
    }

    @Test fun javaFindsTheProvider() {
        assertTrue(ServiceLoader.load(InetAddressResolverProvider::class.java).any { it is YouTubeAddressProvider })
    }
}
