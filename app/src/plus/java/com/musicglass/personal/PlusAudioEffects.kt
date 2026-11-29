package com.musicglass.personal

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi

/** Owns both equalizers, the outgoing echo, and their preference-listener lifetime. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class PlusAudioEffects(private val context: Context) : EditionAudio {
    /** Feature 20: Sing's instrumental in place of the song, first, so the equalizer and the booster apply to it too. */
    private val sing = SingProcessor { SingStore.get(context) }
    /** Phase 2.2: mid-channel vocal presence fallback for songs without a prepared Sing instrumental. */
    private val vocalClarity = VocalClarityProcessor { sing.usingStems }
    /** Automix plan 4.4: a vocal clash's two windows, separated ahead; after Sing in both songs' chains. */
    private val stems = BlendStems(context)
    private val equalizer = EqualizerProcessor(tap = true)
    private val audioManager = context.applicationContext.getSystemService(android.media.AudioManager::class.java)
    @Volatile private var headphonesConnected: Boolean = isHeadphonesConnected(context)
    private val deviceCallback = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>) {
            headphonesConnected = isHeadphonesConnected(context)
        }
        override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>) {
            headphonesConnected = isHeadphonesConnected(context)
        }
    }
    /** Phase 6.1: headphones-only binaural 3D sound, off by default until owner listen gate passes. */
    private val spatial = SpatialAudioProcessor { headphonesConnected }
    /** Phase 2.1: gentle late-night compressor after the equalizer; off while casting. */
    private val nightMode = NightModeProcessor()
    private var tailEqualizer: EqualizerProcessor? = null
    private var tailNightMode: NightModeProcessor? = null
    private var tailEcho: EchoProcessor? = null
    private val prefs = EqualizerSettings.prefs(context)
    private val nightPrefs = NightModeSettings.prefs(context)
    private val clarityPrefs = VocalClaritySettings.prefs(context)
    private val spatialPrefs = SpatialAudioSettings.prefs(context)
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> update() }
    override val beforeBoost: List<AudioProcessor> = listOf(sing, vocalClarity, StemLaneProcessor(stems), equalizer, spatial, nightMode)
    override val shelfLanes: (BlendLanes?, BlendLanes?) -> Unit = { outgoing, incoming ->
        tailEqualizer?.equalizer?.lane = outgoing
        equalizer.equalizer.lane = incoming
        stems.lanes(outgoing, incoming)
    }
    override fun prepareStems(outgoing: MediaItem, outgoingDurationMs: Long, incoming: MediaItem, plan: SmartPlan, log: (String) -> Unit) =
        stems.prepare(outgoing, outgoingDurationMs, incoming, plan, log)
    override val echo: (EchoOut?) -> Unit = { tailEcho?.echo?.cue = it }
    private fun update() {
        val config = EqualizerSettings.read(prefs)
        equalizer.equalizer.config = config
        tailEqualizer?.equalizer?.config = config
        val night = NightModeSettings.load(context)
        nightMode.engine.preset = night
        tailNightMode?.engine?.preset = night
        VocalClaritySettings.load(context)
        SpatialAudioSettings.load(context)
    }
    override fun start() {
        SingSwitch.load(context)
        headphonesConnected = isHeadphonesConnected(context)
        runCatching { audioManager?.registerAudioDeviceCallback(deviceCallback, null) }
        update()
        prefs.registerOnSharedPreferenceChangeListener(listener)
        nightPrefs.registerOnSharedPreferenceChangeListener(listener)
        clarityPrefs.registerOnSharedPreferenceChangeListener(listener)
        spatialPrefs.registerOnSharedPreferenceChangeListener(listener)
    }
    override fun createTail(): TailAudio {
        val eq = EqualizerProcessor().also { it.equalizer.config = equalizer.equalizer.config }
        val tailSpatial = SpatialAudioProcessor { headphonesConnected }
        val night = NightModeProcessor().also { it.engine.preset = nightMode.engine.preset }
        val echo = EchoProcessor()
        val tailSing = SingProcessor { SingStore.get(context) }
        val tailClarity = VocalClarityProcessor { tailSing.usingStems }
        tailEqualizer = eq; tailNightMode = night; tailEcho = echo
        // The outgoing song in a blend keeps Sing, vocal clarity, spatial audio and night mode too.
        return TailAudio(listOf(tailSing, tailClarity, StemLaneProcessor(stems), eq, tailSpatial, night, echo)) {
            tailSing.release()
            if (tailEqualizer === eq) tailEqualizer = null
            if (tailNightMode === night) tailNightMode = null
            if (tailEcho === echo) tailEcho = null
        }
    }
    override fun release() {
        runCatching { audioManager?.unregisterAudioDeviceCallback(deviceCallback) }
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        nightPrefs.unregisterOnSharedPreferenceChangeListener(listener)
        clarityPrefs.unregisterOnSharedPreferenceChangeListener(listener)
        spatialPrefs.unregisterOnSharedPreferenceChangeListener(listener)
        tailEqualizer = null; tailNightMode = null; tailEcho = null
        sing.release()
        stems.release()
    }
}
