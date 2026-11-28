package com.musicglass.desktop

import com.musicglass.data.PageState
import java.util.concurrent.TimeUnit
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** R3.20 D6: a tapped song starts at once, even while its collection is still loading. */
class CollectionTapHostTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()

    @Test fun aTappedSongInAStillLoadingCollectionPlaysAtOnce() {
        val host=hosts.create()
        host.awaitIdle().get(20,TimeUnit.SECONDS)
        val loaded=(0 until 100).map{FixtureTracks.cinnamonGirl.copy(id="youtube:c%010d".format(it),title="Song $it",sourcePath=null)}
        val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
        context.mutableState.value=context.snapshot.copy(collectionKind="album",collectionId="alb-1",collectionTracks=loaded,
            collectionState=PageState.Loading,collectionCount=300)
        val picked=loaded[50]
        host.dispatch(DesktopCommand.PlayTrack(picked))
        val end=System.nanoTime()+20_000_000_000
        while(host.snapshot.currentTrack.id!=picked.id){
            check(System.nanoTime()<end){"the tapped song did not become current at once"}
            Thread.sleep(10)
        }
        assertEquals(picked.id,host.snapshot.queueEntries.first{it.queueId==host.snapshot.currentEntryId}.song.id)
        assertEquals(PageState.Loading,host.snapshot.collectionState,"the collection was still loading its first page")
    }
}
