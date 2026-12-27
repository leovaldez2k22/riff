package com.musicglass.desktop

import java.io.File
import com.musicglass.data.*
import com.musicglass.desktop.sync.toSyncSong
import com.musicglass.sync.RemoteCommand
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.async
import kotlinx.serialization.json.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * PLAN.md Task 3.6: the actor's state and the work every command group shares. [DesktopHost] is the API the UI and
 * tests use; the command groups live in their own controllers. One actor owns durable desired state; only worker
 * acknowledgements/anchors establish playback.
 */
internal class HostContext(
    val audioBridge: DesktopAudioBridge = DesktopAudioBridge(),
    internal val directory: File = DesktopPaths.root,
    internal val executor: java.util.concurrent.Executor = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "RiffController").apply { isDaemon = true } },
    initialState: HostSnapshot = HostSnapshot(),
    internal val describeSource: (String, DurableAudioSource?) -> DurableAudioSource = { key, prior -> describeAudioSource(key, prior) },
    internal val audioExecutor:java.util.concurrent.Executor,
    internal val enableDataLayer:Boolean = true,
    internal val catalogGateway:(suspend (DesktopCommand.BrowseProvider)->DesktopCatalogPage)?=null,
    internal val searchProvider: (suspend (String) -> List<SongItem>)? = null,
    internal val sessionTiming: SessionTiming = SessionTiming(),
    givenLyrics:LyricsLookup=DesktopLyricsLookup(),
    internal val replayPeaks:ReplayPeaks?=null,
    internal val scrobbleFactory:((File,SqliteLibraryRepository)->DesktopScrobbling)?=null,
    internal val accountRuntimeFactory:((File,AccountSessionCoordinator,CoroutineScope)->DesktopAccountRuntime)?=null,
    internal val accountMutationFactory:((MusicSessionLease)->AccountMutationClient)?=null,
    internal val m4aBackend:M4aBackend?=null,
    internal val blendLookup:(suspend(String)->ProviderHomeCard?)?=null,internal val blendWaitMs:Long=30000,
    internal val djDecoder:PcmDecoderFactory?=null,
    internal val singModelFactory:((File)->SingInference)?=null,internal val singDecoder:PcmDecoderFactory?=null,internal val singSource:((SongItem)->SingInput?)?=null,internal val singPollMs:Long=2000,internal val singWorkPriority:Int=Thread.MIN_PRIORITY,
    /** BOOT-02: `settings.json` already read by the cold bootstrap; [loadSettings] consumes it once instead of re-reading. */
    preloadedSettings:SettingsLoad?=null
) : AutoCloseable {
    internal val lyricsLookup:LyricsLookup=ServerLyricsLookup(givenLyrics){song->JellyfinId.of(song.id)?.let{id->jellyfin.music(id)?.lyrics(id.item,song.durationMs)}}
    /** Consumed by the first [loadSettings] call on the actor; never read again, so a later save still writes to disk. */
    private var pendingPreloadedSettings:SettingsLoad?=preloadedSettings
    /** The running data import or export, and whether Cancel was pressed (DesktopBackupImport.cancelDataTransfer). */
    @Volatile internal var transferJob:kotlinx.coroutines.Job?=null
    internal val transferStop=java.util.concurrent.atomic.AtomicBoolean()
    internal val backgroundService=lazy { DesktopSongBackground(File(directory,"song-background")) }
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /**
     * State split (11 December 2026): the library scan reports each file, about 40 times a second for the first 10 s
     * after start, and every report was a new snapshot that reran the window's top level. The latest report is kept
     * and published at most every [SCAN_STATUS_EVERY_MS]; the last one always arrives.
     */
    private val scanStatusUpdates = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.CONFLATED).also { updates ->
        scope.launch {
            for (message in updates) {
                enqueue { if (snapshot.running) mutableState.value = snapshot.copy(scanStatus = message) }
                kotlinx.coroutines.delay(SCAN_STATUS_EVERY_MS)
            }
        }
    }
    internal val mutableState = MutableStateFlow(initialState)
    private var neverPlayRepeatSuppressed=false
    internal val outputResume=OutputResume()
    private val outputWatchGeneration=java.util.concurrent.atomic.AtomicLong(1)
    private var outputRouteSequence=0L
    private var playRequestSerial=0L
    private var playRequestPending=false
    /**
     * A select the engine has applied, whose follow-up Play has not been sent yet ([reconcile] sets it on the audio
     * executor; the actor clears it when it sends that Play). 25 November 2026: a paused event in that gap was taken
     * for the end of a one-time never-play override, which dropped the override and the Play with it.
     */
    @Volatile private var selectAwaitingStart=false
    /**
     * The engine's event sequence number a play answer carried. Events and answers travel apart, so a paused event the
     * engine sent before it started could arrive after the answer and undo it; events at or under this are dropped.
     * Reset with [lastEpoch] when a worker starts, since its numbering starts again.
     */
    private var playbackEventFloor=-1L
    /**
     * The bridge connection [playbackEventFloor] belongs to. A restarted worker numbers its events from zero again, and
     * not every restart path resets the floor (or resets it before an answer from the old worker lands), so the floor
     * only applies while that connection is still the current one.
     */
    private var playbackEventFloorConnection=-1L
    private var outputAuthority:AccountToken?=null
    private fun updateOutputAuthority(){if(outputAuthority!=accounts.token.value){outputResume.reset();outputAuthority=accounts.token.value
        // T7.1/T7.2: `Your rooms` and episode checkpoints are scoped like history; a new account reads its own.
        if(enableDataLayer){refreshRadioRooms();refreshEpisodeProgress()}}}
    internal fun outputWatchCommand(value:HostSnapshot=snapshot)=AudioCommand.WatchOutput(audioBridge.nextId(),outputWatchGeneration.get(),value.resumeOutput||value.pauseOnMute||value.spatialAudioEnabled)
    internal fun invalidateOutputWatch(){outputWatchGeneration.incrementAndGet();outputRouteSequence=0}
    internal fun configureOutputWatch(){audio(outputWatchCommand())}
    internal val queueOrder=QueueOrder().apply{loaded(initialState.isShuffle,initialState.unshuffledOrder)}
    internal val navigation = NavigationController(initialState.currentRoute, RouteArgs(
        initialState.activeAlbumId, initialState.activeArtistId, initialState.activePlaylistId,
        initialState.catalogRequest
    ))
    /** Sources this process hashed itself (import or sync). Restored descriptors aren't here, so restore verifies in full. */
    /** The last albums and artists opened from the library; the actor's own. */
    internal val keptCollections=object:LinkedHashMap<Pair<String,String>,Pair<CollectionCard?,List<SongItem>>>(8,0.75f,true){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<Pair<String,String>,Pair<CollectionCard?,List<SongItem>>>?)=size>6
    }
    internal var collectionGeneration=0L
    internal val hashedSources: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    val state: StateFlow<HostSnapshot> = mutableState
    /** PLAN.md Task 2.10: answers the engine's `NeedSource` requests, in order. */
    internal val sourceExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "RiffSourceRequests").apply { isDaemon = true } }
    val snapshot get() = mutableState.value
    /**
     * PLAN.md Task 3.1: the playing position. Clock anchors update this and not [state], which changes only for the
     * current or second entry, the sleep plan, or the host's own changes. The snapshot's `playbackPositionMs` is a
     * checkpoint: commands refresh it from the clock first ([refreshCheckpoint]), and saves read the clock.
     */
    internal val mutableClock = MutableStateFlow(PlaybackClock(entryId=initialState.currentEntryId,positionMs=initialState.playbackPositionMs,
        secondaryEntryId=initialState.secondaryEntryId,secondaryPositionMs=initialState.secondaryPositionMs,presentation=initialState.presentation))
    val clock: StateFlow<PlaybackClock> = mutableClock
    /**
     * PLAN.md Task 3.3: the catalog, rebuilt on `Dispatchers.Default` only when one of its source lists is a new object.
     * Identity, not equality, so a snapshot change elsewhere doesn't compare long lists either.
     */
    val catalog: StateFlow<DesktopCatalog> by lazy {
        state.distinctUntilChanged{a,b->a.libraryTracks===b.libraryTracks&&a.searchResults===b.searchResults&&a.libraryPlaylists===b.libraryPlaylists&&
            a.collectionTracks===b.collectionTracks&&a.collectionKind==b.collectionKind&&a.collectionId==b.collectionId}
            .map{DesktopCatalog(it.libraryTracks,it.searchResults,it.libraryPlaylists,it.collectionTracks,it.collectionKind,it.collectionId)}
            .flowOn(Dispatchers.Default).stateIn(scope,SharingStarted.Eagerly,DesktopCatalog())
    }
    /** [snapshot] with the clock's position, for readers that show or wait for time until Task 3.2. */
    internal val liveSnapshot: HostSnapshot get() = mutableState.value.withClock(mutableClock.value)
    /** The entry and position the clock last took from the snapshot, so only the host's own changes move it. */
    internal var clockEntry: String? = initialState.currentEntryId
    internal var clockPosition: Long = initialState.playbackPositionMs
    /**
     * Lag audit Fix 6 (27 November 2026): keep the clock aligned if the host changed the snapshot checkpoint directly,
     * without copying the live clock position back into [mutableState] on every command (which republished the root
     * snapshot on every search keystroke, volume step, click, or route change). Commands that need the live position
     * read [liveSnapshot] or [mutableClock].
     */
    internal fun syncClockCheckpoint() {
        if(snapshot.currentEntryId!=clockEntry||snapshot.playbackPositionMs!=clockPosition||snapshot.presentation?.entryId!=mutableClock.value.presentation?.entryId)moveClockToSnapshot()
    }
    /** Actor. Copies the clock's position into the snapshot checkpoint when an explicit checkpoint sync is needed. */
    internal fun refreshCheckpoint() {
        syncClockCheckpoint()
        val live=snapshot.withClock(mutableClock.value)
        if(live!=snapshot){mutableState.value=live;clockEntry=live.currentEntryId;clockPosition=live.playbackPositionMs}
    }
    /** Actor, after every action: a position, entry or play state the host set itself moves the clock too. */
    internal fun followSnapshot() {
        val s=snapshot;val c=mutableClock.value;val playing=clockRuns(s)
        if(s.currentEntryId!=clockEntry||s.playbackPositionMs!=clockPosition)moveClockToSnapshot()
        else if(c.playing!=playing){val now=System.nanoTime();mutableClock.value=c.copy(positionMs=c.positionAt(now),anchorNanos=now,playing=playing,
            presentation=c.presentation?.let{it.copy(positionMs=c.asPresented().positionAt(now))})}
    }
    /** Actor. The clock takes the snapshot's entry and position, anchored now. */
    internal fun moveClockToSnapshot() {
        val s = snapshot
        clockEntry = s.currentEntryId
        clockPosition = s.playbackPositionMs
        mutableClock.value = PlaybackClock(lastEpoch, s.currentEntryId, s.playbackPositionMs, System.nanoTime(), mutableClock.value.rate,
            clockRuns(s), s.secondaryEntryId, s.secondaryPositionMs, s.presentation)
    }
    /**
     * 28 December 2026: a song just picked is still opening while the last one's "playing" stands, and its time counted up
     * without a sound. The clock waits until the engine has it.
     */
    private fun clockRuns(s: HostSnapshot) = s.isPlaying && !s.isBuffering && selectIntent.get() == null && !selectAwaitingStart
    val clockAnchor get() = audioBridge.clockAnchor
    internal var repository: DesktopSessionRepository? = null
    internal var library:DesktopLibraryController?=null
    /**
     * T7.1: `Your rooms` and T7.2: episode resume checkpoints, both on Track 2's SQLite store. Created on use so a host
     * without a data layer (a test, a signed-out shell) never opens one; the snapshot's lists are the UI's copy.
     */
    private val radioRoomRepository:RadioRoomRepository? get()=library?.let{RadioRoomRepository(it.store)}
    private val episodeProgressRepository:EpisodeProgressRepository? get()=library?.let{EpisodeProgressRepository(it.store)}
    /** History is scoped like listening: the machine's own plus the signed-in account's. */
    internal fun historyScopes():List<String> = listOf(Scopes.LOCAL,accounts.token.value.scope).distinct()
    internal fun refreshRadioRooms() {
        val repo=radioRoomRepository?:return
        val rooms=runCatching{repo.list(historyScopes())}.getOrDefault(emptyList())
        if(snapshot.running)mutableState.value=snapshot.copy(radioRooms=rooms)
    }
    internal fun refreshEpisodeProgress() {
        val repo=episodeProgressRepository?:return
        val places=runCatching{repo.recent(historyScopes(),EPISODE_PROGRESS_KEPT)}.getOrDefault(emptyList())
        if(snapshot.running)mutableState.value=snapshot.copy(episodeProgress=places)
    }
    /** When this episode last reached the database, so the playing tick checkpoints at most every 10 s. */
    private var episodeCheckpointNanos=0L
    private val episodeCheckpointGeneration=java.util.concurrent.atomic.AtomicLong()
    /**
     * T7.2: writes where the current episode is, as the phone's `EpisodeKeeper` does at every 10 s while playing and
     * whenever it stops, is moved in or is left. [force] bypasses the 10 s gate for pause, skip and close. The snapshot
     * gets the new list in the same actor pass, so the pages' progress bars follow immediately.
     */
    private val aboutSongs=object:LinkedHashMap<String,SongAbout>(16,.75f,true){override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,SongAbout>?)=size>40}
    internal suspend fun songAbout(track:SongItem):SongAbout {
        val id=publicSongId(track)?:return SongAbout()
        val rights=snapshot.playingExtras?.takeIf{it.trackId==track.id}?.extras?.rights
        synchronized(aboutSongs){aboutSongs[id]}?.let{return it.copy(rights=rights?:it.rights)}
        suspend fun <T> part(read:suspend ()->List<T>):List<T>? = try{kotlinx.coroutines.withContext(Dispatchers.IO){read()}}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){null}
        val (credits,versions)=kotlinx.coroutines.coroutineScope{
            val credits=async{part{publicCatalogProvider.value.credits(id)}};val versions=async{part{publicCatalogProvider.value.otherVersions(id)}}
            credits.await() to versions.await()
        }
        val about=SongAbout(credits.orEmpty(),rights,versions.orEmpty())
        if(credits!=null&&versions!=null)synchronized(aboutSongs){aboutSongs[id]=about}
        return about
    }
    internal val longPlaces=LongPlaces(if(enableDataLayer)File(directory,"long-places.json")else null)
    /** Feature 14: a long mix keeps its place too, at the same moments an episode does. */
    private fun checkpointLongSong(positionMs:Long?,now:Long) {
        val track=snapshot.currentTrack
        if(track.isEpisode||track.durationMs<RESUMED_SONG_MS||track.isLive)return
        if(longPlaces.note(track,(positionMs?:mutableClock.value.positionAt(now)).coerceAtLeast(0L),track.durationMs))scope.launch(Dispatchers.IO){longPlaces.save()}
    }
    private var longCheckpointNanos=0L
    internal fun checkpointEpisode(positionMs:Long?=null, force:Boolean=true) {
        System.nanoTime().let{t->if(force||t-longCheckpointNanos>=EPISODE_CHECKPOINT_MS*1_000_000L){longCheckpointNanos=t;checkpointLongSong(positionMs,t)}}
        val repo=episodeProgressRepository?:return
        if(!enableDataLayer)return
        val now=System.nanoTime()
        if(!force&&now-episodeCheckpointNanos<EPISODE_CHECKPOINT_MS*1_000_000L)return
        val record=episodeRecordAt(positionMs,now) ?: return
        episodeCheckpointNanos=now
        podcastShelf.note(snapshot.currentTrack)
        val gen=episodeCheckpointGeneration.get()
        scope.launch(Dispatchers.IO){
            if(episodeCheckpointGeneration.get()!=gen)return@launch
            runCatching{repo.save(record)}
            enqueue{if(snapshot.running&&episodeCheckpointGeneration.get()==gen)refreshEpisodeProgress()}
        }
    }
    /** Where an episode goes on from, whichever page started it (24 December 2026, problem 45); 0 for a song or a finished one. */
    internal fun placeOf(song:SongItem):Long = if(!song.isEpisode)longPlaces.of(song) else song.id.removePrefix("youtube:").let{id->
        snapshot.episodeProgress.filter{it.episodeId==id}.maxByOrNull{it.updatedMs}?.place()?.resumeMs}?:0L
    /** The checkpoint [checkpointEpisode] would write, or null when there is nothing worth keeping yet. */
    private fun episodeRecordAt(positionMs:Long?, now:Long):EpisodeProgressRecord? {
        val track=snapshot.currentTrack
        if(!track.isEpisode||track.id.isBlank())return null
        val id=track.id.removePrefix("youtube:")
        if(!PLAYABLE_ID.matches(id))return null
        val at=(positionMs?:mutableClock.value.positionAt(now)).coerceAtLeast(0L)
        val whole=track.durationMs.takeIf{it>0}?:snapshot.queueEntries.firstOrNull{it.queueId==snapshot.currentEntryId}?.song?.durationMs?.takeIf{it>0}?:0L
        if(at<EPISODE_SAVE_FLOOR_MS&&snapshot.episodeProgress.none{it.episodeId==id})return null
        // A checkpoint at nothing never replaces a place that was heard: the entry is still being selected.
        if(at==0L&&snapshot.episodeProgress.any{it.episodeId==id})return null
        return EpisodeProgressRecord(accounts.token.value.scope,id,track.albumId,at.coerceIn(0L,whole.takeIf{it>0}?:Long.MAX_VALUE),whole,
            episodeFinished(at,whole),System.currentTimeMillis())
    }
    /** Quit's save: the actor has to have the row before the scope is cancelled, so it is written here, in line. */
    private fun saveEpisodeNow() {
        checkpointLongSong(null,System.nanoTime());longPlaces.save()
        val repo=episodeProgressRepository?:return
        val record=episodeRecordAt(null,System.nanoTime())?:return
        runCatching{repo.save(record)}
        episodeCheckpointNanos=System.nanoTime()
        refreshEpisodeProgress()
    }
    internal val emptyGenreState=MutableStateFlow<GenreLookupState>(GenreLookupState.Idle)
    val genreLookupState:StateFlow<GenreLookupState> get()=library?.genres?.state?:emptyGenreState
    suspend fun encoreGenreFacts(names:List<String>):Map<String,List<String>> = kotlinx.coroutines.withContext(Dispatchers.IO){library?.genres?.cached(historyScopes(),names)?:emptyMap()}

    suspend fun encoreHistory(kind:String,key:String):com.musicglass.data.encore.EncoreHistory?=kotlinx.coroutines.withContext(Dispatchers.IO){
        val authority=library?:return@withContext null
        com.musicglass.data.encore.EncoreRepository(com.musicglass.data.encore.EncoreReadDatabase(authority.store)).use{it.history(historyScopes(),kind,key,java.time.LocalDate.now())}
    }
    private suspend fun <T> encoreRead(read:(com.musicglass.data.encore.EncoreRepository)->T):T?=kotlinx.coroutines.withContext(Dispatchers.IO){
        val authority=library?:return@withContext null
        com.musicglass.data.encore.EncoreRepository(com.musicglass.data.encore.EncoreReadDatabase(authority.store)).use(read)
    }
    /** Every song in the listening history; null while there is no library. */
    suspend fun songUse():Map<String,com.musicglass.data.encore.SongUse>? = try{encoreRead{it.songUse(historyScopes())}}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){null}
    /** Feature 47: the songs of [artist] that were played, by title: one song can have several ids on YouTube. */
    suspend fun knownTitles(artist:String):Set<String> = songUse().orEmpty().values.filter{use->com.musicglass.desktop.automix.artistNames(use.artist).any{it.equals(artist,true)}}.mapTo(HashSet()){titleKey(it.title)}
    private var searchArtistsKept:Triple<List<String>,Long,Set<String>>?=null
    /** The artists this listener comes back to, in small letters; empty without listening history. Never sent anywhere. */
    suspend fun searchArtists():Set<String> {
        val scopes=historyScopes();val now=System.nanoTime()
        searchArtistsKept?.takeIf{it.first==scopes&&now-it.second<SEARCH_ARTISTS_KEPT_NANOS}?.let{return it.third}
        val found=try{encoreRead{ repo->
            val today=java.time.LocalDate.now()
            val ever=com.musicglass.data.encore.EncorePeriod.containing(com.musicglass.data.encore.EncoreRange.All,today,java.time.DayOfWeek.MONDAY,repo.historyStart(scopes))
            repo.top(scopes,ever,com.musicglass.data.encore.EncoreKind.ARTIST,com.musicglass.data.encore.EncoreSort.Plays,300).filter{it.plays>=3}.mapTo(HashSet()){it.title.lowercase()}
        }}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){null}.orEmpty()
        searchArtistsKept=Triple(scopes,now,found)
        return found
    }
    /** The artists played most, by name, for the choice in a smart playlist's rules. */
    suspend fun topArtists():List<String> = encoreRead{ repo->
        val scopes=historyScopes();val today=java.time.LocalDate.now()
        val ever=com.musicglass.data.encore.EncorePeriod.containing(com.musicglass.data.encore.EncoreRange.All,today,java.time.DayOfWeek.MONDAY,repo.historyStart(scopes))
        repo.top(scopes,ever,com.musicglass.data.encore.EncoreKind.ARTIST,com.musicglass.data.encore.EncoreSort.Plays,30).map{it.title}.filter(String::isNotBlank)
    }.orEmpty()
    suspend fun quickSongs(words:String):List<SongItem> = try{kotlinx.coroutines.withContext(Dispatchers.IO){library?.search(words.take(200)).orEmpty()}}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){emptyList()}
    suspend fun quickOnline(words:String):SearchSuggestions = if(!snapshot.searchSuggestionsEnabled)SearchSuggestions()else
        try{publicCatalogProvider.value.suggestions(words.take(100))}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){SearchSuggestions()}
    /** Feature 4: favourites left alone for two months. A song heard once or twice was never one. */
    suspend fun encoreForgotten():List<com.musicglass.data.encore.EncoreItem> =
        encoreRead{it.forgotten(historyScopes(),java.time.LocalDate.now(),limit=60)}.orEmpty().filter{it.plays>=ENCORE_LOVED_PLAYS}.take(ENCORE_LOVED_SHOWN)
    /** Feature 49: what was played on one day, most played first. */
    suspend fun encoreDay(day:java.time.LocalDate):List<com.musicglass.data.encore.EncoreItem> = encoreRead{
        it.top(historyScopes(),com.musicglass.data.encore.EncorePeriod(com.musicglass.data.encore.EncoreRange.Day,day,day.plusDays(1)),
            com.musicglass.data.encore.EncoreKind.SONG,com.musicglass.data.encore.EncoreSort.Plays,100)}.orEmpty()
    private val encorePhotoTried=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    suspend fun encoreArtistPhoto(artist:com.musicglass.data.encore.EncoreItem):String?=kotlinx.coroutines.withContext(Dispatchers.IO) {
        val store=library?.store?:return@withContext null
        val key="encore-photo:"+SqliteLibraryRepository.digest(artist.title.lowercase(java.util.Locale.ROOT))
        val cache=CatalogCacheRepository(store)
        runCatching{cache.get(Scopes.GUEST,key,null)?.payload?.let{kotlinx.serialization.json.Json.parseToJsonElement(it).jsonPrimitive.content}}.getOrNull()?.let{return@withContext it}
        if(!encorePhotoTried.add(key))return@withContext null
        try {
            val url=publicCatalogProvider.value.artistPhoto(artist.title,artist.key.takeIf{it.startsWith("id:")&&it.length<305}?.removePrefix("id:"))
            if(url!=null)runCatching{cache.put(Scopes.GUEST,key,null,kotlinx.serialization.json.JsonPrimitive(url).toString(),null)}
            url
        }catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){null}
    }
    suspend fun encoreTrack(id:String):SongItem?=kotlinx.coroutines.withContext(Dispatchers.IO){
        val authority=library?:return@withContext null
        val candidates=(listOf(accounts.token.value.scope,Scopes.LOCAL,Scopes.GUEST)).distinct()
        candidates.firstNotNullOfOrNull{authority.store.get(it,id)}?.let(authority::song)
    }
    suspend fun lookupLyricsForPhone(track: SongItem): LyricsDocument? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val repo = lyricsRepository ?: return@withContext null
        (lyricsLookup.load(track, repo, false) as? LyricsLoadState.Loaded)?.document
    }
    fun observeEncore(period:com.musicglass.data.encore.EncorePeriod):kotlinx.coroutines.flow.Flow<com.musicglass.data.encore.EncoreSummary?> =
        kotlinx.coroutines.flow.channelFlow {
            val authority=library
            if(authority==null){send(null);return@channelFlow}
            accounts.token.map{it.scope}.distinctUntilChanged().collectLatest{owner->
                val scopes=listOf(Scopes.LOCAL,owner).distinct()
                authority.observeEncore(period,scopes).collect{send(it)}
            }
        }

    internal var downloads:DesktopDownloads?=null
    internal var downloadRemovalGeneration=0L
    internal val downloadProvider=lazy{DesktopProvider(File(directory,"download-provider"),policy={DesktopStreamingPolicy.from(snapshot)})}
    internal var lyricsMemoryKey:LyricsMemoryKey?=null
    internal val lyricsChoiceMemory=linkedMapOf<LyricsMemoryKey,RememberedLyricsChoice>()
    internal var lyricsRequestGeneration=0L
    internal var lyricsPreferencesJob:kotlinx.coroutines.Job?=null
    @Volatile internal var lyricsPreferencesTurn:LyricsTurn?=null
    internal var lyricsRepository:SyncedLyricsRepository?=null
    @Volatile internal var downloadedLyrics:DownloadedLyricsWork?=null
    internal var lyricsJob:kotlinx.coroutines.Job?=null
    val artworkRepository get()=library?.artwork
    val accounts=AccountSessionCoordinator()
    /** SongLinks.kt: a song's album and artist ids from YouTube Music; tests replace it by reflection. */
    internal var songLinkLookup:suspend (String,String)->Pair<String?,String?> = {id,artist->publicCatalogProvider.value.songLinks(id,artist)}
    internal var calmSearch:suspend (String)->List<SongItem> = {query->publicCatalogProvider.value.search(query)}
    internal var handleLookup:suspend (String)->String? = {handle->publicCatalogProvider.value.artistForHandle(handle)}
    internal val publicCatalogProvider=lazy{DesktopProvider(File(directory,"provider"),policy={DesktopStreamingPolicy.from(snapshot)})}
    internal val authentication by lazy{DesktopAuthenticationCoordinator(directory,accounts)}
    internal val accountRuntime=accountRuntimeFactory?.invoke(directory,accounts,scope)?:DesktopAccountRuntime(directory,accounts,scope)
    private val workerMusicLock=Any()
    private var workerMusicLease:MusicSessionLease?=null
    private var workerMusicGeneration=-1L
    @Volatile private var workerMusicSequence=0L
    @Volatile private var handlingMusicSequence=-1L
    @Volatile private var streamRecoveryPlayIntent=false
    private val accountStreamRetries=java.util.concurrent.ConcurrentHashMap<String,Boolean>()
    internal val accountWrites=AccountWriteController(this)
    internal val musicSessions get()=accountRuntime.sessions
    /** True when the worker was given another session, for which it lets go of every song it had open. */
    private fun syncWorkerMusic(clear:Boolean=false):Boolean=synchronized(workerMusicLock){
        if(!audioBridge.connected)return@synchronized false
        val lease=if(clear)null else musicSessions.lease()
        val generation=audioBridge.connectionGeneration
        if(workerMusicGeneration==generation&&workerMusicLease?.session===lease?.session&&workerMusicLease?.token==lease?.token)return@synchronized false
        if(lease==null&&workerMusicLease==null){workerMusicGeneration=generation;return@synchronized false}
        val result=audioBridge.sendCommand(AudioCommand.MusicSessionUpdate(audioBridge.nextId(),++workerMusicSequence,lease?.session),15)
        if(!result.success){audioBridge.restartWorker();val handshake=audioBridge.sendCommand(AudioCommand.Handshake(audioBridge.nextId(),AudioProtocol.BUILD_ID,java.security.SecureRandom().nextLong()));check(handshake.success){"Music worker cleanup failed"};workerMusicLease=null;workerMusicGeneration=audioBridge.connectionGeneration;if(lease!=null){val installed=audioBridge.sendCommand(AudioCommand.MusicSessionUpdate(audioBridge.nextId(),++workerMusicSequence,lease.session),15);check(installed.success){"Music session could not reach the worker"};workerMusicLease=lease};return@synchronized true}
        workerMusicLease=lease;workerMusicGeneration=generation;true
    }
    /** HOST-04: at most one `ACCOUNT_SESSION_REQUIRED` replay per scope per this window, so a stuck source cannot loop. */
    private var requiredRecoveryScope:String?=null
    private var requiredRecoveryNanos=0L
    /**
     * HOST-04 / AUDIO-08: the worker could not open the account source. `ACCOUNT_SESSION_REQUIRED` means the session had
     * not reached the worker yet (an account switch or a worker restart mid-load); once the host's lease is for the
     * fault's scope, one bounded queue replay installs it instead of leaving the song unplayable. The expired path keeps
     * its session probe, so only a confirmed refusal expires the account.
     */
    private fun accountStreamExpired(fault:AudioEvent.Fault){
        val lease=musicSessions.lease()?:return
        if(fault.accountScope!=lease.token.scope)return
        val required=fault.errorCode=="ACCOUNT_SESSION_REQUIRED"
        if(required){
            if(fault.sessionSequence!=0L&&fault.sessionSequence!=workerMusicSequence)return
            val now=System.nanoTime()
            if(requiredRecoveryScope==lease.token.scope&&now-requiredRecoveryNanos<5_000_000_000L)return
            requiredRecoveryScope=lease.token.scope;requiredRecoveryNanos=now
        }else if(fault.sessionSequence!=workerMusicSequence||handlingMusicSequence==fault.sessionSequence)return
        val entry=snapshot.queueEntries.firstOrNull{it.queueId==snapshot.currentEntryId}?:return
        val wanted=snapshot.playWhenReady||snapshot.isPlaying||streamRecoveryPlayIntent
        streamRecoveryPlayIntent=wanted
        if(required){
            // The lease already carries a usable session; the worker simply had not received it. No probe, one replay.
            mutableState.value=snapshot.copy(isPlaying=false,isBuffering=false,busy=false,notificationMessage="Connecting the Music session")
            scope.launch(Dispatchers.IO) {
                enqueue {
                    if(!snapshot.running||snapshot.currentEntryId!=entry.queueId||!accounts.isCurrent(lease.token))return@enqueue
                    workerMusicLease=null;engineView=QueueView(emptyList(),null,engine=EngineQueue.Cold)
                    syncAudioQueue(wanted)
                }
            }
            return
        }
        handlingMusicSequence=fault.sessionSequence
        val key=lease.token.scope+":"+entry.queueId
        if(accountStreamRetries.size>256)accountStreamRetries.keys.removeIf{it!=key}
        val retry=accountStreamRetries.putIfAbsent(key,true)==null
        mutableState.value=snapshot.copy(isPlaying=false,isBuffering=false,busy=false,notificationMessage="Checking the Music session")
        scope.launch(Dispatchers.IO) {
            val result = accountRuntime.checkSession(lease.token, forced = true).await()
            enqueue {
                if (handlingMusicSequence == fault.sessionSequence) handlingMusicSequence = -1
                // A sign-in that has ended is not current any more: endedSignIn has let the song play on.
                if (!snapshot.running || snapshot.currentEntryId != entry.queueId ||
                    !accounts.isCurrent(lease.token)) return@enqueue
                if (retry && result is MusicProbeResult.Accepted) {
                    syncAudioQueue(wanted && streamRecoveryPlayIntent)
                } else {
                    streamRecoveryPlayIntent = false
                    mutableState.value = snapshot.copy(playWhenReady = false, notificationMessage =
                        "YouTube Music playback stopped. Try playing the track again.")
                }
            }
        }
    }
    /**
     * Actor. Owner, 27 December 2026: YouTube ended the sign-in ("connect the source's Music account to play this track"). The
     * queue is still its owner's, so it stays; the worker let the account's sound go, and what was playing goes on signed out.
     * [heard] is from before that: the worker reports a stop and an empty clock while it lets go.
     */
    /**
     * Actor. The worker gets the account's session. 28 December 2026: what played stopped when someone pressed Reconnect, and
     * Play then said that no song was loaded: the worker had let go of it for the new session, and nobody gave it back.
     */
    private fun takeAccountToWorker() {
        onLane {
            val heard = liveSnapshot
            if (syncWorkerMusic()) enqueue {
                if (snapshot.running && heard.currentEntryId != null) endedSignIn(heard.copy(playWhenReady = heard.playWhenReady || snapshot.playWhenReady))
            }
        }
    }
    private fun endedSignIn(heard:HostSnapshot){
        // 28 December 2026: songs that are nobody's open with the account too ([streamTicket]), so they stop with it as well.
        if(snapshot.queueEntries.none{it.song.playbackSource.startsWith("youtube:")&&!it.song.isLive})return
        val wanted=heard.playWhenReady||heard.isPlaying||handlingMusicSequence!=-1L&&streamRecoveryPlayIntent
        engineView=engineView.copy(engine=EngineQueue.Cold);sentSources=emptyMap()
        val same=heard.currentEntryId==snapshot.currentEntryId
        if(same){mutableState.value=snapshot.copy(playbackPositionMs=heard.playbackPositionMs);moveClockToSnapshot()}
        if(wanted&&same)syncAudioQueue(true) else mutableState.value=snapshot.copy(isPlaying=false,playWhenReady=false)
    }
    internal val musicCatalog = ScopedMusicProvider(musicSessions) { lease ->
        DesktopProvider(
            File(directory, "feed-provider/" + (lease?.token?.scope ?: Scopes.GUEST)),
            policy = { DesktopStreamingPolicy.from(snapshot) }, musicSession = lease?.session,
            onRotatedCookies = { rotation ->
                if (lease != null) scope.launch(Dispatchers.IO) { musicSessions.persistRotatedCookies(lease, rotation) }
            }
        )
    }
    val isAuthenticationConfigured get()=accountRuntime.state.value.available
    internal var authenticationJob:kotlinx.coroutines.Job?=null
    internal var catalogJob:kotlinx.coroutines.Job?=null
    internal var lyricsSearchSource:LyricsSearchSource?=null
    /** What Search was asked before the lyrics search took it over; it comes back unless other words were typed there. */
    internal var searchBeforeLyrics:String?=null
    internal var lyricsSearchWatch:kotlinx.coroutines.Job?=null
    internal var searchJob: kotlinx.coroutines.Job? = null
    internal var suggestionsJob:kotlinx.coroutines.Job?=null
    internal var linkJob:kotlinx.coroutines.Job?=null
    internal val linkGeneration=java.util.concurrent.atomic.AtomicLong()
    internal val searchGeneration=java.util.concurrent.atomic.AtomicLong()
    internal val audioOperationGeneration=java.util.concurrent.atomic.AtomicLong()
    /** Lane tasks and file imports started and not yet finished; [awaitIdle] waits for it to reach zero. */
    internal val inFlight=java.util.concurrent.atomic.AtomicInteger()
    /**
     * PLAN.md Task 3.7: goes up whenever the host sets a new desired entry or position (a load, a seek, a pick). A play
     * or pause answer sent under an older value arrives after that newer intent, so it may not move the entry or position.
     */
    internal val positionOwner=java.util.concurrent.atomic.AtomicLong()
    @Volatile internal var audioOperationPending=false
    /**
     * N1 (22 December 2026): a held arrow key sends a seek every 33 ms, sooner than the engine finishes one. While a seek
     * runs, only the newest position is kept and sent when it returns; reloading the queue for each reopened the song
     * several times a second and could leave it stopped. Both belong to the actor.
     */
    internal var seekRunning=false
    internal var queuedSeekMs:Long?=null
    /** The pending load was started by a seek, so later seeks wait for it instead of starting it over. */
    internal var loadRestartedForSeek=false
    /**
     * The newest timeline epoch seen from the current worker. Owner, 21 November 2026: each worker counts its epochs from
     * 1, and only two restart paths reset this, so after the Music session's restart every anchor looked stale and the
     * clock stayed at 0:00 while music played (the queue revision floor had the same flaw). The value now belongs to one connection and starts again on any new one;
     * anchors made before that connection started are still refused (workerStartedNanos).
     */
    internal var lastEpoch: Long
        get() { followConnection(); return epochValue }
        set(value) { followConnection(); epochValue = value }
    private var epochValue = 0L
    private var epochConnection = -1L
    private fun followConnection() {
        val connection = audioBridge.liveGeneration
        if (connection == epochConnection) return
        epochConnection = connection; epochValue = 0
        // The new worker's queue revisions and load epochs start low too; old floors would hide its current entry.
        anchorRevisionFloor = 0; engineEpoch = 0
        workerStartedNanos = maxOf(workerStartedNanos, audioBridge.connectionStartedNanos)
    }
    // --- PLAN.md Task 2.11: queue changes go through planAudio ---
    /** What the engine has confirmed: its entries, their source keys, and whether it holds a queue at all. */
    @Volatile internal var engineView=QueueView(emptyList(),null,engine=EngineQueue.Cold)
    /** The epoch of the engine's last load or select; anchors older than it say nothing about its current entry. */
    @Volatile internal var engineEpoch=0L
    /** Entry id to the stream URL last sent to the engine for it, so a patch sends only what the engine lacks. */
    @Volatile internal var sentSources:Map<String,String> = emptyMap()
    /** Revisions of `PatchQueue` and `SelectEntry`. Only grows, so the engine never takes one as stale wrongly. */
    internal val engineRevision=java.util.concurrent.atomic.AtomicLong()
    /** Anchors from before the last applied select carry an older revision: their current entry and position are ignored. */
    @Volatile internal var anchorRevisionFloor=0L
    /** A track the user chose (a pick, Next, Previous, Play now, the current entry removed). Until the engine has it, anchors do not move the current entry back. */
    internal data class SelectIntent(val entryId:String,val positionMs:Long)
    internal val selectIntent=java.util.concurrent.atomic.AtomicReference<SelectIntent?>(null)
    internal var workerStartedNanos = 0L
    internal val recoveryTimes = java.util.ArrayDeque<Long>()
    private var manualAudioRecoveryRequired=false
    internal val timer = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r,"RiffCheckpoint").apply { isDaemon=true } }
    /** PLAN.md Task 2.13: every durable session write runs here, in order. Position writes are conflated into one pending slot. */
    internal val sessionWriter = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r,"RiffSessionWriter").apply { isDaemon=true } }
    internal val pendingPosition = java.util.concurrent.atomic.AtomicReference<SavedPosition?>()
    /** PLAN.md Task 3.5: the preferences file. Writes run on [sessionWriter], conflated like the position. */
    internal val settingsStore = SettingsStore(directory)
    internal val pendingSettings = java.util.concurrent.atomic.AtomicReference<DesktopSettings?>()
    internal var lastSettings:DesktopSettings?=null
    internal class QueueBody(val entries:Any,val sources:Any,val library:Any,val revision:Long,val json:Map<String,JsonElement>)
    internal var queueBody:QueueBody?=null
    internal var savedBody:QueueBody?=null
    internal var savedSettings:String?=null
    internal var savedPosition:SavedPosition?=null
    internal var savedPositionNanos=0L
    internal val sessionRepository:DesktopSessionRepository? get()=repository
    internal val guard = Any()
    internal val playback = PlaybackController(this)
    private val queue = QueueCommands(this)
    internal fun dropTrack(videoId:String)=queue.dropTrack(videoId)
    internal var scrobbling:DesktopScrobbling?=null
    internal val wifiSync:com.musicglass.desktop.sync.DesktopWifiSyncController = com.musicglass.desktop.sync.DesktopWifiSyncController(directory)
    internal val wifiSyncIo: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "riff-wifi-sync-io").apply { isDaemon = true }
    }
    internal val playlistImports=PlaylistImportController(this)
    internal val playlistLinks=PlaylistLinkController(this)
    /** 0.51.0: music from the user's own Jellyfin server. */
    internal val jellyfin:JellyfinHost by lazy{JellyfinHost(directory,scope)}
    private val libraryCommands = LibraryCommands(this)
    internal val moodPhotos by lazy{DailyMoodPhotos(File(directory,"mood-photos"))}
    internal val radioContinuation=RadioContinuation(this)
    /** StreamRecovery.kt: the connection check while a failed stream waits; tests replace it. */
    internal var streamOnline:()->Boolean={replayNetworkAvailable()}
    /** A refusal is asked again only when it came while the connection was away. */
    private fun worthRetrying(code:String?)=code in RECOVERABLE_STREAM_FAULTS||code==STREAM_REFUSED&&!streamOnline()
    internal val streamRecovery=StreamRecovery(scope,{streamOnline()},{delay(it)},{System.nanoTime()/1_000_000},{block->enqueue(block)},object:StreamRecovery.Host{
        override fun selected(entry:String)=snapshot.running&&snapshot.currentEntryId==entry
        override fun waiting(entry:String){mutableState.value=snapshot.copy(isPlaying=false,playWhenReady=true,isBuffering=true,busy=false,playbackFailure=null,notificationMessage=CONNECTION_LOST_WAITING)}
        override fun retry(entry:String){syncAudioQueue(true)}
    })
    internal val ownerQueues=OwnerQueues(directory)
    /** Actor. OwnerQueues.kt: the outgoing account's queue is saved paused, then taken away (Android quiesceForAccountSwitch). */
    internal fun saveOwnerQueue(owner:String){
        syncClockCheckpoint()
        try{ownerQueues.save(owner,ownerQueueJson(liveSnapshot))}catch(error:Exception){
            // Nothing is lost: the queue stays, paused, as before this port.
            mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Could not save the queue");return
        }
        streamRecovery.clear()
        commitQueue(emptyList(),null,0L,false)
        mutableState.value=snapshot.copy(isShuffle=false,unshuffledOrder=emptyList(),lastRemovedQueueItem=null)
        forgetReplacedQueues()
    }
    /** Actor. An account that comes back gets its own queue again, paused, unless something is already queued (Android restoreForCurrentOwner). */
    internal fun restoreOwnerQueue(scope:String){
        if(snapshot.queueEntries.isNotEmpty()||!ownerQueues.has(scope))return
        val saved=ownerQueues.take(scope)?.let(::ownerQueueFrom)?:return
        mutableState.value=snapshot.copy(isShuffle=saved.shuffle,shuffleSeed=saved.seed,unshuffledOrder=saved.unshuffled)
        commitQueue(saved.entries,saved.current,saved.positionMs,false)
    }
    /** A provider song played from the network, not from a download on this computer. */
    private fun streamed(song:SongItem)=song.playbackSource.startsWith("youtube:")&&downloads?.playbackSourceFor(song)==null
    internal val publicFeeds=PublicFeedController(this)
    internal val encoreMixes=EncoreMixController(this)
    internal val smartLists=SmartPlaylists(this)
    internal val songVersions=SongVersionsController(this)
    internal var musicVideoTicket=0L
    /** What YouTube Music's own video search answers, by nobody in particular; replaced in tests. */
    internal var musicVideoSearch:suspend (String)->List<ProviderHomeCard> = { words -> publicCatalogProvider.value.searchKind(words,"Videos").first }
    internal val keptDownloads=KeptDownloads(this)
    internal val podcastShelf=PodcastShelf(this)
    private val openDataClient=lazy{OpenData()}
    internal val openData:OpenData get()=openDataClient.value
    /** Feature 57. */
    internal val worldRadio=WorldRadio({openData.read(it)})
    /** Feature 56. */
    internal val songFamilies=lazy{val http=MetadataHttp();SongFamilies(File(directory,"song-family")){MusicBrainzGate.shared.awaitTurn();http.read(it)}}
    /** Feature 59. */
    internal val albumBooklets=lazy{val http=MetadataHttp();AlbumBooklets(File(directory,"album-sleeves"),{MusicBrainzGate.shared.awaitTurn();http.read(it)},{openData.read(it)})}
    /** Feature 22: null when YouTube did not say. */
    internal suspend fun stationNow(videoId:String):StationNow? = try{kotlinx.coroutines.withContext(Dispatchers.IO){publicCatalogProvider.value.stationNow(videoId)}}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){null}
    internal val dj=DjController(this,djDecoder)
    internal val cacheStore=DesktopCacheStore(File(directory,"audio-cache/verified-blocks"))
    internal val notInterested=NotInterestedStore(File(directory,"not-interested.json"))
    internal val downloadAnalysis=com.musicglass.desktop.automix.DownloadAnalysis(File(directory,"automix"),{snapshot.blendMode to snapshot.skipEndSilence},analyseAhead={snapshot.analyseAhead})
    internal val sing=SingController(this,singModelFactory,singDecoder,singSource,singPollMs,singWorkPriority)
    internal val blend=BlendController(this,blendLookup?:{id->publicCatalogProvider.value.recommendations(id).cards.firstOrNull{it.videoId==id&&it.title.isNotBlank()}},blendWaitMs)
    internal val m4aExport=M4aExportController(this,m4aBackend?:NativeM4aBackend())
    internal val homeFeed=HomeFeedController(this)
    internal val providerLibrary=ProviderLibraryController(this)
    internal val providerCommands = ProviderCommands(this)
    private val lyricsCommands = LyricsCommands(this)
    private val shellCommands = ShellCommands(this)
    init {
        mutableState.value=snapshot.copy(accountState=accounts.state.value,accountToken=accounts.token.value,musicSignIn=accountRuntime.state.value)
        enqueue {
            // T5.2: catch up the 04:00 animated-cover prune at start, but only for the real data root; a test host's
            // temporary folder must never touch the owner's cache (and never needs this maintenance).
            if (enableDataLayer && runCatching { directory.canonicalFile == DesktopPaths.root.canonicalFile }.getOrDefault(false)) {
                scope.launch(Dispatchers.IO) { runCatching { DesktopAnimatedArtwork.pruneIfDue() } }
            }
            // DESK-HOST-01: start-up used to finish only at the `initialized` line below. A throw before it (a corrupt
            // session file, an unwritable folder, one settings field of the wrong shape) left the app open and
            // permanently uninitialised, refusing every command for the life of the process. Open the shell anyway and
            // say what failed; the next launch retries with the notice already on screen.
            try {
            // Owner, 11 December 2026 (start-up time): the saved account's check (a network request) used to start only
            // once everything below had run, about 7 s after launch, and Home waited for it. It starts first now and runs
            // alongside; what it changes still reaches this actor after this block, as before.
            authenticationJob=scope.launch(Dispatchers.IO){musicSessions.restore()}
            repository = DesktopSessionRepository(directory)
            val saved=repository?.load()
            saved?.let { restore(it) }
            loadSettings();songVersions.load()
            // 25 December 2026: Riff opens on the page it was closed on. What the page needs is asked for below, once there is a library.
            keptPage(snapshot.choices)?.takeIf{it!=navigation.current.route&&navigation.size==1&&navigation.current.route==WorkspaceRoute.Home}?.let{navigation.reset(it);publishNavigation()}
            StartupTrace.mark("actor-settings")
            // BOOT-08: opening the library's SQLite file, migrating its schema and rebuilding the trigram FTS index are the
            // slowest start-up steps and do not need the actor thread. They run on Dispatchers.IO while the worker's
            // handshake and audio settings round-trip below; the actor joins the controller before any library-dependent
            // work, so ordering and every existing test stay deterministic.
            val libraryFuture:java.util.concurrent.CompletableFuture<DesktopLibraryController>?=if(enableDataLayer)
                java.util.concurrent.CompletableFuture.supplyAsync({DesktopLibraryController(directory,audioBridge,{projection->scope.launch{enqueue{
                    // An in-flight pre-import projection must not overwrite the imported preferences/data.
                    if(snapshot.running&&projection.owner==accounts.token.value.scope&&projection.revision==(library?.store?.revisions?.value?:projection.revision)){
                        val tracks=projection.tracks // the controller hands over the same list while nothing in it changed
                        val playlists=if(projection.playlists==snapshot.libraryPlaylists)snapshot.libraryPlaylists else projection.playlists
                        val scanIssues=if(projection.scanIssues==snapshot.scanIssues)snapshot.scanIssues else projection.scanIssues
                        val downloads=if(projection.downloads==snapshot.downloads)snapshot.downloads else projection.downloads
                        if(playlists!==snapshot.libraryPlaylists)savedStateDirty=true
                        val mixSettingsChanged=projection.privacy!=snapshot.historyPrivacy
                        val historyAdvanced=projection.encore.plays!=snapshot.encore?.plays
                        mutableState.value=snapshot.copy(libraryTracks=tracks,libraryCount=projection.count,libraryPlaylists=playlists,encore=projection.encore,historyPrivacy=projection.privacy,historyChoicePending=projection.historyChoicePending,scanIssues=scanIssues,downloads=downloads)
                        if((mixSettingsChanged||historyAdvanced)&&snapshot.currentRoute==WorkspaceRoute.Home)encoreMixes.load()
                    }
                }}},{message->scanStatusUpdates.trySend(message)},{folders->enqueue{if(snapshot.running)mutableState.value=snapshot.copy(watchedFolders=folders,primaryLibraryFolderName=folders.singleOrNull()?.path?.let{File(it).name})}})},kotlinx.coroutines.Dispatchers.IO.asExecutor())
            else null
            sing.syncPolicy()
            audio(AudioCommand.Handshake(audioBridge.nextId(), AudioProtocol.BUILD_ID, java.security.SecureRandom().nextLong()))
            StartupTrace.mark("audio-handshake")
            audio(AudioCommand.SetBlend(audioBridge.nextId(),snapshot.blendMode,snapshot.blendLengthMs,snapshot.crossfadeEnabled))
            audio(AudioCommand.SetSkipAllSilence(audioBridge.nextId(),snapshot.skipAllSilence))
            audio(AudioCommand.SetSkipEndSilence(audioBridge.nextId(),snapshot.skipEndSilence))
            audio(AudioCommand.SetOutputDevice(audioBridge.nextId(),snapshot.outputDeviceId))
            configureOutputWatch()
            audio(AudioCommand.SetStreamingPolicy(audioBridge.nextId(),DesktopStreamingPolicy.from(snapshot)))
            // T9.1/AUDIO-13: the worker starts with the person's Riff+ sound settings, not the host process's defaults.
            sendDsp()
            if(enableDataLayer){
                library=try{checkNotNull(libraryFuture).join()}catch(error:java.util.concurrent.CompletionException){throw error.cause?:error}
                StartupTrace.mark("library")
                library!!.onListened={song->publicSongId(song)?.let{id->scope.launch(Dispatchers.IO){runCatching{cacheStore.markHeardAnywhere(id)}}}}
                // The shell is usable now: the library exists, so collection pages and artwork resolve. The remaining
                // wiring (downloads, lyrics, legacy imports, the first refresh) continues in this same actor task, so a
                // command can never observe a half-built data layer.
                mutableState.value=snapshot.copy(initialized=true,isPlaying=false)
                if(snapshot.currentRoute!=WorkspaceRoute.Home)publishNavigation(loadContent=true)
                refreshRadioRooms();refreshEpisodeProgress()
                downloads=DesktopDownloads(library!!.store,File(directory,"downloads"),{id->downloadProvider.value.openAudio(id,download=true)},completed={track,input->
                    downloadAnalysis.completed(track,com.musicglass.data.DownloadRepository(library!!.store).get(track.scope,track.id)?.sha256,input);downloadedLyrics?.completed()
                    forgetCachedCopy(track.scope,track.id.removePrefix("youtube:"))
                },openPlaybackSource={id->downloadProvider.value.openAudio(id,download=false)})
                scope.launch(Dispatchers.IO){runCatching{
                    val inUse=cacheQualitiesInUse(snapshot.unmeteredQuality,snapshot.meteredQuality)
                    val completedKeys=snapshot.downloads.filter{it.job.state==com.musicglass.data.DownloadState.Complete}.map{it.job.scope to it.job.trackId.removePrefix("youtube:")}.toSet()
                    cacheStore.sweep(inUse=inUse,downloaded={s,id->(s to id) in completedKeys})
                }}
                mutableState.value=snapshot.copy(downloadFolder=downloads!!.selectedFolder)
                lyricsRepository=SyncedLyricsRepository(library!!.store)
                val lyricLibrary=checkNotNull(library)
                downloadedLyrics=DownloadedLyricsWork(lyricLibrary.store,checkNotNull(lyricsRepository),lyricsLookup,
                    {block->lyricLibrary.launchLyricsWork(block)},{track->lyricLibrary.song(track)},
                    {song->checkNotNull(downloads).holdForLyrics(song)})
                // Cover completion between the initial scan and publishing this cross-thread callback target.
                downloadedLyrics?.completed()
                attachLyricsSearch(DesktopLyricsSearch(library!!.store,checkNotNull(lyricsRepository)))
                if(saved!=null)library!!.migrate(saved.toString(),snapshot.libraryTracks)
                if(System.getProperty("riff.data.dir")==null && directory.canonicalFile==DesktopPaths.root.canonicalFile)library!!.importLegacy(File(System.getProperty("user.home"),".riff/db"))
                // Upgrade old checkpoints from the already-authoritative local metadata, with no network fetch.
                val data=checkNotNull(library)
                val restored=snapshot.queueEntries.map{entry->
                    val record=data.store.get(entry.song.scope,entry.song.id)
                    if(record?.artworkKey!=null){val cached=data.song(record);entry.copy(song=entry.song.copy(artworkKey=cached.artworkKey,artworkUrl=cached.artworkUrl,dominantColor=cached.dominantColor,deckMesh=cached.deckMesh))}else entry
                }
                val selected=restored.firstOrNull{it.queueId==snapshot.currentEntryId}?.song?:snapshot.currentTrack
                // PLAN.md Task 3.7: warmed in the background; the actor no longer waits for the decode.
                selected.artworkKey?.let{key->scope.launch(Dispatchers.IO){runCatching{data.artwork.bitmap(key)}}}
                mutableState.value=snapshot.copy(queueEntries=restored,currentTrack=selected)
                library!!.refresh()
            }
            if(saved==null && System.getProperty("riff.data.dir")==null && directory.canonicalFile==DesktopPaths.root.canonicalFile) {
                try {
                    LegacySessionImporter.inspect(File(System.getProperty("user.home"),".riff/db"),directory)?.let{old->
                        old.paths.forEach{handle(DesktopCommand.AddFileToQueue(File(it)))}
                        // PLAN.md Task 3.7: imports finish in the background, in order; pick the current entry after the last.
                        afterImports{
                            try{
                                val current=snapshot.queueEntries.first{it.song.id==old.current}
                                mutableState.value=snapshot.copy(currentEntryId=current.queueId,currentTrack=current.song,playbackPositionMs=old.positionMs)
                                persistPlaybackSnapshot()
                            }catch(t:Exception){mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Legacy queue was preserved for review: ${t.message?.take(160)}")}
                        }
                    }
                }catch(t:Exception){mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Legacy queue was preserved for review: ${t.message?.take(160)}")}
            }
            refreshNeverPlay(false)
            if(snapshot.queueEntries.isNotEmpty()){
                mutableState.value=snapshot.copy(playWhenReady=false)
                if(snapshot.neverPlayEntries.isEmpty())syncAudioQueue(false)else enforceNeverPlay()
            }
            library?.start(LIBRARY_STARTUP_RECONCILE_DELAY_MS)
            library?.let{data->
                data.artwork.ownServer=jellyfin::owns
                jellyfin.report(mutableState.map{it.asPresented().currentTrack.id},{data.store.privacy(Scopes.LOCAL).saveHistory}){mutableClock.value.positionAt(System.nanoTime()) to snapshot.isPlaying}
            }
            playlistImports.restore()
            library?.let{data->
                scrobbling=scrobbleFactory?.invoke(directory,data.store)?:DesktopScrobbling(directory,data.store);observeScrobbling(checkNotNull(scrobbling))
                val syncBridge = object : com.musicglass.desktop.sync.DesktopSyncHostBridge {
                    override fun extraScopes(): Collection<String> = listOf(accounts.token.value.scope)
                    override fun speedDialPins(): List<ProviderHomeCard> = snapshot.speedDialPins
                    override fun applyPin(card: ProviderHomeCard): Boolean = enqueueAndAwait {
                        if (!snapshot.running) return@enqueueAndAwait false
                        runCatching {
                            // Owner (#10): make room if at the 27-pin cap and persist immediately so synced pins survive restart.
                            if (snapshot.speedDialPins.none { it.key() == card.key() } && snapshot.speedDialPins.size >= SPEED_DIAL_SIZE) {
                                mutableState.value = snapshot.copy(speedDialPins = snapshot.speedDialPins.dropLast(1))
                            }
                            handle(DesktopCommand.PinHomeCard(card, true))
                            persist(snapshot)
                            true
                        }.getOrDefault(false)
                    }
                    override fun removePin(key: String): Boolean = enqueueAndAwait {
                        if (!snapshot.running) return@enqueueAndAwait false
                        val card = snapshot.speedDialPins.firstOrNull { it.key() == key } ?: return@enqueueAndAwait true
                        runCatching {
                            handle(DesktopCommand.PinHomeCard(card, false))
                            persist(snapshot)
                            true
                        }.getOrDefault(false)
                    }
                    override fun recentSearches(scope: String): List<String> = snapshot.recentSearches[scope].orEmpty()
                    override fun applySearch(scope: String, query: String): Boolean = enqueueAndAwait {
                        if (!snapshot.running) return@enqueueAndAwait false
                        val existing = snapshot.recentSearches[scope].orEmpty().filterNot { it.equals(query, ignoreCase = true) }
                        val updated = (listOf(query) + existing).take(20)
                        mutableState.value = snapshot.copy(recentSearches = snapshot.recentSearches + (scope to updated))
                        persist(snapshot)
                        true
                    }
                    override fun removeSearch(scope: String, queryLower: String): Boolean = enqueueAndAwait {
                        if (!snapshot.running) return@enqueueAndAwait false
                        val updated = snapshot.recentSearches[scope].orEmpty().filterNot { it.lowercase() == queryLower }
                        mutableState.value = snapshot.copy(recentSearches = snapshot.recentSearches + (scope to updated))
                        persist(snapshot)
                        true
                    }
                    override fun historyPrivacy(): PrivacyPreferences = snapshot.historyPrivacy
                    override fun applyHistoryPrivacy(enabled: Boolean, retentionDays: Int?): Boolean = enqueueAndAwait {
                        if (!snapshot.running) return@enqueueAndAwait false
                        val days = retentionDays ?: snapshot.historyPrivacy.retentionDays
                        runCatching {
                            handle(DesktopCommand.SetHistoryPrivacy(snapshot.historyPrivacy.copy(saveHistory = enabled, retentionDays = days)))
                            true
                        }.getOrDefault(false)
                    }
                    override fun onRecordsApplied(records: List<com.musicglass.sync.SyncRecord>) {
                        enqueue {
                            if (!snapshot.running) return@enqueue
                            library?.refresh()
                            refreshSavedState()
                            refreshNeverPlay(false)
                        }
                    }
                }
                wifiSync.syncStore = com.musicglass.desktop.sync.DesktopSyncStore(data.store, wifiSync.phones.identity().id, syncBridge)
                accountRuntime.sessions.onVerifiedAccount = { stableId, scope ->
                    runCatching { wifiSync.syncStore?.bridge?.registerVerifiedAccount(stableId, scope) }
                }
                accountRuntime.sessions.lease()?.let { lease ->
                    runCatching { wifiSync.syncStore?.bridge?.registerVerifiedAccount(lease.session.syncId, lease.token.scope) }
                }
                wifiSync.settingsCopyProvider = { choices -> com.musicglass.desktop.sync.SyncSettingsCopy.captureFromDesktop(snapshot, choices) }
                wifiSync.onIncomingSettingsCopied = { _, values ->
                    enqueue {
                        if (snapshot.running) {
                            com.musicglass.desktop.sync.SyncSettingsCopy.commandsForIncoming(values, snapshot).forEach { cmd ->
                                runCatching { handle(cmd) }
                            }
                        }
                    }
                }
                val playbackCoordinator = com.musicglass.desktop.sync.DesktopSyncPlaybackCoordinator(wifiSync, timer)
                wifiSync.handoffBuilder = {
                    val account = wifiSync.syncStore?.bridge?.accountForScope(accounts.token.value.scope) ?: "guest"
                    com.musicglass.desktop.sync.handoffFromDesktop(snapshot, mutableClock.value.positionAt(System.nanoTime()), account)
                }
                wifiSync.playbackPeerHandler = { peer, session ->
                    com.musicglass.desktop.sync.DesktopPlaybackSyncHandler(
                        peer = peer,
                        session = session,
                        snapshotProvider = { snapshot },
                        dispatch = { cmd ->
                            enqueue {
                                if (snapshot.running) {
                                    runCatching {
                                        handle(cmd, routeToPhone = false)
                                        if (cmd is DesktopCommand.SetVolume) persist(snapshot)
                                    }
                                }
                            }
                        },
                        dispatchSync = { cmd -> dispatch(cmd) },
                        isTouchRemoteEnabled = { wifiSync.phones.isTouchRemoteEnabled() },
                        watchers = playbackCoordinator.queueWatchers,
                        onSleepTimerFromPeer = { endsAt -> playbackCoordinator.lastSleepEndsAt = endsAt },
                        onRequestHandoff = { wifiSync.handOffToPhone(peer.id) },
                        onProjectLyrics = { enqueue { if (snapshot.running) openProjectedLyrics(peer.id) } },
                        applyHandoff = ::applyIncomingHandoff,
                    )
                }
                scope.launch(Dispatchers.IO) {
                    combine(state, clock, wifiSync.state.map { it.connectedPhoneIds }.distinctUntilChanged()) { s, c, _ ->
                        s to c
                    }.collect { (s, c) ->
                        if (s.running) {
                            playbackCoordinator.onHostState(s, c.positionAt(System.nanoTime()))
                        }
                    }
                }
                // Owner (#10): push Speed Dial pin edits almost immediately while connected instead of waiting 1.5 s.
                scope.launch(Dispatchers.IO) {
                    state.map { it.speedDialPins }.distinctUntilChanged().drop(1).collectLatest {
                        if (snapshot.running && wifiSync.phones.isEnabled() && wifiSync.state.value.connectedPhoneIds.isNotEmpty()) {
                            kotlinx.coroutines.delay(150L)
                            if (snapshot.running && wifiSync.phones.isEnabled() && wifiSync.state.value.connectedPhoneIds.isNotEmpty()) {
                                runCatching { wifiSync.notifyLocalDataChanged() }
                            }
                        }
                    }
                }
                scope.launch(Dispatchers.IO) {
                    state.map { s ->
                        listOf(
                            s.libraryPlaylists, s.libraryCount, s.encore, s.historyPrivacy,
                            s.isCurrentTrackSaved, s.neverPlayEntries, s.notInterestedEntries,
                            s.accountLikes, s.recentSearches,
                        )
                    }.distinctUntilChanged().drop(1).collectLatest {
                        if (snapshot.running && wifiSync.phones.isEnabled() && wifiSync.state.value.connectedPhoneIds.isNotEmpty()) {
                            kotlinx.coroutines.delay(1_500L)
                            if (snapshot.running && wifiSync.phones.isEnabled() && wifiSync.state.value.connectedPhoneIds.isNotEmpty()) {
                                runCatching { wifiSync.notifyLocalDataChanged() }
                            }
                        }
                    }
                }
            }
            if(enableDataLayer){
                // Start-up profile (11 December 2026): registering the Wi-Fi sync service with Windows' mDNS held this
                // actor for 0.6 s and more at launch, and every command queued behind it (Home's load among them). It runs
                // on the Wi-Fi sync thread instead, as every other Wi-Fi sync action does. A host closed meanwhile (close()
                // clears `running` before it closes Wi-Fi sync) is closed again here, so no listener outlives it.
                wifiSyncIo.execute {
                    if (snapshot.running) {
                        runCatching { wifiSync.startIfEnabled() }
                        if (!snapshot.running) runCatching { wifiSync.close() }
                    }
                }
                scope.launch(Dispatchers.IO){
                    var tick=0
                    while(snapshot.running){
                        kotlinx.coroutines.delay(15_000L)
                        if(wifiSync.phones.isEnabled()){
                            runCatching{wifiSync.refreshNetworkBinding()}
                            if(++tick%4==0&&wifiSync.state.value.connectedPhoneIds.isNotEmpty()){
                                runCatching{wifiSync.notifyLocalDataChanged()}
                            }
                        }
                    }
                }
            }
            musicSessions.quiesce={ownerStays->val heard=liveSnapshot;musicCatalog.close();if(!musicSessions.renewing){syncWorkerMusic(clear=true);enqueue{
                if(ownerStays){endedSignIn(heard);return@enqueue}
                val owner=queueOwner(snapshot.queueEntries)
                if(owner!=null){
                    engineView=engineView.copy(engine=EngineQueue.Cold);sentSources=emptyMap();mutableState.value=snapshot.copy(isPlaying=false,playWhenReady=false)
                    saveOwnerQueue(owner)
                }else endedSignIn(heard)
            }}}
            mutableState.value = snapshot.copy(initialized=true,isPlaying=false,notInterestedEntries=notInterested.entries())
            // Owner, 12 December 2026 (the first song was slow): once start-up has settled, the restored song is looked up.
            scope.launch { delay(STARTUP_LOOK_AHEAD_DELAY_MS); enqueue { lookAheadRestoredSong() } }
            } catch (t: Throwable) {
                // DESK-HOST-01: keep the shell usable and say what stopped start-up. Nothing here is re-run, so a
                // corrupt file is cleared from Settings rather than needing the app data folder deleted by hand.
                // BOOT-11: a Throwable, not just an Exception, so a missing class or linkage error (possible once the
                // build is shrunk) surfaces as this notice instead of leaving the host uninitialised for its lifetime.
                mutableState.value = snapshot.copy(initialized=true,isPlaying=false,busy=false,
                    notificationMessage = "Could not finish starting: ${t.message?.take(200) ?: t.javaClass.simpleName}")
                // The state above is published first; a fatal JVM condition is then rethrown rather than swallowed.
                if (t is VirtualMachineError || t is ThreadDeath) throw t
            }
        }
        scope.launch {
            wifiSync.state.collect { view -> enqueue {
                if (snapshot.running) {
                    val target = snapshot.remoteTargetPeerId
                    if (target != null && (target !in view.connectedPhoneIds || view.nowPlayingFor(target) == null)) {
                        setRemoteTarget(null)
                    }
                    val projected = snapshot.projectedLyricsPeerId
                    val dropProjected = projected != null && (projected !in view.connectedPhoneIds || view.nowPlayingFor(projected) == null)
                    val outProjected = snapshot.projectingLyricsToPeerId
                    val dropOutProjected = outProjected != null && outProjected !in view.connectedPhoneIds
                    mutableState.value = snapshot.copy(
                        wifiSync = view,
                        projectedLyricsPeerId = if (dropProjected) null else projected,
                        projectingLyricsToPeerId = if (dropOutProjected) null else outProjected,
                        playerOpen = if (dropProjected && snapshot.remoteTargetPeerId == null && snapshot.currentTrack.id.isBlank()) false else snapshot.playerOpen,
                    )
                }
            } }
        }
        sing.observe()
        replayPeaks?.let(::observeReplayPeaks)
        observeLoopPart()
        observeHeardSongs()
        keptDownloads.start()
        podcastShelf.start()
        if(enableDataLayer)observeTalkParts()
        observeYouTubePlays()
        scope.launch{combine(accounts.state,accounts.token,accountRuntime.state,accountRuntime.savedAccounts){a,t,s,saved->listOf(a,t,s,saved)}.collect{items->
            val account=items[0] as AccountState;val token=items[1] as AccountToken;val signIn=items[2] as MusicSignInView
            @Suppress("UNCHECKED_CAST") val saved=items[3] as List<SavedDesktopAccount>
            enqueue{
            if(snapshot.running){val changed=snapshot.accountState!=account||snapshot.accountToken!=token
                if(account==AccountState.SignedOut||snapshot.accountState is AccountState.Expired&&account is AccountState.SignedIn)accountStreamRetries.clear()
                if(account==AccountState.SignedOut&&snapshot.accountToken?.scope?.startsWith("account_")==true)streamRecoveryPlayIntent=false
                mutableState.value=snapshot.copy(accountState=account,accountToken=token,musicSignIn=signIn,savedAccounts=saved,sessionBannerDismissed=if(snapshot.accountState!=account||snapshot.accountToken!=token)false else snapshot.sessionBannerDismissed)
                val feedReady=when(account){AccountState.SignedOut->token.scope==Scopes.GUEST;AccountState.Restoring->false;is AccountState.SignedIn->musicSessions.lease(token)!=null;is AccountState.Expired->true}
                if(changed&&snapshot.initialized&&feedReady){takeAccountToWorker();musicCatalog.close();accountWrites.accountChanged();encoreMixes.accountChanged();smartLists.accountChanged();if(snapshot.currentRoute==WorkspaceRoute.Home)encoreMixes.load();homeFeed.accountChanged();publicFeeds.accountChanged();providerLibrary.accountChanged()}
                if(signIn.phase==MusicSignInPhase.Connected&&snapshot.currentRoute==WorkspaceRoute.SignIn){
                    // Back to where it was asked for: the account page, or the page whose notice said Reconnect.
                    if(navigation.previousRoute in setOf(WorkspaceRoute.Account,WorkspaceRoute.Home,WorkspaceRoute.Library)){navigation.back();publishNavigation()}else navigate(WorkspaceRoute.Account)
                }
            }
        }}}
        val initialLyricsAuthority=accounts.token.value
        scope.launch {
            var previous=initialLyricsAuthority
            accounts.token.collect {token->enqueue {
                if(token!=previous){
                    updateOutputAuthority()
                    blend.accountChanged()
                    dj.accountChanged()
                    sing.accountChanged()
                    playlistImports.restore()
                    playlistLinks.accountChanged()
                    restoreOwnerQueue(token.scope)
                    lyricsJob?.cancel();lyricsRequestGeneration++;lyricsChoiceMemory.clear();lyricsMemoryKey=null
                    searchJob?.cancel();suggestionsJob?.cancel();searchGeneration.incrementAndGet()
                    mutableState.value=snapshot.copy(searchQuery="",lyricsSearchHits=emptyList(),searchResults=emptyList(),searchCards=emptyList(),searchTopResult=null,suggestions=SearchSuggestions(),searchStatus=null,searchUpdating=false,searchOwner=null,backgroundPanelOpen=false,backgroundTrack=null)
                    lyricsSearchSource?.let {source->launchLyricsWork{source.invalidate()}}
                    mutableState.value=snapshot.copy(lyricsState=LyricsLoadState.Idle,lyricsTrackId=null,lyricsTrackScope=null,lyricsSelection=LyricsSourceSelection())
                    previous=token
                }
                if(snapshot.initialized&&snapshot.running)refreshNeverPlay()
            }}
        }
        scope.launch { audioBridge.clockAnchor.collect { anchor -> if(anchor!=null) enqueue {
            if(!audioOperationPending&&anchor.timelineEpoch>=lastEpoch && anchor.monotonicTimestampNanos>=workerStartedNanos && snapshot.running) {
                val wasSameEpoch=lastEpoch==anchor.timelineEpoch
                val previousPresented=snapshot.asPresented().currentEntryId
                val previousPresentation=snapshot.presentation
                val previousEntry=snapshot.currentEntryId
                val previousPosition=mutableClock.value.let{if(it.entryId==previousEntry)it.positionMs else snapshot.playbackPositionMs}
                val previousSleep=snapshot.sleep
                lastEpoch=anchor.timelineEpoch
                fillLength(anchor)
                // PLAN.md Task 2.11: only queue-derived fields wait for a pending pick or an older revision.
                val queueFields=selectIntent.get()==null&&anchor.queueRevision>=anchorRevisionFloor
                val entry=snapshot.queueEntries.firstOrNull { it.queueId==anchor.currentEntryId }?.takeIf{queueFields}
                val presentation=anchor.presentation?.takeIf{p->queueFields&&snapshot.queueEntries.any{it.queueId==p.entryId}}
                val presentedEntry=snapshot.queueEntries.firstOrNull{it.queueId==(presentation?.entryId?:entry?.queueId)}
                if(entry!=null&&presentedEntry!=null){
                    val activeScope=accounts.token.value.scope
                    val listeningSong=if(presentedEntry.song.scope==Scopes.GUEST&&activeScope.startsWith("account_"))presentedEntry.song.copy(scope=activeScope)else presentedEntry.song
                    library?.presented(anchor,listeningSong)
                }
                // PLAN.md Task 3.1: every anchor moves the clock; the snapshot changes only with the entries or the sleep plan.
                if(entry!=null) mutableClock.value=PlaybackClock(anchor.timelineEpoch,entry.queueId,anchor.contentPositionMs,anchor.monotonicTimestampNanos,
                    anchor.playbackRate,snapshot.isPlaying&&!snapshot.isBuffering,anchor.secondaryEntryId,anchor.secondaryPositionMs,presentation)
                if(entry!=null&&(entry.queueId!=previousEntry||anchor.secondaryEntryId!=snapshot.secondaryEntryId||previousSleep!=anchor.sleep||
                    (presentation!=null&&!presentation.sameOccurrence(previousPresentation))||(presentation==null&&previousPresentation!=null))) {
                    mutableState.value=snapshot.copy(currentEntryId=entry.queueId,currentTrack=entry.song,
                        playbackPositionMs=anchor.contentPositionMs,secondaryEntryId=anchor.secondaryEntryId,secondaryPositionMs=anchor.secondaryPositionMs,sleep=anchor.sleep,presentation=presentation)
                    clockEntry=entry.queueId;clockPosition=anchor.contentPositionMs
                }
                else if(entry==null&&previousSleep!=anchor.sleep) mutableState.value=snapshot.copy(sleep=anchor.sleep)
                if(entry!=null&&entry.queueId!=previousEntry&&snapshot.neverPlayEntries.isNotEmpty()){
                    mutableState.value=snapshot.copy(neverPlayOverride=null)
                    enforceNeverPlay()
                }
                if(entry!=null&&entry.queueId!=previousEntry&&snapshot.playbackFailure!=null)mutableState.value=snapshot.copy(playbackFailure=null)
                radioContinuation.maybeExtend()
                if(previousSleep!=anchor.sleep){outputResume.cancel();persistPlaybackSnapshot()}
                if(entry!=null&&entry.queueId!=previousEntry){outputResume.cancel();streamRecovery.clear()}
                if(entry!=null&&snapshot.isPlaying&&(previousPresented!=presentedEntry?.queueId||(wasSameEpoch&&presentation==null&&anchor.contentPositionMs+200<previousPosition)))loadLyrics()
            }
        } } }
        scope.launch { audioBridge.playbackState.collect { event -> if(event!=null) enqueue {
            if(event.timelineEpoch>=lastEpoch && (event.sequenceNumber>playbackEventFloor||playbackEventFloorConnection!=audioBridge.liveGeneration) && snapshot.running) {
                val buffering=audioBridge.bufferingState.value?.let{it.timelineEpoch>=lastEpoch && it.isBuffering}?:false
                // A select in flight, or one applied whose Play is not yet sent, carries its own play intent.
                val startPending=playRequestPending||selectAwaitingStart||selectIntent.get()!=null
                val autoStopped=!event.isPlaying&&snapshot.playWhenReady&&!audioOperationPending&&!startPending&&!buffering&&snapshot.neverPlayEntries.isNotEmpty()
                if(autoStopped){
                    val plan=neverPlayPlan()
                    if(snapshot.repeatMode==RepeatMode.All){advanceNeverPlay(true);return@enqueue}
                    if(plan.stopReason!=null||neverPlayBlocks(snapshot.currentTrack,snapshot.neverPlayEntries))mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=plan.stopReason?:"Never play: one-time play finished",neverPlayOverride=null)
                }
                if(event.isPlaying)streamRecovery.played(snapshot.currentEntryId)
                if(event.isPlaying&&snapshot.currentEntryId!=refusedDuring)refusedInARow=0
                if(event.isPlaying)FirstPlayTrace.played()
                mutableState.value=snapshot.copy(isPlaying=event.isPlaying,playWhenReady=if(buffering||audioOperationPending||startPending||streamRecovery.active)snapshot.playWhenReady else event.isPlaying,isBuffering=buffering,busy=buffering||audioOperationPending||(playRequestPending&&snapshot.playWhenReady),playbackFailure=if(event.isPlaying)null else snapshot.playbackFailure)
                if(event.isPlaying)loadLyrics()
                if(!event.isPlaying){library?.stopped();persistPlaybackSnapshot()}
            }
        } } }
        // PLAN.md Task 2.10: the engine reached an entry the load did not prepare.
        // Its own thread: a request must not wait on the audio lane while it holds a long load.
        scope.launch { audioBridge.needSource.collect { need -> try { sourceExecutor.execute { prepareOnDemand(need.entryId) } } catch (_: java.util.concurrent.RejectedExecutionException) {} } }
        scope.launch {audioBridge.bufferingState.collect {event->if(event!=null)enqueue {
            if(snapshot.running && event.timelineEpoch>=lastEpoch)mutableState.value=snapshot.copy(isBuffering=event.isBuffering||(audioOperationPending&&snapshot.playWhenReady),busy=event.isBuffering||audioOperationPending||(playRequestPending&&snapshot.playWhenReady))
        }}}
        scope.launch {audioBridge.outputRoutes.collect {event->enqueue {
            if(snapshot.running&&event.generation==outputWatchGeneration.get()&&event.sequenceNumber>outputRouteSequence){
                updateOutputAuthority()
                outputRouteSequence=event.sequenceNumber
                val moved=snapshot.outputRouteState?.endpointId!=event.endpointId
                mutableState.value=snapshot.copy(outputRouteState=event)
                // M14: 3D sound runs on headphones only, so which device plays is asked again whenever Windows moves the sound.
                if(moved&&snapshot.spatialAudioEnabled)refreshOutputDevices()
                val decision=outputResume.event(event,System.nanoTime()/1000000,snapshot.playWhenReady,snapshot.resumeOutput,snapshot.pauseOnMute)
                if(decision==RouteDecision.Pause)setPlaying(false,true)
                if(decision==RouteDecision.Resume&&snapshot.currentEntryId!=null&&!(snapshot.sleep.mode==SleepMode.Deadline&&snapshot.sleep.deadlineMs<=System.currentTimeMillis()))setPlaying(true,true)
            }
        }}}
        scope.launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            audioBridge.cookieRotations.collect { incoming ->
                val report = incoming.event
                fun matchesWorker() = incoming.connection == audioBridge.liveGeneration &&
                    report.sessionSequence == workerMusicSequence
                val lease = synchronized(workerMusicLock) {
                    workerMusicLease?.takeIf {
                        report.accountScope == it.token.scope && incoming.connection == workerMusicGeneration && matchesWorker()
                    }
                } ?: return@collect
                musicSessions.persistRotatedCookies(lease, report.rotation, ::matchesWorker)
            }
        }
        scope.launch { audioBridge.faultEvents.collect { fault -> if(fault!=null) enqueue {
            if(!snapshot.running)return@enqueue
            if(fault.errorCode=="ACCOUNT_SESSION_EXPIRED"||fault.errorCode=="ACCOUNT_SESSION_REQUIRED"){accountStreamExpired(fault);return@enqueue}
            if(fault.errorCode=="NEXT_TRACK_UNAVAILABLE"){
                val at=snapshot.queueEntries.indexOfFirst{it.queueId==snapshot.currentEntryId}
                if(fault.timelineEpoch>=lastEpoch&&at>=0&&passRefusedEntry(snapshot.queueEntries.getOrNull(at+1)))return@enqueue
                // An Undo on offer is not pushed away by it: right after a queue is replaced this can still be about the old one.
                if(fault.timelineEpoch>=lastEpoch&&(snapshot.undoMessage==null||snapshot.undoMessage!=snapshot.notificationMessage))mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=fault.message)
                return@enqueue
            }
            if(worthRetrying(fault.errorCode)){
                // A source fault stops the engine for good (its producer loop ends); every later command was refused with
                // "Check failed." (owner, offline check, 27 November 2026). A fresh worker waits, paused and empty, for the
                // retry, the next pick or Play, which load the queue again.
                restartFailedAudioWorker(false,sync=false)
                // Android's PlaybackRecovery: wait for the connection, or retry, before skipping or pausing.
                val failed=snapshot.queueEntries.firstOrNull{it.queueId==snapshot.currentEntryId}
                val wanted=snapshot.playWhenReady||snapshot.isPlaying||streamRecoveryPlayIntent
                if(failed!=null&&streamRecovery.failed(failed.queueId,streamed(failed.song),wanted)){
                    playRequestSerial++;playRequestPending=false
                    mutableState.value=snapshot.copy(isPlaying=false,playWhenReady=true,isBuffering=true,busy=false,playbackFailure=null)
                    return@enqueue
                }
            }
            if(fault.errorCode in setOf("SOURCE_UNAVAILABLE","TRACK_UNAVAILABLE","STREAM_UNAVAILABLE")){
                if(skipUnavailableEntry(snapshot.currentEntryId))return@enqueue
            }
            if(fault.errorCode=="OUTPUT_MONITOR_FAILED"){if(fault.sequenceNumber!=outputWatchGeneration.get())return@enqueue;outputResume.reset();invalidateOutputWatch();mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=fault.message);return@enqueue}
            playRequestSerial++;playRequestPending=false
            if(fault.errorCode=="AUDIO_DEVICE_LOST")outputResume.lost(System.nanoTime()/1000000,snapshot.playWhenReady,snapshot.resumeOutput)else outputResume.cancel()
            val resumeSource=fault.errorCode=="STREAM_REPRESENTATION_CHANGED"&&(snapshot.playWhenReady||snapshot.isPlaying)
            mutableState.value=snapshot.copy(isPlaying=false,playWhenReady=false,isBuffering=false,busy=false,playbackFailure=fault.message,noticeSerial=snapshot.noticeSerial+1,notificationMessage=fault.message)
            persistPlaybackSnapshot()
            if(fault.errorCode in setOf("WORKER_LOST","AUDIO_ENGINE_FAILED","AUDIO_DEVICE_LOST","STREAM_REPRESENTATION_CHANGED","DECODE_FAILED","CORRUPT_AUDIO_STREAM","AUDIO_SCHEDULING_UNAVAILABLE","TEMPO_DURATION_LIMIT")) {
                val now=System.nanoTime()
                while(recoveryTimes.isNotEmpty() && now-recoveryTimes.first>60_000_000_000)recoveryTimes.removeFirst()
                if(recoveryTimes.size<3) {
                    recoveryTimes.addLast(now)
                    restartFailedAudioWorker(resumeSource)
                    mutableState.value=snapshot.copy(isPlaying=false,playWhenReady=resumeSource,isBuffering=resumeSource,notificationMessage=if(resumeSource)"Reopening the new provider representation at the last heard position"else"${fault.message}. Audio restarted and is paused; press Play to resume.")
                }else{
                    manualAudioRecoveryRequired=true;outputResume.cancel()
                    mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="${fault.message}. Automatic retries stopped; press Play to retry audio.")
                }
            }
        } } }
        timer.scheduleWithFixedDelay({ if(snapshot.running&&snapshot.outputDeviceId!=null) enqueue { if(snapshot.running)checkPickedOutput() } },PICK_CHECK_MS,PICK_CHECK_MS,java.util.concurrent.TimeUnit.MILLISECONDS)
        timer.scheduleAtFixedRate({ if(snapshot.running&&snapshot.isPlaying) enqueue { if(snapshot.running&&repository!=null){persist(snapshot,false);checkpointEpisode(force=false)} } },sessionTiming.tickMs,sessionTiming.tickMs,java.util.concurrent.TimeUnit.MILLISECONDS)
    }
    /** Actor: automatic retries stay bounded, but an explicit Play may rebuild a failed worker once. */
    private fun restartFailedAudioWorker(play:Boolean,sync:Boolean=true){
        manualAudioRecoveryRequired=false
        invalidateOutputWatch();workerStartedNanos=System.nanoTime();lastEpoch=0;playbackEventFloor=-1
        engineView=QueueView(emptyList(),null,engine=EngineQueue.Restarted);engineEpoch=0;sentSources=emptyMap();anchorRevisionFloor=0;selectIntent.set(null)
        onLane{
            try{audioBridge.restartWorker()}
            catch(error:Exception){enqueue{if(snapshot.running){manualAudioRecoveryRequired=true;mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Audio could not restart: ${error.message?.take(160)}")}}}
        }
        audio(AudioCommand.Handshake(audioBridge.nextId(),AudioProtocol.BUILD_ID,java.security.SecureRandom().nextLong()))
        if(sync)syncAudioQueue(play)
    }
    private var outputChoiceGeneration=0L
    internal fun refreshOutputDevices() {
        if(snapshot.outputDevices.loading)return
        mutableState.value=snapshot.copy(outputDevices=snapshot.outputDevices.copy(loading=true,error=null))
        audio(AudioCommand.ListOutputDevices(audioBridge.nextId()),failed={message->
            mutableState.value=snapshot.copy(outputDevices=snapshot.outputDevices.copy(loading=false,error=message))
        }){result->
            try{val endpoints=decodeAudioEndpoints(checkNotNull(result.details));com.musicglass.desktop.audio.DesktopSoundEffects.headphonesActive=com.musicglass.desktop.audio.hasActiveHeadphoneOutput(endpoints,snapshot.outputDeviceId);mutableState.value=snapshot.copy(outputDevices=OutputDeviceState(endpoints,enumerated=true))
                // AUDIO-13: a route change decides whether Spatial audio may run; tell the worker at once.
                sendDsp()}
            catch(_:Exception){mutableState.value=snapshot.copy(outputDevices=snapshot.outputDevices.copy(loading=false,error="Windows returned an invalid output device list"))}
        }
    }
    /** Windows' default when the current pick was made or first checked; see [pinnedOutputVerdict]. */
    private var defaultWhenPicked:String?=null
    private var pickCheckPending=false
    /** Owner, 20 November (bug 7): while a device is picked in Riff, a change in Windows' sound menu takes over. */
    internal fun checkPickedOutput() {
        val pick=snapshot.outputDeviceId?:run{defaultWhenPicked=null;return}
        if(pickCheckPending||audioOperationPending)return
        pickCheckPending=true
        audio(AudioCommand.ListOutputDevices(audioBridge.nextId()),failed={pickCheckPending=false}){result->
            pickCheckPending=false
            val endpoints=runCatching{decodeAudioEndpoints(checkNotNull(result.details))}.getOrNull()?:return@audio
            if(snapshot.outputDeviceId!=pick)return@audio
            when(val verdict=pinnedOutputVerdict(pick,endpoints,defaultWhenPicked)){
                is PinnedOutputVerdict.Keep->defaultWhenPicked=verdict.defaultSeen
                // A pause (an unplugged device, a failed choice) stays a pause; only what is playing carries on.
                PinnedOutputVerdict.Clear->{defaultWhenPicked=null;selectOutputDevice(null,keepPlaying=snapshot.isPlaying)}
            }
        }
    }
    /**
     * Owner, 27 November 2026 ("Switch Windows too"): makes a picked device Windows' default; true when Windows took it.
     * Production sets [WindowsDefaultOutput.set] (DesktopHost.useWindowsDefaultOutput); tests never touch the real setting.
     */
    internal var switchWindowsDefault:(String)->Boolean={false}
    internal fun selectOutputDevice(endpointId:String?,keepPlaying:Boolean?=null) {
        // A pick moves Windows' default there and Riff follows Windows, so the volume keys and the sound menu control what
        // is heard. If Windows refuses, Riff plays on the pick alone, as before.
        if(endpointId!=null&&switchWindowsDefault(checkNotNull(checkedOutputDeviceId(endpointId)))){
            if(snapshot.outputDeviceId!=null)return selectOutputDevice(null,keepPlaying)
            mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Windows audio output changed")
            refreshOutputDevices()
            return
        }
        val selected=checkedOutputDeviceId(endpointId)
        if(snapshot.outputDeviceId==selected)return
        defaultWhenPicked=if(selected==null)null else snapshot.outputDevices.endpoints.firstOrNull{it.isDefault}?.id
        val generation=++outputChoiceGeneration
        val resume=keepPlaying?:(snapshot.playWhenReady||snapshot.isPlaying)
        val owner=positionOwner.get()
        audioOperationGeneration.incrementAndGet()
        audioOperationPending=true
        seekRunning=false;queuedSeekMs=null;loadRestartedForSeek=false
        mutableState.value=snapshot.copy(outputDeviceId=selected,playWhenReady=resume,busy=true,notificationMessage="Changing Windows audio output")
        persistPlaybackSnapshot()
        audioBridge.post(AudioCommand.CancelPendingOperation(audioBridge.nextId()))
        onLane {
            try {
                val paused=audioBridge.sendCommand(AudioCommand.SetPlaying(audioBridge.nextId(),false))
                // An unplugged sink may refuse Pause. Recreate it using the last acknowledged clock in that case.
                audioBridge.restartWorker()
                val handshake=audioBridge.sendCommand(AudioCommand.Handshake(audioBridge.nextId(),AudioProtocol.BUILD_ID,java.security.SecureRandom().nextLong()))
                check(handshake.success){handshake.error?:"Audio could not restart for an output change"}
                val configured=audioBridge.sendCommand(AudioCommand.SetOutputDevice(audioBridge.nextId(),selected))
                check(configured.success){configured.error?:"Audio output could not be configured"}
                enqueue {
                    if(!snapshot.running)return@enqueue
                    val pausedEntry=paused.details?.let{Json.parseToJsonElement(it).jsonObject["entryId"]?.jsonPrimitive?.contentOrNull}
                    // A rapid second choice can pause a fresh, empty worker. Its zero is not a heard position.
                    // Retain a valid older pause checkpoint even when a newer choice superseded its restart.
                    if(paused.success&&owner==positionOwner.get()&&snapshot.queueEntries.any{it.queueId==pausedEntry})applyPlaybackResult(paused,false,owner)
                    if(generation!=outputChoiceGeneration)return@enqueue
                    manualAudioRecoveryRequired=false
                    syncClockCheckpoint()
                    workerStartedNanos=System.nanoTime();lastEpoch=0;playbackEventFloor=-1
                    engineView=QueueView(emptyList(),null,engine=EngineQueue.Restarted);engineEpoch=0;sentSources=emptyMap();anchorRevisionFloor=0;selectIntent.set(null)
                    audioOperationPending=false
                    if(snapshot.sleep.mode==SleepMode.Deadline&&snapshot.sleep.deadlineMs<=System.currentTimeMillis())mutableState.value=snapshot.copy(playWhenReady=false,sleep=SleepPlan())
                    syncAudioQueue(snapshot.playWhenReady)
                                mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Windows audio output changed")
                }
            } catch(error:Exception){enqueue{
                if(generation==outputChoiceGeneration){audioOperationPending=false;mutableState.value=snapshot.copy(isPlaying=false,playWhenReady=false,isBuffering=false,busy=false,notificationMessage="Audio output change failed: ${error.message?.take(160)}")}
            }}
        }
    }
    /**
     * Actor. Owner, 12 December 2026 ("starting a song for the first time ... is pretty poor"): the song restored at
     * start-up is not loaded until the first play, so that play looked its stream up first. The worker now looks it up
     * ahead once, as it does the next song, unless it is downloaded, live or the queue is already loaded.
     */
    internal fun lookAheadRestoredSong() {
        if (!snapshot.running || engineView.engine != EngineQueue.Cold || snapshot.currentEntryId == null) return
        val song = snapshot.currentTrack
        if (song.isLive || !song.playbackSource.startsWith("youtube:") || downloads?.playbackSourceFor(song) != null) return
        val ticket = runCatching { checkedLookAheadSource(streamTicket(song)) }.getOrNull() ?: return
        audio(AudioCommand.LookAhead(audioBridge.nextId(), ticket), failed = {})
    }

    /**
     * 28 December 2026: songs from an artist's page belong to nobody ("guest"), so with an account signed in they still opened
     * only signed out, and YouTube refuses that for much of a big label's music (Coldplay's page played nothing). A song
     * that is nobody's opens as the signed-in account's; its queue entry, history and downloads stay as they were.
     */
    private fun streamTicket(song: SongItem): String {
        val account = if (song.scope == Scopes.GUEST && !song.isLive && song.playbackSource.startsWith("youtube:"))
            musicSessions.lease()?.token?.scope?.takeIf { it.startsWith("account_") } else null
        return audioTicket(if (account == null) song else song.copy(scope = account))
    }

    private val preparedSongs = object : LinkedHashMap<String, Long>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > PREPARED_SONGS_KEPT
    }
    /**
     * Actor. Owner, 12 December 2026 (first play under 1.5 s): a song the pointer rests on is looked up ahead, with its
     * media server connected, so a click finds both done. Once per song per [PREPARED_SONG_AGAIN_MS]; nothing for a
     * downloaded or live song; the worker skips one on disk, and Data Saver stops it.
     */
    internal fun prepareSong(song: SongItem) {
        if (!snapshot.running || song.isLive || song.id == snapshot.currentTrack.id || !song.playbackSource.startsWith("youtube:")) return
        if (downloads?.playbackSourceFor(song) != null) return
        val now = System.currentTimeMillis()
        val last = preparedSongs[song.id]
        if (last != null && now - last < PREPARED_SONG_AGAIN_MS) return
        preparedSongs[song.id] = now
        val ticket = runCatching { checkedLookAheadSource(streamTicket(song)) }.getOrNull() ?: return
        audio(AudioCommand.LookAhead(audioBridge.nextId(), ticket), failed = {})
    }

    internal fun enqueue(action: () -> Unit) {
        try { executor.execute { synchronized(guard) { try { action();followSnapshot();if(snapshot.running&&library!=null&&(savedStateDirty||savedStateFor!=snapshot.asPresented().currentTrack.id))refreshSavedState() } catch(t:Throwable) {
            // BOOT-11: any failure, including a linkage error from a shrunk build, clears `busy` and says what happened;
            // only a fatal JVM condition is rethrown, after that state is published.
            mutableState.value=snapshot.copy(busy=false,notificationMessage="${t.message?.take(220) ?: t.javaClass.simpleName}")
            if(t is VirtualMachineError||t is ThreadDeath)throw t
        } } } } catch(_:java.util.concurrent.RejectedExecutionException) { }
    }
    /** Runs [action] on the host actor and waits for it to commit (used by sync so records land before ack). */
    internal fun enqueueAndAwait(timeoutMs: Long = 2_000L, action: () -> Boolean): Boolean {
        if (Thread.holdsLock(guard)) return runCatching(action).getOrDefault(false)
        val latch = java.util.concurrent.CountDownLatch(1)
        val result = java.util.concurrent.atomic.AtomicBoolean(false)
        try {
            executor.execute {
                synchronized(guard) {
                    try {
                        result.set(action())
                        followSnapshot()
                        if (snapshot.running && library != null && (savedStateDirty || savedStateFor != snapshot.asPresented().currentTrack.id)) {
                            refreshSavedState()
                        }
                    } catch (t: Exception) {
                        mutableState.value = snapshot.copy(busy = false, notificationMessage = "${t.message?.take(220) ?: t.javaClass.simpleName}")
                    } finally {
                        latch.countDown()
                    }
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            return false
        }
        return latch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) && result.get()
    }
    /**
     * PLAN.md Task 2.14: the current track's saved state is read from SQLite only when the track changes or the library
     * did ([savedStateDirty]: a save toggle, or a projection whose playlists changed), not after every clock anchor. Projections
     * also arrive for history during playback, so an unchanged playlist list doesn't count.
     */
    internal var savedStateFor:String?=null
    internal var savedStateDirty=true
    /** Saved-state reads since start, for the tests. */
    internal val savedLookups=java.util.concurrent.atomic.AtomicLong()
    internal fun refreshSavedState() {
        val song=snapshot.asPresented().currentTrack
        if(canLikeOnAccount(song,snapshot)){
            val id=checkNotNull(song.accountVideoId());savedLookups.incrementAndGet();savedStateFor=song.id;savedStateDirty=false
            val liked=snapshot.accountLikes[id]
            mutableState.value=snapshot.copy(isCurrentTrackSaved=liked==true)
            if(liked==null)accountWrites.readLike(song)
            return
        }
        val data=library?:return
        val id=snapshot.asPresented().currentTrack.id
        savedLookups.incrementAndGet()
        val saved=data.playlists.isSaved(id)
        savedStateFor=id;savedStateDirty=false
        if(snapshot.isCurrentTrackSaved!=saved)mutableState.value=snapshot.copy(isCurrentTrackSaved=saved)
    }
    /** Completes on the actor once every command queued before it has run. Worker calls they started may still be out. */
    internal fun awaitActor(): java.util.concurrent.CompletableFuture<HostSnapshot> {
        val result=java.util.concurrent.CompletableFuture<HostSnapshot>();executor.execute { result.complete(snapshot) };return result
    }
    /**
     * Completes when the host has settled: the actor is empty and no lane task or file import is out ([inFlight]). This
     * is what it meant before PLAN.md Task 3.7, when worker calls ran on the actor. A continuation may start more work,
     * so after seeing zero it flushes the actor and checks again. Waits on its own thread, never the actor's.
     */
    fun awaitIdle(): java.util.concurrent.CompletableFuture<HostSnapshot> {
        val result=java.util.concurrent.CompletableFuture<HostSnapshot>()
        kotlin.concurrent.thread(isDaemon=true,name="RiffAwaitIdle") {
            try {
                while(true) {
                    awaitActor().get()
                    if(inFlight.get()==0) {
                        val settled=awaitActor().get()
                        if(inFlight.get()==0) { result.complete(settled); break }
                    }
                    Thread.sleep(2)
                }
            } catch(t:Throwable) { result.completeExceptionally(t) }
        }
        return result
    }
    /** Counts a coroutine that hands its result to the actor (a file import) in [inFlight] until it ends. */
    internal fun tracked(start: () -> kotlinx.coroutines.Job): kotlinx.coroutines.Job {
        inFlight.incrementAndGet()
        val job=try { start() } catch(t:Throwable) { inFlight.decrementAndGet(); throw t }
        job.invokeOnCompletion { inFlight.decrementAndGet() }
        return job
    }
    /**
     * PLAN.md Task 3.7, actor: runs [block] on the audio lane ([audioExecutor]), in order with every other worker call.
     * The actor never waits on the worker; whatever the block learns comes back through [enqueue].
     */
    internal fun onLane(block: () -> Unit) {
        inFlight.incrementAndGet()
        try { audioExecutor.execute { try { block() } finally { inFlight.decrementAndGet() } } }
        catch (_: java.util.concurrent.RejectedExecutionException) { inFlight.decrementAndGet() }
    }
    /**
     * PLAN.md Task 3.7, actor: sends [command] on the audio lane. A successful result moves [lastEpoch] and goes to
     * [then] on the actor. A failure goes to [failed], or else becomes the notice, as a failed call did before.
     */
    internal fun audio(command: AudioCommand, failed: ((String) -> Unit)? = null, then: (AudioResult) -> Unit = {}) = onLane {
        val result = audioBridge.sendCommand(command)
        enqueue {
            if (!snapshot.running) return@enqueue
            if (!result.success) {
                val error = result.error ?: "Audio command failed"
                if (failed != null) failed(error) else error(error)
                return@enqueue
            }
            lastEpoch = maxOf(lastEpoch, result.appliedStateRevision)
            then(result)
        }
    }
    /**
     * Owner, 22 November 2026: a song that reached the engine without a stated length (Home cards, radio) takes the
     * length the engine decoded, so its seek bar and times work. A stated length is left as it is.
     */
    internal fun fillLength(anchor:AudioEvent.ClockAnchor){
        val id=anchor.lengthEntryId?:return
        if(anchor.lengthMs<=0)return
        val entry=snapshot.queueEntries.firstOrNull{it.queueId==id}?:return
        if(entry.song.durationMs>0||entry.song.isLive)return
        val song=entry.song.copy(durationMs=anchor.lengthMs)
        val entries=snapshot.queueEntries.map{if(it.queueId==id)it.copy(song=song)else it}
        mutableState.value=snapshot.copy(queueEntries=entries,
            currentTrack=if(snapshot.currentEntryId==id&&snapshot.currentTrack.id==song.id)song else snapshot.currentTrack)
    }
    internal fun duration(result:AudioResult):Long?=result.details?.let { kotlinx.serialization.json.Json.parseToJsonElement(it).jsonObject["durationMs"]?.jsonPrimitive?.longOrNull }?.takeIf{it>0}
    /**
     * Owner, 27 December 2026 (rap under a lofi station's name): when the song or station picked next does not open, the
     * engine goes back to the one it was playing. It is not what the screen shows, so it is stopped.
     */
    private fun quietEngine()=audioBridge.post(AudioCommand.SetPlaying(audioBridge.nextId(),false))
    internal fun syncAudioQueue(play:Boolean) {
        streamRecoveryPlayIntent=play
        val ticket=audioOperationGeneration.incrementAndGet()
        positionOwner.incrementAndGet()
        audioOperationPending=true
        seekRunning=false;queuedSeekMs=null;loadRestartedForSeek=false
        selectIntent.set(null)
        syncClockCheckpoint()
        val intended=liveSnapshot.copy(isPlaying=false,playWhenReady=play&&snapshot.queueEntries.isNotEmpty(),isBuffering=play,busy=true)
        mutableState.value=intended
        clockEntry=intended.currentEntryId;clockPosition=intended.playbackPositionMs
        // Posted, not queued: it cancels the long operation the lane may be waiting on.
        audioBridge.post(AudioCommand.CancelPendingOperation(audioBridge.nextId()))
        onLane{
            fun send(command:AudioCommand)=audioBridge.sendCommand(command).also{if(!it.success)throw AudioSendFailure(audioErrorCode(it),it.error?:"Audio operation failed")}
            try{
                if(ticket!=audioOperationGeneration.get())return@onLane
                // A load of another song than the engine's: the old one is quiet while the new one opens.
                if(engineCurrent(engineView)!=intended.currentEntryId)quietEngine()
                val descriptors=intended.sourceDescriptors.toMutableMap()
                val policy=neverPlayPlan(intended)
                val entries=policy.entries.map{entry->library?.let{data->data.store.get(entry.song.scope,entry.song.id)?.let{entry.copy(song=data.song(it).withNeverPlayFacts(entry.song))}}?:entry}
                entries.distinctBy{audioSourceKey(it.song)}.forEach{entry->
                    if(ticket!=audioOperationGeneration.get())return@onLane
                    // PLAN.md Task 2.2: an unchanged file this process already hashed is not read again; this runs on audioExecutor.
                    val key=audioSourceKey(entry.song)
                    descriptors[key]=if(entry.song.playbackSource.startsWith("youtube:")&&entry.song.scope.startsWith("account_"))DurableAudioSource.Provider(entry.song.playbackSource,entry.song.scope) else syncedAudioSource(entry.song.playbackSource,descriptors[key],key in hashedSources,describeSource);hashedSources+=key
                }
                val index=entries.indexOfFirst{it.queueId==policy.current}.coerceAtLeast(0)
                // PLAN.md Task 2.10: only the current entry and the next few; the engine asks for the rest (NeedSource).
                val window=sourceWindow(entries,index,intended.repeatMode)
                if(ticket!=audioOperationGeneration.get())return@onLane
                syncWorkerMusic()
                val prepared=if(window.isNotEmpty())preparedSources(window,entries,index,intended.copy(sourceDescriptors=descriptors))else emptyList()
                if(prepared.isNotEmpty())send(AudioCommand.PrepareSources(audioBridge.nextId(),prepared))
                if(ticket!=audioOperationGeneration.get())return@onLane
                // Apply the desired timer before LoadQueue publishes its first clock anchor.
                send(AudioCommand.SetBlend(audioBridge.nextId(),intended.blendMode,intended.blendLengthMs,intended.crossfadeEnabled))
                send(AudioCommand.SetSkipAllSilence(audioBridge.nextId(),intended.skipAllSilence))
                send(AudioCommand.SetSkipEndSilence(audioBridge.nextId(),intended.skipEndSilence))
                send(AudioCommand.SetOutputDevice(audioBridge.nextId(),intended.outputDeviceId))
                send(outputWatchCommand(intended))
                send(AudioCommand.SetStreamingPolicy(audioBridge.nextId(),DesktopStreamingPolicy.from(intended)))
                send(AudioCommand.SetSleepTimer(audioBridge.nextId(),snapshot.sleep))
                // T9.1/AUDIO-13: the Riff+ output controls travel with the load, so a (re)started worker hears them.
                send(dspCommand(snapshot))
                val result=waitingFor(entries.getOrNull(index)?.queueId){send(AudioCommand.LoadQueue(audioBridge.nextId(),entries.map{it.queueId},index,intended.playbackPositionMs,intended.secondaryPositionMs,intended.crossfadeEnabled,effectiveNeverPlayRepeat(intended),intended.presentation?.secondary==true))}
                // PLAN.md Task 2.11: true whether or not this load is still the newest; later edits are planned from it.
                engineView=QueueView.of(entries,entries.getOrNull(index)?.queueId);engineEpoch=result.appliedStateRevision;sentSources=prepared.associate{it.entryId to it.streamUrl}
                enqueue{
                    if(ticket!=audioOperationGeneration.get()||!snapshot.running)return@enqueue
                    lastEpoch=maxOf(lastEpoch,result.appliedStateRevision)
                    audioOperationPending=false
                    loadRestartedForSeek=false
                    val length=duration(result)
                    val selectedId=entries.getOrNull(index)?.queueId
                    val resolved=entries.associateBy{it.queueId}
                    val updated=snapshot.queueEntries.map{entry->
                        val refreshed=resolved[entry.queueId]?.song?:entry.song
                        val art=if(entry.song.artworkKey!=null)entry.song else refreshed
                        val merged=refreshed.copy(artworkKey=art.artworkKey,artworkUrl=art.artworkUrl?:refreshed.artworkUrl,dominantColor=art.dominantColor,deckMesh=art.deckMesh)
                        entry.copy(song=if(entry.queueId==selectedId&&length!=null)merged.copy(durationMs=length)else merged)
                    }
                    mutableState.value=snapshot.copy(queueEntries=updated,currentTrack=updated.firstOrNull{it.queueId==snapshot.currentEntryId}?.song?:EmptyDesktopTrack,sourceDescriptors=descriptors)
                    // PLAN.md Task 3.7: the same follow-ups as before, on the lane in this order; the results come back here.
                    sendDsp()
                    audio(AudioCommand.SetSleepTimer(audioBridge.nextId(),snapshot.sleep))
                    audioBridge.post(AudioCommand.SetVolume(audioBridge.nextId(),snapshot.volume))
                    fun settle(){
                        // A seek or load started since owns the state now; it shows `isPlaying=false` while it runs, which
                        // is not a wish to stop.
                        if(ticket!=audioOperationGeneration.get())return
                        mutableState.value=snapshot.copy(playWhenReady=snapshot.isPlaying,isBuffering=false,busy=false)
                        // Where each song comes from is known only now; saved once here, so a later pause writes the position alone.
                        if(repository!=null&&snapshot.sourceDescriptors!==savedBody?.sources)runCatching{persistPlaybackSnapshot()}
                        checkQueue()
                    }
                    queuedSeekMs?.let{target->queuedSeekMs=null;playback.seekAfterLoad(target);return@enqueue}
                    val owner=positionOwner.get()
                    if(snapshot.playWhenReady&&updated.isNotEmpty())audio(AudioCommand.SetPlaying(audioBridge.nextId(),true)){applyPlaybackResult(it,true,owner);settle()}
                    else settle()
                }
            }catch(error:Exception){engineView=engineView.copy(engine=EngineQueue.Cold);if(ticket==audioOperationGeneration.get())quietEngine();enqueue{if(ticket==audioOperationGeneration.get()&&snapshot.running){audioOperationPending=false
                // The load itself could not read a streamed song: the same recovery as a fault during playback.
                val failed=snapshot.queueEntries.firstOrNull{it.queueId==snapshot.currentEntryId}
                if(error is AudioSendFailure&&worthRetrying(error.code)&&failed!=null&&streamRecovery.failed(failed.queueId,streamed(failed.song),play)){
                    mutableState.value=snapshot.copy(isPlaying=false,playWhenReady=true,isBuffering=true,busy=false);return@enqueue}
                if(play&&error is AudioSendFailure&&error.code==STREAM_REFUSED&&passRefusedEntry(failed))return@enqueue
                mutableState.value=snapshot.copy(isPlaying=false,playWhenReady=false,isBuffering=false,busy=false,noticeSerial=snapshot.noticeSerial+1,notificationMessage=error.message?.take(180)?:"Audio queue could not load")}}}
        }
    }
    /** PLAN.md Task 2.10: entry [index] and the ones after it, [AudioProtocol.PREPARE_WINDOW] in all (wrapping for repeat all). */
    internal fun sourceWindow(entries:List<QueueEntry>,index:Int,repeat:RepeatMode):List<QueueEntry>{
        if(entries.isEmpty())return emptyList()
        val count=minOf(AudioProtocol.PREPARE_WINDOW,entries.size)
        return (0 until count).mapNotNull{offset->
            val at=index+offset
            if(at<entries.size)entries[at] else if(repeat==RepeatMode.All)entries[at%entries.size] else null
        }.distinctBy{it.queueId}
    }
    /**
     * The engine's view of [window]. Transition hints use a cached, bounded genre lookup, and vocal spans go only to the
     * current pair ([index] and the entry after it), from the loaded lyrics of the current song.
     */
    internal fun preparedSources(window:List<QueueEntry>,entries:List<QueueEntry>,index:Int,state:HostSnapshot):List<PreparedSource>{
        val pairIds=listOfNotNull(entries.getOrNull(index)?.queueId,entries.getOrNull(index+1)?.queueId).toSet()
        val names=window.asSequence().flatMap{com.musicglass.desktop.automix.artistNames(it.song.artist).asSequence()}.distinct().take(200).toList()
        val cachedGenres=library?.genres?.cached(window.map{it.song.scope}.distinct(),names).orEmpty()
        val document=(state.lyricsState as? LyricsLoadState.Loaded)?.document?.takeIf{it.timed}
        val cachedVocals=document?.let{com.musicglass.desktop.automix.vocalSpans(it.lines)}.orEmpty().filter{it.first>=0&&it.last>=it.first&&it.last<=86400000}.take(8192)
        return window.map{entry->
            val genres=com.musicglass.desktop.automix.artistNames(entry.song.artist).flatMap{cachedGenres[it].orEmpty()}
            val vocals=if(entry.queueId in pairIds&&state.lyricsTrackId==entry.song.id&&state.lyricsTrackScope==entry.song.scope)cachedVocals else emptyList()
            val facts=com.musicglass.desktop.automix.TransitionHints(!entry.song.isEpisode,com.musicglass.desktop.automix.classicalGenres(genres),entry.song.album.takeIf{it.length<=512}.orEmpty(),vocals,entry.song.trackNumber,entry.song.isLive,entry.song.isVideo,
                entry.song.playbackSource.let{it.startsWith("youtube:")||it.startsWith("yt:")||it.startsWith("file:")||File(it).isAbsolute},com.musicglass.desktop.automix.streamedTempoKey(entry.song))
            PreparedSource(entry.queueId,downloads?.playbackSourceFor(entry.song)?:streamTicket(entry.song),0,effectivePlaybackSpeed(state,entry.song),facts,effectivePitchSteps(state,entry.song),singReference(entry.song,state.sourceDescriptors))
        }
    }
    /**
     * The entry the lane's load or select opens, while it does. 28 December 2026 (a song that said "Loading..." for half a
     * minute): a second pick cancels the first one's load, but the cancel could reach the engine just before that load did.
     * The engine then waited 30 s for a song no longer queued, and the lane with it. Asked for such an entry, the host
     * cancels again ([prepareOnDemand]).
     */
    @Volatile private var laneWaitsFor:String?=null
    private inline fun <T> waitingFor(entryId:String?,run:()->T):T{laneWaitsFor=entryId;try{return run()}finally{laneWaitsFor=null}}
    /** PLAN.md Task 2.10, on [audioExecutor]: the engine asked for [entryId]. Sends it and the next few. An entry no longer queued is ignored. */
    internal fun prepareOnDemand(entryId:String){
        try{
            val state=snapshot
            val entries=neverPlayPlan(state).entries
            val at=entries.indexOfFirst{it.queueId==entryId}
            if(at<0){if(entryId==laneWaitsFor)audioBridge.post(AudioCommand.CancelPendingOperation(audioBridge.nextId()));return}
            val current=entries.indexOfFirst{it.queueId==state.currentEntryId}.coerceAtLeast(0)
            // Only the few entries sent are refreshed from the library, not the whole queue.
            val window=sourceWindow(entries,at,state.repeatMode).map{entry->library?.let{data->data.store.get(entry.song.scope,entry.song.id)?.let{entry.copy(song=data.song(it).withNeverPlayFacts(entry.song))}}?:entry}
            syncWorkerMusic()
            val prepared=preparedSources(window,entries,current,state)
            val result=audioBridge.sendCommand(AudioCommand.PrepareSources(audioBridge.nextId(),prepared))
            if(result.success)sentSources=sentSources+prepared.associate{it.entryId to it.streamUrl}
            if(!result.success)enqueue{if(snapshot.running)mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=result.error?.take(180)?:"The next track could not be prepared")}
        }catch(error:Exception){enqueue{if(snapshot.running)mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=error.message?.take(180)?:"The next track could not be prepared")}}
    }
    /**
     * PLAN.md Task 2.11, host thread: bring the engine to the host's queue. [intent] is a track the user chose.
     * Anything planned while a load or seek is pending, and every planner `Reload`, still goes through
     * [syncAudioQueue]; everything else is a patch or a select on [audioExecutor], which sets no pending operation,
     * so anchors keep flowing.
     */
    internal fun applyQueue(intent:SelectIntent?=null){
        val suppress=snapshot.neverPlayEntries.isNotEmpty()
        if(suppress||neverPlayRepeatSuppressed)audioBridge.post(AudioCommand.SetRepeatMode(audioBridge.nextId(),effectiveNeverPlayRepeat(snapshot)))
        neverPlayRepeatSuppressed=suppress
        if(intent!=null){
            selectIntent.set(intent)
            positionOwner.incrementAndGet()
        }
        if(audioOperationPending){syncAudioQueue(snapshot.playWhenReady);return}
        when(planFor(snapshot,selectIntent.get())){
            is AudioPlan.Reload->syncAudioQueue(snapshot.playWhenReady)
            AudioPlan.None->selectIntent.set(null)
            else->onLane{reconcile()}
        }
    }
    /** Host thread, after an audio operation: if the queue changed while it ran (or a patch was dropped), apply it now. */
    internal fun checkQueue(){
        if(snapshot.running&&!audioOperationPending&&engineView.engine==EngineQueue.Loaded&&(selectIntent.get()!=null||planFor(snapshot,null)!=AudioPlan.None))applyQueue()
    }
    /** The entry the engine is on: its latest anchor if that is current, otherwise what it last confirmed. */
    internal fun engineCurrent(view:QueueView):String?{
        val anchor=audioBridge.clockAnchor.value
        return anchor?.currentEntryId?.takeIf{anchor.timelineEpoch>=engineEpoch&&anchor.queueRevision>=anchorRevisionFloor&&anchor.monotonicTimestampNanos>=workerStartedNanos&&it in view.entryIds}?:view.currentEntryId
    }
    /**
     * The plan from what the engine holds to [state]. Without a pick, the current entry is the one the engine is on,
     * so an edit made while the host still shows the previous track does not send playback back to it. A pick of
     * the entry already playing restarts it, as a reload did before.
     */
    internal fun planFor(state:HostSnapshot,intent:SelectIntent?):AudioPlan{
        val view=engineView
        val engineCur=engineCurrent(view)
        val projected=neverPlayPlan(state)
        val ids=projected.entries.mapTo(HashSet(projected.entries.size*2)){it.queueId}
        val chosen=intent?.takeIf{it.entryId in ids}
        val current=chosen?.entryId?:engineCur?.takeIf{it in ids}?:projected.current
        val plan=planAudio(view.copy(currentEntryId=engineCur),QueueView.of(projected.entries,current,chosen?.positionMs?:0),false)
        if(chosen==null||chosen.entryId!=engineCur||view.engine!=EngineQueue.Loaded)return plan
        val restart=AudioPlan.Select(chosen.entryId,chosen.positionMs)
        return when(plan){AudioPlan.None->restart;is AudioPlan.Patch->AudioPlan.PatchThenSelect(plan,restart);else->plan}
    }
    /**
     * [audioExecutor]. Plans again from the newest state, so an extra or late task costs nothing: the next one,
     * or [checkQueue] after the operation that displaced it, does the same work. A failure falls back to a reload.
     */
    internal fun reconcile(){
        if(audioOperationPending||!snapshot.running)return
        val state=snapshot;val intent=selectIntent.get();var picked=false
        try{
            val plan=planFor(state,intent)
            if(plan is AudioPlan.Reload){enqueue{if(snapshot.running&&!audioOperationPending)syncAudioQueue(snapshot.playWhenReady)};return}
            val patch=when(plan){is AudioPlan.Patch->plan;is AudioPlan.PatchThenSelect->plan.patch;else->null}
            val select=when(plan){is AudioPlan.Select->plan;is AudioPlan.PatchThenSelect->plan.select;else->null}
            if(patch==null&&select==null){selectIntent.compareAndSet(intent,null);return}
            fun send(command:AudioCommand)=audioBridge.sendCommand(command).also{if(!it.success)throw AudioSendFailure(audioErrorCode(it),it.error?:"Audio queue update failed")}
            fun applied(result:AudioResult)=result.details?.let{Json.parseToJsonElement(it).jsonObject["applied"]?.jsonPrimitive?.boolean}==true
            syncWorkerMusic()
            describeNewSources(state)
            val revision=engineRevision.incrementAndGet()
            if(patch!=null){
                prepareForEngine(state,patch.current,patch.prepare)
                check(applied(send(AudioCommand.PatchQueue(audioBridge.nextId(),revision,patch.ids,patch.current)))){"The audio engine refused a queue update"}
                val ids=patch.ids.toHashSet()
                // The engine keeps playing its entry if the patch kept it, and the select (if any) moves it next.
                engineView=QueueView.of(neverPlayPlan(state).entries,engineCurrent(engineView)?.takeIf{it in ids}?:patch.current)
            }
            var selectEpoch=-1L
            if(select!=null){
                picked=true
                prepareForEngine(state,select.id,emptyList())
                val result=waitingFor(select.id){send(AudioCommand.SelectEntry(audioBridge.nextId(),revision,select.id,select.positionMs))}
                check(applied(result)){"The audio engine refused a track change"}
                engineView=engineView.copy(currentEntryId=select.id);engineEpoch=result.appliedStateRevision;anchorRevisionFloor=revision
                selectEpoch=result.appliedStateRevision
            }
            if(select!=null)selectAwaitingStart=true
            selectIntent.compareAndSet(intent,null)
            enqueue{
                selectAwaitingStart=false
                if(!snapshot.running)return@enqueue
                lastEpoch=maxOf(lastEpoch,selectEpoch)
                if(select!=null&&snapshot.playWhenReady&&!snapshot.isPlaying&&!snapshot.isBuffering){
                    // The follow-up Play is a play request like setPlaying's, so a paused event before its answer is not a stop.
                    val request=++playRequestSerial;playRequestPending=true
                    positionOwner.get().let{owner->audio(AudioCommand.SetPlaying(audioBridge.nextId(),true),{message->
                        if(request==playRequestSerial){playRequestPending=false;mutableState.value=snapshot.copy(playWhenReady=false,isBuffering=false,busy=false,notificationMessage=message)}
                    }){if(request==playRequestSerial)playRequestPending=false;applyPlaybackResult(it,true,owner);checkQueue()}}
                }
                else checkQueue()
            }
        }catch(error:Exception){
            // 28 December 2026: YouTube said no to this very song; loading the queue again would only ask it a second time.
            if(error is AudioSendFailure&&error.code==STREAM_REFUSED&&streamOnline()&&picked&&!audioOperationPending&&selectIntent.compareAndSet(intent,null)){
                engineView=engineView.copy(engine=EngineQueue.Cold);quietEngine()
                enqueue{if(snapshot.running&&!audioOperationPending&&selectIntent.get()==null&&(intent==null||snapshot.currentEntryId==intent.entryId)&&
                    !(snapshot.playWhenReady&&passRefusedEntry(snapshot.queueEntries.firstOrNull{it.queueId==snapshot.currentEntryId})))
                    mutableState.value=snapshot.copy(isPlaying=false,playWhenReady=false,isBuffering=false,busy=false,noticeSerial=snapshot.noticeSerial+1,notificationMessage=error.message)}
                return
            }
            // A newer pick or load owns the engine now, and quietens it itself if it must.
            if(picked&&!audioOperationPending&&selectIntent.get()===intent)quietEngine()
            enqueue{if(snapshot.running&&!audioOperationPending)syncAudioQueue(snapshot.playWhenReady)}
        }
    }
    /**
     * [audioExecutor]. Sends the sources a patch or select needs: the window from [centre], and entries in [changed]
     * the engine already has under another source. An entry whose source the engine already has is not sent again.
     */
    internal fun prepareForEngine(state:HostSnapshot,centre:String,changed:List<String>){
        val entries=neverPlayPlan(state).entries
        val index=entries.indexOfFirst{it.queueId==centre}.coerceAtLeast(0)
        val sent=sentSources
        val changedIds=changed.filterTo(HashSet()){it in sent}
        val wanted=(sourceWindow(entries,index,state.repeatMode)+entries.filter{it.queueId in changedIds}).distinctBy{it.queueId}
        val current=entries.indexOfFirst{it.queueId==state.currentEntryId}.coerceAtLeast(0)
        val prepared=preparedSources(wanted,entries,current,state).filter{sent[it.entryId]!=it.streamUrl}
        prepared.chunked(AudioProtocol.MAX_PREPARED_SOURCES).forEach{batch->
            audioBridge.sendCommand(AudioCommand.PrepareSources(audioBridge.nextId(),batch)).also{check(it.success){it.error?:"The next track could not be prepared"}}
        }
        val ids=entries.mapTo(HashSet(entries.size*2)){it.queueId}
        sentSources=sent.filterKeys{it in ids}+prepared.associate{it.entryId to it.streamUrl}
    }
    /** [audioExecutor]. Durable descriptors for songs new to the queue, which a reload used to make for every entry. */
    internal fun describeNewSources(state:HostSnapshot){
        val known=state.sourceDescriptors
        val added=state.queueEntries.asSequence().map{it.song}.distinctBy(::audioSourceKey).filter{audioSourceKey(it) !in known}.toList()
            .associate{song->val key=audioSourceKey(song);key to (if(song.scope.startsWith("account_")&&song.playbackSource.startsWith("youtube:"))DurableAudioSource.Provider(song.playbackSource,song.scope)else syncedAudioSource(song.playbackSource,null,key in hashedSources,describeSource).also{hashedSources+=key})}
        if(added.isNotEmpty())enqueue{if(snapshot.running){mutableState.value=snapshot.copy(sourceDescriptors=snapshot.sourceDescriptors+added);persistPlaybackSnapshot()}}
    }
    /** K10: at start every finished download asks for this at once, so they share one listing of the audio cache. */
    private val cachedCopies=java.util.concurrent.ConcurrentLinkedQueue<Pair<String,String>>()
    private val forgettingCopies=java.util.concurrent.atomic.AtomicBoolean(false)
    private fun forgetCachedCopy(owner:String,id:String){
        cachedCopies.add(owner to id)
        if(!forgettingCopies.compareAndSet(false,true))return
        scope.launch(Dispatchers.IO){
            kotlinx.coroutines.delay(500);forgettingCopies.set(false)
            val songs=generateSequence{cachedCopies.poll()}.groupBy({it.first},{it.second})
            if(songs.isNotEmpty())runCatching{val entries=cacheStore.entries();songs.forEach{(owner,ids)->cacheStore.remove(CacheRules.ofSongs(entries,owner,ids.toSet()))}}
        }
    }
    /** K6: songs found to have no cover, and when; every queue change used to look all of them up and save them again. */
    private val coverless=java.util.concurrent.ConcurrentHashMap<Pair<String,String>,Long>()
    internal fun hydrateArtwork(entries:List<QueueEntry>){
        val data=library?:return
        val token=accounts.token.value
        val now=System.currentTimeMillis()
        val open=entries.filter{it.song.artworkKey==null&&stationKeyId(it.song.id)==null}.distinctBy{it.song.scope to it.song.id}
            .filter{entry->coverless[entry.song.scope to entry.song.id]?.let{now-it in 0 until COVERLESS_RECHECK_MS}!=true}
        if(open.isEmpty())return
        scope.launch(Dispatchers.IO){open.forEach{entry->
            val stored=data.store.get(entry.song.scope,entry.song.id)
            val record=data.decorate(stored?:entry.song.record())
            if(!accounts.isCurrent(token))return@launch
            if(record.artworkKey==null){
                if(coverless.size>20_000)coverless.clear()
                coverless[entry.song.scope to entry.song.id]=System.currentTimeMillis()
                if(record==stored)return@forEach
            }
            data.store.upsert(record)
            val updated=data.song(checkNotNull(data.store.get(record.scope,record.id)))
            enqueue{if(snapshot.running && accounts.isCurrent(token)){
                val queue=snapshot.queueEntries.map{if(it.song.id==updated.id&&it.song.scope==updated.scope)it.copy(song=updated.withNeverPlayFacts(it.song))else it}
                mutableState.value=snapshot.copy(queueEntries=queue,currentTrack=queue.firstOrNull{it.queueId==snapshot.currentEntryId}?.song?:snapshot.currentTrack)
            }}
        }}
    }
    /** Songs Riff picked itself that would not play, one after another, while [refusedDuring] was the entry on the page. */
    private var refusedInARow=0
    private var refusedDuring:String?=null
    /**
     * 28 December 2026: one song YouTube would not play ended the music at the end of the song before it. A song Riff added
     * itself ([QueueEntry.automatic]) gives its place to the one after it, [REFUSED_PASSES] times at most until one plays,
     * so a refusing YouTube is not asked for a whole queue. What the user put in the queue is never passed over.
     */
    private fun passRefusedEntry(entry:QueueEntry?):Boolean {
        val entries=snapshot.queueEntries
        val at=entries.indexOfFirst{it.queueId==entry?.queueId}
        if(at<0||!entries[at].automatic||at>=entries.lastIndex||refusedInARow>=REFUSED_PASSES||!streamOnline())return false
        refusedInARow++;refusedDuring=snapshot.currentEntryId
        queueOrder.removed(entries[at].queueId)
        val rest=entries.filterIndexed{index,_->index!=at}
        if(entries[at].queueId==snapshot.currentEntryId){
            val title=entries[at].song.title
            commitQueue(rest,rest[at].queueId,0L,true)
            refusedDuring=entries[at].queueId
            mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="YouTube will not play “${title.take(60)}” right now, so the next song plays")
        }else commitQueue(rest)
        return true
    }
    internal fun skipUnavailableEntry(entryId:String?):Boolean {
        val entries=snapshot.queueEntries
        val index=entries.indexOfFirst{it.queueId==entryId}
        if(index<0||!entries[index].automatic||index>=entries.lastIndex||snapshot.currentEntryId!=entryId)return false
        commitQueue(entries,entries[index+1].queueId,0L,true)
        return true
    }

    /**
     * Feature 24 (owner, 24 December 2026: "Queue replaced · Undo"): the last five queues something else took the place of,
     * newest last. In memory only, and never across accounts.
     */
    private data class ReplacedQueue(val entries:List<QueueEntry>,val current:String?,val positionMs:Long,val shuffle:Boolean,val order:List<String>,val playlist:String?)
    private val replacedQueues=ArrayDeque<ReplacedQueue>()
    private fun currentQueue()=liveSnapshot.asPresented().let{ReplacedQueue(snapshot.queueEntries,it.currentEntryId,it.playbackPositionMs,snapshot.isShuffle,snapshot.unshuffledOrder,snapshot.queueSourcePlaylistId)}
    /** Runs [replace]; the queue it replaced can be brought back when it held more than one song the user put there. */
    internal fun replacingQueue(replace:()->Unit){
        val before=currentQueue()
        replace()
        if(before.entries.count{!it.automatic}<2)return
        replacedQueues.addLast(before);while(replacedQueues.size>REPLACED_QUEUES_KEPT)replacedQueues.removeFirst()
        mutableState.value=snapshot.copy(replacedQueues=replacedQueues.size,noticeSerial=snapshot.noticeSerial+1,notificationMessage=QUEUE_REPLACED,undoMessage=QUEUE_REPLACED)
    }
    internal fun restoreReplacedQueue(){
        val back=replacedQueues.removeLastOrNull()?:return
        val offered=snapshot.undoMessage==QUEUE_REPLACED
        mutableState.value=snapshot.copy(isShuffle=back.shuffle,unshuffledOrder=back.order,neverPlayOverride=back.current,queueSourcePlaylistId=back.playlist,replacedQueues=replacedQueues.size,
            undoMessage=if(offered)null else snapshot.undoMessage,noticeSerial=snapshot.noticeSerial+1,notificationMessage="Your queue is back")
        queueOrder.loaded(back.shuffle,back.order.takeIf{back.shuffle})
        radioContinuation.onQueueReplaced(back.entries)
        commitQueue(back.entries,back.current,back.positionMs)
    }
    internal fun forgetReplacedQueues(){replacedQueues.clear();mutableState.value=snapshot.copy(replacedQueues=0)}
    internal fun commitQueue(entries:List<QueueEntry>, current:String?=snapshot.currentEntryId, position:Long=liveSnapshot.playbackPositionMs, play:Boolean=snapshot.playWhenReady) {
        require(entries.size<=5000 && entries.map{it.queueId}.toSet().size==entries.size){"Queue exceeds the supported size or repeats an occurrence identity"}
        val previous=snapshot.currentEntryId
        val shown=liveSnapshot.asPresented()
        val selected=entries.firstOrNull{it.queueId==current}?:entries.firstOrNull{it.queueId==shown.currentEntryId}?:entries.firstOrNull()
        val candidate=snapshot.copy(unshuffledOrder=if(snapshot.isShuffle)snapshot.unshuffledOrder else entries.map{it.queueId},queueEntries=entries,currentEntryId=selected?.queueId,currentTrack=selected?.song?:EmptyDesktopTrack,
            presentation=snapshot.presentation?.takeIf{selected?.queueId==previous&&entries.any{entry->entry.queueId==it.entryId}},
            playbackPositionMs=if(selected?.queueId==current)position else if(selected?.queueId==shown.currentEntryId)shown.playbackPositionMs else 0,queueRevision=snapshot.queueRevision+1,
            secondaryEntryId=if(selected?.queueId==previous)snapshot.secondaryEntryId else null,secondaryPositionMs=if(selected?.queueId==previous)snapshot.secondaryPositionMs else 0,
            playWhenReady=play&&entries.isNotEmpty())
        persist(candidate)
        if(selected?.queueId!=previous)streamRecovery.clear()
        mutableState.value=candidate
        if(selected?.queueId==current||selected?.queueId!=previous)moveClockToSnapshot()
        // PLAN.md Task 2.11: a patch, plus a select when the current entry changed; a reload only where the planner says.
        if(neverPlayPlan().current!=snapshot.currentEntryId)enforceNeverPlay()
        else applyQueue(selected?.takeIf{it.queueId!=previous}?.let{SelectIntent(it.queueId,candidate.playbackPositionMs)})
        hydrateArtwork(entries)
    }
    internal fun rateFor(song:SongItem)=effectivePlaybackSpeed(snapshot,song)
    /**
     * Owner, 20 November 2026 (volume lag): a volume command still waiting for the actor is replaced by the newest one
     * rather than queued behind it. Each one saves the session and the settings, so a fast swipe used to build a queue of
     * disk writes the sound and the slider trailed behind.
     */
    private val pendingVolume=java.util.concurrent.atomic.AtomicReference<DesktopCommand.SetVolume?>()
    fun dispatch(command:DesktopCommand):HostSnapshot {
        check(snapshot.running) { "Desktop host has stopped" }
        if(command is DesktopCommand.SetVolume){
            if(pendingVolume.getAndSet(command)==null)enqueue{
                val latest=pendingVolume.getAndSet(null)
                if(latest!=null){syncClockCheckpoint();try{handle(latest)}finally{if(snapshot.running)saveSettings()}}
            }
            return snapshot
        }
        enqueue { syncClockCheckpoint();try{handle(command)}finally{if(snapshot.running)saveSettings()} };return snapshot
    }
    /**
     * PLAN.md Task 3.5: settings from `settings.json`, laid over what the session restored. With no file yet, the
     * session's values (the fields [persist] wrote before this store) become the first file. An unreadable file is
     * moved aside and the same import is used, with a notice.
     */
    internal fun loadSettings() {
        // BOOT-02: consume the bootstrap's read once. The second call (there is none today) falls back to the store.
        val preloaded=pendingPreloadedSettings.also{pendingPreloadedSettings=null}
        when(val loaded=preloaded?:settingsStore.load()) {
            is SettingsLoad.Loaded -> {
                mutableState.value=snapshot.withSettings(loaded.settings);lastSettings=loaded.settings
                com.musicglass.desktop.audio.DesktopSoundEffects.nightMode=com.musicglass.desktop.audio.NightModePreset.of(loaded.settings.nightMode)
                com.musicglass.desktop.audio.DesktopSoundEffects.vocalClarity=com.musicglass.desktop.audio.VocalClarityLevel.of(loaded.settings.vocalClarity)
                com.musicglass.desktop.audio.DesktopSoundEffects.spatialAudioEnabled=loaded.settings.spatialAudioEnabled
            }
            SettingsLoad.Missing -> saveSettings()
            is SettingsLoad.Corrupt -> {
                mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Settings could not be read (${loaded.reason}), so the last session's settings are in use."+
                    (loaded.backup?.let{" The unreadable file was kept as ${it.name}."}?:""))
                saveSettings()
            }
        }
    }
    /** PLAN.md Task 3.5: writes the settings when a command changed them. A sidebar drag sends many; only the latest is written. */
    internal fun saveSettings() {
        val next=DesktopSettings.from(snapshot)
        if(next==lastSettings)return
        lastSettings=next
        if(pendingSettings.getAndSet(next)==null)try{sessionWriter.execute{
            val latest=pendingSettings.getAndSet(null)?:return@execute
            try{settingsStore.replace(latest)}
            catch(error:Exception){enqueue{
                // Clear lastSettings when the failed snapshot is still current so the next command retries writing it.
                if(lastSettings==latest)lastSettings=null
                if(snapshot.running)mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Settings could not be saved: ${error.message?.take(160)}")
            }}
        }}catch(_:java.util.concurrent.RejectedExecutionException){}
    }
    /** PLAN.md Task 3.6: routes [command] to its group's controller. Quit stays here: it shuts the actor down. */
    private var pendingRemoteVolume: ScheduledFuture<*>? = null
    private var pendingRemoteVolumeTarget: String? = null
    private var pendingRemoteVolumeValue: Float? = null
    private var lastRemoteVolumeTarget: String? = null
    private var lastRemoteVolumeSentNanos: Long = 0L

    private fun clearPendingRemoteVolume() {
        pendingRemoteVolume?.cancel(false)
        pendingRemoteVolume = null
        pendingRemoteVolumeTarget = null
        pendingRemoteVolumeValue = null
    }

    private fun dispatchRemoteVolumeNow(target: String, volume: Float, nowNanos: Long) {
        lastRemoteVolumeTarget = target
        lastRemoteVolumeSentNanos = nowNanos
        runCatching {
            wifiSyncIo.execute {
                if (snapshot.running) wifiSync.sendRemote(target, RemoteCommand.SetVolume(volume))
            }
        }
    }

    private fun applyIncomingHandoff(command: DesktopCommand.ApplySyncHandoff, taken: () -> Unit) = enqueue {
        if (!snapshot.running) return@enqueue
        val previousEntry = snapshot.currentEntryId
        handle(command, routeToPhone = false)
        val entry = snapshot.currentEntryId?.takeUnless { it == previousEntry } ?: return@enqueue
        scope.launch {
            val result = withTimeoutOrNull(30_000) {
                state.first { current ->
                    current.currentEntryId != entry || current.playbackFailure != null ||
                        (current.presentation?.entryId == entry && current.isPlaying && !current.isBuffering)
                }
            }
            if (result?.presentation?.entryId == entry && result.currentEntryId == entry &&
                result.isPlaying && !result.isBuffering) taken()
        }
    }

    internal val onlineCollections = OnlineCollections(this)
    /** One page of YouTube Music: signed in through [lease], else as anyone sees it. */
    internal suspend fun providerPage(request: DesktopCommand.BrowseProvider, lease: MusicSessionLease?): DesktopCatalogPage =
        catalogGateway?.invoke(request) ?: if (lease != null) musicCatalog.client(lease).readLibrary(request) else publicCatalogProvider.value.let { provider ->
            request.query?.let { provider.searchPage(it, request.cursor) }
                ?: request.radioVideoId?.let { provider.recommendations(it, request.cursor) }
                ?: request.id.takeIf { it.startsWith(STATION_ID) }?.let { provider.station(it, request.params, cursor = request.cursor) }
                ?: provider.catalog(request.id, request.cursor ?: request.sort, request.params)
        }
    /** Whether Ctrl+J or Ctrl+Shift+L opened the full player, which the same key then closes again. */
    internal var keyOpenedPlayer = false
    internal fun phoneQueueNotice() {
        mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = PHONE_QUEUE)
    }
    internal fun allowsPlayerPanel(panel: PlayerPanel): Boolean =
        snapshot.remoteTargetPeerId == null || panel == PlayerPanel.Controls || panel == PlayerPanel.Lyrics

    internal fun setRemoteTarget(peerId: String?): Boolean {
        if (peerId == snapshot.remoteTargetPeerId) return true
        if (peerId != null && (peerId !in snapshot.wifiSync.connectedPhoneIds ||
                snapshot.wifiSync.nowPlayingFor(peerId)?.phoneTrack() == null)) return false
        clearPendingRemoteVolume()
        if (peerId != null && (snapshot.playWhenReady || snapshot.isPlaying)) setPlaying(false)
        mutableState.value = snapshot.copy(remoteTargetPeerId = peerId, projectedLyricsPeerId = null,
            projectingLyricsToPeerId = if (peerId != null) null else snapshot.projectingLyricsToPeerId,
            remoteSeek = null,
            playerPanel = if (peerId != null && snapshot.playerPanel in setOf(PlayerPanel.Queue, PlayerPanel.DjOrder))
                PlayerPanel.Controls else snapshot.playerPanel,
            playerOpen = snapshot.playerOpen && (peerId != null || snapshot.currentTrack.id.isNotBlank()))
        return true
    }

    /** Opens synced lyrics for [peerId]'s currently playing song without pausing desktop playback or taking control. */
    internal fun openProjectedLyrics(peerId: String): Boolean {
        val latestWifi = wifiSync.state.value
        if (peerId !in latestWifi.connectedPhoneIds ||
                latestWifi.nowPlayingFor(peerId)?.phoneTrack() == null) return false
        if (snapshot.windowMode != WindowMode.Main) navigation.restoreAfterMini()
        mutableState.value = snapshot.copy(
            wifiSync = latestWifi,
            projectedLyricsPeerId = peerId,
            windowMode = WindowMode.Main,
            playerOpen = true,
            playerPanel = PlayerPanel.Lyrics,
        )
        return true
    }

    /** Sends desktop's current song state and opens synced lyrics on [phoneId] without pausing or transferring control. */
    internal fun projectLyricsToPhone(phoneId: String): Boolean {
        val now = com.musicglass.desktop.sync.nowPlayingFromDesktop(
            snapshot,
            mutableClock.value.positionAt(System.nanoTime()),
            System.currentTimeMillis(),
        ) ?: return false
        return wifiSync.projectLyricsToPhone(phoneId, now)
    }

    // Returns true when a song selection was sent to the active phone.
    internal fun sendSelectionToPhone(tracks: List<SongItem>, index: Int): Boolean {
        val target = snapshot.remoteTargetPeerId ?: return false
        if (tracks.getOrNull(index)?.toSyncSong() == null) {
            setRemoteTarget(null)
            return false
        }
        val songs = tracks.asSequence().drop(index).mapNotNull { it.toSyncSong() }.take(2_000).toList()
        if (!wifiSync.sendRemote(target, RemoteCommand.PlayOn(songs))) {
            mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "The phone disconnected. Choose This PC to play here.")
        }
        return true
    }

    private fun sendPlayerCommandToPhone(command: DesktopCommand): Boolean {
        // Owner (#11): volume control works whenever a phone is targeted or projecting lyrics while connected,
        // even if nowPlaying hasn't reported a fresh volume yet.
        if (command is DesktopCommand.SetVolume) {
            val volumeTarget = snapshot.remoteTargetPeerId ?: snapshot.projectedLyricsPeerId ?: return false
            if (volumeTarget !in snapshot.wifiSync.connectedPhoneIds) return false
            if (!command.fraction.isFinite()) return true
            val volume = command.fraction.coerceIn(0f, 1f)
            val nowNanos = System.nanoTime()
            val elapsedMs = if (lastRemoteVolumeTarget == volumeTarget && lastRemoteVolumeSentNanos > 0L) {
                (nowNanos - lastRemoteVolumeSentNanos).coerceAtLeast(0L) / 1_000_000L
            } else {
                Long.MAX_VALUE
            }
            if (elapsedMs >= 60L) {
                clearPendingRemoteVolume()
                dispatchRemoteVolumeNow(volumeTarget, volume, nowNanos)
            } else {
                pendingRemoteVolumeTarget = volumeTarget
                pendingRemoteVolumeValue = volume
                if (pendingRemoteVolume == null || pendingRemoteVolume!!.isDone) {
                    val waitMs = (60L - elapsedMs).coerceAtLeast(1L)
                    pendingRemoteVolume = timer.schedule({
                        enqueue {
                            pendingRemoteVolume = null
                            val target = pendingRemoteVolumeTarget
                            val pending = pendingRemoteVolumeValue
                            pendingRemoteVolumeTarget = null
                            pendingRemoteVolumeValue = null
                            val active = snapshot.remoteTargetPeerId ?: snapshot.projectedLyricsPeerId
                            if (snapshot.running && target != null && pending != null && active == target &&
                                target in snapshot.wifiSync.connectedPhoneIds) {
                                dispatchRemoteVolumeNow(target, pending, System.nanoTime())
                            }
                        }
                    }, waitMs, TimeUnit.MILLISECONDS)
                }
            }
            return true
        }
        val target = snapshot.remoteTargetPeerId ?: return false
        val now = snapshot.wifiSync.nowPlayingFor(target) ?: return false
        val remote = when (command) {
            DesktopCommand.TogglePlayPause -> if (now.playing) RemoteCommand.Pause else RemoteCommand.Play
            is DesktopCommand.SetPlaying -> if (command.isPlaying) RemoteCommand.Play else RemoteCommand.Pause
            DesktopCommand.NextTrack -> RemoteCommand.Next
            DesktopCommand.PreviousTrack -> RemoteCommand.Previous
            DesktopCommand.ToggleShuffle -> RemoteCommand.ToggleShuffle
            DesktopCommand.ToggleRepeat -> RemoteCommand.CycleRepeat
            is DesktopCommand.SeekTo -> {
                val position = command.positionMs.coerceIn(0L, now.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
                mutableState.value = snapshot.copy(remoteSeek = RemotePhoneSeek(now.songId, position, System.nanoTime()))
                RemoteCommand.Seek(position)
            }
            is DesktopCommand.PlayTrack -> return sendSelectionToPhone(listOf(command.track), 0)
            is DesktopCommand.PlayCollection -> return sendSelectionToPhone(command.tracks, command.startIndex)
            else -> return false
        }
        wifiSync.sendRemote(target, remote)
        return true
    }

    internal fun handle(command: DesktopCommand, routeToPhone: Boolean = true) {
        if(snapshot.initialized&&snapshot.neverPlayScope!=accounts.token.value.scope)refreshNeverPlay()
        if (!snapshot.running) return
        // T5.2: removing a saved account or confirming sign-out deletes that device's animated covers too. The host's
        // own directory is used, so tests on a temporary root never touch the real cache.
        if (command is DesktopCommand.ConfirmSignOut || command is DesktopCommand.RemoveSavedAccount) {
            scope.launch(Dispatchers.IO) { DesktopAnimatedArtwork.clearFor(File(directory, ANIMATED_ARTWORK_DIR)) }
        }
        if (routeToPhone && sendPlayerCommandToPhone(command)) return
        if (command is DesktopCommand.ApplySyncHandoff || command is DesktopCommand.SetOutputDevice ||
            (!routeToPhone && (command == DesktopCommand.SetPlaying(true) || command is DesktopCommand.PlayCollection))) {
            setRemoteTarget(null)
        }
        updateOutputAuthority()
        // T7.2: an episode that is about to stop, be skipped or be left has its place written first, as the phone's
        // EpisodeKeeper does on pause, discontinuity and close.
        if (command is DesktopCommand.NextTrack || command is DesktopCommand.PreviousTrack || command is DesktopCommand.SeekTo ||
            command is DesktopCommand.PlayTrack || command is DesktopCommand.PlayCollection || command is DesktopCommand.PlayQueueEntry ||
            command is DesktopCommand.PlayPlaylist)
            checkpointEpisode(force = true)
        if(command is DesktopCommand.SetPlaying||command==DesktopCommand.TogglePlayPause||command==DesktopCommand.NextTrack||command==DesktopCommand.PreviousTrack||command is DesktopCommand.PlayTrack||command is DesktopCommand.PlayCollection||command is DesktopCommand.PlayPlaylist||command is DesktopCommand.PlayQueueEntry)outputResume.cancel()
        if(command is DesktopCommand.SetOutputDevice){outputResume.reset();invalidateOutputWatch()}
        when (command) {
            is DesktopCommand.SetLivingBackdrop -> mutableState.value = snapshot.copy(livingBackdrop = command.enabled)
            is DesktopCommand.SetAnimatedCovers -> mutableState.value = snapshot.copy(animatedCovers = command.enabled)
            is DesktopCommand.SetAnimatedCoversWifiOnly -> mutableState.value = snapshot.copy(animatedCoversWifiOnly = command.enabled)
            is DesktopCommand.SetVideoQuality -> mutableState.value = snapshot.copy(videoQuality = checkedVideoQuality(command.quality))
            is DesktopCommand.SetChartsCountry -> {
                val code = checkedChartsCountry(command.countryCode)
                mutableState.value = snapshot.copy(
                    chartsCountry = code, homeChart = songVersions.kept.chart(code),
                    chartsData = snapshot.chartsData.copy(
                        countryCode = code,
                        countryName = chartCountryName(code, snapshot.chartsData.countries),
                    ),
                )
                persistPlaybackSnapshot()
                providerCommands.handle(DesktopCommand.LoadCharts(code))
            }
            // T7.1: `Your rooms`. The repository is scoped like listening history, and the snapshot's list is its copy.
            is DesktopCommand.KeepRadioRoom -> {
                val repo=radioRoomRepository
                val station=command.station
                if(repo!=null&&PLAYABLE_ID.matches(station.id)){
                    val record=station.kept(accounts.token.value.scope)
                    scope.launch(Dispatchers.IO){runCatching{repo.add(record)};enqueue{if(snapshot.running)refreshRadioRooms()}}
                }
            }
            is DesktopCommand.RemoveRadioRoom -> {
                val repo=radioRoomRepository
                if(repo!=null&&command.handle.isNotBlank()){
                    val roomScope=accounts.token.value.scope
                    scope.launch(Dispatchers.IO){runCatching{repo.remove(roomScope,command.handle)};enqueue{if(snapshot.running)refreshRadioRooms()}}
                }
            }
            is DesktopCommand.Playback -> playback.handle(command)
            is DesktopCommand.Queue -> queue.handle(command)
            is DesktopCommand.Library -> libraryCommands.handle(command)
            is DesktopCommand.Provider -> providerCommands.handle(command)
            is DesktopCommand.Lyrics -> lyricsCommands.handle(command)
            is DesktopCommand.Shell -> shellCommands.handle(command)
            DesktopCommand.Quit -> quit()
        }
        // 0.50.0 phase 7.1 (T7.2): ClearHistory clears `episode_progress` in the same transaction (Track 2's
        // HistoryRepository.clear) for every scope the history knows. The signed-in scope's own checkpoints are
        // cleared here as well, so a scope that had progress but no history rows cannot survive Clear History.
        if (command == DesktopCommand.ClearHistory) {
            longPlaces.clear();longPlaces.save();songVersions.cleared();podcastShelf.forgetNames()
            episodeCheckpointGeneration.incrementAndGet()
            val repo=episodeProgressRepository
            if(repo!=null) runCatching{historyScopes().forEach{repo.clear(it)}}
            refreshEpisodeProgress()
        }
    }

    /** Stops playback, saves the session, then closes everything; the actor accepts no command after this. */
    private fun quit() {
        // The pause save already wrote a stopped episode; only a close while sound plays has a new place to keep.
        if (snapshot.isPlaying) saveEpisodeNow()
        try {
            val pendingAtQuit = audioOperationPending
            audioOperationGeneration.incrementAndGet()
            audioBridge.post(AudioCommand.CancelPendingOperation(audioBridge.nextId()))
            (audioExecutor as? java.util.concurrent.ExecutorService)?.shutdownNow()
            // PLAN.md Task 3.7: the actor's one wait on the worker. Exit needs the stop position to save it, and nothing
            // runs after Quit, so it waits here, for at most QUIT_STOP_SECONDS; a worker that doesn't answer is stopped unsaved.
            val stopped = audioBridge.sendCommand(AudioCommand.SetPlaying(audioBridge.nextId(), false), QUIT_STOP_SECONDS)
            // An empty/older worker timeline cannot replace the pending durable queue/seek target.
            if (stopped.success && !pendingAtQuit) applyPlaybackResult(stopped, false)
            else mutableState.value = snapshot.copy(isPlaying = false, playWhenReady = false, isBuffering = false, busy = false)
            // A writer that is stuck must not keep the window from closing; the last checkpoint is not worth a hang.
            if (repository != null) try{persist(snapshot,true,QUIT_SAVE_MS)}catch(error:Exception){mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="The last session checkpoint was not saved: ${error.message?.take(160)}")}
            if (!stopped.success) mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = stopped.error)
        } finally {
            // Each close runs on its own: one that throws (a worker that will not stop) must not skip the rest.
            fun step(close: () -> Unit) { runCatching(close) }
            mutableState.value = snapshot.copy(running = false)
            step { scope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            step { replayPeaks?.close() }
            step { blend.close() }
            step { dj.close() }
            step { sing.close() }
            step { downloadAnalysis.close() }
            step { m4aExport.close() }
            step { accountWrites.close() }
            step { providerLibrary.close() }
            step { musicCatalog.close() }
            step { accountRuntime.close() }
            step { clearPendingRemoteVolume() }
            step { wifiSync.close() }
            step { wifiSyncIo.shutdown() }
            step { scrobbling?.close() }
            step { downloadedLyrics?.close() }; downloadedLyrics = null
            step { (lyricsLookup as? AutoCloseable)?.close() }
            step { if (publicCatalogProvider.isInitialized()) publicCatalogProvider.value.close() }
            step { downloads?.close() }
            downloads = null
            step { if (downloadProvider.isInitialized()) downloadProvider.value.close() }
            step { sessionWriter.shutdown() }
            step { sessionWriter.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS) }
            step { library?.close() }
            library = null
            step { audioBridge.close() }
            step { sing.finishTransfers() }
            step { repository?.close() }
            repository = null
            step { if (backgroundService.isInitialized()) backgroundService.value.close() }
            step { sourceExecutor.shutdownNow() }
            step { timer.shutdownNow() }
            mutableState.value = snapshot.copy(running = false)
            step { (executor as? java.util.concurrent.ExecutorService)?.shutdown() }
        }
    }
    internal fun cancelLinkedResolution(){
        linkGeneration.incrementAndGet();linkJob?.cancel()
        if(snapshot.notificationMessage=="Resolving the linked recording…")mutableState.value=snapshot.copy(notificationMessage=null)
    }
    /**
     * Actor. Asks the engine to play or pause. PLAN.md Task 3.7: the result comes back through the lane; [played] runs
     * after it is applied, and [failed] replaces the usual notice when the engine refuses.
     */
    internal fun setPlaying(value:Boolean,deviceRetry:Boolean=false,failed:((String)->Unit)?=null,played:()->Unit={}) {
        // T7.2: a pause keeps the episode's place; written in line so closing straight after a pause cannot lose it.
        if(!value)saveEpisodeNow()
        if (value) setRemoteTarget(null)
        streamRecovery.clear()
        val earlierPlayWaiting=playRequestPending
        val request=++playRequestSerial;playRequestPending=false
        // Audit W3 (22 November 2026): a Pause while a Play still waits for sound would queue behind it on the audio lane.
        // It is also posted at once; the worker reads it and retires the waiting Play. The lane's own Pause follows.
        if(!value&&earlierPlayWaiting)audioBridge.post(AudioCommand.SetPlaying(audioBridge.nextId(),false))
        streamRecoveryPlayIntent=value
        if(value&&snapshot.playbackFailure!=null)mutableState.value=snapshot.copy(playbackFailure=null)
        if(value&&neverPlayPlan().current!=snapshot.currentEntryId){enforceNeverPlay();if(neverPlayPlan().current==null)return}
        if(!deviceRetry){
            outputResume.cancel()
                if(!value)cancelLinkedResolution()
        }
        if(value&&snapshot.sleep.mode==SleepMode.Deadline&&snapshot.sleep.deadlineMs<=System.currentTimeMillis())handle(DesktopCommand.SetSleepTimer(SleepPlan()))
        if(audioOperationPending){
            mutableState.value=snapshot.copy(playWhenReady=value,isBuffering=value)
            if(!value)audio(AudioCommand.SetPlaying(audioBridge.nextId(),false))
            return
        }
        check(!value||snapshot.currentEntryId!=null){"Import or find a track first"}
        if(value&&manualAudioRecoveryRequired){
            if(!deviceRetry)restartFailedAudioWorker(true)
            return
        }
        // A worker restarted after a fault holds no queue: Play loads it again.
        if(value&&engineView.engine==EngineQueue.Restarted){syncAudioQueue(true);return}
        // 28 December 2026: nor does an engine whose last load failed hold this song. It still had the one before, and Play
        // woke that: a podcast sounded under another song's name.
        if(value&&engineView.engine!=EngineQueue.Loaded){syncAudioQueue(true);return}
        mutableState.value=snapshot.copy(playWhenReady=value,busy=value,isBuffering=false)
        val owner=positionOwner.get()
        playRequestPending=true
        audio(AudioCommand.SetPlaying(audioBridge.nextId(),value),{message->
            if(request==playRequestSerial){
                playRequestPending=false
                if(failed!=null)failed(message)else mutableState.value=snapshot.copy(playWhenReady=false,isBuffering=false,busy=false,notificationMessage=message)
            }
        }){
            if(request!=playRequestSerial)return@audio
            playRequestPending=false
            applyPlaybackResult(it,value,owner)
            persistPlaybackSnapshot()
            played()
        }
    }
    /** Actor. Takes the engine's answer to a play or pause; [owner] is [positionOwner] when it was sent (null: current). */
    internal fun applyPlaybackResult(result:AudioResult,fallback:Boolean,owner:Long?=null) {
        val details=result.details?.let{Json.parseToJsonElement(it).jsonObject}
        details?.get("eventSequence")?.jsonPrimitive?.longOrNull?.let{sequence->
            if(result.connection>playbackEventFloorConnection){playbackEventFloorConnection=result.connection;playbackEventFloor=sequence}
            else if(result.connection==playbackEventFloorConnection)playbackEventFloor=maxOf(playbackEventFloor,sequence)
        }
        if(owner!=null&&owner!=positionOwner.get()){
            mutableState.value=snapshot.copy(isPlaying=details?.get("isPlaying")?.jsonPrimitive?.boolean?:fallback)
            return
        }
        val entry=details?.get("entryId")?.jsonPrimitive?.contentOrNull?.let{id->snapshot.queueEntries.firstOrNull{it.queueId==id}}
        val primaryPosition=details?.get("positionMs")?.jsonPrimitive?.long?:liveSnapshot.playbackPositionMs
        val secondaryId=details?.get("secondary")?.jsonPrimitive?.contentOrNull
        val secondaryPosition=details?.get("secondaryPositionMs")?.jsonPrimitive?.long?:0
        val reportedPresentation=details?.get("presentation")?.jsonObject?.let{p->
            checkedPresentation(AudioPresentation(p.getValue("entryId").jsonPrimitive.content,p.getValue("positionMs").jsonPrimitive.long,
                p.getValue("rate").jsonPrimitive.float,p.getValue("cycle").jsonPrimitive.long,p.getValue("startedAtFrame").jsonPrimitive.long,p.getValue("secondary").jsonPrimitive.boolean))
        }?.takeIf{p->snapshot.queueEntries.any{it.queueId==p.entryId}}
        val shown=reportedPresentation?:snapshot.presentation?.let{p->when{p.secondary&&p.entryId==secondaryId->p.copy(positionMs=secondaryPosition);p.entryId==(entry?.queueId?:snapshot.currentEntryId)->p.copy(positionMs=primaryPosition);else->p}}
        mutableState.value=snapshot.copy(presentation=shown,isPlaying=details?.get("isPlaying")?.jsonPrimitive?.boolean?:fallback,
            playbackPositionMs=primaryPosition,
            currentEntryId=entry?.queueId?:snapshot.currentEntryId,currentTrack=entry?.song?:snapshot.currentTrack,
            secondaryEntryId=details?.get("secondary")?.jsonPrimitive?.contentOrNull,
            secondaryPositionMs=details?.get("secondaryPositionMs")?.jsonPrimitive?.long?:0,isBuffering=false,busy=false)
        // The engine's own report is newer than any anchor the actor has taken, so the clock takes it now: saves read
        // the clock, and the save right after this (pause, seek, exit) must not write an older anchor's position.
        moveClockToSnapshot()
    }
    /**
     * T9.1/AUDIO-13: one command carries the whole output stage. The worker applies it under a generation guard, so the
     * Riff+ controls (Night mode, Vocal clarity, Spatial audio, headphones, Sing stems) actually run in the worker's
     * Float32 thread instead of being written into the host process's copy of `DesktopSoundEffects`.
     */
    internal fun dspCommand(state:HostSnapshot=snapshot)=AudioCommand.SetCanonicalDSP(
        audioBridge.nextId(),state.equalizerConfig,desktopBoostGain(state.volumeBoost,state.boostPercent),1f,state.normalizationEnabled,
        // Normalised keys: a settings file from an older build may hold something unknown, and the 2.26 frame refuses it.
        nightMode=com.musicglass.desktop.audio.NightModePreset.of(state.nightMode).key,
        vocalClarity=com.musicglass.desktop.audio.VocalClarityLevel.of(state.vocalClarity).key,
        spatialAudioEnabled=state.spatialAudioEnabled,
        headphonesActive=if(state.outputDevices.enumerated)com.musicglass.desktop.audio.hasActiveHeadphoneOutput(state.outputDevices.endpoints,state.outputDeviceId) else com.musicglass.desktop.audio.DesktopSoundEffects.headphonesActive,
        singStemsActive=state.singEnabled)
    internal fun sendDsp() {
        audio(dspCommand())
    }
    /** PLAN.md Task 3.7: actor. Runs after the file imports queued so far ([importChain]) have reached the actor. */
    internal fun afterImports(action: () -> Unit) {
        val previous = importChain
        importChain = tracked { scope.launch { previous?.join(); enqueue(action) } }
    }
    /** PLAN.md Task 3.7: library imports, chained so files join the queue in the order they were added. Actor only. */
    internal var importChain: kotlinx.coroutines.Job? = null
    companion object { const val QUIT_STOP_SECONDS = 5L; const val QUIT_SAVE_MS = 1_500L }
    /**
     * PLAN.md Task 2.13. The queue and settings checkpoint is written only when its contents change. Otherwise only the
     * position row is written: when [force]d (commands, pause, exit) or on a track change, and at most every
     * [SessionTiming.positionIntervalMs] from the playing tick (half a tick early, so the fifth 1 s tick writes, not the sixth). The queue part is rebuilt only when the queue, its sources
     * or the library list is a new object, so a tick doesn't serialize a long queue.
     */
    internal fun persist(saved:HostSnapshot,force:Boolean=true,timeoutMs:Long?=null) {
        val checkpoint=if(saved.currentEntryId==clockEntry&&saved.playbackPositionMs==clockPosition&&saved.presentation?.entryId==mutableClock.value.presentation?.entryId)
            saved.withClock(mutableClock.value) else saved
        val value=if(checkpoint.presentation?.let{!it.secondary}==true&&checkpoint.secondaryEntryId!=null)
            checkpoint.copy(secondaryEntryId=null,secondaryPositionMs=0) else checkpoint
        val repo=checkNotNull(repository){"Session storage is unavailable"}
        val cached=queueBody
        val body=if(cached!=null&&cached.entries===value.queueEntries&&cached.sources===value.sourceDescriptors&&cached.library===value.libraryTracks&&cached.revision==value.queueRevision)cached
            else QueueBody(value.queueEntries,value.sourceDescriptors,value.libraryTracks,value.queueRevision,buildJsonObject {
                put("sources",JsonArray(value.sourceDescriptors.filterKeys{key->value.queueEntries.any{audioSourceKey(it.song)==key}}.values.map{it.toJson()}))
                put("queue",JsonArray(value.queueEntries.map{entry->buildJsonObject{put("entry",entry.queueId);if(entry.automatic)put("auto",true);put("song",entry.song.toSessionJson())}}))
                if(!enableDataLayer)put("library",JsonArray(value.libraryTracks.map{it.toSessionJson()}))
            }).also{queueBody=it}
        val settings=kotlinx.serialization.json.buildJsonObject {
            put("schema",1);put("revision",value.queueRevision)
            put("volume",value.volume);put("repeat",value.repeatMode.name);put("shuffle",value.isShuffle);put("seed",value.shuffleSeed)
            put("unshuffled",JsonArray(value.unshuffledOrder.map(::JsonPrimitive)))
            put("sleep",buildJsonObject{put("mode",value.sleep.mode.name);put("deadline",value.sleep.deadlineMs);put("left",value.sleep.songsLeft);put("fade",value.sleep.fadeMs)})
            put("searchSuggestionsEnabled",value.searchSuggestionsEnabled)
            put("encoreGoalHours",value.encoreGoalHours)
            put("recentSearches",JsonObject(value.recentSearches.mapValues{JsonArray(it.value.map(::JsonPrimitive))}))
            put("lyricsTranslation",value.lyricsTranslation);put("lyricsRomanMode",value.lyricsRomanMode.name);put("encoreSeen",JsonArray(value.encoreSeen.map(::JsonPrimitive)))
            put("outputDeviceId",value.outputDeviceId);put("episodeRate",value.episodePlaybackRate);put("equalizer",value.equalizerConfig.toJson());value.headphoneProfile?.let{put("headphoneProfile",it.toJson())};put("eq",value.eqPreset);put("boost",value.volumeBoost);put("boostPercent",value.boostPercent);put("normalize",value.normalizationEnabled);put("crossfade",value.crossfadeEnabled);put("blendMode",value.blendMode.wire);put("blendLengthMs",value.blendLengthMs);put("skipAllSilence",value.skipAllSilence);put("skipEndSilence",value.skipEndSilence);put("unmeteredQuality",value.unmeteredQuality.key);put("meteredQuality",value.meteredQuality.key);put("dataSaver",value.dataSaver);put("cacheSizeBytes",value.cacheSizeBytes)
            put("livingBackdrop",value.livingBackdrop);put("animatedCovers",value.animatedCovers);put("animatedCoversWifiOnly",value.animatedCoversWifiOnly)
            put("videoQuality",value.videoQuality)
        }
        val settingsText=settings.toString()
        val position=SavedPosition(value.queueRevision,value.currentEntryId,value.playbackPositionMs,value.secondaryEntryId,value.secondaryPositionMs,value.presentation?.entryId,value.presentation?.secondary==true)
        val now=System.nanoTime()
        if(body!==savedBody||settingsText!=savedSettings) {
            val json=JsonObject(settings+body.json+mapOf("current" to (value.currentEntryId?.let(::JsonPrimitive)?:JsonNull),"position" to JsonPrimitive(value.playbackPositionMs),
                "secondary" to (value.secondaryEntryId?.let(::JsonPrimitive)?:JsonNull),"secondaryPosition" to JsonPrimitive(value.secondaryPositionMs),"presented" to (value.presentation?.entryId?.let(::JsonPrimitive)?:JsonNull),"presentedSecondary" to JsonPrimitive(value.presentation?.secondary==true)))
            pendingPosition.set(null)
            try{sessionWriter.submit(java.util.concurrent.Callable{repo.saveQueue(value.queueRevision,json)}).get(timeoutMs?:Long.MAX_VALUE,java.util.concurrent.TimeUnit.MILLISECONDS)}
            catch(error:java.util.concurrent.ExecutionException){throw error.cause?:error}
            catch(error:java.util.concurrent.TimeoutException){throw java.io.IOException("The session was not saved within ${timeoutMs} ms",error)}
            savedBody=body;savedSettings=settingsText;savedPosition=position;savedPositionNanos=now
            return
        }
        if(position==savedPosition||position.entryId==null)return
        if(!force&&position.entryId==savedPosition?.entryId&&now-savedPositionNanos<(sessionTiming.positionIntervalMs-sessionTiming.tickMs/2)*1_000_000)return
        savedPosition=position;savedPositionNanos=now
        if(pendingPosition.getAndSet(position)==null)sessionWriter.execute{
            val next=pendingPosition.getAndSet(null)?:return@execute
            try{repo.savePosition(next.revision,checkNotNull(next.entryId),next.positionMs,next.secondaryId,next.secondaryMs,next.presentedId,next.presentedSecondary)}
            catch(error:Exception){enqueue{if(snapshot.running)mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="The playing position could not be saved: ${error.message?.take(160)}")}}
        }
    }
    fun persistPlaybackSnapshot() {persist(snapshot)}
    internal fun restore(json:JsonObject) {
        val entries=json.getValue("queue").jsonArray.map{el->val obj=el.jsonObject;QueueEntry(obj.getValue("entry").jsonPrimitive.content,songFromSession(obj.getValue("song").jsonObject),obj["auto"]?.jsonPrimitive?.booleanOrNull?:false)}
        check(entries.map{it.queueId}.toSet().size==entries.size){"Duplicate saved queue identities"}
        val current=json["current"]?.jsonPrimitive?.contentOrNull
        val selected=entries.firstOrNull{it.queueId==current}?:entries.firstOrNull()
        val secondary=json["secondary"]?.jsonPrimitive?.contentOrNull
        val secondaryPosition=json["secondaryPosition"]?.jsonPrimitive?.long?:0
        // Old checkpoints did not name presentation. A progressed incoming deck was already heard.
        val presented=json["presented"]?.jsonPrimitive?.contentOrNull
            ?:secondary?.takeIf{secondaryPosition>0}
        val presentedSecondary=json["presentedSecondary"]?.jsonPrimitive?.boolean?:(presented!=null&&presented==secondary&&secondaryPosition>0)
        val presentation=presented?.let{id->entries.firstOrNull{it.queueId==id}?.takeIf{id==selected?.queueId||id==secondary}?.let{entry->
            AudioPresentation(id,if(presentedSecondary)secondaryPosition else json.getValue("position").jsonPrimitive.long,rateFor(entry.song),if(presentedSecondary)1 else 0,0,presentedSecondary)
        }}
        mutableState.value=snapshot.copy(presentation=presentation,queueEntries=entries,currentEntryId=selected?.queueId,currentTrack=selected?.song?:EmptyDesktopTrack,
            queueRevision=json.getValue("revision").jsonPrimitive.long,playbackPositionMs=json.getValue("position").jsonPrimitive.long,
            secondaryEntryId=json["secondary"]?.jsonPrimitive?.contentOrNull,secondaryPositionMs=json["secondaryPosition"]?.jsonPrimitive?.long?:0,
            volume=json.getValue("volume").jsonPrimitive.float,repeatMode=RepeatMode.valueOf(json.getValue("repeat").jsonPrimitive.content),
            isShuffle=json.getValue("shuffle").jsonPrimitive.boolean,shuffleSeed=json.getValue("seed").jsonPrimitive.long,
            unshuffledOrder=json["unshuffled"]?.jsonArray?.map{it.jsonPrimitive.content}?:entries.map{it.queueId},
            musicPlaybackRate=1f,musicPitchSemitones=0,episodePlaybackRate=json["episodeRate"]?.jsonPrimitive?.float?.let(::checkedPlaybackRate)?:1f,
            equalizerConfig=json["equalizer"]?.jsonObject?.let(::equalizerFromJson)?:migrateLegacyEqualizer(json.getValue("eq").jsonPrimitive.content),
            headphoneProfile=headphoneProfileFromJson(json["headphoneProfile"]),
            eqPreset=json.getValue("eq").jsonPrimitive.content,volumeBoost=json.getValue("boost").jsonPrimitive.boolean,boostPercent=json["boostPercent"]?.jsonPrimitive?.int?.let(::desktopBoostPercent)?:if(json.getValue("boost").jsonPrimitive.boolean)150 else 200,normalizationEnabled=json["normalize"]?.jsonPrimitive?.boolean?:false,
            unmeteredQuality=StreamQuality.entries.firstOrNull{it.key==json["unmeteredQuality"]?.jsonPrimitive?.content}?:snapshot.unmeteredQuality,
            meteredQuality=StreamQuality.entries.firstOrNull{it.key==json["meteredQuality"]?.jsonPrimitive?.content}?:snapshot.meteredQuality,
            dataSaver=json["dataSaver"]?.jsonPrimitive?.boolean?:false,
            cacheSizeBytes=json["cacheSizeBytes"]?.jsonPrimitive?.long?.takeIf{it in 64L*1024*1024..2L*1024*1024*1024}?:256L*1024*1024,
            livingBackdrop=json["livingBackdrop"]?.jsonPrimitive?.booleanOrNull?:snapshot.livingBackdrop,
            animatedCovers=json["animatedCovers"]?.jsonPrimitive?.booleanOrNull?:snapshot.animatedCovers,
            animatedCoversWifiOnly=json["animatedCoversWifiOnly"]?.jsonPrimitive?.booleanOrNull?:snapshot.animatedCoversWifiOnly,
            videoQuality=json["videoQuality"]?.jsonPrimitive?.contentOrNull?.let(::checkedVideoQuality)?:snapshot.videoQuality,
            outputDeviceId=runCatching{json["outputDeviceId"]?.jsonPrimitive?.contentOrNull?.let(::checkedOutputDeviceId)}.getOrNull(),
            skipAllSilence=json["skipAllSilence"]?.jsonPrimitive?.boolean?:false,
            skipEndSilence=json["skipEndSilence"]?.jsonPrimitive?.boolean?:false,
            crossfadeEnabled=json["crossfade"]?.jsonPrimitive?.boolean?:false,
            blendMode=com.musicglass.desktop.automix.BlendMode.entries.firstOrNull{it.wire==json["blendMode"]?.jsonPrimitive?.content}?:com.musicglass.desktop.automix.BlendMode.Crossfade,
            blendLengthMs=json["blendLengthMs"]?.jsonPrimitive?.intOrNull?.takeIf{it in 1000..12000}?:2000,
            searchSuggestionsEnabled=json["searchSuggestionsEnabled"]?.jsonPrimitive?.boolean?:true,
            encoreGoalHours=json["encoreGoalHours"]?.jsonPrimitive?.intOrNull?.coerceIn(0,168)?:0,
            recentSearches=json["recentSearches"]?.jsonObject?.entries?.take(20)?.associate{(scope,queries)->scope to queries.jsonArray.take(20).map{it.jsonPrimitive.content.take(200)}}?:emptyMap(),
            encoreSeen=json["encoreSeen"]?.jsonArray?.takeLast(256)?.mapNotNull{item->item.jsonPrimitive.content.takeIf{it.matches(Regex("(Day|Week|Month|Year|All):[0-9]{4}-[0-9]{2}-[0-9]{2}"))}}?.toSet()?:emptySet(),
            lyricsTranslation=json["lyricsTranslation"]?.jsonPrimitive?.booleanOrNull?:false,
            lyricsRomanMode=json["lyricsRomanMode"]?.jsonPrimitive?.content?.let{LyricsRomanMode.valueOf(it)}?:LyricsRomanMode.Original,
            sourceDescriptors=json["sources"]?.jsonArray?.map{sourceFromJson(it.jsonObject)}?.associateBy{it.storageKey()}?:emptyMap(),
            sleep=json["sleep"]?.jsonObject?.let{SleepPlan(SleepMode.valueOf(it.getValue("mode").jsonPrimitive.content),it.getValue("deadline").jsonPrimitive.long,it.getValue("left").jsonPrimitive.int,it.getValue("fade").jsonPrimitive.long).restored(System.currentTimeMillis())}?:SleepPlan(),
            libraryTracks=json["library"]?.jsonArray?.map{songFromSession(it.jsonObject)}?:emptyList(),isPlaying=false)
        queueOrder.loaded(snapshot.isShuffle,snapshot.unshuffledOrder)
        moveClockToSnapshot()
    }
    override fun close() {
        if(backgroundService.isInitialized())backgroundService.value.close()
        sourceExecutor.shutdownNow()
        if(snapshot.running) {
            val done=java.util.concurrent.CompletableFuture<Unit>()
            executor.execute { synchronized(guard) { try { handle(DesktopCommand.Quit);done.complete(Unit) } catch(t:Exception){done.completeExceptionally(t)} } }
            done.get(20,java.util.concurrent.TimeUnit.SECONDS)
        }
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        com.musicglass.desktop.audio.DesktopSoundEffects.reset()
    }
}

/** Owner, 11 December 2026 (start-up time): the library's folders are checked for changes made while Riff was closed once start-up is over. */
internal const val LIBRARY_STARTUP_RECONCILE_DELAY_MS=20_000L
/** T7.2: the phone's EpisodeKeeper cadence - a checkpoint at most every 10 s while playing. */
/** At most four scan reports a second reach the snapshot (see scanStatusUpdates). */
internal const val SCAN_STATUS_EVERY_MS=250L
private const val EPISODE_CHECKPOINT_MS=10_000L
/** T7.2: an episode that has not reached 10 s leaves nothing to carry on with. */
private const val EPISODE_SAVE_FLOOR_MS=10_000L
/** T7.2: how many checkpoints the pages show at once (the phone keeps 500 in the database). */
private const val EPISODE_PROGRESS_KEPT=60

/** After start-up, how long before the restored song is looked up (the window's first seconds stay quiet). */
internal const val STARTUP_LOOK_AHEAD_DELAY_MS = 3_000L

private const val PREPARED_SONGS_KEPT = 64
/** K6: how long a song without a cover is not looked up again. */
private const val COVERLESS_RECHECK_MS = 5 * 60_000L
private const val PREPARED_SONG_AGAIN_MS = 10 * 60_000L

/** One request to change how a song's lyrics are timed or written; a newer one for the same lyrics replaces it. */
internal class LyricsTurn(val scope:String,val id:String,val document:String?)

/** Plays that make a song one the listener loved, and how many of those the Encore page shows. */
private const val ENCORE_LOVED_PLAYS=4
/** The artists listened to change slowly; a search asks for them again after this. */
private const val SEARCH_ARTISTS_KEPT_NANOS=10*60*1_000_000_000L
private const val ENCORE_LOVED_SHOWN=20
