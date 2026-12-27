package com.musicglass.personal

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.*
import java.util.UUID

/** Background playback for real provider streams and on-device audio. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class, androidx.media3.common.util.ExperimentalApi::class])
class MusicPlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    /** The player Riff drives. The session is given [sessionPlayer], which shows a recovering song as waiting, not failed (Q18-020). */
    private var mainPlayer: ExoPlayer? = null
    private var sessionPlayer: WaitingSessionPlayer? = null
    private val audio by lazy {AudioTransitionCoordinator(this,serviceScope,runtime,events) {mainPlayer}}
    private val events by lazy { PlaybackEventLog(this) }
    private val runtime by lazy {AppContainer.get(this).runtime}
    // The handler is a net, not the fix: a failure that reaches it ends only the coroutine that threw, never the
    // process. Each write that can fail still handles its own failure where it happens.
    private val serviceScope by lazy {CoroutineScope(SupervisorJob()+runtime.dispatchers.main+
        CoroutineExceptionHandler {_,e->runCatching {events.append("service_coroutine_failed type=${e::class.simpleName}")}})}
    @OptIn(ExperimentalCoroutinesApi::class)
    private val queueDecoder by lazy {runtime.dispatchers.io.limitedParallelism(1)}
    private val provider by lazy { YouTubeMusicProvider.shared(this) }
    private val sleepTimer by lazy {SleepTimerController(serviceScope,runtime.clocks::monotonicMillis,wait=runtime.wait,pause={mainPlayer?.pause()},publish={deadline->sleepDeadlineMs=deadline;publishState()},readVolume={mainPlayer?.volume?:1f},writeVolume={mainPlayer?.volume=it},persist=::persistSleepDeadline,fadeMs={sleepFadeMs(this)})}
    /** Feature 18: a timer counted in songs ("End of this song", "After 3 songs", "End of queue"). */
    private val sleepSongs=SleepSongs()
    /** Feature 15: songs and episodes keep their own speed. */
    private val speeds by lazy {PlaybackSpeeds(this)}
    /** Feature 16: decoder, dropouts and the network estimate for the stats for nerds panel. */
    private val nerdStats=Edition.createStats()
    /** Feature 23: Like and Shuffle on the notification and lock screen; sent again only when they change. */
    private var mediaButtonState:MediaButtonState?=null
    private val buttonVideoId=androidx.compose.runtime.mutableStateOf("")
    private fun refreshMediaButtons() {
        val player=mainPlayer?:return
        val id=player.currentMediaItem?.mediaId?.takeIf {it.startsWith("yt:")}?.removePrefix("yt:").orEmpty()
        buttonVideoId.value=id
        val state=MediaButtonState(likeable=id.isNotEmpty() && provider.signedIn && !isLive(player.currentMediaItem),
            liked=provider.songLikes[id]==true,shuffle=player.shuffleModeEnabled,episode=isEpisode(player.currentMediaItem))
        if(state==mediaButtonState) return
        mediaButtonState=state
        session?.setMediaButtonPreferences(mediaButtons(state))
    }
    private fun isLive(item:MediaItem?)=item?.mediaMetadata?.extras?.getBoolean("live")==true
    /** The home widgets show what the lock screen's buttons show: whether the song is liked, and shuffle. */
    private fun publishWidgets(player:Player,seeked:Boolean=false)=RiffWidgets.publish(this,player,mediaButtonState?.takeIf {it.likeable}?.liked,seeked)
    /** Moves the widgets' progress on while playing with the screen on; stopped when playing stops. */
    private var widgetTicker:kotlinx.coroutines.Job?=null
    private fun tickWidgets(player:Player) {
        if(!player.isPlaying) {widgetTicker?.cancel();widgetTicker=null;return}
        if(widgetTicker!=null) return
        val power=getSystemService(android.os.PowerManager::class.java)
        widgetTicker=serviceScope.launch {while(true) {delay(WIDGET_TICK_MS);if(power.isInteractive) RiffWidgets.tick(this@MusicPlaybackService,player)}}
    }
    private fun pressMediaButton(player:Player,action:String):Int {
        if(episodeSkip(player,action)) return SessionResult.RESULT_SUCCESS
        if(action==TOGGLE_SHUFFLE) {player.shuffleModeEnabled=!player.shuffleModeEnabled;return SessionResult.RESULT_SUCCESS}
        val id=buttonVideoId.value
        if(id.isEmpty() || !provider.signedIn) return SessionError.ERROR_NOT_SUPPORTED
        val liked=provider.songLikes[id]==true
        serviceScope.launch {
            provider.setSongLike(id,!liked).onFailure {events.append("media_button_like_failed")}
            refreshMediaButtons()
        }
        return SessionResult.RESULT_SUCCESS
    }
    private fun isMusic(item:MediaItem?)=item?.mediaMetadata?.extras?.getBoolean("music",true)!=false
    /** Points the timer's deadline at the end of the last counted song, so the fade leads up to it. */
    private fun rearmSleepSong() {
        val player=mainPlayer?:return
        if(!sleepSongs.onLastSong) return
        if(!player.isPlaying) { if(sleepDeadlineMs>0) sleepTimer.close(); return }
        if(player.duration<=0) return
        val deadline=sleepSongDeadline(runtime.clocks.monotonicMillis(),player.duration,player.currentPosition,player.playbackParameters.speed)
        if(kotlin.math.abs(deadline-sleepDeadlineMs)>1_000) sleepTimer.arm(deadline)
    }
    private fun bootCount()=android.provider.Settings.Global.getInt(contentResolver,android.provider.Settings.Global.BOOT_COUNT,-1)
    private fun persistSleepDeadline(deadline:Long) {
        val edit=snapshotPrefs.edit()
        if(deadline>0) edit.putLong("sleep_deadline",deadline).putInt("sleep_boot",bootCount()) else edit.remove("sleep_deadline").remove("sleep_boot")
        edit.apply()
    }
    /** W6: a timer set before the process was killed keeps its original deadline. */
    private fun restoreSleepTimerAfterRestart() {
        val saved=snapshotPrefs.getLong("sleep_deadline",0)
        when(val restore=restoreSleepTimer(saved,snapshotPrefs.getInt("sleep_boot",-1),android.os.SystemClock.elapsedRealtime(),bootCount())) {
            is SleepRestore.Rearm -> {sleepTimer.arm(restore.deadline);events.append("sleep_timer_restored")}
            SleepRestore.Expired -> {persistSleepDeadline(0);events.append("sleep_timer_expired_while_stopped")}
            SleepRestore.None -> if(saved>0) persistSleepDeadline(0)
        }
    }
    private var recoverySignal = RecoverySignal(); private var streamAwake: StreamAwake? = null
    private val sabrHttp by lazy { SabrServers.says = events::append; SabrServers.client() }
    private val offline by lazy {OfflineMusicStore.get(this)}
    private var listeningId=""
    /** Feature 12: listened time per play for Encore, serialized off the main thread (M3 H15). */
    private val encore=EncoreListening({s,e,ms->EncoreWriter.post {history.addListened(s,e,ms)}},
        {s,e,how->EncoreWriter.post {history.markEnded(s,e,how);EncoreWidgets.refresh(this@MusicPlaybackService)}})
    private var lastListenTick=android.os.SystemClock.elapsedRealtime()
    /** Cache reduction stage 0: a song's cache entries are heard once a play of it counts as listened. */
    private val cacheHeard=CacheHeard {s,id->serviceScope.launch(Dispatchers.IO) {runCatching {MusicDiskCache.markHeard(this@MusicPlaybackService,s,id)}}}
    private val cacheSkips=CacheSkips {s,id->cleanCacheLater(this,"skip") {CacheRules.skipped(it,s,id)}}
    private val snapshotPrefs by lazy {getSharedPreferences("last_playback",MODE_PRIVATE)}
    private var taskRemoved=false; private var saveJob: Job?=null; private var episodes:EpisodeKeeper?=null
    private val persistence:PlaybackPersistence by lazy {AppContainer.get(this).let {process->PlaybackPersistence(process.snapshots,{process.stateReady},{offline.currentScope},{queue.radioSeed},events={events.append(it)},radioMix={queue.radioMix})}}
    private val history by lazy {AppContainer.get(this).history}
    private val plays=LogicalPlays()
    /** Feature 2: plays sent to ListenBrainz and Last.fm, when connected. */
    private val scrobbler by lazy {Scrobbler(ScrobbleSettings.get(this),ScrobbleOutbox.get(this),serviceScope,{historyEnabled(this)},{events.append(it)})}
    private val sessions by lazy {AppContainer.get(this).sessions}
    private var sessionRegistration:AutoCloseable?=null
    // Q06: commands are ticketed on arrival and applied one at a time, in that order.
    private val order=PlaybackCommandOrder()
    private val commands by lazy {OrderedCommands(serviceScope,order,SessionResult(SessionError.INFO_CANCELLED),SessionResult(SessionError.ERROR_UNKNOWN))}
    private val internalChange=InternalChange()
    /** Feature 19: null on a phone without Google Play services, where Riff plays only on the phone. */
    private var cast: CastSync? = null
    private var castPlayer: Player? = null

    /**
     * The session's player: [shown] alone, or, where Cast works, Media3's player that moves between [shown] and a
     * speaker. Riff's queue stays on [local] either way.
     */
    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    private fun castable(shown: Player, local: ExoPlayer): Player = try {
        // Android 11 (6 Nov): old Play services throw when Media3 builds the CastContext on a background thread, outside
        // this catch, and the process dies; built here on the main thread first, Media3 finds it ready. 12+ is unchanged.
        if (android.os.Build.VERSION.SDK_INT < 31) runCatching { com.google.android.gms.cast.framework.CastContext.getSharedInstance(this) }
        androidx.media3.cast.Cast.getSingletonInstance(this).initialize()
        val sync = CastSync(serviceScope, {mainPlayer}, {item->providerOf(this,provider,item).resolve(item.mediaId.removePrefix("yt:")).getOrNull()}, events::append) {item->
            android.widget.Toast.makeText(this, getString(R.string.cast_song_refused, item.mediaMetadata.title ?: ""), android.widget.Toast.LENGTH_SHORT).show()
        }
        val remote = androidx.media3.cast.RemoteCastPlayer.Builder(this).setMediaItemConverter(RiffCastConverter).build()
        sync.remote = remote
        local.addListener(sync.localListener)
        cast = sync
        androidx.media3.cast.CastPlayer.Builder(this).setLocalPlayer(shown).setRemotePlayer(remote).setTransferCallback(sync).build().also { castPlayer = it }
    } catch (e: RuntimeException) {
        events.append("cast_unavailable type=${e.javaClass.simpleName}")
        shown
    }
    private inline fun <T> internally(block:()->T):T=internalChange.run(block)
    private val queue:QueueCoordinator by lazy {QueueCoordinator(this,serviceScope,provider,sessions,offline,events,order,audio,{persistence},internalChange,{mainPlayer}) {recovery.clear()}}
    private val faults:PlaybackFaults by lazy {PlaybackFaults(serviceScope,runtime,provider,offline,events,queue)}
    private val sources:PlaybackSources by lazy {PlaybackSources(this,serviceScope,provider,offline,events,audio,queue,sabrHttp,::publishState,{runtime.networkConditions().validated})}
    private var sleepDeadlineMs=0L
    private var publishedState=""
    /** Feature 14: the library Android Auto browses. */
    /** Set once the car first browses; an account switch clears its folders. */
    private var carLibrary:CarLibrary?=null
    private val car by lazy {CarBrowse(serviceScope,CarLibrary(ServiceCarSource(this) {runtime.networkConditions().validated},runtime.clocks::monotonicMillis).also {carLibrary=it})}
    /** Queue revision, owner and what is being done for the selected entry, for every controller. Main thread. */
    private fun publishState() {
        val media=session?:return;val player=mainPlayer?:return
        val entry=player.currentMediaItem?.entryId().orEmpty().takeIf(sources::isResolving).orEmpty()
        val signal=recoverySignal
        val owner=persistence.owner
        val key="$sleepDeadlineMs|${sleepSongs.songsLeft}|${order.queueRevision}|$owner|$entry|$signal"
        if(key==publishedState) return
        publishedState=key
        media.setSessionExtras(Bundle().apply {putLong("sleepDeadlineMs",sleepDeadlineMs);putInt("sleepSongsLeft",sleepSongs.songsLeft);putLong("queueRevision",order.queueRevision)
            putString("queueOwner",owner);putString("resolving",entry);putString("recovery",signal.recovery?.wire.orEmpty())
            putString("failure",signal.failure?.name.orEmpty());putBoolean("recoveryHeld",signal.held)})
        sessionPlayer?.refresh()
    }
    /**
     * A command that changes the queue. [prepare] may read files off the main thread; [apply] then
     * runs on the main thread, after every command that arrived earlier. A request that a later one
     * has replaced is answered as cancelled without touching the queue.
     */
    private fun <P> queueCommand(replaces:Boolean,onSuperseded:()->Unit={},prepare:suspend ()->P,apply:(PlaybackCommandOrder.Ticket,P)->SessionResult):ListenableFuture<SessionResult> {
        val result=com.google.common.util.concurrent.SettableFuture.create<SessionResult>()
        commands.submit(replaces,{onSuperseded();events.append("command_superseded")},prepare,{ticket,prepared->internally {apply(ticket,prepared)}}) {result.set(it)}
        return result
    }
    override fun onCreate() {
        super.onCreate()
        events.append("service_create")
        StartupDiagnostics.point(StartupDiagnostics.Stage.ServiceCreate, StartupDiagnostics.Kind.Source)
        serviceScope.launch(Dispatchers.IO) {logNewProcessExits(this@MusicPlaybackService,events)}
        // 4.4: long SABR songs spill here; what an earlier process left is never read again.
        java.io.File(cacheDir,"sabr-spool").let {dir->serviceScope.launch(Dispatchers.IO) {dir.listFiles()?.forEach {it.delete()};SabrAcquisitions.spillDir=dir}}
        runCatching {
            val callback=object:android.net.ConnectivityManager.NetworkCallback() {
                private fun changed() {serviceScope.launch {recovery.connectivityChanged()}}
                override fun onAvailable(network:android.net.Network)=changed()
                override fun onLost(network:android.net.Network)=changed()
                override fun onCapabilitiesChanged(network:android.net.Network,capabilities:android.net.NetworkCapabilities)=changed()
            }
            getSystemService(android.net.ConnectivityManager::class.java).registerDefaultNetworkCallback(callback)
            networkCallback=callback
        }
        serviceScope.launch(Dispatchers.IO) {runCatching {offline.indexArtwork(offline.currentScope)}}
        // Q18-057: downloads stored with too few seek points are stored again once, after start-up has settled.
        serviceScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(30_000)
            suspendCatching {DownloadRepack.repackAll(offline,offline.currentScope,inQueue={id->withContext(Dispatchers.Main) {
                mainPlayer?.let {p->(0 until p.mediaItemCount).any {p.getMediaItemAt(it).mediaId.removePrefix("yt:")==id}}?:false}},events=events)}
        }
        persistence.start()
        // The provider is made here, not inside the snapshot below: making it writes state, which a read-only snapshot
        // refuses. That happened when a car or a test started the service before the app had made the provider.
        val likes=provider
        serviceScope.launch {androidx.compose.runtime.snapshotFlow {likes.songLikes[buttonVideoId.value]}.collect {refreshMediaButtons();mainPlayer?.let {publishWidgets(it)}}}
        val mediaFactory = sources
        audio.start()
        val renderers = audio.renderers()
        audio.createCrossfade(mediaFactory, sleepActive = { (session?.sessionExtras?.getLong("sleepDeadlineMs") ?: 0L) > 0L },
            tailItem=queue::tailItem,tailReleased=queue::tailReleased)
        // Crossfade synchronization requires frequent decoder-position updates.
        val player = ExoPlayer.Builder(this, renderers).setMediaSourceFactory(mediaFactory).setLoadControl(riffWholeSongLoadControl(this))
            .setMaxSeekToPreviousPositionMs(PREVIOUS_RESTARTS_AFTER_MS)
            .experimentalSetDynamicSchedulingEnabled(false)
            .build().apply {
            // The flag on, in list order: QueueOrder shuffles the list itself, once.
            setShuffleOrder(androidx.media3.exoplayer.source.ShuffleOrder.UnshuffledShuffleOrder(0))
            setWakeMode(C.WAKE_MODE_LOCAL); streamAwake = StreamAwake.of(this@MusicPlaybackService).also(::addListener)
            setAudioAttributes(AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .setUsage(C.USAGE_MEDIA).build(), true)
            // Decoded PCM is required for amplification, including at unity gain.
            trackSelectionParameters = soundOnly(trackSelectionParameters)
            PlaybackModes.loadDefaultQuality(this@MusicPlaybackService)
            PictureSwitch(serviceScope, this, this@MusicPlaybackService, queue::reloadPicture)
            setHandleAudioBecomingNoisy(true)
            nerdStats?.let { addAnalyticsListener(it.listener) }
            setVideoFrameMetadataListener(RoundPictures.frames)
            addAnalyticsListener(StartupAudioListener())
            audio.attach(this)
            routeWatch = RouteWatch(this@MusicPlaybackService, this, events) { (castPlayer ?: this@apply).deviceInfo.playbackType == androidx.media3.common.DeviceInfo.PLAYBACK_TYPE_LOCAL }
            repeatMode = Player.REPEAT_MODE_OFF
            addListener(object : Player.Listener {
                override fun onAudioSessionIdChanged(audioSessionId: Int) = audio.audioSessionChanged(audioSessionId)
                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = queue.queueOrder.shuffleChanged(this@apply,shuffleModeEnabled)
                override fun onEvents(player: Player,events: Player.Events) {refreshMediaButtons();audio.update();publishState()
                    // A blend's volume steps (and loading or track-list updates) change nothing that is saved, shown on a
                    // widget or looked up ahead (3.1.1); the five-second checkpoint still runs.
                    if(onlyIncidental(events)) return
                    persistence.save(player);publishWidgets(player,events.contains(Player.EVENT_POSITION_DISCONTINUITY));tickWidgets(player);sources.lookUpNext(player);sources.longSongs.follow(player)
                    if(events.contains(Player.EVENT_POSITION_DISCONTINUITY) && sleepSongs.onLastSong) rearmSleepSong()
        // Entries that left the queue give back their streams now (4.2); the log gets the counts when any went.
        if(events.contains(Player.EVENT_TIMELINE_CHANGED) && queue.trim(player)>0) queue.heldCounts().let {(copies,sabr,headers)->this@MusicPlaybackService.events.append("stream_resources copies=$copies sabr=$sabr headers=$headers")}}
                override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                    CacheProtection.hold("player",playerSongs(this@apply) {queue.trackFromItem(it).videoId})
                    if(reason==Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) order.edited()
                }
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    StartupDiagnostics.state(StartupDiagnostics.Stage.ServiceState, this@apply)
                    events.append("play_when_ready=$playWhenReady reason=$reason")
                    // The app, the notification, a headset or a widget: all arrive as a user request.
                    if(reason==Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST && !internalChange.active) order.userIntent(playWhenReady)
                    // A pause holds recovery whatever caused it; play after that starts it again.
                    if(!internalChange.active) recovery.intentChanged(playWhenReady)
                    routeWatch?.playWhenReadyChanged(playWhenReady,reason)
                    if(playWhenReady) {queue.passNeverPlay(this@apply);queue.replenish(this@apply)}
                }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    events.append("playback_state=$playbackState")
                    offline.playbackBusy=playbackState==Player.STATE_BUFFERING || this@apply.isPlaying
                    if(playbackState==Player.STATE_READY) {queue.replenish(this@apply);this@apply.currentMediaItem?.entryId()?.let(recovery::ready)}
                    if(playbackState==Player.STATE_ENDED) {plays.completed();encore.ended(EncoreEnded.FINISHED);scrobbler.restart()
                        if(sleepSongs.active) {sleepSongs.cancel();sleepTimer.close()}}
                }
                override fun onIsPlayingChanged(isPlaying:Boolean) {offline.playbackBusy=isPlaying || this@apply.playbackState==Player.STATE_BUFFERING;lastListenTick=android.os.SystemClock.elapsedRealtime();if(sleepSongs.onLastSong) rearmSleepSong()}
                override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
                    // Feature 15: the speed asked for is remembered for this kind of item. The crossfade's own small
                    // corrections are made on its tail player, never here.
                    if(!PlaybackModes.watches(this@apply.currentMediaItem)) speeds.remember(isMusic(this@apply.currentMediaItem),playbackParameters.speed)
                    // Feature 23: pitch is Riff+'s, for songs; anything else asking for it gets its own pitch back.
                    val music=isMusic(this@apply.currentMediaItem) && !this@apply.isCurrentMediaItemLive
                    if(playbackParameters.pitch!=1f && (!Edition.plus || !music)) this@apply.playbackParameters=androidx.media3.common.PlaybackParameters(playbackParameters.speed,1f)
                    else speeds.rememberPitch(music,playbackParameters.pitch)
                }
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    CacheProtection.hold("player",playerSongs(this@apply) {queue.trackFromItem(it).videoId})
                    sources.selected(mediaItem?.entryId())
                    val wanted=if(PlaybackModes.watches(mediaItem)) PlaybackModes.watchSpeed else speeds.forKind(isMusic(mediaItem))
                    val pitch=speeds.pitchFor(isMusic(mediaItem))
                    if(kotlin.math.abs(this@apply.playbackParameters.speed-wanted)>.001f || kotlin.math.abs(this@apply.playbackParameters.pitch-pitch)>.0001f)
                        this@apply.playbackParameters=androidx.media3.common.PlaybackParameters(wanted,pitch)
                    if(reason!=Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED || mediaItem!==queue.replacement) {
                        val ended=encoreEndedBy(reason,reason==Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && audio.consumeAutoAdvance(this@apply.currentMediaItemIndex,mediaItem?.mediaId))
                        encore.ended(ended)
                        cacheSkips.moved(offline.currentScope,mediaItem?.takeIf {it.mediaId.startsWith("yt:")}?.let {queue.trackFromItem(it).videoId},ended)
                        if(sleepSongs.active) {
                            if(ended==EncoreEnded.FINISHED && sleepSongs.finishedOne()) {audio.cancelBlend();this@apply.pause();sleepTimer.close();events.append("sleep_timer_songs_done")}
                            else {publishState();serviceScope.launch {rearmSleepSong()}}
                        }
                        listeningId="";plays.started();scrobbler.restart();lastListenTick=android.os.SystemClock.elapsedRealtime()
                        queue.replacement=null
                    }
                    // Recovery for an entry the user has left is obsolete; its own replacement keeps the entry.
                    recovery.entryChanged(mediaItem?.entryId())
                    if(mediaItem == null) queue.reset() else {queue.passNeverPlay(this@apply);queue.replenish(this@apply)}
                }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    val causes = generateSequence(error as Throwable?) { it.cause }
                        .take(5).joinToString(">") { it.javaClass.simpleName }
                    events.append("player_error=${error.errorCodeName} causes=$causes")
                    this@apply.currentMediaItem?.mediaId?.takeIf {it.startsWith("yt:")}?.removePrefix("yt:")?.let(providerOf(this@MusicPlaybackService,provider,this@apply.currentMediaItem)::invalidateStream)
                    generateSequence(error as Throwable?) {it.cause}.filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.let {failure ->
                        val uri=failure.dataSpec.uri
                        events.append("http_rejected code=${failure.responseCode} host=${hostClass(uri.host)} kind=${if(uri.path?.contains(".m3u8")==true) "manifest" else "segment"} at_kb=${failure.dataSpec.position/1024}")
                        // 20 Nov: a fresh address from a refused client is refused too, so the client is ([ProviderStreamResolver.refuseClient]).
                        if(failure.responseCode==403) this@apply.currentMediaItem?.let(queue::streamFor)?.takeIf {it.sabrBootstrap==null}?.profileId?.let(providerOf(this@MusicPlaybackService,provider,this@apply.currentMediaItem)::refuseClient)
                    }
                    // Every retry is decided in one place (Q07).
                    this@apply.currentMediaItem?.let {item->recovery.failed(item.entryId(),faults.of(item,error.errorCodeName,error))}
                }
            })
        }
        val sessionActivity = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        mainPlayer = player; AppContainer.get(this).let {c->serviceScope.launch {c.followEpisodePlaces()};episodes=EpisodeKeeper(serviceScope,player,c.episodePlaces,{offline.currentScope},{historyEnabled(this)},runtime.clocks::wallTimeMillis,{id,at->withContext(Dispatchers.IO) {runCatching {Edition.placeBeside(this@MusicPlaybackService,offline.currentScope,id,at)}.getOrNull()}},EncoreWriter::post)}
        liveLocalAudioPositionMs = { player.currentPosition.coerceAtLeast(0L) }
        provider.onAppReturn = {mainPlayer?.let(sources::readySelected)}
        val shown = WaitingSessionPlayer(player) { recovery.masksError }.also {
            sessionPlayer = it
            it.onPlay = { retryPlayback(player) }
        }
        session = MediaLibrarySession.Builder(this, castable(shown, player), object : MediaLibrarySession.Callback {
            override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                // Another app: transport and reading, not rewriting the queue, and none of the app's own commands.
                if (!isOwnController(controller.packageName, controller.uid, packageName, android.os.Process.myUid())) {
                    // Feature 14: Android Auto may browse, and play what it chose from the library (onSetMediaItems decides what).
                    val browses=mayBrowse(session,controller)
                    val accepted=MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailablePlayerCommands(if(browses) MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS else foreignPlayerCommands())
                    // Feature 23: the lock screen and the car may press Like and Shuffle.
                    val commands=if(browses) MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS else MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    accepted.setAvailableSessionCommands(commands.buildUpon().apply {
                        if(mayPressMediaButtons(session,controller,own=false)) mediaButtonCommands.forEach {add(SessionCommand(it,Bundle.EMPTY))}}.build())
                    return accepted.build()
                }
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                        .buildUpon().add(SessionCommand(PLAY_PROVIDER_STREAM, Bundle.EMPTY))
                        .add(SessionCommand(PLAY_LOCAL_AUDIO, Bundle.EMPTY)).add(SessionCommand(RETRY_PLAYBACK, Bundle.EMPTY))
                        .add(SessionCommand(PLAY_CATALOG_QUEUE,Bundle.EMPTY)).add(SessionCommand(RESHUFFLE_QUEUE,Bundle.EMPTY)).add(SessionCommand(RESTORE_SAVED_QUEUE,Bundle.EMPTY)).add(SessionCommand(LEAVE_SIDE,Bundle.EMPTY)).add(SessionCommand(SET_SLEEP_TIMER,Bundle.EMPTY)).add(SessionCommand(LOAD_MORE_QUEUE,Bundle.EMPTY)).add(SessionCommand(REFRESH_SUGGESTIONS,Bundle.EMPTY)).addEditionStats()
                        .apply {mediaButtonCommands.forEach {add(SessionCommand(it,Bundle.EMPTY))}}.build())
                    .build()
            }

            override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?) = car.root()
            override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int,
                params: LibraryParams?) = car.children(parentId,page,pageSize,params)
            override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String) = car.item(mediaId)
            override fun onSearch(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?) =
                car.search(session,browser,query,params)
            override fun onGetSearchResult(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, page: Int, pageSize: Int,
                params: LibraryParams?) = car.searchResult(query,page,pageSize,params)
            // The app's own controller sets and adds items as before; for the car, only Riff's own ids, made into Riff's queue.
            override fun onSetMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
                startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
                if(isOwnController(controller.packageName,controller.uid,packageName,android.os.Process.myUid())) super.onSetMediaItems(mediaSession,controller,mediaItems,startIndex,startPositionMs)
                else car.play(mediaItems,startIndex) {tracks->queue.carQueue(player,tracks)}
            override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
                if(isOwnController(controller.packageName,controller.uid,packageName,android.os.Process.myUid())) super.onAddMediaItems(mediaSession,controller,mediaItems)
                else Futures.transform(car.add(mediaItems) {queue.carItem(it)},{it.toMutableList()},com.google.common.util.concurrent.MoreExecutors.directExecutor())

            override fun onMediaButtonEvent(session: MediaSession, controllerInfo: MediaSession.ControllerInfo, intent: Intent) = episodeKey(player,intent)
            override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand,
                args: Bundle): ListenableFuture<SessionResult> {
                if (!isOwnController(controller.packageName, controller.uid, packageName, android.os.Process.myUid())) {
                    // Feature 23: the lock screen and the car may press Like and Shuffle; nothing else of the app's.
                    if(!mayPressMediaButtons(session,controller,own=false)) return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                    return Futures.immediateFuture(if(customCommand.customAction in mediaButtonCommands) SessionResult(pressMediaButton(player,customCommand.customAction))
                        else SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                }
                if(customCommand.customAction in mediaButtonCommands) return Futures.immediateFuture(SessionResult(pressMediaButton(player,customCommand.customAction)))
                if(customCommand.customAction==SET_SLEEP_TIMER) {
                    val songs=args.getInt("songs",0)
                    if(songs>0) {
                        // Feature 18: counted in songs; the crossfade stays off once the last one is playing.
                        audio.cancelBlend();sleepTimer.close();sleepSongs.set(songs);publishState();rearmSleepSong()
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    val minutes=args.getInt("minutes")
                    if(minutes !in 0..1440) return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                    if(minutes>0) audio.cancelBlend()
                    sleepSongs.cancel()
                    sleepTimer.set(minutes)
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                nerdStats?.takeIf { customCommand.customAction == Edition.statsCommand }?.let {
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, it.snapshot(player, audio.lastBlend)))
                }
                if(customCommand.customAction==REORDER_QUEUE && Edition.queueOrder) {
                    val order=args.getStringArrayList("order")
                    if(order==null) return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS,Bundle().apply {putStringArrayList("pinned",ArrayList(queue.queueOrder.pinned()))}))
                    val done=queue.queueOrder.reorder(player,args.getStringArrayList("expected").orEmpty(),order)
                    if(done) persistence.save(player)
                    return Futures.immediateFuture(SessionResult(if(done) SessionResult.RESULT_SUCCESS else SessionError.INFO_CANCELLED))
                }
                if(customCommand.customAction==RESHUFFLE_QUEUE) {queue.queueOrder.reshuffle(player);persistence.save(player);return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))}
                if(customCommand.customAction==REFRESH_SUGGESTIONS) {
                    if(args.getBoolean("mixes")) {queue.readMixes(player);return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))}
                    args.getString("mix")?.let {queue.chooseMix(player,it);return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))}
                    args.getString("chosen")?.let {queue.choose(player,it)}?:queue.refreshSuggestions(player);persistence.save(player)
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                if(customCommand.customAction==LOAD_MORE_QUEUE) {
                    queue.replenish(player,onDemand=true)
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                if(customCommand.customAction==RETRY_PLAYBACK) {
                    // The user asked again for the selected entry: a new episode with a full budget.
                    val entry=args.getString("entry").orEmpty()
                    if(player.currentMediaItem?.entryId()!=entry) return Futures.immediateFuture(SessionResult(SessionError.INFO_CANCELLED))
                    retryPlayback(player)
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                // Not an error for the new owner: the request simply no longer applies.
                if(customCommand.customAction!=PLAY_LOCAL_AUDIO && staleSession(args)) return Futures.immediateFuture(SessionResult(SessionError.INFO_CANCELLED))
                if(customCommand.customAction==RESTORE_SAVED_QUEUE) {
                    // The user asked for the saved queue of the owner they are in. It replaces the player's queue, paused.
                    return queueCommand(replaces=true,prepare={persistence.loadNewest()}) {_,stored->
                        SessionResult(when {
                            staleSession(args) -> SessionError.INFO_CANCELLED
                            stored==null -> SessionError.ERROR_BAD_VALUE
                            else -> {
                                queue.replaceWithSaved(player,stored);SessionResult.RESULT_SUCCESS
                            }
                        })
                    }
                }
                if(customCommand.customAction==LEAVE_SIDE) {val watch=args.getBoolean("watch")
                    if(player.mediaItemCount>0 && isWatch(player.currentMediaItem)!=watch) internally {player.pause();cast?.ownerChanged();queue.clearForSide(player)}
                    return queueCommand(replaces=args.getBoolean("leaving"),prepare={if(watch) null else persistence.loadNewest()}) {_,stored->
                        if(stored!=null && player.mediaItemCount==0) queue.restore(player,stored);SessionResult(SessionResult.RESULT_SUCCESS)}
                }
                if(customCommand.customAction==PLAY_CATALOG_QUEUE) {
                    // Phase 1: in-process queue key avoids JSON/disk I/O; queueInline and queueFile stay as fallback.
                    val key=args.getString("queueKey")?.takeIf {it.isNotEmpty()}
                    val inline=if(key!=null) null else args.getString("queueInline")?.takeIf {it.length<=INLINE_QUEUE_CHARS}
                    val name=if(key!=null || inline!=null) "" else args.getString("queueFile").orEmpty()
                    if(key==null && inline==null && !name.matches(QUEUE_FILE)) return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                    val replaces=!args.containsKey("enqueueNext") && !args.containsKey("replacePosition") && !args.containsKey("appendTo")
                    val scope=if(replaces) offline.currentScope else null
                    return queueCommand(replaces=replaces,
                        onSuperseded={key?.let(CatalogQueueRegistry::remove);if(key==null && inline==null) java.io.File(cacheDir,name).delete()},prepare={
                        withContext(queueDecoder) {val file=if(key==null && inline==null) java.io.File(cacheDir,name) else null
                            val saved=try {StartupDiagnostics.measure(StartupDiagnostics.Stage.QueueDecode, StartupDiagnostics.Kind.Source) { PerfTrace.block("queue_io_decode") {
                                resolveQueueRequest(key,inline,file)}}}
                            catch(_:Exception) {null}
                            saved to scope?.let {s->saved?.let {PerfTrace.block("queue_prepare") {queue.prepareCatalogQueue(it,args,s)}}}}
                    }) {ticket,(saved,prepared)->PerfTrace.block("queue_main") {StartupDiagnostics.measure(StartupDiagnostics.Stage.QueueApply, StartupDiagnostics.Kind.Source) {
                        if(prepared!=null) queue.install(player,prepared,ticket) {staleSession(args)}
                        else queue.playCatalogQueue(player,args,saved,ticket) {staleSession(args)}}}}
                }
                if (customCommand.customAction == PLAY_LOCAL_AUDIO) {
                    if (checkSelfPermission(audioLibraryPermission()) !=
                        PackageManager.PERMISSION_GRANTED) return Futures.immediateFuture(
                        SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                    val id = args.getLong("id", -1L)
                    val uri = localAudioUri(args.getString("uri"), id) ?: return Futures.immediateFuture(
                        SessionResult(SessionError.ERROR_BAD_VALUE))
                    val item = MediaItem.Builder().setMediaId("local:$id").setUri(uri)
                        .setMediaMetadata(MediaMetadata.Builder()
                            .setTitle(args.getString("title").orEmpty().take(180))
                            .setArtist(args.getString("artist").orEmpty().take(180))
                            .setAlbumTitle(args.getString("album").orEmpty().take(180))
                            .setExtras(Bundle().apply {putString(ENTRY_ID,queue.newEntryId())})
                            .build()).build()
                    // Opening the file asks the media provider, which is another process: never on the main thread.
                    return queueCommand(replaces=true,prepare={withContext(Dispatchers.IO) {
                        try {if(contentResolver.openFileDescriptor(uri,"r")?.use {true}==true) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE}
                        catch(_:SecurityException) {SessionError.ERROR_PERMISSION_DENIED} catch(_:java.io.IOException) {SessionError.ERROR_BAD_VALUE}
                    }}) {ticket,readable->if(readable!=SessionResult.RESULT_SUCCESS) SessionResult(readable) else queue.playLocal(player,item,ticket)}
                }
                if (customCommand.customAction != PLAY_PROVIDER_STREAM) return Futures.immediateFuture(
                    SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                val request=providerStreamRequest(args)?:return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                return queueCommand(replaces=!args.getBoolean("replaceCurrent") && !args.getBoolean("enqueue"),prepare={}) {ticket,_->
                    queue.playProviderStream(player,args,request,ticket) {staleSession(args)}
                }
            }
        }).setSessionActivity(sessionActivity).setBitmapLoader(SessionArtwork(this,serviceScope).also {it.attach(player)}).build()
        restoreSleepTimerAfterRestart()
        // The newest of this owner's queue and the on-device queue, read off the main thread once older
        // state has been moved. A queue from before owners existed is never loaded here.
        serviceScope.launch {
            val stored=persistence.loadNewest()
            queueLoaded=true
            if(stored==null) {if(!widgetControls.queueRead()) mediaKeyHold.letGo();return@launch}
            if(persistence.closed || player.mediaItemCount>0) {if(!widgetControls.queueRead()) mediaKeyHold.handedOver();return@launch}
            // Play pressed while the queue was still loading: from a widget, or a media key that started the app.
            val wanted=player.playWhenReady
            internally {queue.restore(player,stored)}
            if(!widgetControls.queueRead()) mediaKeyHold.handedOver()
            StartupDiagnostics.state(StartupDiagnostics.Stage.QueueRestore, player)
            if(wanted) {player.prepare();player.play()} else if(provider.appOnScreen) sources.readySelected(player)
        }
        publishState()
        sessionRegistration=sessions.register(object:SessionParticipant {
            override suspend fun quiesce(outgoing:SessionToken)=quiesceForAccountSwitch()
            override suspend fun bind(current:SessionToken)=restoreForCurrentOwner()
        })
        OfflineDownloadScheduler.schedule(this)
        AnalysisAhead.schedule(this)
        saveJob=serviceScope.launch {while(isActive){delay(5000);persistence.save(player);sources.longSongs.follow(player)
            val now=android.os.SystemClock.elapsedRealtime();val delta=(now-lastListenTick).coerceIn(0,5000);lastListenTick=now
            recordHistory(player)
            Edition.ownTick(this@MusicPlaybackService,player.currentMediaItem,player.currentPosition,player.isPlaying,if(player.isCurrentMediaItemLive) 0L else player.duration.coerceAtLeast(0),player.playbackParameters.speed)
            scrobbler.tick(delta,player.isPlaying,player.currentPosition) {scrobblePlay(player.currentMediaItem,player.duration.coerceAtLeast(0),offline.currentScope)}
            if(player.isPlaying) encore.heard(delta)
            if(player.isPlaying && sleepSongs.onLastSong) rearmSleepSong()
            if(player.isPlaying && isWatch(player.currentMediaItem)) Edition.watched(this@MusicPlaybackService,offline.currentScope,queue.trackFromItem(player.currentMediaItem!!),player.currentPosition,player.duration.coerceAtLeast(0))
            else if(player.isPlaying && player.currentMediaItem?.mediaId?.startsWith("yt:")==true) {
                val track=queue.trackFromItem(player.currentMediaItem!!);val id=track.videoId
                val duration=player.duration.coerceAtLeast(0);val newPlay=id!=listeningId;listeningId=id
                recordListened(newPlay) {withContext(Dispatchers.IO) {offline.listened(track,duration,delta,newPlay)}}
                cacheHeard.tick(offline.currentScope,id,duration,delta,newPlay);cacheSkips.playing(offline.currentScope,id)
            }
        }}
    }

    private val listenedFailures=ListenedWriteFailures {events.append(it)}
    /** A full disk or a database error while recording listening time must not stop playback or the five-second tick. */
    private suspend fun recordListened(newPlay:Boolean,write:suspend ()->Unit)=listenedFailures.record(newPlay,write)

    private val mediaKeyHold=MediaKeyHold(this)
    private var queueLoaded=false
    private val widgetControls by lazy {WidgetControls(this,serviceScope,mediaKeyHold,{mainPlayer},::retryPlayback,{player,action->pressMediaButton(player,action)}) {tracks,title,done->
        queueCommand(replaces=true,prepare={queue.prepareTracks(tracks,title,offline.currentScope)}) {ticket,prepared->mainPlayer?.takeIf {prepared.items.isNotEmpty()}?.let {queue.install(it,prepared,ticket) {false}}?:SessionResult(SessionError.ERROR_BAD_VALUE)}
            .addListener(done,com.google.common.util.concurrent.MoreExecutors.directExecutor())}}
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(mediaKeyNeedsHold(intent?.action,mainPlayer?.mediaItemCount?:0)) {mediaKeyHold.start();if(queueLoaded) mediaKeyHold.letGo()}
        val result=super.onStartCommand(intent,flags,startId)
        widgetControls.received(intent)
        return result
    }

    /** A play counts once it has been heard for one tick (about 5 s); repeats of the same item count again. */
    private fun recordHistory(player: Player) {
        val item=player.currentMediaItem?.takeUnless(::isWatch)?:return
        val m=item.mediaMetadata
        if(!plays.qualifies(item.mediaId,player.isPlaying,m.extras?.getBoolean("live")==true)) return
        if(!historyEnabled(this)) return
        // On-device audio belongs to the device; everything else to the owner active now. An unverified account records nothing.
        val scope=historyScopeKey(item.mediaId,offline.currentScope)?:return
        val art=m.artworkUri?.toString()?.takeUnless {item.mediaId.startsWith("yt:") && !it.startsWith("https://")}
        val source=when {item.mediaId.startsWith("local:") -> EncoreSource.DEVICE
            item.localConfiguration?.uri?.scheme in setOf("file","content") -> EncoreSource.DOWNLOAD; else -> EncoreSource.STREAM}
        val entry=HistoryEntry(item.mediaId,m.title?.toString().orEmpty(),m.artist?.toString().orEmpty(),art,runtime.clocks.wallTimeMillis(),m.extras?.getBoolean("music",true)!=false,
            java.util.UUID.randomUUID().toString(),player.duration.takeIf {it>0},album=m.albumTitle?.toString().orEmpty(),
            albumId=m.extras?.getString("albumId"),artistId=m.extras?.getString("artistId"),source=source)
        encore.started(scope,entry.eventId)
        // The ticket is taken now, so clearing history before the write lands rejects it.
        val ticket=history.ticket(scope)
        EncoreWriter.post {
            val outcome=history.record(entry,ticket)
            if(outcome is StoreOutcome.Failed) events.append("history_write_failed kind=${outcome.kind}")
        }
    }
    /** Account switch: save the outgoing owner's provider or mixed queue paused, then remove it. */
    private suspend fun quiesceForAccountSwitch() {
        // Before anything that can return early: the car's folders belong to the outgoing owner whatever the queue does.
        withContext(Dispatchers.Main.immediate) {routeWatch?.cancel();carLibrary?.ownerChanged()}
        var stops=false
        val save=withContext(Dispatchers.Main.immediate) {
            val player=mainPlayer?:return@withContext null
            // A pure on-device queue belongs to the device and keeps playing.
            if(!queueStopsWithAccount((0 until player.mediaItemCount).map {player.getMediaItemAt(it).mediaId})) return@withContext null
            stops=true;audio.cancelBlend();internally {player.pause()}
            // A speaker holds this owner's songs too, and resolutions for them may still be on their way.
            cast?.ownerChanged()
            persistence.capture(player)
        }
        if(!stops) return
        if(save!=null) {
            // Committed before the queue is cleared. Stale means the owner's data was deleted meanwhile: nothing to keep.
            val outcome=persistence.commit(save)
            check(outcome==StoreOutcome.Done || outcome==StoreOutcome.Stale) {string(R.string.could_not_save_the_queue)}
        }
        withContext(Dispatchers.Main.immediate) {
            val player=mainPlayer?:return@withContext
            persistence.release()
            queue.resetForNewQueue();player.stop();player.clearMediaItems()
            events.append("account_switch_queue_saved")
        }
    }
    private suspend fun restoreForCurrentOwner() {
        val key=withContext(Dispatchers.Main.immediate) {
            // On-device audio that kept playing is not replaced; the account's queue stays saved for later.
            val player=mainPlayer
            if(player==null || player.mediaItemCount>0) null else offline.currentScope.takeIf {it!=UNVERIFIED_SCOPE_KEY}
        }?:return
        val stored=persistence.load(key)?:return
        withContext(Dispatchers.Main.immediate) {
            val player=mainPlayer?:return@withContext
            if(player.mediaItemCount==0 && offline.currentScope==key) {internally {queue.restore(player,stored)};events.append("account_switch_queue_restored")}
        }
    }
    /** A request built for an earlier owner or generation must not change the current owner's queue. */
    private fun staleSession(args:Bundle):Boolean {
        val nonce=args.getString("sessionNonce")?:return false
        return !sessions.accepts(provider.session.value.copy(generation=args.getLong("sessionGeneration"),nonce=nonce))
    }
    /** Feature 6: Bluetooth resume and pause on mute. */
    private var routeWatch:RouteWatch?=null
    private var networkCallback:android.net.ConnectivityManager.NetworkCallback?=null
    /** Play was asked for while the selected entry is in a failed state. */
    private fun retryPlayback(player:Player) {
        if(player.playbackState==Player.STATE_ENDED) player.seekToDefaultPosition()
        player.play()
        if(!recovery.retry() && player.playbackState==Player.STATE_IDLE) player.prepare()
    }
    private val recovery:RecoveryCoordinator by lazy {RecoveryCoordinator(serviceScope,runtime.clocks::monotonicMillis,runtime.wait,
        {kotlin.random.Random.nextLong(RecoveryPolicy.MAX_JITTER_MS+1)},object:RecoveryHost {
        override fun wantsPlayback()=mainPlayer?.playWhenReady==true
        override fun online()=runtime.networkConditions().validated
        override fun publish(signal:RecoverySignal) {recoverySignal=signal;publishState()}
        override fun event(text:String) {events.append(text)}
        override fun skipUnavailable(entry:String)=queue.skipUnavailable(entry)
        override suspend fun attempt(entry:String,step:RecoveryStep.Attempt)=queue.reload(entry,step) {item,error->faults.of(item,"",error)}
    })}
    override fun onTaskRemoved(rootIntent: Intent?) {
        provider.discardPageMemory()
        taskRemoved=true
        encore.ended(EncoreEnded.STOPPED)
        events.append("task_removed_stop")
        persistence.flushAndClose(mainPlayer)
        queue.reset();mainPlayer?.stop();mainPlayer?.clearMediaItems()
        pauseAllPlayersAndStopSelf()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onDestroy() {
        StartupDiagnostics.point(StartupDiagnostics.Stage.ServiceDestroy, StartupDiagnostics.Kind.Source)
        encore.ended(EncoreEnded.STOPPED);Edition.ownTick(this,null,0,false);episodes?.close();episodes=null;recovery.clear()
        CacheProtection.release("player");sources.longSongs.stop()
        networkCallback?.let {callback-> runCatching {getSystemService(android.net.ConnectivityManager::class.java).unregisterNetworkCallback(callback)}}
        networkCallback=null
        sleepTimer.close()
        routeWatch?.release();routeWatch=null
        audio.release()
        val player=mainPlayer
        val playWhenReady=player?.playWhenReady==true
        events.append(runCatching {stopContext(this,playWhenReady,player?.playbackState?:0,taskRemoved)}.getOrDefault("service_destroy"))
        if(isUnexpectedStop(playWhenReady,taskRemoved)) events.append("unexpected_stop")
        sessionRegistration?.close();sessionRegistration=null
        persistence.flushAndClose(mainPlayer);saveJob?.cancel()
        session?.let { media ->
            media.player.release()
            media.release()
        }
        provider.onAppReturn = null; session = null; sessionPlayer = null; mainPlayer = null; castPlayer = null; liveLocalAudioPositionMs = null
        offline.playbackBusy=false
        queue.resetForNewQueue(keepQueuedIds=true);serviceScope.cancel()
        sabrHttp.close(); SabrServers.says = {}; streamAwake?.release(); streamAwake = null
        super.onDestroy()
    }
}

/** In-process live ExoPlayer clock reader for local playback, avoiding MediaController's 3 s snapshot extrapolation lag. */
@Volatile internal var liveLocalAudioPositionMs: (() -> Long)? = null

/** Player events that change nothing the service saves, puts on a widget or looks up ahead for (3.1.1). */
private val INCIDENTAL_EVENTS = intArrayOf(Player.EVENT_VOLUME_CHANGED, Player.EVENT_DEVICE_VOLUME_CHANGED, Player.EVENT_IS_LOADING_CHANGED,
    Player.EVENT_AVAILABLE_COMMANDS_CHANGED, Player.EVENT_TRACKS_CHANGED, Player.EVENT_AUDIO_SESSION_ID, Player.EVENT_SURFACE_SIZE_CHANGED)
/** True when every event in [events] is incidental; an empty set is not. */
internal fun onlyIncidental(events: Player.Events): Boolean = onlyIncidental(IntArray(events.size()) { events.get(it) })
internal fun onlyIncidental(events: IntArray): Boolean = events.isNotEmpty() && events.all { it in INCIDENTAL_EVENTS }

/** Compiled once (5.8.2): the name of a queue request file the app wrote to its cache. */
private val QUEUE_FILE = Regex("queue-request-[a-f0-9-]{36}\\.json")

/**
 * 4.6.4: the queue a play request carries, inline or in [file]. An inline queue wins and leaves any file alone; a file
 * is read only when its size is plausible, and is deleted either way.
 */
internal fun readQueueRequest(inline: String?, file: java.io.File?): PlaybackSnapshot? {
    if (inline != null) return decodePlaybackSnapshot(inline)
    if (file == null) return null
    return try { if (file.length() in 1..MAX_SNAPSHOT_BYTES) decodePlaybackSnapshot(file.readText()) else null } finally { file.delete() }
}
