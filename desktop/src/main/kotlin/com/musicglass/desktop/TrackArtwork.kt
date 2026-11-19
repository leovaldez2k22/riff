package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException

internal val LocalArtworkRepository=staticCompositionLocalOf<ArtworkRepository?>{null}

/**
 * A draw result carries its content key, so an old asynchronous image cannot paint a new song. Recovery R4.11 (M38):
 * an image fades in over `artworkMs` on top of the dominant-colour placeholder, and snaps under reduced motion.
 */
@Composable internal fun Modifier.trackArtwork(track:SongItem,requestPixels:Int=2048):Modifier {
    val image=rememberTrackArtworkBitmap(track,requestPixels)
    return paintTrackArtwork(image,rememberTrackArtworkOpacity(image),track.dominantColor)
}

@Composable internal fun rememberTrackArtworkBitmap(track:SongItem,requestPixels:Int=2048):ImageBitmap? {
    val repository=LocalArtworkRepository.current
    val key=track.artworkKey?:track.artworkUrl
    val cached=if(key!=null&&track.artworkKey!=null)repository?.cachedBitmap(track.artworkKey,requestPixels)?.let{key to it}else null
    val loaded by produceState<Pair<String,ImageBitmap>?>(cached,key,repository,requestPixels){
        value=cached
        if(key!=null&&repository!=null)try{val actual=repository.obtain(track.record()).artworkKey
            actual?.let{repository.bitmap(it,requestPixels)}?.let{value=key to it}}catch(cancel:CancellationException){throw cancel}catch(_:Exception){value=null}
    }
    return loaded?.takeIf{it.first==key}?.second
}

@Composable internal fun rememberTrackArtworkOpacity(image:ImageBitmap?):State<Float> {
    val motion=LocalMotionPolicy.current
    val fade=remember(image){Animatable(0f)}
    LaunchedEffect(image){
        if(image!=null){
            if(motion.reduced)fade.snapTo(1f)
            else fade.animateTo(1f,GlassMotion.timed(GlassMotion.artworkMs,motion))
        }
    }
    return fade.asState()
}

internal fun ImageBitmap.artworkCrop(aspect:Float):IntRect {
    val sw=minOf(width,(height*aspect).toInt()).coerceAtLeast(1)
    val sh=minOf(height,(width/aspect).toInt()).coerceAtLeast(1)
    return IntRect(IntOffset((width-sw)/2,(height-sh)/2),IntSize(sw,sh))
}

internal fun Modifier.paintTrackArtwork(image:ImageBitmap?,opacity:State<Float>,placeholder:Color):Modifier =
    background(placeholder).drawBehind {
        if(image!=null&&size.width>0&&size.height>0){
            val crop=image.artworkCrop(size.width/size.height)
            drawImage(image,srcOffset=crop.topLeft,srcSize=crop.size,
                dstSize=IntSize(size.width.toInt().coerceAtLeast(1),size.height.toInt().coerceAtLeast(1)),alpha=opacity.value)
        }
    }
