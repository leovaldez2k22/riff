package com.musicglass.personal.smart

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.AppContainer
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.PhonePlaylistStore
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.ProviderWorld
import com.musicglass.personal.encoreScopes
import com.musicglass.personal.watch.NotedPlayer
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 1.0: making, playing, keeping and deleting a playlist that fills itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class SmartScreenTest {
    @get:Rule val compose = createComposeRule()
    private class Player : PlaybackGateway by NotedPlayer() {
        var played: List<ProviderTrack> = emptyList(); var title = ""; var mixed = false
        override fun playCollection(tracks: List<ProviderTrack>, index: Int, title: String, shuffle: Boolean) { played = tracks; this.title = title; mixed = shuffle }
    }
    private val context get() = ApplicationProvider.getApplicationContext<Context>(); private val player = Player(); private var world: ProviderWorld? = null; private val said = mutableListOf<String>()
    @After fun close() { world?.close() }
    private fun shown(tag: String) = compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun shownText(text: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(text, true)).fetchSemanticsNodes().isNotEmpty()

    @Test fun aPlaylistIsMadePlayedKeptAndDeleted() {
        val w = ProviderWorld(context, false).also { world = it }; val owner = w.provider.storageScopeKey(); val db = AppContainer.get(context).libraryState.writableDatabase; val day = LocalDate.now().minusDays(2).toString()
        listOf(Triple("song0000001", "Ada", 7), Triple("song0000002", "Bo", 1), Triple("song0000003", "Ada", 2)).forEach { (id, artist, plays) ->
            db.execSQL("INSERT INTO stats_daily(scope,day,kind,key,title,subtitle,artwork,plays,listened_ms) VALUES (?,?,'song',?,?,?,NULL,?,1000)", arrayOf<Any>(encoreScopes(owner).first(), day, "yt:$id", "Title $id", artist, plays)) }
        compose.setContent { Column { SmartRows(w.provider, player) { said += it } } }
        compose.onNodeWithText("New smart playlist").performClick(); compose.waitUntil(10_000) { shown("smart:Ada") && shownText("3 songs fit") }
        compose.onNodeWithTag("smart_save").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("smart_name").performScrollTo().performTextInput("Only Ada"); compose.onNodeWithTag("smart_save").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("smart:Ada").performScrollTo().performClick(); compose.waitUntil(10_000) { shownText("2 songs fit") }
        compose.onNodeWithTag("smart_save").performScrollTo().assertIsEnabled().performClick()
        compose.waitUntil(10_000) { shown("smart_list") && shownText("2 songs") }
        compose.onNodeWithTag("smart_list").performClick()
        assertEquals(listOf("song0000001", "song0000003"), player.played.map { it.videoId }); assertEquals("Only Ada", player.title)
        compose.onNodeWithTag("smart_list_menu", true).performClick(); compose.onNodeWithText("Keep as a playlist").performClick(); compose.waitForIdle()
        assertEquals(listOf("Only Ada is kept on this phone"), said); assertEquals(2, PhonePlaylistStore.get(context).lists(owner).single().songs.size)
        compose.onNodeWithTag("smart_list_menu", true).performClick(); compose.onNodeWithText("Delete").performClick(); compose.onNodeWithTag("smart_delete_yes").performClick(); compose.waitForIdle()
        assertTrue(SmartStore.get(context).lists(owner).isEmpty()); assertTrue(!shown("smart_list"))
    }
}
