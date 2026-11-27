package com.musicglass.desktop

internal data class QueueInspectorRow(val entry:QueueEntry,val queueIndex:Int,val earlier:Boolean)
internal data class QueueInspectorProjection(val rows:List<QueueInspectorRow>,val upNextCount:Int)
/** Identity is the queue occurrence, never a track ID: duplicate recordings may bracket the current item. */
internal fun queueInspectorProjection(entries:List<QueueEntry>,currentEntryId:String?):QueueInspectorProjection {
    val current=entries.indexOfFirst{it.queueId==currentEntryId}
    val upNext=entries.withIndex().filter{it.index>current}.map{QueueInspectorRow(it.value,it.index,false)}
    val earlier=entries.withIndex().filter{it.index<current}.map{QueueInspectorRow(it.value,it.index,true)}
    // Owner, 27 November 2026, as the phone: History opens the songs already played above those up next, in play order.
    return QueueInspectorProjection(earlier+upNext,upNext.size)
}
