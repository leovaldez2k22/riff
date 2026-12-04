package com.musicglass.personal

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The way between the building and the rooms. A room takes the player's place while a station plays, or while one is being
 * tuned in; it opens out of the window that was tapped, or out of the mini player, and closes into the window of the station
 * one ended at.
 */
@Stable internal class RadioRooms(private val scope: CoroutineScope) {
    /** The station being tuned in, before it plays. */
    var tuning by mutableStateOf<RadioStation?>(null); private set
    /** Its stream is with the player. Before that the player may still hold it from another day. */
    var sent by mutableStateOf(false); private set
    /** It could not be had. */
    var trouble by mutableStateOf(false); private set
    /** The stations in the order of the building; the rooms above and below are its neighbours. */
    var order by mutableStateOf<List<RadioStation>>(emptyList())
    /** The room one is in, whether it plays yet or not. The building keeps its window in sight behind it. */
    var here by mutableStateOf<String?>(null)
    /** The picture has the whole screen, also where the player is a pane. */
    var full by mutableStateOf(false)
    /** The windows on screen, by station; a station on the top floor has a second one there. */
    private val windows = HashMap<String, Rect>()
    /** Where the building is on the screen, and its own coordinates: while a room is open the building is drawn larger than it is. */
    var place = Rect.Zero
    var building: LayoutCoordinates? = null
    fun windowAt(key: String, at: LayoutCoordinates) { building?.takeIf { it.isAttached && at.isAttached }?.let { windows[key] = it.localBoundingBoxOf(at, false).translate(place.topLeft) } }
    fun windowGone(key: String) { windows.remove(key) }
    /** The window the open room came out of. Null: the mini player. */
    var origin by mutableStateOf<Rect?>(null); private set
    var progress by mutableStateOf<() -> Float>({ 0f })
    private var job: Job? = null

    fun from(key: String?) { origin = key?.let(windows::get) }
    /** Closing: into the window of the station one is at, when the building shows it. */
    fun closing() { origin = here?.let { windows[it] ?: windows[TOP + it] } }
    /** Plays [station]; a station asked for before and not playing yet is let go. */
    fun tune(station: RadioStation, play: suspend (RadioStation) -> Boolean) {
        job?.cancel(); tuning = station; here = station.id; trouble = false; sent = false
        job = scope.launch { val found = play(station); if (tuning == station) { if (found) sent = true else trouble = true } }
    }
    /** What plays now is known: a station that plays is not being tuned in any more. */
    fun playing(mediaId: String) { if (sent && tuning != null && "yt:" + tuning?.id == mediaId) { tuning = null; trouble = false } }
    /** Pause, before it plays. */
    fun stop() { job?.cancel(); tuning = null; trouble = false }
    /** Out of the room before the station was found: the search goes on, and only its failure is dropped. */
    fun left() { if (trouble) { tuning = null; trouble = false } }
}
/** Before the station's id: its window on the top floor. */
internal const val TOP = "top:"
internal val LocalRadioRooms = compositionLocalOf<RadioRooms?> { null }

/** The rooms to swipe through from [current]: the building's order, with [current] in front when the building does not have it. */
internal fun roomOrder(building: List<RadioStation>, current: RadioStation): List<RadioStation> =
    if (building.any { it.id == current.id }) building else listOf(current) + building
