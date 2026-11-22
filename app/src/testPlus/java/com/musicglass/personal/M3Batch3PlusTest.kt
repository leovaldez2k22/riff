package com.musicglass.personal

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** M3 batch 3 Plus regressions: M7–M13 (OrtBeatLogits, SongStructureReader, SingProcessor, PcmEcho, PitchSteps, Manifest, TonePad). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M3Batch3PlusTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun m7_ortBeatLogitsSynchronizesWatchdogWithClose() {
        val src = File("src/plus/java/com/musicglass/personal/OrtBeatLogits.kt").readText()
        assertTrue("M7: RunOptions terminate and close must be synchronized with a closed guard",
            src.contains("synchronized(optLock)") && src.contains("if (!closed)"))
        assertTrue("L4: SessionOptions must be closed via use {}", src.contains("SessionOptions().use"))
    }

    @Test fun m8_songStructureReaderDownsamplesStreamingAndCatchesOom() {
        val src = File("src/plus/java/com/musicglass/personal/SongStructureReader.kt").readText()
        assertTrue("M8: SongStructureReader must catch OutOfMemoryError", src.contains("catch (_: OutOfMemoryError)"))
        assertTrue("M8: SongStructureReader should allocate at MODEL_RATE instead of full 48 kHz rate",
            src.contains("MODEL_RATE"))
    }

    @Test fun m10_pcmEchoKeepsDelayLengthWhenCueClearsWhileRinging() {
        val echo = PcmEcho()
        val rate = 10_000
        echo.configure(rate, 1, 0L)
        // 500 ms beat delay = 5000 samples. Send an impulse at 995 ms (right before cut at 1000 ms).
        echo.cue = EchoOut(cutMs = 1_000L, delayMs = 500L, sendFromMs = 0L)
        val pre = ByteBuffer.allocate(rate * 2).order(ByteOrder.LITTLE_ENDIAN) // 1.0 s
        for (i in 0 until rate) {
            val s = if (i in (rate - 50) until rate) 20_000.toShort() else 0.toShort()
            pre.putShort(s)
        }
        pre.flip()
        val preOut = ByteBuffer.allocate(rate * 2).order(ByteOrder.LITTLE_ENDIAN)
        echo.process(pre, preOut)

        // Now clear cue while still ringing, and feed 100 ms (1000 samples) of silence.
        // The stored impulse at 900 ms should not echo until 1400 ms (400 ms from now), NOT immediately at sample 1!
        echo.cue = null
        val silence = ByteBuffer.allocate(1000 * 2).order(ByteOrder.LITTLE_ENDIAN)
        val ringOut = ByteBuffer.allocate(1000 * 2).order(ByteOrder.LITTLE_ENDIAN)
        echo.process(silence, ringOut)
        ringOut.flip()
        var maxEarly = 0
        while (ringOut.hasRemaining()) maxEarly = maxOf(maxEarly, abs(ringOut.short.toInt()))
        assertTrue("clearing cue while ringing must not collapse delay line to 1 frame (maxEarly=$maxEarly)", maxEarly < 500)
    }

    @Test fun m11_pitchStepsFollowsExternalPitchChange() {
        var state by mutableStateOf(PlaybackUiState(pitch = 1f, music = true))
        val gateway = Proxy.newProxyInstance(PlaybackGateway::class.java.classLoader, arrayOf(PlaybackGateway::class.java)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakePlayback"
                "getState" -> state
                "getPositionMs" -> 0L
                else -> Unit
            }
        } as PlaybackGateway
        compose.setContent { PitchSteps(gateway) }
        compose.waitForIdle()
        compose.onNodeWithTag("pitch_value").assertTextEquals(pitchLabel(0))

        // External change (e.g. Cast connect resets pitch, or podcast/song switch changes pitch to +2 semitones).
        state = state.copy(pitch = pitchRatio(2))
        compose.waitForIdle()
        compose.onNodeWithTag("pitch_value").assertTextEquals(pitchLabel(2))
    }

    @Test fun m12_plusLauncherAliasesDoNotHardcodeAppNameLabel() {
        val manifest = File("src/plus/AndroidManifest.xml").readText()
        assertFalse("M12: activity-alias must not hardcode android:label=\"@string/app_name\"",
            manifest.contains("android:label=\"@string/app_name\""))
    }

    @Test fun m13_tonePadCanvasIsSquare() {
        val src = File("src/plus/java/com/musicglass/personal/EqualizerScreen.kt").readText()
        assertFalse("M13: padding(vertical = RiffSpace.item) must be BEFORE aspectRatio(1f), not after",
            src.contains(".aspectRatio(1f).padding(vertical = RiffSpace.item)"))
        assertTrue("M13: padding(vertical = RiffSpace.item) should precede aspectRatio(1f)",
            src.contains(".padding(vertical = RiffSpace.item).aspectRatio(1f)"))
    }

    @Test fun m9_singProcessorCancelsInFlightLoadOnGenerationChange() {
        val src = File("src/plus/java/com/musicglass/personal/Sing.kt").readText()
        assertTrue("M9: prepare() must cancel/clear in-flight loads when generation changes",
            src.contains("loading.values.forEach { it.cancel() }") && src.contains("loading.clear()"))
    }
}
