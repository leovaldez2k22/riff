package com.musicglass.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.time.ZoneId

/** Android schema 1; bounds and record semantics ported from LocalDataTransfer/LocalDataModel. */
data class ImportOwner(val kind:String,val digest:String?,val scope:String)
@ConsistentCopyVisibility
data class ImportPreview internal constructor(val file:File,val digest:String,val counts:Map<String,Int>,
    val owners:List<ImportOwner>,val problems:List<String>,val notImported:Map<String,Int>,val skippedSettings:List<String>) {
    val valid get()=problems.isEmpty()
}
data class BackupDeviceRecord(val scope:String,val type:String,val value:JsonObject)
data class ImportResult(val added:Int,val present:Int,val backup:File?,val deviceRecords:List<BackupDeviceRecord>,val notImported:Map<String,Int>)

object AndroidBackupSettings {
    private val fields=mapOf("accessibility_display.reduce_motion" to "reducedMotion", "accessibility_display.frosted_glass" to "glassQuality",
        "audio_boost.enabled" to "volumeBoost","audio_boost.percent" to "boostPercent","audio_boost.normalize" to "normalize",
        "audio_boost.bluetooth_resume" to "resumeOutput","audio_boost.pause_on_mute" to "pauseOnMute",
        "audio_boost.skip_all_silence" to "skipAllSilence","audio_boost.skip_end_silence" to "skipEndSilence","crossfade.enabled" to "crossfade","crossfade.seconds" to "blendLengthMs",
        "crossfade.mode" to "blendMode","streaming_data.enabled" to "dataSaver","streaming_data.song_quality_unmetered" to "unmeteredQuality",
        "streaming_data.song_quality_metered" to "meteredQuality","streaming_data.song_quality" to "legacyQuality","crossfade.smart" to "legacySmart","music_collections.history_enabled" to "historyEnabled",
        "music_collections.history_retention_days" to "historyRetentionDays",
        "appearance.living_backdrop" to "livingBackdrop")
    fun field(name:String):String?=fields[name]?:name.removePrefix("riff_equalizer.").takeIf{name.startsWith("riff_equalizer.")&&it in setOf("enabled","mode","tone_x","tone_y","focused","manual","preset","balance")}?.let{"equalizer.$it"}
    fun value(name:String,v:JsonPrimitive):JsonPrimitive? {
        val key=field(name)?:return null
        return when(key){
            "glassQuality"->v.takeUnless{it.isString}?.booleanOrNull?.let{JsonPrimitive(if(it)"Full" else "Solid")}
            "resumeOutput","pauseOnMute","reducedMotion","livingBackdrop","volumeBoost","normalize","skipAllSilence","skipEndSilence","crossfade","dataSaver","historyEnabled","equalizer.enabled","equalizer.focused","legacySmart"->v.takeUnless{it.isString}?.booleanOrNull?.let(::JsonPrimitive)
            "boostPercent"->v.intOrNull?.takeIf{!v.isString&&it in 100..300}?.let(::JsonPrimitive)
            "blendLengthMs"->v.intOrNull?.takeIf{!v.isString&&it in 1..12}?.let{JsonPrimitive(it*1000)}
            "historyRetentionDays"->v.intOrNull?.takeIf{!v.isString&&it in setOf(30,90,365)}?.let(::JsonPrimitive)
            "unmeteredQuality","meteredQuality","legacyQuality"->v.content.takeIf{v.isString&&it in setOf("low","medium","high")}?.let(::JsonPrimitive)
            "blendMode"->v.content.takeIf{v.isString&&it in setOf("crossfade","smart","automix")}?.let(::JsonPrimitive)
            "equalizer.tone_x","equalizer.tone_y"->v.intOrNull?.takeIf{!v.isString&&it in -5..5}?.let(::JsonPrimitive)
            "equalizer.balance"->v.floatOrNull?.takeIf{!v.isString&&it.isFinite()&&it in -1f..1f}?.let(::JsonPrimitive)
            "equalizer.mode"->v.content.takeIf{v.isString&&it in setOf("dynamic","manual")}?.let(::JsonPrimitive)
            "equalizer.manual"->v.content.takeIf{v.isString&&it.length<=80}?.split(',')?.takeIf{it.size==7}?.map{it.trim().toFloatOrNull()}?.takeIf{it.all{n->n!=null&&n.isFinite()&&n in -12f..12f}}?.let{JsonPrimitive(it.joinToString(","))}
            "equalizer.preset"->v.content.takeIf{v.isString&&it in setOf("Flat","Bass boost","Bass reduce","Treble boost","Vocal","Rock","Pop","Electronic","Hip-hop","Jazz","Classical","Acoustic","Loudness","Small speakers","Custom")}?.let(::JsonPrimitive)
            else->null
        }
    }
}

class AndroidBackupImporter(private val store:SqliteLibraryRepository,private val now:()->Long=System::currentTimeMillis,
    /** Only verified Android digest -> desktop owner associations may be supplied. Default never adopts account data. */
    private val verifiedScopes:Map<String,String> = emptyMap(),private val checkpoint:(String)->Unit={}) {
    companion object {
        const val MAX_BYTES=128L*1024*1024
        const val MAX_LINE=16*1024
        const val MAX_RECORDS=400_000
        private val VIDEO=Regex("[A-Za-z0-9_-]{11}")
        private val DIGEST=Regex("s2_[0-9a-f]{64}|[0-9a-f]{32}")
        private val ID=Regex("[A-Za-z0-9_-]{1,128}")
        private val DEFERRED=emptySet<String>()
    }
    private data class Walk(val digest:String,val owners:List<ImportOwner>,val counts:Map<String,Int>,val deferred:Map<String,Int>,val skipped:List<String>)
    suspend fun preview(file:File):ImportPreview=withContext(Dispatchers.IO){
        try {val w=walk(file){_,_,_->};ImportPreview(file,w.digest,w.counts,w.owners,emptyList(),w.deferred,w.skipped)}
        catch(e:Exception){ImportPreview(file,"",emptyMap(),emptyList(),listOf((e as? InvalidBackup)?.message?:"Backup could not be read"),emptyMap(),emptyList())}
    }
    private class InvalidBackup(message:String):Exception(message)
    private fun requireFile(ok:Boolean,message:String){if(!ok)throw InvalidBackup(message)}
    private fun walk(file:File,record:(ImportOwner,String,JsonObject)->Unit):Walk {
        requireFile(file.isFile&&file.length()<=MAX_BYTES,"Backup exceeds the 128 MiB file limit or is unavailable")
        val sha=MessageDigest.getInstance("SHA-256")
        val counts=linkedMapOf<String,Int>();val deferred=linkedMapOf<String,Int>();val skipped=linkedSetOf<String>();val owners=linkedMapOf<String,ImportOwner>();val admitted=hashMapOf<String,Int>()
        var owner:ImportOwner?=null;var ended=false;var lineNo=0;var byteCount=0L;var rows=0
        val stream=java.security.DigestInputStream(file.inputStream(),sha)
        InputStreamReader(stream,Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)).buffered().use{reader->
            while(true){
                val line=StringBuilder();var readAny=false
                while(true){val c=reader.read();if(c<0)break;readAny=true;if(c==10)break;requireFile(line.length<MAX_LINE,"A backup line exceeds 16,384 characters");line.append(c.toChar())}
                if(!readAny)break
                byteCount+=line.toString().toByteArray(Charsets.UTF_8).size+1;requireFile(byteCount<=MAX_BYTES,"Backup exceeds the 128 MiB file limit")
                val text=line.toString().removeSuffix("\r").let{if(lineNo==0)it.removePrefix("\uFEFF")else it};lineNo++
                if(text.isBlank())continue
                requireFile(!ended,"Records follow the backup end marker")
                var depth=0;var quote=false;var escape=false
                for(c in text)when {escape->escape=false;quote->if(c=='\\')escape=true else if(c=='"')quote=false;c=='"'->quote=true;c=='{'||c=='['->{depth++;requireFile(depth<=2,"Backup record nesting exceeds two levels")};c=='}'||c==']'->depth--}
                val o=try{Json.parseToJsonElement(text) as? JsonObject}catch(_:Exception){null}?:throw InvalidBackup("Malformed JSON at line $lineNo")
                if(lineNo==1){requireFile(o.str("riff")=="local-data","Not a Riff Android backup");requireFile((o.number("schema")?:0L)<=1L,NEWER_BACKUP);requireFile(o.number("schema")==1L,"Unsupported Android backup schema");continue}
                requireFile(++rows<=MAX_RECORDS,"Backup contains too many records")
                val type=o.str("t")
                if(type=="end"){ended=true;continue}
                if(type=="owner"){
                    val kind=o.str("kind");val digest=o.str("id").takeIf{kind=="provider"}
                    requireFile(kind in setOf("device","guest","provider")&&(kind!="provider"||digest?.matches(DIGEST)==true),"Invalid backup owner")
                    val scope=when(kind){"device"->Scopes.LOCAL;"guest"->Scopes.GUEST;else->verifiedScopes[digest]?.also{Scopes.validate(it);requireFile(it.startsWith("account_"),"Account mapping cannot adopt guest or device data")}?:"account_android_${digest!!.removePrefix("s2_")}"}
                    owner=ImportOwner(kind,digest,scope);owners[kind+":"+digest]=owner;requireFile(owners.size<=64,"Too many backup owners");continue
                }
                val target=owner?:throw InvalidBackup("Backup record has no owner")
                // Derived Encore summaries are for reading only, like Android. Rebuild from event IDs instead.
                if(type in setOf("encore","encore_top"))continue
                counts[type]=(counts[type]?:0)+1
                val key=target.scope+":"+type+if(type=="track")o.str("list")else ""
                val cap=when(type){"play"->100_000;"phone_song"->200_000;"phone_list"->200;"never_play"->1000;"episode"->500;"pin"->27;"setting"->128;else->2000}
                admitted[key]=(admitted[key]?:0)+1;requireFile(admitted.getValue(key)<=cap,"Backup exceeds a per-owner record limit")
                val clean=clean(target,type,o)
                if(type in DEFERRED){deferred[type]=(deferred[type]?:0)+1;continue}
                if(type=="setting"){
                    val name=clean.str("k");val v=clean["v"] as? JsonPrimitive
                    if(v==null||AndroidBackupSettings.value(name,v)==null){skipped+=name.take(180);continue}
                }
                record(target,type,clean)
            }
        }
        requireFile(ended,"Backup is truncated (missing end marker)")
        return Walk(sha.digest().joinToString(""){"%02x".format(it)},owners.values.toList(),counts,deferred,skipped.toList())
    }
    private fun JsonObject.str(key:String,max:Int=180)=(this[key] as? JsonPrimitive)?.takeIf{it.isString}?.content.orEmpty().take(max)
    private fun JsonObject.number(key:String)=(this[key] as? JsonPrimitive)?.takeUnless{it.isString}?.longOrNull
    private fun JsonObject.flag(key:String,default:Boolean)=(this[key] as? JsonPrimitive)?.takeUnless{it.isString}?.booleanOrNull?:default
    private fun artwork(value:String):String?=runCatching{java.net.URI(value).takeIf{it.scheme=="https"&&it.rawQuery==null&&it.rawFragment==null&&it.rawUserInfo==null&&it.port==-1&&it.host?.let{h->h in setOf("ytimg.com","ggpht.com","googleusercontent.com")||listOf(".ytimg.com",".ggpht.com",".googleusercontent.com").any(h::endsWith)}==true&&value.length<=512}?.toString()}.getOrNull()
    private fun clean(owner:ImportOwner,type:String,o:JsonObject):JsonObject=buildJsonObject {
        fun copy(name:String,max:Int=180){put(name,o.str(name,max))}
        when(type){
            "setting"->{requireFile(owner.kind=="device","Settings require device ownership");copy("k");(o["v"] as? JsonPrimitive)?.let{put("v",it)}}
            "search"->{requireFile(owner.kind!="device","Searches require guest/account ownership");val q=o.str("q",161);requireFile(q.length<=160&&q.isNotBlank(),"Invalid search record");put("q",q.trim().replace(Regex("\\s+")," "))}
            "track","download","phone_song"->{
                requireFile(if(type=="track")owner.kind=="provider" else owner.kind!="device","Invalid track owner")
                val id=o.str("id");requireFile(id.matches(VIDEO),"Invalid provider recording identity");put("id",id);copy("title");copy("artist");copy("album");put("music",o.flag("music",true));put("live",o.flag("live",false))
                if(type!="track")requireFile(!o.flag("live",false),"Live recordings cannot be imported as downloads or phone songs")
                if(type=="track"){val list=o.str("list");requireFile(list in setOf("favorites","playlist","recents"),"Unknown saved list");put("list",list)}
                listOf("artistId","albumId").forEach{k->o.str(k,64).takeIf{it.matches(ID)}?.let{put(k,it)}}
                artwork(o.str("artwork",513))?.let{put("artwork",it)}
                if(type=="phone_song"){copy("pid",64);requireFile(o.str("pid",64).matches(Regex("[A-Za-z0-9-]{1,64}")),"Invalid phone playlist");copy("pid",64);copy("name",300);put("at",(o.number("at")?:0).coerceIn(0,now()+86_400_000))}
            }
            "play"->{
                val id=o.str("id",64);val e=o.str("e",100);val at=o.number("at")
                requireFile(e.matches(Regex("[A-Za-z0-9-]{1,80}"))&&at!=null&&at in 1..now()+86_400_000,"Invalid history event")
                requireFile(if(owner.kind=="device")id.matches(Regex("local:[0-9]{1,19}")) else id.startsWith("yt:")&&id.removePrefix("yt:").matches(VIDEO),"History recording has the wrong owner kind")
                put("id",id);put("e",e);put("at",at!!);copy("title");copy("artist");put("music",o.flag("music",true))
                o.number("dur")?.takeIf{it in 0..604_800_000}?.let{put("dur",it)}
                if(owner.kind!="device")artwork(o.str("artwork",513))?.let{put("artwork",it)}
            }
            "pin"->{requireFile(owner.kind=="device","Pins require device ownership");val video=o.str("id").takeIf{it.matches(VIDEO)};val browse=o.str("browse",200).takeIf{it.matches(ID)};requireFile(video!=null||browse!=null,"Invalid speed-dial pin");video?.let{put("id",it)};browse?.let{put("browse",it)};copy("title");copy("subtitle");copy("kind",16);copy("artistId",64);copy("albumId",64);copy("album");artwork(o.str("artwork",513))?.let{put("artwork",it)}}
            "hidden"->{
                val key=o.str("key",200)
                requireFile(owner.kind=="device"&&key.matches(ID),"Invalid hidden item")
                put("key",key);copy("title");copy("subtitle");put("song",o.flag("song",key.matches(VIDEO)))
                put("at",(o.number("at")?:0L).coerceIn(0,now()+86_400_000))
                artwork(o.str("artwork",513))?.let{put("artwork",it)}
            }
            "never_play"->{val key=o.str("key",64);requireFile(owner.kind!="device"&&(if(o.flag("artist",false))key.matches(Regex("UC[A-Za-z0-9_-]{10,40}"))else key.matches(VIDEO)),"Invalid never-play record");put("key",key);put("artist",o.flag("artist",false));copy("name");put("at",(o.number("at")?:0).coerceIn(0,now()+86_400_000))}
            "phone_list"->{requireFile(owner.kind!="device"&&o.str("pid",64).matches(Regex("[A-Za-z0-9-]{1,64}")),"Invalid phone playlist");copy("pid",64);copy("name",300);put("at",(o.number("at")?:0).coerceIn(0,now()+86_400_000))}
            "episode"->{
                requireFile(owner.kind!="device","Episode progress requires guest/account ownership")
                val id=o.str("id",20);val place=o.number("place")?:0L;val length=o.number("length")?:0L
                requireFile(id.matches(VIDEO)&&length in 1..604_800_000L&&place in 0..length,"Invalid episode progress record")
                put("id",id);copy("title");copy("show");put("place",place);put("length",length)
                put("finished",o.flag("finished",false));put("at",(o.number("at")?:0L).coerceIn(0L,now()+86_400_000L))
                o.str("show_id",128).takeIf{it.matches(ID)}?.let{put("show_id",it)}
                artwork(o.str("artwork",513))?.let{put("artwork",it)}
            }
            else->throw InvalidBackup("Unknown backup record type; nothing imported")
        }
    }
    /** [cancelled] is asked as records are read; a stop then leaves the library exactly as it was (Android's Cancel). */
    suspend fun import(preview:ImportPreview,onProgress:(Float)->Unit={},cancelled:()->Boolean={false}):ImportResult=withContext(Dispatchers.IO){
        requireFile(preview.valid,"Preview contains problems")
        var added=0;var present=0;var expired=0;var full=0;var blockedFull=0;val device=mutableListOf<BackupDeviceRecord>();val scopes=linkedSetOf<String>()
        val result=store.importCopy{copy->
            val phoneLists=linkedMapOf<Pair<String,String>,JsonObject>();val phoneSongs=linkedMapOf<Pair<String,String>,MutableList<TrackRecord>>()
            var n=0;val ensured=hashSetOf<String>();val room=hashMapOf<String,Int>()
            copy.transaction(durable=true){
                val w=walk(preview.file){owner,type,o->
                    scopes+=owner.scope;n++;if(n%128==0&&cancelled())throw kotlinx.coroutines.CancellationException("Import cancelled");if(n%128==0)onProgress((n.toFloat()/preview.counts.values.sum().coerceAtLeast(1)).coerceAtMost(.9f))
                    when(type){
                        "phone_list"->{val key=owner.scope to o.str("pid",64);requireFile(phoneLists.put(key,o)==null,"Duplicate phone playlist ID")}
                        "phone_song"->{val key=owner.scope to o.str("pid",64);val songs=phoneSongs.getOrPut(key){mutableListOf()};requireFile(songs.size<5000,"Phone playlist exceeds 5,000 rows");songs+=track(owner,o,"youtube:"+o.str("id"))}
                        "never_play"->{val repo=NeverPlayRepository(copy);val entry=NeverPlayEntry(o.str("key",64),o.flag("artist",false),o.str("name"),o.number("at")?:0);if(repo.contains(owner.scope,entry.key,entry.artist))present++ else if(repo.addAll(owner.scope,listOf(entry))>0)added++ else blockedFull++}
                        "episode"->{
                            val repo=EpisodeProgressRepository(copy)
                            val epId=o.str("id",20);val existing=repo.get(owner.scope,epId);val updated=o.number("at")?:0L
                            if(existing!=null&&existing.updatedMs>=updated)present++ else {
                                repo.save(EpisodeProgressRecord(owner.scope,epId,o.str("show_id",128).ifBlank{null},o.number("place")?:0L,o.number("length")?:0L,o.flag("finished",false),updated))
                                added++
                            }
                        }
                        "setting","search","pin","hidden"->{device+=BackupDeviceRecord(owner.scope,type,o)}
                        "track","download"->{
                            val id="youtube:"+o.str("id");if(copy.get(owner.scope,id)==null)copy.upsert(track(owner,o,id))
                            if(type=="track"){
                                val list="android-"+o.str("list");copy.execute("INSERT INTO playlist VALUES(?,?,?,?,?,NULL) ON CONFLICT(scope,id) DO NOTHING",owner.scope,list,"Imported Android "+o.str("list"),"Offline backup; no account synchronization",0)
                                val entry=SqliteLibraryRepository.digest(id)
                                val ordinal=copy.query("SELECT COALESCE(max(ordinal),-1)+1 FROM playlist_entry WHERE scope=? AND playlist_id=?",owner.scope,list){it.getLong(1)}.single()
                                val changed=copy.execute("INSERT INTO playlist_entry VALUES(?,?,?,?,?) ON CONFLICT(scope,playlist_id,entry_id) DO NOTHING",owner.scope,list,entry,ordinal,id)
                                if(changed>0)added++ else present++
                            }else{
                                val changed=copy.execute("INSERT INTO download_job(scope,track_id,state,updated_ms) VALUES(?,?,'Paused',0) ON CONFLICT(scope,track_id) DO NOTHING",owner.scope,id)
                                if(changed>0)added++ else present++
                            }
                        }
                        "play"->{
                            val event=o.str("e",100);val id=if(owner.kind=="device")"android:"+o.str("id",64) else "youtube:"+o.str("id").removePrefix("yt:")
                            val prior=copy.query("SELECT track_id FROM history_occurrence WHERE scope=? AND occurrence=?",owner.scope,event){it.getString(1)}.singleOrNull()
                            requireFile(prior==null||prior==id,"History event ID conflicts with a different recording")
                            if(prior!=null)present++ else {
                                val at=o.number("at")!!
                                val retention=copy.privacy(owner.scope).retentionDays
                                if(retention>0&&at<now()-retention*86_400_000L){expired++;return@walk}
                                val free=room.getOrPut(owner.scope){100000-copy.query("SELECT count(*) FROM history_occurrence WHERE scope=?",owner.scope){it.getInt(1)}.single()};if(free<=0){full++;return@walk};room[owner.scope]=free-1
                                if(ensured.add(owner.scope))EncoreRollup(copy,ZoneId.systemDefault()).ensure(owner.scope)
                                if(copy.get(owner.scope,id)==null)copy.upsert(track(owner,o,id,local=owner.kind=="device"))
                                val heard=0L
                                copy.execute("INSERT INTO history_span VALUES(?,?,?,?,?,?,0)",owner.scope,"android-import:"+SqliteLibraryRepository.digest(event),event,id,at,heard)
                                copy.execute("INSERT INTO history_occurrence(scope,occurrence,track_id,started_ms,updated_ms,listened_ms,completed,estimated,import_duration_ms) VALUES(?,?,?,?,?,?,0,1,?)",owner.scope,event,id,at,at,heard,o.number("dur"))
                                EncoreRollup(copy,ZoneId.systemDefault()).add(checkNotNull(copy.get(owner.scope,id)),at,heard,at)
                                historyDayParts(at,heard,ZoneId.systemDefault()).forEach{(day,ms)->copy.execute("INSERT INTO daily_total VALUES(?,?,?) ON CONFLICT(scope,day) DO UPDATE SET listened_ms=listened_ms+excluded.listened_ms",owner.scope,day,ms)}
                                added++
                            }
                        }
                    }
                }
                requireFile(phoneSongs.keys.all{it in phoneLists},"Phone song has no playlist")
                val phoneRepo=PlaylistImportRepository(copy)
                for((key,list) in phoneLists){val (scope,pid)=key;val songs=phoneSongs[key].orEmpty()
                    // L1: a playlist made on a PC comes back as one, not as a signed-out list.
                    val pcList=if(scope==Scopes.GUEST)pcListOf(pid)else null
                    if(pcList!=null){val (new,old)=restorePcList(copy,pcList,list.str("name",300).ifBlank{"Playlist"},songs,list.number("at")?:0);added+=new;present+=old;continue}
                    val id=phonePlaylistId(pid)
                    if(phoneRepo.playlist(scope,id)!=null)present+=1+songs.size
                    else { phoneRepo.save(scope,id,list.str("name",300).ifBlank{"Playlist"},songs,list.number("at")?:0);added+=1+songs.size }
                }
                requireFile(w.digest==preview.digest,"Backup changed since preview; choose the file again")
                checkpoint("parsed")
                checkpoint("before_integrity")
            }
            checkpoint("staged")
        }
        onProgress(1f)
        ImportResult(added,present,result.second,device,preview.notImported+listOf("expired_play" to expired,"history_full" to full,"never_play_full" to blockedFull).filter{it.second>0}.toMap())
    }
    /** How many records were new and how many were there already. "Saved locally" gains the songs it lacks. */
    private fun restorePcList(store:SqliteLibraryRepository,id:String,name:String,songs:List<TrackRecord>,at:Long):Pair<Int,Int> {
        val lists=PlaylistRepository(store)
        if(id==PlaylistRepository.SAVED_PLAYLIST){
            val missing=songs.filterNot{lists.isSaved(it.id)}.distinctBy{it.id}
            missing.forEach{lists.toggleSaved(store.get(Scopes.LOCAL,it.id)?:it.copy(scope=Scopes.LOCAL))}
            return missing.size to songs.size-missing.size
        }
        if(lists.list(Scopes.LOCAL).any{it.id==id})return 0 to 1+songs.size
        store.execute("INSERT INTO playlist VALUES(?,?,?,?,?,NULL)",Scopes.LOCAL,id,name,"",at.coerceAtLeast(0))
        songs.forEachIndexed{i,song->
            if(store.get(Scopes.LOCAL,song.id)==null)store.upsert(song.copy(scope=Scopes.LOCAL))
            store.execute("INSERT INTO playlist_entry VALUES(?,?,?,?,?)",Scopes.LOCAL,id,java.util.UUID.nameUUIDFromBytes("$id:$i".toByteArray()).toString(),i,song.id)
        }
        return 1+songs.size to 0
    }
    private fun track(owner:ImportOwner,o:JsonObject,id:String,local:Boolean=false)=TrackRecord(owner.scope,id,o.str("title"),o.str("artist"),o.str("album"),o.number("dur")?:0,
        sourceKind=if(local)"local" else "youtube",available=!local,artworkUrl=o.str("artwork",512).ifBlank{null},artistId=o.str("artistId",64).ifBlank{null},albumId=o.str("albumId",64).ifBlank{null},addedMs=0,isEpisode=!o.flag("music",true))
}

/** Android's words for a file from a later schema (LocalDataTransferScreen, this_file_was_made_by_a_newer). */
const val NEWER_BACKUP="This file was made by a newer version of Riff. Update Riff to import it."
