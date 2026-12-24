package com.musicglass.desktop

import kotlin.test.*
import org.junit.Test
import org.junit.Rule
import androidx.compose.ui.input.key.Key

class ShortcutRegistryTest {
    @Test fun registryHasUniqueChordsAndTypingNeverTriggersPlaybackOrArrows() {
        assertEquals(ShortcutRegistry.all.size,ShortcutRegistry.all.map{it.keys}.toSet().size)
        assertEquals(40,ShortcutRegistry.all.size)
        for(row in ShortcutRegistry.all) {
            assertEquals(row,ShortcutRegistry.find(row.keys,false))
            assertEquals(if(row.whenTyping)row else null,ShortcutRegistry.find(row.keys,true))
        }
        assertNull(ShortcutRegistry.find(KeyCombo(Key.Spacebar),true));assertNull(ShortcutRegistry.find(KeyCombo(Key.DirectionLeft),true))
        assertEquals("Ctrl+K",ShortcutRegistry.describe(ShortcutRegistry.all.first{it.id=="commands"}))
    }
    @Test fun f5RefreshesThePageAndSaysSo() {
        assertEquals("refresh",ShortcutRegistry.find(KeyCombo(Key.F5),false)?.id)
        assertNull(ShortcutRegistry.find(KeyCombo(Key.F5),true),"F5 does nothing while typing")
        val refresh=ShortcutRegistry.all.first{it.id=="refresh"}
        assertEquals("Refresh",refresh.label);assertEquals("F5",ShortcutRegistry.describe(refresh))
        val commands=mutableListOf<DesktopCommand>()
        assertTrue(ShortcutRegistry.execute("refresh",HostSnapshot(currentRoute=WorkspaceRoute.Home),0,{commands+=it}))
        assertEquals(DesktopCommand.RefreshPage,commands.single())
        // Owner, 20 November 2026: F5 and the top bar's Refresh reload whichever page is on screen.
        assertTrue(ShortcutRegistry.execute("refresh",HostSnapshot(currentRoute=WorkspaceRoute.Search),0,{commands+=it}))
        assertEquals(listOf<DesktopCommand>(DesktopCommand.RefreshPage,DesktopCommand.RefreshPage),commands)
    }
    @Test fun searchHasItsPhoneAliasesAndOneHelpRow() {
        assertEquals("search",ShortcutRegistry.find(KeyCombo(Key.F,ctrl=true),false)?.id)
        assertEquals("search",ShortcutRegistry.find(KeyCombo(Key.F,ctrl=true),true)?.id,"Ctrl+F also works while typing")
        assertEquals("search-slash",ShortcutRegistry.find(KeyCombo(Key.Slash),false)?.id)
        assertNull(ShortcutRegistry.find(KeyCombo(Key.Slash),true),"slash is a typed character")
        val search=ShortcutRegistry.helpRows().single{it.first=="Search"}
        assertEquals("Ctrl+F, /",search.second)
    }
    @Test fun offsetShortcutsAreScopedRelativeAndUnavailableWithoutLyrics() {
        val track=FixtureTracks.cinnamonGirl
        val loaded=LyricsLoadState.Loaded(LyricsDocument("fixture","",listOf(LyricLine(0,1000,"Text"))),documentId="doc")
        val state=HostSnapshot(currentTrack=track,lyricsTrackId=track.id,lyricsTrackScope=track.scope,lyricsState=loaded)
        val commands=mutableListOf<DesktopCommand>()
        assertTrue(ShortcutRegistry.execute("lyrics-offset-up",state,0,{commands+=it}))
        val command=assertIs<DesktopCommand.SetLyricsPreferences>(commands.single())
        assertEquals(100L,command.deltaMs);assertEquals("doc",command.expectedDocumentId);assertEquals(track.scope,command.expectedScope)
        assertFalse(ShortcutRegistry.execute("lyrics-offset-down",state.copy(lyricsTrackScope="guest"),0,{commands+=it}))
        assertFalse(ShortcutRegistry.execute("lyrics-offset-down",state.copy(lyricsState=LyricsLoadState.NoLyrics),0,{commands+=it}))
    }
    @Test fun everyRegistryActionReachesItsRealCommandOrUiHandler() {
        val state=HostSnapshot(currentTrack=FixtureTracks.cinnamonGirl.copy(id="youtube:Ab-_12345cd"),lyricsTrackId=FixtureTracks.cinnamonGirl.copy(id="youtube:Ab-_12345cd").id,lyricsTrackScope=FixtureTracks.cinnamonGirl.copy(id="youtube:Ab-_12345cd").scope,lyricsState=LyricsLoadState.Loaded(LyricsDocument("fixture","",listOf(LyricLine(0,1000,"Text"))),documentId="doc"),currentEntryId="peak-entry",replayPeak=ReplayPeakState("peak-entry","local","youtube:Ab-_12345cd",60000),volume=.5f,canNavigateBack=true,canNavigateForward=true)
        for(row in ShortcutRegistry.all) {
            val commands=mutableListOf<DesktopCommand>();var ui=0
            assertTrue(ShortcutRegistry.execute(row.id,state,45000,{commands.add(it)},onSearch={ui++},onOpen={ui++},onQuit={ui++},onHelp={ui++}),row.id)
            assertTrue(commands.isNotEmpty()||ui==1,row.id)
        }
        val commands=mutableListOf<DesktopCommand>()
        assertTrue(ShortcutRegistry.execute("escape",HostSnapshot(currentRoute=WorkspaceRoute.Discover),0,{commands.add(it)}))
        assertEquals(DesktopCommand.SetRoute(WorkspaceRoute.Home),commands.single())
    }
}
class SongActionsTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    @Test fun actionsHaveRealHostCommandsAndOneQueueAction() {
        val commands=mutableListOf<DesktopCommand>();var choose=false
        val song=FixtureTracks.cinnamonGirl.copy(id="youtube:Ab-_12345cd")
        val actions=songActions(song,ActionContext({commands.add(it)},"entry",4,{choose=true},false))
        assertEquals(listOf("Play next"),actions.filter{it.id=="queue"}.map{it.label},"one queue action")
        actions.forEach{it.run()}
        assertTrue(choose)
        assertTrue(commands.contains(DesktopCommand.PlayQueueEntry("entry",4)))
        assertTrue(commands.contains(DesktopCommand.AddTrackToQueue(song)))
        assertTrue(commands.contains(DesktopCommand.RemoveQueueEntry("entry")))
        assertTrue(commands.contains(DesktopCommand.ToggleSavedTrack(song)))
    }
    @Test fun addToQueuePreservesCurrentOccurrenceAndPausedPlayback() {
        val host=hosts.create();val before=host.state.value
        // A song the queue does not hold: an add, not the new "already queued moves to play next" rule.
        host.dispatch(DesktopCommand.AddTrackToQueue(FixtureTracks.all.last().copy(id="added-song",sourcePath="C:/music/added-song.flac",title="Added Song")))
        val after=host.state.value
        assertEquals(before.currentEntryId,after.currentEntryId);assertEquals(before.queueEntries.size+1,after.queueEntries.size)
        assertFalse(after.playWhenReady);assertFalse(after.isPlaying)
        assertEquals(after.queueEntries.size,after.queueEntries.map{it.queueId}.toSet().size)
    }
}
