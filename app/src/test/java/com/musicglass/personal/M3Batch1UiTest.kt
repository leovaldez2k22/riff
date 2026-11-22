package com.musicglass.personal

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

/** M3 top-priority UI regressions: C1, H3 (Close button), H9 (GlassRail taps), H11 (Download menu/bar scope). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M3Batch1UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun fakePlayback(state: PlaybackUiState = PlaybackUiState(), onSleepMinutes: (Int) -> Unit = {}): PlaybackGateway =
        Proxy.newProxyInstance(PlaybackGateway::class.java.classLoader, arrayOf(PlaybackGateway::class.java)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakePlayback"
                "getState" -> state
                "getPositionMs" -> 0L
                "setSleepTimer" -> { onSleepMinutes(args!![0] as Int); Unit }
                else -> Unit
            }
        } as PlaybackGateway

    @Test fun c1_playlistPickerWithEmptyTracksDismissesWithoutCrashing() {
        var dismissed = false
        compose.setContent {
            PlaylistPicker(emptyList(), onDismiss = { dismissed = true }, onNotice = {})
        }
        compose.waitForIdle()
        assertTrue("empty PlaylistPicker should dismiss instead of throwing", dismissed)
    }

    @Test fun c1_selectionBarDisablesPlaylistActionWhenOnlyNonMusicIsSelected() {
        val provider = YouTubeMusicProvider.shared(context)
        val nonMusic = ProviderTrack("podcast0001", "Episode 1", "Show", isMusic = false)
        compose.setContent {
            SongSelectionHost("c1-test", provider, fakePlayback(), onNotice = {}) {
                val sel = LocalSongSelection.current
                LaunchedEffect(Unit) { sel?.toggle("row:0", nonMusic) }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("selection_playlist").assertIsNotEnabled()
    }

    @Test fun h3_sleepTimerCloseDoesNotCancelWhenNoDeadlineIsShown() {
        val calls = mutableListOf<Int>()
        var dismissed = false
        compose.setContent {
            SleepTimerDialog(fakePlayback(PlaybackUiState(sleepDeadlineMs = 0L)) { calls += it }) { dismissed = true }
        }
        compose.waitForIdle()
        compose.onNodeWithText(string(R.string.close)).performClick()
        compose.waitForIdle()
        assertTrue(dismissed)
        assertTrue("Close button must not call setSleepTimer(0): $calls", calls.isEmpty())
    }

    @Test fun h3_sleepTimerShowsCancelWhenSongCountTimerActive() {
        val calls = mutableListOf<Int>()
        compose.setContent {
            SleepTimerDialog(fakePlayback(PlaybackUiState(sleepDeadlineMs = 0L, sleepSongsLeft = 3)) { calls += it }) {}
        }
        compose.waitForIdle()
        compose.onNodeWithText(string(R.string.cancel_timer)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(0), calls)
    }

    @Test fun h3_h4_autoAdvanceSeekCountsAsFinishedForEncoreAndSleepSongs() {
        assertEquals(EncoreEnded.SKIPPED, encoreEndedBy(androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_SEEK, automaticAdvance = false))
        assertEquals(EncoreEnded.FINISHED, encoreEndedBy(androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_SEEK, automaticAdvance = true))
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined)
        val audio = AudioTransitionCoordinator(context, scope, AppContainer.get(context).runtime, PlaybackEventLog(context)) { null }
        audio.markAutoAdvance("1:yt:nextSong001")
        assertTrue(audio.consumeAutoAdvance(1, "yt:nextSong001"))
        assertEquals("consumed once", false, audio.consumeAutoAdvance(1, "yt:nextSong001"))
        audio.markAutoAdvance("1:yt:nextSong001")
        assertEquals("wrong target does not match", false, audio.consumeAutoAdvance(2, "yt:other00001"))
    }

    @Test fun h9_glassRailTabsRespondToTouchTaps() {
        val model = ShellModel()
        assertEquals("Home", model.tab)
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                GlassRail(model)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("tab_library").performTouchInput { click() }
        compose.waitForIdle()
        assertEquals("Library", model.tab)
    }

    @Test fun h11_downloadSongActionCompletesAfterMenuDismisses() {
        val store = OfflineMusicStore.get(context)
        YouTubeMusicProvider.shared(context).close()
        val track = ProviderTrack("h11menu0001", "Menu Song", "Artist")
        store.remove(store.currentScope, track.videoId)
        var open by mutableStateOf(true)
        var notice = ""
        compose.setContent {
            Column {
                if (open) DownloadSongAction(track, onNotice = { notice = it }, onDismiss = { open = false })
            }
        }
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithText("Download song").assertExists() }.isSuccess }
        compose.onNodeWithText("Download song").performClick()
        compose.waitUntil(10_000) { notice == string(R.string.downloading) }
        assertEquals(string(R.string.downloading), notice)
    }

    @Test fun h11_songSelectionBarDownloadCompletesAfterClear() {
        val store = OfflineMusicStore.get(context)
        val provider = YouTubeMusicProvider.shared(context)
        provider.close()
        val track = ProviderTrack("h11bar00001", "Bar Song", "Artist")
        store.remove(store.currentScope, track.videoId)
        var notice = ""
        compose.setContent {
            SongSelectionHost("h11-bar", provider, fakePlayback(), onNotice = { notice = it }) {
                val sel = LocalSongSelection.current
                LaunchedEffect(Unit) { sel?.toggle("row:0", track) }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("selection_download").performClick()
        compose.waitUntil(10_000) { notice.isNotEmpty() && store.song(store.currentScope, track.videoId) != null }
        assertTrue("download enqueued even after bar cleared", store.song(store.currentScope, track.videoId) != null)
    }
}
