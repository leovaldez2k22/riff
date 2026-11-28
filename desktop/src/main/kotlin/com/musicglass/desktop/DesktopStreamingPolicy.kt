package com.musicglass.desktop

import com.metrolist.innertubex.extraction.AudioQuality

internal enum class StreamQuality(val key:String){High("high"),Medium("medium"),Low("low")}
internal data class DesktopStreamingPolicy(
    val unmeteredQuality:StreamQuality=StreamQuality.Medium,
    val meteredQuality:StreamQuality=StreamQuality.Medium,
    val dataSaver:Boolean=false,
    val cacheSizeBytes:Long=256L*1024*1024
){
    fun checked():DesktopStreamingPolicy{require(cacheSizeBytes in 64L*1024*1024..2L*1024*1024*1024);return this}
    fun quality(cost:WindowsNetworkCost.Result,download:Boolean=false):AudioQuality=when{
        download->AudioQuality.HIGH
        dataSaver->AudioQuality.LOW
        else->when(if(cost.unmetered)unmeteredQuality else meteredQuality){StreamQuality.High->AudioQuality.HIGH;StreamQuality.Medium->AudioQuality.AUTO;StreamQuality.Low->AudioQuality.LOW}
    }
    companion object{
        fun from(snapshot:HostSnapshot)=DesktopStreamingPolicy(snapshot.unmeteredQuality,snapshot.meteredQuality,snapshot.dataSaver,snapshot.cacheSizeBytes)
    }
}
/** Shared by the real worker provider and runtime; changes affect subsequent resolution, never an open deck. */
internal data class StreamingSelection(val quality:AudioQuality,val costFlags:Int?,val download:Boolean)
internal class DesktopStreamingPolicyState {
    @Volatile var value=DesktopStreamingPolicy();private set
    @Volatile var lastSelection:StreamingSelection?=null;private set
    fun recordSelection(quality:AudioQuality,cost:WindowsNetworkCost.Result,download:Boolean){lastSelection=StreamingSelection(quality,cost.flags,download)}
    fun update(policy:DesktopStreamingPolicy){value=policy.checked()}
}
