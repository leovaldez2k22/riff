package com.musicglass.desktop

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.atomic.AtomicLong

/** The decoded size the next queue entry's cover is warmed at; the session export works from the cached file itself. */
private const val ARTWORK_PREWARM_PIXELS=512

/** OS surfaces reflect confirmed host state. Their buttons only dispatch intents. */
internal class DesktopOSCoordinator(
    private val sink: (DesktopCommand) -> Unit,
    private val state: StateFlow<HostSnapshot>,
    private val clock: StateFlow<PlaybackClock>,
    val session: WindowsMediaSession = NativeWindowsMediaSession(),
    val tray: TrayAdapter = WindowsTrayAdapter(),
    val power: PowerAdapter = WindowsPowerAdapter(),
    val shortcuts: GlobalShortcutsAdapter = WindowsGlobalShortcuts(),
    private val artwork: ArtworkRepository? = null,
    private val onRestoreRequested: () -> Unit = {},
    private val onQuitRequested: () -> Unit = { sink(DesktopCommand.Quit) },
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onTrayMenuRequested:((Int,Int)->Unit)?=null,
    /**
     * BOOT-04: the app defers the tray icon and the global shortcuts to after its first frame; component tests keep
     * the eager default so they see a ready tray as soon as the coordinator exists.
     */
    private val deferOsHooks:Boolean=false,
) : AutoCloseable {
    private val scope=CoroutineScope(SupervisorJob()+dispatcher)
    private val generation=AtomicLong()
    private var identity: Pair<String?,String?>?=null
    private var artJob: Job?=null
    /**
     * 0.50.0 Phase 1.6 (0cbbaed3): the next queue entry's cover, resolved and exported while the current song still
     * plays, so the session's title and cover change together instead of the title first and the thumbnail a second
     * later. [warmedNextArtwork] keeps the 250 ms tick from starting the same work again.
     */
    private var artworkWarmJob: Job?=null
    private var warmedNextArtwork: String?=null
    private var shortcutSetting: Boolean?=null
    private var lastPower: Boolean?=null
    private var lastIconSpec: Pair<IconDesign, AccentPreset>? = null
    private var lastMediaSnapshot: WindowsMediaSnapshot? = null
    private var lastTrayState: TrayState? = null
    private var lastTooltip: String? = null
    private var lastPlaybackStatus: OSPlaybackStatus? = null
    private var closed=false
    @Volatile private var osHooksStarted=false
    val commandRouter=MediaCommandRouter(::route)
    private val trayListener=object : TrayListener {
        override fun usesCustomMenu()=onTrayMenuRequested!=null
        override fun onShowMenu(x:Int,y:Int){onTrayMenuRequested?.invoke(x,y)}
        override fun onRestoreWindow()=onRestoreRequested()
        override fun onTogglePlayPause() { sink(DesktopCommand.TogglePlayPause) }
        override fun onNext() { sink(DesktopCommand.NextTrack) }
        override fun onPrevious() { sink(DesktopCommand.PreviousTrack) }
        override fun onQuit()=onQuitRequested()
        override fun onToggleLike()=sink(DesktopCommand.ToggleSavedTrack(state.value.currentTrack))
        override fun onToggleRepeat()=sink(DesktopCommand.ToggleRepeat)
        override fun onOpenMiniPlayer()=sink(DesktopCommand.SetWindowMode(WindowMode.MiniCompact))
        override fun onSleepTimer() { sink(DesktopCommand.ShowMain); sink(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) }
    }
    init {
        if (!deferOsHooks) startDeferredOsHooks()
        scope.launch(start=CoroutineStart.UNDISPATCHED) { session.requests.collect { commandRouter.accept(it) } }
        scope.launch(start=CoroutineStart.UNDISPATCHED) { state.collect { publish();if (osHooksStarted) configureShortcuts(it.globalShortcutsEnabled) } }
        scope.launch { var previous: PlaybackClock?=null;clock.collect { value ->
            if(previous?.epoch!=value.epoch || previous?.entryId!=value.entryId || previous?.playing!=value.playing)publish()
            previous=value
        } }
        scope.launch { while(isActive) { delay(250);publish() } }
        scope.launch { session.capability.collect { capability ->
            if(capability is MediaCapability.Unavailable)sink(DesktopCommand.OsCapabilityNotice(capability.reason))
        } }
    }
    /**
     * BOOT-04: the tray icon (a JAXP parse, a 32 px raster, the TrayIcon and its shell broadcast window) and the global
     * shortcut registrations. The app calls this after its first frame is on screen; the eager default calls it from
     * [init]. Calling it twice, or after close, does nothing.
     */
    @Synchronized fun startDeferredOsHooks() {
        if(osHooksStarted||closed)return
        osHooksStarted=true
        tray.initTray(DesktopBuildIdentity.displayName,trayListener)
        configureShortcuts(state.value.globalShortcutsEnabled)
        // publish() leaves the tray untouched until this flag is set, so the current state goes out once now.
        publish()
    }
    private fun route(request: MediaRequest) {
        if(request.generation>=0 && request.generation!=generation.get())return
        when(request.action) {
            MediaAction.Play->sink(DesktopCommand.SetPlaying(true))
            MediaAction.Pause->sink(DesktopCommand.SetPlaying(false))
            MediaAction.Toggle->sink(DesktopCommand.TogglePlayPause)
            MediaAction.Next->sink(DesktopCommand.NextTrack)
            MediaAction.Previous->sink(DesktopCommand.PreviousTrack)
            MediaAction.Seek->if(state.value.currentTrack.durationMs>0)sink(DesktopCommand.SeekTo(request.positionMs.coerceIn(0,state.value.currentTrack.durationMs)))
            MediaAction.Stop->{sink(DesktopCommand.SetPlaying(false));sink(DesktopCommand.SeekTo(0))}
            MediaAction.Shuffle->if((request.positionMs!=0L)!=state.value.isShuffle)sink(DesktopCommand.ToggleShuffle)
            MediaAction.Repeat->{
                // The host only cycles Off -> All -> One, so the asked-for mode is reached by as many steps.
                val asked=when(request.positionMs){1L->RepeatMode.One;2L->RepeatMode.All;else->RepeatMode.Off}
                repeat((asked.ordinal-state.value.repeatMode.ordinal+RepeatMode.entries.size)%RepeatMode.entries.size){sink(DesktopCommand.ToggleRepeat)}
            }
        }
    }
    @Synchronized private fun publish() {
        if(closed)return
        val value=state.value;val anchor=clock.value
        val nextIdentity=value.currentEntryId to value.currentTrack.artworkKey
        if(identity!=nextIdentity) {
            identity=nextIdentity;generation.incrementAndGet();artJob?.cancel();artJob=null
        }
        val gen=generation.get()
        val audible=value.currentEntryId!=null && anchor.entryId==value.currentEntryId && value.running && value.isPlaying && anchor.playing && !value.isBuffering
        val hasTrack=value.currentEntryId!=null
        val playback=if(!hasTrack||!value.running)OSPlaybackStatus.STOPPED else if(audible)OSPlaybackStatus.PLAYING else OSPlaybackStatus.PAUSED
        val snapshot=WindowsMediaSnapshot(if(hasTrack)value.currentTrack.title else "",value.currentTrack.artist,value.currentTrack.album,
            value.currentTrack.durationMs.coerceAtLeast(0),(if(anchor.entryId==value.currentEntryId)anchor.positionAt(System.nanoTime()) else value.playbackPositionMs).coerceAtLeast(0),playback,
            value.isBuffering,hasTrack&&value.currentTrack.durationMs>0,
            // N15: as in Riff itself, Previous restarts a single song, and Next can bring one from the radio.
            hasTrack,hasTrack,gen,
            value.isShuffle,when(value.repeatMode){RepeatMode.Off->0;RepeatMode.One->1;RepeatMode.All->2})
        if (lastMediaSnapshot != snapshot) {
            lastMediaSnapshot = snapshot
            session.publish(snapshot)
        }
        if (osHooksStarted) {
            // BOOT-04: nothing is built for, or sent to, a tray that does not exist yet; the deferred start republishes.
            if (lastPlaybackStatus != playback) {
                lastPlaybackStatus = playback
                tray.updatePlaybackStatus(playback)
            }
            val tooltip = trayTooltip(if (hasTrack) snapshot.title else "", snapshot.artist)
            if (lastTooltip != tooltip) {
                lastTooltip = tooltip
                tray.updateTooltip(tooltip)
            }
            val trayState = TrayState(if(hasTrack) value.currentTrack.title else "", value.currentTrack.artist,
                playback == OSPlaybackStatus.PLAYING, value.isCurrentTrackSaved, value.isCurrentTrackSaved,
                value.repeatMode == RepeatMode.One, sleepRemainingLabel(value.sleep))
            if (lastTrayState != trayState) {
                lastTrayState = trayState
                tray.updateTrayState(trayState)
            }
            val iconSpec = IconDesign.of(value.iconStyle) to resolvedDesktopIconPreset(value.accent, value.accentMode, value.customAccentColor)
            if (iconSpec != lastIconSpec) {
                lastIconSpec = iconSpec
                tray.updateIcon(AppIcon.renderImage(iconSpec.first, iconSpec.second, 32))
            }
        }
        if(lastPower!=audible) {
            lastPower=audible
            if(!power.requestPlaybackExecution(audible))sink(DesktopCommand.OsCapabilityNotice("Windows could not update the playback power request"))
        }
        if(artJob==null && hasTrack) {
            val key=value.currentTrack.artworkKey
            artJob=scope.launch(Dispatchers.IO) {
                val file=key?.let { artwork?.exportForSession(it) }
                if(generation.get()==gen)session.setArtwork(file,gen)
            }
        }
        prewarmNextArtwork(value)
    }
    /**
     * Starts, never waits: publishing the current snapshot is not delayed by a decode, a download or a PNG write. The
     * work is cancelled when the queue moves on, and done only once per next entry.
     */
    private fun prewarmNextArtwork(value:HostSnapshot) {
        val repository=artwork?:return
        val entries=value.queueEntries
        val index=entries.indexOfFirst{it.queueId==value.currentEntryId}
        if(entries.size<2||index<0||index>=entries.lastIndex)return
        val next=entries[index+1]
        val identity=next.queueId+":"+next.song.artworkKey+":"+next.song.artworkUrl
        if(identity==warmedNextArtwork)return
        warmedNextArtwork=identity
        artworkWarmJob?.cancel()
        artworkWarmJob=scope.launch(Dispatchers.IO) {
            val key=(try{next.song.artworkKey?:repository.obtain(next.song.record()).artworkKey}
                catch(cancel:CancellationException){throw cancel}catch(_:Exception){null})?:return@launch
            try{repository.bitmap(key,ARTWORK_PREWARM_PIXELS)}catch(cancel:CancellationException){throw cancel}catch(_:Exception){}
            try{repository.exportForSession(key)}catch(cancel:CancellationException){throw cancel}catch(_:Exception){}
        }
    }
    private fun configureShortcuts(enabled:Boolean) {
        if(shortcutSetting==enabled)return
        shortcutSetting=enabled;shortcuts.unregisterAll()
        if(!enabled)return
        val modifiers=WindowsGlobalShortcuts.MOD_CONTROL or WindowsGlobalShortcuts.MOD_ALT
        val bindings=listOf(Triple(301,"Play or pause",0x50),Triple(302,"Next track",0x27),Triple(303,"Previous track",0x25),Triple(304,"Restore Riff",0x52))
        for((id,name,key) in bindings) {
            val result=shortcuts.registerShortcut(id,name,modifiers,key) {
                when(id){301->sink(DesktopCommand.TogglePlayPause);302->sink(DesktopCommand.NextTrack);303->sink(DesktopCommand.PreviousTrack);304->onRestoreRequested()}
            }
            if(result is ShortcutResult.Conflict)sink(DesktopCommand.OsCapabilityNotice("Global shortcut '$name' is unavailable"))
        }
    }
    fun bind(hwnd:Long)=session.bind(hwnd)
    /** Fallback remains opt-in until physical keyboard acceptance establishes it is needed. */
    fun onAppCommand(command:Int):Boolean {
        val navigation = when (command) {
            APPCOMMAND_BROWSER_BACKWARD -> DesktopCommand.NavigateBack
            APPCOMMAND_BROWSER_FORWARD -> DesktopCommand.NavigateForward
            else -> null
        }
        if (navigation != null) {
            sink(navigation)
            return true
        }
        if(!java.lang.Boolean.getBoolean("riff.windows.appCommandFallback") || command !in setOf(11,12,13,14,46,47))return false
        scope.launch { commandRouter.onAppCommand(command) };return true
    }
    override fun close() {
        synchronized(this){if(closed)return;closed=true}
        scope.cancel();artJob?.cancel();artJob=null;artworkWarmJob?.cancel();artworkWarmJob=null
        listOf(shortcuts,tray,session,power).forEach { runCatching { it.close() }.onFailure { error -> System.err.println("Windows integration cleanup: ${error.message}") } }
    }
}
