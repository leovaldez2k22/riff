package com.musicglass.desktop

import java.io.File
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/** Public read-only catalog/photo evidence. No account, window, decoder or audio device is constructed. */
internal object PhaseSixCatalogProbe {
    @JvmStatic fun main(args:Array<String>)=runBlocking {
        val directory=File(args.single()).apply{mkdirs()}
        val receipts=linkedMapOf<String,JsonElement>()
        DesktopProvider(File(directory,"provider")).use{provider->
            suspend fun probe(name:String,action:suspend ()->JsonObject) {
                receipts[name]=try{withTimeout(150_000){action()}}catch(cancel:CancellationException){if(cancel !is TimeoutCancellationException)throw cancel;buildJsonObject{put("status","timeout")}}catch(error:Exception){buildJsonObject{put("status","unavailable");put("reason",error.javaClass.simpleName);put("message",error.message?.take(240).orEmpty())}}
                println("$name ${receipts[name]}")
                File(directory,"receipt.json").writeText(JsonObject(receipts).toString(),Charsets.UTF_8)
            }
            probe("home") {
                val page=provider.catalog();File(directory,"home.json").writeText(page.raw.orEmpty(),Charsets.UTF_8)
                buildJsonObject{put("status","available");put("shelves",page.sections.size);put("moods",page.moods.size);put("cards",page.cards.size)}
            }
            probe("search") {
                val result=provider.searchResults("all the stars Kendrick Lamar")
                buildJsonObject{put("status","available");put("songs",result.tracks.size);put("firstTitle",result.tracks.firstOrNull()?.title.orEmpty())}
            }
            probe("podcasts") {val shelves=provider.podcastSections();buildJsonObject{put("status","available");put("shelves",shelves.size);put("cards",shelves.sumOf{it.cards.size})}}
            probe("radio") {val shelves=provider.liveStations();buildJsonObject{put("status","available");put("shelves",shelves.size);put("liveCards",shelves.sumOf{it.cards.size})}}
            probe("continuation") {
                val page=provider.recommendations("dQw4w9WgXcQ");File(directory,"radio.json").writeText(page.raw.orEmpty(),Charsets.UTF_8)
                val candidates=radioCandidates(page.cards,listOf(QueueEntry(song=EmptyDesktopTrack.copy(id="youtube:dQw4w9WgXcQ"))))
                buildJsonObject{put("status","available");put("candidates",candidates.size);put("cursor",page.next!=null)}
            }
            probe("moodPhoto") {
                val photo=DailyMoodPhotos(File(directory,"mood-photo")).obtain("Focus")
                buildJsonObject{put("status",if(photo==null)"unavailable"else"available");photo?.let{put("author",it.author);put("license",it.license);put("page",it.page)}}
            }
        }
    }
}
