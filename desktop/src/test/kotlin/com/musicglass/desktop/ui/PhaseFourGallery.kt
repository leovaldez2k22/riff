package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Recovery R4.1: the phase's gallery, and the motion strip renderer every step's motion images use. A strip shows a
 * moment at 0, 25, 50 and 100 % of its duration, side by side, so a headless render can prove how something moves.
 */
internal object PhaseFourGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    /** The raster time of each strip, so the gallery's manifest can carry it like the other images. */
    val renderTimes = linkedMapOf<String, Long>()
    private const val STRIP_GAP = 8
    private const val STEP_MS = 8L

    /**
     * Renders [content] at each fraction of [durationMs] after `trigger` turns true, then joins them into one PNG.
     * [folder] is the step's gallery folder under the phase root; motion strips default to `01-motion`.
     */
    fun renderMotionStrip(name:String,size:IntSize,frames:List<Float> = listOf(0f,.25f,.5f,1f),durationMs:Int,
        folder:String = "01-motion",content:@Composable (trigger:Boolean) -> Unit):File = withOffscreenUi { ui ->
        val shots=mutableListOf<org.jetbrains.skia.Image>()
        var trigger by mutableStateOf(false)
        val scene=ImageComposeScene(size.width,size.height,Density(1f),ui){
            RiffTheme(false) { Box(Modifier.fillMaxSize().background(RiffColors.ink)) { content(trigger) } }
        }
        try {
            var clock=0L
            // Settle the resting layout first, then start the moment. The clock is advanced in 8 ms steps in real time,
            // because `riseIn`'s stagger and the animations' delays run on the scene's dispatcher.
            repeat(3) { Snapshot.sendApplyNotifications(); scene.render(clock).close(); clock+=16_000_000L; kotlinx.coroutines.delay(8) }
            trigger=true
            var elapsed=0L
            for(fraction in frames){
                val target=(durationMs*fraction).toLong()
                while(elapsed<target){ clock+=STEP_MS*1_000_000L; Snapshot.sendApplyNotifications(); scene.render(clock).close(); elapsed+=STEP_MS; kotlinx.coroutines.delay(STEP_MS) }
                shots.add(scene.render(clock))
                clock+=1_000_000L; kotlinx.coroutines.delay(STEP_MS)
            }
        } finally { scene.close() }
        join(name,shots,size,folder)
    }

    /** Draws the frames side by side with [STRIP_GAP] between them and writes the PNG. */
    private fun join(name:String,shots:List<org.jetbrains.skia.Image>,size:IntSize,folder:String):File = withOffscreenUi { ui ->
        val bitmaps=shots.map{it.toComposeImageBitmap()}
        val width=size.width*shots.size+STRIP_GAP*(shots.size-1)
        val scene=ImageComposeScene(width,size.height,Density(1f),ui){
            Box(Modifier.fillMaxSize().background(RiffColors.ink)) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    bitmaps.forEachIndexed { index,image->
                        drawImage(image,dstOffset=IntOffset(index*(size.width+STRIP_GAP),0))
                    }
                }
            }
        }
        try {
            val file=File(output,"$folder/$name-strip.png").apply{parentFile.mkdirs()}
            val start=System.nanoTime()
            scene.render(0L).use {image->image.encodeToData()!!.use {file.writeBytes(it.bytes)}}
            renderTimes[file.name]=System.nanoTime()-start
            println("RENDERED ${file.name}")
            shots.forEach{it.close()}
            file
        } finally { scene.close() }
    }

    /** The four moments Step 1 owns: press (M14), hover (M13), rise-in (M35) and a deeper page (M2). */
    fun render():List<File> {
        val files=mutableListOf<File>()
        val policy=MotionPolicy(reduced=false,scale=1f)
        files+=renderMotionStrip("M14-press",IntSize(520,96),durationMs=GlassMotion.pressMs){trigger->
            val source=remember{androidx.compose.foundation.interaction.MutableInteractionSource()}
            LaunchedEffect(trigger){
                if(trigger)source.emit(androidx.compose.foundation.interaction.PressInteraction.Press(Offset.Zero))
            }
            Box(Modifier.fillMaxSize().padding(12.dp)) {
                Row(Modifier.fillMaxWidth().height(56.dp).riffPressFeedback(source).background(RiffColors.raised, RoundedCornerShape(14.dp))
                    .padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                    RiffText("Cinnamon Girl",style=RiffText.body)
                }
            }
        }
        files+=renderMotionStrip("M13-hover",IntSize(220,220),durationMs=GlassMotion.pressMs){trigger->
            val wash=remember{androidx.compose.animation.core.Animatable(0f)}
            LaunchedEffect(trigger){
                if(trigger)wash.animateTo(1f,GlassMotion.timed(GlassMotion.pressMs,policy))
            }
            Box(Modifier.fillMaxSize().padding(12.dp)) {
                Box(Modifier.size(196.dp).clip(RoundedCornerShape(14.dp)).background(RiffColors.raised)
                    .hoverWash({RiffMotionTokens.hoverWash*wash.value},RoundedCornerShape(14.dp))) {
                    RiffText("Evening rotation",modifier=Modifier.align(Alignment.BottomStart).padding(12.dp))
                }
            }
        }
        files+=renderMotionStrip("M35-rise",IntSize(520,300),durationMs=700){trigger->
            if(trigger) Column(Modifier.fillMaxSize().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                repeat(4){index->
                    Box(Modifier.fillMaxWidth().height(56.dp).riseIn(index,"rise-$index").background(RiffColors.raised,RoundedCornerShape(14.dp)),
                        contentAlignment=Alignment.CenterStart) {
                        RiffText("Card ${index+1}",modifier=Modifier.padding(horizontal=16.dp))
                    }
                }
            }
        }
        files+=renderMotionStrip("M2-deeper",IntSize(520,300),durationMs=GlassMotion.screenMs){trigger->
            AnimatedContent(targetState=if(trigger)1 else 0,transitionSpec={RiffTransitions.page(1,policy)},label="deeper") {page->
                Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                    Box(Modifier.fillMaxSize(0.9f).background(if(page==0)Color(0xff9b385a) else Color(0xff234a75),RoundedCornerShape(14.dp)))
                    RiffText(if(page==0)"Home" else "Library",style=RiffText.largeTitle)
                }
            }
        }
        return files
    }
}