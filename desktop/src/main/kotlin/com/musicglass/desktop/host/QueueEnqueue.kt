package com.musicglass.desktop

/** What Play next does to the queue (phone QueueCoordinator.EnqueueOutcome, owner 13 Nov). */
internal enum class EnqueueOutcome { Added, MovedNext, Playing }

/** One recording: the same video, or the same song by the same main artist from another upload. */
internal fun sameRecording(entry: QueueEntry, song: SongItem): Boolean =
    entry.song.id == song.id || (entry.song.id.startsWith("youtube:") && song.id.startsWith("youtube:") &&
        entry.song.title.isNotBlank() && song.title.isNotBlank() &&
        queueRecordingKey(entry.song.title, entry.song.artist) == queueRecordingKey(song.title, song.artist))

/**
 * What Play next does to [entries] (its song at [current] playing), by the phone's rule: a recording already
 * queued is never added twice; it moves to play right after the current song instead, unless it is the song playing.
 */
internal fun enqueueOutcome(entries: List<QueueEntry>, current: Int, song: SongItem): EnqueueOutcome {
    val at = entries.indexOfFirst { sameRecording(it, song) }
    return when { at < 0 -> EnqueueOutcome.Added; at == current -> EnqueueOutcome.Playing; else -> EnqueueOutcome.MovedNext }
}

/**
 * Where a queued song at [existing] goes to play right after the song at [current]. A song from earlier in the queue
 * lands at [current], since removing it shifts the current song up one. Null for the song playing.
 */
internal fun playNextIndex(existing: Int, current: Int): Int? = when {
    existing == current -> null
    existing < current -> current
    else -> current + 1
}

/** The notice for [outcome], in the phone's words. */
internal fun enqueueNotice(outcome: EnqueueOutcome): String = when (outcome) {
    EnqueueOutcome.MovedNext -> "Moved to play next"
    EnqueueOutcome.Playing -> "Already playing"
    EnqueueOutcome.Added -> "Playing next"
}

/** 24 December 2026 (problem 49): while Riff controls a phone, its Queue button was refused without a word. */
internal const val PHONE_QUEUE = "The queue is on the phone. Open Riff there to see it"
