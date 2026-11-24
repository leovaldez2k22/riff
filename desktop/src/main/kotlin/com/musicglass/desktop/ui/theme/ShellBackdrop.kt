package com.musicglass.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

/** How much of the artwork mesh remains under the living glow: enough for the song's colour, low enough to read the
 * glow as the owner's reference does (it was 100 % before Step 5b). */
internal const val SHELL_MESH_ALPHA = .14f

/**
 * The window's background (owner, 19 November 2026, Settings → Look & feel): [Wash] spreads the song's artwork across the
 * whole window, blurred, as in the owner's Home picture; [Glow] is the darker time-of-day glow of Step 5b.
 */
internal enum class ShellBackground(val key:String,val label:String,private val meshHex:String?=null) {
    Wash("wash","Artwork wash"),Glow("glow","Dark glow"),
    /*
     * Owner, 22 November 2026: the Gradients. Nightshade is an artwork wash the owner liked, sampled from their
     * screenshot; the other eight keep its layout in other colours. Each is a fixed 6x6 mesh drawn as the wash is.
     */
    Nightshade("nightshade","Nightshade","7e1146 3a0d2e 120f2c 260315 630a38 490628 3e0d34 0e0a1c 080610 0b0208 1a0510 1a010b 0e193c 141633 2a1240 3a1548 2a1946 0b1222 201f4f 2a1a4c 5e1952 491d59 2a1946 0c112d 2c0f31 2a143b 45205d 3a1a4a 2a0415 0d0510 1a0a20 20102c 2a1438 1e0c22 0d0003 080a09"),
    Aurora("aurora","Aurora","11564c 0a2323 06040b 0f071d 2c165a 331968 0e3446 09161d 070a0e 090511 190c31 1b0d36 0f2159 0d2432 12332f 161631 0e081c 090511 101e69 103240 1e5552 322d72 160d2f 06030a 0c1644 0e2534 152d38 201746 110a24 06030a 0a1124 102633 0d1b26 0b0917 07030b 06030a"),
    Ember("ember","Ember","652410 2a100c 07030a 19050f 560d21 640e25 421510 1d0b0c 10080c 0d040c 2d0815 320817 330b14 371713 4f2317 320e15 17050f 0d040c 330916 4c1f17 823721 731928 280814 06030a 230711 321112 471a17 410d1b 1e0611 06030a 17060e 290910 1e070e 12050d 07030a 06030a"),
    Lagoon("lagoon","Lagoon","0c4d69 081f2e 06040b 0a091d 181c5a 1b2168 0a2e49 081422 070912 080511 0f0f31 101136 091b40 0a2037 0e3049 0e1c3d 0a0b1f 070511 0a1943 0c2d49 155380 193b82 0d1637 06030a 08112e 0a1d34 0e2b49 122455 0b1029 06030a 080d1c 0a192d 091322 080a18 06040c 06030a"),
    Orchid("orchid","Orchid","541969 240c2e 07030b 190816 56163c 641a45 331354 180924 0c0513 0d050e 2d0c22 320e26 1f115c 230f42 39154b 361237 1b091b 0d050e 1c1369 301559 682482 822877 33102f 06030a 150d45 230f43 3b154d 501949 250c24 06030a 110827 220d3f 1a0a2f 140718 08040b 06030a"),
    Sunset("sunset","Sunset","653e17 2a1a0f 07040a 190712 56152b 641831 402527 1d1011 10070c 0d050d 2d0c1a 320d1c 2e1546 361725 4f211f 321225 170816 0d040d 2d1357 4a1f2f 823432 732755 280d25 06030a 1f0d3a 2e132d 451b2b 411536 1e0a1d 06030a 140821 230d33 1a0a26 110614 07030b 06030a"),
    Forest("forest","Forest","1c502e 0e2118 06040a 080f15 0e3537 0f3e3f 133322 0c1613 0b0a0c 07070e 0a1b20 0a1f23 10251e 1d2817 2b3b1c 122926 091217 07070e 102420 27371b 446931 216457 0c2226 06030a 0d1917 1a2516 233721 123837 0a191e 06030a 0c1010 162014 111711 090d12 06040b 06030a"),
    Wine("wine","Wine","590f26 260815 07030a 100511 310b26 390d2b 350c23 190613 0d050e 0a040c 1b0718 1e071a 1f0c2b 280c22 3c1128 210c25 100615 0a040c 1c0d31 37102b 641c43 471a51 190a22 06030a 140921 230a1d 330f27 281032 13081b 06030a 100613 1c0714 160611 0d0511 07030b 06030a"),
    Glacier("glacier","Glacier","395669 1a232e 06040b 100e1d 31305a 393868 24364f 121723 090a14 0a0711 1b1931 1e1c36 17254f 172643 233655 242540 13101f 0a0711 162457 1e345a 375582 4c5082 221f37 06030a 10183a 142140 243254 343356 1a1729 06030a 0b0e23 101939 0d132b 0e0c1a 07040c 06030a");
    /** The fixed 6x6 mesh of a gradient, row by row; null for the two that follow the song. */
    val mesh:IntArray? by lazy { meshHex?.split(' ')?.map{(0xFF000000.toInt()) or it.toInt(16)}?.toIntArray() }
    val gradient:Boolean get()=meshHex!=null
    companion object {
        fun of(key:String)=entries.firstOrNull{it.key==key}?:Wash
        val gradients get()=entries.filter{it.gradient}
    }
}

/**
 * The shell's backdrop: black, the song's artwork mesh at [SHELL_MESH_ALPHA], its readability scrim, then the living
 * glow (Step 5b) over the top third so it reads as the reference. Solid draws the glow alone (palette 1, no factors),
 * with no mesh, as the brief asks.
 */
@Composable internal fun ShellBackdrop(track:()->SongItem,quality:GlassQuality,glow:State<LivingGlow>?=null,modifier:Modifier=Modifier,
    background:ShellBackground=ShellBackground.Glow) {
    background.mesh?.let{preset->GradientBackdrop(preset,modifier);return}
    val current=track();val motion=LocalMotionPolicy.current
    val key=current.artworkKey?:current.id
    Crossfade(targetState=key to current.deckMesh,modifier=modifier.fillMaxSize(),
        animationSpec=GlassMotion.timed(GlassMotion.artworkMs,motion),label="shell artwork") { (_,mesh) ->
        val cells=remember(mesh){if(mesh.size==36)mesh.copyOf() else IntArray(36){current.dominantColor.toArgb()}}
        val image=remember(cells){opaqueArtworkBitmap(cells,6,6)}
        val scrim=remember(cells,background){if(background==ShellBackground.Wash)washScrim(cells) else desktopBackdropScrim(cells)}
        Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Color.Black)
            if(quality==GlassQuality.Solid){
                drawGlow(glow?.value?:LivingGlow(plumGlow,RiffOpacity.opaque))
            } else if(background==ShellBackground.Wash) {
                // The artwork's 6×6 colour mesh stretched over the window reads as a heavy blur of the cover; the scrim
                // keeps muted text and pink links at 4.6:1 over its lightest cell.
                drawImage(image,dstSize=IntSize(size.width.toInt().coerceAtLeast(1),size.height.toInt().coerceAtLeast(1)),
                    filterQuality=FilterQuality.High)
                drawRect(Color.Black.copy(alpha=scrim))
            } else {
                drawImage(image,dstSize=IntSize(size.width.toInt().coerceAtLeast(1),size.height.toInt().coerceAtLeast(1)),
                    alpha=SHELL_MESH_ALPHA,filterQuality=FilterQuality.High)
                drawRect(Color.Black.copy(alpha=scrim))
                glow?.let{drawGlow(it.value)}
            }
        })
    }
}

/** The phone's `AmbientBackdrop` drawing: a vertical glow fading out by 53 % of the height, then three radial glows. */
private fun DrawScope.drawGlow(glow:LivingGlow) {
    val colours=glow.palette
    val a=glow.alpha
    drawRect(Brush.verticalGradient(
        0f to colours.top.copy(alpha=GlowAlpha.top*a),
        .18f to colours.middle.copy(alpha=GlowAlpha.middle*a),
        .68f to Color.Transparent,
    ))
    drawRect(Brush.radialGradient(listOf(colours.accent.copy(alpha=GlowAlpha.accent*a),
        Color.Transparent),center=Offset(size.width*.08f,size.height*.10f),radius=size.height*.36f))
    drawRect(Brush.radialGradient(listOf(colours.middle.copy(alpha=GlowAlpha.right*a),
        Color.Transparent),center=Offset(size.width*.92f,size.height*.03f),radius=size.height*.36f))
    drawRect(Brush.radialGradient(listOf(colours.top.copy(alpha=GlowAlpha.veil*a),
        Color.Transparent),center=Offset(size.width*.55f,size.height*.22f),radius=size.height*.31f))
}

@Composable internal fun RiffShellSurface(track:()->SongItem,quality:GlassQuality,glow:State<LivingGlow>?=null,
    background:ShellBackground=ShellBackground.Glow,content:@Composable ()->Unit) {
    val backdrop=rememberRiffBackdrop()
    val drag=remember {SongDragState()}
    CompositionLocalProvider(LocalRiffBackdrop provides backdrop,LocalPageBackdrop provides backdrop,LocalSongDrag provides drag) {
        Box(Modifier.fillMaxSize()) {
            ShellBackdrop(track,quality,glow,Modifier.fillMaxSize().kyantBackdropSource(backdrop),background)
            content()
            SongDragPreview(drag)
        }
    }
}

/**
 * Android's artwork ramp remains the visual baseline. Desktop also has muted text and pink links directly
 * over the mesh and translucent cards, so retain 4.6:1 contrast after a 10% white surface lift. Search
 * the already-derived 36 cells once per artwork; this does not decode or calculate a palette in composition.
 */
internal fun desktopBackdropScrim(cells:IntArray):Float {
    if(cells.isEmpty())return 1f
    // Allowed RiffColors.pink: fixed Rose baseline for backdrop scrim contrast floor.
    val foreground=minOf(backdropLight(RiffColors.muted.toArgb()),backdropLight(RiffColors.pink.toArgb()))
    fun readable(alpha:Float)=cells.all {pixel->
        fun channel(shift:Int)=kotlin.math.ceil(((pixel shr shift and 255)*(1f-alpha)*.9f+25.5f).toDouble()).toInt().coerceIn(0,255)
        val lifted=(channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        (foreground+.05f)/(backdropLight(lifted)+.05f)>=4.6f
    }
    var low=backdropScrimAlpha(cells.maxOf(::backdropLight)).coerceAtLeast(.28f)
    if(readable(low))return low
    var high=1f
    repeat(12){val middle=(low+high)/2;if(readable(middle))high=middle else low=middle}
    return high
}

/**
 * The wash's darkening (owner, 19 November 2026): enough that the window's average colour sits at or under
 * [WASH_MEAN_LIGHT] relative luminance, so white titles read at about 5:1 and the colour still shows, as in the owner's
 * picture. The 4.6:1 rule of [desktopBackdropScrim] is set by the cover's single brightest cell and turned the wash black.
 */
internal fun washScrim(cells:IntArray,minimum:Float=WASH_MIN_SCRIM):Float {
    if(cells.isEmpty())return minimum
    fun mean(alpha:Float)=cells.map{pixel->
        fun channel(shift:Int)=((pixel shr shift and 255)*(1f-alpha)).toInt().coerceIn(0,255)
        backdropLight((channel(16) shl 16) or (channel(8) shl 8) or channel(0))
    }.average().toFloat()
    if(mean(minimum)<=WASH_MEAN_LIGHT)return minimum
    var low=minimum;var high=1f
    repeat(12){val middle=(low+high)/2;if(mean(middle)<=WASH_MEAN_LIGHT)high=middle else low=middle}
    return high
}
internal const val WASH_MEAN_LIGHT=.08f
internal const val WASH_MIN_SCRIM=.25f

/** A gradient (owner, 22 November 2026): its fixed mesh stretched over the window, darkened only if it were too light. */
@Composable private fun GradientBackdrop(cells:IntArray,modifier:Modifier) {
    val image=remember(cells){opaqueArtworkBitmap(cells,6,6)}
    val scrim=remember(cells){washScrim(cells,minimum=0f)}
    Box(modifier.fillMaxSize().drawBehind {
        drawImage(image,dstSize=IntSize(size.width.toInt().coerceAtLeast(1),size.height.toInt().coerceAtLeast(1)),filterQuality=FilterQuality.High)
        if(scrim>0f)drawRect(Color.Black.copy(alpha=scrim))
    })
}
