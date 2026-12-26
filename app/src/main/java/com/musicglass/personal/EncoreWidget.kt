package com.musicglass.personal

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Encore on the home screen: this week's covers in a heap as they came to lie, the time listened today and, with room for
 * it, this week. Drawn again when a play ends and when the app is left, and every three hours by the launcher so a new day
 * starts at zero. A tap opens Encore.
 */
internal object EncoreWidgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val usual = WidgetRoom(351, 206)
    internal const val GROUND = 0xFF29212E.toInt()
    /** What it says; the covers are [songs], the most heard first. */
    internal class Told(val today: Long, val week: Long, val songs: List<EncoreItem>)

    fun refresh(context: Context, finished: () -> Unit = {}) {
        val app = context.applicationContext
        scope.launch { try {
            val manager = AppWidgetManager.getInstance(app); val ids = manager.getAppWidgetIds(ComponentName(app, EncoreWidget::class.java))
            if (ids.isEmpty()) return@launch
            val glass = Edition.glassWidgets(app); val colour = Edition.widgetAccent(app)?.let { ground(it) } ?: GROUND
            val ground = if (glass) androidx.core.graphics.ColorUtils.setAlphaComponent(WidgetGlass.tone(colour), WidgetGlass.COVERS) else colour
            val told = suspendCatching { told(app, LocalDate.now()) }.getOrNull() ?: Told(0, 0, emptyList())
            ids.forEach { id ->
                val room = widgetRoom(app, manager.getAppWidgetOptions(id), usual); val floor = encoreFloor(room)
                val world = encoreHeap(told.songs, floor)
                val covers = coroutineScope { told.songs.take(world.size).mapIndexed { i, song -> async { WidgetPictures.load(app, song.artwork, WidgetPictures.px(app, world[i].size.toInt())) } }.awaitAll() }
                val picture = WidgetPictures.heap(app, covers, world, room.width, room.height, floor.x, floor.y, ground)
                manager.updateAppWidget(id, views(app, id, told, picture, room))
            }
        } finally { finished() } }
    }
    /** The same listening as the Encore page counts: this account's and this phone's. */
    internal suspend fun told(app: Context, today: LocalDate): Told {
        val process = AppContainer.get(app); process.stateReady.await(); val scopes = encoreScopes(OfflineMusicStore.get(app).currentScope); val first = EncorePeriod.firstDayOfWeek()
        val week = EncorePeriod.containing(EncoreRange.Week, today, first, null)
        return Told(process.encore.quick(scopes, EncorePeriod.containing(EncoreRange.Day, today, first, null)).first, process.encore.quick(scopes, week).first,
            process.encore.top(scopes, week, EncoreKind.SONG, EncoreSort.Minutes, HEAP_COVERS))
    }
    private fun ground(accent: Int): Int { val c = pageTone(androidx.compose.ui.graphics.Color(accent), PageColour.ENCORE); return android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()) }

    internal fun views(context: Context, id: Int, told: Told, picture: Bitmap?, room: WidgetRoom = usual): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_encore); val wide = encoreWide(room); val density = context.resources.displayMetrics.density
        fun px(dp: Float) = (dp * density).toInt()
        if (Edition.glassWidgets(context)) WidgetGlass.lay(views)
        if (picture != null) views.setImageViewBitmap(R.id.widget_encore_heap, picture)
        views.setTextViewText(R.id.widget_encore_time, if (told.today > 0) encoreDuration(told.today) else string(R.string.encore_widget_none))
        views.setTextViewText(R.id.widget_encore_week, encoreDuration(told.week))
        val week = told.week > 0 && (wide || told.today <= 0) && room.height >= 150 * room.text.coerceAtLeast(1f)
        for (view in listOf(R.id.widget_encore_week, R.id.widget_encore_week_detail)) views.setViewVisibility(view, if (week) View.VISIBLE else View.GONE)
        // Wide: the words stand at the end, beside the heap. Narrow: above it. Low, as it was before 0.46.0: at the start, beside two or three covers.
        val words = encoreWords(room)
        if (wide) views.setViewPadding(R.id.widget_encore_words, px(room.width - words), px(20f), px(8f), px(8f)) else views.setViewPadding(R.id.widget_encore_words, px(16f), px(if (room.height < ENCORE_LOW) 8f else 15f), px(6f), px(8f))
        views.setInt(R.id.widget_encore_words, "setGravity", if (room.height < ENCORE_LOW) Gravity.CENTER_VERTICAL else Gravity.TOP)
        views.setTextViewTextSize(R.id.widget_encore_time, android.util.TypedValue.COMPLEX_UNIT_SP, if (wide) 23f else if (room.height < ENCORE_LOW) 18f else 25f)
        val most = told.songs.firstOrNull()?.let { string(R.string.encore_widget_top, it.title) }
        views.setContentDescription(android.R.id.background, listOfNotNull(string(R.string.encore_widget_name), string(R.string.encore_today) + ": " + (if (told.today > 0) encoreDuration(told.today) else string(R.string.encore_widget_none)),
            if (told.week > 0) string(R.string.encore_this_week) + ": " + encoreDuration(told.week) else null, most).joinToString(". "))
        views.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, id, Intent(AppShortcut.Encore.action).setClass(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        return views
    }
}
internal const val ENCORE_LOW = 130
internal fun encoreWide(room: WidgetRoom) = room.width >= 260 && room.height >= ENCORE_LOW
/** How wide the words are. They grow with the size of text, up to half of the widget. */
private fun encoreWords(room: WidgetRoom) = if (encoreWide(room)) minOf(122f * room.text.coerceAtLeast(1f), room.width / 2f) else room.width.toFloat()

/** Where the covers lie, in dp from the corner of the widget. */
internal class EncoreFloor(val x: Float, val y: Float, val width: Float, val height: Float)
internal fun encoreFloor(room: WidgetRoom): EncoreFloor = when {
    encoreWide(room) -> EncoreFloor(0f, 0f, room.width - encoreWords(room) - 14f, room.height.toFloat())
    room.height < ENCORE_LOW -> { val from = minOf(room.width * .62f, 112f * room.text.coerceAtLeast(1f)); EncoreFloor(from, 0f, (room.width - from).coerceAtLeast(40f), room.height.toFloat()) }
    else -> { val from = 15f + (25f + 14f) * WidgetRoom.LINE * room.text; EncoreFloor(0f, from, room.width.toFloat(), (room.height - from).coerceAtLeast(40f)) }
}
/** The heap as it comes to rest on [floor]: fewer covers than on the page, so that each is still to be seen. */
internal fun encoreHeap(songs: List<EncoreItem>, floor: EncoreFloor): List<HeapBody> {
    if (songs.isEmpty()) return emptyList()
    val low = floor.height < ENCORE_LOW && floor.y == 0f
    val count = if (low) 2 else (floor.width * floor.height / 4_800f).toInt().coerceIn(1, 9)
    // Words stand above a narrow heap: one that would rise into them has fewer covers.
    val lies = (minOf(songs.size, count) downTo 1).firstNotNullOf { most ->
        val bodies = heapFalling(encoreCoverSizes(songs.take(most).map { it.listenedMs }, floor), floor.width, floor.height, false).apply { settle() }.bodies
        bodies.takeIf { most == 1 || floor.y == 0f || it.all { body -> body.y - body.size * OVERLAP / 2 > -ENCORE_RISE } }
    }
    // A picture this small reads as a heap only when the covers lie a little over each other.
    return lies.mapIndexed { i, it -> HeapBody(it.size * OVERLAP, false, it.x, it.y, it.angle + ((i * 71) % 9 - 4) * SLANT) }
}
private const val OVERLAP = 1.14f
private const val SLANT = .05f
private const val ENCORE_RISE = 4f
/** As on the page the area follows the time, in a smaller range. */
private fun encoreCoverSizes(time: List<Long>, floor: EncoreFloor): List<Float> {
    val most = if (floor.height < ENCORE_LOW && floor.y == 0f) minOf(floor.width * .56f, floor.height * .72f) else minOf(floor.width * .5f, floor.height * .62f)
    val least = minOf(if (floor.height < ENCORE_LOW) 34f else 50f, most); val first = time.first().coerceAtLeast(1)
    val want = floor.width * floor.height * .78f; var low = 1f; var high = 400f
    fun size(k: Float, ms: Long) = (k * kotlin.math.sqrt(ms.coerceAtLeast(1).toFloat() / first)).coerceIn(least, most)
    repeat(24) { val k = (low + high) / 2; if (time.sumOf { (size(k, it) * size(k, it)).toDouble() } < want) low = k else high = k }
    return time.map { size(low, it) }
}

class EncoreWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { val pending = goAsync(); EncoreWidgets.refresh(context) { pending.finish() } }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) { val pending = goAsync(); EncoreWidgets.refresh(context) { pending.finish() } }
}
