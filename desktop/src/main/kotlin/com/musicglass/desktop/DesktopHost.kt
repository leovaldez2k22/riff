package com.musicglass.desktop

import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The desktop application boundary: the UI dispatches [DesktopCommand]s and reads [state]. One actor owns durable
 * desired state; only worker acknowledgements/anchors establish playback. PLAN.md Task 3.6: the actor is
 * [HostContext], and each command group has its own controller.
 */
internal class DesktopHost(
    val audioBridge: DesktopAudioBridge = DesktopAudioBridge(),
    directory: File = DesktopPaths.root,
    executor: java.util.concurrent.Executor = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "RiffController").apply { isDaemon = true } },
    initialState: HostSnapshot = HostSnapshot(),
    describeSource: (String, DurableAudioSource?) -> DurableAudioSource = { key, prior -> describeAudioSource(key, prior) },
    /**
     * PLAN.md Task 3.7: the audio lane. Every worker call runs here in order and none is dropped (it used to keep two
     * tasks and drop the oldest). A load, seek or patch that a newer one replaced skips itself by its ticket.
     */
    audioExecutor: java.util.concurrent.Executor = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "RiffAudioOperations").apply { isDaemon = true } },
    enableDataLayer: Boolean = true,
    catalogGateway: (suspend (DesktopCommand.BrowseProvider) -> DesktopCatalogPage)? = null,
    searchProvider: (suspend (String) -> List<SongItem>)? = null,
    sessionTiming: SessionTiming = SessionTiming(),
    lyricsLookup:LyricsLookup=DesktopLyricsLookup(),
    replayPeaks:ReplayPeaks?=null,
    scrobbleFactory:((File,com.musicglass.data.SqliteLibraryRepository)->DesktopScrobbling)?=null,
    accountRuntimeFactory:((File,AccountSessionCoordinator,kotlinx.coroutines.CoroutineScope)->DesktopAccountRuntime)?=null,
    accountMutationFactory:((MusicSessionLease)->AccountMutationClient)?=null,
    m4aBackend:M4aBackend?=null,
    blendLookup:(suspend(String)->ProviderHomeCard?)?=null,blendWaitMs:Long=30000,djDecoder:PcmDecoderFactory?=null,
    singModelFactory:((File)->SingInference)?=null,singDecoder:PcmDecoderFactory?=null,singSource:((SongItem)->SingInput?)?=null,singPollMs:Long=2000,
    /** Sing preparation runs at the lowest priority so it never competes with playback; host tests may raise it. */
    singWorkPriority:Int=Thread.MIN_PRIORITY,
    /** BOOT-02: the cold bootstrap's single `settings.json` read; [HostContext.loadSettings] consumes it once. */
    preloadedSettings:SettingsLoad?=null,
) : AutoCloseable,EncoreDataSource {
    private val context = HostContext(audioBridge, directory, executor, initialState, describeSource, audioExecutor, enableDataLayer, catalogGateway, searchProvider, sessionTiming,lyricsLookup,replayPeaks,scrobbleFactory,accountRuntimeFactory,accountMutationFactory,m4aBackend,blendLookup,blendWaitMs,djDecoder,singModelFactory,singDecoder,singSource,singPollMs,singWorkPriority,preloadedSettings)
    /** The same flow as the context's; `AsyncControllerContractTest` reaches it by reflection. */
    @Suppress("unused") private val mutableState: MutableStateFlow<HostSnapshot> = context.mutableState
    val state: StateFlow<HostSnapshot> = ProjectedStateFlow(context.state, HostSnapshot::asPresented)
    /** The real app: a device picked in Riff becomes Windows' default output (owner, 27 November 2026). */
    fun useWindowsDefaultOutput() { context.switchWindowsDefault = { WindowsDefaultOutput.set(it) } }
    val snapshot: HostSnapshot get() = context.snapshot.asPresented()
    /** PLAN.md Task 3.1: the playing position, apart from [state]. */
    val clock: StateFlow<PlaybackClock> = ProjectedStateFlow(context.clock, PlaybackClock::asPresented)
    /** PLAN.md Task 3.3: the catalog, rebuilt only when one of its source lists changes. */
    val catalog: StateFlow<DesktopCatalog> get() = context.catalog
    /** [snapshot] with the clock's position. */
    internal val liveSnapshot: HostSnapshot get() = context.liveSnapshot.asPresented()
    suspend fun songBackground(title:String,artist:String,lang:String)=context.backgroundService.value.find(title,artist,lang)
    /** Feature 47: how many different songs of [artist] were played. */
    suspend fun knownTitles(artist:String):Set<String> = context.knownTitles(artist)
    /** Feature 50: what the signed-in account played on every device, by day, as YouTube Music lists it. Nothing is kept. */
    suspend fun accountHistory():List<Pair<String,List<SongItem>>> {
        val lease=checkNotNull(context.musicSessions.lease()){"Connect a Music account first"}
        val page=context.providerPage(DesktopCommand.BrowseProvider("FEmusic_history",accountScope=lease.token.scope),lease)
        check(context.musicSessions.accepts(lease)){"The account changed"}
        fun songs(cards:List<ProviderHomeCard>)=cards.filter{it.videoId!=null}.map{it.song()}
        return page.sections.map{it.title to songs(it.cards)}.filter{it.second.isNotEmpty()}.ifEmpty{songs(page.cards).takeIf{it.isNotEmpty()}?.let{listOf("Recent" to it)}.orEmpty()}
    }
    /** Features 26 and 38: what YouTube Music's own page adds to "About this song". Asked only when that is open. */
    suspend fun songAbout(track:SongItem):SongAbout=context.songAbout(track)
    /** Feature 33: a whole podcast show; feature 22: a live station's listeners now. */
    val podcastShelf:PodcastShelf get()=context.podcastShelf
    val worldRadio:WorldRadio get()=context.worldRadio
    internal val sing get()=context.sing
    internal val playlistLinks get()=context.playlistLinks
    /** Tests answer for YouTube Music's list of videos here. */
    internal val songVersions get()=context.songVersions
    internal var musicVideoSearch get()=context.musicVideoSearch;set(value){context.musicVideoSearch=value}
    /** 0.51.0: the user's own Jellyfin server. */
    internal val jellyfin:JellyfinHost get()=context.jellyfin
    /** Feature 56: what MusicBrainz knows of the song's relations; empty when it knows none or did not answer. */
    suspend fun songFamily(song:SongItem):SongFamily = if(song.isLive||song.isEpisode)SongFamily() else
        try{context.songFamilies.value.find(song.title,song.artist,song.durationMs)}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){SongFamily()}
    /** The same song on YouTube Music, or null when it has none that matches. */
    suspend fun familySong(wanted:FamilySong):SongItem? =
        familyMatch(wanted,(context.searchProvider?.invoke("${wanted.title} ${wanted.artist}")?:context.publicCatalogProvider.value.searchResults("${wanted.title} ${wanted.artist}").tracks))
    /** Feature 59: the pages of an album's sleeve; empty when none are known or the lookup failed. */
    suspend fun albumBooklet(title:String,artist:String,tracks:Int):List<SleevePage> =
        try{context.albumBooklets.value.find(title,artist,tracks)}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){emptyList()}
    suspend fun stationNow(videoId:String):StationNow?=context.stationNow(videoId)
    suspend fun lookupLyricsForPhone(track: SongItem): LyricsDocument? = context.lookupLyricsForPhone(track)
    val clockAnchor get() = context.clockAnchor
    override val genreLookupState: StateFlow<GenreLookupState> get() = context.genreLookupState
    val artworkRepository get() = context.artworkRepository
    /**
     * Owner, 11 December 2026 (an artist's album preview listed no songs): one album's page from YouTube, signed out,
     * for the artist page's record preview. Not shown as a page and not cached; [RecordDetails] keeps it.
     */
    suspend fun loadRecordPage(albumId: String): Result<DesktopCatalogPage> = runCatching {
        val request = DesktopCommand.BrowseProvider(albumId)
        context.catalogGateway?.invoke(request) ?: context.publicCatalogProvider.value.catalog(albumId)
    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    /** Owner, 9 December 2026: pictures are looked up signed out, as SABR serves them without an account. */
    internal fun videoProvider(): DesktopProvider = context.publicCatalogProvider.value
    val collectionPages:CollectionPageSource? get()=context.library?.let(::SqliteCollectionPages)
    val libraryPages:LibraryPageSource? get()=context.library?.let { data -> SqliteLibraryPages(data) }
    val moodPhotos:DailyMoodPhotos? get()=if(context.enableDataLayer)context.moodPhotos else null
    val accounts: AccountSessionCoordinator get() = context.accounts
    internal val wifiSync: com.musicglass.desktop.sync.DesktopWifiSyncController get() = context.wifiSync
    fun checkMusicSessionOnReturn() {
        context.accountRuntime.checkSession(accounts.token.value)
    }
    /** The window is back in focus: stale feeds (Home, Podcasts, Radio, Library, Charts/Explore) refresh in place. */
    fun refreshHomeOnReturn(nowMs: Long = System.currentTimeMillis()) {
        context.enqueue {
            context.homeFeed.returned(nowMs)
            context.publicFeeds.returned(nowMs)
            context.providerLibrary.returned(nowMs)
            with(context.providerCommands) { context.returnedCatalog(nowMs) }
            if (context.snapshot.currentRoute == WorkspaceRoute.Home) context.encoreMixes.load()
        }
    }
    val isAuthenticationConfigured get() = context.isAuthenticationConfigured
    internal val sessionRepository: DesktopSessionRepository? get() = context.sessionRepository
    /** Saved-state reads since start, for the tests. */
    internal val savedLookups: java.util.concurrent.atomic.AtomicLong get() = context.savedLookups

    override val selectionHistoryAvailable get()=context.library!=null
    override suspend fun selectionHistory(offset:Long):HistorySelectionPage {
        val scopes=listOf("local",context.accounts.token.value.scope).distinct()
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
            val data=context.library?:return@withContext HistorySelectionPage(emptyList(),false)
            val rows=data.history.recentOccurrences(scopes,offset,501)
            HistorySelectionPage(rows.take(500).map{HistorySelectionRow(it.scope+":"+it.occurrence,data.song(it.track),it.startedMs)},rows.size>500)
        }
    }
    override suspend fun scopedHistory(scope:String,offset:Long,limit:Int,query:String):ScopedHistoryPage {
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
            val data=context.library?:return@withContext ScopedHistoryPage(emptyList(),false,0,emptyMap())
            val bounded = limit.coerceIn(1, 500)
            val rows=data.history.recentOccurrences(listOf(scope),offset,bounded+1,query)
            val totalPlays=(if(query.isBlank())data.history.totals(listOf(scope),0L).plays else data.history.countOccurrences(scope,query)).toInt()
            val oldest=rows.take(bounded).lastOrNull()?.let{java.time.Instant.ofEpochMilli(it.startedMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate()}
            val fromDay=listOfNotNull(java.time.LocalDate.now().minusDays(13),oldest).min().toString()
            val daily=data.history.dailyTotals(scope,fromDay)
            ScopedHistoryPage(
                rows=rows.take(bounded).map{HistorySelectionRow(it.scope+":"+it.occurrence,data.song(it.track),it.startedMs)},
                hasMore=rows.size>bounded,
                totalPlays=totalPlays,
                dailyTotalsMs=daily,
            )
        }
    }
    override suspend fun encoreGenreFacts(names: List<String>): Map<String, List<String>> = context.encoreGenreFacts(names)
    override suspend fun encoreHistory(kind: String, key: String): com.musicglass.data.encore.EncoreHistory? = context.encoreHistory(kind, key)
    override suspend fun encoreArtistPhoto(artist:com.musicglass.data.encore.EncoreItem):String?=context.encoreArtistPhoto(artist)
    /** Feature 28: the command box's songs of this PC, and YouTube Music's suggestions when the listener allows those. */
    internal suspend fun topArtists(): List<String> = try { context.topArtists() } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel } catch (_: Exception) { emptyList() }
    internal suspend fun quickSongs(words: String): List<SongItem> = context.quickSongs(words)
    internal suspend fun quickOnline(words: String): SearchSuggestions = context.quickOnline(words)
    override suspend fun encoreForgotten() = context.encoreForgotten()
    override suspend fun encoreDay(day: java.time.LocalDate) = context.encoreDay(day)
    override suspend fun encoreTrack(id: String): SongItem? = context.encoreTrack(id)
    override fun observeEncore(period: com.musicglass.data.encore.EncorePeriod): Flow<com.musicglass.data.encore.EncoreSummary?> = context.observeEncore(period)

    /** N14: the lyrics already kept for [track], for the start of a clip; nothing is fetched. */
    suspend fun keptLyrics(track: SongItem): LyricsDocument? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching { context.lyricsRepository?.cached(track)?.document }.getOrNull()
    }
    /** Settings > Storage: the lyrics kept for streamed songs. */
    internal fun cachedLyricsBytes(): Long = runCatching { context.lyricsRepository?.cachedBytes() }.getOrNull() ?: 0L
    internal fun clearCachedLyrics() { runCatching { context.lyricsRepository?.clearCached() } }
    /** Instant SQLite lookup of local/scoped playlists already containing [track]. */
    suspend fun playlistsContainingTrack(track: SongItem): Set<String> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val data = context.library ?: return@withContext emptySet()
        if (track.id.isBlank()) return@withContext emptySet()
        val scopes = buildList {
            add(com.musicglass.data.Scopes.LOCAL)
            add(com.musicglass.data.Scopes.GUEST)
            if (track.scope.isNotBlank()) add(track.scope)
        }.distinct()
        runCatching { data.playlists.playlistsContaining(scopes, track.id) }.getOrDefault(emptySet())
    }

    fun dispatch(command: DesktopCommand): HostSnapshot = context.dispatch(command).asPresented()
    /** A song the pointer rests on: looked up ahead. */
    fun prepareSong(song: SongItem) { context.enqueue { context.prepareSong(song) } }
    fun awaitIdle(): java.util.concurrent.CompletableFuture<HostSnapshot> = context.awaitIdle().thenApply(HostSnapshot::asPresented)
    /** Tests whose audio lane is held: the actor has run what was queued, worker calls may still be out. */
    internal fun awaitActor(): java.util.concurrent.CompletableFuture<HostSnapshot> = context.awaitActor().thenApply(HostSnapshot::asPresented)
    internal fun skipUnavailableEntry(entryId: String?): Boolean = context.skipUnavailableEntry(entryId)
    fun persistPlaybackSnapshot() = context.persistPlaybackSnapshot()
    override fun close() = context.close()
}
