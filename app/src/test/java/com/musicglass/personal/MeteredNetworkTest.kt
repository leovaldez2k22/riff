package com.musicglass.personal

import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

/** Roadmap 4.6.2: the metered state follows the system's callback; a lookup reads a field. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MeteredNetworkTest {
    @After fun reset() = MeteredNetwork.setForTest(null)

    @Test fun theStateFollowsTheDefaultNetworkAndUnknownCountsAsMetered() {
        MeteredNetwork.setForTest(null)
        MeteredNetwork.start(ApplicationProvider.getApplicationContext())
        val network = ShadowNetwork.newInstance(1)
        val wifi = ShadowNetworkCapabilities.newInstance().also { shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) }
        MeteredNetwork.callback.onCapabilitiesChanged(network, wifi)
        assertFalse(MeteredNetwork.metered)
        MeteredNetwork.callback.onCapabilitiesChanged(network, ShadowNetworkCapabilities.newInstance())
        assertTrue(MeteredNetwork.metered)
        MeteredNetwork.callback.onCapabilitiesChanged(network, wifi)
        MeteredNetwork.callback.onLost(network)
        assertTrue("no network: assume metered", MeteredNetwork.metered)
    }

    @Test fun readingAfterStartMakesNoFurtherSystemCall() {
        MeteredNetwork.setForTest(false)
        // Already started: the context is not used, so even one with no services answers from the field.
        assertFalse(MeteredNetwork.metered(object : android.content.ContextWrapper(null) {}))
    }

    /**
     * AND-STREAM-01: mobile to Wi-Fi announces Wi-Fi's capabilities, then the mobile network is lost. The loss of a
     * network that is not the current default must not put the whole Wi-Fi session back on metered policy.
     */
    @Test fun aHandoverStaysUnmeteredWhenTheOldNetworkIsLostAfterTheNewOne() {
        MeteredNetwork.setForTest(null)
        MeteredNetwork.start(ApplicationProvider.getApplicationContext())
        val mobile = ShadowNetwork.newInstance(1)
        val wifi = ShadowNetwork.newInstance(2)
        val unmetered = ShadowNetworkCapabilities.newInstance()
            .also { shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) }
        MeteredNetwork.callback.onCapabilitiesChanged(mobile, ShadowNetworkCapabilities.newInstance())
        assertTrue(MeteredNetwork.metered)
        MeteredNetwork.callback.onCapabilitiesChanged(wifi, unmetered)
        assertFalse(MeteredNetwork.metered)
        MeteredNetwork.callback.onLost(mobile)
        assertFalse("Wi-Fi is still the default network", MeteredNetwork.metered)
        MeteredNetwork.callback.onLost(wifi)
        assertTrue("no network: assume metered", MeteredNetwork.metered)
    }
}
