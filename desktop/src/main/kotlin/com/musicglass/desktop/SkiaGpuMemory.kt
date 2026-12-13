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
internal const val PLAYER_CLOSE_SKIA_TRIM_BYTES = 64L * 1024L * 1024L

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

/**
 * Temporarily lowers the Skia GPU cache limit to evict unlocked textures (such as retired animated-cover or full-player
 * surfaces) and immediately restores [restoreBytes] so active rendering retains full headroom.
 */
internal fun trimSkiaGpuCache(
    window: Window,
    trimToBytes: Long = PLAYER_CLOSE_SKIA_TRIM_BYTES,
    restoreBytes: Long = ACTIVE_SKIA_GPU_CACHE_BYTES,
) {
    require(trimToBytes >= 0L && restoreBytes >= trimToBytes)
    val task = Runnable {
        val context = findDirectContext(findSkiaLayer(window)) ?: return@Runnable
        runCatching {
            if (!context.isClosed) {
                context.resourceCacheLimit = trimToBytes
                context.flush()
                context.resourceCacheLimit = restoreBytes
            }
        }
    }
    if (SwingUtilities.isEventDispatchThread()) task.run() else SwingUtilities.invokeLater(task)
}
