package com.musicglass.personal

import android.graphics.Bitmap
import android.media.FaceDetector
import android.util.LruCache
import androidx.compose.runtime.*
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.error
import coil3.request.fallback
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A face bounding box in normalized image coordinates (0..1 on both axes). */
internal data class NormalizedFaceBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Horizontal and vertical alignment biases (-1..1) used by [ContentScale.Crop]. */
internal data class CropFocus(val biasX: Float, val biasY: Float)

/** Top-centre fallback when no faces are found or before detection finishes (review 6.4). */
internal val FACE_CROP_FALLBACK = CropFocus(biasX = 0f, biasY = -.55f)

/** Per-picture cache of detected face boxes so each artist picture is scanned at most once. */
internal object FaceCropCache {
    private val cache = LruCache<String, List<NormalizedFaceBox>>(128)
    fun get(url: String): List<NormalizedFaceBox>? = cache.get(url)
    fun put(url: String, faces: List<NormalizedFaceBox>) { cache.put(url, faces) }
    fun clear() = cache.evictAll()
}

/**
 * Computes the [ContentScale.Crop] alignment bias that keeps every face in [faces] (plus [marginFraction] around the
 * group bounding box) inside the visible viewport of aspect ratio [viewportAspect]. Falls back to [FACE_CROP_FALLBACK]
 * when no faces are detected or dimensions are invalid.
 */
internal fun computeFaceCropFocus(
    faces: List<NormalizedFaceBox>,
    imageWidth: Int,
    imageHeight: Int,
    viewportAspect: Float,
    marginFraction: Float = .18f,
): CropFocus {
    if (faces.isEmpty() || imageWidth <= 0 || imageHeight <= 0 || viewportAspect <= 0f) return FACE_CROP_FALLBACK
    val minL = faces.minOf { it.left }.coerceIn(0f, 1f)
    val minT = faces.minOf { it.top }.coerceIn(0f, 1f)
    val maxR = faces.maxOf { it.right }.coerceIn(minL, 1f)
    val maxB = faces.maxOf { it.bottom }.coerceIn(minT, 1f)
    val boxW = (maxR - minL).coerceAtLeast(.05f)
    val boxH = (maxB - minT).coerceAtLeast(.05f)
    val padX = boxW * marginFraction
    val padY = boxH * marginFraction
    val targetL = (minL - padX).coerceIn(0f, 1f)
    val targetR = (maxR + padX).coerceIn(0f, 1f)
    val targetT = (minT - padY).coerceIn(0f, 1f)
    val targetB = (maxB + padY).coerceIn(0f, 1f)

    val imgAspect = imageWidth.toFloat() / imageHeight.toFloat()
    val visW = if (imgAspect > viewportAspect) (viewportAspect / imgAspect).coerceIn(.01f, 1f) else 1f
    val visH = if (imgAspect < viewportAspect) (imgAspect / viewportAspect).coerceIn(.01f, 1f) else 1f

    val biasX = axisBias(targetL, targetR, visW)
    val biasY = axisBias(targetT, targetB, visH)
    return CropFocus(biasX, biasY)
}

/** Visible normalized crop rectangle for [focus] when [ContentScale.Crop] draws into [viewportAspect]. */
internal fun visibleCropRect(focus: CropFocus, imageWidth: Int, imageHeight: Int, viewportAspect: Float): NormalizedFaceBox {
    val imgAspect = imageWidth.toFloat() / imageHeight.toFloat()
    val visW = if (imgAspect > viewportAspect) (viewportAspect / imgAspect).coerceIn(.01f, 1f) else 1f
    val visH = if (imgAspect < viewportAspect) (imgAspect / viewportAspect).coerceIn(.01f, 1f) else 1f
    val left = ((1f - visW) * ((focus.biasX.coerceIn(-1f, 1f) + 1f) / 2f)).coerceIn(0f, 1f - visW)
    val top = ((1f - visH) * ((focus.biasY.coerceIn(-1f, 1f) + 1f) / 2f)).coerceIn(0f, 1f - visH)
    return NormalizedFaceBox(left, top, left + visW, top + visH)
}

private fun axisBias(targetStart: Float, targetEnd: Float, visibleSpan: Float): Float {
    val slack = 1f - visibleSpan
    if (slack <= .0001f) return 0f
    val desiredCenter = (targetStart + targetEnd) / 2f
    val half = visibleSpan / 2f
    var start = (desiredCenter - half).coerceIn(0f, slack)
    // If the whole target fits in the visible span, keep both edges strictly inside.
    if (targetEnd - targetStart <= visibleSpan) {
        if (targetStart < start) start = targetStart
        if (targetEnd > start + visibleSpan) start = (targetEnd - visibleSpan).coerceIn(0f, slack)
    }
    return ((start / slack) * 2f - 1f).coerceIn(-1f, 1f)
}

/**
 * Built-in Android [FaceDetector] implementation (zero APK size cost; used by Riff and as fallback).
 * Converts to an even-width RGB_565 downscaled bitmap as required by the platform API.
 */
internal fun detectFacesPlatform(bitmap: Bitmap): List<NormalizedFaceBox> {
    if (bitmap.width < 2 || bitmap.height < 2) return emptyList()
    val maxSide = 640
    val scale = (maxSide.toFloat() / maxOf(bitmap.width, bitmap.height)).coerceAtMost(1f)
    val scaledW = ((bitmap.width * scale).toInt().coerceAtLeast(2)) and 1.inv()
    val scaledH = (bitmap.height * scale).toInt().coerceAtLeast(2)
    val prepared = if (bitmap.config == Bitmap.Config.RGB_565 && bitmap.width == scaledW && bitmap.height == scaledH) bitmap
    else {
        val resized = if (bitmap.width == scaledW && bitmap.height == scaledH) bitmap
        else Bitmap.createScaledBitmap(bitmap, scaledW, scaledH, true)
        val converted = resized.copy(Bitmap.Config.RGB_565, false)
        if (resized !== bitmap) resized.recycle()
        converted ?: return emptyList()
    }
    return try {
        val detector = FaceDetector(prepared.width, prepared.height, MAX_DETECTED_FACES)
        val found = arrayOfNulls<FaceDetector.Face>(MAX_DETECTED_FACES)
        val count = detector.findFaces(prepared, found)
        val mid = android.graphics.PointF()
        (0 until count).mapNotNull { i ->
            val face = found[i] ?: return@mapNotNull null
            if (face.confidence() < FaceDetector.Face.CONFIDENCE_THRESHOLD) return@mapNotNull null
            face.getMidPoint(mid)
            val eyes = face.eyesDistance().coerceAtLeast(1f)
            val halfW = eyes * 1.3f
            val top = (mid.y - eyes * 1.3f) / prepared.height
            val bottom = (mid.y + eyes * 1.9f) / prepared.height
            val left = (mid.x - halfW) / prepared.width
            val right = (mid.x + halfW) / prepared.width
            NormalizedFaceBox(left.coerceIn(0f, 1f), top.coerceIn(0f, 1f), right.coerceIn(0f, 1f), bottom.coerceIn(0f, 1f))
        }
    } catch (_: Exception) {
        emptyList()
    } finally {
        if (prepared !== bitmap) prepared.recycle()
    }
}

private const val MAX_DETECTED_FACES = 8

/** Artist picture with face-aware cropping (review 6.4): keeps all faces in frame, falls back to top-centre, caches per URL. */
@Composable internal fun FaceAwareCatalogArtwork(url: String?, key: String, modifier: Modifier = Modifier, description: String? = null) {
    val context = LocalPlatformContext.current
    val fallback = artworkPlaceholder(key)
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var imageSize by remember(url) { mutableStateOf(IntSize.Zero) }
    var faces by remember(url) { mutableStateOf(url?.let(FaceCropCache::get)) }
    var pendingBitmap by remember(url) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(url, pendingBitmap) {
        val bmp = pendingBitmap ?: return@LaunchedEffect
        val u = url ?: return@LaunchedEffect
        val cached = FaceCropCache.get(u)
        if (cached != null) {
            faces = cached
        } else {
            val detected = withContext(Dispatchers.Default) { Edition.detectFaces(bmp) }
            FaceCropCache.put(u, detected)
            faces = detected
        }
        pendingBitmap = null
    }

    val focus = remember(faces, imageSize, viewSize) {
        val aspect = if (viewSize.width > 0 && viewSize.height > 0) viewSize.width.toFloat() / viewSize.height.toFloat() else 1f
        computeFaceCropFocus(faces.orEmpty(), imageSize.width, imageSize.height, aspect)
    }
    val request = remember(context, url, key) {
        ImageRequest.Builder(context)
            .data(url?.takeIf { it.isNotBlank() })
            .allowHardware(false)
            .fallback(fallback)
            .error(fallback)
            .crossfade(false)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = description,
        modifier = modifier.onSizeChanged { viewSize = it },
        contentScale = ContentScale.Crop,
        alignment = BiasAlignment(focus.biasX, focus.biasY),
        onSuccess = { state ->
            val img = state.result.image
            imageSize = IntSize(img.width, img.height)
            if (url != null && FaceCropCache.get(url) == null) {
                runCatching { img.toBitmap() }.getOrNull()?.let { pendingBitmap = it }
            }
        },
    )
}
