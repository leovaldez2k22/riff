package com.musicglass.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer

/**
 * Owner, 11 December 2026 (start-up time): when the window is created, the UI thread spent 1.0-1.6 s choosing a
 * graphics adapter and creating the Direct3D device, most of it Windows loading and starting the graphics driver for
 * the first time in the process. This asks Direct3D, on its own thread at launch, whether a device could be created
 * (no device is made), which loads the same driver while the app sets itself up, so the window's own setup finds it
 * ready. A failure changes nothing: the window then sets up the driver itself, as before.
 */
internal fun startGraphicsPrewarm() {
    Thread({ runCatching { prewarmStartupFonts() } }, "RiffFontPrewarm").apply { isDaemon = true; start() }
    if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) return
    val renderApi = System.getProperty("skiko.renderApi")
    if (renderApi != null && renderApi != "DIRECT3D") return
    Thread({
        runCatching { Native.load("d3d12", Direct3D12::class.java).D3D12CreateDevice(null, D3D_FEATURE_LEVEL_11_0, null, null) }
    }, "RiffGraphicsPrewarm").apply { isDaemon = true; start() }
}

private const val D3D_FEATURE_LEVEL_11_0 = 0xb000

@Suppress("FunctionName")
private interface Direct3D12 : Library {
    /** With no interface and no out-pointer, Direct3D only tests whether the device could be created. */
    fun D3D12CreateDevice(adapter: Pointer?, minimumFeatureLevel: Int, riid: Pointer?, device: Pointer?): Int
}
