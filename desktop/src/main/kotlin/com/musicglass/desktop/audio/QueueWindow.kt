package com.musicglass.desktop

/**
 * PLAN.md Task 2.5: the audio engine's copy of the host's queue. Immutable, and owned by the mixer thread.
 *
 * [entries] are entry ids, not track ids: the same recording can appear more than once, each time under its own
 * id (the protocol refuses duplicate ids). [index] is the entry that is playing, and [revision] is the host revision
 * of the last applied patch. Revisions only grow; a reload keeps the revision.
 *
 * The file lives in `audio/` as PLAN.md places it, but keeps the flat `com.musicglass.desktop` package that every
 * other engine class uses.
 */
internal class QueueWindow private constructor(val entries: List<String>, val index: Int, val revision: Long) {
    constructor() : this(emptyList(), 0, 0)

    init {
        require(revision >= 0) { "A queue revision cannot be negative" }
        require(if (entries.isEmpty()) index == 0 else index in entries.indices) { "Queue index $index is outside ${entries.size} entries" }
    }

    val current: String? get() = entries.getOrNull(index)

    /** Render-time eligibility without boxing the next index of a long queue. */
    fun hasNext(repeat:RepeatMode):Boolean = entries.isNotEmpty()&&(repeat!=RepeatMode.Off||index+1<entries.size)

    fun nextIndex(repeat: RepeatMode): Int? = when {
        entries.isEmpty() -> null
        repeat == RepeatMode.One -> index
        index + 1 < entries.size -> index + 1
        repeat == RepeatMode.All -> 0
        else -> null
    }

    /** The entry that plays after [current]. */
    fun next(repeat: RepeatMode): String? = nextIndex(repeat)?.let { entries[it] }

    /** A host patch: the new order, with [current] as the playing entry. [revision] must be newer than this one. */
    fun applied(ids: List<String>, current: String, revision: Long): QueueWindow {
        require(revision > this.revision) { "Queue revision $revision is not newer than ${this.revision}" }
        require(ids.toHashSet().size == ids.size) { "Queue entry ids must be unique" }
        val at = ids.indexOf(current)
        require(at >= 0) { "The current entry is not in the queue" }
        return QueueWindow(ids.toList(), at, revision)
    }

    /** A select (`SelectEntry`): the same list with [entry] playing, at [revision] (not older than this one). */
    fun selected(entry: String, revision: Long): QueueWindow {
        require(revision >= this.revision) { "Queue revision $revision is older than ${this.revision}" }
        val at = entries.indexOf(entry)
        require(at >= 0) { "The selected entry is not in the queue" }
        return QueueWindow(entries, at, revision)
    }

    /**
     * A full reload (`LoadQueue`). The revision is kept, so a patch older than the reload is still refused.
     * `LoadQueue` never required unique ids, so a reload does not either; [at] copes with repeats.
     */
    fun loaded(ids: List<String>, index: Int): QueueWindow = QueueWindow(ids.toList(), if (ids.isEmpty()) 0 else index, revision)

    /**
     * The same queue with [entry] playing, or null if it is not in the queue. Used at a handoff: [expected] (the index
     * the handoff would reach by position) wins when it holds [entry], so a reloaded queue that repeats an id still
     * moves forward instead of jumping back to the first copy.
     */
    fun at(entry: String, expected: Int? = null): QueueWindow? {
        val to = expected?.takeIf { entries.getOrNull(it) == entry } ?: entries.indexOf(entry).takeIf { it >= 0 } ?: return null
        return QueueWindow(entries, to, revision)
    }
}
