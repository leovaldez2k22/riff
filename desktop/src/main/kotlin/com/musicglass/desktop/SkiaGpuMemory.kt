package com.musicglass.desktop

import androidx.compose.runtime.compositionLocalOf
import java.awt.Component
import java.awt.Container
import java.awt.Window
import javax.swing.SwingUtilities
import org.jetbrains.skia.DirectContext
import org.jetbrains.skiko.SkiaLayer

internal const val ACTIVE_SKIA_GPU_CACHE_BYTES = 128L * 1024L * 1024L
internal const val MINIMIZED_SKIA_GPU_CACHE_BYTES = 16L * 1024L * 1024L
internal const val INTEL_SKIA_GPU_CACHE_BYTES = 512L * 1024L * 1024L

/**
 * The picture memory Riff keeps on the card named in [renderInfo].
 *
 * Owner, 27 December 2026 (a blue square behind the record, blocks behind the crossfade lines): when Skia frees a picture
 * and the next one takes its memory, Intel's Direct3D 12 driver shows stray colour in its fully clear 8 x 8 blocks.
 * Measured without a window on Iris Xe, driver 32.0.101.7088: blocks in 126 of 276 frames at 128 MB, in none of 280 at
 * 512 MB, in 102 of 234 at 512 MB with the 16 MB trim; none on an NVIDIA card in any run. So on Intel the limit is
 * higher and nothing is trimmed. This makes it rare, not impossible: a long run that outgrew 512 MB showed it again.
 */
internal fun skiaGpuCacheBytes(windowActive: Boolean, renderInfo: String): Long = when {
    renderInfo.contains("Intel", ignoreCase = true) -> INTEL_SKIA_GPU_CACHE_BYTES
    windowActive -> ACTIVE_SKIA_GPU_CACHE_BYTES
    else -> MINIMIZED_SKIA_GPU_CACHE_BYTES
}
internal fun skiaRenderInfo(window: Window): String = runCatching { findSkiaLayer(window)?.renderInfo }.getOrNull().orEmpty()

/** True while the main window is visible and not minimized; animated covers and living backdrops pause when false. */
internal val LocalWindowVisible = compositionLocalOf { true }

/**
 * Finds the Compose Desktop [SkiaLayer] hosted inside an AWT [Window] without assuming Compose's internal layout
 * hierarchy. Returns null in headless or non-Skiko windows.
 */
internal fun findSkiaLayer(root: Component?): SkiaLayer? {
    if (root == null) return null
    if (root is SkiaLayer) return root
    if (root is Container) {
        for (child in root.components) {
            findSkiaLayer(child)?.let { return it }
        }
    }
    return null
}

/**
 * Extracts the active Skia [DirectContext] from [layer]'s redrawer/contextHandler on the EDT. Returns null when running
 * on software rendering or before the graphics context is initialized.
 */
internal fun findDirectContext(layer: SkiaLayer?): DirectContext? {
    if (layer == null) return null
    return runCatching {
        val redrawer = layer.javaClass.getMethod("getRedrawer\$skiko").invoke(layer) ?: return@runCatching null
        val handlerField = findField(redrawer.javaClass, "contextHandler") ?: return@runCatching null
        handlerField.isAccessible = true
        val handler = handlerField.get(redrawer) ?: return@runCatching null
        val contextField = findField(handler.javaClass, "context") ?: return@runCatching null
        contextField.isAccessible = true
        contextField.get(handler) as? DirectContext
    }.getOrNull()
}

private fun findField(type: Class<*>, name: String): java.lang.reflect.Field? {
    var cursor: Class<*>? = type
    while (cursor != null && cursor != Any::class.java) {
        runCatching { cursor.getDeclaredField(name) }.getOrNull()?.let { return it }
        cursor = cursor.superclass
    }
    return null
}

/**
 * Applies Skia's GPU resource cache byte limit on the AWT EDT so D3D12/OpenGL unlocked textures stay bounded instead of
 * hoarding hundreds of megabytes of stale surfaces. Setting a lower limit immediately triggers Skia's `purgeAsNeeded()`.
 */
internal fun applySkiaGpuCacheLimit(
    window: Window,
    limitBytes: Long,
    flush: Boolean = false,
): Boolean {
    require(limitBytes >= 0L)
    var applied = false
    val task = Runnable {
        val context = findDirectContext(findSkiaLayer(window)) ?: return@Runnable
        runCatching {
            if (!context.isClosed) {
                context.resourceCacheLimit = limitBytes
                if (flush) context.flush()
                applied = true
            }
        }
    }
    if (SwingUtilities.isEventDispatchThread()) task.run() else SwingUtilities.invokeLater(task)
    return applied
}
