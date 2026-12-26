package com.musicglass.personal

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * The six widgets that follow the player. A new song sends its pictures; play, pause, like and shuffle only words and
 * buttons; the ten-second progress only the line.
 */
internal object RiffWidgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val generation = AtomicLong()
    private val drawing = Mutex()
    private var current: WidgetState? = null
    @Volatile private var progress = WidgetProgress()
    /** Whether a widget that shows progress is on the home screen, as of the last full update. */
    @Volatile private var progressShown = false
    @Volatile private var nextShown = false
    /** What Up next lists, for the service that fills it. Null until this process has drawn a widget. */
    @Volatile var listed: UpNext? = null; private set
    class UpNext(val songs: List<QueueEntry>, val starts: List<Long?>, val tone: Int)
    /** What a placed widget shows now: the same picture is not sent again, and the one before slides away. */
    private class Shown(val picture: Any, val cover: Bitmap, val song: String?)
    private val shown = HashMap<Int, Shown>()
    private var tries = 0
    /** A little longer than widget_cover_in. */
    private const val SLIDE_MS = 420L
    private const val COVER_TRIES = 4
    private const val COVER_AGAIN_MS = 5_000L
    /** Sent instead of a whole widget when its picture stays. */
    class Look(val cover: Bitmap?, val tone: Int, val before: Bitmap? = null)

    fun token(context: Context): String {
        val prefs = context.getSharedPreferences("widget_control", Context.MODE_PRIVATE)
        synchronized(this) { return prefs.getString("token", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("token", it).apply() } }
    }

    private var lastTimeline: Timeline? = null; private var lastOrder: Any? = null; private var lastNext: List<QueueEntry> = emptyList()
    /** Read again only when the queue, the song or the order changed: this runs on every event of the player. */
    private fun next(player: Player): List<QueueEntry> {
        val order = listOf(player.currentMediaItemIndex, player.shuffleModeEnabled, player.repeatMode)
        if (player.currentTimeline !== lastTimeline || order != lastOrder) { lastTimeline = player.currentTimeline; lastOrder = order; lastNext = player.songsAhead() }
        return lastNext
    }
    /** [seeked]: the position jumped, so the progress is sent even when nothing else changed. */
    fun publish(context: Context, player: Player, liked: Boolean?, seeked: Boolean = false) {
        val item = player.currentMediaItem; val meta = item?.mediaMetadata
        val state = if (item == null) WidgetState() else WidgetState(meta?.title?.toString().orEmpty(), meta?.artist?.toString().orEmpty(), meta?.artworkUri?.toString(),
            // What a tap would do, so the button does not change back and forth while the next song loads.
            toggleShouldPause(player.isPlaying, player.playWhenReady, player.playbackState == Player.STATE_IDLE, player.playbackState == Player.STATE_ENDED), true,
            liked, player.shuffleModeEnabled, item.mediaId, next(player))
        val now = progressOf(player); val moved = now.playing != progress.playing || now.durationMs != progress.durationMs || now.speed != progress.speed
        progress = now
        if (state == current) { if (seeked || moved) { tick(context); if (nextShown) scope.launch { list(context.applicationContext, state, listed?.tone ?: WidgetPictures.PLAIN, false) } }; return }
        val other = state.mediaId != current?.mediaId; current = state; refresh(context, whole = false)
        if (other || SpeedDialWidgets.playing != state.playing) SpeedDialWidgets.playing(context, state)
    }
    /** Moves the progress on without sending the cover again. */
    fun tick(context: Context, player: Player) { progress = progressOf(player); tick(context) }
    // A live stream reports its replay window as a length, with the position at its end; it has no length to show.
    private fun progressOf(player: Player) = WidgetProgress(player.currentPosition, player.duration.takeIf { it != C.TIME_UNSET && !player.isCurrentMediaItemLive } ?: 0, player.isPlaying, speed = player.playbackParameters.speed)
    private fun tick(context: Context) {
        if (!progressShown) return
        val app = context.applicationContext
        scope.launch { drawing.withLock {
            val now = progress
            val manager = AppWidgetManager.getInstance(app)
            riffWidgetPresets.forEachIndexed { preset, it ->
                if (!it.progress) return@forEachIndexed
                val ids = manager.getAppWidgetIds(ComponentName(app, it.receiver)).takeIf { ids -> ids.isNotEmpty() } ?: return@forEachIndexed
                manager.partiallyUpdateAppWidget(ids, RemoteViews(app.packageName, it.layout).also { views -> showProgress(views, preset, now) })
            }
        } }
    }

    /** What plays or, when nothing has since the app started, the saved queue of the owner or of this phone. Never one from before owners existed. */
    private suspend fun state(app: Context): WidgetState = current ?: suspendCatching {
        val process = AppContainer.get(app); process.stateReady.await()
        process.snapshots.newest(listOfNotNull(OfflineMusicStore.get(app).currentScope.takeIf { it != UNVERIFIED_SCOPE_KEY }, DEVICE_LOCAL_SCOPE_KEY))?.snapshot?.let(::savedWidgetState)
    }.getOrNull() ?: WidgetState()

    /** [whole]: every picture again, as after the launcher asked for it or a widget changed its size. */
    fun refresh(context: Context, whole: Boolean = true, finished: () -> Unit = {}) {
        val app = context.applicationContext; val ticket = generation.incrementAndGet()
        scope.launch { try {
            val manager = AppWidgetManager.getInstance(app)
            val placed = riffWidgetPresets.mapIndexed { preset, it -> preset to manager.getAppWidgetIds(ComponentName(app, it.receiver)).toList() }.filter { it.second.isNotEmpty() }
            if (placed.isEmpty()) { progressShown = false; nextShown = false; drawing.withLock { shown.clear() }; return@launch }
            val state = state(app)
            val rooms = placed.flatMap { (preset, ids) -> ids.map { id -> Triple(preset, id, widgetRoom(app, manager.getAppWidgetOptions(id), riffWidgetPresets[preset].usual)) } }
            val tone = WidgetPictures.tone(app, state)
            fun key(preset: Int, room: WidgetRoom) = listOf(state.art, state.title, state.available, tone, room, preset)
            val draws = whole || drawing.withLock { rooms.any { (preset, id, room) -> shown[id]?.picture != key(preset, room) } }
            val source = if (!draws) null else WidgetPictures.load(app, state.art, WidgetPictures.px(app, rooms.maxOf { (preset, _, room) -> widgetCover(preset, room).let { maxOf(it.first, it.second) } }))
            if (ticket != generation.get()) return@launch
            progressShown = placed.any { riffWidgetPresets[it.first].progress }; nextShown = placed.any { it.first == WIDGET_UP_NEXT }
            drawing.withLock { val slid = ArrayList<() -> Unit>(); val moves = android.animation.ValueAnimator.areAnimatorsEnabled(); rooms.forEach { (preset, id, room) ->
                val key = key(preset, room); val before = shown[id]
                if (!whole && before?.picture == key) { manager.partiallyUpdateAppWidget(id, views(app, preset, id, state, null, room, progress)); return@forEach }
                val cover = picture(app, preset, room, source, tone, !state.available)
                val slides = moves && preset != WIDGET_RING && !whole && before != null && before.song != state.mediaId && before.cover.width == cover.width && before.cover.height == cover.height
                // A cover that would not load is asked for again below, and at the next change.
                manager.updateAppWidget(id, views(app, preset, id, state, Look(cover, tone, before?.cover?.takeIf { slides }), room, progress))
                if (slides) slid += { manager.updateAppWidget(id, views(app, preset, id, state, Look(cover, tone), room, progress)) }
                shown[id] = Shown(if (source == null && state.art != null) Unit else key, cover, state.mediaId)
            }
                // Android keeps what was last sent whole and shows all of it again with every later part: without this the cover would slide in anew each time.
                if (slid.isNotEmpty()) { delay(SLIDE_MS); slid.forEach { it() } }
            }
            if (nextShown) list(app, state, tone, whole || draws)
            if (!draws || source != null || state.art == null) tries = 0
            else if (tries < COVER_TRIES) { tries++; val missing = ticket; scope.launch { delay(COVER_AGAIN_MS * tries); if (missing == generation.get()) refresh(app, whole = false) } }
        } finally { finished() } }
    }
    private fun list(app: Context, state: WidgetState, tone: Int, fromTop: Boolean) {
        val manager = AppWidgetManager.getInstance(app); val ids = manager.getAppWidgetIds(ComponentName(app, LargeRiffWidget::class.java))
        listed = UpNext(state.next, queueStartTimes(state.next, progress.endsAt(), progress.speed), tone)
        if (fromTop) ids.forEach { manager.partiallyUpdateAppWidget(it, RemoteViews(app.packageName, R.layout.widget_up_next).apply { setScrollPosition(R.id.widget_list, 0) }) }
        manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
    }
    /** For the list when Android starts it before any widget was drawn. */
    suspend fun listNow(app: Context): UpNext = listed ?: state(app).let { UpNext(it.next, it.next.map { null }, WidgetPictures.tone(app, it)) }

    internal fun picture(context: Context, preset: Int, room: WidgetRoom, source: Bitmap?, tone: Int, mark: Boolean): Bitmap {
        val (wide, high) = widgetCover(preset, room)
        // A picture has a largest size. Where one side meets it, the other gives way as well: the launcher gives the cover the shape of its picture.
        val most = WidgetPictures.px(context, maxOf(wide, high)); val part = most / maxOf(wide, high).coerceAtLeast(1).toFloat()
        val w = (wide * part).toInt().coerceAtLeast(1); val h = (high * part).toInt().coerceAtLeast(1); val c = WidgetPictures.corner(context) * part / context.resources.displayMetrics.density
        // Up next's cover has only its inner corner round; before Android 12 each also carries the corners of the widget it touches.
        return when (preset) {
            WIDGET_RING -> WidgetPictures.ring(context, source, w, tone, mark)
            WIDGET_COVER -> WidgetPictures.cover(context, source, w, h, tone, mark, floatArrayOf(c, c, 0f, 0f))
            WIDGET_UP_NEXT -> WidgetPictures.cover(context, source, w, h, tone, mark, floatArrayOf(c, 0f, 22 * part, if (upNextList(room)) 0f else c))
            else -> WidgetPictures.cover(context, source, w, h, tone, mark, floatArrayOf(c, 0f, 0f, c))
        }
    }

    /** The widget [preset] as [state] has it. Without a [look] its pictures and colour stay as they were sent before. */
    internal fun views(context: Context, preset: Int, id: Int, state: WidgetState, look: Look?, room: WidgetRoom = riffWidgetPresets[preset].usual, progress: WidgetProgress = WidgetProgress()): RemoteViews {
        val views = RemoteViews(context.packageName, riffWidgetPresets[preset].layout)
        if (look != null) showCover(context, views, preset, look)
        showWords(views, preset, state, room)
        views.setImageViewResource(R.id.widget_toggle, if (state.playing) R.drawable.widget_pause else R.drawable.widget_toggle)
        // Named for what a tap does now, in the same update that swaps the icon (Q18-032).
        views.setContentDescription(R.id.widget_toggle, string(if (state.playing) R.string.pause else R.string.play))
        // Cover has three places and no other use for the first while a song cannot be liked.
        val back = preset == WIDGET_COVER && state.liked == null
        val liking = preset in setOf(WIDGET_BAR, WIDGET_COVER, WIDGET_PLAYER, WIDGET_UP_NEXT); val shuffling = preset in setOf(WIDGET_PLAYER, WIDGET_UP_NEXT)
        if (liking) {
            // Where it stands at the end, it is kept in place but unseen when the song cannot be liked, so the others do not move.
            views.setViewVisibility(R.id.widget_like, if (state.liked == null) (if (preset == WIDGET_UP_NEXT) View.INVISIBLE else View.GONE) else if (preset == WIDGET_BAR && room.width < 300) View.GONE else View.VISIBLE)
            views.setImageViewResource(R.id.widget_like, if (state.liked == true) R.drawable.widget_heart_filled else R.drawable.widget_heart)
            views.setContentDescription(R.id.widget_like, string(if (state.liked == true) R.string.liked else R.string.like_on_youtube_music))
            if (back) { views.setViewVisibility(R.id.widget_like, View.VISIBLE); views.setImageViewResource(R.id.widget_like, R.drawable.widget_previous); views.setContentDescription(R.id.widget_like, string(R.string.widget_previous)) }
        }
        if (shuffling) {
            views.setInt(R.id.widget_shuffle, "setBackgroundResource", if (state.shuffle) R.drawable.widget_button_on else R.drawable.widget_button)
            views.setContentDescription(R.id.widget_shuffle, string(if (state.shuffle) R.string.shuffle_on else R.string.shuffle_off))
        }
        if (riffWidgetPresets[preset].progress) showProgress(views, preset, progress)
        val open = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        views.setOnClickPendingIntent(android.R.id.background, open)
        if (preset == WIDGET_RING) views.setOnClickPendingIntent(R.id.widget_open, open)
        val controls = buildList {
            add("toggle" to R.id.widget_toggle)
            if (preset in setOf(WIDGET_PLAYER, WIDGET_UP_NEXT, WIDGET_RING)) add("previous" to R.id.widget_previous)
            if (preset != WIDGET_SMALL) add("next" to R.id.widget_next)
            if (back) add("previous" to R.id.widget_like) else if (liking && state.liked != null) add("like" to R.id.widget_like)
            if (shuffling) add("shuffle" to R.id.widget_shuffle)
        }
        controls.forEachIndexed { offset, (command, view) -> views.setOnClickPendingIntent(view, if (state.available) widgetTap(context, id, offset, command) else open) }
        if (preset == WIDGET_UP_NEXT && look != null) {
            views.setRemoteAdapter(R.id.widget_list, UpNextWidgetService.intent(context, id))
            views.setPendingIntentTemplate(R.id.widget_list, widgetTap(context, id, 7, "queue", fillsIn = true))
        }
        return views
    }

    private fun showCover(context: Context, views: RemoteViews, preset: Int, look: Look) {
        // Ring has no ground to see through, only a cover and two round buttons.
        val glass = preset != WIDGET_RING && Edition.glassWidgets(context)
        if (glass) { WidgetGlass.lay(views); views.setInt(R.id.widget_ground, "setImageAlpha", WidgetGlass.COVERS) }
        views.setInt(R.id.widget_ground, "setColorFilter", if (glass) WidgetGlass.tone(look.tone) else look.tone)
        if (preset == WIDGET_RING) {
            views.setInt(R.id.widget_ground_2, "setColorFilter", look.tone)
            look.cover?.let { views.setImageViewBitmap(R.id.widget_art, it) }
            return
        }
        val one = when (preset) { WIDGET_COVER -> R.layout.widget_cover_wide; WIDGET_UP_NEXT -> R.layout.widget_cover_own; else -> R.layout.widget_cover_tall }
        // The new cover slides in over the one before, which lies still beneath it.
        views.removeAllViews(R.id.widget_covers)
        val slides = look.before != null && look.cover != null
        views.setViewVisibility(R.id.widget_before, if (slides) View.VISIBLE else View.GONE)
        views.setImageViewBitmap(R.id.widget_before, look.before.takeIf { slides })
        if (slides) views.addView(R.id.widget_covers, RemoteViews(context.packageName, one))
        look.cover?.let { views.addView(R.id.widget_covers, RemoteViews(context.packageName, one).apply { setImageViewBitmap(R.id.widget_art, it) }) }
        if (slides) views.showNext(R.id.widget_covers)
    }

    private fun showWords(views: RemoteViews, preset: Int, state: WidgetState, room: WidgetRoom) {
        // Said aloud by every one of them, also where there is no room for a name.
        views.setContentDescription(android.R.id.background, listOf(state.title, state.artist).filter { it.isNotBlank() }.joinToString(", "))
        if (preset == WIDGET_RING) return
        views.setTextViewText(R.id.widget_title, state.title); views.setTextViewText(R.id.widget_artist, state.artist)
        val named = if (preset == WIDGET_SMALL) room.width >= 230 else if (preset == WIDGET_BAR) room.width >= 250 else true
        if (preset == WIDGET_SMALL) views.setViewVisibility(R.id.widget_words, if (named) View.VISIBLE else View.INVISIBLE)
        val second = preset == WIDGET_PLAYER && room.height >= 180
        if (preset == WIDGET_PLAYER) views.setViewVisibility(R.id.widget_second, if (second) View.VISIBLE else View.GONE)
        val list = preset == WIDGET_UP_NEXT && upNextList(room)
        if (preset == WIDGET_UP_NEXT) {
            views.setViewVisibility(R.id.widget_list, if (list) View.VISIBLE else View.GONE); views.setViewVisibility(R.id.widget_foot, if (list) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.widget_foot_words, string(if (state.playing || !state.available) R.string.up_next else R.string.paused))
        }
        val cover = widgetCover(preset, room).second
        val (height, size, most) = when (preset) {
            WIDGET_PLAYER -> Triple(room.height - 24f - 48f - (if (second) 48f else 0f) - 9f, 18f, 2)
            WIDGET_COVER -> Triple(room.height - cover - 17f - 48f - 9f, 17f, 2)
            WIDGET_UP_NEXT -> Triple(cover - 15f - 48f, 20f, 3)
            else -> Triple(room.height - 8f, 16f, 2)
        }
        val line = size * WidgetRoom.LINE * room.text; val detail = 2 + 14 * WidgetRoom.LINE * room.text
        val both = state.artist.isNotBlank() && height >= line + detail
        views.setViewVisibility(R.id.widget_artist, if (both && named) View.VISIBLE else View.GONE)
        val lines = room.lines(height - if (both) detail else 0f, size, most)
        views.setInt(R.id.widget_title, "setMaxLines", lines.coerceAtLeast(1))
        views.setViewVisibility(R.id.widget_title, if (named && lines > 0) View.VISIBLE else View.INVISIBLE)
        views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, size)
    }

    private fun showProgress(views: RemoteViews, preset: Int, progress: WidgetProgress) {
        val at = progress.permille(SystemClock.elapsedRealtime())
        // Bar is filled by the song: what is drawn is the shade over the rest of it.
        views.setProgressBar(R.id.widget_progress, 1000, if (preset == WIDGET_BAR) 1000 - at else at, false)
    }
}

/** The state a saved queue gives: paused, with nothing known about likes. */
internal fun savedWidgetState(saved: PlaybackSnapshot): WidgetState? {
    val song = saved.queue.getOrNull(saved.index) ?: return null
    return WidgetState(song.title, song.artist, song.artworkUrl, playing = false, available = true, shuffle = saved.shuffle, mediaId = song.mediaId,
        next = saved.queue.drop(saved.index + 1).take(WIDGET_NEXT_SONGS).map { QueueEntry(it.mediaId, it.title, it.artist, it.artworkUrl, "", it.durationMs.takeIf { ms -> ms > 0 }, it.automatic) })
}

/** A tap that the playback service carries out. [fillsIn]: the row that is tapped adds which song it stands for. */
internal fun widgetTap(context: Context, id: Int, offset: Int, command: String, fillsIn: Boolean = false, extras: Bundle = Bundle()): PendingIntent =
    PendingIntent.getForegroundService(context, id * 16 + offset, Intent(context, MusicPlaybackService::class.java).setAction(WIDGET_CONTROL).putExtra("widgetToken", RiffWidgets.token(context)).putExtra("command", command).putExtras(extras),
        PendingIntent.FLAG_UPDATE_CURRENT or if (fillsIn && android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else if (fillsIn) 0 else PendingIntent.FLAG_IMMUTABLE)

abstract class RiffWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { val pending = goAsync(); RiffWidgets.refresh(context) { pending.finish() } }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) { val pending = goAsync(); RiffWidgets.refresh(context) { pending.finish() } }
}
// Their names are older than what they show: a placed widget is known by its class.
/** Small. */ class CompactRiffWidget : RiffWidgetProvider()
/** Bar. */ class WideRiffWidget : RiffWidgetProvider()
/** Cover. */ class ArtworkRiffWidget : RiffWidgetProvider()
/** Player. */ class PlayerRiffWidget : RiffWidgetProvider()
/** Up next. */ class LargeRiffWidget : RiffWidgetProvider()
/** Ring. */ class CircleRiffWidget : RiffWidgetProvider()
