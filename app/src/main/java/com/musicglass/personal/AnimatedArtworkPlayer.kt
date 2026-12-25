package com.musicglass.personal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private val HERO_FADE_STOPS = floatArrayOf(0f, 0.40f, 0.60f, 0.76f, 0.92f, 1f)

/** Pure playback gate for silent looping animated cover art. */
internal fun animatedCoverShouldPlay(
    enabled: Boolean, resumed: Boolean, playing: Boolean, interactive: Boolean,
    dragging: Boolean, queueOpen: Boolean, powerSave: Boolean, reducedMotion: Boolean,
): Boolean = enabled && resumed && playing && interactive && !dragging && !queueOpen && !powerSave && !reducedMotion

/** Computes a center-crop [Matrix] for [TextureView] matching `ContentScale.Crop` without stretching. */
internal fun computeCoverCropMatrix(
    videoWidth: Int, videoHeight: Int, viewWidth: Int, viewHeight: Int, out: Matrix = Matrix(),
): Matrix {
    out.reset()
    if (videoWidth <= 0 || videoHeight <= 0 || viewWidth <= 0 || viewHeight <= 0) return out
    val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
    val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()
    val scaleX: Float
    val scaleY: Float
    if (videoAspect > viewAspect) {
        scaleX = videoAspect / viewAspect
        scaleY = 1f
    } else {
        scaleX = 1f
        scaleY = viewAspect / videoAspect
    }
    out.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    return out
}

/** Builds the 6-stop bottom dissolve colors matching [PlayerArtwork]. */
internal fun heroDissolveColors(blend: Float): IntArray {
    val fade = blend.coerceIn(0f, 1f)
    fun whiteAlpha(a: Float): Int = AndroidColor.argb((a.coerceIn(0f, 1f) * 255f).roundToInt(), 255, 255, 255)
    return intArrayOf(whiteAlpha(1f), whiteAlpha(1f), whiteAlpha(1f - 0.15f * fade), whiteAlpha(1f - 0.60f * fade), whiteAlpha(1f - 0.96f * fade), whiteAlpha(1f - fade))
}

private suspend fun <T> sampleAnimatedFrame(
    view: FadingVideoFrame,
    extract: (Bitmap) -> T?,
): T? {
    var best: T? = null
    for (attempt in 0 until 3) {
        delay(when (attempt) { 0 -> 120L; 1 -> 450L; else -> 1_100L })
        val sample = view.captureSampleBitmap(BACKDROP_SAMPLE_PX) ?: continue
        val (lum, value) = withContext(Dispatchers.Default) {
            try { bitmapMeanLuminance(sample) to try { extract(sample) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null } }
            finally { sample.recycle() }
        }
        if (value != null) {
            best = value
            if (lum >= 0.025f) return value
        }
    }
    return best
}

/**
 * Drop-in hero artwork surface for Now Playing.
 * Renders static [PlayerArtwork] underneath until a silent looping cover latches a fresh video frame,
 * then cross-fades cleanly and reports [onVideoAlphaChanged] so [LivingBackdrop] settles to 0 fps.
 */
@Composable
internal fun HeroArtwork(
    mediaId: String,
    title: String,
    artist: String,
    album: String?,
    artworkUrl: String?,
    playing: Boolean,
    interactive: Boolean,
    dragging: Boolean,
    queueOpen: Boolean,
    modifier: Modifier = Modifier,
    blend: () -> Float = { 1f },
    onVideoAlphaChanged: (Float) -> Unit = {},
    onAnimatedBackdropChanged: (PlayerBackdropImages?) -> Unit = {},
) {
    val context = LocalContext.current
    val preferences = LocalAccessibilitySettings.current
    val motion = LocalMotionPolicy.current
    val lookupEnabled = preferences.animatedCovers && !motion.reduced &&
        mediaId.isNotBlank() && !mediaId.startsWith("local:")

    val coverFlow = remember(mediaId, title, artist, album, lookupEnabled, preferences.animatedCoversWifiOnly) {
        if (lookupEnabled) {
            AppContainer.get(context).animatedArtwork.observe(
                videoId = mediaId,
                title = title,
                artist = artist,
                album = album,
                enabled = true,
                wifiOnly = preferences.animatedCoversWifiOnly,
            )
        } else {
            emptyFlow()
        }
    }
    val cover by coverFlow.collectAsStateWithLifecycle(initialValue = null)

    if (!lookupEnabled || cover == null) {
        LaunchedEffect(mediaId, lookupEnabled) {
            onVideoAlphaChanged(0f)
            onAnimatedBackdropChanged(null)
        }
        PlayerArtwork(artworkUrl, modifier, blend = blend)
        return
    }

    val activeCover = cover!!
    var frameReady by remember(activeCover.videoId, activeCover.primaryUrl) { mutableStateOf(false) }
    var firstRendered by remember(activeCover.videoId, activeCover.primaryUrl) { mutableStateOf(false) }
    var failedAll by remember(activeCover.videoId, activeCover.primaryUrl) { mutableStateOf(false) }
    // Keep the live FadingVideoFrame across track switches: AndroidView reuses the same instance without re-running factory.
    var videoFrame by remember { mutableStateOf<FadingVideoFrame?>(null) }
    val targetAlpha = if (frameReady && !failedAll) 1f else 0f
    // Read in the layer and in one collector, not in composition: each frame of the fade used to recompose the hero
    // and start a new effect to report the value.
    val videoAlpha = animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = GlassMotion.timed(GlassMotion.artworkMs, motion),
        label = "animated cover alpha",
    )
    val latestVideoAlphaChanged by rememberUpdatedState(onVideoAlphaChanged)
    LaunchedEffect(videoAlpha) { snapshotFlow { videoAlpha.value }.collect { latestVideoAlphaChanged(it) } }
    val staticShown by remember(videoAlpha) { derivedStateOf { videoAlpha.value < .999f } }
    DisposableEffect(mediaId) {
        onDispose {
            onVideoAlphaChanged(0f)
            onAnimatedBackdropChanged(null)
        }
    }

    // Sample the live animated cover frame after onRenderedFirstFrame so track switches never sample the previous song's frame.
    LaunchedEffect(mediaId, activeCover.videoId, activeCover.primaryUrl, firstRendered, failedAll, videoFrame) {
        if (failedAll) { onAnimatedBackdropChanged(null); return@LaunchedEffect }
        val cacheKey = "anim:${activeCover.primaryUrl}"
        cachedPlayerBackdrop(cacheKey)?.let { rememberMovingBackdrop(mediaId, cacheKey); onAnimatedBackdropChanged(it); return@LaunchedEffect }
        if (!firstRendered) return@LaunchedEffect
        val view = videoFrame ?: return@LaunchedEffect
        sampleAnimatedFrame(view, ::backdropImagesFromBitmap)?.let {
            cachePlayerBackdrop(cacheKey, it)
            rememberMovingBackdrop(mediaId, cacheKey)
            onAnimatedBackdropChanged(it)
        }
    }

    Box(modifier) {
        if (!failedAll) {
            // Keep TextureView underneath at alpha=1f so hardware-accelerated SurfaceTexture updates never stall on OEMs.
            AnimatedCoverSurface(
                cover = activeCover,
                playing = playing,
                interactive = interactive,
                dragging = dragging,
                queueOpen = queueOpen,
                reducedMotion = motion.reduced,
                blend = blend,
                onFrameViewReady = { if (videoFrame !== it) videoFrame = it },
                onFrameReadyChanged = { frameReady = it },
                onFirstFrameRendered = { firstRendered = true },
                onPermanentFailure = {
                    frameReady = false
                    firstRendered = false
                    failedAll = true
                    forgetMovingBackdrop(mediaId)
                    onAnimatedBackdropChanged(null)
                },
            )
        }
        if (staticShown) {
            PlayerArtwork(
                url = artworkUrl,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = (1f - videoAlpha.value).coerceIn(0f, 1f) },
                blend = blend,
            )
        }
    }
}

/**
 * Drop-in hero artwork surface for Album pages (`ImmersiveCollectionDetail`).
 * Resolves animated cover art via [AnimatedArtworkRepository] (preferring tall 3:4 motion art when available),
 * pauses automatically when scrolled off-screen or covered by another sheet, and cross-fades cleanly over static art.
 */
@Composable
internal fun AlbumHeroArtwork(
    collectionId: String,
    albumTitle: String,
    artistName: String,
    leadTrackTitle: String?,
    artworkUrl: String?,
    active: Boolean,
    modifier: Modifier = Modifier,
    onAnimatedToneChanged: (Color?) -> Unit = {},
) {
    val context = LocalContext.current
    val preferences = LocalAccessibilitySettings.current
    val motion = LocalMotionPolicy.current
    val queryTitle = leadTrackTitle?.takeIf { it.isNotBlank() } ?: albumTitle
    val lookupEnabled = preferences.animatedCovers && !motion.reduced &&
        collectionId.isNotBlank() && queryTitle.isNotBlank() && artistName.isNotBlank()

    val coverFlow = remember(collectionId, queryTitle, artistName, albumTitle, lookupEnabled, preferences.animatedCoversWifiOnly) {
        if (lookupEnabled) {
            AppContainer.get(context).animatedArtwork.observe(
                videoId = "album:$collectionId",
                title = queryTitle,
                artist = artistName,
                album = albumTitle.takeIf { it.isNotBlank() },
                enabled = true,
                wifiOnly = preferences.animatedCoversWifiOnly,
            )
        } else {
            emptyFlow()
        }
    }
    val cover by coverFlow.collectAsStateWithLifecycle(initialValue = null)

    if (!lookupEnabled || cover == null) {
        LaunchedEffect(collectionId, lookupEnabled) { onAnimatedToneChanged(null) }
        CatalogArtwork(artworkUrl, collectionId, modifier)
        return
    }

    val activeCover = cover!!
    var frameReady by remember(activeCover.videoId, activeCover.primaryUrl, activeCover.tallUrl) { mutableStateOf(false) }
    var firstRendered by remember(activeCover.videoId, activeCover.primaryUrl, activeCover.tallUrl) { mutableStateOf(false) }
    var failedAll by remember(activeCover.videoId, activeCover.primaryUrl, activeCover.tallUrl) { mutableStateOf(false) }
    var videoFrame by remember { mutableStateOf<FadingVideoFrame?>(null) }
    val targetAlpha = if (frameReady && !failedAll) 1f else 0f
    val videoAlpha = animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = GlassMotion.timed(GlassMotion.artworkMs, motion),
        label = "album animated cover alpha",
    )
    val staticShown by remember(videoAlpha) { derivedStateOf { videoAlpha.value < .999f } }

    DisposableEffect(collectionId) { onDispose { onAnimatedToneChanged(null) } }
    LaunchedEffect(activeCover.primaryUrl, activeCover.tallUrl, firstRendered, failedAll, videoFrame) {
        if (failedAll) { onAnimatedToneChanged(null); return@LaunchedEffect }
        if (!firstRendered) return@LaunchedEffect
        val view = videoFrame ?: return@LaunchedEffect
        sampleAnimatedFrame(view, ::bitmapBottomSeamTone)?.let(onAnimatedToneChanged)
    }

    Box(modifier) {
        if (!failedAll) {
            AnimatedCoverSurface(
                cover = activeCover,
                playing = active,
                interactive = true,
                dragging = false,
                queueOpen = false,
                reducedMotion = motion.reduced,
                blend = { 0f },
                preferTall = true,
                onFrameViewReady = { if (videoFrame !== it) videoFrame = it },
                onFrameReadyChanged = { frameReady = it },
                onFirstFrameRendered = { firstRendered = true },
                onPermanentFailure = {
                    frameReady = false
                    firstRendered = false
                    failedAll = true
                    onAnimatedToneChanged(null)
                },
            )
        }
        if (staticShown) {
            CatalogArtwork(
                url = artworkUrl,
                key = collectionId,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = (1f - videoAlpha.value).coerceIn(0f, 1f) },
            )
        }
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
@Composable
private fun AnimatedCoverSurface(
    cover: AnimatedCover,
    playing: Boolean,
    interactive: Boolean,
    dragging: Boolean,
    queueOpen: Boolean,
    reducedMotion: Boolean,
    blend: () -> Float,
    preferTall: Boolean = false,
    onFrameViewReady: (FadingVideoFrame) -> Unit = {},
    onFrameReadyChanged: (Boolean) -> Unit,
    onFirstFrameRendered: () -> Unit = {},
    onPermanentFailure: () -> Unit,
) {
    val context = LocalContext.current
    val sideways = LocalCoverFadeSideways.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val powerSave = rememberPowerSaveMode()

    // Open SimpleCache lazily on IO so creating the player never touches disk on the main thread.
    var dataSourceFactory by remember { mutableStateOf<DataSource.Factory?>(null) }
    LaunchedEffect(context) {
        dataSourceFactory = withContext(Dispatchers.IO) {
            AnimatedArtworkCache.dataSourceFactory(context)
        }
    }
    val factory = dataSourceFactory ?: return

    val initialUrl = if (preferTall && !cover.tallUrl.isNullOrBlank()) cover.tallUrl else cover.primaryUrl
    var activeUrl by remember(cover, preferTall) { mutableStateOf(initialUrl) }
    var videoWidth by remember(cover) { mutableIntStateOf(0) }
    var videoHeight by remember(cover) { mutableIntStateOf(0) }
    var firstFrameSeen by remember(cover) { mutableStateOf(false) }
    val latestFrameReady by rememberUpdatedState(onFrameReadyChanged)
    val latestFirstRendered by rememberUpdatedState(onFirstFrameRendered)
    val latestFrameViewReady by rememberUpdatedState(onFrameViewReady)
    val latestFirstFrameSeen by rememberUpdatedState(firstFrameSeen)
    val latestVideoWidth by rememberUpdatedState(videoWidth)
    val latestVideoHeight by rememberUpdatedState(videoHeight)
    var frameLatched by remember(cover) { mutableStateOf(false) }
    val latestFrameLatched by rememberUpdatedState(frameLatched)

    val holder = remember(context, factory) { AnimatedCoverPlayerHolder(newAnimatedCoverPlayer(context, factory)) }
    val shouldPlay = animatedCoverShouldPlay(
        enabled = true,
        resumed = resumed,
        playing = playing,
        interactive = interactive,
        dragging = dragging,
        queueOpen = queueOpen,
        powerSave = powerSave,
        reducedMotion = reducedMotion,
    )

    DisposableEffect(holder, cover) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                videoWidth = size.width
                videoHeight = size.height
            }

            override fun onRenderedFirstFrame() {
                firstFrameSeen = true
                frameLatched = true
                latestFrameReady(true)
                latestFirstRendered()
            }

            override fun onPlayerError(error: PlaybackException) {
                firstFrameSeen = false
                frameLatched = false
                latestFrameReady(false)
                val fallback = cover.fallbackUrl
                if (activeUrl == cover.tallUrl && cover.primaryUrl != activeUrl) {
                    activeUrl = cover.primaryUrl
                } else if (activeUrl == cover.primaryUrl && !fallback.isNullOrBlank()) {
                    activeUrl = fallback
                } else {
                    onPermanentFailure()
                }
            }
        }
        holder.player.addListener(listener)
        onDispose { holder.player.removeListener(listener) }
    }

    var loadedUrl by remember(holder) { mutableStateOf<String?>(null) }
    LaunchedEffect(holder, cover.videoId, activeUrl, cover.mimeType) {
        if (loadedUrl == activeUrl && holder.player.playbackState == Player.STATE_READY && holder.player.videoSize.width > 0) {
            firstFrameSeen = true
            frameLatched = true
            latestFrameReady(true)
            latestFirstRendered()
            return@LaunchedEffect
        }
        loadedUrl = activeUrl
        firstFrameSeen = false
        frameLatched = false
        latestFrameReady(false)
        val item = MediaItem.Builder().setUri(activeUrl).setMimeType(cover.mimeType).build()
        holder.player.setMediaItem(item)
        holder.player.prepare()
    }

    LaunchedEffect(holder, shouldPlay) {
        holder.player.playWhenReady = shouldPlay
    }

    DisposableEffect(holder) {
        onDispose { holder.releaseAsync() }
    }

    AndroidView(
        factory = { ctx ->
            FadingVideoFrame(ctx).apply {
                latestFrameViewReady(this)
                textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        frameLatched = false
                        latestFrameReady(false)
                        holder.attachSurface(surface)
                        applyCrop(latestVideoWidth, latestVideoHeight)
                        if (holder.player.playbackState == Player.STATE_READY) {
                            holder.player.seekTo(holder.player.currentPosition)
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                        applyCrop(latestVideoWidth, latestVideoHeight)
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        frameLatched = false
                        latestFrameReady(false)
                        holder.detachSurfaceKeepingOrphan(surface)
                        return false
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                        if (!latestFrameLatched && latestFirstFrameSeen && surface.timestamp != 0L) {
                            frameLatched = true
                            latestFrameReady(true)
                        }
                    }
                }
            }
        },
        update = { frame ->
            latestFrameViewReady(frame)
            frame.applyCrop(videoWidth, videoHeight)
            frame.sideways = sideways
            frame.updateFade(blend())
        },
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * Manages [ExoPlayer], [Surface], and orphaned [SurfaceTexture] teardown off the dismiss frame
 * so closing Now Playing never stalls the main thread on `MediaCodec` surface release.
 */
private class AnimatedCoverPlayerHolder(val player: ExoPlayer) {
    private var boundSurface: Surface? = null
    private val orphans = ArrayList<SurfaceTexture>(2)
    private var released = false

    fun attachSurface(surfaceTexture: SurfaceTexture) {
        if (released) {
            runCatching { surfaceTexture.release() }
            return
        }
        val old = boundSurface
        val next = Surface(surfaceTexture)
        boundSurface = next
        player.setVideoSurface(next)
        old?.release()
    }

    fun detachSurfaceKeepingOrphan(surfaceTexture: SurfaceTexture) {
        orphans += surfaceTexture
        if (!released) {
            player.clearVideoSurface()
        }
        boundSurface?.release()
        boundSurface = null
    }

    fun releaseAsync() {
        if (released) return
        released = true
        val surface = boundSurface
        boundSurface = null
        val pendingOrphans = orphans.toList()
        orphans.clear()
        runCatching { player.playWhenReady = false }
        runCatching { player.clearVideoSurface() }
        Handler(Looper.getMainLooper()).post {
            runCatching { player.stop() }
            runCatching { player.release() }
            runCatching { surface?.release() }
            pendingOrphans.forEach { st -> runCatching { st.release() } }
        }
    }
}

/**
 * Hosts a transparent [TextureView] and applies the 6-stop bottom seam dissolve:
 * API 31+ uses GPU [RenderEffect.createBlendModeEffect] (`DST_IN`); API 30 uses offscreen `saveLayer` `DST_IN`.
 */
internal class FadingVideoFrame(context: Context) : FrameLayout(context) {
    val textureView: TextureView = TextureView(context).apply {
        isOpaque = false
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private val cropMatrix = Matrix()
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private var lastFade = -1f
    /** Dissolve towards the right edge (the player turned sideways) instead of the bottom. */
    var sideways = false
        set(value) { if (field != value) { field = value; lastWidth = -1 } }
    private var lastWidth = -1
    private var lastHeight = -1
    private var lastVideoWidth = 0
    private var lastVideoHeight = 0

    init {
        setWillNotDraw(false)
        addView(textureView)
    }

    fun applyCrop(videoWidth: Int, videoHeight: Int) {
        if (videoWidth <= 0 || videoHeight <= 0 || width <= 0 || height <= 0) return
        if (videoWidth == lastVideoWidth && videoHeight == lastVideoHeight &&
            width == lastWidth && height == lastHeight
        ) return
        lastVideoWidth = videoWidth
        lastVideoHeight = videoHeight
        computeCoverCropMatrix(videoWidth, videoHeight, width, height, cropMatrix)
        textureView.setTransform(cropMatrix)
    }

    /**
     * Captures a small [targetPx] × [targetPx] bitmap of the live animated video frame, center-cropped to match the
     * visible viewport so the player backdrop seam matches the exact animated cover pixels on screen.
     */
    fun captureSampleBitmap(targetPx: Int): Bitmap? {
        if (!textureView.isAvailable || width <= 0 || height <= 0 || targetPx <= 0) return null
        val raw = runCatching { textureView.getBitmap(targetPx, targetPx) }.getOrNull() ?: return null
        if (lastVideoWidth <= 0 || lastVideoHeight <= 0) return raw
        val videoAspect = lastVideoWidth.toFloat() / lastVideoHeight.toFloat()
        val viewAspect = width.toFloat() / height.toFloat()
        if (abs(videoAspect - viewAspect) < 0.04f) return raw
        val cropW: Int
        val cropH: Int
        if (videoAspect > viewAspect) {
            cropH = raw.height
            cropW = (raw.width * (viewAspect / videoAspect)).roundToInt().coerceIn(1, raw.width)
        } else {
            cropW = raw.width
            cropH = (raw.height * (videoAspect / viewAspect)).roundToInt().coerceIn(1, raw.height)
        }
        val x0 = ((raw.width - cropW) / 2).coerceAtLeast(0)
        val y0 = ((raw.height - cropH) / 2).coerceAtLeast(0)
        return runCatching {
            val cropped = Bitmap.createBitmap(raw, x0, y0, cropW, cropH)
            if (cropped.width == targetPx && cropped.height == targetPx) cropped
            else Bitmap.createScaledBitmap(cropped, targetPx, targetPx, true).also { cropped.recycle() }
        }.getOrNull()?.also { raw.recycle() } ?: raw
    }

    fun updateFade(blend: Float) {
        val fade = blend.coerceIn(0f, 1f)
        if (width <= 0 || height <= 0) {
            lastFade = fade
            return
        }
        if (abs(fade - lastFade) < 0.002f && width == lastWidth && height == lastHeight) return
        lastFade = fade
        lastWidth = width
        lastHeight = height
        if (fade <= 0.001f) {
            maskPaint.shader = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) clearRenderEffect31()
            invalidate()
            return
        }
        val gradient = LinearGradient(
            0f, 0f, if (sideways) width.toFloat() else 0f, if (sideways) 0f else height.toFloat(),
            heroDissolveColors(fade),
            HERO_FADE_STOPS,
            Shader.TileMode.CLAMP,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            applyRenderEffect31(gradient)
        } else {
            maskPaint.shader = gradient
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (lastVideoWidth > 0 && lastVideoHeight > 0) {
            computeCoverCropMatrix(lastVideoWidth, lastVideoHeight, w, h, cropMatrix)
            textureView.setTransform(cropMatrix)
        }
        val target = if (lastFade < 0f) 1f else lastFade
        lastWidth = -1
        updateFade(target)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || maskPaint.shader == null || width <= 0 || height <= 0) {
            super.dispatchDraw(canvas)
            return
        }
        val save = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        super.dispatchDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), maskPaint)
        canvas.restoreToCount(save)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun applyRenderEffect31(gradient: LinearGradient) {
        val effect = RenderEffect.createBlendModeEffect(
            RenderEffect.createOffsetEffect(0f, 0f),
            RenderEffect.createShaderEffect(gradient),
            android.graphics.BlendMode.DST_IN,
        )
        textureView.setRenderEffect(effect)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun clearRenderEffect31() {
        textureView.setRenderEffect(null)
    }
}
