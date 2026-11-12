@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.input.key.*
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

class SongShareUiTest {
    @Test fun keyboardCopyUsesTheClipboardPortAndReportsSuccess()=copyCase(false)
    @Test fun clipboardFailureNeverReportsSuccess()=copyCase(true)
    private fun copyCase(fail:Boolean)=withOffscreenUi {ui->
        var copied:AnnotatedString?=null;val commands=mutableListOf<DesktopCommand>()
        val clipboard=object:ClipboardManager {override fun getText()=copied;override fun setText(annotatedString:AnnotatedString){if(fail)error("Fake clipboard unavailable");copied=annotatedString}}
        val scene=ImageComposeScene(800,600,Density(1f),ui){CompositionLocalProvider(LocalClipboardManager provides clipboard){RiffTheme(true){
            val copy=rememberSongLinkCopy{commands+=it};RiffMenuPopup(songLinkActions(EmptyDesktopTrack.copy(id="youtube:Ab-_12345cd",title="Song",artist="Artist"),copy)){}
        }}}
        try{repeat(8){Snapshot.sendApplyNotifications();scene.render(it*16000000L).close();delay(10)}
            scene.sendKeyEvent(KeyEvent(Key.DirectionDown,KeyEventType.KeyDown));scene.sendKeyEvent(KeyEvent(Key.Enter,KeyEventType.KeyDown))
            assertEquals(if(fail)null else songShareText("Song","Artist","Ab-_12345cd",true),copied?.text)
            assertEquals(DesktopCommand.OsCapabilityNotice(if(fail)"Could not copy the song link"else"Song link copied"),commands.single())
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
