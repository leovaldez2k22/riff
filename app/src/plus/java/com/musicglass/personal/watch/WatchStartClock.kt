package com.musicglass.personal.watch

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.PictureStill
import com.musicglass.personal.PlaybackGateway
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * When each step between the tap on a video and its picture came, in milliseconds from the tap: "looked" (its place and what is
 * kept of it), "resolved" (YouTube's answer), "prepared" (the player has it and loads), "frame" (its first picture) and "plays"
 * (its sound). Only for the debug log, and only numbers.
 */
internal class StartClock(private val now: () -> Long = SystemClock::elapsedRealtime) {
    private val tapped = now()
    private val steps = LinkedHashMap<String, Long>()
    /** Only the first time counts: a second look at a step says nothing about the start. */
    fun at(step: String) { if (step !in steps) steps[step] = now() - tapped }
    fun line(): String = "start" + steps.entries.joinToString("") { " ${it.key}=${it.value}" }

    /** Waits for what the player does with [mediaId] and writes the line, also when it stays unfinished. */
    suspend fun follow(playback: PlaybackGateway, mediaId: String) {
        if (!BuildConfig.DEBUG) return
        val before = PictureStill.came
        withTimeoutOrNull(LONGEST_MS) { coroutineScope {
            launch { snapshotFlow { playback.state.mediaId == mediaId }.first { it }; at("prepared") }
            launch { snapshotFlow { playback.state.mediaId == mediaId && PictureStill.came != before }.first { it }; at("frame") }
            launch { snapshotFlow { playback.state.mediaId == mediaId && playback.state.playing }.first { it }; at("plays") }
        } }
        Log.i("RiffWatch", line())
    }
    private companion object { const val LONGEST_MS = 20_000L }
}
