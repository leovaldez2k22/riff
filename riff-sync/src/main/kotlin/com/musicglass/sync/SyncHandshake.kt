package com.musicglass.sync

import java.math.BigInteger
import java.security.SecureRandom

/** A device as the other side knows it after pairing: its id, the name it gave and the key both hold. */
class PairedPeer(val id: String, val name: String, val key: ByteArray) {
    init { require(key.size == 32) }
}

/** This device: a random id made once per install, and a name the user sees on the other side. */
class SyncIdentity(val id: String, val name: String) {
    init { require(id.isNotBlank() && id.length <= 64 && name.length <= 80) }
    companion object {
        fun newId(random: SecureRandom = SecureRandom()): String =
            ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
    }
}

private fun checkVersion(message: SyncMessage) {
    val theirs = message.int("v")
    val oldest = message.textOrNull("oldest")?.toIntOrNull() ?: theirs
    if (theirs < SYNC_MIN_VERSION || oldest > SYNC_VERSION) throw SyncFailure.Version(theirs, oldest)
}

private const val PAIR_LABEL = "riff-sync pair v1"
private const val ONE_TAP_LABEL = "riff-sync one-tap v1"
private const val HELLO_LABEL = "riff-sync hello v1"

/** One-tap pairing request shown on the laptop for explicit Allow/Decline with a 4-digit MITM-resistant SAS code. */
data class OneTapRequest(val phoneId: String, val phoneName: String, val sasCode: String)

private fun sasCodeFrom(digest: ByteArray): String {
    val n = ((digest[0].toInt() and 0xFF) shl 8) or (digest[1].toInt() and 0xFF)
    return "%04d".format(java.util.Locale.ROOT, n % 10_000)
}

/** Ephemeral DH + SAS transcript keys for One-Tap Pairing (user verifies the 4-digit SAS code and clicks Allow on PC). */
private class OneTapKeys(phoneId: String, laptopId: String, x: ByteArray, y: ByteArray, k: BigInteger) {
    private val tt = transcript(ONE_TAP_LABEL.utf8(), phoneId.utf8(), laptopId.utf8(), x, y, Spake2.encode(k))
    private val derived = hkdf(tt, ByteArray(0), ONE_TAP_LABEL, 96)
    val pairKey = derived.copyOfRange(0, 32)
    private val digest = sha256(tt)
    val sasCode: String = sasCodeFrom(digest)
    val phoneConfirm = hmac(derived.copyOfRange(32, 64), "phone".utf8(), digest)
    val laptopConfirm = hmac(derived.copyOfRange(64, 96), "laptop".utf8(), digest)
}

/** Phone side of One-Tap Pairing: [start] sends `pair_request`, [onOffer] yields the 4-digit SAS code + `pair_confirm`. */
class PhoneOneTapPairing(private val me: SyncIdentity, private val random: SecureRandom = SecureRandom()) {
    private val w0 = Spake2.password("0")
    private val x = Spake2.scalar(random)
    private val share = Spake2.encode(Spake2.share(x, w0, Spake2.M))
    private var keys: OneTapKeys? = null
    private var laptop: Pair<String, String>? = null

    fun start(): SyncMessage = SyncMessage.of(
        "pair_request", "v" to SYNC_VERSION, "oldest" to SYNC_MIN_VERSION, "id" to me.id, "name" to me.name, "share" to share,
    )

    fun onOffer(message: SyncMessage): Pair<String, SyncMessage> {
        SyncFailure.expect(message, "pair_offer")
        val theirs = message.bytes("share")
        val k = Spake2.shared(Spake2.decode(theirs), x, w0, Spake2.N)
        val laptopId = message.text("id")
        val derived = OneTapKeys(me.id, laptopId, share, theirs, k)
        if (!sameBytes(derived.laptopConfirm, message.bytes("confirm"))) throw SyncFailure.NotAuthentic()
        keys = derived
        laptop = laptopId to message.text("name")
        return derived.sasCode to SyncMessage.of("pair_confirm", "confirm" to derived.phoneConfirm)
    }

    fun onDone(message: SyncMessage): PairedPeer {
        SyncFailure.expect(message, "pair_done")
        val (id, name) = laptop ?: throw SyncFailure.BadMessage("pair_done before pair_offer")
        return PairedPeer(id, name, checkNotNull(keys).pairKey)
    }
}

/** Laptop side of One-Tap Pairing: [onRequest] yields [OneTapRequest] + `pair_offer`; [onConfirm] verifies & finishes. */
class LaptopOneTapPairing(private val me: SyncIdentity, private val random: SecureRandom = SecureRandom()) {
    private val w0 = Spake2.password("0")
    private var keys: OneTapKeys? = null
    private var phone: Pair<String, String>? = null

    fun onRequest(message: SyncMessage): Pair<OneTapRequest, SyncMessage> {
        SyncFailure.expect(message, "pair_request")
        checkVersion(message)
        val y = Spake2.scalar(random)
        val theirs = message.bytes("share")
        val k = Spake2.shared(Spake2.decode(theirs), y, w0, Spake2.M)
        val share = Spake2.encode(Spake2.share(y, w0, Spake2.N))
        val phoneId = message.text("id")
        val phoneName = message.text("name").take(80).ifBlank { "Phone" }
        val derived = OneTapKeys(phoneId, me.id, theirs, share, k)
        keys = derived
        phone = phoneId to phoneName
        val offer = SyncMessage.of("pair_offer", "id" to me.id, "name" to me.name, "share" to share, "confirm" to derived.laptopConfirm)
        return OneTapRequest(phoneId, phoneName, derived.sasCode) to offer
    }

    fun onConfirm(message: SyncMessage): Pair<PairedPeer, SyncMessage> {
        SyncFailure.expect(message, "pair_confirm")
        val derived = keys ?: throw SyncFailure.BadMessage("pair_confirm before pair_request")
        if (!sameBytes(derived.phoneConfirm, message.bytes("confirm"))) throw SyncFailure.NotAuthentic()
        val (id, name) = checkNotNull(phone)
        return PairedPeer(id, name, derived.pairKey) to SyncMessage.of("pair_done")
    }
}

/** The keys a SPAKE2 exchange gives both sides, from its transcript. */
private class PairKeys(phoneId: String, laptopId: String, x: ByteArray, y: ByteArray, k: BigInteger, w: BigInteger) {
    private val tt = transcript(PAIR_LABEL.utf8(), phoneId.utf8(), laptopId.utf8(), x, y, Spake2.encode(k), w.toByteArray())
    private val derived = hkdf(tt, ByteArray(0), PAIR_LABEL, 96)
    val pairKey = derived.copyOfRange(0, 32)
    private val digest = sha256(tt)
    val phoneConfirm = hmac(derived.copyOfRange(32, 64), "phone".utf8(), digest)
    val laptopConfirm = hmac(derived.copyOfRange(64, 96), "laptop".utf8(), digest)
}

/**
 * The phone's side of pairing, for the code the user typed. [start] gives the first message; [onReply] checks the
 * laptop's answer (a wrong code shows here) and gives the confirmation; [onDone] gives the paired laptop.
 */
class PhonePairing(private val me: SyncIdentity, code: String, private val random: SecureRandom = SecureRandom()) {
    private val w = Spake2.password(code.filter(Char::isDigit))
    private val x = Spake2.scalar(random)
    private val share = Spake2.encode(Spake2.share(x, w, Spake2.M))
    private var keys: PairKeys? = null
    private var laptop: Pair<String, String>? = null

    fun start(): SyncMessage = SyncMessage.of("pair_start", "v" to SYNC_VERSION, "oldest" to SYNC_MIN_VERSION, "id" to me.id, "name" to me.name, "share" to share)

    fun onReply(message: SyncMessage): SyncMessage {
        SyncFailure.expect(message, "pair_reply")
        val theirs = message.bytes("share")
        val k = Spake2.shared(Spake2.decode(theirs), x, w, Spake2.N)
        val derived = PairKeys(me.id, message.text("id"), share, theirs, k, w)
        if (!sameBytes(derived.laptopConfirm, message.bytes("confirm"))) throw SyncFailure.WrongCode()
        keys = derived; laptop = message.text("id") to message.text("name")
        return SyncMessage.of("pair_confirm", "confirm" to derived.phoneConfirm)
    }

    fun onDone(message: SyncMessage): PairedPeer {
        SyncFailure.expect(message, "pair_done")
        val (id, name) = laptop ?: throw SyncFailure.BadMessage("pair_done before pair_reply")
        return PairedPeer(id, name, checkNotNull(keys).pairKey)
    }
}

/**
 * The code the laptop shows while it is pairing: [digits] digits, open for [lifetimeMs], and [tries] wrong attempts
 * before a new code is made. The desktop app shows [code]; tests read it the same way. Every method is synchronized:
 * an unpaired host on the local network reaches [attempt] one connection thread at a time, and a lost increment would
 * hand out more than [tries] guesses at one code.
 */
class PairingWindow(private val clock: () -> Long = System::currentTimeMillis, private val random: SecureRandom = SecureRandom(),
    private val digits: Int = 8, private val lifetimeMs: Long = 5 * 60_000L, private val tries: Int = 3) {
    @Volatile var code: String? = null; private set
    private var openedAt = 0L
    private var attempts = 0

    /** Opens the window with a new code. */
    @Synchronized fun open(): String = (1..digits).joinToString("") { random.nextInt(10).toString() }.also { code = it; openedAt = clock(); attempts = 0 }
    @Synchronized fun close() { code = null }

    /** The code to check an attempt against, counting the attempt; a window past its tries gets a new code. */
    @Synchronized internal fun attempt(): String {
        val current = code ?: throw SyncFailure.NotPairing()
        if (clock() - openedAt > lifetimeMs) { close(); throw SyncFailure.NotPairing() }
        if (++attempts > tries) { open(); throw SyncFailure.TooManyTries() }
        return current
    }
}

/**
 * The laptop's side of one pairing attempt. [onStart] answers the phone's first message; [onConfirm] checks the
 * phone's confirmation and gives the paired phone, which the caller stores before sending the `pair_done` it returns.
 */
class LaptopPairing(private val me: SyncIdentity, private val window: PairingWindow, private val random: SecureRandom = SecureRandom()) {
    private var keys: PairKeys? = null
    private var phone: Pair<String, String>? = null

    fun onStart(message: SyncMessage): SyncMessage {
        SyncFailure.expect(message, "pair_start")
        checkVersion(message)
        val code = window.attempt()
        val w = Spake2.password(code)
        val y = Spake2.scalar(random)
        val theirs = message.bytes("share")
        val k = Spake2.shared(Spake2.decode(theirs), y, w, Spake2.M)
        val share = Spake2.encode(Spake2.share(y, w, Spake2.N))
        val phoneId = message.text("id")
        keys = PairKeys(phoneId, me.id, theirs, share, k, w)
        phone = phoneId to message.text("name").take(80)
        return SyncMessage.of("pair_reply", "id" to me.id, "name" to me.name, "share" to share, "confirm" to checkNotNull(keys).laptopConfirm)
    }

    fun onConfirm(message: SyncMessage): Pair<PairedPeer, SyncMessage> {
        SyncFailure.expect(message, "pair_confirm")
        val derived = keys ?: throw SyncFailure.BadMessage("pair_confirm before pair_start")
        if (!sameBytes(derived.phoneConfirm, message.bytes("confirm"))) throw SyncFailure.WrongCode()
        window.close()
        val (id, name) = checkNotNull(phone)
        return PairedPeer(id, name, derived.pairKey) to SyncMessage.of("pair_done")
    }
}

/** The keys of one connection between paired devices, from the pairing key and both sides' fresh nonces. */
private class HelloKeys(pairKey: ByteArray, phoneId: String, laptopId: String, phoneNonce: ByteArray, laptopNonce: ByteArray) {
    private val tt = sha256(transcript(HELLO_LABEL.utf8(), phoneId.utf8(), laptopId.utf8(), phoneNonce, laptopNonce))
    val laptopProof = hmac(pairKey, "laptop".utf8(), tt)
    val phoneProof = hmac(pairKey, "phone".utf8(), tt)
    private val session = hkdf(pairKey, tt, HELLO_LABEL, 64)
    fun phoneChannel() = SecureChannel(session.copyOfRange(0, 32), session.copyOfRange(32, 64), "phone".utf8(), "laptop".utf8())
    fun laptopChannel() = SecureChannel(session.copyOfRange(32, 64), session.copyOfRange(0, 32), "laptop".utf8(), "phone".utf8())
}

/** The phone connecting to a laptop it paired with: [start], then [onReply] (the laptop proves itself), then [onReady]. */
class PhoneHello(private val me: SyncIdentity, private val laptop: PairedPeer, private val random: SecureRandom = SecureRandom()) {
    private val nonce = ByteArray(32).also(random::nextBytes)
    private var keys: HelloKeys? = null

    fun start(): SyncMessage = SyncMessage.of("hello", "v" to SYNC_VERSION, "oldest" to SYNC_MIN_VERSION, "id" to me.id, "nonce" to nonce)

    fun onReply(message: SyncMessage): SyncMessage {
        SyncFailure.expect(message, "hello_reply")
        if (message.text("id") != laptop.id) throw SyncFailure.NotAuthentic()
        val derived = HelloKeys(laptop.key, me.id, laptop.id, nonce, message.bytes("nonce"))
        if (!sameBytes(derived.laptopProof, message.bytes("proof"))) throw SyncFailure.NotAuthentic()
        keys = derived
        return SyncMessage.of("hello_confirm", "proof" to derived.phoneProof)
    }

    /** The laptop's first sealed frame, `ready`, opens the link. */
    fun onReady(frame: ByteArray): SecureChannel {
        val channel = checkNotNull(keys) { "ready before hello_reply" }.phoneChannel()
        SyncFailure.expect(channel.open(frame), "ready")
        return channel
    }
}

/**
 * The laptop answering a paired phone. [keyOf] looks a phone up among the paired; an unknown one is refused with
 * `unknown_device` and never learns anything else.
 */
class LaptopHello(private val me: SyncIdentity, private val keyOf: (String) -> PairedPeer?, private val random: SecureRandom = SecureRandom()) {
    private var keys: HelloKeys? = null
    var phone: PairedPeer? = null; private set

    fun onHello(message: SyncMessage): SyncMessage {
        SyncFailure.expect(message, "hello")
        checkVersion(message)
        val peer = keyOf(message.text("id")) ?: throw SyncFailure.UnknownDevice()
        val nonce = ByteArray(32).also(random::nextBytes)
        val derived = HelloKeys(peer.key, peer.id, me.id, message.bytes("nonce"), nonce)
        keys = derived; phone = peer
        return SyncMessage.of("hello_reply", "id" to me.id, "nonce" to nonce, "proof" to derived.laptopProof)
    }

    /** Checks the phone's proof; gives the channel and the sealed `ready` frame to send. */
    fun onConfirm(message: SyncMessage): Pair<SecureChannel, ByteArray> {
        SyncFailure.expect(message, "hello_confirm")
        val derived = keys ?: throw SyncFailure.BadMessage("hello_confirm before hello")
        if (!sameBytes(derived.phoneProof, message.bytes("proof"))) throw SyncFailure.NotAuthentic()
        val channel = derived.laptopChannel()
        return channel to channel.seal(SyncMessage.of("ready", "name" to me.name))
    }
}

/** Parsed PC endpoint from a scannable `riff-sync://pair?...` QR code for instant One-Tap Pairing. */
data class SyncPairingQr(val host: String, val port: Int, val name: String)

/** Builds a scannable `riff-sync://pair` deep-link QR payload for local-network One-Tap Pairing. */
fun encodeSyncPairingQr(host: String, port: Int, name: String): String {
    val cleanHost = host.trim()
    val cleanName = name.trim().take(80).ifEmpty { cleanHost }
    val encHost = java.net.URLEncoder.encode(cleanHost, "UTF-8")
    val encName = java.net.URLEncoder.encode(cleanName, "UTF-8")
    return "riff-sync://pair?host=$encHost&port=$port&name=$encName"
}

/** Strictly parses and validates a `riff-sync://pair` QR payload; rejects non-local hosts and invalid ports. */
fun parseSyncPairingQr(raw: String): SyncPairingQr? {
    val uri = runCatching { java.net.URI(raw.trim()) }.getOrNull() ?: return null
    if (!uri.scheme.equals("riff-sync", ignoreCase = true) || !uri.host.equals("pair", ignoreCase = true)) return null
    val query = uri.rawQuery ?: return null
    val params = LinkedHashMap<String, String>()
    for (part in query.split('&')) {
        val eq = part.indexOf('=')
        if (eq <= 0) continue
        val k = part.substring(0, eq)
        val v = runCatching { java.net.URLDecoder.decode(part.substring(eq + 1), "UTF-8") }.getOrNull() ?: continue
        params[k] = v
    }
    val host = params["host"]?.trim()?.takeIf { it.isNotEmpty() && it.length <= 120 } ?: return null
    val port = params["port"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
    val addr = runCatching { java.net.InetAddress.getByName(host) }.getOrNull() ?: return null
    if (!isLocalAddress(addr)) return null
    val name = params["name"]?.trim()?.take(80)?.ifEmpty { host } ?: host
    return SyncPairingQr(host, port, name)
}
