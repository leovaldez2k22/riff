package com.musicglass.desktop

/** A song's length when it is known: never for a live stream, and never a stored zero. */
private fun QueueEntry.lengthMs():Long?=song.durationMs.takeIf{it>0&&!song.isLive}

/**
 * T6.1, ported from the phone's `QueueTime.kt`: when each of the songs [after] the one playing starts, if that one ends
 * at [endsAt]. Times follow the playback speed. After a song without a length nothing is known, so nothing is said.
 */
internal fun queueStartTimes(after:List<QueueEntry>,endsAt:Long?,speed:Float):List<Long?> {
    var at=endsAt
    return after.map { entry ->
        val starts=at
        at=at?.let { time -> entry.song.durationMs.takeIf{it>0}?.let { time+(it/speed.coerceAtLeast(.1f)).toLong() } }
        starts
    }
}

/**
 * T6.1: the song playing ends at this wall-clock time. Null while paused, with repeat-one (there is no next song) or
 * when its length is not known, which is exactly when start times must stay hidden.
 */
internal fun queuePlaybackEndsAt(isPlaying:Boolean,repeatOne:Boolean,durationMs:Long,positionMs:Long,
    nowMs:Long,speed:Float):Long? {
    if(!isPlaying||repeatOne||durationMs<=0||positionMs<0)return null
    val remaining=(durationMs-positionMs).coerceAtLeast(0L)
    return nowMs+(remaining/speed.coerceAtLeast(.1f)).toLong()
}

/** "in 4 min" for the song after this one; null when its start is not known. */
internal fun queueInLabel(startMs:Long?,nowMs:Long):String? {
    if(startMs==null)return null
    val minutes=((startMs-nowMs+30_000)/60_000).toInt()
    return when {
        minutes<=0->"in a moment"
        minutes==1->"in 1 min"
        else->"in $minutes min"
    }
}
