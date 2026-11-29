package com.musicglass.personal

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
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
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Phase 2.1 (Riff+, feature 18): gentle dynamics compressor for late-night listening or noisy rooms.
 * Slow attack and release keep music from pumping; makeup gain is capped by the song's known peak (and a -0.3 dBFS
 * ceiling limiter) so full-scale audio never clips. Off while casting, as the equalizer is.
 */
internal enum class NightModePreset(
    val key: String,
    val labelRes: Int,
    val thresholdDb: Float,
    val ratio: Float,
    val makeupDb: Float,
    val attackMs: Float,
    val releaseMs: Float,
) {
    Off("off", R.string.off, 0f, 1f, 0f, 0f, 0f),
    Light("light", R.string.night_mode_light, -18f, 2.2f, 3.0f, 25f, 280f),
    Medium("medium", R.string.night_mode_medium, -22f, 3.2f, 5.5f, 20f, 320f),
    Strong("strong", R.string.night_mode_strong, -26f, 4.5f, 8.0f, 15f, 380f);

    companion object {
        fun of(key: String?): NightModePreset = entries.firstOrNull { it.key == key } ?: Off
    }
}

internal object NightModeSettings {
    const val PREFS = "night_mode"
    private const val KEY_PRESET = "preset"
    @Volatile var current: NightModePreset = NightModePreset.Off; private set

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): NightModePreset =
        NightModePreset.of(prefs(context).getString(KEY_PRESET, null)).also { current = it }

    fun set(context: Context, preset: NightModePreset) {
        current = preset
        prefs(context).edit().putString(KEY_PRESET, preset.key).apply()
    }
}

/**
 * Pure 16-bit PCM compressor for [NightModePreset]. Bypassed bit-exact when [preset] is [NightModePreset.Off].
 * [songPeakDb] caps make-up gain so a loud track never clips; a soft ceiling at -0.3 dBFS protects transients too.
 */
internal class PcmNightMode {
    @Volatile var preset: NightModePreset = NightModePreset.Off
    /** Known track peak in dBFS (<= 0f); defaults to 0 dBFS so full-scale tracks stay strictly below clipping. */
    @Volatile var songPeakDb: Float = 0f

    private var envelope = 0f
    private var smoothedGain = 1f
    private var sampleRate = 48_000

    fun reset(rate: Int = sampleRate) {
        sampleRate = rate.coerceAtLeast(8_000)
        envelope = 0f
        smoothedGain = 1f
    }

    /** Effective make-up gain in dB, capped so [songPeakDb] + makeup never exceeds -0.3 dBFS. */
    fun effectiveMakeupDb(p: NightModePreset = preset): Float {
        if (p == NightModePreset.Off) return 0f
        val headroom = (-0.3f - songPeakDb.coerceIn(-40f, 0f)).coerceAtLeast(0f)
        // Compressors already pull peaks above threshold down, so allow makeup up to preset cap + compressed headroom.
        val overThreshold = (songPeakDb.coerceIn(-40f, 0f) - p.thresholdDb).coerceAtLeast(0f)
        val peakReduction = overThreshold * (1f - 1f / p.ratio)
        return p.makeupDb.coerceAtMost(headroom + peakReduction)
    }

    fun process(samples: ShortArray, frames: Int, channels: Int, rate: Int = sampleRate) {
        val p = preset
        if (p == NightModePreset.Off || frames <= 0 || channels <= 0) return
        if (rate != sampleRate) sampleRate = rate.coerceAtLeast(8_000)
        val attackCoeff = exp(-1.0 / (p.attackMs.coerceAtLeast(1f) * 0.001 * sampleRate)).toFloat()
        val releaseCoeff = exp(-1.0 / (p.releaseMs.coerceAtLeast(1f) * 0.001 * sampleRate)).toFloat()
        val glideCoeff = exp(-1.0 / (0.015 * sampleRate)).toFloat()
        val makeupLin = 10.0.pow(effectiveMakeupDb(p) / 20.0).toFloat()
        val ceiling = 0.966f // -0.3 dBFS
        val slope = 1f - 1f / p.ratio
        var baseGain = makeupLin

        for (f in 0 until frames) {
            val base = f * channels
            var peak = 0f
            for (c in 0 until channels) {
                val a = abs(samples[base + c] / 32768f)
                if (a > peak) peak = a
            }
            val coeff = if (peak > envelope) attackCoeff else releaseCoeff
            envelope = coeff * envelope + (1f - coeff) * peak

            // Update log/pow compression curve every 16 frames (~0.33 ms at 48 kHz; 15 ms glide smooths transitions),
            // while keeping the instant peak ceiling guard per-frame so transients never clip.
            if ((f and 15) == 0) {
                val envDb = if (envelope > 1e-6f) (20.0 * ln(envelope.toDouble()) / ln(10.0)).toFloat() else -120f
                val gainReductionDb = if (envDb > p.thresholdDb) (envDb - p.thresholdDb) * slope else 0f
                baseGain = 10.0.pow(-gainReductionDb / 20.0).toFloat() * makeupLin
            }
            var targetGain = baseGain
            if (peak * targetGain > ceiling && peak > 1e-6f) {
                targetGain = ceiling / peak
            }
            smoothedGain = if (targetGain < smoothedGain) targetGain else glideCoeff * smoothedGain + (1f - glideCoeff) * targetGain

            for (c in 0 until channels) {
                val out = (samples[base + c] * smoothedGain).roundToInt().coerceIn(-32767, 32767)
                samples[base + c] = out.toShort()
            }
        }
    }
}

/** Media3 audio processor wrapping [PcmNightMode], chained after the equalizer in [PlusAudioEffects]. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class NightModeProcessor : BaseAudioProcessor() {
    val engine = PcmNightMode()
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
        if (engine.preset == NightModePreset.Off) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val channels = inputAudioFormat.channelCount
        val totalSamples = bytes / 2
        val frames = totalSamples / channels
        if (scratch.size < totalSamples) scratch = ShortArray(totalSamples)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        out.order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalSamples) scratch[i] = inputBuffer.short
        engine.process(scratch, frames, channels, inputAudioFormat.sampleRate)
        for (i in 0 until totalSamples) out.putShort(scratch[i])
        out.flip()
    }
}

@Composable internal fun NightModeTile(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var preset by remember { mutableStateOf(NightModeSettings.load(context)) }
    val presets = NightModePreset.entries
    BentoTile(modifier.fillMaxWidth(), lit = preset != NightModePreset.Off, tint = Lavender, tag = "settings_night_mode") {
        Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            BentoTitle(string(R.string.night_mode))
            BentoHelp(string(R.string.night_mode_detail))
            GlassSegmented(
                labels = presets.map { string(it.labelRes) },
                selected = presets.indexOf(preset),
                onSelect = { idx ->
                    val next = presets[idx]
                    preset = next
                    NightModeSettings.set(context, next)
                },
                tag = "settings_night_mode_preset",
                tags = presets.map { "settings_night_mode_${it.key}" },
            )
        }
    }
}

/** Quick sound effects dialog opened from Now Playing → Playback tools (Riff+ only). */
@Composable internal fun PlusSoundSheetDialog(onDismiss: () -> Unit) {
    FrostedAlertDialog(
        onDismissRequest = onDismiss,
        title = { androidx.compose.material3.Text(string(R.string.sound_effects), color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                NightModeTile()
                VocalClarityTile()
                SpatialAudioTile()
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { uiHaptic(); onDismiss() }) {
                androidx.compose.material3.Text(string(R.string.done), color = Pink)
            }
        },
    )
}
