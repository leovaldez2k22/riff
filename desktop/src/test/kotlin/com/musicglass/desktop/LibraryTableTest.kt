package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.Density
import com.musicglass.data.TrackSort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class LibraryTableTest {
    @Test fun hundredThousandIdentitiesDecodeOnlyVisiblePagesAndRevisionReloadsThem() {
        val calls=java.util.concurrent.CopyOnWriteArrayList<Int>()
        val source=object:LibraryPageSource {
            override val revisions=MutableStateFlow(0L)
            override fun identities(sort:TrackSort,descending:Boolean)=List(100000){"id-$it"}
            override fun page(sort:TrackSort,descending:Boolean,offset:Int,limit:Int):List<LibraryTableRecord> {
                calls+=offset
                Thread.sleep(80)
                return List(minOf(limit,100000-offset)){n->LibraryTableRecord(FixtureTracks.all.first().copy(id="id-${offset+n}",title="Track ${offset+n}"),0)}
            }
            override fun tracks(ids:List<String>)=ids.map{FixtureTracks.all.first().copy(id=it)}
        }
        val scene=ImageComposeScene(1200,700,Density(1f),Dispatchers.Unconfined){RiffTheme(true){LibraryTable(source,{},Modifier.fillMaxSize())}}
        var frame=0L
        fun waitFor(condition:()->Boolean){val end=System.nanoTime()+10_000_000_000;while(!condition()){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();check(System.nanoTime()<end){"Visible page did not load"};Thread.sleep(10)}}
        try {
            waitFor{calls.isNotEmpty()&&scene.renderedText().let{text->"Track 0" in text&&text.none{it=="Loading…"}}};assertEquals(listOf(0),calls.toList(),"Concurrent visible rows must share one metadata request")
            val prior=calls.size;source.revisions.value=1
            waitFor{calls.size>prior&&scene.renderedText().let{text->"Track 0" in text&&text.none{it=="Loading…"}}};assertTrue(calls.all{it==0})
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
