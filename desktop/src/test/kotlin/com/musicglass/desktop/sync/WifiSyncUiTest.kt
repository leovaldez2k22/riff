package com.musicglass.desktop

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.desktop.sync.AnnounceState
import com.musicglass.desktop.sync.PairedPhoneRecord
import com.musicglass.desktop.sync.SYNC_FIREWALL_NOTICE
import com.musicglass.desktop.sync.WifiSyncAction
import com.musicglass.desktop.sync.WifiSyncUiState
import kotlinx.serialization.json.JsonObject
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PLAN.md Tasks 14.3–14.4: offscreen UI verification for WifiSyncStage and Diagnostics Wi-Fi sync facts. */
class WifiSyncUiTest {
    private fun findByTag(node: SemanticsNode, tag: String): SemanticsNode? =
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) node
        else node.children.firstNotNullOfOrNull { findByTag(it, tag) }

    @Test fun wifiSyncStageShowsFirewallNoticePairingCodeFallbackAndForgetConfirmation() = withOffscreenUi { ui ->
        val commands = mutableListOf<DesktopCommand>()
        val now = 1_700_000_000_000L
        val state = WifiSyncUiState(
            enabled = true,
            firewallNoticeSeen = true,
            deviceName = "Desk PC",
            running = true,
            boundAddresses = listOf("192.168.1.20"),
            connectAddresses = listOf("192.168.1.20"),
            boundPort = 47120,
            announceState = AnnounceState.Failed("mDNS blocked", listOf("192.168.1.20"), 47120),
            pairingCode = "12345678",
            pairingExpiresAtMs = now + 185_000L,
            pairedPhones = listOf(
                PairedPhoneRecord(
                    id = "phone-1",
                    name = "Pixel 9",
                    pairedAt = now - 600_000L,
                    connectedAt = now - 120_000L,
                    syncedAt = 0L,
                ),
            ),
            connectedPhoneIds = setOf("phone-1"),
        )
        val scene = ImageComposeScene(1200, 1800, Density(1f), ui) {
            RiffTheme(true) {
                WifiSyncStage(state, commands::add, nowProvider = { now })
            }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            val text = scene.renderedText().joinToString("\n")
            assertFalse(text.contains(SYNC_FIREWALL_NOTICE), "the notice is only shown while sync is off\n$text")
            assertTrue(text.contains("1234 5678"), text)
            assertTrue(text.contains("3:05 left"), text)
            assertTrue(text.contains("192.168.1.20:47120"), text)
            assertTrue(text.contains("Pixel 9 · Linked now"), text)
            assertTrue(text.contains("Synced never"), text)

            // Tap Forget device -> reveals Confirm forget, then dispatches ForgetPhone.
            val forgetNode = scene.semanticsOwners.firstNotNullOf { findByTag(it.rootSemanticsNode, "wifi_sync_forget:phone-1") }
            scene.sendPointerEvent(PointerEventType.Press, forgetNode.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, forgetNode.boundsInRoot.center, buttons = PointerButtons())
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render((it + 4) * 16_000_000L).close() }

            val confirmNode = scene.semanticsOwners.firstNotNullOf { findByTag(it.rootSemanticsNode, "wifi_sync_forget_confirm:phone-1") }
            scene.sendPointerEvent(PointerEventType.Press, confirmNode.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, confirmNode.boundsInRoot.center, buttons = PointerButtons())
            repeat(2) { Snapshot.sendApplyNotifications(); scene.render((it + 8) * 16_000_000L).close() }

            assertTrue(DesktopCommand.WifiSync(WifiSyncAction.RefreshNetwork) in commands, "expected RefreshNetwork on open: $commands")
            assertEquals(DesktopCommand.WifiSync(WifiSyncAction.ForgetPhone("phone-1")), commands.last())
            assertTrue(java.awt.Window.getWindows().isEmpty())
        } finally {
            scene.close()
        }
    }

    @Test fun diagnosticsStageShowsWifiSyncFacts() = withOffscreenUi { ui ->
        val syncState = WifiSyncUiState(
            enabled = true,
            running = true,
            boundAddresses = listOf("192.168.1.20"),
            boundPort = 47120,
            announceState = AnnounceState.Active("Desk PC", 47120),
            lastConnectionResult = "Connected (Pixel 9)",
        )
        val scene = ImageComposeScene(1200, 1000, Density(1f), ui) {
            RiffTheme(true) {
                DiagnosticsStage(JsonObject(emptyMap()), null, {}, wifiSync = syncState)
            }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            val text = scene.renderedText()
            assertTrue(text.contains("Wi-Fi sync"))
            assertTrue(text.contains("Listening on 192.168.1.20 (port 47120)"))
            assertTrue(text.contains("Up (Desk PC._riff._tcp, port 47120)"))
            assertTrue(text.contains("Connected (Pixel 9)"))
            assertTrue(java.awt.Window.getWindows().isEmpty())
        } finally {
            scene.close()
        }
    }

    /** Owner, 23 November 2026: the switch looked broken because it stayed off behind a second confirmation. */
    @Test fun settingsPageSwitchTurnsWifiSyncOnAtOnce() = withOffscreenUi { ui ->
        val commands = mutableListOf<DesktopCommand>()
        val state = WifiSyncUiState(enabled = false, firewallNoticeSeen = false, deviceName = "Desk PC")
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(true) { WifiSyncStage(state, commands::add) }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            val before = scene.renderedText().joinToString("\n")
            assertTrue(before.contains(SYNC_FIREWALL_NOTICE.take(40)), "the firewall notice is shown before the first turn-on\n$before")
            val row = scene.semanticsOwners.firstNotNullOf { findByTag(it.rootSemanticsNode, "wifi_sync_controls") }
            val switch = generateSequence(listOf(row)) { level -> level.flatMap { it.children }.ifEmpty { null } }.flatten()
                .first { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Switch }
            val pill = androidx.compose.ui.geometry.Offset(switch.boundsInRoot.right - 20f, switch.boundsInRoot.center.y)
            scene.sendPointerEvent(PointerEventType.Press, pill, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, pill, buttons = PointerButtons())
            repeat(2) { Snapshot.sendApplyNotifications(); scene.render((4 + it) * 16_000_000L).close() }
            assertTrue(commands.isNotEmpty() && commands.all { it == DesktopCommand.WifiSync(WifiSyncAction.SetEnabled(true)) }, "$commands")
        } finally {
            scene.close()
        }
    }

    @Test fun refreshNetworkBindingRebindsWhenAddressListChanges() {
        val dir = kotlin.io.path.createTempDirectory("riff-sync-rebind-").toFile()
        var current = listOf(java.net.InetAddress.getByName("127.0.0.1"))
        val controller = com.musicglass.desktop.sync.DesktopWifiSyncController(
            directory = dir,
            port = 0,
            addressProvider = { current },
            announcerFactory = {
                object : com.musicglass.desktop.sync.SyncAnnouncer {
                    override fun start(name: String, id: String, port: Int) = Result.success(name)
                    override fun stop() {}
                }
            },
        )
        try {
            controller.requestEnable()
            assertEquals(listOf("127.0.0.1"), controller.state.value.boundAddresses)
            assertFalse(controller.refreshNetworkBinding(), "unchanged address list should not restart listener")

            current = listOf(java.net.InetAddress.getByName("127.0.0.1"), java.net.InetAddress.getByName("127.0.0.2"))
            val code = controller.openPairing()
            assertTrue(code != null && code.length == 8, "openPairing should succeed after rebinding")
            assertEquals(setOf("127.0.0.1", "127.0.0.2"), controller.state.value.boundAddresses.toSet())
            assertFalse(controller.refreshNetworkBinding(), "second refresh after rebind should be a no-op")
        } finally {
            controller.close()
            dir.deleteRecursively()
        }
    }

    @Test fun wifiSyncRedesignPageAndPairDialogDispatchRealCommands() = withOffscreenUi { ui ->
        val commands = mutableListOf<DesktopCommand>()
        val now = 1_700_000_000_000L
        val state = WifiSyncUiState(
            enabled = true,
            firewallNoticeSeen = true,
            deviceName = "Desk PC",
            running = true,
            boundAddresses = listOf("192.168.1.24"),
            connectAddresses = listOf("192.168.1.24"),
            boundPort = 47120,
            announceState = AnnounceState.Active("Desk PC", 47120),
            pairedPhones = listOf(
                PairedPhoneRecord(
                    id = "phone-1",
                    name = "Studio Phone",
                    pairedAt = now - 600_000L,
                    connectedAt = now - 120_000L,
                    syncedAt = now - 120_000L,
                ),
            ),
            connectedPhoneIds = setOf("phone-1"),
        )
        val scene = ImageComposeScene(1600, 1000, Density(1f), ui) {
            RiffTheme(true) {
                WifiSyncRedesignPage(
                    state = state,
                    resumeOutput = true,
                    pauseOnMute = false,
                    currentPcTrack = EmptyDesktopTrack,
                    historyPlayCount = 42,
                    account = AccountState.SignedOut,
                    accountName = null,
                    avatarKey = null,
                    dispatch = commands::add,
                    nowProvider = { now },
                )
            }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            val text = scene.renderedText().joinToString("\n")
            assertTrue(text.contains("Wi-Fi sync"), text)
            assertTrue(text.contains("What stays in step"), text)
            assertTrue(text.contains("When the phone plays here"), text)
            assertTrue(text.contains("Studio Phone"), text)

            val pairBtn = scene.semanticsOwners.firstNotNullOf { findByTag(it.rootSemanticsNode, "wifi_sync_pair_button") }
            scene.sendPointerEvent(PointerEventType.Press, pairBtn.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, pairBtn.boundsInRoot.center, buttons = PointerButtons())
            repeat(2) { Snapshot.sendApplyNotifications(); scene.render((4 + it) * 16_000_000L).close() }
            assertTrue(DesktopCommand.WifiSync(WifiSyncAction.OpenPairing) in commands, "$commands")

            val diag = scene.semanticsOwners.firstNotNullOf { findByTag(it.rootSemanticsNode, "wifi_sync_diagnostics") }
            scene.sendPointerEvent(PointerEventType.Press, diag.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, diag.boundsInRoot.center, buttons = PointerButtons())
            repeat(2) { Snapshot.sendApplyNotifications(); scene.render((6 + it) * 16_000_000L).close() }
            assertTrue(DesktopCommand.SetRoute(WorkspaceRoute.Diagnostics) in commands, "$commands")
        } finally {
            scene.close()
        }
    }
}
