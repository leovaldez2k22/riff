package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.musicglass.data.TrackRecord

internal val LocalArtworkRepository=staticCompositionLocalOf<ArtworkRepository?>{null}

/**
 * A draw result carries its content key, so an old asynchronous image cannot paint a new song. Recovery R4.11 (M38):
 * an image fades in over `artworkMs` on top of the dominant-colour placeholder, and snaps under reduced motion.
 */
@Composable internal fun Modifier.trackArtwork(track:SongItem,requestPixels:Int?=null,fallbackKey:String?=null,fromTop:Boolean=false):Modifier {
    // Owner, 27 November 2026 ("the artwork keeps refreshing"): every tile, queue row and the dock asked for 2048 px, so each
    // fetched a 1200 px copy (5.8 MB decoded) and the 32 MB picture memory held about five; covers were dropped and faded
    // in again on every visit. Without a size, a surface now asks for the size it is drawn at, in steps.
    var drawn by remember{mutableStateOf(0)}
    val pixels=requestPixels?:if(drawn<=0)0 else artworkRequestPixels(drawn.toFloat())
    val sized=onSizeChanged{drawn=maxOf(it.width,it.height)}
    // Before the first layout nothing is asked for. The opacity starts with the size, so a picture already in memory
    // then shows at once (bug 16) instead of fading in because it came a frame after the surface.
    if(pixels==0)return sized.paintTrackArtwork(null,NO_OPACITY,track.dominantColor)
    val image=rememberTrackArtworkBitmap(track,pixels,fallbackKey)
    return sized.paintTrackArtwork(image,rememberTrackArtworkOpacity(image),track.dominantColor,fromTop)
}
private val NO_OPACITY:State<Float> = mutableStateOf(0f)

/**
 * Owner's bug round, 10 December 2026 (HO1): a YouTube song saved without a cover address (the most played song on Home's
 * On repeat card) drew nothing. Every YouTube video has a thumbnail at a fixed address, so such a song uses that.
 */
internal fun youtubeFallbackArtwork(track:SongItem):String? {
    if(track.artworkUrl!=null||track.artworkKey!=null||track.sourcePath!=null||track.scope==com.musicglass.data.Scopes.LOCAL)return null
    val id=track.id.removePrefix("youtube:").removePrefix("yt:")
    return if(YOUTUBE_VIDEO_ID.matches(id))"https://i.ytimg.com/vi/$id/hqdefault.jpg" else null
}
private val YOUTUBE_VIDEO_ID=Regex("[A-Za-z0-9_-]{11}")
/** A collection card's id (its browse id: an album's MPRE, a playlist's VL/PL/RD/OLAK…), else null. */
internal fun collectionFallbackId(id:String):String?=id.takeIf{
    it.isNotBlank()&&':' !in it&&!YOUTUBE_VIDEO_ID.matches(it)&&!it.startsWith("UC")&&!it.startsWith("FE")&&!it.startsWith("MPSP")&&!it.startsWith("MPED")
}

/** [fallbackKey]: a collection's key; when its picture is missing or failed, one of the phone's stand-in covers shows. */
@Composable internal fun rememberTrackArtworkBitmap(given:SongItem,requestPixels:Int=2048,fallbackKey:String?=null):ImageBitmap? {
    val track=remember(given){youtubeFallbackArtwork(given)?.let{given.copy(artworkUrl=it)}?:given}
    // UI-19: the Liked Music cover is a vector; drawing it is rasterization, so it runs on the artwork pool and not on
    // the event thread. An already-built cap-sized bitmap still shows on the first frame.
    if(track.artworkUrl==LIKED_MUSIC_ART){
        val art by produceState(likedMusicArtCached(requestPixels),requestPixels){
            value=likedMusicArtCached(requestPixels)
            if(value==null)value=withContext(Dispatchers.Default){likedMusicArt(requestPixels)}
        }
        return art
    }
    val repository=LocalArtworkRepository.current
    val key=track.artworkKey?:track.artworkUrl
    val sharp=remember(track.artworkUrl,requestPixels){sharperArtworkUrl(track.artworkUrl,requestPixels)}
    val known=track.artworkKey?:repository?.knownKey(track.artworkUrl)?:sharp?.let{repository?.knownKey(it)}
    val cached=if(key!=null&&known!=null)repository?.cachedBitmap(known,requestPixels)?.let{key to it}else null
    val targetPixels=minOf(requestPixels,SHARP_ARTWORK_PIXELS)
    val cachedIsFinal=cached!=null&&(minOf(cached.second.width,cached.second.height)>=targetPixels||(sharp==null&&ytimgSharpUrls(track.artworkUrl,requestPixels).isEmpty()))
    var failed by remember(key,repository){mutableStateOf(false)}
    val loaded by produceState<Pair<String,ImageBitmap>?>(cached,key,repository,requestPixels){
        value=cached
        if(cachedIsFinal)return@produceState
        if(key!=null&&repository!=null)try{
            // If we have no local key yet and a sharper Google-hosted size exists, fetch the sharp copy directly so
            // covers do not flash blurry or burn two downloads.
            val directSharp=if(track.artworkKey==null&&sharp!=null) {
                runCatching { obtainDecoded(repository,track.record().copy(artworkKey=null,artworkUrl=sharp),requestPixels) }
                    .onFailure{if(it is CancellationException)throw it}.getOrNull()
            } else null
            if(directSharp!=null) {
                repository.rememberUrlAlias(track.artworkUrl,directSharp.first)
                value=key to directSharp.second
            } else {
                val actual=obtainDecoded(repository,track.record(),requestPixels)?.let{(found,image)->value=key to image;found}
                val haveMin=actual?.let{repository.minDimension(it)}?:0
                if(haveMin<targetPixels) {
                    val candidates=buildList{
                        if(sharp!=null)add(sharp)
                        addAll(ytimgSharpUrls(track.artworkUrl,requestPixels))
                    }
                    for(candidate in candidates) {
                        val upgraded=runCatching { obtainDecoded(repository,track.record().copy(artworkKey=null,artworkUrl=candidate),requestPixels) }
                            .onFailure{if(it is CancellationException)throw it}.getOrNull()
                        if(upgraded!=null){
                            repository.rememberUrlAlias(track.artworkUrl,upgraded.first)
                            value=key to upgraded.second
                            break
                        }
                    }
                }
            }
        }catch(cancel:CancellationException){throw cancel}catch(_:Exception){ /* keep whatever picture already arrived */ }
        // Owner, 9 December 2026 (Home thumbnails missing): a cover that failed once (a dropped request while many tiles
        // load together) used to stay blank until the tile left and came back; it is asked for once more.
        if(value==null&&key!=null&&repository!=null){
            kotlinx.coroutines.delay(ARTWORK_RETRY_MS)
            try{obtainDecoded(repository,track.record(),requestPixels)?.let{(_,image)->value=key to image}}
            catch(cancel:CancellationException){throw cancel}catch(_:Exception){}
        }
        if(value==null)failed=true
    }
    // G9: the effect above only runs after this frame is drawn, so a picture already in memory is taken here at once. The
    // same song keeps its picture while a copy under another name (its own saved cover) is read.
    val held=remember{arrayOfNulls<Any>(2)}
    val shown=loaded?.takeIf{it.first==key}?.second?:cached?.second?:(held[1] as? ImageBitmap)?.takeIf{key!=null&&held[0]==track.id}
    SideEffect{held[0]=track.id;held[1]=shown}
    // Owner, 11 December 2026 (Home's Replay Mix and Archive mix stayed blank): any album or playlist card without a
    // picture takes a stand-in cover, not only where a caller passed a key; songs and artists never do.
    val stand=rememberCoverFallback((fallbackKey?:collectionFallbackId(given.id))?.takeIf{shown==null&&(key==null||repository==null||failed)})
    return shown?:stand
}
private const val ARTWORK_RETRY_MS=2_500L

/**
 * Owner, 20 November 2026: artwork named by a cache key or by an https URL (a playlist cover, the account picture),
 * fetched through the artwork cache when it is not there yet. The sidebar and the top bar used to show only what some
 * other screen had already cached, so a fresh start had initials where pictures belong.
 */
@Composable internal fun rememberArtworkBitmap(source:String?,pixels:Int):ImageBitmap? {
    if(source==LIKED_MUSIC_ART){
        val art by produceState(likedMusicArtCached(pixels),pixels){
            value=likedMusicArtCached(pixels)
            if(value==null)value=withContext(Dispatchers.Default){likedMusicArt(pixels)}
        }
        return art
    }
    val repository=LocalArtworkRepository.current
    val cached=(source?.takeIf{it.matches(ARTWORK_KEY)}?:repository?.knownKey(source))?.let{repository?.cachedBitmap(it,pixels)}
    val loaded by produceState(cached?.let{source to it},source,repository,pixels){
        // Audit W11 (22 November 2026): a new source starts from its own cached picture. The previous source's picture was
        // kept, which skipped the load and was then filtered out, leaving a changed avatar or cover blank.
        value=cached?.let{source to it}
        if(source!=null&&repository!=null&&value==null)try{
            val record=TrackRecord("guest","art:"+com.musicglass.data.SqliteLibraryRepository.digest(source),"Artwork",
                artworkKey=source.takeIf{it.matches(ARTWORK_KEY)},artworkUrl=source.takeIf(repository::fetches))
            obtainDecoded(repository,record,pixels)?.let{value=source to it.second}
        }catch(cancel:CancellationException){throw cancel}catch(_:Exception){value=null}
    }
    return loaded?.takeIf{it.first==source}?.second
}
private val ARTWORK_KEY=Regex("[0-9a-f]{64}")

/** The largest picture a sharp request asks YouTube for, and the smallest surface that asks. */
internal const val SHARP_ARTWORK_PIXELS=1200
private const val SHARP_REQUEST_FLOOR=128
private const val SHARP_MAX_LONG_SIDE=2048

private val GOOGLE_WH_SIZE = Regex("=w(\\d+)-h(\\d+)")
private val GOOGLE_SQUARE_SIZE = Regex("=s(\\d+)")

/**
 * The same Google-hosted picture at [pixels] (capped at [SHARP_ARTWORK_PIXELS] on its shorter side) when [url] names a
 * smaller size, or null when it cannot be asked for larger or the surface is small. Non-square 16:9 thumbnails keep
 * their aspect ratio so center-cropping into a square retains full resolution.
 */
internal fun sharperArtworkUrl(url:String?,pixels:Int):String? {
    if(url==null||pixels<SHARP_REQUEST_FLOOR)return null
    val host=runCatching{java.net.URI(url).host?.lowercase()}.getOrNull()?:return null
    if(!(host.endsWith("googleusercontent.com")||host.endsWith("ggpht.com")))return null
    val size=minOf(pixels,SHARP_ARTWORK_PIXELS)
    val sized=GOOGLE_WH_SIZE.find(url)
    if(sized!=null){
        val w=sized.groupValues[1].toIntOrNull()?:return null
        val h=sized.groupValues[2].toIntOrNull()?:return null
        if(w<=0||h<=0||minOf(w,h)>=size)return null
        if(w==h)return url.replaceRange(sized.range,"=w$size-h$size")
        val scale=minOf(size.toDouble()/minOf(w,h),SHARP_MAX_LONG_SIDE.toDouble()/maxOf(w,h))
        val targetW=(w*scale).toInt().coerceAtLeast(1)
        val targetH=(h*scale).toInt().coerceAtLeast(1)
        return url.replaceRange(sized.range,"=w$targetW-h$targetH")
    }
    val square=GOOGLE_SQUARE_SIZE.find(url)
    if(square!=null){
        if((square.groupValues[1].toIntOrNull()?:0)>=size)return null
        return url.replaceRange(square.range,"=s$size")
    }
    return null
}

private val YTIMG_LOW_RES=Regex("""^https://i\.ytimg\.com/vi/([A-Za-z0-9_-]{11})/(default|mqdefault|hqdefault|sddefault)\.jpg(?:\?.*)?$""",RegexOption.IGNORE_CASE)

/** Higher-resolution YouTube video thumbnail candidates for `i.ytimg.com` URLs (`maxresdefault` 1280×720, then `sddefault` 640×480). */
internal fun ytimgSharpUrls(url:String?,pixels:Int):List<String> {
    if(url==null||pixels<256)return emptyList()
    val match=YTIMG_LOW_RES.matchEntire(url)?:return emptyList()
    val videoId=match.groupValues[1]
    val variant=match.groupValues[2].lowercase()
    return when(variant) {
        "sddefault"->listOf("https://i.ytimg.com/vi/$videoId/maxresdefault.jpg")
        else->listOf("https://i.ytimg.com/vi/$videoId/maxresdefault.jpg","https://i.ytimg.com/vi/$videoId/sddefault.jpg")
    }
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

/** How far down a picture cut from its top starts, as a share of the middle cut's distance: people's heads are there. */
private const val TOP_BIAS=.35f
internal fun ImageBitmap.artworkCrop(aspect:Float):IntRect {
    val sw=minOf(width,(height*aspect).toInt()).coerceAtLeast(1)
    val sh=minOf(height,(width/aspect).toInt()).coerceAtLeast(1)
    return IntRect(IntOffset((width-sw)/2,(height-sh)/2),IntSize(sw,sh))
}

internal fun Modifier.paintTrackArtwork(image:ImageBitmap?,opacity:State<Float>,placeholder:Color,fromTop:Boolean=false):Modifier =
    background(placeholder).drawBehind {
        if(image!=null&&size.width>0&&size.height>0){
            val crop=image.artworkCrop(size.width/size.height).let{if(fromTop)IntRect(IntOffset(it.left,(it.top*TOP_BIAS).toInt()),it.size)else it}
            // Use bilinear filtering (FilterQuality.Low) instead of Medium: ArtworkRepository already bicubic-downscales
            // covers to the display bucket, and Medium forces Skia Direct3D12 to generate full mipmap chains on first draw.
            drawImage(image,srcOffset=crop.topLeft,srcSize=crop.size,
                dstSize=IntSize(size.width.toInt().coerceAtLeast(1),size.height.toInt().coerceAtLeast(1)),
                alpha=opacity.value,filterQuality=FilterQuality.Low)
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

/** The picture size to ask for: the next power of two, 2048 at most. */
internal fun artworkRequestPixels(physicalSize:Float):Int {
    var result=64
    while(result<physicalSize&&result<2048)result*=2
    return result
}
