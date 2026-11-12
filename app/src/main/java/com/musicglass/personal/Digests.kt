package com.musicglass.personal

import java.security.MessageDigest

private val HEX = "0123456789abcdef".toCharArray()

/** 5.8.3: lowercase hex of [bytes], two characters a byte. */
internal fun hex(bytes: ByteArray): String {
    val out = CharArray(bytes.size * 2)
    for (i in bytes.indices) { val b = bytes[i].toInt() and 0xFF; out[2 * i] = HEX[b ushr 4]; out[2 * i + 1] = HEX[b and 0x0F] }
    return String(out)
}

/** The SHA-256 of [bytes] in lowercase hex. */
internal fun sha256Hex(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

/** The SHA-256 of [text]'s UTF-8 bytes in lowercase hex. */
internal fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))
