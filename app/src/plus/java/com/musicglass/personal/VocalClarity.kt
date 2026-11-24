package com.musicglass.personal

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Phase 2.2 (Riff+, feature 9): raise the singer above the band by +3, +6 or +9 dB.
 * - Prepared songs (Sing instrumental kept): [SingProcessor] mixes song and kept instrumental frame-for-frame
 *   (`out = instrumental + gain * (song - instrumental)`), gliding smoothly over 30 ms.
 * - Every other song: [VocalClarityProcessor] applies a mid-channel presence peaking boost around 2.4 kHz (1–4 kHz)
 *   with a 30 ms wet/dry glide so turning it on or off never clicks.
 */
internal enum class VocalClarityLevel(val key: String, val labelRes: Int, val boostDb: Float, val presenceDb: Float) {
    Off("off", R.string.off, 0f, 0f),
    Plus3("3", R.string.vocal_clarity_3, 3f, 2.5f),
    Plus6("6", R.string.vocal_clarity_6, 6f, 4.5f),
    Plus9("9", R.string.vocal_clarity_9, 9f, 6.5f);

    val linearVocalGain: Float get() = if (boostDb <= 0f) 1f else 10.0.pow(boostDb / 20.0).toFloat()

    companion object {
        fun of(key: String?): VocalClarityLevel = entries.firstOrNull { it.key == key } ?: Off
    }
}

internal object VocalClaritySettings {
    const val PREFS = "vocal_clarity"
    private const val KEY_LEVEL = "level"
    @Volatile var current: VocalClarityLevel = VocalClarityLevel.Off; private set

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): VocalClarityLevel =
        VocalClarityLevel.of(prefs(context).getString(KEY_LEVEL, null)).also { current = it }

    fun set(context: Context, level: VocalClarityLevel) {
        current = level
        prefs(context).edit().putString(KEY_LEVEL, level.key).apply()
    }
}

/**
 * Pure frame-level stem vocal clarity mix: given original sample [song] and kept [instrumental] sample,
 * boosts `(song - instrumental)` by [vocalGain] smoothly via [mix] in `0..1`, scaling softly to stay inside 16-bit PCM.
 */
internal fun mixStemVocalClarity(song: Short, instrumental: Short, vocalGain: Float, mix: Float): Short {
    if (mix <= 0f || vocalGain <= 1f) return song
    val s = song.toFloat()
    val inst = instrumental.toFloat()
    val vocals = s - inst
    val boosted = inst + vocals * (1f + (vocalGain - 1f) * mix)
    // Gentle soft-clipping ceiling above 90% full scale prevents harsh digital clipping on +9 dB peaks.
    val limit = 29_500f
    val clamped = when {
        boosted > limit -> limit + (32_767f - limit) * kotlin.math.tanh((boosted - limit) / 6_000f)
        boosted < -limit -> -limit + (32_767f - limit) * kotlin.math.tanh((boosted + limit) / 6_000f)
        else -> boosted
    }
    return clamped.roundToInt().coerceIn(-32768, 32767).toShort()
}

/**
 * Mid-channel presence peaking filter (~2.4 kHz, Q=0.9, covering 1–4 kHz) for songs without a Sing instrumental.
 * Wet/dry [mix] glides over 30 ms so toggling on or off produces zero clicks.
 */
internal class PcmVocalPresence {
    @Volatile var level: VocalClarityLevel = VocalClarityLevel.Off
    private var sampleRate = 48_000
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0
    private var a1 = 0.0; private var a2 = 0.0
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
    private var builtDb = 0f
    private var mix = 0f

    fun reset(rate: Int = sampleRate) {
        sampleRate = rate.coerceAtLeast(8_000)
        x1 = 0.0; x2 = 0.0; y1 = 0.0; y2 = 0.0
        mix = if (level != VocalClarityLevel.Off) 1f else 0f
        rebuild(level.presenceDb)
    }

    private fun rebuild(gainDb: Float) {
        builtDb = gainDb
        if (gainDb <= 0.01f) { b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0; return }
        val fc = 2_400.0.coerceAtMost(sampleRate * 0.42)
        val q = 0.9
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * fc / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha / a
        b0 = (1.0 + alpha * a) / a0
        b1 = (-2.0 * cosW0) / a0
        b2 = (1.0 - alpha * a) / a0
        a1 = (-2.0 * cosW0) / a0
        a2 = (1.0 - alpha / a) / a0
    }

    fun process(samples: ShortArray, frames: Int, channels: Int, active: Boolean, rate: Int = sampleRate) {
        if (frames <= 0 || channels <= 0) return
        if (rate != sampleRate) { sampleRate = rate.coerceAtLeast(8_000); rebuild(level.presenceDb) }
        val want = if (active && level != VocalClarityLevel.Off) 1f else 0f
        if (want == 0f && mix <= 0f) return
        val db = level.presenceDb
        if (db > 0f && db != builtDb) rebuild(db)
        val step = 1f / (0.03f * sampleRate)

        for (f in 0 until frames) {
            mix = if (mix < want) minOf(want, mix + step) else maxOf(want, mix - step)
            val base = f * channels
            if (channels >= 2) {
                val l = samples[base].toDouble()
                val r = samples[base + 1].toDouble()
                val mid = 0.5 * (l + r)
                val side = 0.5 * (l - r)
                val filtered = b0 * mid + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = mid; y2 = y1; y1 = filtered
                val outMid = mid + (filtered - mid) * mix
                samples[base] = (outMid + side).roundToInt().coerceIn(-32768, 32767).toShort()
                samples[base + 1] = (outMid - side).roundToInt().coerceIn(-32768, 32767).toShort()
            } else {
                val m = samples[base].toDouble()
                val filtered = b0 * m + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = m; y2 = y1; y1 = filtered
                val out = m + (filtered - m) * mix
                samples[base] = out.roundToInt().coerceIn(-32768, 32767).toShort()
            }
        }
    }
}

/** Fallback mid-channel presence processor: runs only when Sing stems are not active for the current song. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class VocalClarityProcessor(private val stemsActive: () -> Boolean) : BaseAudioProcessor() {
    val engine = PcmVocalPresence()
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
        val active = !SingSwitch.on && !stemsActive() && VocalClaritySettings.current != VocalClarityLevel.Off
        engine.level = VocalClaritySettings.current
        val channels = inputAudioFormat.channelCount
        val totalSamples = bytes / 2
        val frames = totalSamples / channels
        if (!active && engine.level == VocalClarityLevel.Off) {
            out.put(inputBuffer); out.flip(); return
        }
        if (scratch.size < totalSamples) scratch = ShortArray(totalSamples)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        out.order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalSamples) scratch[i] = inputBuffer.short
        engine.process(scratch, frames, channels, active = active, rate = inputAudioFormat.sampleRate)
        for (i in 0 until totalSamples) out.putShort(scratch[i])
        out.flip()
    }
}

@Composable internal fun VocalClarityTile(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var level by remember { mutableStateOf(VocalClaritySettings.load(context)) }
    val levels = VocalClarityLevel.entries
    BentoTile(modifier.fillMaxWidth(), lit = level != VocalClarityLevel.Off, tint = Pink, tag = "settings_vocal_clarity") {
        Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            BentoTitle(string(R.string.vocal_clarity))
            BentoHelp(string(R.string.vocal_clarity_detail))
            GlassSegmented(
                labels = levels.map { string(it.labelRes) },
                selected = levels.indexOf(level),
                onSelect = { idx ->
                    val next = levels[idx]
                    level = next
                    VocalClaritySettings.set(context, next)
                },
                tag = "settings_vocal_clarity_level",
                tags = levels.map { "settings_vocal_clarity_${it.key}" },
            )
        }
    }
}
