package com.musicglass.desktop

import kotlin.random.Random

/** Android QueueOrder's pure ordering rules; occurrence IDs, not song IDs, distinguish duplicates. */
internal fun <T> shuffledAround(items:List<T>,selected:Int,random:Random=Random.Default,weight:(T)->Double={1.0}):List<T> =
    if(items.isEmpty())emptyList() else listOf(items[selected])+fairOrder(items.filterIndexed{index,_->index!=selected},random,weight)

internal fun <T> unshuffledOrder(now:List<T>,original:List<T>,selected:T):List<T> {
    val present=now.toHashSet();val previous=original.toHashSet()
    val kept=original.filter{it in present};val joined=now.filter{it !in previous};val at=kept.indexOf(selected)
    return if(at<0)now else kept.take(at+1)+joined+kept.drop(at+1)
}

/** Actor-owned adapter for the desktop's identity queue; the audio engine always follows this order. */
internal class QueueOrder(private val random:Random=Random.Default) {
    private var handled=false
    private var original:List<String>?=null
    private val added=mutableSetOf<String>()
    val pinned:Set<String> get()=added.toSet()
    val originalOrder:List<String>? get()=original
    fun loaded(shuffled:Boolean,unshuffled:List<String>?=null){handled=shuffled;original=unshuffled.takeIf{shuffled};added.clear()}
    fun forget(){original=null;added.clear()}
    fun edited(){added.clear()}
    fun removed(id:String){added.remove(id)}
    fun userAdded(id:String){added+=id}
    /** Right after the song playing, also when others were queued before it (owner, 24 December 2026). */
    fun nextSlot(ids:List<String>,selected:String?):Int {
        added.retainAll(ids.toSet())
        return ids.indexOf(selected)+1
    }
    fun shuffleChanged(ids:List<String>,selected:String?,on:Boolean,weight:(String)->Double={1.0}):List<String> {
        if(on==handled)return ids
        handled=on
        if(on)return reshuffle(ids,selected,weight)
        val before=original;original=null;added.clear()
        return if(before==null||selected==null)ids else unshuffledOrder(ids,before,selected)
    }
    fun reshuffle(ids:List<String>,selected:String?,weight:(String)->Double={1.0}):List<String> {
        handled=true
        if(original==null)original=ids.toList()
        added.clear()
        if(ids.isEmpty())return ids
        return shuffledAround(ids,ids.indexOf(selected).coerceAtLeast(0),random,weight)
    }
}
/** Feature 13: how likely each entry of a queue is to come early in a shuffle. */
internal fun entryFreshness(entries:List<QueueEntry>,heard:Map<String,Long> = HeardSongs.lastDay,today:Long=java.time.LocalDate.now().toEpochDay()):(String)->Double {
    val songs=entries.associate{it.queueId to it.song.id}
    return {id->freshness(songs[id]?.let(heard::get),today)}
}
