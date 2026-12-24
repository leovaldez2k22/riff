package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import java.io.File
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardWatchEventKinds.*
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.atomic.AtomicLong
import kotlinx.serialization.json.*

internal class DesktopMediaProbe(private val bridge:DesktopAudioBridge) {
    fun probe(file:File):TrackRecord {
        val path=file.canonicalPath
        val result=bridge.sendCommand(AudioCommand.ProbeMedia(bridge.nextId(),path))
        check(result.success){result.error?:"Media probe failed"}
        val data=Json.parseToJsonElement(checkNotNull(result.details)).jsonObject
        fun text(key:String)=data[key]?.jsonPrimitive?.contentOrNull?.takeIf{it.isNotBlank()}
        val attrs=Files.readAttributes(file.toPath(),BasicFileAttributes::class.java,NOFOLLOW_LINKS)
        val identity=WindowsFileIdentity.of(file)
        return TrackRecord(Scopes.LOCAL,path,text("title")?:file.nameWithoutExtension,text("artist")?:"Unknown artist",text("album").orEmpty(),data["durationMs"]?.jsonPrimitive?.long?:0,
            sourcePath=path,fileIdentity=identity,codec=text("codec"),artworkUrl=text("artworkFile")?.let{"incoming:$it"},trackNumber=data["trackNumber"]?.jsonPrimitive?.intOrNull?.takeIf{it in 1..1000000},
            // 0: the file was read and names no disc, so it is not read again for it.
            discNumber=data["discNumber"]?.jsonPrimitive?.intOrNull?.takeIf{it in 0..MOST_DISCS})
    }
}

/**
 * N2 (22 December 2026): every path under [root], [depth] levels down, without following links. A folder Windows will not
 * open goes to [unreadable] and is left out; `Files.walk` throws there, which ended the whole scan. Each comes with whether
 * it is a folder, which Windows already said while listing: asking again made a scan half as slow again.
 */
internal fun readablePaths(root:Path,depth:Int,unreadable:(Path,Exception)->Unit={_,_->}):Sequence<Pair<Path,Boolean>> = sequence{
    yield(root to Files.isDirectory(root,NOFOLLOW_LINKS))
    val open=ArrayDeque<Pair<Path,Int>>();open.addLast(root to 0)
    while(open.isNotEmpty()){
        val (directory,level)=open.removeLast()
        if(level>=depth)continue
        val children=ArrayList<Pair<Path,Boolean>>()
        try{Files.walkFileTree(directory,emptySet(),1,object:SimpleFileVisitor<Path>(){
            override fun visitFile(file:Path,attrs:BasicFileAttributes)=FileVisitResult.CONTINUE.also{if(file!=directory)children.add(file to attrs.isDirectory)}
            override fun visitFileFailed(file:Path,error:java.io.IOException)=if(file==directory)throw error else FileVisitResult.CONTINUE
        })}catch(error:java.io.IOException){unreadable(directory,error);continue}
        for(child in children){yield(child);if(child.second)open.addLast(child.first to level+1)}
    }
}

/** Streams candidate paths into a bounded channel. Two probes cannot create an unbounded job/file list. */
internal class LibraryScanner(private val store:SqliteLibraryRepository,private val probe:(File)->TrackRecord,private val decorate:suspend(TrackRecord)->TrackRecord={it}) {
    fun scan(root:LocalRoot):Flow<ScanProgress> = channelFlow {
        val directory=try{File(root.path).toPath().toRealPath()}catch(error:java.nio.file.NoSuchFileException){
            store.markRootUnavailable(root.id)
            send(ScanProgress(root.id,0,0,0,reconciliationRequired=true,complete=true,error="Music folder is unavailable: ${root.path}"));return@channelFlow
        }
        require(Files.isDirectory(directory,NOFOLLOW_LINKS))
        store.registerRoot(root);val generation=store.nextScan(root.id)
        val discovered=AtomicLong();val imported=AtomicLong();val rejected=AtomicLong();val fresh=AtomicLong()
        val discless=store.filesWithoutDisc(root.id);val known=store.locationStamps(root.id)-discless;val same=ArrayList<String>()
        val candidates=Channel<File>(64)
        val consumers=List(2){launch(Dispatchers.IO){
            for(file in candidates) {
                ensureActive()
                try {
                    val path=file.canonicalPath;require(file.toPath().toRealPath().startsWith(directory)){"File resolves outside its registered root"};val attrs=Files.readAttributes(file.toPath(),BasicFileAttributes::class.java,NOFOLLOW_LINKS)
                    val identity=WindowsFileIdentity.of(file)
                    val prior=store.location(path)
                    val existing=store.byIdentity(identity)
                    val record=if(prior!=null&&existing!=null&&path !in discless&&prior.second==attrs.lastModifiedTime().toMillis()&&prior.third==attrs.size())existing.copy(sourcePath=path,available=true)
                        else decorate(runInterruptible(Dispatchers.IO){probe(file)}).copy(id=existing?.id ?: store.get(Scopes.LOCAL,path)?.takeIf{it.fileIdentity==null}?.id ?: if(store.get(Scopes.LOCAL,path)==null)path else "local:${java.util.UUID.randomUUID()}",sourcePath=path,fileIdentity=identity)
                    store.transaction {val definitive=record.copy(id=byIdentity(identity)?.id?:record.id);upsert(definitive);recordLocation(path,root.id,definitive.id,identity,attrs.lastModifiedTime().toMillis(),attrs.size(),generation)}
                    imported.incrementAndGet();if(prior==null)fresh.incrementAndGet()
                }catch(cancel:CancellationException){throw cancel}
                catch(error:Exception){
                    // A transient read/probe error on an existing file must not let reconcile() mark it unavailable.
                    if(error !is java.nio.file.NoSuchFileException && Files.exists(file.toPath(),NOFOLLOW_LINKS)) {
                        runCatching { store.touchLocationGeneration(file.canonicalPath,root.id,generation) }
                    }
                    store.scanIssue(root.id,file.path,error.message?:error.javaClass.simpleName);rejected.incrementAndGet()
                }
                send(ScanProgress(root.id,discovered.get(),imported.get(),rejected.get(),fresh=fresh.get()))
            }
        }}
        try {
            withContext(Dispatchers.IO){
                val paths=readablePaths(directory,if(root.recursive)64 else 1){folder,error->
                    if(folder==directory)throw error
                    // The songs already known in there stay as they are: not being allowed to look is not the same as gone.
                    store.touchLocationsUnder(folder.toString(),root.id,generation)
                    store.scanIssue(root.id,folder.toString(),"Windows does not let Riff read this folder");rejected.incrementAndGet()
                }
                for((path,folder) in paths) {
                    ensureActive()
                    if(!folder&&path.fileName.toString().substringAfterLast('.').lowercase() in SUPPORTED&&Files.isRegularFile(path,NOFOLLOW_LINKS)) {
                        check(discovered.incrementAndGet()<=1_000_000){"Library root exceeds the discovery limit"}
                        // J9 (23 December 2026): one changed file used to have every file of the folder opened and saved again.
                        val stamp=known[path.toString()]
                        val attrs=if(stamp==null)null else runCatching{Files.readAttributes(path,BasicFileAttributes::class.java,NOFOLLOW_LINKS)}.getOrNull()
                        if(attrs!=null&&stamp==attrs.lastModifiedTime().toMillis() to attrs.size()){
                            same+=path.toString();imported.incrementAndGet()
                            if(same.size>=500){store.touchLocations(root.id,generation,same);same.clear()}
                        }else candidates.send(path.toFile())
                    }
                }
            }
            if(same.isNotEmpty())store.touchLocations(root.id,generation,same)
            candidates.close();consumers.joinAll();store.reconcile(root.id,generation)
            store.joinSplitAlbums()
            send(ScanProgress(root.id,discovered.get(),imported.get(),rejected.get(),complete=true,fresh=fresh.get()))
        }finally{candidates.cancel();consumers.forEach{it.cancel()}}
    }
    companion object {val SUPPORTED=setOf("mp3","flac","m4a","mp4","wav","ogg","opus","aac","webm","mka")}
}

/** Register every real directory; OVERFLOW and invalid keys force a complete authoritative reconciliation. */
internal class DirectoryWatchCoordinator(private val roots:()->List<LocalRoot>,private val reconcile:suspend(LocalRoot)->Unit):AutoCloseable {
    private val watcher=java.nio.file.FileSystems.getDefault().newWatchService()
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val keys=java.util.concurrent.ConcurrentHashMap<java.nio.file.WatchKey,LocalRoot>()
    /** The folders in [keys], so finding one does not compare it with all the others (N9: 4.5 s for 4,000 folders). */
    private val watched=java.util.concurrent.ConcurrentHashMap<Path,java.nio.file.WatchKey>()
    private val pending=java.util.concurrent.ConcurrentHashMap<String,Job>()
    init {scope.launch{while(isActive){val key=try{watcher.take()}catch(_:java.nio.file.ClosedWatchServiceException){break};val root=keys[key]
        // N2: launched on the scope, not inside this loop, so a folder that fails does not end the watching of all of them.
        if(root!=null){key.pollEvents();pending[root.id]?.cancel();pending[root.id]=scope.launch{delay(350);guarded{reconcile(root);register(root)}}}
        if(!key.reset()){keys.remove(key);(key.watchable() as? Path)?.let{watched.remove(it,key)}}
    }}
        scope.launch{while(isActive){delay(5000);if(System.nanoTime()-periodicAfter<0)continue;guarded{roots().forEach{root->
            if(keys.values.none{it.id==root.id}&&Files.isDirectory(File(root.path).toPath(),NOFOLLOW_LINKS)){register(root);reconcile(root)}
        }}}}
    }
    /** A failure here waits for the next change or check; the scan reports its own. */
    private suspend fun guarded(work:suspend()->Unit){try{work()}catch(cancel:CancellationException){throw cancel}catch(_:Exception){}}
    private val forgotten=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun isForgotten(id:String)=id in forgotten
    /** Feature 36: nothing that is still running may bring [id] back; [admit] lets a folder in that is added again. */
    fun forget(id:String){forgotten+=id;pending.remove(id)?.cancel();keys.entries.filter{it.value.id==id}.forEach{(key,_)->key.cancel();keys.remove(key);(key.watchable() as? Path)?.let{watched.remove(it,key)}}}
    fun admit(id:String){forgotten-=id}
    fun register(root:LocalRoot){
        if(isForgotten(root.id))return
        val directory=File(root.path).toPath();if(!Files.isDirectory(directory,NOFOLLOW_LINKS))return
        readablePaths(directory,if(root.recursive)64 else 0).filter{it.second}.forEach{(path,_)->
            if(!watched.containsKey(path))try{
                val key=path.register(watcher,ENTRY_CREATE,ENTRY_DELETE,ENTRY_MODIFY);keys[key]=root;watched[path]=key
            }catch(_:java.io.IOException){}
        }
    }
    /** Until then the periodic check above does not reconcile either; see [reconcileAll]. */
    @Volatile private var periodicAfter=System.nanoTime()
    /**
     * Owner, 11 December 2026 (start-up time): the start-up reconciliation of every folder (2 s of CPU for 421 files)
     * ran while the window was being built; [delayMs] lets it wait until start-up is over. Changes made while the app
     * runs are still seen at once through the watch service.
     */
    fun reconcileAll(delayMs:Long=0){
        if(delayMs>0)periodicAfter=System.nanoTime()+delayMs*1_000_000
        roots().forEach{root->scope.launch{delay(delayMs);guarded{register(root);reconcile(root);register(root)}}}
    }
    override fun close(){watcher.close();scope.cancel();keys.keys.forEach{it.cancel()};keys.clear();watched.clear()}
}
