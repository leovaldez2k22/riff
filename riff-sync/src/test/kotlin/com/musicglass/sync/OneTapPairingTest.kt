package com.musicglass.sync

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OneTapPairingTest {

    private fun linkPair(): Pair<FrameLink, FrameLink> {
        lateinit var a: QueuedFrameLink
        lateinit var b: QueuedFrameLink
        a = QueuedFrameLink({ b.deliver(it) }, { a.closed(); b.closed() })
        b = QueuedFrameLink({ a.deliver(it) }, { b.closed(); a.closed() })
        return a to b
    }

    private fun memoryPhones(): PairedPhones = object : PairedPhones {
        private val map = ConcurrentHashMap<String, PairedPeer>()
        override fun find(id: String): PairedPeer? = map[id]
        override fun add(peer: PairedPeer) { map[peer.id] = peer }
    }

    @Test
    fun oneTapPairingMatchesSasCodeAndEstablishesAuthenticatedSession() {
        val phoneMe = SyncIdentity("phone-1", "Pixel")
        val laptopMe = SyncIdentity("laptop-1", "ThinkPad")
        val phones = memoryPhones()
        val laptopSeen = AtomicReference<OneTapRequest?>()
        val phoneSeenCode = AtomicReference<String?>()
        val laptopSync = LaptopSync(laptopMe, PairingWindow(), phones, approveOneTap = { req ->
            laptopSeen.set(req)
            true
        })

        val (phoneLink, laptopLink) = linkPair()
        val serverResult = AtomicReference<PairedPeer?>()
        val previousLocale = Locale.getDefault(Locale.Category.FORMAT)
        val pairedLaptop = try {
            Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag("ar-EG"))
            val server = thread { serverResult.set(laptopSync.serve(laptopLink)) }
            PhoneSync.pairOneTap(phoneLink, phoneMe, onCode = { phoneSeenCode.set(it) })
                .also { server.join(5_000) }
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, previousLocale)
        }

        val req = laptopSeen.get()
        assertNotNull(req)
        assertEquals("Pixel", req!!.phoneName)
        assertEquals(4, req.sasCode.length)
        assertTrue(req.sasCode.all { it in '0'..'9' })
        assertEquals(req.sasCode, phoneSeenCode.get())

        val storedPhone = phones.find("phone-1")
        assertNotNull(storedPhone)
        assertArrayEquals(storedPhone!!.key, pairedLaptop.key)
        assertEquals("ThinkPad", pairedLaptop.name)

        // Immediately verify authenticated hello + ping using the paired key.
        val (p2, l2) = linkPair()
        val t2 = thread { laptopSync.serve(l2) }
        val (channel, _) = PhoneSync.connect(p2, phoneMe, pairedLaptop)
        val rtt = PhoneSync.ping(p2, channel)
        assertTrue(rtt >= 0L)
        p2.close()
        t2.join(5_000)
    }

    @Test
    fun oneTapPairingDeclineRejectsAndDoesNotStorePeer() {
        val phoneMe = SyncIdentity("phone-2", "Rogue Phone")
        val laptopMe = SyncIdentity("laptop-2", "ThinkPad")
        val phones = memoryPhones()
        val laptopSync = LaptopSync(laptopMe, PairingWindow(), phones, approveOneTap = { false })

        val (phoneLink, laptopLink) = linkPair()
        val t = thread { laptopSync.serve(laptopLink) }
        var rejected = false
        try {
            PhoneSync.pairOneTap(phoneLink, phoneMe)
        } catch (_: SyncFailure.NotPairing) {
            rejected = true
        }
        t.join(5_000)
        assertTrue("declining one-tap request must throw NotPairing", rejected)
        assertNull(phones.find("phone-2"))
    }

    @Test
    fun syncPairingQrEncodesLocalEndpointsAndRejectsPublicHosts() {
        val uri = encodeSyncPairingQr("10.5.106.160", 47120, "My Riff PC")
        assertTrue(uri.startsWith("riff-sync://pair?"))
        val parsed = parseSyncPairingQr(uri)
        assertNotNull(parsed)
        assertEquals("10.5.106.160", parsed!!.host)
        assertEquals(47120, parsed.port)
        assertEquals("My Riff PC", parsed.name)

        // Reject public/non-local hosts, wrong schemes, and invalid ports.
        assertNull(parseSyncPairingQr("riff-sync://pair?host=8.8.8.8&port=47120&name=Evil"))
        assertNull(parseSyncPairingQr("https://pair?host=10.5.106.160&port=47120"))
        assertNull(parseSyncPairingQr("riff-sync://pair?host=10.5.106.160&port=99999"))
    }
}
