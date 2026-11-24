package com.musicglass.sync

import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Wi-Fi sync Phase 1: pairing and connecting, both sides of the shared protocol. */
class SyncProtocolTest {
    @Test fun outputCommandsRoundTripInASeparateEnvelope() {
        val commands = listOf(RemoteCommand.RequestHandoff, RemoteCommand.SetVolume(0.65f),
            RemoteCommand.ToggleShuffle, RemoteCommand.CycleRepeat)
        commands.forEach { command ->
            val message = SyncMessage.decode(command.toMessage().encode())
            assertEquals("remote_output", message.type)
            assertEquals(command, RemoteCommand.from(message))
        }
        assertEquals("remote", RemoteCommand.Play.toMessage().type)
        for (badValue in listOf("-1", "1.01", "NaN", "Infinity")) {
            try {
                RemoteCommand.from(SyncMessage.of("remote_output", "do" to "set_volume", "volume" to badValue))
                fail("accepted volume $badValue")
            } catch (_: SyncFailure.BadMessage) {}
        }
    }

    @Test fun nowPlayingReportsModesAndVolumeAndReadsOlderFrames() {
        val playing = NowPlaying("song", "Track", "Artist", "", 120, 300, true, 1000,
            shuffle = true, repeat = HandoffState.REPEAT_ONE, volume = 0.5f)
        val message = SyncMessage.decode(playing.toMessage().encode())
        assertEquals(playing, NowPlaying.from(message))
        val older = SyncMessage(message.type, message.fields - setOf("shuffle", "repeat", "volume"))
        assertEquals(playing.copy(shuffle = false, repeat = HandoffState.REPEAT_OFF, volume = -1f),
            NowPlaying.from(older))
    }

    private val phone = SyncIdentity("phone-1", "Pixel")
    private val laptopId = SyncIdentity("laptop-1", "Desk")

    /** Two ends of an in-memory link. */
    private class Pipe {
        private val toLaptop = LinkedBlockingQueue<ByteArray>(); private val toPhone = LinkedBlockingQueue<ByteArray>()
        @Volatile var closed = false
        private fun end(out: LinkedBlockingQueue<ByteArray>, inbox: LinkedBlockingQueue<ByteArray>) = object : FrameLink {
            override fun send(frame: ByteArray) { if (!closed) out.put(frame) }
            override fun receive(timeoutMs: Long): ByteArray {
                val deadline = System.currentTimeMillis() + timeoutMs
                while (true) {
                    inbox.poll(20, TimeUnit.MILLISECONDS)?.let { return it }
                    if (closed) throw SyncFailure.Closed()
                    if (System.currentTimeMillis() > deadline) throw SyncFailure.Timeout()
                }
            }
            override fun close() { closed = true }
        }
        val phone = end(toLaptop, toPhone); val laptop = end(toPhone, toLaptop)
    }

    private class Phones : PairedPhones {
        val map = ConcurrentHashMap<String, PairedPeer>()
        override fun find(id: String) = map[id]
        override fun add(peer: PairedPeer) { map[peer.id] = peer }
    }

    private fun <T> withLaptop(sync: LaptopSync, run: (FrameLink) -> T): Pair<T?, PairedPeer?> {
        val pipe = Pipe(); var served: PairedPeer? = null
        val server = thread { served = sync.serve(pipe.laptop, 5_000) }
        val result = try { run(pipe.phone) } catch (e: SyncFailure) { pipe.phone.close(); server.join(5_000); throw e }
        pipe.phone.close(); server.join(5_000)
        return result to served
    }

    @Test fun `the group is RFC 3526's 3072-bit safe prime and the blinding elements are in it`() {
        assertEquals(3072, Spake2.p.bitLength())
        assertTrue(Spake2.p.isProbablePrime(40)); assertTrue(Spake2.q.isProbablePrime(40))
        assertTrue(Spake2.isElement(Spake2.g)); assertTrue(Spake2.isElement(Spake2.M)); assertTrue(Spake2.isElement(Spake2.N))
        assertFalse(Spake2.isElement(java.math.BigInteger.ONE)); assertFalse(Spake2.isElement(Spake2.p.subtract(java.math.BigInteger.ONE)))
    }

    @Test fun `pairing with the right code gives both sides the same key, and the code is never sent`() {
        val window = PairingWindow(); val code = window.open(); val phones = Phones()
        val sent = mutableListOf<ByteArray>()
        val (laptop, served) = withLaptop(LaptopSync(laptopId, window, phones)) { link ->
            PhoneSync.pair(object : FrameLink by link { override fun send(frame: ByteArray) { sent += frame; link.send(frame) } }, phone, code)
        }
        assertEquals("laptop-1", laptop!!.id); assertEquals("Desk", laptop.name)
        assertArrayEquals(laptop.key, phones.find("phone-1")!!.key); assertEquals("Pixel", served!!.name)
        assertNull("the window closes once paired", window.code)
        val digits = code.toByteArray()
        assertTrue(sent.none { frame -> frame.toList().windowed(digits.size).any { it == digits.toList() } })
        assertEquals(8, code.length)
    }

    @Test fun `a wrong code is refused on both sides, and after three tries the laptop makes a new code`() {
        val window = PairingWindow(); val code = window.open(); val phones = Phones()
        val wrong = ((code.toLong() + 1) % 100_000_000).toString().padStart(8, '0')
        repeat(3) {
            try { withLaptop(LaptopSync(laptopId, window, phones)) { PhoneSync.pair(it, phone, wrong) }; fail() } catch (_: SyncFailure.WrongCode) {}
        }
        assertTrue(phones.map.isEmpty()); assertEquals(code, window.code)
        try { withLaptop(LaptopSync(laptopId, window, phones)) { PhoneSync.pair(it, phone, code) }; fail() } catch (_: SyncFailure.TooManyTries) {}
        assertNotNull(window.code); assertTrue("a new code", window.code != code)
        assertTrue(phones.map.isEmpty())
    }

    @Test fun `no pairing without a code on the laptop, and none after the window expires`() {
        var now = 0L
        val window = PairingWindow(clock = { now })
        try { withLaptop(LaptopSync(laptopId, window, Phones())) { PhoneSync.pair(it, phone, "12345678") }; fail() } catch (_: SyncFailure.NotPairing) {}
        val code = window.open(); now += 5 * 60_000L + 1
        try { withLaptop(LaptopSync(laptopId, window, Phones())) { PhoneSync.pair(it, phone, code) }; fail() } catch (_: SyncFailure.NotPairing) {}
    }

    @Test fun `a paired phone connects, pings, and its frames cannot be replayed`() {
        val window = PairingWindow(); val code = window.open(); val phones = Phones()
        val (laptop, _) = withLaptop(LaptopSync(laptopId, window, phones)) { PhoneSync.pair(it, phone, code) }
        val (result, served) = withLaptop(LaptopSync(laptopId, window, phones)) { link ->
            val (channel, name) = PhoneSync.connect(link, phone, laptop!!)
            val ms = PhoneSync.ping(link, channel); PhoneSync.ping(link, channel)
            name to ms
        }
        assertEquals("Desk", result!!.first); assertTrue(result.second >= 0); assertEquals("phone-1", served!!.id)
        // Ping still succeeds when the laptop runs a live SyncSession that immediately pushes pending changes.
        val laptopStore = MemorySyncStore().apply { change(SyncRecord("search", "guest", "q1", 10L, "laptop-1", body = "{}".toByteArray())) }
        val liveLaptop = LaptopSync(laptopId, window, phones) { peer, ch, l -> SyncSession(peer.id, ch, l, laptopStore, object : SyncPeerHandler {}).run() }
        val (liveMs, _) = withLaptop(liveLaptop) { link ->
            val (channel, _) = PhoneSync.connect(link, phone, laptop!!)
            PhoneSync.ping(link, channel)
        }
        assertTrue("ping succeeded past pending changes", liveMs!! >= 0)
        // A frame accepted once is refused the second time.
        val a = SecureChannel(ByteArray(32) { 1 }, ByteArray(32) { 2 }, "phone".toByteArray(), "laptop".toByteArray())
        val b = SecureChannel(ByteArray(32) { 2 }, ByteArray(32) { 1 }, "laptop".toByteArray(), "phone".toByteArray())
        val frame = a.seal(SyncMessage.of("ping"))
        assertEquals("ping", b.open(frame).type)
        try { b.open(frame); fail() } catch (_: SyncFailure.NotAuthentic) {}
        val tampered = a.seal(SyncMessage.of("ping")).also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        try { b.open(tampered); fail() } catch (_: SyncFailure.NotAuthentic) {}
    }

    @Test fun `an unknown or forgotten phone is refused, and a phone holding the wrong key cannot connect`() {
        val phones = Phones()
        val stranger = PairedPeer("laptop-1", "Desk", ByteArray(32) { 7 })
        try { withLaptop(LaptopSync(laptopId, PairingWindow(), phones)) { PhoneSync.connect(it, phone, stranger) }; fail() } catch (_: SyncFailure.UnknownDevice) {}
        phones.add(PairedPeer("phone-1", "Pixel", ByteArray(32) { 9 }))
        try { withLaptop(LaptopSync(laptopId, PairingWindow(), phones)) { PhoneSync.connect(it, phone, stranger) }; fail() } catch (_: SyncFailure.NotAuthentic) {}
    }

    @Test fun `a peer of another protocol version is told so plainly`() {
        val window = PairingWindow(); window.open()
        val pipe = Pipe()
        val server = thread { LaptopSync(laptopId, window, Phones()).serve(pipe.laptop, 5_000) }
        pipe.phone.send(SyncMessage.of("hello", "v" to 99, "oldest" to 99, "id" to "phone-1", "nonce" to ByteArray(32)).encode())
        val answer = SyncMessage.decode(pipe.phone.receive(5_000))
        server.join(5_000)
        val failure = SyncFailure.from(answer) as SyncFailure.Version
        assertEquals(SYNC_VERSION, failure.theirs)
    }

    @Test fun `malformed frames are refused, never half read`() {
        for (bad in listOf(ByteArray(0), byteArrayOf(1, 2, 3), SyncMessage.of("x", "a" to "b").encode().dropLast(1).toByteArray(),
            SyncMessage.of("x").encode() + byteArrayOf(0))) {
            try { SyncMessage.decode(bad); fail() } catch (_: SyncFailure.BadMessage) {}
        }
        val round = SyncMessage.decode(SyncMessage.of("t", "a" to "1", "b" to byteArrayOf(0, 1)).encode())
        assertEquals("t", round.type); assertEquals(1, round.int("a")); assertArrayEquals(byteArrayOf(0, 1), round.bytes("b"))
    }

    /**
     * SHARED-SYNC-06: the window is reached by one connection thread per pairing attempt from anywhere on the local
     * network. An unsynchronized counter let more than [PairingWindow]'s three guesses through on one code.
     */
    @Test fun `more guesses than the window allows never get through when they arrive at once`() {
        repeat(40) {
            val window = PairingWindow(tries = 3)
            val first = window.open()
            val start = java.util.concurrent.CountDownLatch(1)
            val granted = java.util.Collections.synchronizedList(mutableListOf<String>())
            val threads = (1..8).map {
                kotlin.concurrent.thread {
                    start.await()
                    try { granted.add(window.attempt()) } catch (_: SyncFailure) { }
                }
            }
            start.countDown(); threads.forEach { it.join(5_000) }
            assertTrue("at most three guesses at one code: ${granted.count { it == first }}", granted.count { it == first } <= 3)
        }
    }

    /**
     * SHARED-SYNC-08: frames are queued before either side is authenticated, so a host on the same network could make
     * the queue grow until the process ran out of memory. Past the cap the link ends instead.
     */
    @Test fun `a flood before the handshake ends the link instead of growing without bound`() {
        var closed = 0
        val link = QueuedFrameLink({ }, { closed++ }, maxQueuedBytes = 1_024)
        repeat(64) { link.deliver(ByteArray(256)) }
        var received = 0
        try {
            while (true) { link.receive(5); received++ }
        } catch (_: SyncFailure.Closed) {
            // The queue was dropped and the reader told to stop.
        } catch (_: SyncFailure.Timeout) {
            fail("the queue never ended after $received frames")
        }
        assertTrue("only what fits was kept, got $received", received in 1..4)
        // A frame delivered afterwards is not queued either.
        link.deliver(ByteArray(16))
        try { link.receive(5); fail("nothing arrives after the drop") } catch (_: SyncFailure.Closed) {}
    }

    @Test fun `bytes leave the queue as they are read, so a long link is not capped cumulatively`() {
        val link = QueuedFrameLink({ }, { }, maxQueuedBytes = 1_024)
        repeat(20) {
            link.deliver(ByteArray(256))
            assertEquals(256, link.receive(5).size)
        }
    }

    @Test fun `found devices must be local, typed addresses parse`() {
        for (local in listOf("192.168.1.20", "10.0.0.5", "172.16.3.4", "169.254.1.1", "100.100.1.1", "fe80::1", "fd12::1", "127.0.0.1"))
            assertTrue(local, isLocalAddress(InetAddress.getByName(local)))
        for (far in listOf("8.8.8.8", "100.128.0.1", "2001:4860::8888")) assertFalse(far, isLocalAddress(InetAddress.getByName(far)))
        assertEquals("192.168.1.20" to SYNC_DEFAULT_PORT, parseTypedAddress(" 192.168.1.20 "))
        assertEquals("desk.tail1234.ts.net" to 5000, parseTypedAddress("desk.tail1234.ts.net:5000"))
        assertEquals("fd12::1" to 6000, parseTypedAddress("[fd12::1]:6000"))
        assertNull(parseTypedAddress("http://x/")); assertNull(parseTypedAddress("a:0")); assertNull(parseTypedAddress("a b"))
    }
}
