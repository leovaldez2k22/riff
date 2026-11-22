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
    /** Automix plan 4.4: a vocal clash's two windows, separated ahead; after Sing in both songs' chains. */
    private val stems = BlendStems(context)
    private val equalizer = EqualizerProcessor(tap = true)
    private var tailEqualizer: EqualizerProcessor? = null
    private var tailEcho: EchoProcessor? = null
    private val prefs = EqualizerSettings.prefs(context)
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> update() }
    override val beforeBoost: List<AudioProcessor> = listOf(sing, StemLaneProcessor(stems), equalizer)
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
    }
    override fun start() {
        SingSwitch.load(context)
        update()
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }
    override fun createTail(): TailAudio {
        val eq = EqualizerProcessor().also { it.equalizer.config = equalizer.equalizer.config }
        val echo = EchoProcessor()
        val tailSing = SingProcessor { SingStore.get(context) }
        tailEqualizer = eq; tailEcho = echo
        // The outgoing song in a blend keeps Sing too, so its vocals do not come back for its last seconds.
        return TailAudio(listOf(tailSing, StemLaneProcessor(stems), eq, echo)) {
            tailSing.release()
            if (tailEqualizer === eq) tailEqualizer = null
            if (tailEcho === echo) tailEcho = null
        }
    }
    override fun release() {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        tailEqualizer = null; tailEcho = null
        sing.release()
        stems.release()
    }
}
