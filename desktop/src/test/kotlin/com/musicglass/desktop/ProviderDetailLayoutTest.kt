@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.*

class ProviderDetailLayoutTest {
    private val song=ProviderHomeCard("A real song","Artist",null,videoId="abcdefghijk")
    @Test fun onlinePlaylistsAndAlbumsUseTheImmersivePageAndKeepPagination() {
        for(id in listOf("VLplaylist","MPREalbum"))withOffscreenUi { ui->
            val scene=ImageComposeScene(1440,900,Density(1f),ui) {
                RiffTheme(true) {
                    CatalogBrowserStage(CatalogScreenState("A collection","Artist",null,emptyList(),
                        PageState.Ready(listOf(song,song),"next-page"),DesktopCommand.BrowseProvider(id)),{})
                }
            }
            try {
                repeat(20){Snapshot.sendApplyNotifications();yield();scene.render(it*16_666_667L).close()}
                fun nodes(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::nodes)
                val all=scene.semanticsOwners.flatMap{nodes(it.unmergedRootSemanticsNode)}
                assertTrue(all.any{it.config.getOrNull(SemanticsProperties.TestTag)=="collection_cover"})
                assertTrue("Load more" in scene.renderedText())
                assertTrue(scene.renderedText().count{it==song.title}==2,"Repeated playlist occurrences remain visible")
                assertFalse(scene.renderedText().any{it.startsWith("Play loaded tracks")})
            }finally{scene.close()}
        }
    }
    @Test fun episodeOnlyChannelPagesAreNotPresentedAsArtists()=withOffscreenUi { ui->
        val scene=ImageComposeScene(1440,900,Density(1f),ui) {
            RiffTheme(true) {
                CatalogBrowserStage(CatalogScreenState("A podcast","Episodes",null,emptyList(),
                    PageState.Ready(listOf(song.copy(kind=CatalogKind.Episode))),DesktopCommand.BrowseProvider("UCpodcast")),{})
            }
        }
        try {
            repeat(20){Snapshot.sendApplyNotifications();yield();scene.render(it*16_666_667L).close()}
            assertTrue("A podcast" in scene.renderedText())
            assertTrue("A real song" in scene.renderedText())
            assertFalse("Top songs" in scene.renderedText())
        }finally{scene.close()}
    }
    @Test fun genreAndSearchRequestsRemainGenericBrowsePages() {
        assertNull(providerDetailKind(DesktopCommand.BrowseProvider("FEmusic_moods")))
        assertNull(providerDetailKind(DesktopCommand.BrowseProvider("VLplaylist",query="music")))
        assertNull(providerDetailKind(DesktopCommand.BrowseProvider("UCartist",radioVideoId="abcdefghijk")))
    }
}
