package com.musicglass.desktop

import kotlinx.serialization.json.*

private class DesktopLyricsSource(override val id:String,override val tier:Int,private val findAnswer:suspend(LyricsQuery)->LyricsSourceAnswer):LyricsSource {
    override val checked=id !in LYRICS_UNCHECKED_SOURCES
    override suspend fun find(query:LyricsQuery)=findAnswer(query)
}
internal fun betterLyricsLooserQuery(params:Map<String,String>):Map<String,String>? {
    val artist=params["a"].orEmpty().replace(Regex("\\s*,?\\s*&\\s*"),", ")
    val looser=(params-"al")+("a" to artist)
    return looser.takeIf{it!=params.filterValues(String::isNotBlank)}
}
internal fun desktopLyricsSources(http:LyricsHttpTransport):List<LyricsSource> {
    fun candidate(query:LyricsQuery,raw:String,format:String,source:String,url:String,id:String=source,instrumental:Boolean=false)=
        LyricsCandidate(id,query.track.title,query.track.artist,query.track.durationMs,raw,format,source,url,instrumental)
    fun betterParameters(query:LyricsQuery)=mapOf("s" to lyricsQueryTitle(query.track.title),"a" to query.track.artist,"al" to query.track.album,"d" to ((query.track.durationMs+500)/1000).toString())
    suspend fun better(query:LyricsQuery,path:String,source:String,format:String,field:String,loosen:Boolean=false):LyricsSourceAnswer {
        val parameters=betterParameters(query);val url="https://api.betterlyrics.org$path"
        val row=(http.request(url,parameters)?:if(loosen)betterLyricsLooserQuery(parameters)?.let{http.request(url,it)}else null) as? JsonObject
        val score=row?.get("score")?.jsonPrimitive?.doubleOrNull
        val raw=row?.get(field)?.jsonPrimitive?.contentOrNull?.takeIf{it.isNotBlank()&&(score==null||score>=.8)}?:return LyricsSourceAnswer()
        return LyricsSourceAnswer(candidate(query,raw,format,source,"https://betterlyrics.org"))
    }
    fun lrclibCandidate(row:JsonObject,query:LyricsQuery):LyricsCandidate? {
        val score=lyricsMatchScore(query.track,row["trackName"]?.jsonPrimitive?.contentOrNull.orEmpty(),row["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty(),((row["duration"]?.jsonPrimitive?.doubleOrNull?:0.0)*1000).toLong())
        if(score<=0)return null
        val id=row["id"]?.jsonPrimitive?.longOrNull?.toString()?:"exact"
        val url=if(id=="exact")"https://lrclib.net"else "https://lrclib.net/lyrics/$id"
        val synced=row["syncedLyrics"]?.jsonPrimitive?.contentOrNull?.takeIf{it.isNotBlank()}
        val plain=row["plainLyrics"]?.jsonPrimitive?.contentOrNull?.takeIf{it.isNotBlank()}
        val instrumental=row["instrumental"]?.jsonPrimitive?.booleanOrNull==true
        return if(synced!=null)candidate(query,synced,"lrc","LRCLIB",url,id)
        else if(instrumental)candidate(query,"","txt","LRCLIB",url,id,true)
        else plain?.let{candidate(query,it,"txt","LRCLIB",url,id)}
    }
    return listOf(
        DesktopLyricsSource("Better Lyrics",3){better(it,"/getLyrics","Better Lyrics","ttml","ttml",true)},
        DesktopLyricsSource("Better Lyrics · QQ",3){better(it,"/qq/getLyrics","Better Lyrics · QQ","qrc","lyrics")},
        DesktopLyricsSource("NetEase Cloud Music",3){query->
            val search=http.request("https://music.163.com/api/search/get",mapOf("s" to "${lyricsQueryTitle(query.track.title)} ${query.track.artist}","type" to "1","limit" to "10","offset" to "0")) as? JsonObject
            checkNetEaseResponse(search)
            val songs=(search?.get("result") as? JsonObject)?.get("songs") as? JsonArray
            var found:LyricsCandidate?=null;var quality=-1
            for(row in songs.orEmpty().take(10).mapNotNull{it as? JsonObject}.filter{netEaseMatchScore(it,query.track)>0}.sortedByDescending{netEaseMatchScore(it,query.track)}.take(3)){
                val id=row["id"]?.jsonPrimitive?.contentOrNull?.takeIf{it.matches(Regex("[0-9]{1,24}"))}?:continue
                val answer=http.request("https://music.163.com/api/song/lyric",mapOf("id" to id,"lv" to "-1","kv" to "-1","tv" to "-1","yv" to "-1")) as? JsonObject
                checkNetEaseResponse(answer)
                val url="https://music.163.com/song?id=$id"
                val yrc=(answer?.get("yrc") as? JsonObject)?.get("lyric")?.jsonPrimitive?.contentOrNull
                val lrc=(answer?.get("lrc") as? JsonObject)?.get("lyric")?.jsonPrimitive?.contentOrNull
                val word=yrc?.let{parseNetEaseYrc(it,query.track.durationMs,url)}
                val doc=word?:lrc?.let{parseLrc(it,query.track.durationMs,"NetEase Cloud Music",url)}
                if(doc!=null&&doc.quality>quality){quality=doc.quality;found=candidate(query,if(word!=null)checkNotNull(yrc)else checkNotNull(lrc),if(word!=null)"yrc"else "lrc","NetEase Cloud Music",url,id)}
                if(quality==3)break
            }
            LyricsSourceAnswer(found)
        },
        DesktopLyricsSource(LRC_RED_SOURCE,3){query->
            val result=http.request("https://lrc.red/search.json",mapOf("q" to "${lyricsQueryTitle(query.track.title)} ${query.track.artist}"))
            val url=lrcRedDocumentUrl(lrcRedBestIsrc(result,query.track))
            val raw=url?.let{http.request(it,raw=true)?.jsonPrimitive?.contentOrNull}
            LyricsSourceAnswer(if(raw!=null)candidate(query,raw,"ttml",LRC_RED_SOURCE,checkNotNull(url))else null)
        },
        DesktopLyricsSource("Better Lyrics · Kugou",2){better(it,"/kugou/getLyrics","Better Lyrics · Kugou","lrc","lyrics")},
        DesktopLyricsSource("LRCLIB",2){query->
            val parameters=buildMap{put("track_name",lyricsQueryTitle(query.track.title));put("artist_name",query.track.artist);put("duration",(query.track.durationMs/1000.0).toString());if(query.track.album.isNotBlank())put("album_name",query.track.album)}
            val exact=(http.request("https://lrclib.net/api/get",parameters) as? JsonObject)?.let{lrclibCandidate(it,query)}
            if(exact!=null)LyricsSourceAnswer(exact)else {
                val rows=(http.request("https://lrclib.net/api/search",parameters.filterKeys{it!="duration"}) as? JsonArray).orEmpty().take(100).mapNotNull{it as? JsonObject}
                val matches=rows.mapNotNull{row->lrclibCandidate(row,query)?.let{it to lyricsMatchScore(query.track,row["trackName"]?.jsonPrimitive?.contentOrNull.orEmpty(),row["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty(),((row["duration"]?.jsonPrimitive?.doubleOrNull?:0.0)*1000).toLong())}}.distinctBy{it.first.id}.sortedByDescending{it.second}
                if(matches.size>1&&matches[0].second-matches[1].second<.01)LyricsSourceAnswer(ambiguous=matches.take(20).map{it.first})else LyricsSourceAnswer(matches.firstOrNull()?.first)
            }
        },
        DesktopLyricsSource("YouTube Music",2){http.youtube(it)},
        DesktopLyricsSource("Lyrics.ovh",0){query->
            fun segment(value:String)=java.net.URLEncoder.encode(value,Charsets.UTF_8).replace("+","%20")
            val url="https://api.lyrics.ovh/v1/${segment(query.track.artist.take(220))}/${segment(lyricsQueryTitle(query.track.title).take(220))}"
            val row=http.request(url) as? JsonObject
            LyricsSourceAnswer(row?.get("lyrics")?.jsonPrimitive?.contentOrNull?.takeIf{it.isNotBlank()}?.let{candidate(query,it,"txt","Lyrics.ovh","https://lyrics.ovh")})
        }
    )
}
