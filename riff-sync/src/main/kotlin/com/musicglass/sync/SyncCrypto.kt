package com.musicglass.sync

import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * SPAKE2 over the 3072-bit MODP group of RFC 3526 (group 15), in the subgroup of quadratic residues, whose order is
 * the prime q = (p - 1) / 2. Plain JDK BigInteger: no library on either side. The pairing code is never sent; each
 * exchange lets a party that does not know it test one guess, and the laptop allows only a few per code.
 */
internal object Spake2 {
    val p = BigInteger(
        "FFFFFFFFFFFFFFFFC90FDAA22168C234C4C6628B80DC1CD129024E088A67CC74020BBEA63B139B22514A08798E3404DD" +
        "EF9519B3CD3A431B302B0A6DF25F14374FE1356D6D51C245E485B576625E7EC6F44C42E9A637ED6B0BFF5CB6F406B7ED" +
        "EE386BFB5A899FA5AE9F24117C4B1FE649286651ECE45B3DC2007CB8A163BF0598DA48361C55D39A69163FA8FD24CF5F" +
        "83655D23DCA3AD961C62F356208552BB9ED529077096966D670C354E4ABC9804F1746C08CA18217C32905E462E36CE3B" +
        "E39E772C180E86039B2783A2EC07A28FB5C55DF06F4C52C9DE2BCBF6955817183995497CEA956AE515D2261898FA0510" +
        "15728E5A8AAAC42DAD33170D04507A33A85521ABDF1CBA64ECFB850458DBEF0A8AEA71575D060C7DB3970F85A6E1E4C7" +
        "ABF5AE8CDB0933D71E8C94E04A25619DCEE3D2261AD2EE6BF12FFA06D98A0864D87602733EC86A64521F2B18177B200C" +
        "BBE117577A615D6C770988C0BAD946E208E24FA074E5AB3143DB5BFCE0FD108E4B82D120A93AD2CAFFFFFFFFFFFFFFFF", 16)
    val q: BigInteger = p.shiftRight(1)
    /** 4 = 2², a quadratic residue, so it generates the order-q subgroup. */
    val g: BigInteger = BigInteger.valueOf(4)
    /** Fixed elements whose discrete logs nobody knows: hashed from public labels into the group. */
    val M = hashToGroup("riff-sync/spake2/M")
    val N = hashToGroup("riff-sync/spake2/N")

    fun hashToGroup(label: String): BigInteger {
        val bytes = ByteArray(p.bitLength() / 8 + 32)
        var filled = 0; var counter = 0
        while (filled < bytes.size) {
            val block = sha512("$label/${counter++}".toByteArray(Charsets.UTF_8))
            val take = minOf(block.size, bytes.size - filled); block.copyInto(bytes, filled, 0, take); filled += take
        }
        // Avoid BigInteger.TWO (Java 9 / Android API 33+) so Wi-Fi sync works on minSdk 31 (Android 12).
        val e = BigInteger(1, bytes).mod(p).modPow(BigInteger.valueOf(2), p)
        check(isElement(e)) { "label $label does not hash into the group" }
        return e
    }

    /** A received element is in the subgroup and is not one of the trivial ones. */
    fun isElement(e: BigInteger) = e > BigInteger.ONE && e < p.subtract(BigInteger.ONE) && e.modPow(q, p) == BigInteger.ONE

    /** The code as a scalar. */
    fun password(code: String): BigInteger = BigInteger(1, sha512("riff-sync/spake2/w/$code".toByteArray(Charsets.UTF_8))).mod(q)

    fun scalar(random: SecureRandom): BigInteger {
        while (true) { val x = BigInteger(q.bitLength() + 64, random).mod(q); if (x.signum() > 0) return x }
    }

    /** The share one side sends: g^x · blind^w. The phone blinds with [M], the laptop with [N]. */
    fun share(x: BigInteger, w: BigInteger, blind: BigInteger): BigInteger = g.modPow(x, p).multiply(blind.modPow(w, p)).mod(p)

    /** The shared element from the other side's share: (theirs / theirBlind^w)^x. */
    fun shared(theirs: BigInteger, x: BigInteger, w: BigInteger, theirBlind: BigInteger): BigInteger {
        if (!isElement(theirs)) throw SyncFailure.BadMessage("share is not in the group")
        return theirs.multiply(theirBlind.modPow(w, p).modInverse(p)).mod(p).modPow(x, p)
    }

    fun encode(e: BigInteger): ByteArray { val raw = e.toByteArray(); val out = ByteArray(p.bitLength() / 8); val from = maxOf(0, raw.size - out.size)
        raw.copyInto(out, out.size - (raw.size - from), from, raw.size); return out }
    fun decode(bytes: ByteArray): BigInteger {
        if (bytes.size != p.bitLength() / 8) throw SyncFailure.BadMessage("share of the wrong size")
        return BigInteger(1, bytes)
    }
}

internal fun sha256(vararg parts: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").run { parts.forEach(::update); digest() }
internal fun sha512(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-512").digest(data)
internal fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
    init(SecretKeySpec(key, "HmacSHA256")); parts.forEach(::update); doFinal() }
/** Equal in time independent of where they differ. */
internal fun sameBytes(a: ByteArray, b: ByteArray) = MessageDigest.isEqual(a, b)

/** HKDF-SHA256 (RFC 5869). */
internal fun hkdf(secret: ByteArray, salt: ByteArray, info: String, length: Int): ByteArray {
    val prk = hmac(if (salt.isEmpty()) ByteArray(32) else salt, secret)
    val out = ByteArray(length); var previous = ByteArray(0); var filled = 0; var counter = 1
    while (filled < length) {
        previous = hmac(prk, previous, info.toByteArray(Charsets.UTF_8), byteArrayOf(counter++.toByte()))
        val take = minOf(previous.size, length - filled); previous.copyInto(out, filled, 0, take); filled += take
    }
    return out
}

/** Length-prefixed concatenation, so no two different field lists hash alike. */
internal fun transcript(vararg parts: ByteArray): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    for (part in parts) { out.write(ByteBuffer.allocate(4).putInt(part.size).array()); out.write(part) }
    return out.toByteArray()
}

internal fun String.utf8() = toByteArray(Charsets.UTF_8)

/**
 * The encrypted link after the handshake: AES-256-GCM with one key per direction. Each frame carries its number, which
 * must be exactly the next one, so a replayed, dropped or reordered frame ends the link.
 */
class SecureChannel internal constructor(private val sendKey: ByteArray, private val receiveKey: ByteArray, private val sendLabel: ByteArray,
    private val receiveLabel: ByteArray) {
    private var sent = 0L
    private var received = 0L

    fun seal(message: SyncMessage): ByteArray = synchronized(this) {
        val encoded = message.encode()
        // SHARED-SYNC-10: validate the full sealed size (8-byte sequence + 16-byte GCM tag) before advancing `sent`,
        // so a rejected oversized message never desynchronizes the channel's frame counter.
        if (encoded.size + 8 + 16 > SYNC_MAX_FRAME) {
            throw SyncFailure.BadMessage("${message.type} is too large to seal")
        }
        val number = ++sent
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(sendKey, "AES"), GCMParameterSpec(128, nonce(number))); updateAAD(sendLabel) }
        ByteBuffer.allocate(8).putLong(number).array() + cipher.doFinal(encoded)
    }

    fun open(frame: ByteArray): SyncMessage = synchronized(this) {
        if (frame.size < 8 + 16) throw SyncFailure.BadMessage("frame too short")
        val number = ByteBuffer.wrap(frame, 0, 8).long
        if (number != received + 1) throw SyncFailure.NotAuthentic()
        val plain = try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(receiveKey, "AES"), GCMParameterSpec(128, nonce(number))); updateAAD(receiveLabel)
            }.doFinal(frame, 8, frame.size - 8)
        } catch (_: javax.crypto.AEADBadTagException) { throw SyncFailure.NotAuthentic() }
        received = number
        SyncMessage.decode(plain)
    }

    private fun nonce(number: Long) = ByteBuffer.allocate(12).putInt(0).putLong(number).array()
}
