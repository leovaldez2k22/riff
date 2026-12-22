package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

internal data class PlaylistImportState(val id:String="",val owner:String="guest",val lists:List<ImportedList> = emptyList(),val picked:Int?=null,val name:String="",val matches:List<ImportMatch> = emptyList(),val busy:Boolean=false,val progress:Int=0,val message:String?=null,val saved:Boolean=false) {
    /** M5: how many of the picked list's songs have not been looked for yet; 0 before the first look. */
    val unmatched:Int get()=if(matches.isEmpty())0 else ((lists.getOrNull(picked?:-1)?.rows?.size?:0)-matches.size).coerceAtLeast(0)
}
internal sealed interface PlaylistImportAction {
    data class Read(val file:File):PlaylistImportAction
    data class Pick(val index:Int):PlaylistImportAction
    data class Rename(val name:String):PlaylistImportAction
    data class Choose(val position:Int,val option:Int?):PlaylistImportAction
    data class Match(val retry:Boolean=false):PlaylistImportAction
    data class Save(val name:String):PlaylistImportAction
    data object Cancel:PlaylistImportAction
    data object Stop:PlaylistImportAction
}
internal fun encodeImportDraft(s:PlaylistImportState):String=buildJsonObject {
    put("name",s.name);s.picked?.let{put("picked",it)}
    fun row(r:ImportRow)=buildJsonObject{put("p",r.position);put("t",r.title);put("a",r.artist);put("al",r.album);r.durationMs?.let{put("d",it)};r.videoId?.let{put("v",it)};r.localPath?.let{put("path",it)}}
    fun track(t:ImportTrack)=buildJsonObject{put("v",t.videoId);put("t",t.title);put("a",t.artist);put("d",t.durationMs);t.artistId?.let{put("ai",it)};t.localPath?.let{put("path",it)}}
    put("lists",buildJsonArray{s.lists.forEach{l->add(buildJsonObject{put("name",l.name);put("unreadable",l.unreadable);put("rows",buildJsonArray{l.rows.forEach{add(row(it))}})})}})
    put("matches",buildJsonArray{s.matches.forEach{m->add(buildJsonObject{put("row",row(m.row));put("status",m.status.name);put("failed",m.failed);m.chosen?.let{put("chosen",track(it))};put("options",buildJsonArray{m.options.forEach{add(track(it))}})})}})
}.toString()
internal fun decodeImportDraft(owner:String,draft:PlaylistDraft):PlaylistImportState {
    val o=Json.parseToJsonElement(draft.payload).jsonObject
    fun JsonObject.s(k:String)=get(k)?.jsonPrimitive?.contentOrNull
    fun row(r:JsonObject)=ImportRow(r.getValue("p").jsonPrimitive.int,r.s("t").orEmpty(),r.s("a").orEmpty(),r.s("al").orEmpty(),r.s("d")?.toLongOrNull(),r.s("v"),r.s("path"))
    fun track(t:JsonObject)=ImportTrack(t.s("v").orEmpty(),t.s("t").orEmpty(),t.s("a").orEmpty(),t.s("ai"),t.s("d")?.toLongOrNull()?:0,t.s("path"))
    val lists=o.getValue("lists").jsonArray.map{n->val l=n.jsonObject;ImportedList(l.s("name").orEmpty(),l.getValue("rows").jsonArray.map{row(it.jsonObject)},l.s("unreadable")?.toIntOrNull()?:0)}
    require(lists.sumOf{it.rows.size}<=IMPORT_MAX_ROWS)
    val matches=o.getValue("matches").jsonArray.map{n->val m=n.jsonObject;ImportMatch(row(m.getValue("row").jsonObject),ImportStatus.valueOf(m.s("status")!!),m["chosen"]?.jsonObject?.let(::track),m.getValue("options").jsonArray.map{track(it.jsonObject)},m.s("failed")=="true")}
    return PlaylistImportState(draft.id,owner,lists,o.s("picked")?.toIntOrNull(),o.s("name").orEmpty(),matches,message="Import restored. Review or resume matching before saving.")
}
private const val IMPORT_SAVE_NS=3_000_000_000L

/** All file/DB/provider work is off the actor. Every publication is guarded by account and operation generation. */
internal class PlaylistImportController(private val host:HostContext) {
    private var job:Job?=null
    private var generation=0L
    fun restore(){
        val previousJob=job;job?.cancel();val ticket=++generation;val token=host.accounts.token.value
        host.mutableState.value=host.snapshot.copy(playlistImport=PlaylistImportState(owner=token.scope),libraryPlaylists=host.snapshot.libraryPlaylists.filter{it.scope==Scopes.LOCAL})
        val data=host.library?:return
        data.setPlaylistOwner(token.scope)
        job=host.scope.launch(Dispatchers.IO){previousJob?.join();val restored=runCatching{PlaylistImportRepository(data.store).draft(token.scope)?.let{decodeImportDraft(token.scope,it)}}.getOrNull()
            host.enqueue{if(ticket==generation&&host.accounts.isCurrent(token)&&host.snapshot.running&&restored!=null)host.mutableState.value=host.snapshot.copy(playlistImport=restored)}
        }
    }
    fun handle(action:PlaylistImportAction,expected:String?) {
        val token=host.accounts.token.value;val old=host.snapshot.playlistImport
        if(old.owner!=token.scope){restore();return}
        if(expected!=null&&expected!=old.id)return
        if(action is PlaylistImportAction.Stop&&!old.busy)return
        if(old.busy&&action !is PlaylistImportAction.Cancel&&action !is PlaylistImportAction.Stop)return
        val data=host.library?:run{host.mutableState.value=host.snapshot.copy(playlistImport=old.copy(message="Library storage is unavailable"));return}
        val previousJob=job;job?.cancel();val ticket=++generation
        // A pick or a new name is instant. Shown as work, it took the whole list away and brought it back at row 1.
        val edited=when(action){
            // M5: what was found so far stays, and "Find the rest" carries on from it.
            PlaylistImportAction.Stop->old.copy(busy=false,message=if(old.matches.isEmpty())"Stopped" else "Stopped. ${counted(old.matches.size,"song")} looked for so far.")
            is PlaylistImportAction.Rename->old.copy(name=action.name.filter{it>=' '}.take(300),message=null)
            is PlaylistImportAction.Choose->old.copy(message=null,matches=old.matches.map{m->if(m.row.position!=action.position)m else m.copy(chosen=action.option?.let{m.options.getOrNull(it)})})
            else->null
        }
        if(edited!=null){
            host.mutableState.value=host.snapshot.copy(playlistImport=edited)
            if(edited.id.isNotBlank()&&!edited.saved)job=host.scope.launch(Dispatchers.IO){
                previousJob?.join()
                try{PlaylistImportRepository(data.store).writeDraft(token.scope,edited.id,encodeImportDraft(edited))}
                catch(c:CancellationException){throw c}
                catch(e:Exception){host.enqueue{if(ticket==generation&&host.accounts.isCurrent(token)&&host.snapshot.running)
                    host.mutableState.value=host.snapshot.copy(playlistImport=edited.copy(message=e.message?.take(240)?:"Import failed"))}}
            }
            return
        }
        fun current()=ticket==generation&&host.accounts.isCurrent(token)&&host.snapshot.running
        fun show(s:PlaylistImportState){host.enqueue{if(current())host.mutableState.value=host.snapshot.copy(playlistImport=s)}}
        host.mutableState.value=host.snapshot.copy(playlistImport=old.copy(busy=true,message=null))
        job=host.scope.launch(Dispatchers.IO){
            previousJob?.join()
            val repo=PlaylistImportRepository(data.store)
            try {
                var next=when(action){
                    is PlaylistImportAction.Read->{
                        require(old.id.isBlank()||old.saved){"Finish or cancel the current import first"}
                        val file=action.file;require(file.isFile&&file.canRead()&&file.length()<=IMPORT_MAX_BYTES){"Choose a readable playlist file up to 2 MB"}
                        val bytes=file.inputStream().use{it.readNBytes(IMPORT_MAX_BYTES+1)}
                        var lists=readImportFile(file.name,bytes,file.canonicalFile.parentFile)
                        require(lists.isNotEmpty()){ "No readable playlist: use CSV, Spotify JSON or M3U audio paths, up to 2 MB / 5,000 rows. M3U URLs are refused." }
                        lists=lists.map { list->list.copy(rows=list.rows.map { row->
                            row.localPath?.let{path->ensureActive();val audio=data.inspectImportedAudio(File(path));row.copy(durationMs=audio.durationMs.takeIf{it>0}?:row.durationMs)}?:row
                        }) }
                        PlaylistImportState(UUID.randomUUID().toString(),token.scope,lists,if(lists.size==1)0 else null,lists.singleOrNull()?.name.orEmpty())
                    }
                    is PlaylistImportAction.Pick->{require(action.index in old.lists.indices);old.copy(picked=action.index,name=old.lists[action.index].name,matches=emptyList())}
                    is PlaylistImportAction.Rename,is PlaylistImportAction.Choose,PlaylistImportAction.Stop->error("Applied above")
                    is PlaylistImportAction.Match->{
                        val list=old.lists[checkNotNull(old.picked)]
                        // M5 (23 December 2026): each answer joins the list at once and is saved every few songs, so closing
                        // Riff or stopping keeps what was found. A list only partly looked for carries on where it was.
                        val done=if(action.retry||old.unmatched>0)old.matches else emptyList()
                        val known=done.mapTo(HashSet()){it.row.position}
                        val rows=if(action.retry)done.filter{it.failed}.map{it.row}else list.rows.filter{it.position !in known}
                        val byPosition=done.associateByTo(java.util.TreeMap()){it.row.position}
                        var saved=System.nanoTime()
                        fun sofar(count:Int)=old.copy(busy=true,progress=count,matches=byPosition.values.toList(),message="Matching ${(count+1).coerceAtMost(rows.size)} of ${rows.size}")
                        var count=0
                        show(sofar(0))
                        matchImport(rows,{query->host.playlistImportSearch(query)},onMatch={match->
                            byPosition[match.row.position]=match;count++
                            val now=System.nanoTime()
                            val part=sofar(count);show(part)
                            if(now-saved>=IMPORT_SAVE_NS&&current()){saved=now;repo.writeDraft(token.scope,part.id,encodeImportDraft(part))}
                        })
                        old.copy(matches=byPosition.values.toList(),progress=rows.size)
                    }
                    is PlaylistImportAction.Save->{
                        require(old.matches.isNotEmpty()&&action.name.isNotBlank()&&action.name.length<=300)
                        val tracks=old.matches.mapNotNull{it.chosen}.map {t->
                            if(t.localPath!=null){val f=File(t.localPath);require(f.isFile&&f.canRead());data.import(f).record().copy(scope=token.scope)}
                            else TrackRecord(token.scope,"youtube:"+t.videoId,t.title,t.artist,durationMs=t.durationMs,sourceKind="youtube",artistId=t.artistId)
                        }
                        require(tracks.isNotEmpty()){ "Choose at least one song" };ensureActive();check(current()){"Account changed"}
                        repo.save(token.scope,old.id,action.name,tracks)
                        repo.clearDraft(token.scope,old.id);data.refresh()
                        old.copy(name=action.name,saved=true,message="Saved ${counted(tracks.size, "song")} to ${action.name}")
                    }
                    PlaylistImportAction.Cancel->{repo.draft(token.scope)?.let{repo.clearDraft(token.scope,it.id)};PlaylistImportState(owner=token.scope,message="Import cancelled")}
                }.copy(busy=false)
                ensureActive();if(current()&&next.id.isNotBlank()&&!next.saved)repo.writeDraft(token.scope,next.id,encodeImportDraft(next))
                show(next)
            }catch(c:CancellationException){throw c}catch(e:Exception){show(old.copy(busy=false,message=e.message?.take(240)?:"Import failed"))}
        }
    }
}
