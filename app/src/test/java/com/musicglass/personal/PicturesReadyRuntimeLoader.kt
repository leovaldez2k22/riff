package com.musicglass.personal

import android.graphics.Bitmap
import java.nio.ByteBuffer
import org.robolectric.annotation.GraphicsMode
import org.robolectric.config.ConfigurationRegistry
import org.robolectric.nativeruntime.DefaultNativeRuntimeLoader

/**
 * Loads Robolectric's native part and has one thread hand it a picture before any other can. It looks up Java's buffer
 * classes at the first picture, and two threads doing that at once abort the test process: "JniConstants: Class not
 * found", exit 134 (github.com/robolectric/robolectric/issues/12044, seen with 4.18.1 on GitHub from 28 December 2026).
 * Named in META-INF/services/org.robolectric.pluginapi.NativeRuntimeLoader, so every test has it. Can go once Robolectric is mended.
 */
class PicturesReadyRuntimeLoader : DefaultNativeRuntimeLoader() {
    private var ready = false

    // Making the picture comes back here on this same thread; every other thread waits until it is done.
    @Synchronized override fun ensureLoaded() {
        super.ensureLoaded()
        if (ready || ConfigurationRegistry.get(GraphicsMode.Mode::class.java) != GraphicsMode.Mode.NATIVE) return
        ready = true
        val picture = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        picture.copyPixelsToBuffer(ByteBuffer.allocateDirect(picture.byteCount)); picture.recycle()
    }
}
