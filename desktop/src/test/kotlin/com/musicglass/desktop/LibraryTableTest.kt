package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.TrackSort
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class LibraryTableTest {
    @Test fun hundredThousandIdentitiesDecodeOnlyVisiblePagesAndRevisionReloadsThem()=withOffscreenUi {ui->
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
        val scene=ImageComposeScene(1200,700,Density(1f),ui){RiffTheme(true){LibraryTable(source,{},Modifier.fillMaxSize())}}
        var frame=0L
        suspend fun waitFor(condition:()->Boolean){val end=System.nanoTime()+10_000_000_000;while(!condition()){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();check(System.nanoTime()<end){"Visible page did not load"};delay(10)}}
        try {
            waitFor{calls.isNotEmpty()&&scene.renderedText().let{text->"Track 0" in text&&text.none{it=="Loading…"}}};assertEquals(listOf(0),calls.toList(),"Concurrent visible rows must share one metadata request")
            val prior=calls.size;source.revisions.value=1
            waitFor{calls.size>prior&&scene.renderedText().let{text->"Track 0" in text&&text.none{it=="Loading…"}}};assertTrue(calls.all{it==0})
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    /** Recovery R3.7: a small table over three fixture songs with a recording dispatcher. */
    private class Rig(val scene:ImageComposeScene,val commands:MutableList<DesktopCommand>,val sorts:MutableList<Pair<TrackSort,Boolean>>) {
        var frame=0L
        suspend fun waitFor(condition:()->Boolean,what:String){val end=System.nanoTime()+10_000_000_000
            while(!condition()){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();check(System.nanoTime()<end){"$what: ${scene.renderedText()}"};delay(10)}}
        fun nodes():List<SemanticsNode>{fun walk(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap{walk(it.rootSemanticsNode)}}
        fun descriptions()=nodes().flatMap{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()}.map{it.toString()}
        fun node(description:String)=nodes().first{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any{line->line.toString()==description}}
        fun click(description:String){val at=node(description).boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press,at,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,at,buttons=PointerButtons())}
        fun move(at:Offset)=scene.sendPointerEvent(PointerEventType.Move,at)
    }

    private fun withTable(block:suspend (Rig)->Unit)=withOffscreenUi { ui->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val songs=FixtureTracks.all.take(3)
        val sorts=java.util.concurrent.CopyOnWriteArrayList<Pair<TrackSort,Boolean>>()
        val source=object:LibraryPageSource {
            override val revisions=MutableStateFlow(0L)
            override fun identities(sort:TrackSort,descending:Boolean):List<String> {sorts+=sort to descending;return songs.map{it.id}}
            override fun page(sort:TrackSort,descending:Boolean,offset:Int,limit:Int)=songs.drop(offset).take(limit).map{LibraryTableRecord(it,1_700_000_000_000L)}
            override fun tracks(ids:List<String>)=songs.filter{it.id in ids}
        }
        val commands=java.util.concurrent.CopyOnWriteArrayList<DesktopCommand>()
        val scene=ImageComposeScene(1200,700,Density(1f),ui){RiffTheme(true){LibraryTable(source,{commands+=it},Modifier.fillMaxSize())}}
        val rig=Rig(scene,commands,sorts)
        try{
            rig.waitFor({scene.renderedText().any{it=="Cinnamon Girl"}}, "the first page loads")
            block(rig)
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun clickingArtistSortsAscendingThenDescending()=withTable { r->
        assertTrue("Sorted ascending" in r.descriptions(), "Title starts sorted ascending: ${r.descriptions()}")
        assertFalse("Sorted descending" in r.descriptions())
        r.click("Sort by Artist, ascending")
        r.waitFor({r.sorts.contains(TrackSort.ARTIST to false)},"Artist ascending is requested")
        r.click("Sort by Artist, descending")
        r.waitFor({r.sorts.contains(TrackSort.ARTIST to true)},"Artist descending is requested")
        assertTrue("Sorted descending" in r.descriptions(), "the arrow follows the order: ${r.descriptions()}")
        r.click("Sort by Artist, ascending")
        r.waitFor({r.sorts.count{it==(TrackSort.ARTIST to false)}>=2},"a third click returns to ascending")
        assertTrue("Sorted ascending" in r.descriptions(), "the arrow follows the order again: ${r.descriptions()}")
    }

    @Test fun hoverShowsPlayAndMoreAndMovingAwayHidesThem()=withTable { r->
        assertFalse("Play Cinnamon Girl" in r.descriptions(), "no row buttons before hovering")
        val row=r.nodes().first{it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{line->line.text=="Cinnamon Girl"}}.boundsInRoot.center
        r.move(row)
        r.waitFor({"Play Cinnamon Girl" in r.descriptions()},"hover shows the row's Play button")
        assertTrue("More actions" in r.descriptions(), "hover shows More: ${r.descriptions()}")
        r.click("Play Cinnamon Girl")
        r.waitFor({r.commands.any{it is DesktopCommand.PlayTrack}},"Play dispatches PlayTrack")
        r.move(Offset(1190f,690f))
        r.waitFor({"Play Cinnamon Girl" !in r.descriptions()},"leaving the row hides the buttons")
    }

    @Test fun doubleClickingARowPlaysIt()=withTable { r->
        val row=r.nodes().first{it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{line->line.text=="Cinnamon Girl"}}.boundsInRoot.center
        r.move(row)
        val base=System.currentTimeMillis()
        r.scene.sendPointerEvent(PointerEventType.Press,row,timeMillis=base,buttons=PointerButtons(isPrimaryPressed=true))
        r.scene.sendPointerEvent(PointerEventType.Release,row,timeMillis=base+40,buttons=PointerButtons())
        r.scene.sendPointerEvent(PointerEventType.Press,row,timeMillis=base+80,buttons=PointerButtons(isPrimaryPressed=true))
        r.scene.sendPointerEvent(PointerEventType.Release,row,timeMillis=base+120,buttons=PointerButtons())
        r.waitFor({r.commands.any{command->command is DesktopCommand.PlayTrack&&command.track.id==FixtureTracks.cinnamonGirl.id}},"a double click plays the row")
    }
}
