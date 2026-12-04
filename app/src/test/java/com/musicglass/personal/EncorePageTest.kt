package com.musicglass.personal

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** 0.46.0 item 9: the heap with its states, a cover up close, and the parts under it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class EncorePageTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var world: ProviderWorld; private lateinit var app: AppContainer
    private val model = ShellModel(); private val player = RecordingGateway(); private val notices = ArrayList<String>(); private var serial = 0
    @After fun close() { if (::app.isInitialized) { runBlocking { app.cancelStateWork() }; app.close() }; if (::world.isInitialized) world.close()
        context.getSharedPreferences("music_collections", Context.MODE_PRIVATE).edit().remove("history_enabled").commit() }

    private fun open() { world = ProviderWorld(context, signedIn = false); app = AppContainer(context, world.runtime); runBlocking { app.stateReady.await() } }
    private fun play(daysAgo: Long, hour: Int, song: String, artist: String, minutes: Long) {
        val at = LocalDate.now().minusDays(daysAgo).atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); val me = DEVICE_LOCAL_SCOPE_KEY
        val entry = HistoryEntry("yt:" + song.padEnd(11, 'A'), "Song $song", artist, null, at, true, "e-%06d".format(serial++), 240_000L, album = "Album $song", albumId = "MPREb_$song", artistId = "UC$artist", source = EncoreSource.STREAM)
        assertEquals(StoreOutcome.Done, app.history.record(entry, app.history.ticket(me))); app.history.addListened(me, entry.eventId, minutes * 60_000L, at); app.history.markEnded(me, entry.eventId, EncoreEnded.FINISHED) }
    /** Today, six songs from one to six minutes; "f" the most. */
    private fun day() = "abcdef".forEachIndexed { i, c -> play(0, 0, "$c", if (i % 2 == 0) "Odd" else "Even", i + 1L) }
    @androidx.compose.runtime.Composable private fun Page() = CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) {
        RiffTheme { Box(Modifier.fillMaxSize()) { EncoreScreen(model, 100.dp, world.provider, player.gateway, { notices += it }, app) } } }
    private fun show() = compose.setContent { Page() }
    private fun scroll(tag: String) = compose.onNodeWithTag("encore_list").performScrollToNode(hasTestTag(tag))

    @Test fun itOpensOnTheAlbumsOfTheWeekWithTheMostPlayedFirst() {
        open(); day(); show(); compose.awaitTag("encore_heap_0")
        assertEquals("a cover for each album", 6, (0..9).count { compose.count("encore_heap_$it") > 0 })
        compose.onNodeWithTag("encore_heap_0").assertContentDescriptionContains("Album f", substring = true).assertContentDescriptionContains("6 m", substring = true)
        compose.onNodeWithTag("encore_kind_album").assertIsSelected()
        compose.onNodeWithTag("encore_kind_artist").performClick(); compose.awaitTag("encore_heap_0")
        compose.waitUntil(WAIT_MS) { compose.count("encore_heap_2") == 0 }
        compose.onNodeWithTag("encore_heap_0").assertContentDescriptionContains("Even", substring = true)
    }

    @Test fun aCoverComesUpWithItsNumbersAndItsButtons() {
        open(); day(); show(); compose.awaitTag("encore_heap_0")
        compose.onNodeWithTag("encore_heap_0").performClick(); compose.awaitTag("encore_close_up")
        compose.onNode(hasText("Album f") and hasAnyAncestor(hasTestTag("encore_close_up"))).assertExists()
        assertEquals(1, compose.count("encore_close_play")); compose.onNodeWithTag("encore_close_open").performClick()
        compose.waitUntil(WAIT_MS) { model.current is Route.Collection }; compose.waitUntil(WAIT_MS) { compose.count("encore_close_up") == 0 }
        // A song plays, and shows its own history.
        compose.onNodeWithTag("encore_kind_song").performClick(); compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasContentDescription("Song f", substring = true) and hasTestTag("encore_heap_0")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("encore_heap_0").performClick(); compose.awaitTag("encore_close_history"); assertEquals(0, compose.count("encore_close_open"))
        compose.onNodeWithTag("encore_close_history").performClick(); compose.waitUntil(WAIT_MS) { model.current is Route.EncoreDetail }
    }

    @Test fun thePartsFollowWhatThereIs() {
        open(); day(); show(); compose.awaitTag("encore_heap_0")
        for (tag in listOf("encore_dial", "encore_top_0", "encore_top_2", "encore_top_4", "encore_all", "encore_coins", "encore_end")) scroll(tag)
        assertEquals("one day is no comparison of days", 0, compose.count("encore_biggest"))
        scroll("encore_all"); compose.onNodeWithTag("encore_all").performClick(); scroll("encore_top_5")
        scroll("encore_sort"); compose.onNodeWithTag("encore_sort").performClick(); scroll("encore_top_0")
        compose.onNodeWithTag("encore_top_0").assertContentDescriptionContains("1 play", substring = true)
        scroll("encore_play_top"); compose.onNodeWithTag("encore_play_top").performClick(); assertTrue("the songs play", player.asked.any { it.startsWith("playCollection") })
        assertEquals("no playlist while signed out", 0, compose.count("encore_save_playlist"))
    }

    @Test fun aPeriodWithoutListeningLeadsToTheNearest() {
        open(); play(40, 12, "old", "Odd", 5); show(); compose.awaitTag("encore_empty")
        assertEquals(0, compose.count("encore_heap")); compose.onNodeWithTag("encore_go_to").performClick()
        compose.awaitTag("encore_heap_0"); compose.onNodeWithTag("encore_heap_0").assertContentDescriptionContains("Album old", substring = true)
    }

    @Test fun withoutAnyHistoryItSaysSoAndWithHistoryOffWhereToTurnItOn() {
        open(); context.getSharedPreferences("music_collections", Context.MODE_PRIVATE).edit().putBoolean("history_enabled", false).commit()
        show(); compose.awaitTag("encore_empty"); assertEquals(0, compose.count("encore_go_to"))
        scroll("encore_open_privacy"); compose.onNodeWithTag("encore_open_privacy").performClick()
        assertEquals(Route.Settings(SettingsSection.PrivacyData), model.current); assertEquals("no coins to strike", 0, compose.count("encore_coins"))
    }

    @Test fun thePeriodTheKindAndThePlaceComeBack() {
        open(); day(); play(3, 12, "g", "Odd", 4); play(20, 12, "h", "Odd", 4)
        val restore = StateRestorationTester(compose); restore.setContent { Page() }; compose.awaitTag("encore_heap_0")
        compose.onNodeWithTag("encore_range_${EncoreRange.Year.ordinal}").performClick(); compose.onNodeWithTag("encore_kind_song").performClick()
        compose.waitUntil(WAIT_MS) { compose.count("encore_heap_7") > 0 || LocalDate.now().dayOfYear <= 20 }
        scroll("encore_coins"); restore.emulateSavedInstanceStateRestore(); compose.awaitTag("encore_coins")
        scroll("encore_kind_song"); compose.onNodeWithTag("encore_range_${EncoreRange.Year.ordinal}").assertIsSelected(); compose.onNodeWithTag("encore_kind_song").assertIsSelected(); compose.awaitTag("encore_heap_0")
    }

    @Test fun whatCannotBeReadCanBeTriedAgain() {
        open(); day(); app.libraryState.writableDatabase.execSQL("ALTER TABLE stats_daily RENAME TO away"); show()
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Try again") or hasText("Retry")).fetchSemanticsNodes().isNotEmpty() }; assertEquals(0, compose.count("encore_heap"))
        app.libraryState.writableDatabase.execSQL("ALTER TABLE away RENAME TO stats_daily")
        compose.onNode(hasText("Try again") or hasText("Retry")).performClick(); compose.awaitTag("encore_heap_0")
    }

    @Test fun theSettingsAreInTheirSheet() {
        open(); day(); show(); compose.awaitTag("encore_heap_0"); assertEquals(0, compose.count("encore_goal"))
        compose.onNodeWithTag("encore_settings").performClick(); compose.awaitTag("encore_settings_sheet")
        for (tag in listOf("encore_goal_setting_0", "encore_recap_toggle", "encore_genres_toggle")) assertTrue(tag, compose.count(tag) > 0)
    }
}
