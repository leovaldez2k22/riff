package com.musicglass.personal

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import android.util.LruCache
import android.util.TypedValue
import android.graphics.Bitmap
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import java.util.Date

/** Fills the list of the Up next widget: the sooner a song plays, the larger its cover (the queue's own rule, smaller). */
class UpNextWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = UpNextRows(applicationContext)
    companion object {
        /** One for each widget: Android keeps lists apart by the address alone. */
        internal fun intent(context: Context, id: Int) = Intent(context, UpNextWidgetService::class.java).setData(Uri.parse("riff-widget://up-next/$id"))
    }
}

internal fun upNextCoverDp(place: Int) = when (place) { 0 -> 80; 1 -> 62; else -> 48 }

internal class UpNextRows(private val context: Context) : RemoteViewsService.RemoteViewsFactory {
    private var shown = RiffWidgets.UpNext(emptyList(), emptyList(), WidgetPictures.PLAIN)
    private var pictures: List<Bitmap?> = emptyList()

    override fun onCreate() = Unit
    override fun onDestroy() = Unit
    /** Android calls this on a thread of its own and waits for it. */
    override fun onDataSetChanged() = runBlocking {
        shown = RiffWidgets.listNow(context)
        pictures = coroutineScope { shown.songs.mapIndexed { place, song -> async { cover(song, WidgetPictures.px(context, upNextCoverDp(place))) } }.awaitAll() }
    }
    private suspend fun cover(song: QueueEntry, px: Int): Bitmap? {
        val key = "${song.artworkUrl}:$px"; covers[key]?.let { return it }
        val source = WidgetPictures.load(context, song.artworkUrl, px); val corner = px * .2f
        return WidgetPictures.cover(context, source, px, px, shown.tone, false, FloatArray(4) { corner }).also { if (source != null) covers.put(key, it) }
    }
    override fun getCount() = shown.songs.size
    override fun getViewAt(position: Int): RemoteViews? {
        val song = shown.songs.getOrNull(position) ?: return null
        return upNextRow(context, song, position, shown.starts.getOrNull(position), pictures.getOrNull(position))
    }
    override fun getLoadingView(): RemoteViews = RemoteViews(context.packageName, R.layout.widget_next_row)
    override fun getViewTypeCount() = 1
    override fun getItemId(position: Int) = shown.songs.getOrNull(position)?.let { (it.queueId.ifEmpty { it.mediaId } + position).hashCode().toLong() } ?: position.toLong()
    override fun hasStableIds() = false
    private companion object { val covers = object : LruCache<String, Bitmap>(3_000_000) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount } }
}

/** One song; a tap plays it, if it is still where this list had it. */
internal fun upNextRow(context: Context, song: QueueEntry, place: Int, starts: Long?, cover: Bitmap?) = RemoteViews(context.packageName, R.layout.widget_next_row).apply {
    if (cover != null) setImageViewBitmap(R.id.widget_row_art, cover)
    setTextViewText(R.id.widget_row_title, song.title); setTextViewText(R.id.widget_row_artist, song.artist)
    setTextViewTextSize(R.id.widget_row_title, TypedValue.COMPLEX_UNIT_SP, when (place) { 0 -> 18f; 1 -> 16f; else -> 15f })
    setTextViewText(R.id.widget_row_time, starts?.let { DateFormat.getTimeFormat(context).format(Date(it)) }.orEmpty())
    setContentDescription(R.id.widget_row, string(R.string.play_x, listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(", ")))
    setOnClickFillInIntent(R.id.widget_row, Intent().putExtras(Bundle().apply { putString("entry", song.queueId); putString("media", song.mediaId); putInt("ahead", place + 1) }))
}
