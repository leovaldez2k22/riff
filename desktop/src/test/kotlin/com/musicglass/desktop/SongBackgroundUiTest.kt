package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.Rule
import kotlin.test.*

class SongBackgroundUiTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    @Test fun menuOpensBackgroundForChosenTrackWithoutChangingQueueOrPlaying() {
        val host=hosts.create();val before=host.snapshot;val song=FixtureTracks.all.last()
        songActions(song,ActionContext(host::dispatch)).single{it.id=="background"}.run()
        assertEquals(InspectorTab.Background,host.snapshot.inspectorTab)
        assertEquals(song,host.snapshot.backgroundTrack)
        assertEquals(before.queueEntries,host.snapshot.queueEntries)
        assertEquals(before.playWhenReady,host.snapshot.playWhenReady)
        host.dispatch(DesktopCommand.ToggleInspector(InspectorTab.Queue))
        assertNull(host.snapshot.backgroundTrack)
    }
    @Test fun closedTabMakesNoRequestOpeningFetchesAndClosingCancels()=withOffscreenUi {ui->
        var tab by mutableStateOf(InspectorTab.Queue);var requests=0;var cancelled=false
        val lookup:BackgroundQuery={_,_,_->requests++;try {awaitCancellation()} finally {cancelled=true}}
        val scene=ImageComposeScene(360,700,Density(1f),ui){RiffTheme(true){InspectorPane(tab,FixtureTracks.all.first(),emptyList(),position=remember{mutableStateOf(0L)},onSelectTab={},onClose={},onPlayTrack={},onSeek={},backgroundLookup=lookup)}}
        var frame=0L
        suspend fun frames(){repeat(6){Snapshot.sendApplyNotifications();scene.render(frame++*16000000).close();delay(10)}}
        try {
            frames();assertEquals(0,requests)
            tab=InspectorTab.Background;frames();assertEquals(1,requests)
            assertTrue(scene.renderedText().any{it.startsWith("Looking up")})
            tab=InspectorTab.Queue;frames();assertTrue(cancelled);assertEquals(1,requests)
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun unavailableRetryAndExplicitSourceClickUseInjectedActions()=withOffscreenUi {ui->
        var requests=0;val opened=mutableListOf<String>()
        val lookup:BackgroundQuery={_,_,_->requests++;if(requests==1)SongBackground(BackgroundStatus.Unavailable) else SongBackground(BackgroundStatus.Found,
            SongFacts("T","A",null,null,emptyList(),"https://musicbrainz.org/recording/x",null))}
        val scene=ImageComposeScene(500,900,Density(1f),ui){RiffTheme(true){SongBackgroundPanel(FixtureTracks.all.first(),lookup,"en",{opened+=it})}}
        var frame=0L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();scene.render(frame++*16000000).close();delay(10)}}
        fun click(label:String) {
            fun find(n:SemanticsNode):SemanticsNode?=if(n.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text==label})n else n.children.firstNotNullOfOrNull(::find)
            val n=scene.semanticsOwners.firstNotNullOf{find(it.rootSemanticsNode)}
            scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons())
        }
        try {
            frames();assertEquals(1,requests);assertTrue(opened.isEmpty())
            click("Retry");frames();assertEquals(2,requests);assertTrue(opened.isEmpty())
            click("Open MusicBrainz");frames();assertEquals(listOf("https://musicbrainz.org/recording/x"),opened)
        }finally{scene.close()}
    }
    @Test fun everyNonemptySectionShowsAttributionAndSourceLinkIncludingNoArticle()=withOffscreenUi {ui->
        val song=SongFacts("T","A","2018",null,listOf("Writer"),"https://musicbrainz.org/recording/r-1",BackgroundArticle("T","A <b>song</b>","https://en.wikipedia.org/wiki/T","en",true))
        val artist=ArtistFacts("A",null,null,null,null,"https://musicbrainz.org/artist/x",null)
        val scene=ImageComposeScene(600,1100,Density(1f),ui){RiffTheme(true){androidx.compose.foundation.layout.Column {BackgroundContent(SongBackground(BackgroundStatus.Found,song,artist),{})}}}
        try {
            repeat(5){Snapshot.sendApplyNotifications();scene.render(it*16000000L).close();delay(10)}
            val text=scene.renderedText()
            assertEquals(2,text.count{it=="Facts: MusicBrainz"});assertEquals(2,text.count{it=="Open MusicBrainz"})
            assertTrue("A <b>song</b>" in text);assertTrue("Wikipedia (en) · fallback language" in text)
            assertTrue("Open Wikipedia article" in text);assertTrue("No Wikipedia article found." in text)
        }finally{scene.close()}
    }
}
