package com.musicglass.personal

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** M3 batch 2 Plus regressions: H7 (the QR camera's disposal guard, BlendCamera's until it moved to QrScanner.kt on 10 Dec), H8 (SingDialog polling loop). */
class M3Batch2PlusTest {
    @Test fun h7_and_h8_plusGuardsPresent() {
        val camera = File("src/main/java/com/musicglass/personal/QrScanner.kt").readText()
        assertTrue("QrCamera must track disposal before binding CameraX", camera.contains("var disposed = false") && camera.contains("if (disposed || analysis.isShutdown) return@addListener"))
        val sing = File("src/plus/java/com/musicglass/personal/SingDialog.kt").readText()
        assertTrue("SingDialog must poll in a loop while Loading", sing.contains("while (true) { kotlinx.coroutines.delay(2_000); recheck++ }"))
    }
}
