@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.*

/** Feature 28: a page that failed for want of a network offers Downloads, not a Retry that cannot work. */
class Feature28OfflinePageTest {
    private fun texts(content:@Composable ()->Unit):List<String> = withOffscreenUi{ui->
        val scene=ImageComposeScene(1000,600,Density(1f),ui){
            RiffTheme(true){CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){content()}}
        }
        try {
            repeat(10){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close();yield()}
            fun walk(n:SemanticsNode):List<SemanticsNode> =listOf(n)+n.children.flatMap(::walk)
            scene.semanticsOwners.flatMap{walk(it.unmergedRootSemanticsNode)}.flatMap{
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().map{t->t.text}+it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()}
        } finally { scene.close() }
    }

    @Test fun anOfflineFailureShowsTheOfflineStateOnEveryNetworkPage() {
        val offline=PageState.Failed("Podcasts unavailable (UnknownHostException)",true,offline=true)
        listOf<@Composable ()->Unit>(
            {PublicFeedStage("Podcasts",offline,{},DesktopCommand.LoadHome())},
            {CollectionStatus(CollectionScreenState("a","album","A","B",emptyList(),offline,0,0)){}},
            {RiffFailedPage(offline,"Radio",{},{},{})},
        ).forEach{page->
            val shown=texts(page)
            assertTrue(shown.any{"You're offline" in it},shown.toString())
            assertTrue(shown.any{"Go to Downloads" in it});assertTrue(shown.none{it=="Retry"})
        }
    }

    @Test fun aFailureOnAWorkingNetworkKeepsRetry() {
        val shown=texts{PublicFeedStage("Podcasts",PageState.Failed("Podcasts unavailable (IOException)",true),{},DesktopCommand.LoadHome())}
        assertTrue(shown.any{"Could not load Podcasts" in it});assertTrue(shown.none{"You're offline" in it})
    }

    @Test fun onlyAnUnreachableNetworkCountsAsOffline() {
        assertTrue(isOfflineFailure(java.io.IOException("lookup",java.net.UnknownHostException("music.youtube.com"))))
        assertFalse(isOfflineFailure(java.io.IOException("HTTP 500")))
    }
}
