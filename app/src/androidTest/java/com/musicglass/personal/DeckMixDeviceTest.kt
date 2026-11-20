package com.musicglass.personal

import android.content.Context
import android.media.AudioManager
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.*
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automix plan 4.2, gate G2 on the phone: the one-output prototype ([DeckOutput], shape C) blends click tracks, and
 * what goes to the real track is read as it is written. One output plays its frames in order at one rate, so the frames
 * written are the frames heard: the bursts of the two songs inside a blend must fall within 2 ms of each other (G2), the
 * outgoing song's bursts must keep their 500 ms spacing through the main player's seek (no gap, no repeat), and deck B's
 * ring must never run dry.
 *
 * Songs alternate between the left track (2 kHz bursts) and the right one (6 kHz), so each blend's two songs are on
 * different channels. Each blend: deck B starts on the main player's song 2 s ahead of its place, silent; 1.5 s later a
 * blend is armed (start on the next burst at least 2.5 s ahead, 4 s long, into the next song at 10 s) and the main player seeks
 * to the next song 1 s before its entry. Arguments: `-e blends 20`, `-e audible true` (owner's loopback only), `-e zero_ok true` (volume 0 without the mute flag). Results
 * in `files/deck-mix.txt`.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class, androidx.media3.common.util.ExperimentalApi::class])
class DeckMixDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val out = File(context.filesDir, "deck-mix.txt")
    private fun log(line: String) { Log.i("DeckMix", line); synchronized(out) { out.appendText(line + "\n") } }

    /** Bursts found in what is written, per channel: output frame of each start. */
    private class Bursts(val channels: Int) {
        val starts = List(channels) { ArrayList<Long>() }
        private val quiet = LongArray(channels) { Long.MAX_VALUE / 2 }
        @Synchronized fun scan(samples: ShortArray, frames: Int, at: Long) {
            for (f in 0 until frames) for (c in 0 until channels) {
                if (abs(samples[f * channels + c].toInt()) > THRESHOLD) {
                    if (quiet[c] >= QUIET_FRAMES) starts[c] += at + f
                    quiet[c] = 0
                } else quiet[c]++
            }
        }
    }

    @Test fun blend() = runBlocking {
        val blends = args.getString("blends")?.toIntOrNull() ?: 20
        val audio = context.getSystemService(AudioManager::class.java)
        val volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC); val muted = audio.isStreamMute(AudioManager.STREAM_MUSIC)
        assertTrue("media volume $volume muted $muted: set it to 0 and muted first", args.getString("audible") == "true" || (volume == 0 && (muted || args.getString("zero_ok") == "true")))
        val activity = instrumentation.startActivitySync(android.content.Intent(context, FeatureTestActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.runOnMainSync { activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        out.delete()
        val files = listOf(clickTrack(File(context.cacheDir, "timing-left2k-160.wav"), 160, 0),
            clickTrack(File(context.cacheDir, "timing-right6k-160.wav"), 160, 1))
        // Where the detector puts a burst's start in each channel, against where it is.
        val bias = IntArray(2) { c -> (0 until 200).first { abs(clickSample(it, c).toInt()) > THRESHOLD } }
        val output = DeckOutput { log(it) }
        val bursts = Bursts(2)
        output.written = { samples, frames, at -> bursts.scan(samples, frames, at) }
        val ring = DeckRing(CLICK_RATE * 4, 2)
        lateinit var main: ExoPlayer; lateinit var deck: ExoPlayer
        withContext(Dispatchers.Main) {
            main = player(arrayOf(VolumeBoostProcessor(), output.mainTap), output.provider)
            deck = player(arrayOf(VolumeBoostProcessor(), DeckTap(ring)), DefaultAudioSink.AudioTrackProvider.DEFAULT)
            deck.volume = 0f
            main.setMediaItems(List(blends + 1) { MediaItem.fromUri(files[it % 2].toURI().toString()) }, 0, 5_000)
            main.prepare(); main.play()
        }
        log("deck_mix_start blends=$blends volume=$volume muted=$muted rate=$CLICK_RATE bias=${bias.toList()}")
        val results = ArrayList<String>()
        var worstMs = 0.0; var paired = 0; var within = 0; var gaps = 0; var missingBefore = 0L
        try {
            for (k in 0 until blends) {
                withTimeout(20_000) { while (withContext(Dispatchers.Main) { !main.isPlaying || main.currentMediaItemIndex != k }) delay(20) }
                delay(1_000)
                withContext(Dispatchers.Main) {
                    // Ahead of the main player's heard place by more than its track's buffer, so the ring holds what the hold needs.
                    deck.setMediaItem(MediaItem.fromUri(files[k % 2].toURI().toString()), main.currentPosition + DECK_LEAD_MS)
                    deck.prepare(); deck.play()
                }
                delay(1_500)
                val (startOut, entry) = withContext(Dispatchers.Main) {
                    val start = (main.currentPosition + 2_500 + 499) / 500 * 500
                    output.arm(DeckBlend(start * 1_000, ENTRY_MS * 1_000, (start + 4_000) * 1_000), ring)
                    main.seekTo(k + 1, ENTRY_MS - 1_000)
                    start to ENTRY_MS
                }
                withTimeout(15_000) { while (output.mixing || output.track?.mode == DeckTrack.Mode.HELD) delay(20) }
                delay(500)
                val reported = withContext(Dispatchers.Main) { deck.stop(); main.currentPosition }
                // The two songs' bursts inside the blend: each burst of the incoming song's channel against the nearest of the outgoing's.
                val inC = (k + 1) % 2; val outC = k % 2
                val (ins, outs) = synchronized(bursts) { bursts.starts[inC].map { it - bias[inC] } to bursts.starts[outC].map { it - bias[outC] } }
                val lastOut = outs.lastOrNull() ?: 0L
                val inside = ins.filter { it <= lastOut + 100 }.takeLast(12)
                val offsets = inside.mapNotNull { i -> outs.minByOrNull { abs(it - i) }?.let { o -> (i - o) * 1_000.0 / CLICK_RATE }?.takeIf { abs(it) < 250 } }
                // The outgoing song's bursts from 3 s before the seek to its end: 500 ms apart, every one.
                val spacing = outs.takeLast(16).zipWithNext { a, b -> b - a }.filter { it < CLICK_RATE * 5 } // not across songs
                val broken = spacing.count { abs(it - CLICK_RATE / 2) > 1 }
                val missing = ring.missing - missingBefore; missingBefore = ring.missing
                offsets.forEach { worstMs = maxOf(worstMs, abs(it)) }
                paired += offsets.size; within += offsets.count { abs(it) <= 2.0 }; gaps += broken
                val line = "deck_mix_blend n=$k start_ms=$startOut entry_ms=$entry offsets_ms=${offsets.map { "%.2f".format(it) }} " +
                    "out_spacing=${spacing.distinct()} broken=$broken ring_missing=$missing reported_ms=$reported underruns=${output.track?.underrunCount}"
                log(line); results += line
            }
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { main.release(); deck.release() }
            output.abandon()
            instrumentation.runOnMainSync { activity.finish() }
        }
        log("deck_mix_summary blends=${results.size} paired=$paired within_2ms=$within worst_ms=${"%.2f".format(worstMs)} " +
            "broken_spacings=$gaps ring_missing=${ring.missing}")
        assertTrue("no bursts paired", paired > 0)
    }

    private fun player(stages: Array<androidx.media3.common.audio.AudioProcessor>, provider: DefaultAudioSink.AudioTrackProvider): ExoPlayer {
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioProcessors(stages).setEnableFloatOutput(false)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams).setAudioTrackProvider(provider).build()
        }
        return ExoPlayer.Builder(context, renderers).experimentalSetDynamicSchedulingEnabled(false).build()
    }
}

private const val THRESHOLD = 2_000
private const val QUIET_FRAMES = CLICK_RATE / 10
private const val ENTRY_MS = 10_000L
private const val DECK_LEAD_MS = 2_000L
