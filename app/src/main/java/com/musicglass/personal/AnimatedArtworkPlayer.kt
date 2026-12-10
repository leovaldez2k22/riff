package com.musicglass.personal

import android.content.Context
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private val HERO_FADE_STOPS = floatArrayOf(0f, 0.40f, 0.60f, 0.76f, 0.92f, 1f)

/** Pure playback gate for silent looping animated cover art. */
internal fun animatedCoverShouldPlay(
    enabled: Boolean,
    resumed: Boolean,
    playing: Boolean,
    interactive: Boolean,
    dragging: Boolean,
    queueOpen: Boolean,
    powerSave: Boolean,
    reducedMotion: Boolean,
): Boolean = enabled && resumed && playing && interactive && !dragging && !queueOpen && !powerSave && !reducedMotion

/** Computes a center-crop [Matrix] for [TextureView] matching `ContentScale.Crop` without stretching. */
internal fun computeCoverCropMatrix(
    videoWidth: Int,
    videoHeight: Int,
    viewWidth: Int,
    viewHeight: Int,
    out: Matrix = Matrix(),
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
    return intArrayOf(
        whiteAlpha(1f),
        whiteAlpha(1f),
        whiteAlpha(1f - 0.15f * fade),
        whiteAlpha(1f - 0.60f * fade),
        whiteAlpha(1f - 0.96f * fade),
        whiteAlpha(1f - fade),
    )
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
        LaunchedEffect(mediaId, lookupEnabled) { onVideoAlphaChanged(0f) }
        PlayerArtwork(artworkUrl, modifier, blend)
        return
    }

    val activeCover = cover!!
    var frameReady by remember(activeCover.videoId, activeCover.primaryUrl) { mutableStateOf(false) }
    var failedAll by remember(activeCover.videoId, activeCover.primaryUrl) { mutableStateOf(false) }
    val targetAlpha = if (frameReady && !failedAll) 1f else 0f
    val videoAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = GlassMotion.timed(GlassMotion.artworkMs, motion),
        label = "animated cover alpha",
    )
    LaunchedEffect(videoAlpha) { onVideoAlphaChanged(videoAlpha) }
    DisposableEffect(Unit) { onDispose { onVideoAlphaChanged(0f) } }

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
                onFrameReadyChanged = { frameReady = it },
                onPermanentFailure = {
                    frameReady = false
                    failedAll = true
                },
            )
        }
        val staticAlpha = (1f - videoAlpha).coerceIn(0f, 1f)
        if (staticAlpha > 0.001f) {
            PlayerArtwork(
                url = artworkUrl,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = staticAlpha },
                blend = blend,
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
    onFrameReadyChanged: (Boolean) -> Unit,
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

    var activeUrl by remember(cover) { mutableStateOf(cover.primaryUrl) }
    var videoWidth by remember(cover) { mutableIntStateOf(0) }
    var videoHeight by remember(cover) { mutableIntStateOf(0) }
    var firstFrameSeen by remember(cover) { mutableStateOf(false) }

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
                onFrameReadyChanged(true)
            }

            override fun onPlayerError(error: PlaybackException) {
                firstFrameSeen = false
                onFrameReadyChanged(false)
                val fallback = cover.fallbackUrl
                if (activeUrl == cover.primaryUrl && !fallback.isNullOrBlank()) {
                    activeUrl = fallback
                } else {
                    onPermanentFailure()
                }
            }
        }
        holder.player.addListener(listener)
        onDispose { holder.player.removeListener(listener) }
    }

    LaunchedEffect(holder, activeUrl, cover.mimeType) {
        firstFrameSeen = false
        onFrameReadyChanged(false)
        val item = MediaItem.Builder()
            .setUri(activeUrl)
            .setMimeType(cover.mimeType)
            .build()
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
                textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        onFrameReadyChanged(false)
                        holder.attachSurface(surface)
                        applyCrop(videoWidth, videoHeight)
                        if (holder.player.playbackState == Player.STATE_READY) {
                            holder.player.seekTo(holder.player.currentPosition)
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                        applyCrop(videoWidth, videoHeight)
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        onFrameReadyChanged(false)
                        holder.detachSurfaceKeepingOrphan(surface)
                        return false
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                        val ready = firstFrameSeen ||
                            (holder.player.playbackState == Player.STATE_READY && holder.player.videoSize.width > 0)
                        if (ready && surface.timestamp != 0L) {
                            onFrameReadyChanged(true)
                        }
                    }
                }
            }
        },
        update = { frame ->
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
