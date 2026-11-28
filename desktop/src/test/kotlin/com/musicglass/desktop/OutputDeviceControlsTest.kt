package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import java.io.File
import kotlin.test.*

class OutputDeviceControlsTest {
    @Test fun actualButtonsChooseStableIdsDefaultAndRefreshWithoutAWindow()=withOffscreenUi{ui->
        var selected by mutableStateOf<String?>("missing-device")
        val endpoints=listOf(AudioEndpoint("speaker-id","Speakers",true),AudioEndpoint("headset-id","Headphones"))
        val sent=mutableListOf<DesktopCommand>();var frame=0L
        val scene=ImageComposeScene(900,760,Density(1f),ui){RiffTheme(true){RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){
            OutputDeviceControls(selected,OutputDeviceState(endpoints,enumerated=true)){command->sent+=command;if(command is DesktopCommand.SetOutputDevice)selected=command.endpointId}
        }}}
        fun nodes(node:SemanticsNode):List<SemanticsNode> = listOf(node)+node.children.flatMap(::nodes)
        suspend fun frames(){repeat(4){Snapshot.sendApplyNotifications();yield();scene.render(++frame*16_000_000).close()}}
        fun click(text:String){val node=scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}.first{it.config.getOrNull(SemanticsProperties.Text)?.any{it.text==text}==true}
            scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons())}
        try{
            frames();assertTrue(scene.renderedText().any{it.startsWith("Selected device is unavailable")})
            click("Headphones");frames();assertEquals("headset-id",assertIs<DesktopCommand.SetOutputDevice>(sent.last()).endpointId)
            click("Speakers · Windows default");frames();assertEquals("speaker-id",assertIs<DesktopCommand.SetOutputDevice>(sent.last()).endpointId)
            click("Follow Windows default");frames();assertNull(assertIs<DesktopCommand.SetOutputDevice>(sent.last()).endpointId)
            click("Refresh audio outputs");frames();assertEquals(DesktopCommand.RefreshOutputDevices,sent.last())
            val file=File("../artifacts/desktop/phase7-output/settings.png").apply{parentFile.mkdirs()}
            scene.render(++frame*16_000_000).use{image->image.encodeToData()!!.use{file.writeBytes(it.bytes)}}
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
