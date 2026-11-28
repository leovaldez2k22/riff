package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import com.musicglass.data.TrackRecord

internal val LocalArtworkRepository=staticCompositionLocalOf<ArtworkRepository?>{null}

/**
 * A draw result carries its content key, so an old asynchronous image cannot paint a new song. Recovery R4.11 (M38):
 * an image fades in over `artworkMs` on top of the dominant-colour placeholder, and snaps under reduced motion.
 */
@Composable internal fun Modifier.trackArtwork(track:SongItem,requestPixels:Int?=null):Modifier {
    // Owner, 27 November 2026 ("the artwork keeps refreshing"): every tile, queue row and the dock asked for 2048 px, so each
    // fetched a 1200 px copy (5.8 MB decoded) and the 32 MB picture memory held about five; covers were dropped and faded
    // in again on every visit. Without a size, a surface now asks for the size it is drawn at, in steps.
    var drawn by remember{mutableStateOf(0)}
    val pixels=requestPixels?:if(drawn<=0)0 else artworkRequestPixels(drawn.toFloat())
    val sized=onSizeChanged{drawn=maxOf(it.width,it.height)}
    // Before the first layout nothing is asked for. The opacity starts with the size, so a picture already in memory
    // then shows at once (bug 16) instead of fading in because it came a frame after the surface.
    if(pixels==0)return sized.paintTrackArtwork(null,NO_OPACITY,track.dominantColor)
    val image=rememberTrackArtworkBitmap(track,pixels)
    return sized.paintTrackArtwork(image,rememberTrackArtworkOpacity(image),track.dominantColor)
}
private val NO_OPACITY:State<Float> = mutableStateOf(0f)

@Composable internal fun rememberTrackArtworkBitmap(track:SongItem,requestPixels:Int=2048):ImageBitmap? {
    if(track.artworkUrl==LIKED_MUSIC_ART)return remember(requestPixels){likedMusicArt(requestPixels)}
    val repository=LocalArtworkRepository.current
    val key=track.artworkKey?:track.artworkUrl
    val known=track.artworkKey?:repository?.knownKey(track.artworkUrl)
    val cached=if(key!=null&&known!=null)repository?.cachedBitmap(known,requestPixels)?.let{key to it}else null
    val loaded by produceState<Pair<String,ImageBitmap>?>(cached,key,repository,requestPixels){
        value=cached
        if(key!=null&&repository!=null)try{val actual=obtainDecoded(repository,track.record(),requestPixels)?.let{(found,image)->value=key to image;found}
            // Owner, 20 November 2026: a list's thumbnail can be 60 or 120 px, which the player blew up into a blur.
            // A large surface fetches the same picture at its own size and swaps it in.
            val sharp=sharperArtworkUrl(track.artworkUrl,requestPixels)
            // Audit W13 (22 November 2026): read off the UI thread, and only when a sharper picture exists.
            if(sharp!=null&&(actual?.let{repository.width(it)}?:0)<minOf(requestPixels,SHARP_ARTWORK_PIXELS)){
                obtainDecoded(repository,track.record().copy(artworkKey=null,artworkUrl=sharp),requestPixels)?.let{value=key to it.second}
            }
        }catch(cancel:CancellationException){throw cancel}catch(_:Exception){ /* keep whatever picture already arrived */ }
    }
    return loaded?.takeIf{it.first==key}?.second
}

/**
 * Owner, 20 November 2026: artwork named by a cache key or by an https URL (a playlist cover, the account picture),
 * fetched through the artwork cache when it is not there yet. The sidebar and the top bar used to show only what some
 * other screen had already cached, so a fresh start had initials where pictures belong.
 */
@Composable internal fun rememberArtworkBitmap(source:String?,pixels:Int):ImageBitmap? {
    if(source==LIKED_MUSIC_ART)return remember(pixels){likedMusicArt(pixels)}
    val repository=LocalArtworkRepository.current
    val cached=(source?.takeIf{it.matches(ARTWORK_KEY)}?:repository?.knownKey(source))?.let{repository?.cachedBitmap(it,pixels)}
    val loaded by produceState(cached?.let{source to it},source,repository,pixels){
        // Audit W11 (22 November 2026): a new source starts from its own cached picture. The previous source's picture was
        // kept, which skipped the load and was then filtered out, leaving a changed avatar or cover blank.
        value=cached?.let{source to it}
        if(source!=null&&repository!=null&&value==null)try{
            val record=TrackRecord("guest","art:"+com.musicglass.data.SqliteLibraryRepository.digest(source),"Artwork",
                artworkKey=source.takeIf{it.matches(ARTWORK_KEY)},artworkUrl=source.takeIf{it.startsWith("https://")})
            obtainDecoded(repository,record,pixels)?.let{value=source to it.second}
        }catch(cancel:CancellationException){throw cancel}catch(_:Exception){value=null}
    }
    return loaded?.takeIf{it.first==source}?.second
}
private val ARTWORK_KEY=Regex("[0-9a-f]{64}")

/** The largest picture a sharp request asks YouTube for, and the smallest surface that asks. */
internal const val SHARP_ARTWORK_PIXELS=1200
private const val SHARP_REQUEST_FLOOR=512

/**
 * The same Google-hosted picture at [pixels] (capped at [SHARP_ARTWORK_PIXELS]) when [url] names a smaller size, or
 * null when it cannot be asked for larger or the surface is small.
 */
internal fun sharperArtworkUrl(url:String?,pixels:Int):String? {
    if(url==null||pixels<SHARP_REQUEST_FLOOR)return null
    val host=runCatching{java.net.URI(url).host?.lowercase()}.getOrNull()?:return null
    if(!(host.endsWith("googleusercontent.com")||host.endsWith("ggpht.com")))return null
    val size=minOf(pixels,SHARP_ARTWORK_PIXELS)
    val sized=Regex("=w(\\d+)-h(\\d+)").find(url)
    if(sized!=null){
        if(sized.groupValues[1].toInt()>=size)return null
        return url.replaceRange(sized.range,"=w$size-h$size")
    }
    val square=Regex("=s(\\d+)").find(url)
    if(square!=null){
        if(square.groupValues[1].toInt()>=size)return null
        return url.replaceRange(square.range,"=s$size")
    }
    return null
}

@Composable internal fun rememberTrackArtworkOpacity(image:ImageBitmap?):State<Float> {
    val motion=LocalMotionPolicy.current
    // Owner, 20 November (bug 16): a picture already there when the surface appears (a row scrolled back into view)
    // shows at once; only one that arrives later fades in.
    val first=remember{image}
    // Owner, 27 November 2026: a sharper copy replacing a picture already on screen swaps in; it used to fade in from blank.
    // A new song's picture still fades, since the old one is gone (null) before it arrives.
    val shown=remember{arrayOfNulls<ImageBitmap>(1)}
    val fade=remember(image){Animatable(if(image!=null&&(image===first||shown[0]!=null))1f else 0f)}
    SideEffect{shown[0]=image}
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

/**
 * The record's cover key and picture. A cached file that will not decode is removed by the repository (audit W12); then
 * it is obtained once more, which fetches it again, and decoded.
 */
internal suspend fun obtainDecoded(repository:ArtworkRepository,record:TrackRecord,pixels:Int):Pair<String,ImageBitmap>? {
    repeat(2){
        val key=repository.obtain(record).artworkKey?:return null
        val image=try{repository.bitmap(key,pixels)}catch(cancel:CancellationException){throw cancel}catch(_:Exception){null}
        if(image!=null)return key to image
    }
    return null
}
