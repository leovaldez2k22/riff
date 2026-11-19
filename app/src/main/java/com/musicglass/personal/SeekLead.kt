package com.musicglass.personal

/** Automix plan 3.4: the seek delay assumed for a source with no blends yet (0.1's lines on the owner's phone). */
internal const val SEEK_LEAD_SEED_MS = 120L
/** 3.4: how many of a source's last delays the median is taken over. */
internal const val SEEK_LEAD_KEEP = 10
/** 3.4: no lead is longer than this, whatever a stalled network once took. */
internal const val SEEK_LEAD_MAX_MS = 1_000L

/**
 * Automix plan 3.4 (AM-27): the usual delay from a blend's seek to its incoming song's sound, per source kind (file,
 * cache, network): the median of the last [SEEK_LEAD_KEEP], or [SEEK_LEAD_SEED_MS] before there are any. In memory.
 */
internal class SeekLead {
    private val recent = HashMap<String, ArrayDeque<Long>>()
    @Synchronized fun note(source: String, delayMs: Long) {
        val delays = recent.getOrPut(source) { ArrayDeque() }
        delays.addLast(delayMs.coerceIn(0, SEEK_LEAD_MAX_MS))
        while (delays.size > SEEK_LEAD_KEEP) delays.removeFirst()
    }
    @Synchronized fun leadMs(source: String): Long {
        val sorted = recent[source]?.sorted()?.takeIf { it.isNotEmpty() } ?: return (SEEK_LEAD_SEED_MS + (trims[source] ?: 0)).coerceAtLeast(0)
        val middle = sorted.size / 2
        val delay = if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
        return (delay + (trims[source] ?: 0)).coerceAtLeast(0)
    }
    /**
     * Phone, 19–20 Nov: with the lead at the seek's delay, songs still met ~80 ms late, from every source. So each blend's
     * measured meeting ([meetErrorMs], incoming behind < 0) moves its source's lead by half of it, [SEEK_MEET_STEP_MS] at most.
     */
    private val trims = HashMap<String, Long>()
    @Synchronized fun noteMeeting(source: String, meetMs: Long) {
        trims[source] = ((trims[source] ?: 0) - meetMs.coerceIn(-SEEK_MEET_STEP_MS, SEEK_MEET_STEP_MS) / 2).coerceIn(-SEEK_TRIM_MAX_MS, SEEK_TRIM_MAX_MS)
    }
}
/** 3.4: one meeting's error counts this far at most (a stall or a seek is not the usual lateness). */
internal const val SEEK_MEET_STEP_MS = 150L
/** 3.4: the learned trim stays within this either way. */
internal const val SEEK_TRIM_MAX_MS = 300L
