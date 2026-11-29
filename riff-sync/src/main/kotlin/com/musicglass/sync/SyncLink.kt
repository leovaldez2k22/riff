package com.musicglass.sync

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * One connection's frames, in order, whatever carries them (a WebSocket on both apps, a queue in tests). [receive]
 * throws [SyncFailure.Timeout] or [SyncFailure.Closed].
 */
interface FrameLink {
    fun send(frame: ByteArray)
    fun receive(timeoutMs: Long): ByteArray
    fun close()
}

/**
 * How many bytes of received frames may wait for the session to read them. Before the handshake finishes the other
 * side is not authenticated, so a host on the same network can send as fast as it likes; without a bound the queue
 * grew until the phone or laptop ran out of memory.
 */
const val SYNC_MAX_QUEUED_BYTES = 8 shl 20

/**
 * A [FrameLink] fed from another thread (a WebSocket listener): [deliver] each frame, [closed] once. Frames beyond
 * [maxQueuedBytes] are not queued: the link closes instead, which ends the session with [SyncFailure.Closed].
 */
open class QueuedFrameLink(private val sender: (ByteArray) -> Unit, private val closer: () -> Unit,
    private val maxQueuedBytes: Long = SYNC_MAX_QUEUED_BYTES.toLong()) : FrameLink {
    private val frames = LinkedBlockingQueue<Any>()
    private val queuedBytes = java.util.concurrent.atomic.AtomicLong()
    @Volatile private var dropped = false
    private object End
    fun deliver(frame: ByteArray) {
        if (dropped) return
        if (queuedBytes.addAndGet(frame.size.toLong()) > maxQueuedBytes) {
            // Stop accepting, and let the reader finish what already arrived before the link ends.
            dropped = true
            frames.put(End)
            return
        }
        frames.put(frame)
    }
    fun closed() { frames.put(End) }
    override fun send(frame: ByteArray) = sender(frame)
    override fun receive(timeoutMs: Long): ByteArray = when (val next = frames.poll(timeoutMs, TimeUnit.MILLISECONDS)) {
        null -> throw SyncFailure.Timeout()
        End -> { frames.put(End); throw SyncFailure.Closed() }
        else -> (next as ByteArray).also { queuedBytes.addAndGet(-it.size.toLong()) }
    }
    override fun close() = closer()
}

/** How long one side waits for the other's next handshake message. SPAKE2's modular powers take well under a second. */
const val SYNC_STEP_TIMEOUT_MS = 15_000L

/** The phone's runs over a link it opened. Blocking: call on a background thread. */
object PhoneSync {
    /** Pairs with the laptop showing [code]. */
    fun pair(link: FrameLink, me: SyncIdentity, code: String, timeoutMs: Long = SYNC_STEP_TIMEOUT_MS): PairedPeer = guarded(link) {
        val pairing = PhonePairing(me, code)
        link.send(pairing.start().encode())
        val confirm = try { pairing.onReply(SyncMessage.decode(link.receive(timeoutMs))) }
            catch (wrong: SyncFailure.WrongCode) { runCatching { link.send(wrong.toMessage().encode()) }; throw wrong }
        link.send(confirm.encode())
        pairing.onDone(SyncMessage.decode(link.receive(timeoutMs)))
    }

    /** Pairs with the laptop via One-Tap approval: emits the 4-digit SAS code via [onCode] and waits for Allow on PC. */
    fun pairOneTap(
        link: FrameLink,
        me: SyncIdentity,
        onCode: (String) -> Unit = {},
        timeoutMs: Long = SYNC_STEP_TIMEOUT_MS,
        approvalTimeoutMs: Long = 65_000L,
    ): PairedPeer = guarded(link) {
        val pairing = PhoneOneTapPairing(me)
        link.send(pairing.start().encode())
        val (sasCode, confirm) = pairing.onOffer(SyncMessage.decode(link.receive(timeoutMs)))
        onCode(sasCode)
        link.send(confirm.encode())
        pairing.onDone(SyncMessage.decode(link.receive(approvalTimeoutMs)))
    }

    /** Opens an authenticated, encrypted link to a paired laptop; the laptop's current name comes with it. */
    fun connect(link: FrameLink, me: SyncIdentity, laptop: PairedPeer, timeoutMs: Long = SYNC_STEP_TIMEOUT_MS): Pair<SecureChannel, String> = guarded(link) {
        val hello = PhoneHello(me, laptop)
        link.send(hello.start().encode())
        link.send(hello.onReply(SyncMessage.decode(link.receive(timeoutMs))).encode())
        val frame = link.receive(timeoutMs)
        // An error arrives in the clear: the laptop could not check the proof.
        runCatching { SyncMessage.decode(frame) }.getOrNull()?.takeIf { it.type == "error" }?.let { throw SyncFailure.from(it) }
        val channel = hello.onReady(frame)
        channel to laptop.name
    }

    /** One round trip on an open link, in milliseconds: the connection test's link speed. */
    fun ping(link: FrameLink, channel: SecureChannel, timeoutMs: Long = SYNC_STEP_TIMEOUT_MS, clock: () -> Long = System::nanoTime): Long {
        val started = clock()
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        link.send(channel.seal(SyncMessage.of("ping", "at" to started)))
        while (true) {
            val leftMs = ((deadline - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L)
            val reply = channel.open(link.receive(leftMs))
            when (reply.type) {
                "pong" -> return (clock() - started) / 1_000_000
                "error" -> throw SyncFailure.from(reply)
                // A live SyncSession may push "changes" or "now_playing" right after the handshake before answering our ping.
                else -> if (System.nanoTime() >= deadline) throw SyncFailure.Timeout()
            }
        }
    }

    private inline fun <T> guarded(link: FrameLink, block: () -> T): T = try { block() } catch (e: SyncFailure) { link.close(); throw e }
}

/** What the laptop keeps about paired phones. The desktop app backs it with DPAPI; tests with a map. */
interface PairedPhones {
    fun find(id: String): PairedPeer?
    fun add(peer: PairedPeer)
}

/**
 * The laptop's handling of one incoming link: a phone pairing (only while [window] shows a code) or a paired phone
 * connecting. A failure is told to the phone as an `error` and the link closed. After the handshake, [session] runs
 * with the open channel; the default answers pings until the link closes (Phase 1 has nothing else to say).
 */
class LaptopSync(private val me: SyncIdentity, private val window: PairingWindow, private val phones: PairedPhones,
    private val approveOneTap: ((OneTapRequest) -> Boolean)? = null,
    private val session: (PairedPeer, SecureChannel, FrameLink) -> Unit = ::answerPings) {

    constructor(me: SyncIdentity, window: PairingWindow, phones: PairedPhones,
        session: (PairedPeer, SecureChannel, FrameLink) -> Unit) : this(me, window, phones, null, session)

    /** Serves [link] until it closes. Returns the phone it paired with or talked to, or null after a failure. */
    fun serve(link: FrameLink, timeoutMs: Long = SYNC_STEP_TIMEOUT_MS): PairedPeer? {
        try {
            val first = SyncMessage.decode(link.receive(timeoutMs))
            return when (first.type) {
                "pair_start" -> {
                    val pairing = LaptopPairing(me, window)
                    link.send(pairing.onStart(first).encode())
                    val next = SyncMessage.decode(link.receive(timeoutMs))
                    val (phone, done) = pairing.onConfirm(next)
                    phones.add(phone)
                    link.send(done.encode())
                    phone
                }
                "pair_request" -> {
                    val approver = approveOneTap ?: throw SyncFailure.NotPairing()
                    val pairing = LaptopOneTapPairing(me)
                    val (request, offer) = pairing.onRequest(first)
                    link.send(offer.encode())
                    val next = SyncMessage.decode(link.receive(timeoutMs))
                    val (phone, done) = pairing.onConfirm(next)
                    if (!approver(request)) throw SyncFailure.NotPairing()
                    phones.add(phone)
                    link.send(done.encode())
                    phone
                }
                "hello" -> {
                    val hello = LaptopHello(me, phones::find)
                    link.send(hello.onHello(first).encode())
                    val (channel, ready) = hello.onConfirm(SyncMessage.decode(link.receive(timeoutMs)))
                    link.send(ready)
                    val phone = checkNotNull(hello.phone)
                    session(phone, channel, link)
                    phone
                }
                else -> throw SyncFailure.BadMessage("unexpected ${first.type}")
            }
        } catch (failure: SyncFailure) {
            if (failure !is SyncFailure.Closed && failure !is SyncFailure.Timeout) runCatching { link.send(failure.toMessage().encode()) }
            link.close()
            return null
        }
    }

    companion object {
        /** Answers each ping with a pong until the phone closes the link or goes quiet. */
        fun answerPings(phone: PairedPeer, channel: SecureChannel, link: FrameLink) {
            try {
                while (true) {
                    val message = channel.open(link.receive(5 * 60_000L))
                    if (message.type == "ping") link.send(channel.seal(SyncMessage("pong", message.fields)))
                }
            } catch (_: SyncFailure) { link.close() }
        }
    }
}
