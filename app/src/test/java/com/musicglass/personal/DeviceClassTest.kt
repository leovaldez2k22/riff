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
class DeviceClassTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun known(modest: Boolean) = context.getSharedPreferences("device", Context.MODE_PRIVATE).edit().putBoolean("device_modest", modest).commit()

    @Test fun fourGigabytesOrAndroidsOwnWordMakeAModestPhone() {
        assertTrue(DeviceClass.modest(3_900_000_000, lowRam = false)); assertTrue(DeviceClass.modest(8_000_000_000, lowRam = true))
        assertFalse(DeviceClass.modest(5_600_000_000, lowRam = false)); assertFalse("Unknown memory is not little memory", DeviceClass.modest(0, lowRam = false))
    }
    @Test fun automaticFollowsThePhoneAndAChoiceWins() {
        known(true); val modest = AccessibilitySettings(context); assertTrue(modest.lightEffects)
        modest.updateVisualEffects(VisualEffects.Full); assertFalse(AccessibilitySettings(context).lightEffects)
        known(false); val able = AccessibilitySettings(context); able.updateVisualEffects(VisualEffects.Automatic); assertFalse(able.lightEffects)
        able.updateVisualEffects(VisualEffects.Light); assertEquals(VisualEffects.Light, AccessibilitySettings(context).visualEffects); assertTrue(able.lightEffects)
    }
}
