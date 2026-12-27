package com.musicglass.desktop

import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

/** R3.19: the dock's second line. Owner's phone rule (PlayerPresentation.miniPlayerStatus), without a notice state. */
internal data class DockStatus(val text:String,val failed:Boolean,val retry:Boolean)

/**
 * A failure replaces the artist line with its message and turns Play into Retry (an explicit Play already rebuilds a
 * failed worker). Buffering while playback is wanted reads "Loading…"; otherwise the artist is shown.
 */
internal fun dockStatus(failure:String?,buffering:Boolean,wantsPlayback:Boolean):DockStatus?=when {
    failure!=null->DockStatus(failure,failed=true,retry=true)
    buffering&&wantsPlayback->DockStatus("Loading…",failed=false,retry=false)
    else->null
}

/**
 * 28 December 2026: a song that took seconds to open showed Pause at 0:00 and nothing else. True once [wanted] playback of
 * [entry] has not moved for [SLOW_START_MS], until its first sound. A phone being controlled keeps its own time: [here] is false.
 */
@Composable
internal fun rememberSlowStart(clock: StateFlow<PlaybackClock>, entry: String?, wanted: Boolean, here: Boolean = true): Boolean {
    var slow by remember(entry) { mutableStateOf(false) }
    LaunchedEffect(clock, entry, wanted, here) {
        if (!wanted || !here || entry == null) { slow = false; return@LaunchedEffect }
        clock.map { it.playing }.distinctUntilChanged().collectLatest { moving ->
            if (!moving) delay(SLOW_START_MS) // motion: music-timed
            slow = !moving
        }
    }
    return slow && wanted && here
}
internal const val SLOW_START_MS = 900L
