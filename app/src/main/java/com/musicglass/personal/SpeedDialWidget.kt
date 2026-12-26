package com.musicglass.personal

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The first eight of speed dial on the home screen, pins first. It asks YouTube for nothing: Home leaves here what it showed last. */
internal object SpeedDialWidgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val drawing = Mutex()
    @Volatile private var playingId = ""
    @Volatile var playing = false; private set
    private val usual = WidgetRoom(351, 206)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("widget_speed_dial", Context.MODE_PRIVATE)
    private fun owner(context: Context) = OfflineMusicStore.get(context).currentScope
    /** Pins belong to this phone, the rest to the account it was shown to. */
    fun cards(context: Context): List<ProviderHomeCard> {
        val kept = prefs(context).let { if (it.getString("owner", null) == owner(context)) decodeSpeedDialPins(it.getString("cards", null)) else emptyList() }
        return withSpeedDialPins(SpeedDialPins.get(context).cards, kept).filter { it.track() != null || it.browseId != null }.take(WIDGET_DIAL_SIZE)
    }
    /** Home showed [cards] under speed dial, [pinned] of them pins. */
    fun shown(context: Context, cards: List<ProviderHomeCard>, pinned: Set<String>) {
        val kept = encodeSpeedDialPins(cards.filterNot { it.key() in pinned }.take(WIDGET_DIAL_SIZE)); val owner = owner(context); val prefs = prefs(context)
        if (prefs.getString("cards", null) != kept || prefs.getString("owner", null) != owner) prefs.edit { putString("cards", kept); putString("owner", owner) }
        refresh(context)
    }
    /** Another song plays: the ring goes to its cover, if it is one of these. */
    fun playing(context: Context, state: WidgetState) {
        val before = playingId; playingId = if (state.playing) state.mediaId.removePrefix("yt:") else ""; playing = state.playing
        if (before != playingId) refresh(context) { cards -> cards.any { it.videoId != null && (it.videoId == before || it.videoId == playingId) } }
    }

    private fun refresh(context: Context, needed: (List<ProviderHomeCard>) -> Boolean) = refresh(context, {}, needed)
    fun refresh(context: Context, finished: () -> Unit = {}, needed: (List<ProviderHomeCard>) -> Boolean = { true }) {
        val app = context.applicationContext
        scope.launch { try {
            val manager = AppWidgetManager.getInstance(app); val ids = manager.getAppWidgetIds(ComponentName(app, SpeedDialWidget::class.java))
            if (ids.isEmpty()) return@launch
            suspendCatching { AppContainer.get(app).stateReady.await() }
            val cards = cards(app); if (!needed(cards)) return@launch
            drawing.withLock { ids.forEach { id ->
                val room = widgetRoom(app, manager.getAppWidgetOptions(id), usual); val side = WidgetPictures.px(app, tileDp(room))
                val covers = coroutineScope { cards.take(shownTiles(room)).map { async { WidgetPictures.load(app, it.artworkUrl, side) } }.awaitAll() }
                manager.updateAppWidget(id, views(app, id, cards, covers, room, playingId))
            } }
        } finally { finished() } }
    }

    private fun heading(room: WidgetRoom) = room.height >= 150 && room.text <= 1.5f
    private fun rows(room: WidgetRoom) = if (room.height >= 120) 2 else 1
    internal fun shownTiles(room: WidgetRoom) = rows(room) * 4
    private fun tileDp(room: WidgetRoom) = minOf((room.width - 16) / 4 - 8, (room.height - 16 - if (heading(room)) 24 else 0) / rows(room) - 8).coerceIn(32, 160)

    internal fun views(context: Context, id: Int, cards: List<ProviderHomeCard>, covers: List<Bitmap?>, room: WidgetRoom = usual, playing: String = ""): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_dial); val side = WidgetPictures.px(context, tileDp(room)); val ground = Edition.widgetAccent(context)?.let { pageTone(androidx.compose.ui.graphics.Color(it)) }
        views.setInt(R.id.widget_ground, "setColorFilter", android.graphics.Color.rgb(17, 17, 22)); val glass = Edition.glassWidgets(context); if (glass) WidgetGlass.lay(views); views.setInt(R.id.widget_ground, "setImageAlpha", if (glass) WidgetGlass.COVERS else GROUND_ALPHA)
        views.setViewVisibility(R.id.widget_title, if (heading(room)) View.VISIBLE else View.GONE); views.setViewVisibility(R.id.widget_dial_row_2, if (rows(room) == 2) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_dial_none, if (cards.isEmpty()) View.VISIBLE else View.GONE)
        views.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        tiles.forEachIndexed { i, tile ->
            val card = cards.getOrNull(i).takeIf { i < shownTiles(room) }
            views.setViewVisibility(tile, if (card == null) View.INVISIBLE else View.VISIBLE)
            if (card == null) return@forEachIndexed
            val now = card.videoId != null && card.videoId == playing
            views.setImageViewBitmap(tile, WidgetPictures.tile(context, covers.getOrNull(i), side, ground?.let { android.graphics.Color.argb(255, (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) } ?: WidgetPictures.PLAIN, card.kind == CatalogKind.Artist, now))
            val name = listOf(card.title, card.subtitle).filter { it.isNotBlank() }.joinToString(", ")
            views.setContentDescription(tile, string(if (now) R.string.widget_dial_pause else R.string.play_x, name))
            views.setOnClickPendingIntent(tile, widgetTap(context, id, i, "play", extras = Bundle().apply { putString("card", card.key()) }))
        }
        return views
    }
    private val tiles = listOf(R.id.widget_dial_1, R.id.widget_dial_2, R.id.widget_dial_3, R.id.widget_dial_4, R.id.widget_dial_5, R.id.widget_dial_6, R.id.widget_dial_7, R.id.widget_dial_8)
    /** The wallpaper shows through, so the covers are what is seen. */
    private const val GROUND_ALPHA = 200
}
internal const val WIDGET_DIAL_SIZE = 8

class SpeedDialWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { val pending = goAsync(); SpeedDialWidgets.refresh(context, { pending.finish() }) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) { val pending = goAsync(); SpeedDialWidgets.refresh(context, { pending.finish() }) }
}
