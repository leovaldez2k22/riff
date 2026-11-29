package com.musicglass.desktop

import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.atomic.AtomicInteger

/** Component tests use fakes; only the isolated hotkey and power tests call Windows. */
class WindowsIntegrationContractTest {
    private class Session:WindowsMediaSession {
        val events=MutableSharedFlow<MediaRequest>(extraBufferCapacity=32)
        override val requests=events
        override val capability=MutableStateFlow<MediaCapability>(MediaCapability.Unbound)
        val published=java.util.concurrent.CopyOnWriteArrayList<WindowsMediaSnapshot>();var closed=false
        override fun bind(hwnd:Long) {}
        override fun publish(snapshot:WindowsMediaSnapshot) {published.add(snapshot)}
        override fun setArtwork(file:java.io.File?,generation:Long) {}
        override fun close(){closed=true}
    }
    private class Tray:TrayAdapter {
        lateinit var listener:TrayListener;var closed=false
        override fun initTray(title:String,listener:TrayListener){this.listener=listener}
        override fun updateTooltip(tooltip:String) {}
        override fun updatePlaybackStatus(status:OSPlaybackStatus) {}
        override fun isSupported()=true
        override fun removeTray() {}
        override fun close(){closed=true}
    }
    private class Power:PowerAdapter {var active=false;var closed=false
        override fun requestPlaybackExecution(enable:Boolean):Boolean {active=enable;return true}
        override fun close(){active=false;closed=true}
    }
    private class Shortcuts:GlobalShortcutsAdapter {
        val keys=mutableListOf<Int>();var closed=false
        override fun registerShortcut(id:Int,name:String,modifiers:Int,keyCode:Int,action:()->Unit):ShortcutResult {keys.add(keyCode);return ShortcutResult.Success(id,name)}
        override fun unregisterShortcut(id:Int) {}
        override fun unregisterAll() {}
        override fun close(){closed=true}
    }
    @Test fun theOverlaysShuffleAndRepeatButtonsAreShownAndAskTheHost()=runBlocking {
        val state=MutableStateFlow(HostSnapshot(currentEntryId="one",currentTrack=EmptyDesktopTrack.copy(title="Track",durationMs=60000),isShuffle=true,repeatMode=RepeatMode.One))
        val clock=MutableStateFlow(PlaybackClock(entryId="one",positionMs=1000))
        val commands=mutableListOf<DesktopCommand>();val session=Session()
        val coordinator=DesktopOSCoordinator({commands.add(it)},state,clock,session,Tray(),Power(),Shortcuts(),dispatcher=Dispatchers.Unconfined)
        try {
            val shown=session.published.last()
            assertTrue(shown.shuffle);assertEquals(1,shown.repeat,"repeat one is the overlay's Track")
            session.events.emit(MediaRequest(MediaAction.Shuffle,0));assertEquals(listOf<DesktopCommand>(DesktopCommand.ToggleShuffle),commands)
            session.events.emit(MediaRequest(MediaAction.Shuffle,1));assertEquals(1,commands.size,"already on: nothing to change")
            commands.clear()
            session.events.emit(MediaRequest(MediaAction.Repeat,0));assertEquals(listOf<DesktopCommand>(DesktopCommand.ToggleRepeat),commands,"One -> Off is one step")
            commands.clear()
            session.events.emit(MediaRequest(MediaAction.Repeat,2));assertEquals(2,commands.size,"One -> All is two steps");assertTrue(commands.all{it==DesktopCommand.ToggleRepeat})
            state.value=state.value.copy(isShuffle=false,repeatMode=RepeatMode.All)
            val end=System.nanoTime()+2_000_000_000
            while(session.published.last().let{it.shuffle||it.repeat!=2}){check(System.nanoTime()<end);delay(20)}
        } finally {coordinator.close()}
    }

    @Test fun buttonsDispatchWithoutOptimisticPlaybackAndCloseReleasesEverything()=runBlocking {
        val state=MutableStateFlow(HostSnapshot(currentEntryId="one",currentTrack=EmptyDesktopTrack.copy(title="Track",durationMs=60000)))
        val clock=MutableStateFlow(PlaybackClock(entryId="one",positionMs=1000))
        val commands=mutableListOf<DesktopCommand>();val session=Session();val tray=Tray();val power=Power();val keys=Shortcuts()
        val coordinator=DesktopOSCoordinator({commands.add(it)},state,clock,session,tray,power,keys,dispatcher=Dispatchers.Unconfined)
        try {
            assertTrue(keys.keys.isEmpty());assertFalse(power.active)
            session.events.emit(MediaRequest(MediaAction.Play));assertEquals(DesktopCommand.SetPlaying(true),commands.last())
            assertEquals(OSPlaybackStatus.PAUSED,session.published.last().status);assertFalse(power.active)
            session.events.emit(MediaRequest(MediaAction.Next));assertEquals(DesktopCommand.NextTrack,commands.last())
            session.events.emit(MediaRequest(MediaAction.Seek,90000));assertEquals(DesktopCommand.SeekTo(60000),commands.last())
            val count=commands.size;session.events.emit(MediaRequest(MediaAction.Pause,generation=999));assertEquals(count,commands.size)
            session.events.emit(MediaRequest(MediaAction.Pause));assertEquals(DesktopCommand.SetPlaying(false),commands.last())
            session.events.emit(MediaRequest(MediaAction.Previous));assertEquals(DesktopCommand.PreviousTrack,commands.last())
            session.events.emit(MediaRequest(MediaAction.Toggle));assertEquals(DesktopCommand.TogglePlayPause,commands.last())
            session.events.emit(MediaRequest(MediaAction.Stop));assertEquals(listOf(DesktopCommand.SetPlaying(false),DesktopCommand.SeekTo(0)),commands.takeLast(2))
            val publications=session.published.size;delay(300);assertEquals(publications,session.published.size,"A paused timeline must not republish the same position")
            clock.value=clock.value.copy(epoch=3,positionMs=15000);assertEquals(15000L,session.published.last().positionMs)
            tray.listener.onTogglePlayPause();assertEquals(DesktopCommand.TogglePlayPause,commands.last())
            state.value=state.value.copy(isPlaying=true);assertFalse(power.active,"play intent without confirmed clock must not hold sleep")
            clock.value=clock.value.copy(playing=true,epoch=1,anchorNanos=System.nanoTime());assertTrue(power.active);assertEquals(OSPlaybackStatus.PLAYING,session.published.last().status)
            val playingPosition=session.published.last().positionMs
            withTimeout(2_000) { while(session.published.last().positionMs<=playingPosition) delay(20) }
            state.value=state.value.copy(isBuffering=true);assertFalse(power.active)
            state.value=state.value.copy(isBuffering=false,globalShortcutsEnabled=true);assertTrue(power.active);assertEquals(4,keys.keys.size);assertTrue(keys.keys.none {it in 0xb0..0xb3})
            state.value=state.value.copy(running=false);assertFalse(power.active);assertEquals(OSPlaybackStatus.STOPPED,session.published.last().status)
        }finally {coordinator.close()}
        assertTrue(session.closed&&tray.closed&&power.closed&&keys.closed);assertFalse(power.active)
    }
    @Test fun dedupeKeepsRapidSameSourcePressesAndRejectsOnlyOppositeSourceDuplicates() {
        var nanos=100L;val values=mutableListOf<MediaRequest>();val router=MediaCommandRouter({values.add(it)},{nanos})
        assertTrue(router.accept(MediaRequest(MediaAction.Next)));assertTrue(router.accept(MediaRequest(MediaAction.Next)))
        assertTrue(router.onAppCommand(11));assertEquals(2,values.size)
        nanos+=51_000_000;router.onAppCommand(11);assertEquals(3,values.size)
        router.accept(MediaRequest(MediaAction.Play));router.onAppCommand(14);assertEquals(4,values.size)
        assertFalse(router.onAppCommand(999));router.accept(MediaRequest(MediaAction.Pause));assertEquals(5,values.size)
        val distinct=mutableListOf<MediaRequest>();val second=MediaCommandRouter({distinct.add(it)},{nanos})
        second.accept(MediaRequest(MediaAction.Pause));second.onAppCommand(46)
        assertEquals(2,distinct.size,"Distinct Play and Pause intents must not be deduplicated")
    }
    @Test fun nativeMessagePumpDeliversPostedHotkeyAndReportsRealConflict() {
        if(!System.getProperty("os.name").startsWith("Windows"))return
        WindowsGlobalShortcuts().use {first->WindowsGlobalShortcuts().use {second->
            val calls=AtomicInteger();val modifiers=WindowsGlobalShortcuts.MOD_CONTROL or WindowsGlobalShortcuts.MOD_ALT or WindowsGlobalShortcuts.MOD_SHIFT
            assertIs<ShortcutResult.Success>(first.registerShortcut(200,"Isolated F24",modifiers,0x87){calls.incrementAndGet()})
            val conflict=assertIs<ShortcutResult.Conflict>(second.registerShortcut(201,"Collision",modifiers,0x87){})
            assertEquals(1409,conflict.errorCode)
            first.postForTest(200)
            val deadline=System.nanoTime()+2_000_000_000;while(calls.get()==0&&System.nanoTime()<deadline)Thread.sleep(5)
            assertEquals(1,calls.get())
            assertIs<ShortcutResult.Success>(first.registerShortcut(200,"Replace with F23",modifiers,0x86){calls.incrementAndGet()})
            assertIs<ShortcutResult.Success>(second.registerShortcut(202,"Released F24",modifiers,0x87){})
            first.unregisterShortcut(200);assertFalse(first.dispatch(200))
            assertIs<ShortcutResult.Conflict>(first.registerShortcut(202,"Media reservation",0,0xb3){})
        }}
    }
    @Test fun handleBasedPowerRequestCanBeClearedFromAnotherThread() {
        if(!System.getProperty("os.name").startsWith("Windows"))return
        WindowsPowerAdapter().use {power->assertTrue(power.requestPlaybackExecution(true));assertTrue(power.isPlaybackExecutionActive())
            val result=java.util.concurrent.CompletableFuture.supplyAsync {power.requestPlaybackExecution(false)}.get()
            assertTrue(result);assertFalse(power.isPlaybackExecutionActive())
        }
    }
    @Test fun launcherVectorRendersCanonicalPinkArtwork() {
        val image=WindowsTrayAdapter.launcherImage();assertEquals(32,image.width)
        assertTrue((0 until 32).any{x->(0 until 32).any{y->image.getRGB(x,y)==0xfff45b9a.toInt()}})
    }
    @Test fun settingsDefaultToQuitAndShortcutsOffAndRestoreBothChoices() {
        assertFalse(DesktopSettings().closeToTray);assertFalse(DesktopSettings().globalShortcutsEnabled)
        val unavailable=object:TrayAdapter {
            override fun initTray(title:String,listener:TrayListener) {}
            override fun updateTooltip(tooltip:String) {}
            override fun updatePlaybackStatus(status:OSPlaybackStatus) {}
            override fun isSupported()=true
            override fun isReady()=false
            override fun removeTray() {}
            override fun close() {}
        }
        assertFalse(shouldHideOnClose(true,unavailable),"A failed tray installation must not hide the only usable window")
        assertFalse(shouldHideOnClose(false,Tray()))
        assertTrue(shouldHideOnClose(true,Tray()))
        val settings=DesktopSettings(closeToTray=true,globalShortcutsEnabled=true)
        val restored=HostSnapshot().withSettings(DesktopSettings.fromJson(settings.toJson()))
        assertTrue(restored.closeToTray&&restored.globalShortcutsEnabled)
        assertEquals(settings,DesktopSettings.from(restored))
    }
}
