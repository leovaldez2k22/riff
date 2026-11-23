package com.musicglass.sync

/*
 * Touch remote (plan item 34, owner 23 November 2026: "build it" into 0.40.0's protocol, inactive). One device watches
 * the other's queue and edits it. The messages ship in protocol 1 so a later version can turn the feature on without
 * breaking a 0.40.0 peer; until a device's own setting turns it on, [SyncPeerHandler.onQueueWatch] answers false and
 * every edit is refused with [QueueEditResult.Status.OFF].
 *
 * Edits name the queue entry they act on (an id the owning device gives each place in its queue, so the same song
 * queued twice is two entries), never a position: an edit made on the laptop at the same moment cannot make the
 * phone's edit hit the wrong song.
 */

/** One place in a queue: [entryId] is the owning device's own id for it, unique within its queue. */
data class QueueEntry(val entryId: String, val song: SyncSong)

/** The whole queue as the owning device has it now. [revision] goes up with every change, on either side's request. */
data class QueueSnapshot(val revision: Long, val entries: List<QueueEntry>, val currentEntryId: String?) {
    init { require(currentEntryId == null || entries.any { it.entryId == currentEntryId }) { "the current entry is outside the queue" } }

    /** The snapshot as messages of at most [QUEUE_PART_ENTRIES] entries each, so a long queue stays under a frame. */
    fun toMessages(): List<SyncMessage> {
        val chunks = entries.chunked(QUEUE_PART_ENTRIES).ifEmpty { listOf(emptyList()) }
        return chunks.mapIndexed { part, chunk ->
            SyncMessage("queue", mapOf("revision" to revision.toString().utf8(), "part" to part.toString().utf8(),
                "parts" to chunks.size.toString().utf8(), "current" to currentEntryId.orEmpty().utf8(), "entries" to SyncCodec.entries(chunk)))
        }
    }

    companion object {
        const val QUEUE_PART_ENTRIES = 1_000
        const val QUEUE_MAX_PARTS = 10
    }
}

/** Puts a snapshot's parts back together. A part of a newer revision drops an unfinished older one. Not thread-safe. */
class QueueAssembler {
    private var revision = -1L
    private var current = ""
    private val parts = sortedMapOf<Int, List<QueueEntry>>()
    private var expected = 0

    /** The whole snapshot once its last part arrives, else null. */
    fun add(m: SyncMessage): QueueSnapshot? {
        val rev = m.long("revision"); val part = m.int("part"); val count = m.int("parts")
        if (count !in 1..QueueSnapshot.QUEUE_MAX_PARTS || part !in 0 until count) throw SyncFailure.BadMessage("queue part $part of $count")
        if (rev < revision) return null
        if (rev > revision || count != expected) { revision = rev; expected = count; parts.clear(); current = m.text("current") }
        parts[part] = SyncCodec.entries(m.bytes("entries"))
        if (parts.size < expected) return null
        val entries = parts.values.flatten()
        parts.clear(); expected = 0
        return try { QueueSnapshot(rev, entries, current.ifEmpty { null }) }
        catch (e: IllegalArgumentException) { throw SyncFailure.BadMessage(e.message ?: "bad queue") }
    }
}

/** An edit to the other device's queue. [requestId] pairs it with its [QueueEditResult]; [baseRevision] is what was seen. */
sealed class QueueEdit(val op: String) {
    abstract val requestId: String
    abstract val baseRevision: Long
    abstract val entryId: String

    /** Move [entryId] to just after [afterEntryId], or to the top when that is null. */
    data class Move(override val requestId: String, override val baseRevision: Long, override val entryId: String, val afterEntryId: String?) : QueueEdit("move")
    data class Remove(override val requestId: String, override val baseRevision: Long, override val entryId: String) : QueueEdit("remove")
    /** Play [entryId] now. */
    data class Jump(override val requestId: String, override val baseRevision: Long, override val entryId: String) : QueueEdit("jump")
    /** Move [entryId] to play after the current song. */
    data class PlayNext(override val requestId: String, override val baseRevision: Long, override val entryId: String) : QueueEdit("play_next")

    fun toMessage(): SyncMessage {
        val fields = mutableListOf<Pair<String, Any>>("op" to op, "id" to requestId, "base" to baseRevision, "entry" to entryId)
        if (this is Move) fields += "after" to afterEntryId.orEmpty()
        return SyncMessage.of("queue_edit", *fields.toTypedArray())
    }

    companion object {
        fun from(m: SyncMessage): QueueEdit {
            val id = m.text("id"); val base = m.long("base"); val entry = m.text("entry")
            if (entry.isEmpty()) throw SyncFailure.BadMessage("queue_edit without an entry")
            return when (val op = m.text("op")) {
                "move" -> Move(id, base, entry, m.textOrNull("after")?.ifEmpty { null })
                "remove" -> Remove(id, base, entry)
                "jump" -> Jump(id, base, entry)
                "play_next" -> PlayNext(id, base, entry)
                else -> throw SyncFailure.BadMessage("unknown queue edit $op")
            }
        }
    }
}

/** What the owning device did with an edit, and its queue's [revision] afterwards (-1 when it has none to give). */
data class QueueEditResult(val requestId: String, val status: Status, val revision: Long) {
    enum class Status(val word: String) {
        /** Applied. */
        OK("ok"),
        /** The entry is no longer in the queue (removed or played meanwhile); nothing changed. */
        GONE("gone"),
        /** The touch remote is turned off on the owning device. */
        OFF("off"),
        /** Not allowed now, for example a live stream or a blend in progress; nothing changed. */
        REFUSED("refused");
        companion object { fun of(word: String) = entries.firstOrNull { it.word == word } ?: REFUSED }
    }

    fun toMessage() = SyncMessage.of("queue_edit_result", "id" to requestId, "status" to status.word, "revision" to revision)

    companion object {
        fun from(m: SyncMessage) = QueueEditResult(m.text("id"), Status.of(m.text("status")), m.long("revision"))
        fun off(edit: QueueEdit) = QueueEditResult(edit.requestId, Status.OFF, -1)
    }
}
