package com.musicglass.desktop

import com.musicglass.data.PageState
import org.junit.Test
import kotlin.test.*

class CollectionScreenStateTest {
    @Test fun loadedHeaderAndPageWorkWhenCollectionIsOutsideLegacyCatalogSlice() {
        val track=FixtureTracks.all.first().copy(id="outside",albumId="outside-album",artistId="outside-artist",album="Outside album",artist="Outside artist")
        val header=CollectionCard("outside-album","Outside album","Outside artist",1250,track)
        val snapshot=HostSnapshot(collectionId=header.id,collectionKind="album",collectionHeader=header,collectionTracks=listOf(track),collectionOffset=500,collectionCount=1250,collectionState=PageState.Ready(listOf(track)))
        val result=collectionScreenState(snapshot,DesktopCatalog(),"album",header.id)
        assertEquals("Outside album",result.title);assertEquals("Outside artist",result.subtitle)
        assertEquals(listOf(track),result.tracks);assertEquals(500,result.offset);assertEquals(1250,result.count)
        val stale=collectionScreenState(snapshot,DesktopCatalog(),"artist","another")
        assertEquals(PageState.NotFound,stale.page);assertTrue(stale.tracks.isEmpty());assertEquals("",stale.title)
    }
    @Test fun noCollectionStageOrPagingAdapterReadsAmbientHostState() {
        val root=java.io.File("src/main/kotlin/com/musicglass/desktop/ui/screens")
        for(name in listOf("CollectionStage.kt","ArtistStage.kt","CollectionState.kt")) {
            val source=java.io.File(root,name).readText()
            assertFalse(source.contains("LocalDesktopHost"),name)
            assertFalse(source.contains("LocalDesktopCatalog"),name)
        }
    }
}
