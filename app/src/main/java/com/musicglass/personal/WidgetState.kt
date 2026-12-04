package com.musicglass.personal

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

/*
 * The home widgets (owner, 4 Dec 2026): the cover is shown whole, flush with the edge, on the colour of the song.
 * Here is what they show and how much room they have; RiffWidgets draws the six that follow the player, SpeedDialWidget
 * and EncoreWidget the other two. Each kept the receiver it had before 0.46.0, so a widget already placed stays.
 */
internal const val WIDGET_SMALL = 0
internal const val WIDGET_BAR = 1
internal const val WIDGET_COVER = 2
internal const val WIDGET_PLAYER = 3
internal const val WIDGET_UP_NEXT = 4
internal const val WIDGET_RING = 5

/** [progress]: the widget shows where the song is. [usual]: its size in dp where the launcher does not say. */
internal class WidgetPreset(private val titleRes: Int, val receiver: Class<out AppWidgetProvider>, val layout: Int, val usual: WidgetRoom, val progress: Boolean = true) { val title: String get() = string(titleRes) }
/** The order is the one of the constants above, and of every widget placed before: never change it. */
internal val riffWidgetPresets = listOf(
    WidgetPreset(R.string.widget_small_name, CompactRiffWidget::class.java, R.layout.widget_small, WidgetRoom(170, 98), progress = false),
    WidgetPreset(R.string.widget_bar_name, WideRiffWidget::class.java, R.layout.widget_bar, WidgetRoom(351, 98)),
    WidgetPreset(R.string.widget_cover_name, ArtworkRiffWidget::class.java, R.layout.widget_cover, WidgetRoom(170, 314)),
    WidgetPreset(R.string.widget_player_name, PlayerRiffWidget::class.java, R.layout.widget_player, WidgetRoom(351, 206)),
    WidgetPreset(R.string.widget_up_next_name, LargeRiffWidget::class.java, R.layout.widget_up_next, WidgetRoom(351, 422)),
    WidgetPreset(R.string.widget_ring_name, CircleRiffWidget::class.java, R.layout.widget_ring, WidgetRoom(170, 206)))
/** All eight, as Settings offers them. */
internal val riffWidgetChoices: List<Pair<Int, Class<out AppWidgetProvider>>> = listOf(
    R.string.widget_player_name to PlayerRiffWidget::class.java, R.string.widget_dial_name to SpeedDialWidget::class.java,
    R.string.widget_bar_name to WideRiffWidget::class.java, R.string.widget_up_next_name to LargeRiffWidget::class.java,
    R.string.encore_widget_name to EncoreWidget::class.java, R.string.widget_cover_name to ArtworkRiffWidget::class.java,
    R.string.widget_ring_name to CircleRiffWidget::class.java, R.string.widget_small_name to CompactRiffWidget::class.java)

internal const val WIDGET_CONTROL = "com.musicglass.personal.WIDGET_CONTROL"
/** While playing with the screen on, the widgets' progress is moved on this often; seeks and song changes move it at once. */
internal const val WIDGET_TICK_MS = 10_000L
internal const val WIDGET_NEXT_SONGS = 20
/** "queue": a song of Up next. "play": a cover of Speed dial. */
internal fun widgetCommandAllowed(command: String) = command in setOf("toggle", "previous", "next", "like", "shuffle", "queue", "play")

/** The item [ahead] songs on in the order the player will play them, or null when the queue ends first. */
internal fun Player.indexAhead(ahead: Int): Int? {
    val timeline = currentTimeline
    if (timeline.isEmpty) return null
    var index = currentMediaItemIndex
    repeat(ahead) {
        index = timeline.getNextWindowIndex(index, if (repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else repeatMode, shuffleModeEnabled)
        if (index == C.INDEX_UNSET) return null
    }
    return index
}
/** The next [most] songs in the order they will play; a queue that repeats is told once. */
internal fun Player.songsAhead(most: Int = WIDGET_NEXT_SONGS): List<QueueEntry> {
    val timeline = currentTimeline; if (timeline.isEmpty) return emptyList()
    val songs = ArrayList<QueueEntry>(); val from = currentMediaItemIndex; var index = from
    while (songs.size < most) {
        index = timeline.getNextWindowIndex(index, if (repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else repeatMode, shuffleModeEnabled)
        if (index == C.INDEX_UNSET || index == from) break
        songs += getMediaItemAt(index).widgetSong()
    }
    return songs
}
private fun MediaItem.widgetSong() = QueueEntry(mediaId, mediaMetadata.title?.toString().orEmpty(), mediaMetadata.artist?.toString().orEmpty(), mediaMetadata.artworkUri?.toString(), entryId(),
    mediaMetadata.durationMs?.takeIf { it > 0 && mediaMetadata.extras?.getBoolean("live") != true })
/**
 * Where the song a row of Up next stands for is now: the same entry of the queue; or, after a restart gave the entries
 * new names, the same song in the same place. Null when the list was an old one, and then nothing is played.
 */
internal fun Player.widgetSongAt(entry: String, mediaId: String, ahead: Int): Int? =
    (0 until mediaItemCount).firstOrNull { entry.isNotEmpty() && getMediaItemAt(it).entryId() == entry }
        ?: indexAhead(ahead)?.takeIf { mediaId.isNotEmpty() && getMediaItemAt(it).mediaId == mediaId }

/** Where the song was at [atMs] (elapsed realtime). */
internal data class WidgetProgress(val positionMs: Long = 0, val durationMs: Long = 0, val playing: Boolean = false, val atMs: Long = SystemClock.elapsedRealtime(), val speed: Float = 1f) {
    fun positionAt(now: Long) = (positionMs + if (playing) ((now - atMs) * speed).toLong() else 0).coerceIn(0, durationMs.coerceAtLeast(0))
    /** Thousandths of the song at [now]; none when its length is not known (a live stream). */
    fun permille(now: Long = SystemClock.elapsedRealtime()) = if (durationMs <= 0) 0 else (positionAt(now) * 1000 / durationMs).toInt()
    /** On the clock on the wall; null while paused or when nothing is known. */
    fun endsAt(now: Long = SystemClock.elapsedRealtime(), wall: Long = System.currentTimeMillis()): Long? =
        if (!playing || durationMs <= 0) null else wall + ((durationMs - positionAt(now)) / speed.coerceAtLeast(.1f)).toLong()
}

/** [liked]: null when the song cannot be liked (not signed in, not a YouTube Music song, live). */
internal data class WidgetState(val title: String = string(R.string.nothing_playing), val artist: String = "", val art: String? = null, val playing: Boolean = false, val available: Boolean = false,
    val liked: Boolean? = null, val shuffle: Boolean = false, val mediaId: String = "", val next: List<QueueEntry> = emptyList())

/** How much room a widget has, in dp, and how large words are. */
internal data class WidgetRoom(val width: Int, val height: Int, val text: Float = 1f) {
    /** How many lines of [size] sp fit in [height] dp, of at most [most]; none only where not even one does. */
    fun lines(height: Float, size: Float, most: Int) = (height / (size * LINE * text)).toInt().coerceIn(0, most)
    companion object { const val LINE = 1.22f }
}
/** Launchers give two sizes, for the phone held upright and on its side. */
internal fun widgetRoom(context: Context, options: Bundle?, usual: WidgetRoom): WidgetRoom {
    val side = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val width = options?.getInt(if (side) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0
    val height = options?.getInt(if (side) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
    return WidgetRoom(if (width > 0) width else usual.width, if (height > 0) height else usual.height, context.resources.configuration.fontScale)
}

/** The cover's width and height in [room], for the widget [preset]: whole and square, unless the rest would have no room. */
internal fun widgetCover(preset: Int, room: WidgetRoom): Pair<Int, Int> {
    val (w, h) = room
    return when (preset) {
        WIDGET_SMALL -> minOf(h, maxOf(w - 62, w / 3)) to h
        WIDGET_BAR -> minOf(h, w * 2 / 5) to h
        WIDGET_COVER -> w to minOf(w * 3 / 2, maxOf(h - COVER_WORDS, h * 2 / 5))
        WIDGET_PLAYER -> minOf(h, maxOf(w - PLAYER_BUTTONS, w / 3)) to h
        WIDGET_UP_NEXT -> (if (upNextList(room)) minOf(158, w * 9 / 20) else minOf(h - 20, w * 9 / 20)).let { it to it }
        else -> minOf(w, h - RING_BUTTONS).coerceAtLeast(60).let { it to it }
    }
}
/** Whether Up next has room for its list, or is only the song that plays. */
internal fun upNextList(room: WidgetRoom) = room.height >= 260
/** Under the cover of Cover: two lines, the line of progress and the buttons. */
internal const val COVER_WORDS = 136
/** Beside the cover of Player: three buttons. */
internal const val PLAYER_BUTTONS = 148
/** Under the circle of Ring. */
internal const val RING_BUTTONS = 48
