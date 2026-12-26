package com.musicglass.personal.watch

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.musicglass.personal.AppContainer
import com.musicglass.personal.MainActivity
import com.musicglass.personal.R
import com.musicglass.personal.WidgetPictures
import com.musicglass.personal.ownServer
import com.musicglass.personal.string
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** The two lists Watch can put on the home screen: videos to go on with, and what is new from the channels that are followed. */
internal enum class HomeShelf(val title: Int, val none: Int, val address: String) {
    GoOn(R.string.watch_car_on, R.string.watch_widget_on_none, WATCH_HOME),
    New(R.string.watch_widget_new, R.string.watch_widget_new_none, "https://www.youtube.com/feed/subscriptions"),
}
/** [part]: how much of it was seen. */
internal class ShelfRow(val video: WatchVideo, val part: Float)

internal object WatchWidgets {
    private const val ROWS = 12; private const val FRESH_MS = 60 * 60_000L; private const val KEPT = "shelf"
    private fun provider(shelf: HomeShelf) = if (shelf == HomeShelf.GoOn) WatchGoOnWidget::class.java else WatchNewWidget::class.java

    /** Something was watched, or new videos were read: the lists on the home screen follow. */
    fun refresh(context: Context) { val app = context.applicationContext; val manager = AppWidgetManager.getInstance(app) ?: return
        for (shelf in HomeShelf.entries) manager.getAppWidgetIds(ComponentName(app, provider(shelf))).takeIf { it.isNotEmpty() }?.let { it.forEach { id -> manager.updateAppWidget(id, views(app, id, shelf)) }; @Suppress("DEPRECATION") manager.notifyAppWidgetViewDataChanged(it, R.id.watch_widget_list) } }

    internal fun views(context: Context, id: Int, shelf: HomeShelf): RemoteViews { val views = RemoteViews(context.packageName, R.layout.watch_widget); if (com.musicglass.personal.GlassWidgets.on(context)) views.setInt(android.R.id.background, "setBackgroundResource", R.drawable.watch_widget_glass)
        views.setTextViewText(R.id.watch_widget_title, string(shelf.title)); views.setTextViewText(R.id.watch_widget_none, string(if (hides(context)) R.string.watch_widget_locked else shelf.none)); views.setEmptyView(R.id.watch_widget_list, R.id.watch_widget_none)
        val rows = Intent(context, WatchShelfService::class.java).setData(Uri.parse("riff-widget://watch/${shelf.name}/$id")).putExtra(SHELF, shelf.name)
        @Suppress("DEPRECATION") views.setRemoteAdapter(R.id.watch_widget_list, rows)
        views.setOnClickPendingIntent(R.id.watch_widget_title, watchTap(context, shelf.address)); views.setOnClickPendingIntent(R.id.watch_widget_search, watchTap(context, WatchWay.Search.address))
        // Each row fills in the address of its own video, which is all that may still be put into it.
        views.setPendingIntentTemplate(R.id.watch_widget_list, PendingIntent.getActivity(context, shelf.ordinal, Intent(WatchNews.OPEN).setClass(context, MainActivity::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        return views }
    internal fun row(context: Context, row: ShelfRow, still: Bitmap?): RemoteViews = RemoteViews(context.packageName, R.layout.watch_widget_row).apply {
        if (still != null) { setImageViewBitmap(R.id.watch_row_still, still); setViewVisibility(R.id.watch_row_still, View.VISIBLE) }
        setTextViewText(R.id.watch_row_title, row.video.title); setTextViewText(R.id.watch_row_channel, row.video.channel)
        setOnClickFillInIntent(R.id.watch_row, Intent().setData(Uri.parse(videoAddress(row.video.id)))) }

    /** What [shelf] holds now. The new videos are asked for once an hour at the most; in between, and without a connection, what was read before stands. */
    suspend fun rows(context: Context, shelf: HomeShelf): List<ShelfRow> { AppContainer.get(context).stateReady.await(); val provider = WatchAccounts.get(context).provider; val owner = provider.storageScopeKey(); val store = WatchStore.get(context); val hidden = store.hidden(owner)
        if (hides(context)) return emptyList()
        if (shelf == HomeShelf.GoOn) return store.places(owner).filter { !it.finished && it.lengthMs > 0 && !ownServer(it.video.id) && it.video.id !in hidden && it.video.channelId !in hidden }.take(ROWS).map { ShelfRow(it.video, it.part) }
        val kept = store.thing(owner, ThingKind.Queue, KEPT); val now = System.currentTimeMillis()
        val videos = if (kept != null && now - kept.at in 0 until FRESH_MS || !provider.signedIn) null else WatchCatalog(provider.sessionManager).list(WatchList.Subscriptions).getOrNull()?.videos?.filter { !it.upcoming && !it.short }?.take(ROWS * 2)
        if (videos != null) keep(store, owner, videos, now)
        val seen = store.places(owner).associate { it.video.id to it.part }
        return (videos ?: shelved(kept?.body)).filter { it.id !in hidden && it.channelId !in hidden }.take(ROWS).map { ShelfRow(it, seen[it.id] ?: 0f) } }
    /** Nothing of Watch is to be seen from outside while it is locked, a child's, or not used at all. */
    fun hides(context: Context) = WatchChoices(context).let { it.onlySide == AppSide.Listen || it.kids } || WatchLock.wanted(context)
    /** The subscriptions were read by the app itself. */
    fun keep(store: WatchStore, owner: String, videos: List<WatchVideo>, now: Long) = store.keep(owner, ThingKind.Queue, KEPT, now) { putJsonArray("videos") { videos.take(ROWS * 2).forEach { add(it.brief()) } } }
    internal fun shelved(body: JsonObject?): List<WatchVideo> = body["videos"].list.mapNotNull(::briefVideo)

    /** The still with its corners cut, and a line under it as far as the video was seen. */
    suspend fun still(context: Context, row: ShelfRow): Bitmap { val wide = WidgetPictures.px(context, 112); val high = WidgetPictures.px(context, 63); val corner = WidgetPictures.px(context, 10).toFloat()
        val out = WidgetPictures.cover(context, WidgetPictures.load(context, watchPicture(row.video.id, large = false), wide), wide, high, WidgetPictures.PLAIN, false, FloatArray(4) { corner })
        if (row.part > .01f) { val thick = WidgetPictures.px(context, 3).toFloat(); val canvas = Canvas(out); val from = corner; val to = wide - corner; val y = high - thick * 1.5f; val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = thick; strokeCap = Paint.Cap.ROUND; color = 0x88FFFFFF.toInt() }
            canvas.drawLine(from, y, to, y, paint); paint.color = 0xFF2F8FE0.toInt(); canvas.drawLine(from, y, from + (to - from) * row.part, y, paint) }
        return out }
    const val SHELF = "shelf"
}

class WatchShelfService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = ShelfRows(applicationContext, HomeShelf.entries.firstOrNull { it.name == intent.getStringExtra(WatchWidgets.SHELF) } ?: HomeShelf.GoOn)
}
internal class ShelfRows(private val context: Context, private val shelf: HomeShelf) : RemoteViewsService.RemoteViewsFactory {
    private var shown: List<ShelfRow> = emptyList(); private var stills: List<Bitmap?> = emptyList()
    override fun onCreate() = Unit
    override fun onDestroy() = Unit
    /** Android calls this on a thread of its own and waits for it. */
    override fun onDataSetChanged() = runBlocking { shown = try { WatchWidgets.rows(context, shelf) } catch (_: java.io.IOException) { shown }; stills = coroutineScope { shown.map { async { WatchWidgets.still(context, it) } }.awaitAll() } }
    override fun getCount() = shown.size
    override fun getViewAt(position: Int): RemoteViews? = shown.getOrNull(position)?.let { WatchWidgets.row(context, it, stills.getOrNull(position)) }
    override fun getLoadingView(): RemoteViews = RemoteViews(context.packageName, R.layout.watch_widget_row)
    override fun getViewTypeCount() = 1
    override fun getItemId(position: Int) = shown.getOrNull(position)?.video?.id.hashCode().toLong()
    override fun hasStableIds() = false
}

abstract class WatchWidget internal constructor(private val shelf: Int) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { val which = HomeShelf.entries[shelf]; ids.forEach { manager.updateAppWidget(it, WatchWidgets.views(context, it, which)) }; @Suppress("DEPRECATION") manager.notifyAppWidgetViewDataChanged(ids, R.id.watch_widget_list) }
}
class WatchGoOnWidget : WatchWidget(0)
class WatchNewWidget : WatchWidget(1)
