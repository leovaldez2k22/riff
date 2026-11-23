package com.musicglass.personal

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** M3 batch 2 Plus regressions: H7 (BlendCamera disposal guard), H8 (SingDialog polling loop). */
class M3Batch2PlusTest {
    @Test fun h7_and_h8_plusGuardsPresent() {
        val blend = File("src/plus/java/com/musicglass/personal/BlendScreen.kt").readText()
        assertTrue("BlendCamera must track disposal before binding CameraX", blend.contains("var disposed = false") && blend.contains("if (disposed || analysis.isShutdown) return@addListener"))
        val sing = File("src/plus/java/com/musicglass/personal/SingDialog.kt").readText()
        assertTrue("SingDialog must poll in a loop while Loading", sing.contains("while (true) { kotlinx.coroutines.delay(2_000); recheck++ }"))
    }
}
