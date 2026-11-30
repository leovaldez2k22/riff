package com.musicglass.desktop

import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Owner, 27 November 2026: with the laptop speakers picked in Riff and the Google speaker still Windows' default, the
 * volume keys changed the silent speaker. A pick now makes the device Windows' default and Riff follows Windows.
 * The switch is a stand-in here; no test touches the real Windows setting.
 */
class WindowsDefaultPickTest {
    private val speakers = "{0.0.0.00000000}.{be6651db-0fc8-4024-ba05-def6d0ba37db}"

    private fun withHost(switch: (String) -> Boolean, block: (DesktopHost, HostContext) -> Unit) {
        val root = kotlin.io.path.createTempDirectory("windows-default-pick-").toFile()
        val bridge = DesktopAudioBridge(runtimeFactory = { sink ->
            DesktopAudioRuntime(sink, { TestPcmOutput() }, TestDecoderFactory,
                endpointEnumerator = { listOf(AudioEndpoint(speakers, "Laptop speakers", isDefault = true)) },
                routeMonitorFactory = IdleTestOutputMonitor)
        })
        val host = DesktopHost(audioBridge = bridge, directory = root, executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            enableDataLayer = false, searchProvider = { emptyList() }, catalogGateway = { DesktopCatalogPage(emptyList(), null) })
        val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
        context.switchWindowsDefault = switch
        try { host.awaitIdle().get(20, TimeUnit.SECONDS); block(host, context) } finally { host.close(); bridge.close(); root.deleteRecursively() }
    }

    @Test fun aPickWindowsTakesBecomesItsDefaultAndRiffFollowsWindows() {
        val asked = mutableListOf<String>()
        withHost({ asked += it; true }) { host, _ ->
            host.dispatch(DesktopCommand.SetOutputDevice(speakers))
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            assertEquals(listOf(speakers), asked, "Windows was asked once, for the picked device")
            assertNull(host.snapshot.outputDeviceId, "Riff follows Windows instead of pinning the device")
            assertEquals("Windows audio output changed", host.snapshot.notificationMessage)
        }
    }

    @Test fun aPickWindowsRefusesIsPlayedOnAloneAsBefore() {
        withHost({ false }) { host, _ ->
            host.dispatch(DesktopCommand.SetOutputDevice(speakers))
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            assertEquals(speakers, host.snapshot.outputDeviceId)
        }
    }
}
