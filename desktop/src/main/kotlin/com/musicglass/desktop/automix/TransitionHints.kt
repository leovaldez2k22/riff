package com.musicglass.desktop.automix
/** Optional, bounded source facts; these never grant a stream/auth capability. */
internal data class TransitionHints(val isMusic:Boolean=true,val classical:Boolean=false,val album:String="",val vocals:List<LongRange> = emptyList(),val trackNumber:Int?=null,val isLive:Boolean=false,val isVideo:Boolean=false,val supportedSource:Boolean=true,
    /** Feature 7: under which key the tempo of a streamed song is kept; empty for the others. */
    val tempoKey:String="")
internal fun checkedTransitionHints(value:TransitionHints):TransitionHints{
    require(value.tempoKey.length<=64&&value.album.length<=512&&value.vocals.size<=8192&&(value.trackNumber==null||value.trackNumber in 1..1000000))
    require(value.vocals.all{it.first>=0&&it.last>=it.first&&it.last<=86400000})
    return value.copy(vocals=value.vocals.toList())
}
internal enum class TransitionKind{Plain,Smart,BeatAligned,Echo}

/** Android Crossfade.kt; desktop has a single shared hardware clock, not a duplicated outgoing player. */
internal fun shouldStartCrossfade(fadeMs:Long,positionMs:Long,durationMs:Long,playing:Boolean,hasNext:Boolean,repeatOne:Boolean,skipItem:Boolean,sleepActive:Boolean):Boolean {
    if(!playing||!hasNext||repeatOne||skipItem||sleepActive||durationMs<=0)return false
    if(durationMs<fadeMs*2+10000)return false
    return durationMs-positionMs in minOf(1500L,fadeMs/2)..fadeMs
}
internal fun shouldPrepareCrossfade(fadeMs:Long,positionMs:Long,durationMs:Long,playing:Boolean,hasNext:Boolean,repeatOne:Boolean,skipItem:Boolean,sleepActive:Boolean):Boolean =
    durationMs-positionMs<=fadeMs+30000&&shouldStartCrossfade(fadeMs,maxOf(positionMs,durationMs-fadeMs),durationMs,playing,hasNext,repeatOne,skipItem,sleepActive)
internal fun transitionSkips(h:TransitionHints)=!h.isMusic||h.isLive||h.isVideo||!h.supportedSource
