package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import com.musicglass.data.LibraryCollectionKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class CollectionGridTest {
    @Test fun largeCollectionInventoryDecodesOnlyVisiblePagesAndInvalidatesOnMetadataChange() {
        val requests=java.util.concurrent.CopyOnWriteArrayList<List<String>>()
        val source=object:CollectionPageSource {
            override val revisions=MutableStateFlow(0L)
            override fun identities(kind:LibraryCollectionKind,artistId:String?)=List(100000){"collection-$it"}
            override fun records(kind:LibraryCollectionKind,ids:List<String>):List<CollectionCard> {
                requests+=ids
                Thread.sleep(80)
                return ids.map{CollectionCard(it,it,"Artist",1,FixtureTracks.all.first())}
            }
        }
        val scene=ImageComposeScene(1200,700,Density(1f),Dispatchers.Unconfined){RiffTheme(true){LibraryCollectionGrid(source,LibraryCollectionKind.ALBUM,{},Modifier.fillMaxSize())}}
        var frame=0L
        fun waitFor(condition:()->Boolean){val end=System.nanoTime()+10_000_000_000;while(!condition()){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();check(System.nanoTime()<end){"Collection page did not load"};Thread.sleep(10)}}
        try {
            waitFor{requests.isNotEmpty()&&scene.renderedText().let{text->text.any{it.startsWith("collection-")}&&text.none{it=="Loading…"}}};assertEquals(1,requests.size);assertEquals(64,requests.single().size)
            val prior=requests.size;source.revisions.value++
            waitFor{requests.size>prior&&scene.renderedText().let{text->text.any{it.startsWith("collection-")}&&text.none{it=="Loading…"}}};assertTrue(requests.all{it.size<=64})
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
