package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

class ScrobbleUiTest {
    @Test fun defaultHidesLastFmAndConnectClearsTheEphemeralToken()=withOffscreenUi {ui->
        val commands=mutableListOf<DesktopCommand>()
        val scene=ImageComposeScene(1280,1000,Density(1f),ui){RiffTheme(true){ScrobblingPanel(ScrobblingState(),{commands+=it})}}
        var frame=0L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();scene.render(frame++*16000000L).close();delay(10)}}
        fun nodes():List<SemanticsNode>{fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
            return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}}
        suspend fun click(label:String){val n=nodes().first{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(label)}
            scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons());frames()}
        try{frames();assertFalse(scene.renderedText().any{it.contains("Last.fm")});click("Connect ListenBrainz")
            val field=nodes().first{it.config.getOrNull(SemanticsProperties.TestTag)=="scrobble_token"}
            field.config[SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString("invented-fixture-token"));frames();click("Check and connect")
            val action=(commands.single() as DesktopCommand.Scrobble).action as ScrobbleAction.ConnectListenBrainz
            assertEquals("invented-fixture-token",action.token);assertFalse(commands.toString().contains(action.token));assertTrue(nodes().none{it.config.getOrNull(SemanticsProperties.TestTag)=="scrobble_token"})
        }finally{scene.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun disconnectRequiresConfirmationAndHistoryOffIsVisible()=withOffscreenUi {ui->
        val commands=mutableListOf<DesktopCommand>();val state=ScrobblingState(services=listOf(ScrobbleServiceView(ScrobbleService.ListenBrainz,true,"Fixture",true,pending=3)),historyOn=false)
        val scene=ImageComposeScene(1280,1000,Density(1f),ui){RiffTheme(true){ScrobblingPanel(state,{commands+=it})}}
        var frame=0L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();scene.render(frame++*16000000L).close();delay(10)}}
        fun nodes():List<SemanticsNode>{fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
            return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}}
        suspend fun click(label:String){val n=nodes().first{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(label)}
            scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons());frames()}
        try{frames();assertTrue(scene.renderedText().any{it.contains("Nothing is queued or sent")});click("Disconnect ListenBrainz");assertTrue(commands.isEmpty());click("Confirm disconnect");assertEquals(DesktopCommand.Scrobble(ScrobbleAction.Disconnect(ScrobbleService.ListenBrainz,true)),commands.single())}finally{scene.close()}
    }
}
