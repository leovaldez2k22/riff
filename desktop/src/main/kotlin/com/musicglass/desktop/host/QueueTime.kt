package com.musicglass.desktop

/**
 * Owner, 13 Nov: the queue header says how long is left - the rest of the song playing and every song after it.
 * A song listed without a length counts as the average of the known ones (3.5 min when none is known), and the time
 * then reads "About". Autoplay keeps adding songs, so the header says so instead of pretending the total is final.
 */
internal data class QueueTimeLeft(val ms:Long,val approximate:Boolean,val autoplay:Boolean)

/** A song's length when it is known: never for a live stream, and never a stored zero. */
private fun QueueEntry.lengthMs():Long?=song.durationMs.takeIf{it>0&&!song.isLive}

internal fun queueTimeLeft(queue:List<QueueEntry>,index:Int,currentDurationMs:Long,positionMs:Long):QueueTimeLeft? {
    if(index !in queue.indices)return null
    // A live stream has no end: there is nothing honest to count down to.
    if(queue[index].song.isLive)return null
    var known=0L;var knownCount=0;var unknownCount=0
    for(i in index until queue.size) {
        val length=if(i==index&&currentDurationMs>0)currentDurationMs else queue[i].lengthMs()
        if(length==null)unknownCount++ else {known+=length;knownCount++}
    }
    val average=if(knownCount>0)known/knownCount else UNKNOWN_SONG_MS
    val currentLength=(if(currentDurationMs>0)currentDurationMs else queue[index].lengthMs())?:average
    val total=known+unknownCount*average-positionMs.coerceIn(0,currentLength)
    if(total<=0)return null
    return QueueTimeLeft(total,unknownCount>0,queue.any{it.automatic})
}

private const val UNKNOWN_SONG_MS=210_000L

/** "1 h 12 min left", "About 40 min left", each followed by " · autoplay on" while autoplay adds songs. */
internal fun queueTimeLeftLabel(left:QueueTimeLeft):String {
    val minutes=((left.ms+30_000)/60_000).toInt().coerceAtLeast(1)
    val length=if(minutes<60)"$minutes min" else "${minutes/60} h ${minutes%60} min"
    val time=if(left.approximate)"About $length left" else "$length left"
    return if(left.autoplay)"$time · autoplay on" else time
}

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
 * T6.1: when the queue is over - only with every length known, nothing repeating and autoplay adding nothing.
 * Null says the queue has no honest end, so the footer shows what is left instead.
 */
internal fun queueEndsAt(after:List<QueueEntry>,endsAt:Long?,speed:Float,repeats:Boolean):Long? =
    if(repeats||endsAt==null||after.any{it.automatic||it.song.durationMs<=0})null
    else endsAt+(after.sumOf{it.song.durationMs}/speed.coerceAtLeast(.1f)).toLong()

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

/** "Ends at 22:14", or "Autoplay on" while the queue keeps growing; null when neither can be said. */
internal fun queueEndsAtLabel(endsAt:Long?,autoplay:Boolean,clock:(Long)->String):String? = when {
    endsAt!=null->"Ends at ${clock(endsAt)}"
    autoplay->"Autoplay on"
    else->null
}

/** A wall-clock time for a queue row's start, in the machine's own 24-hour format. */
internal fun queueClockLabel(epochMs:Long):String =
    java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault()).format(java.util.Date(epochMs))

/**
 * T6.1, ported from the phone: the cover's side by how many songs away it plays - the sooner, the larger.
 * 0 is the song playing (shown in the player); played songs are small.
 */
internal fun queueCoverDp(away:Int):Int = when(away) {
    0->156
    1->112
    2->88
    3->72
    else->60
}

/**
 * T6.1: where the "Autoplay" heading goes in [rows]: before the first song the queue's own autoplay added. The song
 * being dragged ([held], a place in [rows]) counts as the song above it does while it has not moved, so the heading
 * stays where it is until it is passed. [current] is the row of the song playing when it is part of [rows], or -1.
 */
internal fun queueAutoplayAt(rows:List<QueueEntry>,current:Int=-1,held:Int=-1,heldStays:Boolean=false):Int? =
    (current+1 until rows.size).firstOrNull { index ->
        if(index==held)(heldStays&&rows[index].automatic)||index-1>current&&rows[index-1].automatic
        else rows[index].automatic
    }

/** T6.1: how many songs ahead of the one playing a queue row sits, for its progressive size. */
internal fun queueRowAway(queueIndex:Int,currentIndex:Int):Int=queueIndex-currentIndex
