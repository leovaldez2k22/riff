package com.musicglass.desktop
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*
class SignedInFeedUiTest {
 @Test fun podcastsDescribeTheActualOwnerAndCachedPagesDoNotClaimOffline()=withOffscreenUi{ui->
    var private by mutableStateOf(true)
    val scene=ImageComposeScene(1000,800,Density(1f),ui){RiffTheme(true){PodcastsStage(PageState.Ready(listOf(feedUiShelf(if(private)"Account shows"else"Public shows")),cached=true),{},personalized=private)}}
    var tick=0L
    suspend fun frames(){repeat(6){Snapshot.sendApplyNotifications();scene.render(tick++*16000000).close();delay(10)}}
    try{frames();assertTrue(scene.renderedText().contains("Shows and episodes for your YouTube Music account."));assertTrue(scene.renderedText().contains("Account shows"));assertFalse(scene.renderedText().any{it.contains("Offline")||it.contains("unavailable until")})
        private=false;frames();assertFalse(scene.renderedText().contains("Account shows"));assertTrue(scene.renderedText().contains("Public shows"));assertTrue(scene.renderedText().contains("Showing cached feed"))
    }finally{scene.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
 }
}
internal fun feedUiShelf(title:String)=ProviderHomeSection(title,listOf(ProviderHomeCard("Fixture show","Fixture artist",null,browseId="MPSPfixture",kind=CatalogKind.Podcast)))
