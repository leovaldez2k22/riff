package com.musicglass.personal

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/** 0.46.0 item 13: a download's cover is a file only Riff can read, so the session hands the system a picture (decoding needs Android). */
@RunWith(AndroidJUnit4::class)
class SessionArtworkDeviceTest {
    @Test fun aDownloadsCoverIsReadInsideTheApp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        configureArtworkLoader(context)
        val file = File(context.cacheDir, "session-cover.png")
        val red = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
        file.outputStream().use { red.compress(Bitmap.CompressFormat.PNG, 100, it) }
        try {
            val cover = SessionArtwork(context, CoroutineScope(SupervisorJob() + Dispatchers.IO)).loadBitmap(Uri.fromFile(file)).get(20, TimeUnit.SECONDS)
            assertEquals(android.graphics.Color.RED, cover.getPixel(cover.width / 2, cover.height / 2))
        } finally { file.delete() }
    }
}
