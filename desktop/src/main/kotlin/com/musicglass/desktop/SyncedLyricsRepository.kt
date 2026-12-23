package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/**
 * Owner, 30 November (0.45.0): the desktop's lyrics default to +0.2 s, the same as the phone's (this replaces the
 * 20 November 0 s default, bug 17). Only a timing the owner set (the preferences row) moves them; the offset cached beside
 * each document is not a choice and is ignored.
 */
internal const val DESKTOP_LYRICS_OFFSET_MS = 200L

internal data class LyricsCandidate(val id:String,val title:String,val artist:String,val durationMs:Long,val raw:String,val format:String,val source:String,val url:String,val instrumental:Boolean=false)

internal sealed interface LyricsLoadState {
    data object Idle:LyricsLoadState
    data object Loading:LyricsLoadState
    data object NoLyrics:LyricsLoadState
    data class Loaded(val document:LyricsDocument,val offsetMs:Long=0,val romanized:Boolean=false,val cached:Boolean=false,val romanMode:LyricsRomanMode=if(romanized)LyricsRomanMode.Romanized else LyricsRomanMode.Original,val findingFiner:Boolean=false,val documentId:String="",val transient:Boolean=false,val downloaded:Boolean=false):LyricsLoadState
    data class Ambiguous(val candidates:List<LyricsCandidate>):LyricsLoadState{val count get()=candidates.size}
    data class Failed(val message:String):LyricsLoadState
}

/** Local sidecars and scoped persisted documents. This repository performs no network requests. */
internal class SyncedLyricsRepository(private val store:SqliteLibraryRepository,private val nowMs:()->Long={System.currentTimeMillis()},private val downloadReceipt:DownloadJob?=null){
    private val cache=LyricsCacheRepository(store,nowMs)
    fun cachedBytes():Long=cache.networkBytes()
    fun clearCached(){cache.clearAllNetwork()}
    suspend fun load(song:SongItem,allowCached:Boolean=true):LyricsLoadState=withContext(Dispatchers.IO){
        song.sourcePath?.let{source->
            val audio=File(source)
            for(format in listOf("ttml","lrc","txt")){
                val file=File(audio.parentFile,audio.nameWithoutExtension+".$format")
                if(file.isFile){
                    require(file.length()<=1_000_000){"Lyrics file exceeds size limit"}
                    return@withContext accept(song,decodeTextFile(file.readBytes()),format,"Local ${format.uppercase()}",file.name)
                }
            }
        }
        (if(allowCached)cached(song)else downloaded(song))?:LyricsLoadState.NoLyrics
    }
    private fun key(song:SongItem)=LyricsCacheRepository.recordingKey(song.scope,song.id,song.title,song.artist,song.album,song.durationMs)
    fun forDownload(job:DownloadJob):SyncedLyricsRepository {
        require(job.state==DownloadState.Complete&&job.sha256!=null)
        return SyncedLyricsRepository(store,nowMs,job)
    }
    private fun writable():Boolean=downloadReceipt?.let{expected->DownloadRepository(store).get(expected.scope,expected.trackId)?.let{it.state==DownloadState.Complete&&it.sha256==expected.sha256}==true}?:true
    private fun network(song:SongItem):LyricsCacheRepository.Entry? {
        val entry=cache.get(song.scope,song.id)?:return null
        val value=runCatching{Json.parseToJsonElement(entry.payload).jsonObject}.getOrNull()?:return null
        val local=value["source"]?.jsonPrimitive?.contentOrNull?.startsWith("Local ")==true
        if(!local&&nowMs()-entry.fetchedMs>LyricsCacheRepository.NETWORK_LIFETIME_MS){cache.removeNetwork(song.scope,song.id);return null}
        val identity=value["recordingKey"]?.jsonPrimitive?.contentOrNull
        if(identity!=null&&identity!=key(song))return null
        // Legacy v1 rows are scoped to the old track id; a recorded metadata mismatch must not be rebound.
        if(identity==null){val record=store.get(song.scope,song.id);if(record!=null&&key(song)!=LyricsCacheRepository.recordingKey(record.scope,record.id,record.title,record.artist,record.album,record.durationMs))return null}
        return entry
    }
    private fun decode(song:SongItem,entry:LyricsCacheRepository.Entry,downloaded:Boolean):LyricsLoadState.Loaded?=runCatching{
        require(entry.payload.toByteArray(Charsets.UTF_8).size<=LyricsCacheRepository.MAX_PAYLOAD_BYTES)
        val value=Json.parseToJsonElement(entry.payload).jsonObject;require(value.getValue("v").jsonPrimitive.int in 1..2)
        val parsed=parse(song,value.getValue("raw").jsonPrimitive.content,value.getValue("format").jsonPrimitive.content,value.getValue("source").jsonPrimitive.content,value.getValue("url").jsonPrimitive.content)?:return null
        val doc=parsed.copy(instrumental=value["instrumental"]?.jsonPrimitive?.booleanOrNull?:false)
        val preferences=cache.preferences(song.scope,song.id)
        val mode=preferences?.romanMode?.let{LyricsRomanMode.valueOf(it)}?:value["romanMode"]?.jsonPrimitive?.content?.let{runCatching{LyricsRomanMode.valueOf(it)}.getOrNull()}?:if(value["romanized"]?.jsonPrimitive?.booleanOrNull==true)LyricsRomanMode.Romanized else LyricsRomanMode.Original
        LyricsLoadState.Loaded(doc,preferences?.offsetMs?:DESKTOP_LYRICS_OFFSET_MS,mode!=LyricsRomanMode.Original,true,mode,documentId=LyricsCacheRepository.documentId(song.scope,song.id,entry.payload),downloaded=downloaded)
    }.getOrNull()
    fun downloaded(song:SongItem):LyricsLoadState.Loaded?=cache.downloaded(song.scope,song.id)?.let{decode(song,it,true)}
    fun cached(song:SongItem):LyricsLoadState.Loaded? {
        val offline=downloaded(song)
        val online=network(song)?.let{decode(song,it,false)}
        if(offline==null)return online
        val better=online!=null&&(online.document.quality>offline.document.quality||
            (lyricsTitleNamesGuest(song.title)&&offline.document.source in LYRICS_UNCHECKED_SOURCES&&online.document.source !in LYRICS_UNCHECKED_SOURCES))
        if(better){
            if(writable())cache.retainForDownload(song.scope,song.id)
            return online.copy(downloaded=cache.downloaded(song.scope,song.id)?.let{LyricsCacheRepository.documentId(song.scope,song.id,it.payload)==online.documentId}==true)
        }
        return offline
    }
    fun savedDocument(song:SongItem,payload:String):LyricsDocument?=runCatching {
        val value=Json.parseToJsonElement(payload).jsonObject
        require(value.getValue("v").jsonPrimitive.int in 1..2 && payload.toByteArray(Charsets.UTF_8).size<=LyricsCacheRepository.MAX_PAYLOAD_BYTES)
        parse(song,value.getValue("raw").jsonPrimitive.content,value.getValue("format").jsonPrimitive.content,value.getValue("source").jsonPrimitive.content,value.getValue("url").jsonPrimitive.content,enrich=false)
            ?.copy(instrumental=value["instrumental"]?.jsonPrimitive?.booleanOrNull?:false)
    }.getOrNull()
    fun accept(song:SongItem,raw:String,format:String,source:String,url:String,instrumental:Boolean=false,markSearched:Boolean=true):LyricsLoadState=store.transaction {
        if(!writable())return@transaction LyricsLoadState.Failed("The download changed before its lyrics completed")
        require(raw.length<=1_000_000)
        val parsed=parse(song,raw,format,source,url)?:return@transaction LyricsLoadState.Failed("Lyrics document is malformed or exceeds parsing bounds")
        val doc=parsed.copy(instrumental=instrumental)
        val previous=cached(song);val offline=downloaded(song)
        val preferences=cache.preferences(song.scope,song.id)
        val offset=preferences?.offsetMs?:previous?.offsetMs?:DESKTOP_LYRICS_OFFSET_MS
        val mode=preferences?.romanMode?.let{LyricsRomanMode.valueOf(it)}?:previous?.romanMode?:LyricsRomanMode.Original
        val payload=buildJsonObject{put("v",2);put("recordingKey",key(song));put("checkedAtMs",if(markSearched)nowMs()else checkedAtMs(song));put("instrumental",instrumental);put("raw",raw);put("format",format);put("source",source);put("url",url);put("offset",offset);put("romanized",mode!=LyricsRomanMode.Original);put("romanMode",mode.name)}.toString()
        val retain=offline==null||source.startsWith("Local ")||lyricsReplaces(doc,offline.document,0,2000,lyricsTitleNamesGuest(song.title))
        cache.put(song.scope,song.id,payload,nowMs(),retainDownload=retain)
        if(markSearched)cache.markChecked(song.scope,song.id,key(song),nowMs())
        LyricsLoadState.Loaded(doc,offset,mode!=LyricsRomanMode.Original,romanMode=mode,documentId=LyricsCacheRepository.documentId(song.scope,song.id,payload),downloaded=cache.downloaded(song.scope,song.id)?.payload==payload)
    }
    /** A selected source is a presentation answer, never an automatic-cache or download write. */
    fun preview(song:SongItem,candidate:LyricsCandidate):LyricsLoadState.Loaded? {
        require(candidate.raw.length<=1_000_000 && candidate.url.length<=4096)
        val doc=document(song,candidate)?:return null
        val preferences=cached(song)
        val id="manual:"+java.security.MessageDigest.getInstance("SHA-256").digest(listOf(candidate.source,candidate.raw,candidate.format,candidate.url,candidate.instrumental.toString()).joinToString("\u0000").toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
        return LyricsLoadState.Loaded(doc,preferences?.offsetMs?:DESKTOP_LYRICS_OFFSET_MS,romanMode=preferences?.romanMode?:LyricsRomanMode.Original,documentId=id,transient=true)
    }
    fun preferences(song:SongItem,offset:Long,romanized:Boolean,mode:LyricsRomanMode?=null,expectedDocumentId:String?=null):LyricsLoadState.Loaded=store.transaction {
        val selected=checkNotNull(cached(song)){"No lyrics document selected"}
        val id=expectedDocumentId?:selected.documentId
        check(id==selected.documentId){"Lyrics changed; reopen the timing tools"}
        cache.setPreferences(song.scope,song.id,id,offset,(mode?:if(romanized)LyricsRomanMode.Romanized else LyricsRomanMode.Original).name)
        checkNotNull(cached(song))
    }
    fun nudge(song:SongItem,delta:Long,expectedDocumentId:String?):LyricsLoadState.Loaded=store.transaction {
        require(delta in -100..100)
        val current=checkNotNull(cached(song)){"No lyrics document selected"}
        preferences(song,(current.offsetMs+delta).coerceIn(-5000,5000),current.romanized,current.romanMode,expectedDocumentId)
    }
    private fun checkedAtMs(song:SongItem):Long=cache.checkedAt(song.scope,song.id,key(song))?:0L
    fun refreshDue(song:SongItem,document:LyricsDocument):Boolean {
        if(document.source.startsWith("Local "))return false
        val online=cache.networkFetchedAt(song.scope,song.id)
        val offline=cache.downloadFetchedAt(song.scope,song.id)
        if(online!=null&&nowMs()-online>LyricsCacheRepository.NETWORK_LIFETIME_MS)return true
        if(document.instrumental)return false
        val uncertain=lyricsTitleNamesGuest(song.title)&&document.source in LYRICS_UNCHECKED_SOURCES
        if(document.wordTimed&&!uncertain)return false
        if(online==null&&offline==null)return false
        // Unlike Android's final JSON write, desktop can persist an interim line answer before cancellation.
        // Only a completed search marker may suppress another word/version check.
        val completed=cache.checkedAt(song.scope,song.id,key(song))?:return true
        return nowMs()-completed>=12*3600_000L
    }
    fun markSearched(song:SongItem)=store.transaction{
        if(!writable())return@transaction
        cache.markChecked(song.scope,song.id,key(song),nowMs())
        val entry=cache.get(song.scope,song.id)?:return@transaction
        val values=Json.parseToJsonElement(entry.payload).jsonObject.toMutableMap().apply{put("checkedAtMs",JsonPrimitive(nowMs()))}
        cache.put(song.scope,song.id,JsonObject(values).toString(),entry.fetchedMs,retainDownload=false)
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
