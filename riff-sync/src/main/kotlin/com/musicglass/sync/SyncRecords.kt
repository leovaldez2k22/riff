package com.musicglass.sync

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException

/**
 * Wi-Fi sync Phase 2: what is kept in step, one kind per store. Each record belongs to one YouTube Music account (or the
 * guest), so two accounts' data never mix. Hidden items, speed-dial pins, recent searches and the one history setting
 * sync too (owner, 22 November 2026).
 */
enum class SyncKind(val key: String) {
    /** One play: append-only, its id made where it was played. */
    History("history"),
    /** A Riff playlist (a playlist on this phone): its name and songs as one record. */
    Playlist("playlist"),
    /** One saved list's entry: favorites, saved tracks, recents. */
    Saved("saved"),
    NeverPlay("never_play"),
    /** "Not interested". */
    Hidden("hidden"),
    Pin("pin"),
    Search("search"),
    /** The history on/off and retention setting, one for all paired devices; its id is the setting's name. */
    Setting("setting");

    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } }
}

/**
 * One synced record. [body] is the record's own shape, which both apps read the same way (the export file's
 * `DataRecord` on the phone); this module never looks inside it. A deletion travels as a record with [deleted] set and
 * an empty body, and is kept until every paired device has seen it.
 */
class SyncRecord(val kind: String, val account: String, val id: String, val changedAt: Long, val device: String,
    val deleted: Boolean = false, val body: ByteArray = ByteArray(0)) {
    val key get() = Triple(kind, account, id)

    /**
     * Newest change wins; on the same millisecond the higher device id wins, so both sides pick the same record. Two
     * records stamped with the same millisecond by the same device (a clock that does not tick, or a replay onto the
     * same id) are settled by their bytes, so they still converge instead of each device keeping its own forever.
     */
    fun beats(other: SyncRecord?): Boolean = other == null || changedAt > other.changedAt ||
        (changedAt == other.changedAt && device > other.device) ||
        (changedAt == other.changedAt && device == other.device && deleted && !other.deleted) ||
        (changedAt == other.changedAt && device == other.device && deleted == other.deleted && bodyComesLater(body, other.body))

    fun same(other: SyncRecord?) = other != null && key == other.key && changedAt == other.changedAt && device == other.device &&
        deleted == other.deleted && body.contentEquals(other.body)

    override fun toString() = "SyncRecord($kind/$account/$id @$changedAt by $device${if (deleted) ", deleted" else ""})"
}

/** The incoming record when it wins over [local], or null when what is here already is as new or newer. */
fun mergeRecord(local: SyncRecord?, incoming: SyncRecord): SyncRecord? = if (incoming.beats(local) && !incoming.same(local)) incoming else null

/** Whether [a] sorts after [b] as unsigned bytes: the last tie-break, and the same answer on both devices. */
internal fun bodyComesLater(a: ByteArray, b: ByteArray): Boolean {
    val common = minOf(a.size, b.size)
    for (i in 0 until common) {
        val x = a[i].toInt() and 0xFF; val y = b[i].toInt() and 0xFF
        if (x != y) return x > y
    }
    return a.size > b.size
}

/** A batch of local changes after a peer's cursor, and the cursor that acknowledges all of them. */
class ChangeBatch(val records: List<SyncRecord>, val upto: Long, val more: Boolean)

/**
 * Bytes a `changes` message spends outside its records: the message's own framing, its two small fields (`upto`,
 * `more`) and the sealing header [SecureChannel.seal] adds. Kept generous, so a batch that fits here always fits
 * [SYNC_MAX_FRAME] once encoded.
 */
internal const val SYNC_CHANGES_OVERHEAD = 512

/** An upper bound of one record's bytes in [SyncCodec.records]; `writeUTF` spends at most three bytes per character. */
internal fun encodedRecordBytes(record: SyncRecord): Long =
    4L + 3L * (record.kind.length + record.account.length + record.id.length + record.device.length) + 8 + 1 + 4 + record.body.size

/** An upper bound of the `records` field's bytes. */
internal fun changesBodyBytes(records: List<SyncRecord>): Long = 4L + records.sumOf(::encodedRecordBytes)

/** Whether [records] fit one frame. A batch over this is split, not dropped. */
internal fun changesFit(records: List<SyncRecord>): Boolean = changesBodyBytes(records) <= SYNC_MAX_FRAME - SYNC_CHANGES_OVERHEAD

/**
 * A device's synced data. Each local change, and each record taken from a peer, gets the next sequence number, so a
 * laptop passes one phone's changes on to another. Both apps implement it over their own storage.
 */
interface SyncStore {
    /** This device's records with a sequence number above [after], oldest first, at most [limit]. */
    fun changesSince(after: Long, limit: Int): ChangeBatch
    fun current(kind: String, account: String, id: String): SyncRecord?
    /** Keeps records that won the merge, each under a new sequence number. */
    fun apply(records: List<SyncRecord>)
    /**
     * Merges [incoming] against what the store holds now and keeps the winners, as one step, and returns them.
     * Two sessions can share one store (the phone serving one laptop while another links, or a laptop relaying two
     * phones), so a read-then-write would let an older record land after a newer one. An implementation over storage
     * that can be locked or transacted should override this to make the pair atomic.
     */
    fun merge(incoming: List<SyncRecord>): List<SyncRecord> {
        val winners = incoming.mapNotNull { mergeRecord(current(it.kind, it.account, it.id), it) }
        if (winners.isNotEmpty()) apply(winners)
        return winners
    }
    /** How far [peer] has acknowledged this device's changes. */
    fun cursor(peer: String): Long
    fun setCursor(peer: String, upto: Long)
    /** Deletion markers at or below [upto] may go: every paired device has seen them. */
    fun pruneDeleted(upto: Long)
}

/** Deletion markers below the lowest cursor of all paired devices have been seen by all of them. */
fun deletionsSeenBy(store: SyncStore, peers: Collection<String>): Long = peers.minOfOrNull(store::cursor) ?: 0L

/** A [SyncStore] in memory: the tests' and the reference implementation. */
class MemorySyncStore : SyncStore {
    private val records = LinkedHashMap<Triple<String, String, String>, Pair<Long, SyncRecord>>()
    private val cursors = HashMap<String, Long>()
    private var sequence = 0L

    @Synchronized fun change(record: SyncRecord) { records[record.key] = ++sequence to record }
    @Synchronized fun all(): List<SyncRecord> = records.values.map { it.second }
    @Synchronized override fun changesSince(after: Long, limit: Int): ChangeBatch {
        val newer = records.values.filter { it.first > after }.sortedBy { it.first }
        val batch = newer.take(limit)
        return ChangeBatch(batch.map { it.second }, batch.lastOrNull()?.first ?: after, newer.size > limit)
    }
    @Synchronized override fun current(kind: String, account: String, id: String) = records[Triple(kind, account, id)]?.second
    @Synchronized override fun apply(records: List<SyncRecord>) { records.forEach(::change) }
    /** One lock for the read, the decision and the write, so two sessions here cannot undo each other. */
    @Synchronized override fun merge(incoming: List<SyncRecord>): List<SyncRecord> {
        val winners = incoming.mapNotNull { mergeRecord(current(it.kind, it.account, it.id), it) }
        if (winners.isNotEmpty()) apply(winners)
        return winners
    }
    @Synchronized override fun cursor(peer: String) = cursors[peer] ?: 0L
    @Synchronized override fun setCursor(peer: String, upto: Long) { cursors[peer] = maxOf(cursors[peer] ?: 0L, upto) }
    @Synchronized override fun pruneDeleted(upto: Long) { records.values.removeAll { it.first <= upto && it.second.deleted } }
}

/** Lists of records, strings and string maps in a message field. Anything malformed is a [SyncFailure.BadMessage]. */
object SyncCodec {
    private const val MAX_ITEMS = 10_000

    fun records(list: List<SyncRecord>): ByteArray = write { out ->
        out.writeInt(list.size)
        for (r in list) {
            out.writeUTF(r.kind); out.writeUTF(r.account); out.writeUTF(r.id); out.writeLong(r.changedAt); out.writeUTF(r.device)
            out.writeBoolean(r.deleted); out.writeInt(r.body.size); out.write(r.body)
        }
    }

    fun records(bytes: ByteArray): List<SyncRecord> = read(bytes) { input ->
        List(count(input)) {
            val kind = input.readUTF(); val account = input.readUTF(); val id = input.readUTF(); val at = input.readLong(); val device = input.readUTF()
            val deleted = input.readBoolean(); val size = input.readInt()
            if (size < 0 || size > input.available()) throw SyncFailure.BadMessage("record body overruns")
            SyncRecord(kind, account, id, at, device, deleted, ByteArray(size).also(input::readFully))
        }
    }

    fun strings(list: List<String>): ByteArray = write { out -> out.writeInt(list.size); list.forEach(out::writeUTF) }
    fun strings(bytes: ByteArray): List<String> = read(bytes) { input -> List(count(input)) { input.readUTF() } }

    fun songs(list: List<SyncSong>): ByteArray = write { out ->
        out.writeInt(list.size)
        list.forEach { out.writeUTF(it.id); out.writeUTF(it.title); out.writeUTF(it.artist); out.writeUTF(it.artworkUrl); out.writeLong(it.durationMs) }
    }
    fun songs(bytes: ByteArray): List<SyncSong> = read(bytes) { input ->
        List(count(input)) { SyncSong(input.readUTF(), input.readUTF(), input.readUTF(), input.readUTF(), input.readLong().coerceAtLeast(0)) }
    }

    fun entries(list: List<QueueEntry>): ByteArray = write { out ->
        out.writeInt(list.size)
        list.forEach { e -> out.writeUTF(e.entryId); e.song.let { out.writeUTF(it.id); out.writeUTF(it.title); out.writeUTF(it.artist); out.writeUTF(it.artworkUrl); out.writeLong(it.durationMs) } }
    }
    fun entries(bytes: ByteArray): List<QueueEntry> = read(bytes) { input ->
        List(count(input)) { QueueEntry(input.readUTF(), SyncSong(input.readUTF(), input.readUTF(), input.readUTF(), input.readUTF(), input.readLong().coerceAtLeast(0))) }
    }

    fun map(map: Map<String, String>): ByteArray = write { out -> out.writeInt(map.size); map.forEach { (k, v) -> out.writeUTF(k); out.writeUTF(v) } }
    fun map(bytes: ByteArray): Map<String, String> = read(bytes) { input -> LinkedHashMap<String, String>().apply { repeat(count(input)) { put(input.readUTF(), input.readUTF()) } } }

    private fun write(block: (DataOutputStream) -> Unit): ByteArray = ByteArrayOutputStream().also { block(DataOutputStream(it)) }.toByteArray()
    private fun count(input: DataInputStream) = input.readInt().also { if (it < 0 || it > MAX_ITEMS) throw SyncFailure.BadMessage("bad count") }
    private fun <T> read(bytes: ByteArray, block: (DataInputStream) -> T): T = try {
        DataInputStream(bytes.inputStream()).let { input -> block(input).also { if (input.available() != 0) throw SyncFailure.BadMessage("trailing bytes") } }
    } catch (_: EOFException) { throw SyncFailure.BadMessage("truncated") } catch (_: java.io.UTFDataFormatException) { throw SyncFailure.BadMessage("bad text") }
}
