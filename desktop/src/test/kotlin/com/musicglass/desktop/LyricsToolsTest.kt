@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import com.musicglass.data.*
import kotlinx.coroutines.yield
import org.junit.Test
import java.awt.datatransfer.*
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

class LyricsToolsTest {
    private val song=FixtureTracks.all.first().copy(scope=Scopes.LOCAL)
    private val lines=listOf(LyricLine(0,12000,"तुम ही हो",parts=listOf(LyricPart(0,6000,0,3),LyricPart(6000,12000,4,9)),knownEnd=true,romanized="tum hi ho"),LyricLine(12000,20000,"Second line",knownEnd=true))
    private val loaded=LyricsLoadState.Loaded(LyricsDocument("Fixture word source","",lines),200,documentId="fixture")
    private fun nodes(node:SemanticsNode):List<SemanticsNode> = listOf(node)+node.children.flatMap(::nodes)
    private fun text(node:SemanticsNode)=node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(""){it.text}
    private fun tap(scene:ImageComposeScene,label:String){
        // Recovery R3.8: the lyric tools are icons, so their words are content descriptions rather than text.
        fun description(node:SemanticsNode)=node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().map{it.toString()}
        val node=scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}.first{text(it)==label||label in description(it)}
        scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true))
        scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons())
    }
    @Test fun durableOffsetsShiftExactlyAndRejectReplacedDocuments(){
        val root=kotlin.io.path.createTempDirectory("riff-timing-").toFile()
        try{
            var identity=""
            SqliteLibraryRepository(root).use{store->
                val repo=SyncedLyricsRepository(store)
                val initial=assertIs<LyricsLoadState.Loaded>(repo.accept(song,"[00:01.00]First\n[00:02.00]Second","lrc","fixture",""));identity=initial.documentId
                val changed=repo.preferences(song,350,true,LyricsRomanMode.Both,identity)
                assertEquals(identity,changed.documentId)
                assertEquals(0,activeLyricLine(changed.document.lines,1649+changed.offsetMs))
                assertEquals(1,activeLyricLine(changed.document.lines,1650+changed.offsetMs))
                repeat(12){repo.nudge(song,100,identity)};assertEquals(1550,repo.cached(song)!!.offsetMs)
                repo.preferences(song,4950,true,LyricsRomanMode.Both,identity)
                assertEquals(5000,repo.nudge(song,100,identity).offsetMs)
            }
            SqliteLibraryRepository(root).use{store->
                val repo=SyncedLyricsRepository(store);assertEquals(5000,repo.cached(song)!!.offsetMs);assertEquals(LyricsRomanMode.Both,repo.cached(song)!!.romanMode)
                val replacement=assertIs<LyricsLoadState.Loaded>(repo.accept(song,"[00:01.00]Replacement","lrc","new source",""))
                assertNotEquals(identity,replacement.documentId)
                assertFailsWith<IllegalStateException>{repo.preferences(song,0,false,expectedDocumentId=identity)}
                assertEquals(5000,repo.cached(song)!!.offsetMs);assertNull(repo.cached(song.copy(scope=Scopes.GUEST)))
            }
        }finally{root.deleteRecursively()}
    }
    @Test fun sourceRomanizationSurvivesActualSqlite(){
        val root=kotlin.io.path.createTempDirectory("riff-roman-").toFile()
        try{SqliteLibraryRepository(root).use{store->
            val repo=SyncedLyricsRepository(store)
            val raw="""<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><body><div><p begin="0s" end="1s">사랑해<span ttm:role="x-roman">saranghae</span></p></div></body></tt>"""
            val result=assertIs<LyricsLoadState.Loaded>(repo.accept(song,raw,"ttml","fixture",""));repo.preferences(song,200,true,LyricsRomanMode.Both,result.documentId)
            val cached=repo.cached(song)!!
            assertEquals("saranghae",cached.document.lines.single().romanized);assertFalse(cached.document.lines.single().romanizedAuto)
            assertTrue(cached.document.lines.single().knownEnd);assertEquals(LyricsRomanMode.Both,cached.romanMode)
        }}finally{root.deleteRecursively()}
    }
    @Test fun blurPreferenceDefaultsOnAndRoundTripsThroughSettings(){
        assertTrue(DesktopSettings.fromJson(kotlinx.serialization.json.buildJsonObject{}).lyricsBlur)
        val state=HostSnapshot(lyricsBlur=false)
        val restored=HostSnapshot().withSettings(DesktopSettings.fromJson(DesktopSettings.from(state).toJson()))
        assertFalse(restored.lyricsBlur)
    }
    @Test fun focusFallbacksSelectionAndKeysMatchTheRules(){
        assertTrue(lyricsBlurOn(true,false,true,true,false))
        for(a in listOf(listOf(false,false,true,true,false),listOf(true,true,true,true,false),listOf(true,false,false,true,false),listOf(true,false,true,false,false),listOf(true,false,true,true,true)))assertFalse(lyricsBlurOn(a[0],a[1],a[2],a[3],a[4]))
        assertEquals(0f,lyricLineBlur(3,3,true,true).value);assertEquals(RiffLyrics.blurNear,lyricLineBlur(4,3,false,true));assertEquals(RiffLyrics.blurFar,lyricLineBlur(8,3,false,true));assertEquals(0f,lyricLineBlur(8,3,false,false).value)
        assertEquals(2..6,lyricShareSelection(2,9,10));assertEquals(3..7,lyricShareSelection(7,0,10))
        assertNull(lyricShareText(LyricLine(0,1000,"",gap=true)))
        assertEquals("backing",lyricShareText(LyricLine(0,1000," ",backing=LyricBacking(0,1000,"backing"))))
        assertNull(lyricsOffsetKey(Key.LeftBracket,false));assertEquals(-100L,lyricsOffsetKey(Key.LeftBracket,true));assertEquals(100L,lyricsOffsetKey(Key.RightBracket,true))
        assertEquals("Word timing",lyricsSyncLevel(loaded.document));assertEquals(song.scope,lyricsPreferenceCommand(song,loaded,100).expectedScope);assertEquals("fixture",lyricsPreferenceCommand(song,loaded,100).expectedDocumentId)
    }
    @Test fun tenSecondsOfWordProgressDoNotRecomposeLines()=withOffscreenUi{ui->for(reduced in listOf(false,true)){
        val position=mutableLongStateOf(1000);val counts=mutableMapOf<Int,Int>();val observer:(Int)->Unit={counts[it]=(counts[it]?:0)+1};val clock:()->Long={position.longValue}
        val scene=ImageComposeScene(800,760,Density(1f),ui){RiffTheme(reduced){LyricsPanel(song,loaded,loaded,clock,{},{_,_->},{},onLineComposition=observer)}}
        var frame=0L
        suspend fun tick(){Snapshot.sendApplyNotifications();yield();scene.render(++frame*16_666_667).close()}
        try{
            repeat(60){tick()};val initial=counts.toMap()
            repeat(600){position.longValue=1000+it*1000L/60;tick()}
            assertEquals(initial,counts,"Word fill reads the clock in draw, not composition")
            position.longValue=12500;repeat(8){tick()}
            assertTrue(counts[0]!!>initial[0]!!);assertTrue(counts[1]!!>initial[1]!!)
            File("../artifacts/desktop/phase8-complete/recomposition-${if(reduced)"reduced"else"full"}.txt").apply{parentFile.mkdirs();writeText("600 frames at 60 Hz; before=$initial; after word progress=$initial; after boundary=$counts\n")}
        }finally{scene.close()}
    }}
    @Test fun replacingThePresentationClockUpdatesBackingVocalFocus()=withOffscreenUi{ui->
        val document=LyricsDocument("fixture","",listOf(LyricLine(0,10000,"Lead",backing=LyricBacking(5000,7000,"Backing"),knownEnd=true)))
        val value=LyricsLoadState.Loaded(document)
        var clock by mutableStateOf<()->Long>({1000})
        val scene=ImageComposeScene(900,850,Density(1f),ui){RiffTheme(true){LyricsPanel(song,value,value,clock,{},{_,_->},{})}}
        var frame=0L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();yield();scene.render(++frame*16_666_667).close()}}
        fun backingAlpha():Float {
            val node=scene.semanticsOwners.flatMap{nodes(it.unmergedRootSemanticsNode)}.first{text(it)=="Backing"}
            val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
            return layouts.single().layoutInput.style.color.alpha
        }
        try{frames();val before=backingAlpha();clock={6000};frames();assertTrue(backingAlpha()>before+.3f)}finally{scene.close()}
    }
    @Test fun miniBothReservesOneLineForEachFormWhenTheTextIsLong()=withOffscreenUi{ui->
        val original="Original ".repeat(20).trim();val roman="Roman ".repeat(20).trim()
        val value=LyricsLoadState.Loaded(LyricsDocument("fixture","",listOf(LyricLine(0,10000,original,romanized=roman))),romanMode=LyricsRomanMode.Both)
        val scene=ImageComposeScene(360,40,Density(1f),ui){RiffTheme(true){LyricsPanel(song,value,value,{1000},{},{_,_->},{},surface=LyricsSurface.Mini)}}
        try{
            repeat(8){Snapshot.sendApplyNotifications();yield();scene.render(it*16_666_667L).close()}
            for(form in listOf(original,roman)){
                val node=scene.semanticsOwners.flatMap{nodes(it.unmergedRootSemanticsNode)}.first{text(it)==form}
                val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts));assertEquals(1,layouts.single().lineCount)
                assertTrue(node.boundsInRoot.height>0&&node.boundsInRoot.bottom<=40)
            }
        }finally{scene.close()}
    }
    @Test fun actualPanelCyclesModesAndTimingPopupHandlesKeys()=withOffscreenUi{ui->
        var value by mutableStateOf(loaded);val nudges=mutableListOf<Long>();val clock:()->Long={1000}
        val scene=ImageComposeScene(900,850,Density(1f),ui){RiffTheme(true){LyricsPanel(song,value,value,clock,{},{offset,mode->value=value.copy(offsetMs=offset,romanMode=mode)},{},onNudge={nudges+=it;value=value.copy(offsetMs=value.offsetMs+it)})}}
        var frame=0L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();yield();scene.render(++frame*16_666_667).close()}}
        try{
            frames();tap(scene,"Romanisation: Original");frames();assertEquals(LyricsRomanMode.Romanized,value.romanMode)
            tap(scene,"Romanisation: Romanized");frames();assertEquals(LyricsRomanMode.Both,value.romanMode)
            tap(scene,"Romanisation: Both");frames();assertEquals(LyricsRomanMode.Original,value.romanMode)
            tap(scene,"Lyrics timing: +0.2 s");frames();assertTrue(scene.renderedText().contains("Word timing"))
            scene.sendKeyEvent(KeyEvent(key=Key.RightBracket,type=KeyEventType.KeyDown,isAltPressed=true));frames();assertEquals(listOf(100L),nudges)
            assertEquals(300L,value.offsetMs)
            val slider=scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}.single {
                "Lyrics offset" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }
            val setOffset=assertNotNull(slider.config.getOrNull(SemanticsActions.SetProgress)?.action)
            assertTrue(setOffset(500f));frames();assertEquals(500L,value.offsetMs)
            tap(scene,"Reset");frames();assertEquals(DESKTOP_LYRICS_OFFSET_MS,value.offsetMs)
            scene.sendKeyEvent(KeyEvent(key=Key.Escape,type=KeyEventType.KeyDown));frames();assertFalse(scene.renderedText().contains("Lyrics timing"))
        }finally{scene.close()}
    }
    @Test fun identicalPlainLinesKeepTheirOwnSelectionPositions()=withOffscreenUi{ui->
        val plain=LyricsLoadState.Loaded(LyricsDocument("plain","",List(3){LyricLine(-1,-1,"Echo")}))
        val scene=ImageComposeScene(900,850,Density(1f),ui){RiffTheme(true){LyricsPanel(song,plain,plain,{0},{},{_,_->},{})}}
        var frame=0L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();yield();scene.render(++frame*16_666_667).close()}}
        fun choose(last:Boolean){
            val values=scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}.filter{text(it)=="Echo"}
            val node=if(last)values.last()else values.first()
            scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons())
        }
        try{frames();tap(scene,"Select lines");frames();choose(false);frames();choose(true);frames()
            val descriptions=scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}.flatMap{n->n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()}.map{it.toString()}
            assertTrue("Share 3 lines" in descriptions,"the share tool names the count: $descriptions")}finally{scene.close()}
    }
    @Test fun fourShareLooksRenderAndMemoryClipboardAcceptsImages()=withOffscreenUi{_->
        val root=kotlin.io.path.createTempDirectory("riff-share-").toFile()
        try{
            val evidence=File("../artifacts/desktop/phase8-complete/cards").apply{mkdirs()}
            for(look in LyricCardLook.entries){
                val file=renderShareImage(lines,song,look,root);val image=ImageIO.read(file)
                assertEquals(1080,image.width);assertEquals(1080,image.height);assertNotEquals(image.getRGB(0,0),image.getRGB(1000,1000))
                file.copyTo(File(evidence,"${look.name}.png"),overwrite=true)
                val clipboard=Clipboard("memory only");clipboard.setContents(LyricImageTransferable(image),null)
                assertTrue(clipboard.isDataFlavorAvailable(DataFlavor.imageFlavor));assertSame(image,clipboard.getData(DataFlavor.imageFlavor))
                assertFailsWith<UnsupportedFlavorException>{clipboard.getData(DataFlavor.stringFlavor)}
            }
            val longFile=renderShareImage(List(5){LyricLine(0,1000,"語".repeat(300))},song,LyricCardLook.Dark,root);val image=ImageIO.read(longFile);assertTrue(image.height>1080);longFile.copyTo(File(evidence,"Long.png"),overwrite=true)
            assertFailsWith<IllegalArgumentException>{renderShareImage(List(6){lines.first()},song,LyricCardLook.Dark,root)}
            repeat(10){renderShareImage(lines,song,LyricCardLook.Dark,root)};assertEquals(12,root.listFiles()!!.size)
            assertTrue(java.awt.Window.getWindows().isEmpty())
        }finally{root.deleteRecursively()}
    }
    @Test fun sharingUiUsesInjectedActionsAndReportsCancellation()=withOffscreenUi{ui->
        val root=kotlin.io.path.createTempDirectory("riff-share-ui-").toFile();var copies=0;var saves=0;var failCopy=false
        val actions=object:LyricsShareActions{
            override fun copy(file:File){check(java.awt.EventQueue.isDispatchThread());assertNotNull(ImageIO.read(file));if(failCopy)throw java.io.IOException("clipboard unavailable");copies++}
            override fun save(file:File,suggested:String):Boolean{check(java.awt.EventQueue.isDispatchThread());assertTrue(suggested.endsWith(".png"));saves++;return false}
        }
        val scene=ImageComposeScene(800,600,Density(1f),ui){CompositionLocalProvider(LocalLyricsShareActions provides actions,LocalLyricsShareDirectory provides root){RiffTheme(true){Box(Modifier.fillMaxSize()){LyricsShareTools(lines,song){}}}}}
        var frame=0L
        // Bounded by wall time, not a frame count: image preparation runs off the UI thread and is slower under a loaded lane.
        suspend fun until(label:String){val end=System.nanoTime()+20_000_000_000L;while(System.nanoTime()<end){Snapshot.sendApplyNotifications();yield();scene.render(++frame*16_666_667).close();if(scene.renderedText().contains(label))return;Thread.sleep(2)};fail("Missing $label: ${scene.renderedText()}")}
        try{
            until("Copy image")
            // 25 November 2026 (lane flake): the preview loads off the UI thread and pushes the buttons down when it lands.
            // A tap aimed from a frame drawn before it arrived missed the button, so wait for the preview, then draw once more.
            val previewEnd=System.nanoTime()+20_000_000_000L
            while(scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}.none{"Lyric card preview" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()}){
                assertTrue(System.nanoTime()<previewEnd,"The share preview never appeared");Snapshot.sendApplyNotifications();yield();scene.render(++frame*16_666_667).close();Thread.sleep(2)}
            scene.render(++frame*16_666_667).close()
            tap(scene,"Copy image");until("Image copied");assertEquals(1,copies)
            scene.render(++frame*16_666_667).use{image->image.encodeToData()!!.use{File("../artifacts/desktop/phase8-complete/share-popup.png").apply{parentFile.mkdirs();writeBytes(it.bytes)}}}
            tap(scene,"Save as…");until("Save cancelled");assertEquals(1,saves)
            failCopy=true;tap(scene,"Copy image");until("Could not copy image. Try again.")
            failCopy=false;tap(scene,"Copy image");until("Image copied");assertEquals(2,copies)
            assertTrue(root.listFiles()!!.all{it.name.startsWith("riff-lyrics-")});assertTrue(java.awt.Window.getWindows().isEmpty())
        }finally{scene.close();root.deleteRecursively()}
    }
}
