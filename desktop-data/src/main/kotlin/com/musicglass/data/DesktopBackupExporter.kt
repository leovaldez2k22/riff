package com.musicglass.data

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*

/** Only Android schema-1 records travel. No session, credentials, file locations or audio bytes are read. */
data class ExportResult(val counts:Map<String,Int>,val skipped:Map<String,Int>,val bytes:Long)

class DesktopBackupExporter(private val store:SqliteLibraryRepository,
    private val deviceRecords:List<BackupDeviceRecord> = emptyList(),private val now:()->Long=System::currentTimeMillis,
    private val cancelled:()->Boolean={false},private val checkpoint:(String)->Unit={},
    private val maxBytes:Long=AndroidBackupImporter.MAX_BYTES) {
    private val video=Regex("[A-Za-z0-9_-]{11}")
    private val id=Regex("[A-Za-z0-9_-]{1,64}")
    private val event=Regex("[A-Za-z0-9-]{1,80}")
    private fun digest(scope:String):String?=scope.removePrefix("account_android_").takeIf{scope.startsWith("account_android_")&&it.matches(Regex("[0-9a-f]{64}|[0-9a-f]{32}"))}?.let{if(it.length==64)"s2_$it"else it}
    private fun artwork(url:String?):String?=url?.let{address->runCatching{java.net.URI(address).takeIf{it.scheme=="https"&&it.rawQuery==null&&it.rawFragment==null&&it.rawUserInfo==null&&it.port==-1&&it.host?.let{h->h in setOf("ytimg.com","ggpht.com","googleusercontent.com")||listOf(".ytimg.com",".ggpht.com",".googleusercontent.com").any(h::endsWith)}==true&&url.length<=512}?.toString()}.getOrNull()}
    private fun JsonObject.text(k:String)=(this[k] as? JsonPrimitive)?.takeIf{it.isString}?.content.orEmpty()
    private fun pin(o:JsonObject):JsonObject? {
        val v=o.text("id").takeIf{it.matches(video)};val page=o.text("browse").takeIf{it.matches(Regex("[A-Za-z0-9_-]{1,128}"))}
        if(v==null&&page==null)return null
        return buildJsonObject{
            put("t","pin");put("title",o.text("title").take(180));put("subtitle",o.text("subtitle").take(180))
            put("kind",o.text("kind").takeIf{it in setOf("Song","Episode","Album","Artist","Playlist","Podcast")}?:if(v!=null)"Song"else"Playlist")
            v?.let{put("id",it)};page?.let{put("browse",it)}
            artwork(o.text("artwork"))?.let{put("artwork",it)}
            listOf("artistId","albumId").forEach{k->o.text(k).takeIf{it.matches(id)}?.let{put(k,it)}}
            o.text("album").takeIf{it.isNotBlank()}?.let{put("album",it.take(180))}
        }
    }
    suspend fun export(destination:File):ExportResult=withContext(Dispatchers.IO){
        val context=currentCoroutineContext()
        fun active(){context.ensureActive();if(cancelled())throw CancellationException("Export cancelled")}
        active()
        val target=destination.canonicalFile
        require(!target.toPath().startsWith(store.directory.canonicalFile.toPath())){"Choose a destination outside library storage"}
        val parent=target.parentFile;require(parent?.isDirectory==true){"Export folder is unavailable"}
        val temporary=Files.createTempFile(parent.toPath(),".riff-export-",".tmp").toFile()
        val counts=linkedMapOf<String,Int>();val skipped=linkedMapOf<String,Int>();var bytes=0L;var records=0
        fun skip(type:String,n:Int=1){if(n>0)skipped[type]=(skipped[type]?:0)+n}
        try{
            temporary.outputStream().use{raw->raw.buffered(65536).use{out->
                fun line(o:JsonObject){active();val text=o.toString();check(text.length<=AndroidBackupImporter.MAX_LINE){"Export line exceeds Android limit"};val encoded=(text+"\n").toByteArray(Charsets.UTF_8);bytes+=encoded.size;check(bytes<=maxBytes){"Export exceeds file limit"};out.write(encoded)}
                val admitted=hashMapOf<String,Int>();var ownerKey=""
                fun put(type:String,o:JsonObject,cap:Int=2000,key:String=type){
                    val bucket=ownerKey+":"+key;val n=admitted[bucket]?:0
                    if(n>=cap){skip(type);return};admitted[bucket]=n+1
                    check(++records<AndroidBackupImporter.MAX_RECORDS-65){"Export contains too many records"}
                    line(o);counts[type]=(counts[type]?:0)+1
                }
                line(buildJsonObject{put("riff","local-data");put("schema",1);put("exported_at",now());put("app","Riff Desktop")})
                store.withDatabaseRead{store.readSnapshot{
                    val scopes=(listOf(Scopes.LOCAL,Scopes.GUEST)+store.query("SELECT scope FROM history_occurrence UNION SELECT scope FROM playlist UNION SELECT scope FROM download_job UNION SELECT scope FROM never_play UNION SELECT scope FROM episode_progress"){it.getString(1)}+deviceRecords.map{it.scope}).distinct().sortedWith(compareBy<String>{when(it){Scopes.LOCAL->0;Scopes.GUEST->1;else->2}}.thenBy{it})
                    var owners=0
                    for(scope in scopes){
                        active();ownerKey=scope
                        val account=digest(scope);val supported=scope in setOf(Scopes.LOCAL,Scopes.GUEST)||account!=null
                        if(!supported||owners>=64){
                            val n=store.query("SELECT (SELECT count(*) FROM history_occurrence WHERE scope=?)+(SELECT count(*) FROM playlist_entry WHERE scope=?)+(SELECT count(*) FROM download_job WHERE scope=?)+(SELECT count(*) FROM never_play WHERE scope=?)+(SELECT count(*) FROM episode_progress WHERE scope=?)",scope,scope,scope,scope,scope){it.getInt(1)}.single()+deviceRecords.count{it.scope==scope}
                            skip("unmapped_owner",n);continue
                        }
                        owners++
                        line(buildJsonObject{put("t","owner");put("kind",when(scope){Scopes.LOCAL->"device";Scopes.GUEST->"guest";else->"provider"});account?.let{put("id",it)}})
                        if(scope!=Scopes.LOCAL)NeverPlayRepository(store).entries(scope).forEach{e->put("never_play",buildJsonObject{put("t","never_play");put("key",e.key);put("artist",e.artist);put("name",e.name.take(180));put("at",e.at)},1000)}
                        if(scope!=Scopes.LOCAL)EpisodeProgressRepository(store).all(listOf(scope)).forEach{e->
                            if(e.episodeId.matches(video)&&e.durationMs in 1..604_800_000L&&e.positionMs in 0..e.durationMs&&e.updatedMs in 0..now()+86_400_000L){
                                val tr=store.get(scope,"youtube:"+e.episodeId)
                                put("episode",buildJsonObject{
                                    put("t","episode");put("id",e.episodeId);put("title",(tr?.title?:"").take(180));put("show",(tr?.artist?:"").take(180))
                                    put("place",e.positionMs);put("length",e.durationMs);put("finished",e.completed);put("at",e.updatedMs)
                                    e.showId?.takeIf{it.matches(id)}?.let{put("show_id",it)}
                                    artwork(tr?.artworkUrl)?.let{put("artwork",it)}
                                },500)
                            }else skip("episode")
                        }
                        for(record in deviceRecords.filter{it.scope==scope})when(record.type){
                            "setting"->{val name=record.value.text("k");val value=record.value["v"] as? JsonPrimitive
                                if(scope!=Scopes.LOCAL||value==null||AndroidBackupSettings.value(name,value)==null)skip("setting")
                                else put("setting",buildJsonObject{put("t","setting");put("k",name);put("v",value)},128)}
                            "pin"->{val value=if(scope==Scopes.LOCAL)pin(record.value)else null;if(value==null)skip("pin")else put("pin",value,27)}
                            "search"->{val q=record.value.text("q");if(scope==Scopes.LOCAL||q.isBlank()||q.length>160)skip("search")else put("search",buildJsonObject{put("t","search");put("q",q)},20)}
                            else->skip("device_record")
                        }
                        store.forEachRow("SELECT h.*,t.title,t.artist,t.duration_ms,t.artwork_url,t.is_episode FROM history_occurrence h JOIN track t ON t.scope=h.scope AND t.id=h.track_id WHERE h.scope=? ORDER BY h.started_ms DESC,h.occurrence",scope){r->
                            val track=r.getString("track_id");val local=scope==Scopes.LOCAL&&track.matches(Regex("android:local:[0-9]{1,19}"))
                            val media=if(local)track.removePrefix("android:")else if(scope!=Scopes.LOCAL&&track.startsWith("youtube:")&&track.removePrefix("youtube:").matches(video))"yt:"+track.removePrefix("youtube:")else null
                            val at=r.getLong("started_ms");val e=r.getString("occurrence")
                            if(media==null||!e.matches(event)||at !in 1..now()+86_400_000L)skip("play")else put("play",buildJsonObject{
                                put("t","play");put("e",e);put("id",media);put("title",r.getString("title").take(180));put("artist",r.getString("artist").take(180));put("at",at)
                                val duration=if(r.getInt("estimated")==1)(r.getObject("import_duration_ms") as? Number)?.toLong()else r.getLong("duration_ms")
                                duration?.takeIf{it in 0..604_800_000L}?.let{put("dur",it)}
                                if(!local)artwork(r.getString("artwork_url"))?.let{put("artwork",it)}
                                if(r.getInt("is_episode")==1)put("music",false)
                            },100000)
                        }
                        // L1 (23 December 2026): the format has no place for playlists that belong to the device, so the ones made on
                        // this PC travel with the signed-out lists, marked; Riff for Windows puts them back where they were.
                        val lists=PlaylistRepository(store).list(scope).filter{it.remoteId==null&&it.id !in setOf("android-favorites","android-playlist","android-recents")}
                            .map{it to it.id}+if(scope==Scopes.GUEST)PlaylistRepository(store).list(Scopes.LOCAL).filter{it.remoteId==null}.map{it to pcListId(it.id)}else emptyList()
                        if(scope!=Scopes.LOCAL)for((p,pid) in lists) {
                            if(!pid.matches(Regex("[A-Za-z0-9-]{1,64}")))continue
                            put("phone_list",buildJsonObject{put("t","phone_list");put("pid",pid);put("name",p.title.take(300));put("at",p.updatedMs.coerceIn(0,now()+86_400_000))},200)
                            for(e in PlaylistRepository(store).entries(p.scope,p.id,5000)){
                                val t=e.track;val v=t.id.removePrefix("youtube:")
                                if(t.sourceKind!="youtube"||!t.id.startsWith("youtube:")||!v.matches(video)){skip("phone_song");continue}
                                put("phone_song",buildJsonObject{put("t","phone_song");put("pid",pid);put("id",v);put("title",t.title.take(180));put("artist",t.artist.take(180));t.artistId?.takeIf{it.matches(id)}?.let{put("artistId",it)}},200000)
                            }
                        }
                        store.forEachRow("SELECT p.id AS list_id,e.entry_id,t.* FROM playlist p JOIN playlist_entry e ON e.scope=p.scope AND e.playlist_id=p.id JOIN track t ON t.scope=e.scope AND t.id=e.track_id WHERE p.scope=? ORDER BY p.id,e.ordinal,e.entry_id",scope){r->
                            if(r.getString("list_id") !in setOf("android-favorites","android-playlist","android-recents"))return@forEachRow
                            val list=r.getString("list_id").removePrefix("android-")
                            val track=r.getString("id").removePrefix("youtube:")
                            if(account==null||r.getString("list_id")!="android-$list"||list !in setOf("favorites","playlist","recents")||!r.getString("id").startsWith("youtube:")||!track.matches(video)||r.getString("entry_id")!=SqliteLibraryRepository.digest(r.getString("id")))skip("playlist_entry")
                            else put("track",buildJsonObject{put("t","track");put("id",track);put("list",list);put("title",r.getString("title").take(180));put("artist",r.getString("artist").take(180));artwork(r.getString("artwork_url"))?.let{put("artwork",it)};if(r.getInt("is_episode")==1)put("music",false)},key="track:$list")
                        }
                        if(scope!=Scopes.LOCAL)store.forEachRow("SELECT t.* FROM download_job d JOIN track t ON t.scope=d.scope AND t.id=d.track_id WHERE d.scope=? ORDER BY t.id",scope){r->
                            val track=r.getString("id").removePrefix("youtube:")
                            if(!r.getString("id").startsWith("youtube:")||!track.matches(video))skip("download")else put("download",buildJsonObject{
                                put("t","download");put("id",track);put("title",r.getString("title").take(180));put("artist",r.getString("artist").take(180))
                                artwork(r.getString("artwork_url"))?.let{put("artwork",it)}
                                listOf("artistId" to "artist_id","albumId" to "album_id").forEach{(wire,column)->r.getString(column)?.takeIf{it.matches(id)}?.let{put(wire,it)}}
                                r.getString("album").takeIf{it.isNotBlank()}?.let{put("album",it.take(180))};if(r.getInt("is_episode")==1)put("music",false)
                            })
                        }else skip("download",store.query("SELECT count(*) FROM download_job WHERE scope=?",scope){it.getInt(1)}.single())
                    }
                    skip("library_track",store.query("SELECT count(*) FROM track WHERE source_kind='local' AND id NOT LIKE 'android:local:%'"){it.getInt(1)}.single())
                }}
                line(buildJsonObject{put("t","end");put("records",records)})
                out.flush();raw.fd.sync()
            }}
            checkpoint("assembled");active()
            // Use the production reader as the final format/bounds check before publishing anything.
            check(AndroidBackupImporter(store,now).preview(temporary).valid){"Export does not pass Android backup validation"}
            checkpoint("before_move");active()
            Files.move(temporary.toPath(),target.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
            ExportResult(counts,skipped,bytes)
        }finally{temporary.delete()}
    }
}

private const val PC_LIST="pc-"
/** A playlist of this PC in a backup; an id the format cannot carry is replaced by a fixed one made from it. */
internal fun pcListId(id:String)=PC_LIST+if(id.matches(Regex("[A-Za-z0-9-]{1,60}")))id else SqliteLibraryRepository.digest(id).take(40)
/** The playlist id on this PC, or null when [pid] is a list from a phone. */
internal fun pcListOf(pid:String):String?=pid.takeIf{it.startsWith(PC_LIST)&&it.length>PC_LIST.length}?.removePrefix(PC_LIST)
