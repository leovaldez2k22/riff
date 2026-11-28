package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.serialization.json.*
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** Explicit small public-metadata journey. Never opens media, decoders, audio output or an application window. */
internal object LyricsSourceLiveProbe {
    @JvmStatic fun main(args:Array<String>)=runBlocking {
        require(args.size==1)
        val directory=File(args[0]).apply{mkdirs()};val rows=mutableListOf<JsonObject>()
        LyricsHttpTransport().use{http->SqliteLibraryRepository(File(directory,"data")).use{store->
            val repository=SyncedLyricsRepository(store)
            for((title,artist,video) in listOf(Triple("Ribs","Lorde",null),Triple("Never Gonna Give You Up","Rick Astley","dQw4w9WgXcQ"))){
                val attempts=CopyOnWriteArrayList<JsonObject>();val updates=CopyOnWriteArrayList<JsonObject>();val start=System.nanoTime()
                val row=try{withTimeout(90_000){
                    val metadata=http.request("https://lrclib.net/api/get",mapOf("track_name" to title,"artist_name" to artist))?.jsonObject?:error("Metadata unavailable")
                    val foundTitle=metadata.getValue("trackName").jsonPrimitive.content;val foundArtist=metadata.getValue("artistName").jsonPrimitive.content
                    require(lyricsNormalize(foundTitle)==lyricsNormalize(title)&&lyricsNormalize(foundArtist)==lyricsNormalize(artist))
                    val duration=(metadata.getValue("duration").jsonPrimitive.double*1000).toLong();require(duration>0)
                    val song=FixtureTracks.all.first().copy(id="probe-${rows.size}",title=foundTitle,artist=foundArtist,album=metadata["albumName"]?.jsonPrimitive?.contentOrNull.orEmpty(),durationMs=duration,sourcePath=video?.let{"youtube:$it"},scope=Scopes.GUEST)
                    val sources=desktopLyricsSources(http).map{source->object:LyricsSource by source {
                        override suspend fun find(query:LyricsQuery):LyricsSourceAnswer {
                            return try{source.find(query).also{result->attempts+=buildJsonObject{put("source",source.id);put("status",if(source.id=="YouTube Music"&&query.videoId==null)"not_applicable"else if(result.candidate!=null)"candidate"else if(result.ambiguous.isNotEmpty())"ambiguous"else "miss")}}}
                            catch(cancel:CancellationException){attempts+=buildJsonObject{put("source",source.id);put("status","cancelled")};throw cancel}
                            catch(error:Exception){attempts+=buildJsonObject{put("source",source.id);put("status","unavailable");put("errorClass",error.javaClass.simpleName)};throw error}
                        }
                    }}
                    var final:LyricsLoadState=LyricsLoadState.Idle
                    DesktopLyricsLookup(sources).use{lookup->lookup.observe(song,repository,true).collect{state->final=state;if(state is LyricsLoadState.Loaded)updates+=buildJsonObject{put("source",state.document.source);put("quality",state.document.quality);put("findingFiner",state.findingFiner)}}}
                    buildJsonObject{put("title",title);put("status",if(final is LyricsLoadState.Loaded)"loaded"else final.javaClass.simpleName);put("quality",(final as? LyricsLoadState.Loaded)?.document?.quality?:-1);put("attempts",JsonArray(attempts));put("updates",JsonArray(updates))}
                }}catch(error:Exception){buildJsonObject{put("title",title);put("status","unavailable");put("errorClass",error.javaClass.simpleName);put("attempts",JsonArray(attempts));put("updates",JsonArray(updates))}}
                rows+=JsonObject(row+mapOf("elapsedMs" to JsonPrimitive((System.nanoTime()-start)/1_000_000)))
                println("LIVE_LYRICS ${rows.last()["status"]} quality=${rows.last()["quality"]}")
            }
        }}
        val report=buildJsonObject{put("rows",JsonArray(rows));put("mediaCaptured",false);put("nativeBackendLoaded",NativeAudioState.loaded);put("windowCount",java.awt.Window.getWindows().size)}
        File(directory,"report.json").writeText(report.toString(),Charsets.UTF_8)
        check(!NativeAudioState.loaded&&java.awt.Window.getWindows().isEmpty())
        check(rows.any{(it["quality"]?.jsonPrimitive?.intOrNull?:-1)>=2}){"No live synced lyrics resolved; inspect the sanitized report"}
    }
}
