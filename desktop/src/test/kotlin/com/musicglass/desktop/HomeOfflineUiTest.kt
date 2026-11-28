package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

class HomeOfflineUiTest {
    @Test fun theOfflineHomeErrorOffersDownloadsAndRetry()=withOffscreenUi {ui->
        val commands=mutableListOf<DesktopCommand>()
        val state=HomeScreenState(PageState.Failed("Home feed unavailable (UnknownHostException)",true),emptyList(),null,emptyList(),false,emptyList(),"guest",emptyList(),"guest",true,true)
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){HomeStage(state,{commands+=it},null)}}
        try {
            var frame=0L
            suspend fun frames(){repeat(10){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();delay(10)}}
            frames()
            assertTrue("Go to Downloads" in scene.renderedText(),"the offline error offers Downloads")
            assertTrue("You're offline" in scene.renderedText())
        } finally {scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun anOnlineFailureDoesNotOfferDownloads()=withOffscreenUi {ui->
        val state=HomeScreenState(PageState.Failed("Home feed unavailable (IllegalStateException)",true),emptyList(),null,emptyList(),false,emptyList(),"guest",emptyList(),"guest",true,false)
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){HomeStage(state,{},null)}}
        try {
            var frame=0L
            repeat(10){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();delay(10)}
            assertFalse("Go to Downloads" in scene.renderedText())
            assertTrue("Retry" in scene.renderedText())
        } finally {scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
