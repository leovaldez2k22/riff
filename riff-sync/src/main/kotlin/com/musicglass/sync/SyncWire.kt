package com.musicglass.sync

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException

/** The protocol version this build speaks. A peer outside [SYNC_MIN_VERSION]..[SYNC_VERSION] is told so plainly. */
const val SYNC_VERSION = 1
const val SYNC_MIN_VERSION = 1
/** The service type the laptop announces on the local network. */
const val SYNC_SERVICE_TYPE = "_riff._tcp"
/** The WebSocket path the laptop listens on. */
const val SYNC_PATH = "/riff-sync"
/** No frame is larger than this; a larger one is refused before it is read. */
const val SYNC_MAX_FRAME = 1 shl 20

/** A message of the link: a type and named byte fields. Handshake messages travel as they are, the rest inside [SecureChannel]. */
class SyncMessage(val type: String, val fields: Map<String, ByteArray> = emptyMap()) {
    fun bytes(name: String): ByteArray = fields[name] ?: throw SyncFailure.BadMessage("$type without $name")
    fun text(name: String): String = bytes(name).toString(Charsets.UTF_8)
    fun textOrNull(name: String): String? = fields[name]?.toString(Charsets.UTF_8)
    fun int(name: String): Int = text(name).toIntOrNull() ?: throw SyncFailure.BadMessage("$type with a bad $name")

    fun encode(): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            writeShort(MAGIC); writeUTF(type); writeShort(fields.size)
            for ((name, value) in fields) { writeUTF(name); writeInt(value.size); write(value) }
        }
        return out.toByteArray().also { if (it.size > SYNC_MAX_FRAME) throw SyncFailure.BadMessage("$type is too large") }
    }

    override fun toString() = "SyncMessage($type, ${fields.keys})"

    companion object {
        private const val MAGIC = 0x5253 // "RS"
        private const val MAX_FIELDS = 64

        fun of(type: String, vararg fields: Pair<String, Any>) = SyncMessage(type, fields.associate { (name, value) ->
            name to when (value) { is ByteArray -> value; else -> value.toString().toByteArray(Charsets.UTF_8) } })

        /** Reads a message; anything malformed, truncated or oversized is a [SyncFailure.BadMessage]. */
        fun decode(frame: ByteArray): SyncMessage {
            if (frame.size > SYNC_MAX_FRAME) throw SyncFailure.BadMessage("frame too large")
            return try {
                DataInputStream(frame.inputStream()).run {
                    if (readUnsignedShort() != MAGIC) throw SyncFailure.BadMessage("not a Riff sync message")
                    val type = readUTF()
                    val count = readUnsignedShort()
                    if (count > MAX_FIELDS) throw SyncFailure.BadMessage("too many fields")
                    val fields = LinkedHashMap<String, ByteArray>(count)
                    repeat(count) {
                        val name = readUTF()
                        val size = readInt()
                        if (size < 0 || size > available()) throw SyncFailure.BadMessage("field $name overruns the frame")
                        fields[name] = ByteArray(size).also(::readFully)
                    }
                    if (available() != 0) throw SyncFailure.BadMessage("trailing bytes")
                    SyncMessage(type, fields)
                }
            } catch (_: EOFException) { throw SyncFailure.BadMessage("truncated") }
            catch (e: java.io.UTFDataFormatException) { throw SyncFailure.BadMessage("bad text") }
        }
    }
}

/** Why a link stopped. [reason] is a fixed word, sent to the other side in an `error` message and shown by each app in its own words. */
sealed class SyncFailure(val reason: String, detail: String = reason) : Exception(detail) {
    /** The code typed on the phone is not the one the laptop shows. */
    class WrongCode : SyncFailure("wrong_code")
    /** The laptop is not showing a code (pairing was not started there, or it timed out). */
    class NotPairing : SyncFailure("not_pairing")
    /** Too many wrong codes: the laptop made a new one. */
    class TooManyTries : SyncFailure("too_many_tries")
    /** The other side does not know this device: it was forgotten there, or never paired. */
    class UnknownDevice : SyncFailure("unknown_device")
    /** The other side speaks a version this one cannot; [theirs] is its newest. */
    class Version(val theirs: Int, val oldest: Int) : SyncFailure("version", "peer speaks $oldest..$theirs, this build $SYNC_MIN_VERSION..$SYNC_VERSION")
    /** The other side could not prove it holds the pairing key. */
    class NotAuthentic : SyncFailure("not_authentic")
    class BadMessage(detail: String) : SyncFailure("bad_message", detail)
    class Timeout : SyncFailure("timeout")
    class Closed : SyncFailure("closed")

    fun toMessage(): SyncMessage = when (this) {
        is Version -> SyncMessage.of("error", "reason" to reason, "oldest" to SYNC_MIN_VERSION, "newest" to SYNC_VERSION)
        else -> SyncMessage.of("error", "reason" to reason)
    }

    companion object {
        /** The failure an `error` message from the other side stands for. */
        fun from(message: SyncMessage): SyncFailure = when (message.textOrNull("reason")) {
            "wrong_code" -> WrongCode()
            "not_pairing" -> NotPairing()
            "too_many_tries" -> TooManyTries()
            "unknown_device" -> UnknownDevice()
            "version" -> Version(message.textOrNull("newest")?.toIntOrNull() ?: 0, message.textOrNull("oldest")?.toIntOrNull() ?: 0)
            "not_authentic" -> NotAuthentic()
            else -> BadMessage("error ${message.textOrNull("reason")}")
        }

        /** Throws the other side's error, or a [BadMessage] when [message] is not the [expected] type. */
        fun expect(message: SyncMessage, expected: String): SyncMessage {
            if (message.type == "error") throw from(message)
            if (message.type != expected) throw BadMessage("expected $expected, got ${message.type}")
            return message
        }
    }
}
