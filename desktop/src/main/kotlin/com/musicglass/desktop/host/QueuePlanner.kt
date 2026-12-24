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

internal fun selectionRecordingKey(song:SongItem):String=when {
    song.id.startsWith("youtube:")->song.id
    song.id.startsWith("yt:")->"youtube:"+song.id.removePrefix("yt:")
    else->song.scope+":"+song.id
}
/** The queue after "Play next": [placed] are the entries now standing right after the current one, in the picked order. */
internal data class PlayNextPlan(val entries:List<QueueEntry>,val placed:List<QueueEntry>,val moved:Int,val skipped:Int)
/**
 * Owner, 24 December 2026: one action, "Play next", and a song always goes right after the one playing. Songs picked together
 * keep their order. A song already queued moves there instead of being queued twice; the one playing stays where it is.
 */
internal fun playNextPlan(entries:List<QueueEntry>,current:String?,picks:List<SongItem>,limit:Int=5000):PlayNextPlan {
    val queued=HashMap<String,QueueEntry>();entries.forEach{queued.putIfAbsent(selectionRecordingKey(it.song),it)}
    val playing=entries.firstOrNull{it.queueId==current}
    val seen=playing?.let{hashSetOf(selectionRecordingKey(it.song))}?:hashSetOf()
    var room=(limit-entries.size).coerceAtLeast(0);var moved=0
    val placed=picks.mapNotNull{song->
        if(!song.available||song.isLive||!seen.add(selectionRecordingKey(song)))return@mapNotNull null
        val old=queued[selectionRecordingKey(song)]
        // The user's own pick now, not a recommendation passed over when it can't play.
        if(old!=null){moved++;old.copy(automatic=false)}else if(room>0){room--;QueueEntry(song=song)}else null
    }
    val ids=placed.mapTo(HashSet()){it.queueId}
    val rest=entries.filterNot{it.queueId in ids}
    val slot=rest.indexOfFirst{it.queueId==current}+1
    return PlayNextPlan(rest.take(slot)+placed+rest.drop(slot),placed,moved,picks.size-placed.size)
}
/** "Playing next", "3 songs play next", with what was left out. */
internal fun playNextNotice(plan:PlayNextPlan):String=when {
    plan.placed.isEmpty()->"Nothing added: already playing, unavailable or the queue is full"
    else->(if(plan.placed.size==1)"Playing next"else "${plan.placed.size} songs play next")+(if(plan.skipped>0)"; ${plan.skipped} skipped (repeated, unavailable or live)"else "")
}

/** Immutable host-owned projection: blocked entries never reach the engine, including its prepared next deck. */
internal data class NeverPlayQueuePlan(val entries:List<QueueEntry>,val current:String?,val stopReason:String?=null)
internal fun neverPlayVideoId(song:SongItem)=song.id.removePrefix("youtube:").removePrefix("yt:").takeIf{song.id.startsWith("youtube:")||song.id.startsWith("yt:")}
internal fun neverPlayBlocks(song:SongItem,entries:List<com.musicglass.data.NeverPlayEntry>):Boolean = neverPlayVideoId(song)?.let{com.musicglass.data.NeverPlaySet(entries).blocks(it,song.artistId)}?:false
internal fun neverPlayEntries(song:SongItem):List<com.musicglass.data.NeverPlayEntry>{
    if(song.isLive)return emptyList()
    val video=neverPlayVideoId(song)?:return emptyList()
    return listOfNotNull(com.musicglass.data.NeverPlayEntry(video,false,song.title),song.artistId?.let{com.musicglass.data.NeverPlayEntry(it,true,song.artist)}).filter{com.musicglass.data.neverPlayValid(it)}
}
internal fun neverPlayQueue(entries:List<QueueEntry>,current:String?,blocked:List<com.musicglass.data.NeverPlayEntry>,overrideEntry:String?):NeverPlayQueuePlan{
    if(blocked.isEmpty())return NeverPlayQueuePlan(entries,current)
    val set=com.musicglass.data.NeverPlaySet(blocked)
    fun blocks(index:Int)=entries[index].let{e->e.queueId!=overrideEntry&&(neverPlayVideoId(e.song)?.let{set.blocks(it,e.song.artistId)}?:false)}
    var at=entries.indexOfFirst{it.queueId==current}.coerceAtLeast(0)
    if(entries.isEmpty())return NeverPlayQueuePlan(emptyList(),null)
    if(blocks(at))at=com.musicglass.data.neverPlayNext(at,entries.size,::blocks)
    if(at<0)return NeverPlayQueuePlan(emptyList(),null,"Everything left is blocked by Never play (limit: 50 in a row)")
    val allowed=entries.take(at).filterIndexed{index,_->!blocks(index)}.toMutableList()
    allowed+=entries[at]
    var run=0
    for(index in at+1 until entries.size){
        if(blocks(index)){if(++run>=com.musicglass.data.NEVER_PLAY_SKIP_LIMIT)return NeverPlayQueuePlan(allowed,entries[at].queueId,"Stopped after 50 blocked entries in a row")}
        else{run=0;allowed+=entries[index]}
    }
    return NeverPlayQueuePlan(allowed,entries[at].queueId,if(run>0)"Everything left is blocked by Never play"else null)
}
internal fun effectiveNeverPlayRepeat(state:HostSnapshot):RepeatMode = if(state.neverPlayEntries.isEmpty())state.repeatMode else if(state.repeatMode==RepeatMode.One&&!neverPlayBlocks(state.currentTrack,state.neverPlayEntries))RepeatMode.One else RepeatMode.Off

/** Apply a preview once; even a changed current occurrence with an unchanged list makes it stale. */
internal fun djApplyQueue(now:List<QueueEntry>,revision:Long,current:String?,expectedRevision:Long,expectedCurrent:String?,
    before:List<String>,order:List<String>,pinned:Set<String>):List<QueueEntry>? {
    val at=now.indexOfFirst{it.queueId==current}
    if(revision!=expectedRevision||current!=expectedCurrent||now.map{it.queueId}!=before||at<0)return null
    val upcoming=now.drop(at+1)
    if(order.size!=upcoming.size||order.toSet()!=upcoming.map{it.queueId}.toSet())return null
    if(upcoming.indices.any{upcoming[it].queueId in pinned&&order[it]!=upcoming[it].queueId})return null
    val byId=upcoming.associateBy{it.queueId}
    return now.take(at+1)+order.map(byId::getValue)
}
