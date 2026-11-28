package com.musicglass.desktop

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import java.io.File

/** Explicitly invoked read-only metadata probe. No media capture, decoder, output or AWT window is opened. */
internal object StreamingPolicyLiveProbe {
    @JvmStatic fun main(args:Array<String>)=runBlocking{
        require(args.size==2)
        val directory=File(args[0]).apply{mkdirs()};val videoId=args[1]
        var policy=DesktopStreamingPolicy();val state=DesktopStreamingPolicyState();val rows=mutableListOf<JsonObject>()
        DesktopProvider(File(directory,"provider"),policy={policy},networkCost={WindowsNetworkCost.Result(1)},onSelection=state::recordSelection).use{provider->
            for(quality in StreamQuality.entries){
                policy=policy.copy(unmeteredQuality=quality);val start=System.nanoTime()
                rows+=try{
                    val stream=provider.resolve(videoId)
                    buildJsonObject{put("choice",quality.key);put("status","RESOLVED");put("requested",state.lastSelection?.quality?.name);put("itag",stream.itag);put("bitrate",stream.bitrate);put("codec",stream.codecs);put("mime",stream.mimeType);put("sabr",stream.sabrBootstrap!=null);put("elapsedMs",(System.nanoTime()-start)/1000000)}
                }catch(error:Exception){buildJsonObject{put("choice",quality.key);put("status","UNAVAILABLE");put("errorClass",error.javaClass.simpleName);put("causeClass",error.cause?.javaClass?.simpleName);put("elapsedMs",(System.nanoTime()-start)/1000000)}}
                println("LIVE_QUALITY ${quality.key} ${rows.last()["status"]}")
            }
            val counts=provider.originalAudioCounts
            val report=buildJsonObject{put("rows",JsonArray(rows));put("compressedPresent",counts.first);put("compressedRemoved",counts.second);put("nativeBackendLoaded",NativeAudioState.loaded);put("mediaCaptured",false);put("windowCount",java.awt.Window.getWindows().size)}
            File(directory,"report.json").writeText(report.toString(),Charsets.UTF_8)
            check(!NativeAudioState.loaded&&java.awt.Window.getWindows().isEmpty())
            check(rows.all{it["status"]?.jsonPrimitive?.content=="RESOLVED"}){"Live quality metadata was not available for every choice; see the sanitized report"}
        }
    }
}
