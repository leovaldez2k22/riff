package com.musicglass.personal

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Phase 6.1 (Riff+, feature 10): 3D sound from stems (headphones-only binaural HRTF).
 * Places the voice centered in front (0 deg) and widens the instrumental around it (±55 deg) using a compact
 * interaural time delay (ITD) + head-shadowing low-pass shelf + subtle binaural crossfeed.
 *
 * Held off by default ([SpatialAudioSettings.enabled] = false) behind an owner listen gate before shipping.
 */
internal object SpatialAudioSettings {
    const val PREFS = "spatial_audio"
    private const val KEY_ENABLED = "enabled"
    @Volatile var enabled: Boolean = false; private set

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false).also { enabled = it }

    fun set(context: Context, on: Boolean) {
        enabled = on
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
    }
}

/** True only when wired, USB, or Bluetooth headphones/headset are currently routed for audio output. */
internal fun isHeadphonesConnected(context: Context): Boolean = runCatching {
    val am = context.applicationContext.getSystemService(AudioManager::class.java) ?: return false
    am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { dev ->
        when (dev.type) {
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_HEARING_AID -> true
            else -> false
        }
    }
}.getOrDefault(false)

/**
 * Pure 16-bit stereo binaural processor:
 * - Centered vocal signal (or mid component) passes front-center with zero ITD.
 * - Instrumental/side energy receives binaural widening + 0.42 ms cross-ear ITD + 1.8 kHz head-shadow shelf
 *   on the contralateral path, producing externalized width on headphones without clipping.
 * - Bit-exact bypass when [active] is false or [channels] != 2.
 */
internal class PcmSpatialBinaural {
    private var sampleRate = 48_000
    private var itdFrames = 20 // ~0.42 ms at 48 kHz
    private var delayL = FloatArray(64)
    private var delayR = FloatArray(64)
    private var writePos = 0
    private var shadowL = 0f
    private var shadowR = 0f

    fun reset(rate: Int = sampleRate) {
        sampleRate = rate.coerceAtLeast(8_000)
        itdFrames = (sampleRate * 0.00042).roundToInt().coerceIn(2, 48)
        if (delayL.size < itdFrames + 4) {
            delayL = FloatArray(itdFrames + 4)
            delayR = FloatArray(itdFrames + 4)
        } else {
            delayL.fill(0f); delayR.fill(0f)
        }
        writePos = 0
        shadowL = 0f; shadowR = 0f
    }

    /**
     * Processes interleaved stereo 16-bit PCM [samples]. If [instrumental] is supplied (from Sing's 2-stem cache),
     * `(song - instrumental)` stays dead-center while [instrumental] is spatialized; otherwise uses mid/side width.
     */
    fun process(samples: ShortArray, frames: Int, channels: Int, active: Boolean, instrumental: ShortArray? = null, rate: Int = sampleRate) {
        if (!active || channels != 2 || frames <= 0) return
        if (rate != sampleRate) reset(rate)
        val alpha = (1.0 - exp(-2.0 * PI * 1_800.0 / sampleRate)).toFloat()
        val mask = delayL.size
        val sideWidth = 1.32f
        val crossGain = 0.24f

        for (f in 0 until frames) {
            val i = f * 2
            val sL = samples[i].toFloat()
            val sR = samples[i + 1].toFloat()
            val instL: Float; val instR: Float; val voxL: Float; val voxR: Float
            if (instrumental != null && i + 1 < instrumental.size) {
                instL = instrumental[i].toFloat()
                instR = instrumental[i + 1].toFloat()
                // Keep vocal stem centered in front (0 deg).
                val vMid = 0.5f * ((sL - instL) + (sR - instR))
                voxL = vMid; voxR = vMid
            } else {
                val mid = 0.5f * (sL + sR)
                val side = 0.5f * (sL - sR)
                voxL = mid * 0.65f; voxR = mid * 0.65f
                instL = mid * 0.35f + side; instR = mid * 0.35f - side
            }
            val iMid = 0.5f * (instL + instR)
            val iSide = 0.5f * (instL - instR) * sideWidth
            val wideL = iMid + iSide
            val wideR = iMid - iSide

            delayL[writePos] = wideL
            delayR[writePos] = wideR
            val readPos = (writePos - itdFrames + mask) % mask
            val delayedL = delayL[readPos]
            val delayedR = delayR[readPos]
            writePos = (writePos + 1) % mask

            // Head-shadow low-pass filter on contralateral ear arrival.
            shadowL += alpha * (delayedR - shadowL)
            shadowR += alpha * (delayedL - shadowR)

            val outL = (voxL + wideL * 0.88f + shadowL * crossGain).roundToInt().coerceIn(-32768, 32767)
            val outR = (voxR + wideR * 0.88f + shadowR * crossGain).roundToInt().coerceIn(-32768, 32767)
            samples[i] = outL.toShort()
            samples[i + 1] = outR.toShort()
        }
    }
}

/** Media3 processor for headphones-only binaural 3D sound, off by default until owner listen gate passes. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class SpatialAudioProcessor(private val headphonesConnected: () -> Boolean) : BaseAudioProcessor() {
    val engine = PcmSpatialBinaural()
    private var scratch = ShortArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        engine.reset(inputAudioFormat.sampleRate)
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        engine.reset(inputAudioFormat.sampleRate.coerceAtLeast(8_000))
    }

    override fun onReset() = engine.reset()

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val out = replaceOutputBuffer(bytes)
        val active = SpatialAudioSettings.enabled && inputAudioFormat.channelCount == 2 && headphonesConnected()
        if (!active) {
            out.put(inputBuffer); out.flip(); return
        }
        val totalSamples = bytes / 2
        val frames = totalSamples / 2
        if (scratch.size < totalSamples) scratch = ShortArray(totalSamples)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        out.order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalSamples) scratch[i] = inputBuffer.short
        engine.process(scratch, frames, 2, active = true, rate = inputAudioFormat.sampleRate)
        for (i in 0 until totalSamples) out.putShort(scratch[i])
        out.flip()
    }
}

/** Phase 6.1 (Riff+): headphones-only 3D sound toggle (off by default, available for the owner listen check). */
@Composable
internal fun SpatialAudioTile(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(SpatialAudioSettings.load(context)) }
    val headphones = remember(enabled) { isHeadphonesConnected(context) }
    BentoToggle(
        title = string(R.string.spatial_audio),
        checked = enabled,
        onChange = { on ->
            enabled = on
            SpatialAudioSettings.set(context, on)
        },
        icon = Icons.Rounded.Headphones,
        tag = "settings_spatial_audio",
        modifier = modifier,
        subtitle = string(if (enabled && !headphones) R.string.spatial_audio_waiting_headphones else R.string.spatial_audio_detail),
    )
}
