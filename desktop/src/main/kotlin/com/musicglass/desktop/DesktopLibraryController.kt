package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withPermit
import androidx.compose.ui.graphics.Color

internal data class LibraryProjection(val tracks:List<SongItem>,val count:Long,val playlists:List<PlaylistItem>,val encore:ListeningTotals,val privacy:PrivacyPreferences,val scanIssues:List<Pair<String,String>>,val downloads:List<DesktopDownloadItem>,val revision:Long=0,val owner:String=Scopes.GUEST,val historyChoicePending:Boolean=false)

/** Reads [page] by page until it runs out, so a list has no hidden end. */
internal fun <T> allPages(size:Int=5000,page:(limit:Int,offset:Long)->List<T>):List<T> {
    val first=page(size,0);if(first.size<size)return first
    val all=ArrayList(first)
    while(true){val next=page(size,all.size.toLong());all+=next;if(next.size<size)return all}
}

/** The relational store is production authority. There is no fixture or file-store fallback. */
/** History retention runs at start and then once a day (owner, 23 November 2026), as on the phone. */
internal const val HISTORY_RETAIN_EVERY_MS=24L*60*60*1000
/** How long plays were kept by default until 24 December 2026. */
internal const val OLD_HISTORY_DAYS=90
private const val FOLDER_SHOW_NS=400_000_000L
internal fun String.isInside(folder:String)=startsWith(folder.trimEnd('\\','/')+File.separator,ignoreCase=true)
/** The card of one folder. While it is read, the last known number of songs stands in until more files were found. */
internal fun watchedFolder(root:LocalRoot,known:RootSummary?,scan:ScanProgress?,lost:Boolean)=WatchedFolderInfo(root.id,root.path,known?.songs?:0,known?.bytes?:0,
    when{scan!=null->WatchedFolderState.Scanning;lost->WatchedFolderState.Unavailable;else->WatchedFolderState.Watching},
    scannedFiles=((scan?.imported?:0)+(scan?.rejected?:0)).toInt(),totalFiles=maxOf(scan?.discovered?:0,known?.songs?.toLong()?:0).toInt(),newFound=(scan?.fresh?:0).toInt())

internal class DesktopLibraryController(directory:File,bridge:DesktopAudioBridge,private val publish:(LibraryProjection)->Unit,private val progress:(String)->Unit,private val folders:(List<WatchedFolderInfo>)->Unit={}):AutoCloseable {
    val store=SqliteLibraryRepository(File(directory,"library"))
    val artwork=ArtworkRepository(File(directory,"cover-art"),File(directory,"artwork-incoming")).also{it.addressOf=store::artworkAddress}
    val accountCache=ProviderLibraryCache(store)
    val playlists=PlaylistRepository(store)
    val history=HistoryRepository(store)
    /**
     * Owner, 24 December 2026: history is kept for good unless someone chooses less. The old default of 90 days is stored on
     * every PC where any history setting was once changed, synced or restored, and nothing tells it from a choice. So the
     * listener is asked once, and no play is deleted for its age until they answer ([setHistoryPrivacy] is any answer).
     */
    private val historyChoiceFile=File(directory,"history-choice")
    @Volatile internal var historyChoicePending=!historyChoiceFile.isFile&&store.privacy(Scopes.LOCAL).let{it.saveHistory&&it.retentionDays==OLD_HISTORY_DAYS}
        private set(value){field=value;history.agePaused=value}
    init{history.agePaused=historyChoicePending}
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var lyricsSearch:LyricsSearchSource?=null
    internal fun ownLyricsSearch(source:LyricsSearchSource){lyricsSearch=source}
    internal fun launchLyricsWork(block:suspend CoroutineScope.()->Unit):Job=scope.launch(block=block)
    val genres=DesktopEncoreGenres(store)
    private var genreJob:Job?=null
    private var lastGenreCheck=0L
    private val probe=DesktopMediaProbe(bridge)
    private val scanLock=kotlinx.coroutines.sync.Mutex()
    @Volatile private var selectedPlaylist:String?=null
    fun selectPlaylist(id:String){selectedPlaylist=id;scope.launch{refresh()}}
    @Volatile internal var playlistOwner:String=Scopes.GUEST;private set
    fun setPlaylistOwner(owner:String){Scopes.validate(owner);playlistOwner=owner;scope.launch{refresh()}}
    private var priorAnchor:AudioEvent.ClockAnchor?=null
    private var pendingHeard=0L
    private var pendingSong:SongItem?=null
    private var pendingOccurrence:String?=null
    private var pendingStarted=0L
    private var pendingHistoryEpoch=0L
    private data class HeardOccurrence(val epoch:Long,val entry:String,val cycle:Long)
    private var priorSong:SongItem?=null
    private val listeningOccurrences=object:LinkedHashMap<HeardOccurrence,String>(32,0.75f,true){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<HeardOccurrence,String>?)=size>256
    }
    private lateinit var historyJob:Job
    /**
     * HOST-03: a full buffer used to fail the clock-anchor handler with "Listening history writer is overloaded".
     * The oldest spans are dropped instead; [droppedHeardSpans] is a diagnostic surface for that.
     */
    private val heardChannel=kotlinx.coroutines.channels.Channel<Triple<SongItem,ListeningSpan,Long>>(HEARD_CAPACITY,onBufferOverflow=kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    /** Spans evicted by the DROP_OLDEST policy, since start (a high-water measurement). A number only: no identity. */
    internal val droppedHeardSpans=java.util.concurrent.atomic.AtomicLong()
    /** Spans offered to the writer and spans it took; with the buffer capacity they bound how many were evicted. */
    /**
     * 23 December 2026: called once a play has been listened to (30 s, or half a short song). Nothing marked a streamed song
     * as heard, so the daily clean-up took every one of them for skipped and removed it after three days.
     */
    @Volatile internal var onListened:((SongItem)->Unit)?=null
    private var listeningPlay:String?=null
    private var listeningSong:SongItem?=null
    private val listened=DesktopCacheHeard{_,_->listeningSong?.let{song->onListened?.invoke(song)}}
    private val heardOffered=java.util.concurrent.atomic.AtomicLong()
    private val heardWritten=java.util.concurrent.atomic.AtomicLong()
    /** Credit each hardware frame once, to the displayed occurrence; overlapping decks do not double time. */
    fun presented(anchor:AudioEvent.ClockAnchor,song:SongItem){
        val prior=priorAnchor;val previousSong=priorSong
        if(anchor.sampleRate<=0||(prior!=null&&prior.timelineEpoch==anchor.timelineEpoch&&anchor.samplesRendered<prior.samplesRendered))return
        priorAnchor=anchor;priorSong=song
        fun presentation(value:AudioEvent.ClockAnchor)=value.presentation?:value.currentEntryId?.let{
            AudioPresentation(it,value.contentPositionMs,value.playbackRate,0,0)
        }
        val current=presentation(anchor)?:return
        val key=HeardOccurrence(anchor.timelineEpoch,current.entryId,current.cycle)
        if(prior==null||previousSong==null||anchor.timelineEpoch!=prior.timelineEpoch||anchor.sampleRate!=prior.sampleRate){flushListening();return}
        val previous=presentation(prior)?:return
        val previousKey=HeardOccurrence(prior.timelineEpoch,previous.entryId,previous.cycle)
        if(anchor.presentation==null&&prior.contentPositionMs>anchor.contentPositionMs+200){
            flushListening();listeningOccurrences.remove(key);return
        }
        val frames=anchor.samplesRendered-prior.samplesRendered
        if(frames<=0||frames>anchor.sampleRate*5L)return
        val totalMs=anchor.samplesRendered*1000/anchor.sampleRate-prior.samplesRendered*1000/anchor.sampleRate
        val wallStart=System.currentTimeMillis()-totalMs
        val boundary=if(key==previousKey)anchor.samplesRendered else current.startedAtFrame.coerceIn(prior.samplesRendered,anchor.samplesRendered)
        fun credit(from:Long,until:Long,track:SongItem,occurrence:HeardOccurrence){
            val ms=until*1000/anchor.sampleRate-from*1000/anchor.sampleRate
            if(ms<=0)return
            val identity=listeningOccurrences.getOrPut(occurrence){java.util.UUID.randomUUID().toString()}
            listeningSong=track
            listened.tick(track.scope,track.id,track.durationMs,ms,newPlay=identity!=listeningPlay);listeningPlay=identity
            if(pendingSong?.id!=track.id||pendingSong?.scope!=track.scope||pendingOccurrence!=identity)flushListening()
            // J5 (23 December 2026): one row for up to five seconds of music; it was one row a second, 271 MB for 90 days.
            if(pendingHeard>0&&pendingHeard+ms>HEARD_ROW_MS)flushListening()
            if(pendingHeard==0L){
                pendingStarted=wallStart+(from-prior.samplesRendered)*1000/anchor.sampleRate
                pendingSong=track;pendingOccurrence=identity;pendingHistoryEpoch=history.epoch(track.scope)
            }
            pendingHeard+=ms
            if(pendingHeard>=HEARD_ROW_MS)flushListening()
        }
        credit(prior.samplesRendered,boundary,previousSong,previousKey)
        credit(boundary,anchor.samplesRendered,song,key)
    }
    private fun flushListening(){
        val song=pendingSong;val occurrence=pendingOccurrence;val ms=pendingHeard
        if(song!=null&&occurrence!=null&&ms>0){
            var remaining=ms;var started=pendingStarted
            while(remaining>0){
                val heard=minOf(remaining,HEARD_ROW_MS)
                val span=ListeningSpan(song.scope,java.util.UUID.randomUUID().toString(),occurrence,song.id,started,heard)
                queueHeard(song,span,pendingHistoryEpoch)
                started+=heard;remaining-=heard
            }
        }
        pendingHeard=0;pendingSong=null;pendingOccurrence=null
    }
    /** HOST-03: never throws into the playback clock-anchor handler; a full buffer drops its oldest span and counts it. */
    internal fun queueHeard(song:SongItem,span:ListeningSpan,epoch:Long){
        // A radio station of the world is not a song: it stays out of the library and its figures.
        if(stationKeyId(song.id)!=null)return
        if(!heardChannel.trySend(Triple(song,span,epoch)).isSuccess){droppedHeardSpans.incrementAndGet();return}
        // What the writer has taken plus the buffer capacity bounds the spans still waiting; anything above is evicted.
        val overflow=heardOffered.incrementAndGet()-heardWritten.get()-HEARD_CAPACITY
        if(overflow>0)droppedHeardSpans.updateAndGet{maxOf(it,overflow)}
    }
    private val scanner=LibraryScanner(store,probe::probe){record->decorate(record)}
    private val watcher=DirectoryWatchCoordinator(store::roots){root->scan(root)}
    init {
        scope.launch {store.revisions.debounce(100).collect{refresh()}}
        // Owner, 23 November 2026: the history settings reach every scope, signed-in accounts included, as on the phone.
        // Account scopes kept the defaults (save on, 90 days) before; they now take the choice made in Settings.
        applyChosenPrivacy()
        historyJob=scope.launch{for((song,span,epoch) in heardChannel){heardWritten.incrementAndGet();if(song.id.isBlank())continue;try{if(chosenPrivacy(song.scope).saveHistory){if(store.get(song.scope,song.id)==null)store.upsert(song.record());history.record(span,epoch)}}catch(cancel:CancellationException){throw cancel}catch(error:Exception){progress("Listening history: ${error.message?.take(120)}")}}}
        // Lag audit (11 December 2026): the start's retention pass runs here with the daily ones, off the host's start.
        scope.launch{while(isActive){runCatching{retainAll()}.onFailure{progress("History retention: ${it.message?.take(100)}")};delay(HISTORY_RETAIN_EVERY_MS)}}
    }
    /** The choice made in Settings (kept on the local scope), copied onto [scope] first if that scope differs. */
    private fun chosenPrivacy(scope:String):PrivacyPreferences{
        val chosen=store.privacy(Scopes.LOCAL)
        if(store.privacy(scope)!=chosen)store.setPrivacy(scope,chosen)
        return chosen
    }
    /** Lag audit (11 December 2026): a durable (synced) write only when some scope's choice actually differs. */
    private fun applyChosenPrivacy(){val chosen=store.privacy(Scopes.LOCAL);val differing=history.scopes().filter{store.privacy(it)!=chosen}
        if(differing.isNotEmpty())store.transaction(durable=true){differing.forEach{if(privacy(it)!=chosen)setPrivacy(it,chosen)}}}
    /** Applies retention to every scope; at start, then once a day while the app runs. */
    private fun retainAll()=history.scopes().forEach(history::retain)
    fun stopped(){flushListening();priorAnchor=null;priorSong=null}
    private fun resetListening(){pendingHeard=0;pendingSong=null;pendingOccurrence=null;priorAnchor=null;priorSong=null;listeningOccurrences.clear()}
    fun clearHistory(){
        resetListening()
        store.transaction(durable=true){history.scopes().forEach(history::clear)}
    }
    /** Clears one history scope (all plays if [sinceMs] is null, or plays since [sinceMs]), leaving other scopes intact. */
    fun clearHistoryScope(scope:String,sinceMs:Long?){
        resetListening()
        history.setAside(scope)
        if(sinceMs==null) history.clear(scope) else history.clearSince(scope,sinceMs)
    }
    fun bringBackHistory():Boolean{resetListening();return history.bringBack()}
    fun forgetClearedHistory()=history.forgetAside()
    fun setHistoryPrivacy(preferences:PrivacyPreferences){
        if(store.privacy(Scopes.LOCAL).genreLookup!=preferences.genreLookup){genres.invalidate();genreJob?.cancel();lastGenreCheck=0L}
        resetListening()
        if(historyChoicePending){runCatching{historyChoiceFile.writeText("${preferences.retentionDays}")};historyChoicePending=false}
        store.transaction(durable=true){(history.scopes()+Scopes.LOCAL).distinct().forEach{setPrivacy(it,preferences)}}
        retainAll()
    }
    suspend fun decorate(record:TrackRecord):TrackRecord=try{artwork.obtain(record)}catch(cancel:CancellationException){throw cancel}catch(error:Exception){progress("Cover unavailable for ${record.title}: ${error.message?.take(100)}");record.copy(artworkUrl=record.artworkUrl?.takeUnless{it.startsWith("incoming:")})}
    fun migrate(snapshot:String,tracks:List<SongItem>){
        if(tracks.isNotEmpty())LegacyDesktopStoreReader(store).importVerifiedSnapshot(snapshot,tracks.map{it.record()})
    }
    fun importLegacy(directory:File){
        val files=listOf(File(directory,"library-state.db"),File(directory,"library-state.db-wal")).filter{it.isFile}
        if(files.isEmpty())return
        val reader=LegacyDesktopStoreReader(store)
        // Every original is independently backed up and audited before any new authority is used.
        val schema=files.firstOrNull{it.name=="library-state.db"&&it.length()<=32L*1024*1024}?.bufferedReader()?.use{it.readLine()?.removePrefix("SCHEMA|")?.toIntOrNull()}
        files.forEach{file->val result=reader.importFile(file,expectedSchema=schema);progress("Legacy import: ${result.imported} adopted, ${result.quarantined} quarantined. Report: ${result.reportPath}")}
    }
    fun start(reconcileDelayMs:Long=0){watcher.reconcileAll(reconcileDelayMs);scope.launch{refresh();publishFolders()}}
    fun register(directory:File){scope.launch{try{
        val canonical=directory.canonicalPath
        val root=LocalRoot(SqliteLibraryRepository.digest(canonical),canonical,true)
        watcher.admit(root.id);store.registerRoot(root);watcher.register(root);scan(root);watcher.register(root)
    }catch(cancel:CancellationException){throw cancel}catch(error:Exception){progress("Library scan failed: ${error.message?.take(160)}")}}}
    /** Feature 36: the folders of On this PC, with what is being read in them. */
    private val scans=java.util.concurrent.ConcurrentHashMap<String,ScanProgress>()
    private val lostFolders=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile private var foldersShownAt=0L
    private fun publishFolders(){
        foldersShownAt=System.nanoTime()
        try{val known=store.rootSummaries();folders(store.roots().map{root->watchedFolder(root,known[root.id],scans[root.id],root.id in lostFolders)})}catch(error:Exception){progress("Watched folders could not be read: ${error.message?.take(120)}")}
    }
    fun rescan(id:String){scope.launch{store.roots().firstOrNull{it.id==id}?.let{scan(it);watcher.register(it)}}}
    /** The folder's files stay where they are; only Riff's list changes. A folder inside or around it keeps its own songs. */
    fun stopWatching(id:String){scope.launch{
        val root=store.roots().firstOrNull{it.id==id}?:return@launch
        watcher.forget(id)
        scanLock.lock();try{store.forgetRoot(id);scans.remove(id);lostFolders.remove(id)}finally{scanLock.unlock()}
        publishFolders()
        store.roots().filter{it.path.isInside(root.path)||root.path.isInside(it.path)}.forEach{scan(it)}
    }}
    private suspend fun scan(root:LocalRoot){scanLock.lock();try{
        if(watcher.isForgotten(root.id))return
        scans[root.id]=ScanProgress(root.id,0,0,0);publishFolders()
        scanner.scan(root).takeWhile{!watcher.isForgotten(root.id)}.collect{state->
        scans[root.id]=state
        if(state.complete){if(state.error==null)lostFolders.remove(root.id) else lostFolders.add(root.id)}
        else if(System.nanoTime()-foldersShownAt>FOLDER_SHOW_NS)publishFolders()
        progress(state.error?:if(state.complete)"Library: ${state.imported} imported, ${state.rejected} rejected" else "Scanning: ${state.imported}/${state.discovered}, ${state.rejected} rejected")}}catch(cancel:CancellationException){throw cancel}catch(error:Exception){progress("Library scan failed: ${error.message?.take(160)}")}finally{scans.remove(root.id);scanLock.unlock();publishFolders()}}
    suspend fun inspectImportedAudio(file:File):TrackRecord=runInterruptible(Dispatchers.IO){probe.probe(file)}
    suspend fun import(file:File):SongItem {
        val record=decorate(runInterruptible(Dispatchers.IO){probe.probe(file)})
        val existing=record.fileIdentity?.let(store::byIdentity)
        val actual=record.copy(id=existing?.id?:record.id)
        store.transaction(durable=true){
            upsert(actual)
            val attrs=java.nio.file.Files.readAttributes(file.toPath(),java.nio.file.attribute.BasicFileAttributes::class.java)
            recordLocation(file.canonicalPath,null,actual.id,checkNotNull(actual.fileIdentity),attrs.lastModifiedTime().toMillis(),attrs.size(),0)
        }
        return song(checkNotNull(store.get(actual.scope,actual.id)))
    }
    fun search(query:String):List<SongItem> =(store.search(Scopes.LOCAL,query)+store.search(Scopes.GUEST,query)).map(::song)
    /** HOST-05: artwork fetches run a few at a time, and the page is written in one bulk transaction, not one per track. */
    private val decorationGate=kotlinx.coroutines.sync.Semaphore(8)
    suspend fun saveProvider(tracks:List<SongItem>,isCurrent:()->Boolean={true}):List<SongItem> =withContext(Dispatchers.IO){
        val expected=tracks.map{item->item.record().copy(scope=Scopes.GUEST,sourceKind="youtube",sourcePath=null)}
        val records=coroutineScope{expected.map{record->async{decorationGate.withPermit{decorate(record)}}}.awaitAll()}
        if(!isCurrent())throw CancellationException("Account changed while loading")
        store.upsertAll(records.asSequence())
        records.map{record->song(checkNotNull(store.get(record.scope,record.id)))}
    }
    fun song(record:TrackRecord):SongItem {
        val art=record.artworkKey?.let(artwork::metadata)
        return SongItem(record.id,record.title,record.artist,record.album,record.durationMs,Color(art?.dominant?:0xFF181A22.toInt()),art?.mesh?:IntArray(36){0xFF181A22.toInt()},emptyList(),record.scope,record.sourcePath,record.artworkKey,record.albumId,record.artistId,record.available,record.artworkUrl,record.isEpisode,record.isLive,record.isVideo,record.trackNumber)
    }
    /**
     * HOST-02: Encore depends on history (and the track metadata its rollups name), not on download progress or
     * playlist edits, so it follows [SqliteLibraryRepository.historyRevisions]. The old `revisions` sampler refreshed
     * 29 queries every 2 s while a download wrote progress.
     */
    fun observeEncore(period:com.musicglass.data.encore.EncorePeriod,scopes:List<String> = listOf(Scopes.LOCAL,Scopes.GUEST)):Flow<com.musicglass.data.encore.EncoreSummary> = flow {
        val activeScopes=scopes.distinct().onEach(Scopes::validate)
        com.musicglass.data.encore.EncoreRepository(com.musicglass.data.encore.EncoreReadDatabase(store),genres={names->genres.cached(activeScopes,names)}).use{repository->
            fun read():com.musicglass.data.encore.EncoreSummary {
                val actual=if(period.range==com.musicglass.data.encore.EncoreRange.All)
                    com.musicglass.data.encore.EncorePeriod.containing(period.range,period.end.minusDays(1),com.musicglass.data.encore.EncorePeriod.firstDayOfWeek(),repository.historyStart(activeScopes))else period
                val value=repository.summary(activeScopes,actual,System.currentTimeMillis())
                if(activeScopes.any{store.privacy(it).genreLookup}&&genreJob?.isActive!=true&&System.currentTimeMillis()-lastGenreCheck>=60000){
                    val candidates=repository.genreArtists(activeScopes);lastGenreCheck=System.currentTimeMillis()
                    genreJob=this@DesktopLibraryController.scope.launch{genres.refresh(candidates)}
                }
                return value
            }
            emit(read());emitAll(store.historyRevisions.sample(2000).map{read()})
        }
    }.flowOn(Dispatchers.IO)
    private val refreshLock = Any()
    private var cachedMetaRevision = -1L
    private var cachedTracks: List<SongItem> = emptyList()
    private var cachedTrackCount = 0L
    private var cachedPlaylistRevision = -1L
    private var cachedPlaylistOwner: String? = null
    private var cachedSelectedPlaylist: String? = null
    private var cachedPlaylists: List<PlaylistItem> = emptyList()
    private var cachedScanIssueRevision = -1L
    private var cachedScanIssues: List<Pair<String, String>> = emptyList()
    private var cachedDownloadRevision = -1L
    private var cachedDownloads: List<DesktopDownloadItem> = emptyList()
    /** DATA-06: the history summary is a full scan (~405 ms on a large library); it follows history revisions only. */
    private var cachedHistoryRevision = -1L
    private var cachedHistoryOwner: String? = null
    private var cachedTotals: ListeningTotals? = null
    private var cachedWeekStart = Long.MIN_VALUE
    private var cachedPrivacy: PrivacyPreferences = PrivacyPreferences()
    internal var playlistQueryCount = 0L
    internal var downloadQueryCount = 0L
    internal var historyQueryCount = 0L
    fun refresh(){
        // Lag audit Fix 6 + scoped revisions: 1-second listening-history flushes bump store.revisions without touching
        // tracks, playlists, scan issues, or downloads; skip those SQL queries entirely when their table revisions match.
        val projection = synchronized(refreshLock) {
            val projectionRevision=store.revisions.value
            val metaRevision=store.localTrackRevisions.value
            val tracks: List<SongItem>
            val count: Long
            if(metaRevision==cachedMetaRevision){
                tracks=cachedTracks
                count=cachedTrackCount
            }else{
                // J6 (23 December 2026): every local song. The pages and "Sounds like this" used to see the first 500 only.
                val nextTracks=allPages{limit,offset->store.tracks(Scopes.LOCAL,limit,offset)}.map(::song)
                tracks=if(nextTracks==cachedTracks)cachedTracks else nextTracks
                count=tracks.size.toLong()
                cachedMetaRevision=metaRevision
                cachedTracks=tracks
                cachedTrackCount=count
            }
            val owner=playlistOwner
            val selPlaylist=selectedPlaylist
            val plRevision=store.playlistRevisions.value
            val list: List<PlaylistItem>
            if(plRevision==cachedPlaylistRevision&&owner==cachedPlaylistOwner&&selPlaylist==cachedSelectedPlaylist){
                list=cachedPlaylists
            }else{
                playlistQueryCount++
                val nextList=(playlists.list(Scopes.LOCAL)+if(owner==Scopes.LOCAL)emptyList()else playlists.list(owner)).map{p->val key=playlistPresentationId(p.scope,p.id);val selected=selPlaylist==key;val entries=if(selected)allPages{limit,offset->playlists.entries(p.scope,p.id,limit,offset)}else playlists.entries(p.scope,p.id,1);val songs=entries.map{song(it.track)};PlaylistItem(key,p.title,p.description,songs.firstOrNull()?.dominantColor?:RiffColors.raised,songs,if(selected)entries.map{it.entryId}else emptyList(),if(selected)entries.size.toLong()else playlists.count(p.scope,p.id),p.scope,p.id)}
                list=if(nextList==cachedPlaylists)cachedPlaylists else nextList.also{cachedPlaylists=it}
                cachedPlaylistRevision=plRevision
                cachedPlaylistOwner=owner
                cachedSelectedPlaylist=selPlaylist
            }
            val issueRevision=store.scanIssueRevisions.value
            val issues: List<Pair<String, String>>
            if(issueRevision==cachedScanIssueRevision){
                issues=cachedScanIssues
            }else{
                val nextIssues=store.scanIssues()
                issues=if(nextIssues==cachedScanIssues)cachedScanIssues else nextIssues.also{cachedScanIssues=it}
                cachedScanIssueRevision=issueRevision
            }
            val dlRevision=store.downloadRevisions.value
            val downloads: List<DesktopDownloadItem>
            if(dlRevision==cachedDownloadRevision){
                downloads=cachedDownloads
            }else{
                downloadQueryCount++
                // Owner, 11 December 2026 ("downloaded songs aren't deleting"): a removed download leaves every list at
                // once. Its files go when Windows lets them (a song playing from one holds it open); the worker retries.
                val nextDownloads=DownloadRepository(store).list().filter{it.state!=DownloadState.Removing}.mapNotNull{job->store.get(job.scope,job.trackId)?.let{DesktopDownloadItem(job,song(it))}}
                downloads=if(nextDownloads==cachedDownloads)cachedDownloads else nextDownloads.also{cachedDownloads=it}
                cachedDownloadRevision=dlRevision
            }
            // DATA-06: listening-history flushes, download ticks and playlist toggles all bump `revisions`; only a
            // history (or the track metadata its rollups name) write changes the summary, so everything else reuses
            // the last scan and the privacy choice. `historyRevisions` bumps on privacy writes too.
            val historyRevision=store.historyRevisions.value
            val weekStart=com.musicglass.data.encore.EncorePeriod.containing(com.musicglass.data.encore.EncoreRange.Week,java.time.LocalDate.now(),
                com.musicglass.data.encore.EncorePeriod.firstDayOfWeek(),null).start.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val totals: ListeningTotals
            val privacy: PrivacyPreferences
            if(historyRevision==cachedHistoryRevision&&owner==cachedHistoryOwner&&weekStart==cachedWeekStart&&cachedTotals!=null){
                totals=checkNotNull(cachedTotals);privacy=cachedPrivacy
            }else{
                historyQueryCount++
                totals=history.totals(listOf(Scopes.LOCAL,owner).distinct(),weekStart)
                privacy=store.privacy(Scopes.LOCAL)
                cachedTotals=totals
                cachedWeekStart=weekStart
                cachedPrivacy=privacy
                cachedHistoryRevision=historyRevision
                cachedHistoryOwner=owner
            }
            LibraryProjection(tracks,count,list,totals,privacy,issues,downloads,projectionRevision,owner,historyChoicePending)
        }
        publish(projection)
    }
    private companion object { const val HEARD_CAPACITY=512; const val HEARD_ROW_MS=5000L }
    override fun close(){flushListening();heardChannel.close();watcher.close();runBlocking{withTimeoutOrNull(5000){historyJob.join();scope.coroutineContext[Job]?.children?.toList()?.let{jobs->jobs.forEach{it.cancel()};jobs.joinAll()};lyricsSearch?.invalidate()}};scope.cancel();genres.close();store.close()}
}

internal fun SongItem.record()=TrackRecord(scope,id,title,artist,album,durationMs.coerceAtLeast(0L),if(id.startsWith("youtube:")||id.startsWith("yt:")||playbackSource.startsWith("youtube:")||playbackSource.startsWith("yt:"))"youtube"else"local",sourcePath?:id.takeIf{File(it).isAbsolute},artistId=artistId,albumId=albumId,artworkKey=artworkKey,artworkUrl=artworkUrl,available=available,isEpisode=isEpisode,isLive=isLive,isVideo=isVideo,trackNumber=trackNumber?.takeIf{it in 1..1000000})
