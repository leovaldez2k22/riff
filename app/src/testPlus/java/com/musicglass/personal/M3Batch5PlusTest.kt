package com.musicglass.personal

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** M3 batch 5 Riff+ regressions: lows L4, L5, L6, L7, L8 (ChromaBuilder). */
class M3Batch5PlusTest {
    @Test fun l4_singModelClosesSessionOptions() {
        val src = File("src/plus/java/com/musicglass/personal/Sing.kt").readText()
        assertTrue("L4: SingModel must close OrtSession.SessionOptions with .use",
            src.contains("OrtSession.SessionOptions().use"))
    }

    @Test fun l5_singProcessorCancelsLoaderOnResetAndRelease() {
        val sing = File("src/plus/java/com/musicglass/personal/Sing.kt").readText()
        assertTrue("L5: SingProcessor must expose release() cancelling loader",
            sing.contains("fun release()") && sing.contains("loader.cancel()"))
        val effects = File("src/plus/java/com/musicglass/personal/PlusAudioEffects.kt").readText()
        assertTrue("L5: PlusAudioEffects must release SingProcessor instances",
            effects.contains("sing.release()") && effects.contains("tailSing.release()"))
    }

    @Test fun l6_djOrderDialogGuardsDoubleTapAnalyse() {
        val src = File("src/plus/java/com/musicglass/personal/DjOrderDialog.kt").readText()
        assertTrue("L6: DjOrderDialog.analyse must ignore duplicate tap while analysis is active",
            src.contains("if (analysis?.isActive == true) return"))
    }

    @Test fun l7_m4aExportAlignsEncoderFramesAndGuardsShortClipEos() {
        val src = File("src/plus/java/com/musicglass/personal/M4aExport.kt").readText()
        assertTrue("L7: convertToAac must align encoder input writes to 2 * channels frame bytes",
            src.contains("val frameBytes = 2 * channels"))
        assertTrue("L7: m4aVerified must track eosQueued so EOS is not queued twice on <1 s clips",
            src.substringAfter("fun m4aVerified(").contains("eosQueued"))
    }

    @Test fun l8_chromaBuilderDownsamplesWithWhileLoopBelow11025Hz() {
        // At 4000 Hz, 1 s (4000 samples) resampled to 11025 Hz is 11025 samples (>= 4096 CHROMA_FRAME),
        // so chroma() is non-zero; buggy `if` only emits 4000 samples (< 4096) so chroma() is all zeros!
        val builder4k = ChromaBuilder(sampleRate = 4000, channels = 1)
        val pcm4k = ShortArray(4000) { i -> (kotlin.math.sin(i * 0.25) * 16000).toInt().toShort() }
        builder4k.add(pcm4k, pcm4k.size)
        val chroma4k = builder4k.chroma()
        assertTrue("L8: ChromaBuilder at 4 kHz must emit >4096 resampled samples (non-zero chroma) for 1 s of audio",
            chroma4k.sum() > 0.0)
    }
}
