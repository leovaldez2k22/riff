package com.musicglass.personal

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.QueueEntry as SyncQueueEntry
import com.musicglass.sync.QueueSnapshot
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.SyncSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric Compose UI tests for the touch remote (plan item 34, `docs/touch-remote-plan-2026-11-23.md`):
 * off state (`queue_unavailable` shows transport + one line, no queue), entry-point gating on
 * [LaptopNowPlayingCard], and on state (now playing transport, queue jump/menu actions, local search -> AddToQueue).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WifiSyncRemoteScreenUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private val sampleNow = NowPlaying(
        songId = "fxsong00001", title = "Midnight Groove", artist = "Desk Band",
        artworkUrl = "", positionMs = 30_000, durationMs = 200_000, playing = true, sentAt = System.currentTimeMillis(),
    )

    private fun sampleSnapshot() = QueueSnapshot(
        revision = 3,
        entries = listOf(
            SyncQueueEntry("e1", SyncSong("fxsong00001", "Midnight Groove", "Desk Band", "", 200_000)),
            SyncQueueEntry("e2", SyncSong("fxsong00002", "Second Track", "Other Artist", "", 180_000)),
            SyncQueueEntry("e3", SyncSong("fxsong00003", "Third Track", "Third Artist", "", 210_000)),
        ),
        currentEntryId = "e1",
    )

    @Test fun offStateShowsNowPlayingAndTransportWithSingleUnavailableLine() {
        val queueState = RemoteQueueState().apply { onUnavailable() }
        val commands = mutableListOf<RemoteCommand>()

        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme {
                    WifiSyncRemoteContent(
                        laptopName = "Desk",
                        nowPlaying = sampleNow,
                        remoteQueue = queueState,
                        bottom = 0.dp,
                        onBack = {},
                        onRemote = { commands += it },
                        onMove = { _, _ -> },
                        onRemove = {},
                        onJump = {},
                        onPlayNext = {},
                        onAddTracks = {},
                        searchTracks = { Result.success(emptyList()) },
                        onNotice = {},
                    )
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("wifi_remote_now_playing").assertIsDisplayed()
        compose.onNodeWithTag("wifi_remote_play_pause").assertIsDisplayed().performClick()
        compose.onNodeWithTag("wifi_remote_next").assertIsDisplayed().performClick()
        compose.onNodeWithTag("wifi_remote_queue_unavailable")
            .assertIsDisplayed()
            .assertTextContains(context.getString(R.string.wifi_sync_remote_queue_unavailable, "Desk"))
        compose.onNodeWithTag("wifi_remote_queue_header").assertDoesNotExist()
        compose.onNodeWithTag("wifi_remote_search").assertDoesNotExist()
        assertEquals(listOf(RemoteCommand.Pause, RemoteCommand.Next), commands)
    }

    @Test fun entryPointStaysHiddenUntilLaptopAcceptsWatch() {
        val laptop = PairedLaptop("lap-1", "Desk", "192.168.1.5", 47120, 1L, 2L, 3L)
        var remoteSupported by mutableStateOf(false)
        var opened = 0

        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme {
                    LaptopNowPlayingCard(laptop, sampleNow, remoteSupported = remoteSupported, onRemote = {}, onOpenRemote = { opened++ })
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("wifi_sync_now_playing_card_lap-1").assertIsDisplayed()
        compose.onNodeWithTag("wifi_sync_open_remote_lap-1").assertDoesNotExist()

        remoteSupported = true
        compose.waitForIdle()
        compose.onNodeWithTag("wifi_sync_open_remote_lap-1").assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }

    @Test fun onStateShowsQueueSupportsJumpMenuActionsAndLocalSearchAdd() {
        val queueState = RemoteQueueState().apply { onSnapshot(sampleSnapshot()) }
        val jumped = mutableListOf<String>()
        val playNexts = mutableListOf<String>()
        val removed = mutableListOf<String>()
        val added = mutableListOf<List<ProviderTrack>>()
        val notices = mutableListOf<String>()
        val searchedQueries = mutableListOf<String>()
        val hit = ProviderTrack("fxsong00099", "Found Song", "Search Artist", null, durationMs = 195_000)

        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme {
                    WifiSyncRemoteContent(
                        laptopName = "Desk",
                        nowPlaying = sampleNow,
                        remoteQueue = queueState,
                        bottom = 0.dp,
                        onBack = {},
                        onRemote = {},
                        onMove = { _, _ -> },
                        onRemove = { removed += it },
                        onJump = { jumped += it },
                        onPlayNext = { playNexts += it },
                        onAddTracks = { added += it },
                        searchTracks = { q -> searchedQueries += q; Result.success(listOf(hit)) },
                        onNotice = { notices += it },
                    )
                }
            }
        }
        compose.waitForIdle()

        // Queue rows render and tapping jumps to the tapped entry.
        compose.onNodeWithTag("wifi_remote_list").performScrollToNode(hasTestTag("wifi_remote_row_e1"))
        compose.onNodeWithTag("wifi_remote_row_e1").assertIsDisplayed()
        compose.onNodeWithTag("wifi_remote_list").performScrollToNode(hasTestTag("wifi_remote_row_e2"))
        compose.onNodeWithTag("wifi_remote_row_e2").assertIsDisplayed().performClick()
        assertEquals(listOf("e2"), jumped)

        // Row menu offers Play next and Remove from queue.
        compose.onNodeWithTag("wifi_remote_list").performScrollToNode(hasTestTag("wifi_remote_row_e3"))
        compose.onNodeWithTag("wifi_remote_menu_e3").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.wifi_sync_remote_play_next)).performClick()
        assertEquals(listOf("e3"), playNexts)

        compose.onNodeWithTag("wifi_remote_list").performScrollToNode(hasTestTag("wifi_remote_row_e2"))
        compose.onNodeWithTag("wifi_remote_menu_e2").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.remove_from_queue)).performClick()
        assertEquals(listOf("e2"), removed)

        // Local search queries phone provider and adds result via onAddTracks (RemoteCommand.AddToQueue).
        compose.onNodeWithTag("wifi_remote_list").performScrollToNode(hasTestTag("wifi_remote_search"))
        compose.onNodeWithTag("wifi_remote_search_input").performTextInput("Found")
        compose.onNodeWithTag("wifi_remote_search_go").performClick()
        compose.waitForIdle()
        assertEquals(listOf("Found"), searchedQueries)
        compose.onNodeWithTag("wifi_remote_search_add_fxsong00099").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(listOf(listOf(hit)), added)
        assertTrue(notices.any { it.contains("Found Song") })
    }

    @Test fun pcVolumeSliderShowsWhenReportedAndDispatchesSetVolume() {
        val queueState = RemoteQueueState().apply { onSnapshot(sampleSnapshot()) }
        val commands = mutableListOf<RemoteCommand>()
        var reportedNow by mutableStateOf(sampleNow.copy(volume = -1f))

        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme {
                    WifiSyncRemoteContent(
                        laptopName = "Desk",
                        nowPlaying = reportedNow,
                        remoteQueue = queueState,
                        bottom = 0.dp,
                        onBack = {},
                        onRemote = { commands += it },
                        onMove = { _, _ -> },
                        onRemove = {},
                        onJump = {},
                        onPlayNext = {},
                        onAddTracks = {},
                        searchTracks = { Result.success(emptyList()) },
                        onNotice = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("wifi_remote_volume").assertDoesNotExist()

        reportedNow = sampleNow.copy(volume = 0.4f)
        compose.waitForIdle()
        compose.onNodeWithTag("wifi_remote_volume").assertIsDisplayed()
        compose.onNodeWithTag("wifi_remote_volume").performSemanticsAction(SemanticsActions.SetProgress) { it(0.75f) }
        compose.waitForIdle()
        assertTrue(
            "expected SetVolume(0.75f), got $commands",
            commands.any { it is RemoteCommand.SetVolume && kotlin.math.abs(it.volume - 0.75f) < 0.01f },
        )
    }
}
