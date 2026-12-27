package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** Held while a video frame is drawn and while one is closed, so neither can happen during the other. */
internal val videoFrameLock = Any()

/**
 * Draws with the newest frame of [frame], or does nothing when there is none.
 *
 * Owner, 27 December 2026 ("app crashed when entering full screen"): a page kept the frame it was composed with, going
 * full screen held the window up for longer than the decoder keeps old frames, and drawing the closed frame ended the
 * whole app inside Skia. The frame is therefore read here, at the moment of drawing, and cannot be closed until [draw]
 * returns; what was drawn keeps its own hold on the pixels.
 */
internal inline fun withVideoFrame(frame: State<ImageBitmap?>, draw: (ImageBitmap) -> Unit) = lockedVideoFrames {
    val image = frame.value
    if (image != null && !image.asSkiaBitmap().isClosed) draw(image)
}

internal fun closeVideoFrame(bitmap: org.jetbrains.skia.Bitmap) = lockedVideoFrames {
    runCatching { if (!bitmap.isClosed) bitmap.close() }
}

internal inline fun lockedVideoFrames(body: () -> Unit) = synchronized(videoFrameLock) { body() }

/** Whether there is a frame to show, without composing again for every new one. */
@Composable
internal fun rememberHasVideoFrame(frame: State<ImageBitmap?>): Boolean {
    val has by remember(frame) { derivedStateOf { frame.value != null } }
    return has
}

/** A moving picture: what `Image` does for a still one, with each frame read while drawing (see [withVideoFrame]). */
@Composable
internal fun VideoFrameImage(frame: State<ImageBitmap?>, contentDescription: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Fit) {
    val described = if (contentDescription == null) Modifier
        else Modifier.semantics { this.contentDescription = contentDescription; role = Role.Image }
    Box(modifier.then(described).clipToBounds().drawBehind {
        withVideoFrame(frame) { image ->
            val natural = Size(image.width.toFloat(), image.height.toFloat())
            val scale = contentScale.computeScaleFactor(natural, size)
            val shown = IntSize((natural.width * scale.scaleX).roundToInt().coerceAtLeast(1), (natural.height * scale.scaleY).roundToInt().coerceAtLeast(1))
            val at = IntOffset(((size.width - shown.width) / 2).roundToInt(), ((size.height - shown.height) / 2).roundToInt())
            drawImage(image, dstOffset = at, dstSize = shown, filterQuality = FilterQuality.Low)
        }
    })
}
