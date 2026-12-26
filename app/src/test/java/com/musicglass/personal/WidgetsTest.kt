package com.musicglass.personal

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 0.46.0 item 11: what the eight widgets say and do, in every size a launcher may give them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class WidgetsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val player by lazy { ExoPlayer.Builder(context).build() }
    private var used = false
    @After fun close() { if (used) player.release() }
    private val song = WidgetState("Fixture Song", "Fixture Artist", playing = true, available = true, liked = false, mediaId = "yt:aaaaaaaaaaa")
    private val cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    private fun widget(preset: Int, state: WidgetState = song, room: WidgetRoom = riffWidgetPresets[preset].usual, progress: WidgetProgress = WidgetProgress()): View {
        val (w, h) = widgetCover(preset, room)
        val look = RiffWidgets.Look(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888), 0xFF884422.toInt())
        return RiffWidgets.views(context, preset, 7, state, look, room, progress).apply(context, FrameLayout(context)).also { lay(it, room) }
    }
    private fun lay(view: View, room: WidgetRoom) { view.measure(View.MeasureSpec.makeMeasureSpec(room.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(room.height, View.MeasureSpec.EXACTLY)); view.layout(0, 0, room.width, room.height) }
    private fun View.words(id: Int) = findViewById<TextView>(id).text.toString()
    private fun View.said(id: Int) = findViewById<View>(id).contentDescription?.toString().orEmpty()
    private fun View.icon(id: Int) = shadowOf(findViewById<ImageView>(id).drawable).createdFromResId
    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } } ?: emptyList())
    private fun View.seen(): Boolean = visibility == View.VISIBLE && ((parent as? View)?.seen() ?: true)

    @Test fun aWidgetSaysTheSongAndItsButtonWhatATapDoesNow() {
        riffWidgetPresets.indices.forEach { preset ->
            val playing = widget(preset); val paused = widget(preset, song.copy(playing = false))
            assertEquals("$preset", "Fixture Song, Fixture Artist", playing.said(android.R.id.background).ifEmpty { playing.contentDescription.toString() })
            assertEquals("Pause", playing.said(R.id.widget_toggle)); assertEquals("Play", paused.said(R.id.widget_toggle))
            assertEquals(R.drawable.widget_pause, playing.icon(R.id.widget_toggle)); assertEquals(R.drawable.widget_toggle, paused.icon(R.id.widget_toggle))
            val idle = widget(preset, WidgetState())
            assertEquals("Nothing playing", idle.contentDescription.toString()); assertEquals("Play", idle.said(R.id.widget_toggle))
        }
    }
    @Test fun everyButtonHasANameAndAPlaceToTouch() {
        riffWidgetPresets.indices.forEach { preset -> widget(preset).all().filter { it is ImageButton && it.seen() }.forEach {
            assertTrue("$preset", !it.contentDescription.isNullOrBlank()); assertTrue("$preset ${it.contentDescription} ${it.width} x ${it.height}", it.width >= 46 && it.height >= 46) } }
    }
    @Test fun likeAndShuffleShowWhatTheyWillDoAndLikeHidesWhenItCannot() {
        val liked = widget(WIDGET_PLAYER, song.copy(liked = true, shuffle = true))
        assertEquals(R.drawable.widget_heart_filled, liked.icon(R.id.widget_like)); assertEquals("Liked", liked.said(R.id.widget_like)); assertEquals("Shuffle on", liked.said(R.id.widget_shuffle))
        assertEquals(R.drawable.widget_heart, widget(WIDGET_BAR).icon(R.id.widget_like))
        // Not signed in, a song on the phone or a live stream: the place stays, so the other buttons do not move.
        assertEquals(View.INVISIBLE, widget(WIDGET_UP_NEXT, song.copy(liked = null)).findViewById<View>(R.id.widget_like).visibility)
    }
    @Test fun smallSaysTheNameOnceItIsWide() {
        assertFalse(widget(WIDGET_SMALL).findViewById<View>(R.id.widget_title).seen())
        val wide = widget(WIDGET_SMALL, room = WidgetRoom(351, 98)); assertTrue(wide.findViewById<View>(R.id.widget_title).seen()); assertEquals("Fixture Song", wide.words(R.id.widget_title))
    }
    @Test fun wordsStayInsideEveryWidgetInEverySizeAndSizeOfText() {
        val long = song.copy(title = "A very long name of a song that goes on and on past the end", artist = "An artist with an equally long name")
        riffWidgetPresets.indices.forEach { preset -> for (width in listOf(130, 170, 260, 351, 420)) for (height in listOf(60, 98, 150, 206, 314, 422)) for (text in listOf(1f, 1.3f, 2f)) {
            val room = WidgetRoom(width, height, text); val at = "$preset $room"; val view = widget(preset, long, room)
            val (w, h) = widgetCover(preset, room); assertTrue(at, w in 1..maxOf(width, 60) && h >= 1)
            if (preset != WIDGET_RING && view.findViewById<View>(R.id.widget_title).seen()) {
                val title = view.findViewById<TextView>(R.id.widget_title); assertTrue(at, title.maxLines >= 1)
                val height2 = (if (preset == WIDGET_PLAYER) height - 24f - 48f - 9f else if (preset == WIDGET_COVER) height - h - 74f else if (preset == WIDGET_UP_NEXT) h - 63f else height - 8f)
                assertTrue("$at ${title.maxLines}", title.maxLines * title.textSize / context.resources.displayMetrics.scaledDensity * text <= height2 + 1)
            }
        } }
    }
    @Test fun aCoverKeepsItsShapeAlsoWhereItsPictureMeetsTheLargestSize() {
        for (density in listOf(1f, 2.625f, 4f)) { context.resources.displayMetrics.density = density
            riffWidgetPresets.indices.forEach { preset -> for (room in listOf(WidgetRoom(291, 390), WidgetRoom(214, 526), WidgetRoom(351, 206))) {
                val (w, h) = widgetCover(preset, room); val picture = RiffWidgets.picture(context, preset, room, null, 0, false)
                assertEquals("$preset $room $density", w / h.toFloat(), picture.width / picture.height.toFloat(), .02f)
            } } }
    }
    @Test fun progressMovesOnWhilePlayingAndBarIsFilledByIt() {
        assertEquals(250, WidgetProgress(30_000, 120_000, playing = false, atMs = 0).permille(now = 60_000))
        assertEquals(500, WidgetProgress(30_000, 120_000, playing = true, atMs = 0).permille(now = 30_000))
        assertEquals("never past the end", 1000, WidgetProgress(110_000, 120_000, playing = true, atMs = 0).permille(now = 60_000))
        assertEquals("a live stream has no length", 0, WidgetProgress(30_000, 0, playing = true, atMs = 0).permille(now = 1_000))
        val at = WidgetProgress(65_000, 200_000, playing = false)
        assertEquals(325, widget(WIDGET_UP_NEXT, progress = at).findViewById<ProgressBar>(R.id.widget_progress).progress)
        assertEquals("the shade lies over the rest", 675, widget(WIDGET_BAR, progress = at).findViewById<ProgressBar>(R.id.widget_progress).progress)
    }
    @Test fun upNextTellsWhenEachSongStartsAndNothingWhilePaused() {
        val playing = WidgetProgress(60_000, 180_000, playing = true, atMs = 0, speed = 2f)
        assertEquals("at twice the speed", 1_000_000L + 60_000, playing.endsAt(now = 0, wall = 1_000_000)); assertNull(playing.copy(playing = false).endsAt(0, 0)); assertNull(playing.copy(durationMs = 0).endsAt(0, 0))
        val row = upNextRow(context, QueueEntry("yt:b", "Next", "Them", queueId = "e2"), 0, null, cover).apply(context, FrameLayout(context))
        assertEquals("", row.words(R.id.widget_row_time)); assertEquals("Play Next, Them", row.contentDescription.toString())
        assertTrue(upNextRow(context, QueueEntry("yt:b", "Next", "Them"), 1, 1_000L, cover).apply(context, FrameLayout(context)).words(R.id.widget_row_time).isNotEmpty())
        assertEquals("Paused", widget(WIDGET_UP_NEXT, song.copy(playing = false)).words(R.id.widget_foot_words))
    }

    private fun item(id: String, entry: String) = MediaItem.Builder().setMediaId("yt:$id").setUri("catalog://$id").setMediaMetadata(MediaMetadata.Builder().setTitle(id).setArtist("by $id").setExtras(Bundle().apply { putString(ENTRY_ID, entry) }).build()).build()
    private fun queue(vararg ids: String) = player.also { used = true; it.setMediaItems(ids.map { id -> item(id, "entry-$id") }); it.seekTo(0, 0) }

    @Test fun theNextSongsAreToldOnceAlsoWhenTheQueueRepeats() {
        val player = queue("a", "b", "c")
        assertEquals(listOf("b", "c"), player.songsAhead().map { it.title })
        player.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL; assertEquals(listOf("b", "c"), player.songsAhead().map { it.title })
        player.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE; assertEquals(listOf("b", "c"), player.songsAhead().map { it.title })
        player.setMediaItems((1..30).map { item("s$it", "e$it") }); assertEquals(WIDGET_NEXT_SONGS, player.songsAhead().size)
    }
    @Test fun anOldListNeverPlaysTheWrongSong() {
        val player = queue("a", "b", "c")
        assertEquals(2, player.widgetSongAt("entry-c", "yt:c", 2))
        player.removeMediaItem(1); assertEquals("it moved up", 1, player.widgetSongAt("entry-c", "yt:c", 2))
        assertNull("gone", player.widgetSongAt("entry-b", "yt:b", 1))
        assertEquals("after a restart the entries have other names", 1, player.widgetSongAt("", "yt:c", 1)); assertNull(player.widgetSongAt("", "yt:c", 2))
    }

    private class Quiet : Service() { override fun onBind(intent: Intent?) = null }
    private fun tap(command: String, token: String = RiffWidgets.token(context), more: Bundle = Bundle()) = Intent(WIDGET_CONTROL).putExtra("widgetToken", token).putExtra("command", command).putExtras(more)
    @Test fun aTapThatStartedRiffWaitsForTheSavedQueue() {
        val service = Robolectric.buildService(Quiet::class.java).create().get(); val resumed = ArrayList<String>(); val pressed = ArrayList<String>(); val player = player.also { used = true }
        val controls = WidgetControls(context, CoroutineScope(Dispatchers.Unconfined), MediaKeyHold(service), { player }, { resumed += "play"; it.playWhenReady = true }, { _, what -> pressed += what }) { _, _, done -> done() }
        assertFalse("not a widget's", controls.received(Intent("other"))); assertNull(shadowOf(service).lastForegroundNotification)
        assertTrue(controls.received(tap("toggle", token = "a guess"))); assertNull("another app's tap", shadowOf(service).lastForegroundNotification)
        assertTrue(controls.received(tap("toggle"))); assertNotNull("Android wants the place taken at once", shadowOf(service).lastForegroundNotification); assertTrue(resumed.isEmpty())
        queue("a", "b"); assertTrue(controls.queueRead()); assertEquals(listOf("play"), resumed); assertFalse(shadowOf(service).isStoppedBySelf)
        assertFalse("told once", controls.queueRead()); controls.received(tap("shuffle")); assertEquals(listOf(TOGGLE_SHUFFLE), pressed)
        controls.received(tap("queue", more = Bundle().apply { putString("entry", "entry-b"); putString("media", "yt:b"); putInt("ahead", 1) })); assertEquals(1, player.currentMediaItemIndex)
    }
    @Test fun aTapWithNothingToPlayLeavesNothingBehind() {
        val service = Robolectric.buildService(Quiet::class.java).create().get(); val player = player.also { used = true }
        val controls = WidgetControls(context, CoroutineScope(Dispatchers.Unconfined), MediaKeyHold(service), { player }, {}, { _, _ -> }) { _, _, done -> done() }
        controls.received(tap("next")); assertTrue(controls.queueRead()); assertTrue(shadowOf(service).isStoppedBySelf)
    }
    @Test fun onlyWidgetsOwnCommandsAreTaken() {
        assertTrue(listOf("toggle", "previous", "next", "like", "shuffle", "queue", "play").all(::widgetCommandAllowed)); assertFalse(listOf("", "seek", "clear", "Toggle", "delete").any(::widgetCommandAllowed))
    }

    private fun card(id: String, kind: CatalogKind = CatalogKind.Song) = ProviderHomeCard("Song $id", "Artist", null, if (kind == CatalogKind.Song) id else null, if (kind == CatalogKind.Song) null else id, kind)
    @Test fun speedDialShowsPinsFirstAndKeepsTheRestForItsAccount() {
        val pins = SpeedDialPins.get(context); pins.pin(card("pin00000001"))
        val shown = listOf(card("pin00000001")) + (1..12).map { card("song%07d".format(it)) }
        SpeedDialWidgets.shown(context, shown, setOf(shown[0].key()))
        val cards = SpeedDialWidgets.cards(context); assertEquals(WIDGET_DIAL_SIZE, cards.size); assertEquals("Song pin00000001", cards[0].title)
        context.getSharedPreferences("widget_speed_dial", Context.MODE_PRIVATE).edit().putString("owner", "somebody else").commit()
        assertEquals("another account's songs are not shown", listOf("Song pin00000001"), SpeedDialWidgets.cards(context).map { it.title })
        pins.unpin(card("pin00000001").key()); assertTrue(SpeedDialWidgets.cards(context).isEmpty())
    }
    @Test fun speedDialNamesItsCoversAndSaysWhenItIsEmpty() {
        for (room in listOf(WidgetRoom(351, 206), WidgetRoom(351, 98), WidgetRoom(260, 206, 2f), WidgetRoom(180, 110))) {
            val view = SpeedDialWidgets.views(context, 7, (1..8).map { card("$it") }, emptyList(), room, "2").apply(context, FrameLayout(context)); lay(view, room)
            assertEquals("Play Song 1, Artist", view.said(R.id.widget_dial_1)); assertEquals("Pause Song 2, Artist", view.said(R.id.widget_dial_2))
            assertEquals(SpeedDialWidgets.shownTiles(room), view.all().count { it is ImageView && it.seen() && !it.contentDescription.isNullOrBlank() })
        }
        assertTrue(SpeedDialWidgets.views(context, 7, emptyList(), emptyList()).apply(context, FrameLayout(context)).findViewById<View>(R.id.widget_dial_none).seen())
    }

    @Test fun encoreSaysTodayAndThisWeekAndItsCoversLieInside() {
        val songs = (1..14).map { EncoreItem(EncoreKind.SONG, "yt:$it", "Song $it", "", null, 1, 4_000_000L / it) }; val told = EncoreWidgets.Told(5_040_000, 24_000_000, songs)
        for (room in listOf(WidgetRoom(351, 206), WidgetRoom(170, 206), WidgetRoom(170, 98), WidgetRoom(170, 60), WidgetRoom(351, 98), WidgetRoom(351, 206, 2f), WidgetRoom(170, 206, 2f))) {
            val floor = encoreFloor(room); val lies = encoreHeap(songs, floor); assertTrue("$room", lies.isNotEmpty())
            lies.forEach { assertTrue("$room ${it.x} ${it.y}", it.x in -2f..floor.width + 2 && it.y in -it.size..floor.height + 2) }
            val view = EncoreWidgets.views(context, 7, told, null, room).apply(context, FrameLayout(context)); lay(view, room)
            assertTrue(view.contentDescription.toString(), "Most played: Song 1" in view.contentDescription.toString()); assertEquals(encoreDuration(5_040_000), view.words(R.id.widget_encore_time))
            assertEquals("$room", room == WidgetRoom(351, 206), view.findViewById<View>(R.id.widget_encore_week).seen())
        }
        assertEquals("Nothing yet", EncoreWidgets.views(context, 7, EncoreWidgets.Told(0, 0, emptyList()), null).apply(context, FrameLayout(context)).words(R.id.widget_encore_time))
        assertTrue(encoreHeap(emptyList(), encoreFloor(WidgetRoom(351, 206))).isEmpty())
    }
    @Test fun aNewCoverSlidesInOverTheOneBeforeAndNothingIsLeftOfItAfterwards() {
        for (preset in riffWidgetPresets.indices.filter { it != WIDGET_RING }) {
            fun shown(before: Bitmap?) = RiffWidgets.views(context, preset, 7, song, RiffWidgets.Look(cover, 0, before)).apply(context, FrameLayout(context)).also { lay(it, riffWidgetPresets[preset].usual) }
            val slides = shown(cover); val covers = slides.findViewById<android.widget.ViewFlipper>(R.id.widget_covers)
            assertEquals("$preset", 1, covers.displayedChild); assertNotNull("$preset", covers.currentView.animation ?: covers.inAnimation); assertTrue("$preset", slides.findViewById<View>(R.id.widget_before).seen())
            // Android shows the last whole widget again with every part sent later, so that one must not slide.
            val rests = shown(null); val one = rests.findViewById<android.widget.ViewFlipper>(R.id.widget_covers)
            assertEquals("$preset", 1, one.childCount); assertFalse("$preset", rests.findViewById<View>(R.id.widget_before).seen())
        }
    }
    @Test fun encoresCoversStayBelowItsWords() {
        val songs = (1..14).map { EncoreItem(EncoreKind.SONG, "yt:$it", "Song $it", "", null, 1, 4_000_000L / it) }
        for (room in listOf(WidgetRoom(170, 206), WidgetRoom(170, 160), WidgetRoom(170, 206, 1.3f), WidgetRoom(230, 320))) {
            val lies = encoreHeap(songs, encoreFloor(room)); assertTrue("$room", lies.size == 1 || lies.all { it.y - it.size / 2 >= -4.5f })
        }
    }
    @Test fun settingsOffersAllEight() { assertEquals(8, riffWidgetChoices.map { it.second }.distinct().size); assertTrue(riffWidgetPresets.all { preset -> riffWidgetChoices.any { it.second == preset.receiver } }) }
}
