package com.musicglass.desktop

/**
 * PLAN.md Task 2.9: which audio command a host queue change needs, decided from the old and new queue alone.
 * No side effects and no Compose types. The file lives in `host/` as PLAN.md places it, but keeps the flat
 * `com.musicglass.desktop` package that every other host class uses. Task 2.11 routes `DesktopHost` through it.
 */

/** What the audio engine was last given. [Cold] and [Restarted] mean it holds no queue at all. */
internal enum class EngineQueue { Cold, Restarted, Loaded }

/**
 * The host's queue as the planner sees it: entry ids in order (unique; the same song appears under several ids),
 * the current entry, the position to start a newly selected entry at, and each entry's source key
 * (`SongItem.playbackSource`).
 */
internal data class QueueView(
    val entryIds: List<String>,
    val currentEntryId: String?,
    val positionMs: Long = 0,
    val sources: Map<String, String> = emptyMap(),
    val engine: EngineQueue = EngineQueue.Loaded,
) {
    companion object {
        fun of(entries: List<QueueEntry>, currentEntryId: String?, positionMs: Long = 0, engine: EngineQueue = EngineQueue.Loaded) =
            QueueView(entries.map { it.queueId }, currentEntryId, positionMs, entries.associate { it.queueId to it.song.playbackSource }, engine)
    }
}

internal sealed interface AudioPlan {
    /** Nothing for the queue: the same entries in the same order, the same current entry. */
    data object None : AudioPlan

    /** `PatchQueue`. [prepare] are entries the engine has no source for yet (new, or their source changed). */
    data class Patch(val ids: List<String>, val current: String, val prepare: List<String> = emptyList()) : AudioPlan

    /** `SelectEntry` on an unchanged list. */
    data class Select(val id: String, val positionMs: Long) : AudioPlan

    /**
     * The list changed and so did the current entry: `PatchQueue`, then `SelectEntry`. Not in PLAN.md's first
     * signature, which had no way to say both; a select alone fails if its entry is new to the engine.
     */
    data class PatchThenSelect(val patch: Patch, val select: Select) : AudioPlan

    /** `LoadQueue`, for [reason]. */
    data class Reload(val reason: String) : AudioPlan
}

internal object ReloadReason {
    const val COLD_START = "COLD_START"
    const val WORKER_RESTART = "WORKER_RESTART"
    const val CURRENT_SOURCE_CHANGED = "CURRENT_SOURCE_CHANGED"
    /** An empty queue has no current entry to patch around; loading it is how the engine stops. */
    const val QUEUE_CLEARED = "QUEUE_CLEARED"
    /** Entry ids must be unique for a patch. The host's are UUIDs, so this would be a host bug; reloading still plays. */
    const val DUPLICATE_ENTRY_IDS = "DUPLICATE_ENTRY_IDS"
    /** A non-empty queue with no current entry, or one that names an entry it does not contain. */
    const val NO_CURRENT_ENTRY = "NO_CURRENT_ENTRY"
}

/**
 * The cheapest command that takes the engine from [old] to [new]. [sourcesChanged] says the current entry's source
 * changed in a way its key does not show (for example, the same file path with new content).
 *
 * `Reload` only for a cold start, a worker restart and a changed source of the current entry, plus three cases the
 * protocol cannot patch: an emptied queue, duplicate ids and a missing current entry (see [ReloadReason]). Seeking
 * within the current entry, repeat and crossfade are separate commands and never planned here.
 */
internal fun planAudio(old: QueueView, new: QueueView, sourcesChanged: Boolean): AudioPlan {
    if (new.entryIds.isEmpty()) return if (old.engine == EngineQueue.Loaded && old.entryIds.isEmpty()) AudioPlan.None else AudioPlan.Reload(ReloadReason.QUEUE_CLEARED)
    val current = new.currentEntryId
    if (current == null || current !in new.entryIds) return AudioPlan.Reload(ReloadReason.NO_CURRENT_ENTRY)
    if (new.entryIds.toHashSet().size != new.entryIds.size) return AudioPlan.Reload(ReloadReason.DUPLICATE_ENTRY_IDS)
    when (old.engine) {
        EngineQueue.Cold -> return AudioPlan.Reload(ReloadReason.COLD_START)
        EngineQueue.Restarted -> return AudioPlan.Reload(ReloadReason.WORKER_RESTART)
        EngineQueue.Loaded -> {}
    }
    // The engine holds nothing to patch around (it was given an empty queue): this is a start, not an edit.
    if (old.entryIds.isEmpty() || old.currentEntryId == null) return AudioPlan.Reload(ReloadReason.COLD_START)
    val sameCurrent = current == old.currentEntryId
    if (sameCurrent && (sourcesChanged || old.sources[current] != new.sources[current])) return AudioPlan.Reload(ReloadReason.CURRENT_SOURCE_CHANGED)
    val known = old.entryIds.toHashSet()
    val prepare = new.entryIds.filter { it !in known || old.sources[it] != new.sources[it] }
    val listChanged = new.entryIds != old.entryIds || prepare.isNotEmpty()
    return when {
        !listChanged && sameCurrent -> AudioPlan.None
        !listChanged -> AudioPlan.Select(current, new.positionMs)
        sameCurrent -> AudioPlan.Patch(new.entryIds, current, prepare)
        // The patch names the new current entry: the old one may be gone, and the engine keeps whatever is playing
        // until the select lands anyway.
        else -> AudioPlan.PatchThenSelect(AudioPlan.Patch(new.entryIds, current, prepare), AudioPlan.Select(current, new.positionMs))
    }
}

/** Android SongSelection.playNextPlan: tap order, one recording once, never move an existing queue copy. */
internal data class SelectionQueuePlan(val tracks:List<SongItem>,val skipped:Int)
internal fun selectionRecordingKey(song:SongItem):String=when {
    song.id.startsWith("youtube:")->song.id
    song.id.startsWith("yt:")->"youtube:"+song.id.removePrefix("yt:")
    else->song.scope+":"+song.id
}
internal fun playNextSelection(picks:List<SongItem>,queued:List<SongItem>):SelectionQueuePlan {
    val seen=queued.mapTo(hashSetOf(),::selectionRecordingKey)
    val songs=picks.filter{it.available&&!it.isLive&&seen.add(selectionRecordingKey(it))}
    return SelectionQueuePlan(songs,picks.size-songs.size)
}
