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
