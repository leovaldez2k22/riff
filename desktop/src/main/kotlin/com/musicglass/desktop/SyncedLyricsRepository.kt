package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

internal data class LyricsCandidate(val id:String,val title:String,val artist:String,val durationMs:Long,val raw:String,val format:String,val source:String,val url:String,val instrumental:Boolean=false)

internal sealed interface LyricsLoadState {
    data object Idle:LyricsLoadState
    data object Loading:LyricsLoadState
    data object NoLyrics:LyricsLoadState
    data class Loaded(val document:LyricsDocument,val offsetMs:Long=0,val romanized:Boolean=false,val cached:Boolean=false,val romanMode:LyricsRomanMode=if(romanized)LyricsRomanMode.Romanized else LyricsRomanMode.Original,val findingFiner:Boolean=false,val documentId:String="",val transient:Boolean=false):LyricsLoadState
    data class Ambiguous(val candidates:List<LyricsCandidate>):LyricsLoadState{val count get()=candidates.size}
    data class Failed(val message:String):LyricsLoadState
}

/** Local sidecars and scoped persisted documents. This repository performs no network requests. */
internal class SyncedLyricsRepository(private val store:SqliteLibraryRepository,private val nowMs:()->Long={System.currentTimeMillis()}){
    private val cache=LyricsCacheRepository(store)
    suspend fun load(song:SongItem,allowCached:Boolean=true):LyricsLoadState=withContext(Dispatchers.IO){
        song.sourcePath?.let{source->
            val audio=File(source)
            for(format in listOf("ttml","lrc","txt")){
                val file=File(audio.parentFile,audio.nameWithoutExtension+".$format")
                if(file.isFile){
                    require(file.length()<=1_000_000){"Lyrics file exceeds size limit"}
                    return@withContext accept(song,file.readText(),format,"Local ${format.uppercase()}",file.name)
                }
            }
        }
        (if(allowCached)cached(song)else null)?:LyricsLoadState.NoLyrics
    }
    fun cached(song:SongItem):LyricsLoadState.Loaded?=cache.get(song.scope,song.id)?.let{entry->try{
        val value=Json.parseToJsonElement(entry.payload).jsonObject;require(value.getValue("v").jsonPrimitive.int==1)
        val parsed=parse(song,value.getValue("raw").jsonPrimitive.content,value.getValue("format").jsonPrimitive.content,value.getValue("source").jsonPrimitive.content,value.getValue("url").jsonPrimitive.content)?:return@let null
        val doc=parsed.copy(instrumental=value["instrumental"]?.jsonPrimitive?.booleanOrNull?:false)
        LyricsLoadState.Loaded(doc,value["offset"]?.jsonPrimitive?.long?:200,value["romanized"]?.jsonPrimitive?.boolean?:false,true,value["romanMode"]?.jsonPrimitive?.content?.let{runCatching{LyricsRomanMode.valueOf(it)}.getOrNull()}?:if(value["romanized"]?.jsonPrimitive?.boolean==true)LyricsRomanMode.Romanized else LyricsRomanMode.Original,documentId=LyricsCacheRepository.documentId(song.scope,song.id,entry.payload))
    }catch(_:Exception){null}}
    fun savedDocument(song:SongItem,payload:String):LyricsDocument?=runCatching {
        val value=Json.parseToJsonElement(payload).jsonObject
        require(value.getValue("v").jsonPrimitive.int==1 && payload.length<=2*1024*1024)
        parse(song,value.getValue("raw").jsonPrimitive.content,value.getValue("format").jsonPrimitive.content,value.getValue("source").jsonPrimitive.content,value.getValue("url").jsonPrimitive.content,enrich=false)
            ?.copy(instrumental=value["instrumental"]?.jsonPrimitive?.booleanOrNull?:false)
    }.getOrNull()
    fun accept(song:SongItem,raw:String,format:String,source:String,url:String,instrumental:Boolean=false,markSearched:Boolean=true):LyricsLoadState=store.transaction {
        require(raw.length<=1_000_000)
        val parsed=parse(song,raw,format,source,url)?:return@transaction LyricsLoadState.Failed("Lyrics document is malformed or exceeds parsing bounds")
        val doc=parsed.copy(instrumental=instrumental)
        val previous=cached(song)
        val payload=buildJsonObject{put("v",1);put("checkedAtMs",if(markSearched)nowMs()else checkedAtMs(song));put("instrumental",instrumental);put("raw",raw);put("format",format);put("source",source);put("url",url);put("offset",previous?.offsetMs?:200);put("romanized",previous?.romanized?:false);put("romanMode",previous?.romanMode?.name?:LyricsRomanMode.Original.name)}
        cache.put(song.scope,song.id,payload.toString())
        LyricsLoadState.Loaded(doc,previous?.offsetMs?:200,previous?.romanized?:false,romanMode=previous?.romanMode?:LyricsRomanMode.Original,documentId=LyricsCacheRepository.documentId(song.scope,song.id,payload.toString()))
    }
    /** A selected source is a presentation answer, never an automatic-cache or download write. */
    fun preview(song:SongItem,candidate:LyricsCandidate):LyricsLoadState.Loaded? {
        require(candidate.raw.length<=1_000_000 && candidate.url.length<=4096)
        val doc=document(song,candidate)?:return null
        val preferences=cached(song)
        val id="manual:"+java.security.MessageDigest.getInstance("SHA-256").digest(listOf(candidate.source,candidate.raw,candidate.format,candidate.url,candidate.instrumental.toString()).joinToString("\u0000").toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
        return LyricsLoadState.Loaded(doc,preferences?.offsetMs?:200,romanMode=preferences?.romanMode?:LyricsRomanMode.Original,documentId=id,transient=true)
    }
    fun preferences(song:SongItem,offset:Long,romanized:Boolean,mode:LyricsRomanMode?=null,expectedDocumentId:String?=null):LyricsLoadState.Loaded {
        val entry=checkNotNull(cache.get(song.scope,song.id)){"No lyrics document selected"}
        val id=expectedDocumentId?:LyricsCacheRepository.documentId(song.scope,song.id,entry.payload)
        cache.setPreferences(song.scope,song.id,id,offset,(mode?:if(romanized)LyricsRomanMode.Romanized else LyricsRomanMode.Original).name)
        return checkNotNull(cached(song))
    }
    fun nudge(song:SongItem,delta:Long,expectedDocumentId:String?):LyricsLoadState.Loaded=store.transaction {
        require(delta in -100..100)
        val current=checkNotNull(cached(song)){"No lyrics document selected"}
        preferences(song,(current.offsetMs+delta).coerceIn(-5000,5000),current.romanized,current.romanMode,expectedDocumentId)
    }
    private fun checkedAtMs(song:SongItem):Long=cache.get(song.scope,song.id)?.let{entry->runCatching{Json.parseToJsonElement(entry.payload).jsonObject["checkedAtMs"]?.jsonPrimitive?.longOrNull?:0L}.getOrNull()}?:0L
    fun refreshDue(song:SongItem,document:LyricsDocument):Boolean {
        if(document.instrumental||document.source.startsWith("Local ")||cache.get(song.scope,song.id)==null)return false
        val uncertain=lyricsTitleNamesGuest(song.title)&&document.source in LYRICS_UNCHECKED_SOURCES
        return (!document.wordTimed||uncertain)&&nowMs()-checkedAtMs(song)>=12*3600_000L
    }
    fun markSearched(song:SongItem)=store.transaction{
        val entry=cache.get(song.scope,song.id)?:return@transaction
        val values=Json.parseToJsonElement(entry.payload).jsonObject.toMutableMap().apply{put("checkedAtMs",JsonPrimitive(nowMs()))}
        cache.put(song.scope,song.id,JsonObject(values).toString(),entry.fetchedMs)
    }
    fun document(song:SongItem,candidate:LyricsCandidate):LyricsDocument?=parse(song,candidate.raw,candidate.format,candidate.source,candidate.url)?.copy(instrumental=candidate.instrumental)
    private fun parse(song:SongItem,raw:String,format:String,source:String,url:String,enrich:Boolean=true):LyricsDocument? {
        val duration=song.durationMs.takeIf{it>0}?:86_400_000
        val doc=when(format){
            "ttml"->parseTtml(raw,duration,source)?.copy(sourceUrl=url)
            "lrc"->parseLrc(raw,duration,source,url)
            "qrc"->parseQrc(raw,duration,song.title,song.artist)
            "yrc"->parseNetEaseYrc(raw,duration,url)
            "netease"->netEaseLyrics(Json.parseToJsonElement(raw).jsonObject,duration,url.substringAfter("id="))
            "youtube"->parseYoutubeLyrics(Json.parseToJsonElement(raw),duration)
            "txt"->LyricsDocument(source,url,raw.lineSequence().take(2000).filterNot(::lyricCredit).map{LyricLine(-1,-1,it.take(16384))}.toList())
            else->null
        }?:return null
        val filtered=doc.withoutTitleLine(LyricsTrack(song.id,song.title,song.artist,song.album,song.durationMs))
        val enriched=if(enrich)DesktopLyricsRomanize.enrich(filtered)else filtered
        return if(song.durationMs==0L)enriched.copy(lines=enriched.lines.mapIndexed{index,line->if(index==doc.lines.lastIndex&&line.startMs>=0&&!line.knownEnd)line.copy(endMs=Long.MAX_VALUE)else line})else enriched
    }
}
