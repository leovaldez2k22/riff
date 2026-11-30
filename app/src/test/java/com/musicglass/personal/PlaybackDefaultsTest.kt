package com.musicglass.personal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackDefaultsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun routeAssistanceDefaultsOnAndExplicitOptOutsSurviveReopening() {
        val defaults = AudioBoostSettings(context)
        assertTrue(defaults.bluetoothResume)
        assertTrue(defaults.pauseOnMute)
        defaults.updateBluetoothResume(false)
        defaults.updatePauseOnMute(false)
        val reopened = AudioBoostSettings(context)
        assertFalse(reopened.bluetoothResume)
        assertFalse(reopened.pauseOnMute)
    }

    @Test fun downloadBudgetDefaultsToEightGigabytesAndKeepsSavedOverrides() {
        // Its own store: the shared one from OfflineMusicStore.get keeps the preferences of whichever test made it first.
        val store = OfflineMusicStore::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(context)
        assertEquals(8L * 1024 * 1024 * 1024, store.budgetBytes)
        context.getSharedPreferences("offline_settings", Context.MODE_PRIVATE)
            .edit().putLong("budget_bytes", 4L * 1024 * 1024 * 1024).commit()
        assertEquals(4L * 1024 * 1024 * 1024, store.budgetBytes)
    }
}
