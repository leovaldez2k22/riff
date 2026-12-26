package com.musicglass.personal

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult

@androidx.compose.runtime.Immutable internal data class PlaybackUiState(
    val sleepDeadlineMs:Long=0,val sleepSongsLeft:Int=0,
    /** Feature 15: the player's speed, 1 normally. */
    val speed:Float=1f,
    /** Feature 23: the player's pitch as a ratio, 1 normally; [remote] while a speaker plays (Cast). */
    val pitch:Float=1f, val remote:Boolean=false,
    val ready: Boolean = false,
    val index: Int = 0,
    val playing: Boolean = false,
    val wantsPlayback: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val error: String? = null,
    /** What the user is told while the app retries by itself; not a failure. */
    val notice: String? = null,
    val source: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artistId: String? = null, val albumId: String? = null, val live: Boolean = false,val music:Boolean=true,
    /** 1.0: a video of Watch's, which Listen's screens leave alone. */
    val watch:Boolean=false,
    val embedded:Boolean=false,val video:Boolean=false,val videoAspectRatio:Float=16f/9f,
    val queueLoading: Boolean = false, val queueMessage: String = "", val queueTitle:String="",
    /** YouTube Music's mixes for this queue, by name, and the one in use; none for an album or a playlist. */
    val queueMixes: List<String> = emptyList(), val queueMix: String = "",
    val mediaId: String = "",
    val artworkUrl: String? = null,
    val queue: List<QueueEntry> = emptyList(),
    /** The typed state. [playing], [wantsPlayback] and [error] above are kept for the screens that read them. */
    val playback: PlaybackState = PlaybackState(),
)

internal interface PlaybackGateway {
    val state: PlaybackUiState
    val positionMs: Long
    /** How far the current song has loaded, in its own time (13 Nov, the seek bar's loaded layer). */
    val bufferedMs: Long get() = 0L
    val liveOffsetMs: Long get() = 0L
    val seekableWindowMs: Long get() = 0L
    fun currentPositionMs(): Long = positionMs
    fun seekToLive() {}
    fun toggle()
    fun setSleepTimer(minutes:Int)
    /** Feature 18: stop after [songs] more songs end, the one playing included (1 = "End of this song"). */
    fun setSleepTimerSongs(songs:Int) {}
    /** Feature 15: plays faster or slower without changing pitch; songs and episodes each keep their own speed. */
    fun setPlaybackSpeed(speed:Float) {}
    /** Feature 23 (Riff+): the songs' pitch in semitones, apart from speed; 0 puts it back. */
    fun setPitchSteps(steps:Int) {}
    /** Q18-096: the open queue reached its last song; asks for more recommendations. */
    fun loadMoreQueue() {}
    /** Owner, 13 Nov: a fresh batch in place of the songs autoplay added after the current one, but not those [chooseQueueItem] made the user's own. */
    fun refreshSuggestions() {}
    /** 1.0: asks which mixes there are, for a queue that has not been told; and goes on with the one called [title]. */
    fun readQueueMixes() {}
    fun chooseQueueMix(title: String) {}
    fun chooseQueueItem(entryId: String) {}
    fun reshuffleQueue() {}
    /** Feature 18 (Riff+): the entries put to play next, which keep their place in a new order; null with no player. */
    suspend fun queuePinned(): Set<String>? = null
    /** Feature 18 (Riff+): [order] in place of the queue, only if it is still [expected]; false when it was not applied. */
    suspend fun reorderQueue(expected: List<String>, order: List<String>): Boolean = false
    /** Feature 16: the format-level figures of what is playing, or null with no player. */
    suspend fun nerdStats(): Bundle? = null
    fun pause()
    fun resume()
    fun retry() = resume()
    fun next()
    /** The Previous button: starts the song again once it has played past 10 s (F3). */
    fun previous()
    /** A swipe back on the player: always the song before, however far this one has played (owner, 20 Oct 2026). */
    fun previousSong()
    fun seekTo(positionMs: Long)
    fun toggleShuffle()
    fun cycleRepeat()
    fun moveQueueItem(from: Int, to: Int)
    fun seekQueueItem(index: Int)
    fun enqueueProvider(track: ProviderTrack, stream: ProviderStream)
    fun playSong(track:ProviderTrack)
    fun restoreAudio(track:ProviderTrack,position:Long)
    fun playAlbum(tracks: List<ProviderTrack>, index: Int)
    fun playCollection(tracks:List<ProviderTrack>,index:Int,title:String,shuffle:Boolean=false)
    /** Wi-Fi sync handoff: [playCollection] from [positionMs] into the chosen song, with the other device's repeat mode. */
    fun playHandoff(tracks:List<ProviderTrack>,index:Int,title:String,positionMs:Long,shuffle:Boolean,repeat:Int) {playCollection(tracks,index,title,shuffle)}
    /** 4.3.2: plays from a collection's loaded part; returns the id [appendToCollection] names. Without support, a plain play. */
    fun playGrowingCollection(tracks:List<ProviderTrack>,index:Int,title:String):String {playCollection(tracks,index,title);return ""}
    fun appendToCollection(request:String,tracks:List<ProviderTrack>) {}
    fun stageLive(track:ProviderTrack)
    fun replaceProvider(track:ProviderTrack,stream:ProviderStream,position:Long)
    fun attachVideo(surface:android.view.SurfaceView?)
    fun detachVideo(surface:android.view.SurfaceView)
    /** The same for a picture drawn into the window itself, where glass lies over it. */
    fun attachVideo(texture:android.view.TextureView) {}
    fun detachVideo(texture:android.view.TextureView) {}
    fun attachVideo(/** What a view of its own draws from; null takes it away. */ surface:android.view.Surface?) {}
    fun removeQueueItem(index: Int)
    /** Feature 26: puts a removed song back at [index]; songs from YouTube Music only (a file on the phone is not re-added). */
    fun restoreQueueEntry(entry: QueueEntry, index: Int) {}
    /** Skips [videoId] if it is playing and takes every copy of it out of the queue. */
    fun dropTrack(videoId: String)
    fun playProvider(track: ProviderTrack, stream: ProviderStream, startPositionMs: Long = 0L)
    fun playLocal(track: LocalAudioTrack)
    fun clearProviderPlayback()
    /** True while the player still holds a song from YouTube Music. */
    fun hasProviderItems():Boolean=false
    /** Loads the active owner's saved queue, paused, replacing the current one. [done] reports whether a queue was loaded. */
    fun restoreSavedQueue(done:(Boolean)->Unit={}) {done(false)}
    fun close()
}

internal class MusicPlaybackGateway(context: Context,
    private val dependencies:RuntimeDependencies=AppContainer.get(context).runtime,
    private val controllerFactory: ((MediaController.Listener) -> com.google.common.util.concurrent.ListenableFuture<MediaController>)? = null) : PlaybackGateway {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    var onLivePlay:((ProviderTrack)->Unit)?=null
    private var embeddedId:String?=null
    private var embeddedPlaying=false
    private var embeddedControl:((Boolean)->Unit)?=null
    fun bindEmbedded(control:((Boolean)->Unit)?) {embeddedControl=control;if(control==null) embeddedPlaying=false;refresh(false)}
    fun reportEmbedded(playing:Boolean) {embeddedPlaying=playing;refresh(false)}
    private var controller: MediaController? = null
    private var videoSurface:android.view.View?=null
    private var commandError: PlaybackFailure? = null
        set(value) { if (field != value) stale = true; field = value }
    /**
     * Something the state is built from changed without a player event or a refresh of its own following (3.4.3), so
     * the next tick rebuilds the state. Player and session-extras changes refresh at once through their listeners.
     */
    private var stale = true
    private var quietTicks = 0
    // What the user last pressed, so a queue still being prepared does not start playing after a pause.
    private var transportSequence = 0L
    private var transportPlay = true
    private fun transport(play: Boolean) { transportSequence++; transportPlay = play }
    private var future: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var closed = false
    private var foreground = true
    private val pending = ArrayDeque<(MediaController) -> Unit>()
    override var state by mutableStateOf(PlaybackUiState())
        private set
    override var positionMs by mutableLongStateOf(0L)
    override var bufferedMs by mutableLongStateOf(0L); private set
    override var liveOffsetMs by mutableLongStateOf(0L); private set
    override var seekableWindowMs by mutableLongStateOf(0L); private set
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            // Queue rows are rebuilt only when the queue or a song's details changed (3.1.2); a crossfade's volume
            // steps, a pause or a seek leave them as they are.
            refresh(readQueue = events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED))
            retick(); if (events.contains(Player.EVENT_RENDERED_FIRST_FRAME)) PictureStill.renewed()
        }
    }
    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (ticking()) handler.postDelayed(this, 500L)
        }
    }

    /**
     * The common tick only moves the position: nothing else changed unless a listener said so, and those refresh at
     * once. A full rebuild still runs every [FULL_REFRESH_TICKS] ticks for what changes with time alone (a live
     * stream's growing duration, a buffering state with no event of its own).
     */
    /**
     * The ticker runs only while the app is on screen and the position moves (3.4.1): in the background or paused it
     * stops, and the next player event or return to the foreground starts it again.
     */
    private fun ticking() = foreground && controller?.let { it.isPlaying || (it.playWhenReady && it.playbackState == Player.STATE_BUFFERING) } == true
    /** Whether a tick is waiting; for tests. */
    internal val tickScheduled get() = handler.hasCallbacks(ticker)
    private fun retick() {
        if (!ticking()) handler.removeCallbacks(ticker)
        // Only when none is waiting: events can come many times a second (a blend's volume steps) and must not keep
        // pushing the next tick away.
        else if (!handler.hasCallbacks(ticker)) handler.postDelayed(ticker, 500L)
    }

    private fun updateLiveMetrics(player: Player) {
        if (!player.isCurrentMediaItemLive) { liveOffsetMs = 0L; seekableWindowMs = 0L; return }
        liveOffsetMs = player.currentLiveOffset.takeIf { it != androidx.media3.common.C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
        seekableWindowMs = knownDurationMs(player)
    }
    private fun tick() {
        val player = controller ?: return
        if (stale || ++quietTicks >= FULL_REFRESH_TICKS) refresh(readQueue = false)
        else { positionMs = player.currentPosition.coerceAtLeast(0); bufferedMs = player.bufferedPosition.coerceAtLeast(0); updateLiveMetrics(player) }
    }

    init { connect() }

    /** All connection state belongs to the main thread, just like MediaController itself. */
    fun foregrounded() { foreground = true; connect(); refresh(readQueue = false); retick() }
    fun backgrounded() { foreground = false; handler.removeCallbacks(ticker) }

    private fun disconnect() {
        handler.removeCallbacks(ticker)
        controller?.removeListener(listener)
        controller = null
        val old = future
        future = null
        old?.let(MediaController::releaseFuture)
        state = state.copy(ready = false, playing = false)
    }

    private fun connect() {
        if (closed || controller?.isConnected == true) return
        if (controller != null) disconnect()
        // A completed future may still have its attachment callback queued on the main executor.
        // Keep that connection attempt until its callback consumes it, even when isDone is true.
        if (future != null) return
        disconnect()
        val connectionListener = object : MediaController.Listener {
                override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                    if (this@MusicPlaybackGateway.controller === controller) refresh(readQueue = false)
                }
                override fun onDisconnected(controller: MediaController) {
                    if (closed || this@MusicPlaybackGateway.controller !== controller) return
                    disconnect()
                    // Background disconnection stays dormant until foreground or an explicit command.
                    if (foreground) connect()
                }
            }
        val connecting = controllerFactory?.invoke(connectionListener) ?: MediaController.Builder(appContext,
            SessionToken(appContext, ComponentName(appContext, MusicPlaybackService::class.java)))
            .setListener(connectionListener).buildAsync()
        future = connecting
        connecting.addListener({
            if (closed || future !== connecting) return@addListener
            try {
                val connected = connecting.get()
                check(connected.isConnected) { "Playback service disconnected during binding" }
                controller = connected
                commandError = null
                connected.addListener(listener)
                when(val shown=videoSurface) {is android.view.SurfaceView->connected.setVideoSurfaceView(shown);is android.view.TextureView->connected.setVideoTextureView(shown)}
                refresh()
                while (pending.isNotEmpty() && connected.isConnected) pending.removeFirst().invoke(connected)
                handler.removeCallbacks(ticker)
                retick()
            } catch (error: Exception) {
                disconnect()
                // The user is told this failed, so it must not start by surprise when a later return reconnects.
                pending.clear()
                queueKeys.toList().forEach(::evictQueueKey)
                cancelTapPreResolve()
                fail(PlaybackFailure(PlaybackFailureKind.Connection, error.message.orEmpty()))
            }
        }, appContext.mainExecutor)
    }
    private fun withPlayer(command: (MediaController) -> Unit) {
        if (closed) return
        val current = controller
        if (current?.isConnected == true) command(current)
        else { pending.addLast(command); connect() }
    }
    private fun fail(failure: PlaybackFailure) {
        commandError = failure
        state = state.copy(error = failure.message(), playback = state.playback.copy(failure = failure,
            status = if (state.playback.status == PlaybackStatus.Idle) PlaybackStatus.Idle else PlaybackStatus.Failed))
    }
    /** The entry's own identifier; an item without one falls back to the window identity. */
    private val window = androidx.media3.common.Timeline.Window()
    private fun entryKey(player: Player, index: Int): String = player.getMediaItemAt(index).entryId().ifBlank {
        player.currentTimeline.getWindow(index, window).uid.toString() }
    /**
     * The position in the player of the entry the user acted on. [shown] is its position in the queue
     * as displayed, which can be behind the player's; null when that entry is no longer queued.
     */
    private fun entryIndex(player: Player, shown: Int): Int? {
        val id = state.queue.getOrNull(shown)?.queueId
        if (id.isNullOrBlank()) return shown.takeIf { it in 0 until player.mediaItemCount }
        if (shown in 0 until player.mediaItemCount && entryKey(player, shown) == id) return shown
        return (0 until player.mediaItemCount).firstOrNull { entryKey(player, it) == id }
    }
    private fun refresh(readQueue: Boolean = true) {
        val player = controller ?: return
        stale = false; quietTicks = 0
        val embedded = embeddedId != null && embeddedId == player.currentMediaItem?.mediaId
        val extras = player.sessionExtras
        // A player failure is described by the service, which decides whether it is retried (Q07).
        // The player's own error is not read here: it arrives before that decision does.
        val failure = if (embedded) null else commandError ?: PlaybackFailureKind.of(extras.getString("failure"))?.let(::PlaybackFailure)
        val recovery = RecoveryReason.of(extras.getString("recovery")).takeIf { !embedded && failure == null }
        val entry = player.currentMediaItem?.entryId().orEmpty()
        val typed = PlaybackState(
            status = if (embedded) { if (embeddedPlaying) PlaybackStatus.Playing else PlaybackStatus.Paused }
                else playbackStatus(player.mediaItemCount, player.playbackState, player.playWhenReady, player.isPlaying,
                    failed = failure != null, recovering = recovery != null,
                    resolving = entry.isNotEmpty() && extras.getString("resolving") == entry,
                    held = extras.getBoolean("recoveryHeld")),
            desiredPlayWhenReady = if (embedded) embeddedPlaying else player.playWhenReady,
            queueRevision = extras.getLong("queueRevision"),
            queueItemId = entry,
            owner = extras.getString("queueOwner").orEmpty(),
            durationMs = knownDurationMs(player),
            failure = failure,
            recovery = recovery,
        )
        val updated = PlaybackUiState(
            playback = typed,
            sleepDeadlineMs=player.sessionExtras.getLong("sleepDeadlineMs"),sleepSongsLeft=player.sessionExtras.getInt("sleepSongsLeft"),
            speed=player.playbackParameters.speed,
            pitch=player.playbackParameters.pitch,
            remote=player.deviceInfo.playbackType==androidx.media3.common.DeviceInfo.PLAYBACK_TYPE_REMOTE,
            ready = true,
            index = player.currentMediaItemIndex.coerceAtLeast(0),
            playing = if((embeddedId!=null && embeddedId==player.currentMediaItem?.mediaId)) embeddedPlaying
                else player.isPlaying || waitingForConnection(recovery, extras.getBoolean("recoveryHeld")),
            wantsPlayback = if((embeddedId!=null && embeddedId==player.currentMediaItem?.mediaId)) embeddedPlaying else player.playWhenReady,
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = knownDurationMs(player),
            shuffle = player.shuffleModeEnabled,
            repeat = player.repeatMode,
            error = failure?.message(),
            notice = recovery?.notice(),
            source = when {
                player.currentMediaItem?.mediaId?.startsWith("yt:") == true -> "YouTube Music"
                player.currentMediaItem?.mediaId?.startsWith("local:") == true -> "On device"
                player.currentMediaItem?.mediaId?.let(::ownServer) == true -> "Jellyfin"
                else -> ""
            },
            title = player.currentMediaItem?.mediaMetadata?.title?.toString() ?: "",
            artist = player.currentMediaItem?.mediaMetadata?.artist?.toString() ?: "",
            album = player.currentMediaItem?.mediaMetadata?.albumTitle?.toString().orEmpty(),
            artistId = player.currentMediaItem?.mediaMetadata?.extras?.getString("artistId"),
            albumId = player.currentMediaItem?.mediaMetadata?.extras?.getString("albumId"),
            live = player.isCurrentMediaItemLive || player.currentMediaItem?.mediaMetadata?.extras?.getBoolean("live") == true,
            music=player.currentMediaItem?.mediaMetadata?.extras?.getBoolean("music",true)!=false,watch=isWatch(player.currentMediaItem),
            embedded=(embeddedId!=null && embeddedId==player.currentMediaItem?.mediaId),
            video=(embeddedId!=null && embeddedId==player.currentMediaItem?.mediaId) || player.currentMediaItem?.mediaMetadata?.extras?.getBoolean("video")==true,
            videoAspectRatio=player.videoSize.let {if(it.height>0) it.width*it.pixelWidthHeightRatio/it.height else 16f/9f},
            queueLoading = player.playlistMetadata.extras?.getBoolean("queueLoading") == true,
            queueMessage = player.playlistMetadata.subtitle?.toString().orEmpty(),
            queueTitle = player.playlistMetadata.title?.toString().orEmpty(),
            queueMixes = player.playlistMetadata.extras?.getStringArrayList("mixes").orEmpty(), queueMix = player.playlistMetadata.extras?.getString("mix").orEmpty(),
            mediaId = player.currentMediaItem?.mediaId ?: "",
            artworkUrl = player.currentMediaItem?.mediaMetadata?.artworkUri?.toString(),
            queue = if (!readQueue) state.queue else (0 until player.mediaItemCount).map { index ->
                val item = player.getMediaItemAt(index)
                QueueEntry(item.mediaId, item.mediaMetadata.title?.toString().orEmpty(),
                    item.mediaMetadata.artist?.toString().orEmpty(),item.mediaMetadata.artworkUri?.toString(),entryKey(player,index),
                    item.mediaMetadata.durationMs?.takeIf { it > 0 },item.mediaMetadata.extras?.getBoolean(AUTOMATIC)==true)
            },
        )
        positionMs = updated.positionMs; bufferedMs = player.bufferedPosition.coerceAtLeast(0); updateLiveMetrics(player)
        // Position ticks must not invalidate metadata, artwork, queue, and chrome.
        if (updated.copy(positionMs = state.positionMs) != state) state = updated
    }
    override fun toggle() = withPlayer {
        StartupDiagnostics.point(StartupDiagnostics.Stage.Dispatch, StartupDiagnostics.Kind.Ui)
        StartupDiagnostics.state(StartupDiagnostics.Stage.EntryState, it)
        PerfTrace.began("play_toggle")
        if(state.embedded) {
            val control=embeddedControl
            if(control!=null) control(!embeddedPlaying) else onLivePlay?.invoke(ProviderTrack(state.mediaId.removePrefix("yt:"),state.title,state.artist,state.artworkUrl,isLive=true))
            return@withPlayer
        }
        commandError = null
        // Q18-076, the owner's decision: while a song waits for a connection the button shows Pause and does nothing.
        if (waitingForConnection(state.playback.recovery, it.sessionExtras.getBoolean("recoveryHeld"))) return@withPlayer
        if (toggleShouldPause(it.isPlaying,it.playWhenReady,it.playbackState==Player.STATE_IDLE,it.playbackState==Player.STATE_ENDED)) { transport(false); it.pause() }
        else { transport(true); start(it) }
    }
    /** Play, as asked by the user. An entry that failed is tried again by the service, which keeps the queue and the position. */
    private fun start(player: MediaController) {
        if (player.playerError == null) { player.playFromUser(); return }
        player.play()
        player.sendCustomCommand(SessionCommand(RETRY_PLAYBACK, Bundle.EMPTY), Bundle().apply { putString("entry", player.currentMediaItem?.entryId().orEmpty()) })
    }
    override fun retry() { transport(true); withPlayer { commandError = null; start(it) } }
    private suspend fun reorderCommand(args: Bundle): SessionResult? {
        val player = controller ?: return null
        return kotlinx.coroutines.suspendCancellableCoroutine { done ->
            val command = player.sendCustomCommand(SessionCommand(REORDER_QUEUE, Bundle.EMPTY), args)
            command.addListener({ done.resumeWith(Result.success(runCatching { command.get() }.getOrNull())) }, appContext.mainExecutor)
            done.invokeOnCancellation { command.cancel(false) }
        }
    }
    override suspend fun queuePinned(): Set<String>? =
        reorderCommand(Bundle.EMPTY)?.takeIf { it.resultCode == SessionResult.RESULT_SUCCESS }?.extras?.getStringArrayList("pinned")?.toSet()
    override suspend fun reorderQueue(expected: List<String>, order: List<String>): Boolean =
        reorderCommand(Bundle().apply { putStringArrayList("expected", ArrayList(expected)); putStringArrayList("order", ArrayList(order)) })
            ?.resultCode == SessionResult.RESULT_SUCCESS
    override suspend fun nerdStats(): Bundle? {
        val action = Edition.statsCommand ?: return null
        val player = controller ?: return null
        val result = kotlinx.coroutines.suspendCancellableCoroutine<SessionResult?> { done ->
            val command = player.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), Bundle.EMPTY)
            command.addListener({ done.resumeWith(Result.success(runCatching { command.get() }.getOrNull())) }, appContext.mainExecutor)
            done.invokeOnCancellation { command.cancel(false) }
        }
        return result?.takeIf { it.resultCode == SessionResult.RESULT_SUCCESS }?.extras
    }
    override fun loadMoreQueue() = withPlayer {it.sendCustomCommand(SessionCommand(LOAD_MORE_QUEUE,Bundle.EMPTY),Bundle.EMPTY)}
    override fun refreshSuggestions() = withPlayer {it.sendCustomCommand(SessionCommand(REFRESH_SUGGESTIONS,Bundle.EMPTY),Bundle.EMPTY)}
    override fun readQueueMixes() = withPlayer {it.sendCustomCommand(SessionCommand(REFRESH_SUGGESTIONS,Bundle.EMPTY),Bundle().apply {putBoolean("mixes",true)})}
    override fun chooseQueueMix(title: String) = withPlayer {it.sendCustomCommand(SessionCommand(REFRESH_SUGGESTIONS,Bundle.EMPTY),Bundle().apply {putString("mix",title)})}
    override fun chooseQueueItem(entryId: String) = withPlayer {it.sendCustomCommand(SessionCommand(REFRESH_SUGGESTIONS,Bundle.EMPTY),Bundle().apply {putString("chosen",entryId)})}
    override fun reshuffleQueue() = withPlayer {it.sendCustomCommand(SessionCommand(RESHUFFLE_QUEUE,Bundle.EMPTY),Bundle.EMPTY)}
    override fun setSleepTimer(minutes:Int) = withPlayer {it.sendCustomCommand(SessionCommand(SET_SLEEP_TIMER,Bundle.EMPTY),Bundle().apply {putInt("minutes",minutes)})}
    override fun setSleepTimerSongs(songs:Int) = withPlayer {it.sendCustomCommand(SessionCommand(SET_SLEEP_TIMER,Bundle.EMPTY),Bundle().apply {putInt("songs",songs)})}
    override fun setPlaybackSpeed(speed:Float) = withPlayer {it.setPlaybackSpeed(if (PlaybackModes.wishes != null) playbackSpeedStep(speed, WATCH_SPEED_MIN, WATCH_SPEED_MAX) else playbackSpeedStep(speed))}
    override fun setPitchSteps(steps:Int) = withPlayer {
        if(it.deviceInfo.playbackType!=androidx.media3.common.DeviceInfo.PLAYBACK_TYPE_REMOTE) it.playbackParameters=androidx.media3.common.PlaybackParameters(it.playbackParameters.speed,pitchRatio(steps))}
    override fun pause() { transport(false); withPlayer { it.pause();if(state.embedded) embeddedControl?.invoke(false) } }
    override fun resume() { transport(true); withPlayer { start(it) } }
    // Timed only when there is a next entry: Next on a queue's last song changes nothing on screen, so its section stayed
    // open until the next Next closed it, and the benchmark read the time between two presses as a 4 s skip (31 Oct).
    override fun next() { transport(true); withPlayer { if(it.hasNextMediaItem()) PerfTrace.began("skip"); commandError = null; it.seekToNextMediaItem(); if(it.playbackState==Player.STATE_IDLE) it.prepare();it.play() } }
    override fun previous() { transport(true); withPlayer { commandError = null; it.previousOrRestart(); if(it.playbackState==Player.STATE_IDLE) it.prepare();it.play() } }
    override fun previousSong() { transport(true); withPlayer { commandError = null; it.previousSong(); if(it.playbackState==Player.STATE_IDLE) it.prepare();it.play() } }
    override fun seekToLive() = withPlayer { it.seekToDefaultPosition(); if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() }
    override fun currentPositionMs(): Long = controller?.let { c -> if (!state.embedded && c.deviceInfo.playbackType == androidx.media3.common.DeviceInfo.PLAYBACK_TYPE_LOCAL) liveLocalAudioPositionMs?.invoke() ?: c.currentPosition.coerceAtLeast(0) else c.currentPosition.coerceAtLeast(0) } ?: positionMs
    override fun seekTo(positionMs: Long) = withPlayer {
        it.seekTo(positionMs.coerceAtLeast(0))
        refresh(readQueue = false)
    }
    override fun toggleShuffle() = withPlayer { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    override fun cycleRepeat() = withPlayer {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
    // Queue edits name a row of the queue as displayed. They act on that entry wherever it is now,
    // and do nothing when it has left the queue.
    override fun moveQueueItem(from: Int, to: Int) = withPlayer { player ->
        val at = entryIndex(player, from) ?: return@withPlayer
        val target = (to + (at - from)).coerceIn(0, player.mediaItemCount - 1)
        if (to in 0 until player.mediaItemCount && at != target) player.moveMediaItem(at, target)
    }
    override fun removeQueueItem(index: Int) = withPlayer { player ->
        val at = entryIndex(player, index) ?: return@withPlayer
        commandError = null
        removePlaybackQueueItem(player,at)
    }
    override fun dropTrack(videoId: String) = withPlayer { player ->
        val matches = (0 until player.mediaItemCount).filter { player.getMediaItemAt(it).mediaId == mediaIdOf(videoId) }
        if (matches.isEmpty()) return@withPlayer
        val current = player.currentMediaItemIndex in matches
        val remaining = player.mediaItemCount - matches.size
        if (remaining == 0) { player.pause(); matches.drop(1).asReversed().forEach(player::removeMediaItem); return@withPlayer }
        // In shuffled order the player picks the survivor itself.
        val plan = if (player.shuffleModeEnabled) RemovalPlan.Proceed else removalPlan(player.mediaItemCount, player.currentMediaItemIndex, matches.toSet())
        if (plan is RemovalPlan.SelectBefore) { player.pause(); player.seekTo(plan.index, 0) }
        matches.asReversed().forEach(player::removeMediaItem)
        if (current && plan !is RemovalPlan.SelectBefore) { if (player.playbackState == Player.STATE_IDLE) player.prepare(); player.play() }
    }
    override fun seekQueueItem(index: Int) { transport(true); withPlayer { player ->
        val at = entryIndex(player, index) ?: return@withPlayer
        player.seekTo(at,0);if(player.playbackState==Player.STATE_IDLE) player.prepare();player.play()
    } }
    override fun attachVideo(surface:android.view.SurfaceView?) {
        if(surface!=null && videoSurface===surface && controller?.isConnected==true) return
        withPlayer {
            if(surface!=null && videoSurface===surface) return@withPlayer
            videoSurface=surface
            if(surface==null) it.clearVideoSurface() else it.setVideoSurfaceView(surface)
        }
    }
    override fun detachVideo(surface:android.view.SurfaceView)=withPlayer {
        // During a video crossfade the retiring view must not detach the new view.
        if(videoSurface===surface) {videoSurface=null;it.clearVideoSurface()}
    }
    override fun attachVideo(texture:android.view.TextureView) {
        if(videoSurface===texture && controller?.isConnected==true) return
        withPlayer {if(videoSurface!==texture) {videoSurface=texture;it.setVideoTextureView(texture)}}
    }
    override fun detachVideo(texture:android.view.TextureView)=withPlayer {if(videoSurface===texture) {videoSurface=null;it.clearVideoSurface()}}
    override fun attachVideo(surface:android.view.Surface?)=withPlayer {videoSurface=null;if(surface==null) it.clearVideoSurface() else it.setVideoSurface(surface)}
    override fun stageLive(track:ProviderTrack) {embeddedId="yt:${track.videoId}";embeddedPlaying=false;refresh();sendCatalogQueue(listOf(track),0,false);onLivePlay?.invoke(track)}
    override fun playAlbum(tracks: List<ProviderTrack>, index: Int) {
        if (wifiSyncLink?.playSelectionOnLaptop(tracks, index) == true) return
        sendCatalogQueue(tracks,index,true)
    }
    override fun playCollection(tracks:List<ProviderTrack>,index:Int,title:String,shuffle:Boolean) {
        if (wifiSyncLink?.playSelectionOnLaptop(tracks, index) == true) return
        embeddedControl?.invoke(false);embeddedId=null;embeddedPlaying=false;sendCatalogQueue(tracks,index,true,title,shuffle)
    }
    override fun playHandoff(tracks:List<ProviderTrack>,index:Int,title:String,positionMs:Long,shuffle:Boolean,repeat:Int) {embeddedControl?.invoke(false);embeddedId=null;embeddedPlaying=false;sendCatalogQueue(tracks,index,true,title,shuffle,start=positionMs to repeat)}
    /**
     * 4.3.2: plays a collection from its loaded part while later pages still load. Returns the request's id, which
     * [appendToCollection] names so the rest joins only the queue this request installed.
     */
    override fun playGrowingCollection(tracks:List<ProviderTrack>,index:Int,title:String):String {
        if (wifiSyncLink?.playSelectionOnLaptop(tracks, index) == true) return ""
        embeddedControl?.invoke(false);embeddedId=null;embeddedPlaying=false
        return java.util.UUID.randomUUID().toString().also {sendCatalogQueue(tracks,index,true,title,growing=it)}
    }
    /** The rest of a growing collection, added at the end; the service drops it if the queue has changed hands. */
    override fun appendToCollection(request:String,tracks:List<ProviderTrack>) {if(tracks.isNotEmpty()) sendCatalogQueue(tracks,0,false,appendTo=request)}
    override fun playSong(track:ProviderTrack) {
        if (wifiSyncLink?.playSelectionOnLaptop(listOf(track), 0) == true) return
        embeddedControl?.invoke(false);embeddedId=null;embeddedPlaying=false;sendCatalogQueue(listOf(track),0,true,automatic=true)}
    /** False when the song may not join this queue, because the user keeps their server's songs apart. */
    fun enqueueSong(track:ProviderTrack):Boolean {if(!mayJoin(listOf(track))) return false;sendCatalogQueue(listOf(track),0,true,enqueueNext=true);return true}
    private fun mayJoin(tracks:List<ProviderTrack>)=tracks.isEmpty() || Edition.sharesQueue(appContext) || queueKinds(state.queue.map {it.mediaId}+tracks.map {it.videoId}).size<2
    /** Feature 22: several songs to play next, in this order, in one request. */
    fun enqueueSongs(tracks:List<ProviderTrack>):Boolean {if(!mayJoin(tracks)) return false;if(tracks.isNotEmpty()) sendCatalogQueue(tracks,0,true,enqueueNext=true);return true}
    override fun restoreQueueEntry(entry: QueueEntry, index: Int) {
        val id = entry.mediaId.removePrefix("yt:").takeIf { fromCatalog(entry.mediaId) } ?: return
        sendCatalogQueue(listOf(ProviderTrack(id, entry.title, entry.artist, entry.artworkUrl)),0,false,enqueueNext=false,insertAt=index)
    }
    override fun restoreAudio(track:ProviderTrack,position:Long) {sendCatalogQueue(listOf(track),0,state.wantsPlayback,replacePosition=position)}
    // Raised by every request that replaces the queue. A request still being prepared when a later
    // replacement is made is dropped; requests that only add to the queue do not drop one another.
    private var replaceSequence=0L
    private val catalogScope=kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob()+dependencies.dispatchers.main)
    private val queueKeys = mutableSetOf<String>()
    private var tapPreResolveJob: kotlinx.coroutines.Job? = null
    private fun evictQueueKey(key: String) { CatalogQueueRegistry.remove(key); queueKeys.remove(key) }
    private fun cancelTapPreResolve() { tapPreResolveJob?.cancel(); tapPreResolveJob = null }
    private fun sendCatalogQueue(tracks:List<ProviderTrack>,index:Int,autoplay:Boolean,title:String="",shuffle:Boolean=false,automatic:Boolean=false,replacePosition:Long?=null,enqueueNext:Boolean?=null,insertAt:Int?=null,growing:String?=null,appendTo:String?=null,start:Pair<Long,Int>?=null) {
        if(tracks.isEmpty() || index !in tracks.indices || tracks.size>2000) {commandError=PlaybackFailure(PlaybackFailureKind.CollectionInvalid);return}
        val replaces=replacePosition==null && enqueueNext==null && appendTo==null
        val generation=if(replaces) ++replaceSequence else replaceSequence
        if(replaces) cancelTapPreResolve()
        val provider = YouTubeMusicProvider.shared(appContext)
        val owner = provider.session.value
        val pressed=transportSequence
        // A stream swap is meant for the entry selected now, not for whichever is selected when it lands.
        val entry=state.playback.queueItemId.takeIf {replacePosition!=null}
        if(replaces) {
            PerfTrace.began("queue_prepare")
            if(autoplay) {
                PerfTrace.began("first_audio")
                val selected = tracks[index]
                if (!selected.isLive) {
                    tapPreResolveJob = catalogScope.launch(dependencies.dispatchers.io) {
                        tapOverlapResolve(appContext, selected, provider)
                    }
                }
            }
        }
        val key = StartupDiagnostics.measure(StartupDiagnostics.Stage.QueueEncode, StartupDiagnostics.Kind.Ui) {
            CatalogQueueRegistry.register(buildCatalogSnapshot(tracks, index, shuffle, title))
        }.also { queueKeys.add(it) }
        withPlayer { player ->
            if (generation != replaceSequence) { evictQueueKey(key); return@withPlayer }
            val play=if(transportSequence!=pressed) autoplay && transportPlay else autoplay
            commandError=null
            val args=Bundle().apply {putString("queueKey",key);insertAt?.let {putInt("insertAt",it)};putBoolean("autoplay",play);entry?.takeIf {it.isNotEmpty()}?.let {putString("expectedEntry",it)};putBoolean("automatic",automatic);putLong("sessionGeneration",owner.generation);putString("sessionNonce",owner.nonce);replacePosition?.let {putLong("replacePosition",it)};enqueueNext?.let {putBoolean("enqueueNext",it)};growing?.let {putString("growing",it)};start?.let {putLong("startPosition",it.first);putInt("repeat",it.second)};appendTo?.let {putString("appendTo",it);putBoolean("last",true)}}
            val command=player.sendCustomCommand(SessionCommand(PLAY_CATALOG_QUEUE,Bundle.EMPTY),args)
            queueKeys.remove(key) // Service owns this key until consumed or superseded.
            command.addListener({if(replaces) PerfTrace.ended("queue_prepare");try {if(command.get().resultCode !in setOf(SessionResult.RESULT_SUCCESS,SessionError.INFO_CANCELLED)) commandError=PlaybackFailure(PlaybackFailureKind.CollectionRejected);refresh()}
                catch(_:Exception){commandError=PlaybackFailure(PlaybackFailureKind.CollectionRejected);refresh()}
                finally {CatalogQueueRegistry.remove(key)}},appContext.mainExecutor)
        }
    }
    override fun enqueueProvider(track: ProviderTrack, stream: ProviderStream) =
        sendProvider(track,stream,0,true)
    override fun playProvider(track: ProviderTrack, stream: ProviderStream, startPositionMs: Long) {
        if (startPositionMs == 0L && wifiSyncLink?.playSelectionOnLaptop(listOf(track), 0) == true) return
        embeddedControl?.invoke(false);embeddedId=null;embeddedPlaying=false
        replaceSequence++; cancelTapPreResolve()
        sendProvider(track,stream,startPositionMs,false)
    }
    override fun replaceProvider(track:ProviderTrack,stream:ProviderStream,position:Long)=sendProvider(track,stream,position,false,true)
    private fun sendProvider(track: ProviderTrack, stream: ProviderStream, startPositionMs: Long,
        enqueue: Boolean, replace:Boolean=false) {
        val entry=state.playback.queueItemId.takeIf {replace && it.isNotEmpty()}
        withPlayer { player ->
        commandError = null
        val headers = Bundle().apply { stream.headers.forEach { (key, value) -> putString(key, value) } }
        val args = Bundle().apply {
            putString("url", stream.url)
            putString("mimeType", stream.mimeType)
            putInt("itag",stream.itag);putInt("bitrate",stream.bitrate)
            putString("profileId",stream.profileId);putBoolean("includesVideo",stream.includesVideo)
            putString("streamVideoId",stream.sourceVideoId);putString("videoUrl",stream.videoUrl);putString("videoMimeType",stream.videoMimeType)
            stream.sabrVideoBootstrap?.let {putString("sabrVideoKey",SabrPlaybackRegistry.register(it))}
            putBoolean("replaceCurrent",replace);entry?.let {putString("expectedEntry",it)}
            stream.sabrBootstrap?.let { putString("sabrKey", SabrPlaybackRegistry.register(it)) }
            putString("videoId", track.videoId)
            putString("title", track.title)
            putString("artist", track.artist)
            putString("artworkUrl", track.artworkUrl)
            putString("artistId",track.artistId);putString("albumId",track.albumId);putString("album",track.album)
            putBoolean("live",track.isLive);putBoolean("music",track.isMusic);putBoolean("enqueue",enqueue);if(track.watch) putBoolean(WATCH_ITEM,true)
            putLong("position", startPositionMs.coerceAtLeast(0L))
            putBundle("headers", headers)
            YouTubeMusicProvider.shared(appContext).session.value.let {
                putLong("sessionGeneration", it.generation); putString("sessionNonce", it.nonce)
            }
        }
        val pressed = transportSequence; val command = player.sendCustomCommand(SessionCommand(PLAY_PROVIDER_STREAM, Bundle.EMPTY), args)
        command.addListener({
                // The service never logs signed URLs or request headers.
                try {
                    val result = command.get()
                    // Skipped: the account changed after this stream was requested. Nothing to report.
                    // Watch pauses what played before; that pause could arrive after this request, and the new video began paused.
                    if (track.watch && result.resultCode == SessionResult.RESULT_SUCCESS && transportSequence == pressed) player.play()
                    if (result.resultCode == SessionResult.RESULT_SUCCESS || result.resultCode == SessionError.INFO_CANCELLED) refresh()
                    else fail(PlaybackFailure(PlaybackFailureKind.StreamRejected))
                } catch (error: Exception) {
                    fail(PlaybackFailure(PlaybackFailureKind.StreamCommand))
                }
        }, appContext.mainExecutor)
        }
    }
    override fun playLocal(track: LocalAudioTrack) { replaceSequence++; withPlayer { player ->
        commandError = null
        val args = Bundle().apply {
            putString("uri", track.uri.toString())
            putLong("id", track.id)
            putString("title", track.title.take(180))
            putString("artist", track.artist.take(180))
            putString("album", track.album.take(180))
        }
        val command = player.sendCustomCommand(SessionCommand(PLAY_LOCAL_AUDIO, Bundle.EMPTY), args)
        command.addListener({
            try {
                // Cancelled: a later request replaced this one. Nothing to report.
                if (command.get().resultCode in setOf(SessionResult.RESULT_SUCCESS, SessionError.INFO_CANCELLED)) refresh()
                else fail(PlaybackFailure(PlaybackFailureKind.LocalUnavailable))
            } catch (_: Exception) {
                fail(PlaybackFailure(PlaybackFailureKind.LocalCommand))
            }
        }, appContext.mainExecutor)
    } }
    override fun restoreSavedQueue(done:(Boolean)->Unit) { replaceSequence++; withPlayer { player ->
        val owner=YouTubeMusicProvider.shared(appContext).session.value
        val command=player.sendCustomCommand(SessionCommand(RESTORE_SAVED_QUEUE,Bundle.EMPTY),
            Bundle().apply {putLong("sessionGeneration",owner.generation);putString("sessionNonce",owner.nonce)})
        command.addListener({
            val loaded=runCatching {command.get().resultCode==SessionResult.RESULT_SUCCESS}.getOrDefault(false)
            refresh();done(loaded)
        },appContext.mainExecutor)
    } }
    override fun hasProviderItems():Boolean=controller?.let {player->(0 until player.mediaItemCount).any {player.getMediaItemAt(it).mediaId.startsWith("yt:")}}==true
    override fun clearProviderPlayback() = withPlayer { player ->
        if ((0 until player.mediaItemCount).any {
                player.getMediaItemAt(it).mediaId.startsWith("yt:")
            } || isWatch(player.currentMediaItem)) {
            player.pause()
            player.clearMediaItems()
            commandError = null
            refresh()
        }
    }
    override fun close() {
        closed = true
        cancelTapPreResolve()
        catalogScope.cancel()
        pending.clear()
        queueKeys.toList().forEach(::evictQueueKey)
        videoSurface = null
        disconnect()
    }
}
/** Play/pause decides on what the user sees. Idle and ended always mean play (Q18-063). */
internal fun toggleShouldPause(isPlaying: Boolean, playWhenReady: Boolean, idle: Boolean, ended: Boolean = false): Boolean =
    !idle && !ended && (isPlaying || playWhenReady)
/** Q18-076: a song waiting for a connection (not one the user paused) shows Pause; the song starts by itself on reconnect. */
internal fun waitingForConnection(recovery: RecoveryReason?, held: Boolean): Boolean = recovery == RecoveryReason.Network && !held
/** F3: once a song has played past this, Previous starts it again instead of going to the song before. */
internal const val PREVIOUS_RESTARTS_AFTER_MS = 10_000L
internal fun previousRestartsSong(positionMs: Long, hasPrevious: Boolean): Boolean = !hasPrevious || positionMs > PREVIOUS_RESTARTS_AFTER_MS
internal fun Player.previousOrRestart() { if (previousRestartsSong(currentPosition, hasPreviousMediaItem())) seekTo(0) else seekToPreviousMediaItem() }
internal fun Player.playFromUser() { if (playbackState == Player.STATE_ENDED) seekToDefaultPosition(); if (playbackState == Player.STATE_IDLE) prepare(); play() }
internal fun Player.previousSong() { if (hasPreviousMediaItem()) seekToPreviousMediaItem() else seekTo(0) }
internal fun removePlaybackQueueItem(player: Player, index: Int) {
    val count = player.mediaItemCount; if (index !in 0 until count) return
    if (count == 1) player.pause()
    else if (index == player.currentMediaItemIndex) {
        val plan = removalPlan(count, index, index, player.nextMediaItemIndex, player.previousMediaItemIndex)
        if (plan is RemovalPlan.SelectBefore) { player.pause(); player.seekTo(plan.index, 0) }
    }
    player.removeMediaItem(index)
}
internal const val FULL_REFRESH_TICKS = 4
internal const val INLINE_QUEUE_CHARS = 32 * 1024
