package com.musicglass.personal

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.musicglass.sync.CopiedSettings
import com.musicglass.sync.PairedPeer
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric Compose UI tests for Wi-Fi sync Phase 2–4 phone controls:
 * item 17 (last-sync summary + persisted error), item 18 (global and per-laptop Sync off),
 * item 20 (one-time Copy settings dialog), and item 30 (collection send gating).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WifiSyncScreenUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences(WIFI_SYNC_PREFS, Context.MODE_PRIVATE)
    private val fakeSeal = object : TokenSeal {
        override fun seal(plain: String) = "sealed:$plain"
        override fun open(sealed: String) = sealed.removePrefix("sealed:")
    }

    private fun seedStore(): WifiSyncStore = WifiSyncStore(prefs, fakeSeal, { "Test phone" })

    private fun seedPairedLaptop(id: String = "laptop-1", name: String = "Desk") {
        val writer = seedStore()
        assertTrue(writer.add(PairedPeer(id, name, ByteArray(32) { it.toByte() }), "192.168.1.20", 47120))
        // Sync shared singleton's change flow so Compose observers pick up seeded prefs.
        WifiSyncStore.get(context).setSyncEnabled(true)
    }

    private fun resetSharedStore() {
        WifiSyncStore::class.java.getDeclaredField("shared").apply { isAccessible = true }.set(null, null)
    }

    @Before fun setUp() {
        resetSharedStore()
        prefs.edit().clear().commit()
        wifiSyncLink = null
    }

    @After fun tearDown() {
        wifiSyncLink = null
        prefs.edit().clear().commit()
        resetSharedStore()
    }

    private fun showScreen(notices: MutableList<String> = mutableListOf()) {
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme {
                    WifiSyncScreen(ShellModel(), 0.dp) { notices += it }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun masterAndPerLaptopSyncOffTogglesUpdateStoreAndDisableSyncNow() {
        seedPairedLaptop()
        // The per-laptop switch shows only with two or more laptops (streamlined page, 10 December 2026).
        seedPairedLaptop("laptop-2", "Studio")
        showScreen()

        val store = WifiSyncStore.get(context)
        assertTrue(store.isSyncEnabled())
        assertTrue(store.canSync("laptop-1"))

        compose.onNodeWithTag("wifi_sync_now_laptop-1").performScrollTo().assertIsEnabled()

        // Item 18: turning master Sync off disables Sync now and shows the paused explanation.
        compose.onNodeWithTag("wifi_sync_master_toggle").performScrollTo().performClick()
        compose.waitForIdle()
        assertFalse(store.isSyncEnabled())
        compose.onNodeWithText(context.getString(R.string.wifi_sync_off_detail)).assertIsDisplayed()
        compose.onNodeWithTag("wifi_sync_now_laptop-1").performScrollTo().assertIsNotEnabled()

        // Turning master Sync back on re-enables Sync now.
        compose.onNodeWithTag("wifi_sync_master_toggle").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(store.isSyncEnabled())
        compose.onNodeWithTag("wifi_sync_now_laptop-1").performScrollTo().assertIsEnabled()

        // Item 18: turning Sync off for one laptop disables Sync now for it and shows per-laptop off status.
        compose.onNodeWithTag("wifi_sync_toggle_laptop-1").performScrollTo().performClick()
        compose.waitForIdle()
        assertFalse(store.canSync("laptop-1"))
        compose.onNodeWithText(context.getString(R.string.wifi_sync_laptop_off)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("wifi_sync_now_laptop-1").performScrollTo().assertIsNotEnabled()
    }

    @Test fun pairedLaptopShowsLastSyncSummaryAndClearsPersistedErrorOnNextSync() {
        seedPairedLaptop()
        val store = WifiSyncStore.get(context)
        store.recordSync("laptop-1", sent = 2, taken = 3, summary = "Sent 2, received 3 (plays, searches)")
        store.recordError("laptop-1", "The connection dropped. Try again.")

        showScreen()

        // Item 17: both last change summary and persisted error render on the laptop card.
        compose.onNodeWithTag("wifi_sync_summary_laptop-1").performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Sent 2, received 3 (plays, searches)", substring = true)
        compose.onNodeWithTag("wifi_sync_error_laptop-1").performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("The connection dropped. Try again.", substring = true)

        // Recording a clean sync updates summary and removes the error line live via store.changes.
        store.recordSync("laptop-1", sent = 0, taken = 0, summary = "Up to date")
        compose.waitForIdle()
        compose.onNodeWithTag("wifi_sync_summary_laptop-1").performScrollTo()
            .assertTextContains("Up to date", substring = true)
        compose.onNodeWithTag("wifi_sync_error_laptop-1").assertDoesNotExist()
    }

    @Test fun copySettingsDialogTogglesAllFourOptionsAndGuardsEmptySelection() {
        seedPairedLaptop()
        showScreen()

        // Copy settings sits in the laptop's ⋯ sheet.
        compose.onNodeWithTag("wifi_sync_manage_laptop-1").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("wifi_sync_copy_laptop-1").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("wifi_sync_copy_dialog").assertIsDisplayed()
        compose.onNodeWithTag("wifi_sync_copy_confirm").assertIsEnabled()

        // Turning off all four settings disables the Copy confirm button.
        listOf(
            CopiedSettings.BACKGROUND,
            CopiedSettings.EQUALIZER,
            CopiedSettings.CROSSFADE,
            CopiedSettings.AUTOMIX,
        ).forEach { key ->
            compose.onNodeWithTag("wifi_sync_copy_opt_$key").performClick()
        }
        compose.waitForIdle()
        compose.onNodeWithTag("wifi_sync_copy_confirm").assertIsNotEnabled()

        // Re-enabling one setting re-enables the confirm button.
        compose.onNodeWithTag("wifi_sync_copy_opt_${CopiedSettings.BACKGROUND}").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("wifi_sync_copy_confirm").assertIsEnabled()
    }

    @Test fun oneLaptopShowsOnlyTheMasterSwitchUntilItsOwnIsOff() {
        seedPairedLaptop()
        showScreen()

        compose.onNodeWithTag("wifi_sync_toggle_laptop-1").assertDoesNotExist()
        compose.onNodeWithTag("wifi_sync_pair_open").performScrollTo().assertIsDisplayed()

        // A laptop already turned off keeps its switch, so it can be turned on again.
        WifiSyncStore.get(context).setLaptopSyncEnabled("laptop-1", false)
        compose.waitForIdle()
        compose.onNodeWithTag("wifi_sync_toggle_laptop-1").performScrollTo().assertIsDisplayed()
    }

    @Test fun nothingPairedOffersPairAPc() {
        showScreen()
        compose.onNodeWithTag("wifi_sync_pair_open").performScrollTo().assertIsDisplayed()
            .assertTextContains(context.getString(R.string.wifi_sync_pair_pc))
    }

    @Test fun collectionActionsStayHiddenWhenUnlinked() {
        val tracks = listOf(ProviderTrack("fxsong00001", "Track 1", "Artist", null))
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme {
                    Column {
                        SendCollectionToLaptopActions(tracks, onNotice = {}, onDismiss = {})
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Play on", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Add to the queue on", substring = true).assertDoesNotExist()
    }
}
