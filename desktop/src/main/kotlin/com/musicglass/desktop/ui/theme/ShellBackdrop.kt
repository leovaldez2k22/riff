package com.musicglass.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

/** Samples the already-derived 6x6 artwork mesh; no decoding, networking or palette calculation occurs here. */
@Composable internal fun ShellBackdrop(track:()->SongItem,quality:GlassQuality,modifier:Modifier=Modifier) {
    val current=track();val motion=LocalMotionPolicy.current
    val key=current.artworkKey?:current.id
    Crossfade(targetState=key to current.deckMesh,modifier=modifier.fillMaxSize(),
        animationSpec=GlassMotion.timed(GlassMotion.artworkMs,motion),label="shell artwork") { (_,mesh) ->
        val cells=remember(mesh){if(mesh.size==36)mesh.copyOf() else IntArray(36){current.dominantColor.toArgb()}}
        val image=remember(cells){opaqueArtworkBitmap(cells,6,6)}
        val scrim=remember(cells){desktopBackdropScrim(cells)}
        Box(Modifier.fillMaxSize().drawBehind {
            if(quality==GlassQuality.Solid)drawRect(RiffColors.raised)
            else {
                drawImage(image,dstSize=IntSize(size.width.toInt().coerceAtLeast(1),size.height.toInt().coerceAtLeast(1)),filterQuality=FilterQuality.High)
                drawRect(Color.Black.copy(alpha=scrim))
            }
        })
    }
}

@Composable internal fun RiffShellSurface(track:()->SongItem,quality:GlassQuality,content:@Composable ()->Unit) {
    val backdrop=rememberRiffBackdrop()
    val drag=remember {SongDragState()}
    CompositionLocalProvider(LocalRiffBackdrop provides backdrop,LocalPageBackdrop provides backdrop,LocalSongDrag provides drag) {
        Box(Modifier.fillMaxSize()) {
            ShellBackdrop(track,quality,Modifier.fillMaxSize().riffBackdropSource(backdrop).kyantBackdropSource(backdrop))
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
