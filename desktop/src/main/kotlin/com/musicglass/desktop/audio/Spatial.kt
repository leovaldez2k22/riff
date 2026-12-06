package com.musicglass.desktop.audio

import com.musicglass.desktop.AudioEndpoint
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * PLAN.md Task 15.17 (Riff+ feature 10): headphones-only binaural 3D sound from stems on desktop,
 * porting phone `SpatialAudio.kt` (`PcmSpatialBinaural`).
 * - Places vocals centered in front (0 deg) and widens the instrumental around it (±55 deg)
 *   using a 0.42 ms cross-ear ITD + 1.8 kHz head-shadow low-pass shelf + subtle crossfeed.
 * - Off by default; active only when output endpoint is identified as headphones/headset via [isHeadphoneEndpoint].
 */
internal fun isHeadphoneEndpoint(endpoint: AudioEndpoint?): Boolean {
    val name = endpoint?.name?.lowercase() ?: return false
    return HEADPHONE_KEYWORDS.any { it in name }
}

internal fun hasActiveHeadphoneOutput(endpoints: List<AudioEndpoint>, selectedId: String?): Boolean {
    val active = if (selectedId != null) {
        endpoints.firstOrNull { it.id == selectedId }
    } else {
        endpoints.firstOrNull { it.isDefault } ?: endpoints.firstOrNull()
    }
    return isHeadphoneEndpoint(active)
}

private val HEADPHONE_KEYWORDS = listOf(
    "headphone", "headset", "earphone", "earbud", "airpods", "buds", "pods",
    "wh-1000", "wf-1000", "qc35", "qc45", "quietcomfort", "momentum", "hd 6", "hd 5",
    "dt 770", "dt 990", "ath-m", "sundara", "iem", "hands-free",
)

/**
 * Pure stereo float binaural processor matching phone `PcmSpatialBinaural`.
 * Bit-exact bypass when [active] is false or [channels] != 2.
 */
internal class FloatSpatialBinaural(initialRate: Int = 48_000) {
    private var sampleRate = initialRate.coerceAtLeast(8_000)
    private var itdFrames = (sampleRate * 0.00042).roundToInt().coerceIn(2, 48)
    private var delayL = FloatArray(itdFrames + 4)
    private var delayR = FloatArray(itdFrames + 4)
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
            delayL.fill(0f)
            delayR.fill(0f)
        }
        writePos = 0
        shadowL = 0f
        shadowR = 0f
    }

    /**
     * Processes interleaved stereo float PCM [samples] in `[-1, 1]`.
     * When [instrumental] is supplied (from Sing's 2-stem cache), `(song - instrumental)` stays
     * dead-center while [instrumental] is spatialized; otherwise uses mid/side separation.
     */
    fun process(
        samples: FloatArray,
        frames: Int,
        channels: Int = 2,
        active: Boolean = true,
        instrumental: FloatArray? = null,
        rate: Int = sampleRate,
    ) {
        if (!active || channels != 2 || frames <= 0) return
        if (rate != sampleRate) reset(rate)
        val alpha = (1.0 - exp(-2.0 * PI * 1_800.0 / sampleRate)).toFloat()
        val mask = delayL.size
        val sideWidth = 1.32f
        val crossGain = 0.24f

        for (f in 0 until frames) {
            val i = f * 2
            val sL = samples[i]
            val sR = samples[i + 1]
            val instL: Float; val instR: Float; val voxL: Float; val voxR: Float
            if (instrumental != null && i + 1 < instrumental.size) {
                instL = instrumental[i]
                instR = instrumental[i + 1]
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

            shadowL += alpha * (delayedR - shadowL)
            shadowR += alpha * (delayedL - shadowR)

            samples[i] = (voxL + wideL * 0.88f + shadowL * crossGain).coerceIn(-1f, 1f)
            samples[i + 1] = (voxR + wideR * 0.88f + shadowR * crossGain).coerceIn(-1f, 1f)
        }
    }
}

/**
 * The worker's applied Riff+ output controls (AUDIO-13): one immutable set so a settings change arrives whole and an
 * older frame can never partially overwrite a newer one (the runtime applies it under a generation guard).
 */
internal data class DesktopDspControls(
    val nightMode: NightModePreset = NightModePreset.Off,
    val vocalClarity: VocalClarityLevel = VocalClarityLevel.Off,
    val spatialAudioEnabled: Boolean = false,
    val headphonesActive: Boolean = false,
    val singStemsActive: Boolean = false,
)

/**
 * Process-wide live sound effect settings consumed by [com.musicglass.desktop.FloatDesktopDsp]
 * without growing `DesktopDualDeckMixer.kt` (mirrors Android `NightModeSettings`/`VocalClaritySettings`/`SpatialAudioSettings`).
 *
 * In the worker process these mirror the last applied [DesktopDspControls] (AUDIO-13): before protocol 2.26 the host
 * wrote its own process's copy, so the worker's DSP thread never saw Night mode, Vocal clarity or Spatial audio.
 */
internal object DesktopSoundEffects {
    @Volatile var nightMode: NightModePreset = NightModePreset.Off
    @Volatile var vocalClarity: VocalClarityLevel = VocalClarityLevel.Off
    @Volatile var spatialAudioEnabled: Boolean = false
    @Volatile var headphonesActive: Boolean = false
    @Volatile var singStemsActive: Boolean = false

    fun apply(controls: DesktopDspControls) {
        nightMode = controls.nightMode
        vocalClarity = controls.vocalClarity
        spatialAudioEnabled = controls.spatialAudioEnabled
        headphonesActive = controls.headphonesActive
        singStemsActive = controls.singStemsActive
    }

    fun reset() {
        nightMode = NightModePreset.Off
        vocalClarity = VocalClarityLevel.Off
        spatialAudioEnabled = false
        headphonesActive = false
        singStemsActive = false
    }
}
