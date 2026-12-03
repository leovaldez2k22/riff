package com.musicglass.personal

import android.media.AudioDeviceInfo
import android.media.MediaRoute2Info
import org.junit.Assert.assertEquals
import org.junit.Test

/** Q14: opening the full player ended the app on Android 12 and 13, where a route cannot be asked for its type. */
class AudioRouteTypeTest {
    private val neverAsked: () -> Int = { throw NoSuchMethodError("MediaRoute2Info.getType") }

    @Test fun aPhoneOlderThanApi34IsNeverAskedForTheRouteType() {
        for (sdk in 31..33) assertEquals(-1, routeDeviceType(sdk, hasRoute = true, routeType = neverAsked))
    }

    @Test fun noSelectedRouteIsThePhoneItselfOnEveryVersion() {
        for (sdk in listOf(31, 33, 34, 36)) assertEquals(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, routeDeviceType(sdk, hasRoute = false, routeType = neverAsked))
    }

    @Test fun fromApi34TheRouteTypeBecomesTheAudioDeviceType() {
        val expected = mapOf(
            MediaRoute2Info.TYPE_BUILTIN_SPEAKER to AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            MediaRoute2Info.TYPE_WIRED_HEADSET to AudioDeviceInfo.TYPE_WIRED_HEADSET,
            MediaRoute2Info.TYPE_WIRED_HEADPHONES to AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            MediaRoute2Info.TYPE_BLUETOOTH_A2DP to AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            MediaRoute2Info.TYPE_BLE_HEADSET to AudioDeviceInfo.TYPE_BLE_HEADSET,
            MediaRoute2Info.TYPE_UNKNOWN to -1,
        )
        for ((route, device) in expected) assertEquals(device, routeDeviceType(34, hasRoute = true) { route })
    }

    @Test fun anUnknownTypeLeavesTheNameToDecideTheIcon() {
        assertEquals(OutputKind.WirelessEarphones, outputKind(routeDeviceType(31, true, neverAsked), "Fixture Buds"))
        assertEquals(OutputKind.Speaker, outputKind(routeDeviceType(31, true, neverAsked), "Phone"))
    }

    @Test fun everyOutputGetsItsOwnIcon() {
        assertEquals(OutputKind.Phone, outputKind(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "This phone"))
        assertEquals(OutputKind.WiredEarphones, outputKind(AudioDeviceInfo.TYPE_WIRED_HEADSET, "CPH0000"))
        assertEquals(OutputKind.Headphones, outputKind(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, "CPH0000"))
        assertEquals(OutputKind.Headphones, outputKind(AudioDeviceInfo.TYPE_USB_HEADSET, "USB-C Audio"))
        assertEquals(OutputKind.WirelessEarphones, outputKind(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Galaxy Buds Pro"))
        assertEquals(OutputKind.WirelessEarphones, outputKind(AudioDeviceInfo.TYPE_BLE_HEADSET, "AirPods Pro"))
        assertEquals(OutputKind.Headphones, outputKind(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "AirPods Max"))
        assertEquals(OutputKind.Tv, outputKind(AudioDeviceInfo.TYPE_HDMI, "HDMI"))
        assertEquals(OutputKind.Tv, outputKind(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Living room TV"))
        assertEquals(OutputKind.Laptop, outputKind(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Someone's MacBook"))
        assertEquals(OutputKind.entries.size, OutputKind.entries.map { it.icon.name }.toSet().size)
    }

    @Test fun aClearNameWinsOverTheKindOfConnection() {
        assertEquals(OutputKind.Speaker, outputKind(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, "Desk speaker"))
        assertEquals(OutputKind.WiredEarphones, outputKind(AudioDeviceInfo.TYPE_USB_HEADSET, "USB-C Earphones"))
        assertEquals(OutputKind.Headphones, outputKind(AudioDeviceInfo.TYPE_WIRED_HEADSET, "Studio headphones"))
    }

    @Test fun beforeApi33TheConnectedDevicesNameTheRoute() {
        val phone = listOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE to "sdk", AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to "sdk")
        val buds = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to "Galaxy Buds Pro"
        val cable = AudioDeviceInfo.TYPE_WIRED_HEADSET to "sdk"
        assertEquals(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, connectedOutputType(phone, "Phone"))
        assertEquals(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, connectedOutputType(phone + buds, "Galaxy Buds Pro"))
        assertEquals(AudioDeviceInfo.TYPE_WIRED_HEADSET, connectedOutputType(phone + cable, "Headphones"))
        // Connected, but the route has another name: the name decides, as before.
        assertEquals(-1, connectedOutputType(phone + buds, "Living room"))
    }
}
