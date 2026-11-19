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
internal enum class ShellBackground(val key:String,val label:String) {
    Wash("wash","Artwork wash"),Glow("glow","Dark glow");
    companion object { fun of(key:String)=entries.firstOrNull{it.key==key}?:Wash }
}

/**
 * The shell's backdrop: black, the song's artwork mesh at [SHELL_MESH_ALPHA], its readability scrim, then the living
 * glow (Step 5b) over the top third so it reads as the reference. Solid draws the glow alone (palette 1, no factors),
 * with no mesh, as the brief asks.
 */
@Composable internal fun ShellBackdrop(track:()->SongItem,quality:GlassQuality,glow:State<LivingGlow>?=null,modifier:Modifier=Modifier,
    background:ShellBackground=ShellBackground.Glow) {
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
internal fun washScrim(cells:IntArray):Float {
    if(cells.isEmpty())return WASH_MIN_SCRIM
    fun mean(alpha:Float)=cells.map{pixel->
        fun channel(shift:Int)=((pixel shr shift and 255)*(1f-alpha)).toInt().coerceIn(0,255)
        backdropLight((channel(16) shl 16) or (channel(8) shl 8) or channel(0))
    }.average().toFloat()
    if(mean(WASH_MIN_SCRIM)<=WASH_MEAN_LIGHT)return WASH_MIN_SCRIM
    var low=WASH_MIN_SCRIM;var high=1f
    repeat(12){val middle=(low+high)/2;if(mean(middle)<=WASH_MEAN_LIGHT)high=middle else low=middle}
    return high
}
internal const val WASH_MEAN_LIGHT=.08f
internal const val WASH_MIN_SCRIM=.25f
