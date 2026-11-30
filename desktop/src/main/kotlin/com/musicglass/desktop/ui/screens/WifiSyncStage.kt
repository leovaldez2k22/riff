package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.musicglass.sync.encodeSyncPairingQr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.musicglass.desktop.sync.AnnounceState
import com.musicglass.desktop.sync.PairedPhoneRecord
import com.musicglass.desktop.sync.SYNC_FIREWALL_NOTICE
import com.musicglass.desktop.sync.SyncBackupEntry
import com.musicglass.desktop.sync.WifiSyncAction
import com.musicglass.desktop.sync.WifiSyncUiState
import com.musicglass.desktop.sync.announceFailureFallbackText
import com.musicglass.desktop.sync.pairingCountdownTicks
import com.musicglass.sync.CopiedSettings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats an 8-digit pairing code as `1234 5678` for display only; never logged. */
internal fun formatPairingCode(code: String): String =
    if (code.length == 8) "${code.substring(0, 4)} ${code.substring(4)}" else code

/** Formats remaining milliseconds of a pairing window as `m:ss`. */
internal fun formatCountdown(remainingMs: Long): String {
    val totalSeconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "$minutes:%02d".format(Locale.ROOT, seconds)
}

internal fun formatSyncTimestamp(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (epochMs <= 0L) return "never"
    val deltaSec = ((nowMs - epochMs) / 1000L).coerceAtLeast(0L)
    return when {
        deltaSec < 60L -> "just now"
        deltaSec < 3600L -> "${deltaSec / 60L} min ago"
        deltaSec < 86400L -> "${deltaSec / 3600L} h ago"
        else -> DateTimeFormatter.ofPattern("d MMM", Locale.ROOT)
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(epochMs))
    }
}

/**
 * PLAN.md Tasks 14.3–14.4 & 13.17 (Devices): Wi-Fi sync, Pair a phone, paired phones with Forget, and
 * output reconnection behaviour (desktop match for phone Resume on Bluetooth) inside Settings → Devices.
 */
@Composable
internal fun WifiSyncStage(
    state: WifiSyncUiState,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    nowProvider: () -> Long = System::currentTimeMillis,
    resumeOutput: Boolean? = null,
    pauseOnMute: Boolean = false,
) {
    var confirmingForget by remember { mutableStateOf<PairedPhoneRecord?>(null) }
    var confirmingCopyPhoneId by remember { mutableStateOf<String?>(null) }
    var copyChoices by remember { mutableStateOf(CopiedSettings.names) }
    var nowMs by remember { mutableLongStateOf(nowProvider()) }

    LaunchedEffect(state.enabled) {
        if (state.enabled) {
            dispatch(DesktopCommand.WifiSync(WifiSyncAction.RefreshNetwork))
        }
    }

    LaunchedEffect(state.pairingCode, state.pairingExpiresAtMs) {
        val expires = state.pairingExpiresAtMs
        if (state.pairingCode != null && expires != null) {
            pairingCountdownTicks(nowProvider = nowProvider).collect { tick ->
                nowMs = tick
                if (tick >= expires) {
                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.RefreshPairing))
                }
            }
        }
    }

    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(RiffSpace.screenEdge).testTag("wifi_sync_stage"),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.block),
    ) {
        item(key = "wifi-sync-toggle") {
            RiffSectionCard("Wi-Fi sync", Modifier.testTag("wifi_sync_controls"), tint = RiffSettingsHome.devices) {
                RiffSwitchRow(
                    label = "Sync over Wi-Fi",
                    checked = state.enabled,
                    onCheckedChange = { on -> dispatch(DesktopCommand.WifiSync(WifiSyncAction.SetEnabled(on))) },
                )
                if (!state.firewallNoticeSeen) {
                    RiffText(SYNC_FIREWALL_NOTICE, color = RiffColors.muted, maxLines = 4, modifier = Modifier.testTag("wifi_sync_firewall_notice"))
                }
                if (state.deviceName.isNotBlank()) {
                    RiffText("This PC: ${state.deviceName}", color = RiffColors.muted, maxLines = 1)
                }
                state.statusNotice?.let { notice ->
                    RiffText(notice, color = RiffColors.white, maxLines = 3, modifier = Modifier.testTag("wifi_sync_notice"))
                }
                state.listenerError?.let { error ->
                    RiffText(error, color = RiffColors.muted, maxLines = 3, modifier = Modifier.testTag("wifi_sync_error"))
                }
            }
        }

        if (state.running && state.boundPort != null) {
            item(key = "wifi-sync-address") {
                RiffSectionCard("Connection", Modifier.testTag("wifi_sync_connection"), tint = RiffSettingsHome.devices) {
                    val addresses = state.connectAddresses.ifEmpty { state.boundAddresses }
                    val formatted = addresses.joinToString(", ") { "$it:${state.boundPort}" }
                    RiffText("Address: $formatted", maxLines = 3, modifier = Modifier.testTag("wifi_sync_addresses"))
                    when (val announce = state.announceState) {
                        is AnnounceState.Active -> RiffText(
                            "Visible on this Wi-Fi as ${announce.instanceName}",
                            color = RiffColors.muted,
                            maxLines = 2,
                        )
                        is AnnounceState.Failed -> RiffText(
                            announceFailureFallbackText(addresses, state.boundPort),
                            color = RiffColors.muted,
                            maxLines = 4,
                            modifier = Modifier.testTag("wifi_sync_announce_fallback"),
                        )
                        AnnounceState.Stopped -> Unit
                    }
                }
            }

            item(key = "wifi-sync-pair") {
                RiffSectionCard("Pair a phone", Modifier.testTag("wifi_sync_pairing_card"), tint = RiffSettingsHome.devices) {
                    val primaryHost = state.connectAddresses.ifEmpty { state.boundAddresses }.firstOrNull()
                    val qrPayload = remember(primaryHost, state.boundPort, state.deviceName) {
                        primaryHost?.let { encodeSyncPairingQr(it, state.boundPort, state.deviceName.ifBlank { "Riff PC" }) }
                    }
                    val code = state.pairingCode
                    val expires = state.pairingExpiresAtMs
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RiffWifiPairing.cardGap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (qrPayload != null) {
                            SyncPairingQrCode(qrPayload, Modifier.size(RiffWifiPairing.qrSize))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                            if (code != null && expires != null) {
                                val remaining = (expires - nowMs).coerceAtLeast(0L)
                                RiffText(
                                    text = formatPairingCode(code),
                                    style = RiffPage.title,
                                    modifier = Modifier.testTag("wifi_sync_pairing_code"),
                                )
                                RiffText(
                                    text = "Enter this code on your phone · ${formatCountdown(remaining)} left",
                                    color = RiffColors.muted,
                                    maxLines = 2,
                                    modifier = Modifier.testTag("wifi_sync_pairing_countdown"),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                                    RiffButton(
                                        text = "New code",
                                        onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.OpenPairing)) },
                                        emphasis = ButtonEmphasis.Secondary,
                                    )
                                    RiffButton(
                                        text = "Cancel",
                                        onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.ClosePairing)) },
                                        emphasis = ButtonEmphasis.Quiet,
                                    )
                                }
                            } else {
                                RiffText(
                                    text = "Scan with Riff or your phone's camera, then click Allow.",
                                    color = RiffColors.muted,
                                    maxLines = 3,
                                )
                                RiffButton(
                                    text = "Pair a phone",
                                    onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.OpenPairing)) },
                                    modifier = Modifier.testTag("wifi_sync_pair_button"),
                                )
                            }
                        }
                    }
                }
            }
        }

        val playingPhone = state.pairedPhones.asSequence().filter { it.id in state.connectedPhoneIds }
            .mapNotNull { peer -> state.nowPlayingFor(peer.id)?.takeIf { it.playing }?.let { peer to it } }
            .maxByOrNull { (_, now) -> now.sentAt }
        if (playingPhone != null) {
            val (peer, phoneNow) = playingPhone
            val peerName = peer.name
            item(key = "wifi-sync-phone-now-playing") {
                RiffSectionCard("Playing on $peerName", Modifier.testTag("wifi_sync_phone_now_playing"), tint = RiffSettingsHome.devices) {
                    RiffText(phoneNow.title, style = RiffText.rowTitle, maxLines = 1)
                    if (phoneNow.artist.isNotBlank()) RiffText(phoneNow.artist, color = RiffColors.muted, maxLines = 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffButton("Open player", { dispatch(DesktopCommand.OpenRemotePlayer(peer.id)) },
                            emphasis = ButtonEmphasis.Secondary, modifier = Modifier.testTag("wifi_sync_open_player"))
                        RiffButton("Lyrics screen", { dispatch(DesktopCommand.OpenRemotePlayer(peer.id, PlayerPanel.Lyrics)) },
                            emphasis = ButtonEmphasis.Quiet, modifier = Modifier.testTag("wifi_sync_open_lyrics"))
                    }
                }
            }
        }

        if (resumeOutput != null) {
            item(key = "devices-output-resume") {
                RiffSectionCard("Output reconnection", Modifier.testTag("devices_output_resume"), tint = RiffSettingsHome.devices) {
                    RiffTooltip("The same device, within ten minutes, after Riff paused it") {
                        RiffSwitchRow("Resume when the output comes back", resumeOutput, { dispatch(DesktopCommand.SetRouteOptions(it, pauseOnMute)) })
                    }
                }
            }
        }

        item(key = "wifi-sync-diagnostics") {
            RiffButton("Diagnostics", { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Diagnostics)) },
                emphasis = ButtonEmphasis.Quiet, modifier = Modifier.testTag("wifi_sync_diagnostics"))
        }

        item(key = "wifi-sync-phones") {
            RiffSectionCard("Paired phones", Modifier.testTag("wifi_sync_paired_phones"), tint = RiffSettingsHome.devices) {
                if (state.pairedPhones.isEmpty()) {
                    RiffText("None yet.", color = RiffColors.muted, modifier = Modifier.testTag("wifi_sync_no_phones"))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        state.pairedPhones.forEach { phone ->
                            val live = phone.id in state.connectedPhoneIds
                            val confirming = confirmingForget?.id == phone.id
                            PairedPhoneRow(
                                phone = phone,
                                connectedNow = live,
                                backups = state.backupsByPhone[phone.id].orEmpty(),
                                confirmingForget = confirming,
                                confirmingCopy = confirmingCopyPhoneId == phone.id,
                                copyChoices = copyChoices,
                                nowMs = nowMs,
                                onToggleSync = { on ->
                                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.SetPhoneSyncEnabled(phone.id, on)))
                                },
                                onSyncNow = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.SyncNow(phone.id))) },
                                onRestoreBackup = { date ->
                                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.RestoreBackup(phone.id, date)))
                                },
                                onRequestCopy = { confirmingCopyPhoneId = phone.id },
                                onToggleCopyChoice = { key, on ->
                                    copyChoices = if (on) copyChoices + key else copyChoices - key
                                },
                                onConfirmCopy = {
                                    confirmingCopyPhoneId = null
                                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.CopySettingsToPhone(phone.id, copyChoices)))
                                },
                                onCancelCopy = { confirmingCopyPhoneId = null },
                                onRequestForget = { confirmingForget = phone },
                                onConfirmForget = {
                                    confirmingForget = null
                                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.ForgetPhone(phone.id)))
                                },
                                onCancelForget = { confirmingForget = null },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PairedPhoneRow(
    phone: PairedPhoneRecord,
    connectedNow: Boolean,
    backups: List<SyncBackupEntry>,
    confirmingForget: Boolean,
    confirmingCopy: Boolean,
    copyChoices: Set<String>,
    nowMs: Long,
    onToggleSync: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onRestoreBackup: (LocalDate) -> Unit,
    onRequestCopy: () -> Unit,
    onToggleCopyChoice: (String, Boolean) -> Unit,
    onConfirmCopy: () -> Unit,
    onCancelCopy: () -> Unit,
    onRequestForget: () -> Unit,
    onConfirmForget: () -> Unit,
    onCancelForget: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("wifi_sync_phone:${phone.id}"),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.tight),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
        ) {
            Column(Modifier.weight(1f)) {
                val title = if (connectedNow) "${phone.name} · Linked now" else phone.name
                RiffText(title, style = RiffText.rowTitle, maxLines = 1)
                val detail = "Connected ${formatSyncTimestamp(phone.connectedAt, nowMs)} · Synced ${formatSyncTimestamp(phone.syncedAt, nowMs)}"
                RiffText(detail, color = RiffColors.muted, maxLines = 2)
                if (phone.lastSummary.isNotBlank()) {
                    RiffText("Last sync: ${phone.lastSummary}", color = RiffColors.muted, maxLines = 2)
                }
                if (phone.lastError.isNotBlank()) {
                    RiffText("Last error: ${phone.lastError}", color = RiffColors.muted, maxLines = 2)
                }
            }
            if (connectedNow && phone.syncEnabled) {
                RiffButton(
                    text = "Sync now",
                    onClick = onSyncNow,
                    emphasis = ButtonEmphasis.Secondary,
                    modifier = Modifier.testTag("wifi_sync_now:${phone.id}"),
                )
            }
            if (connectedNow && !confirmingCopy) {
                RiffButton(
                    text = "Copy settings",
                    onClick = onRequestCopy,
                    emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("wifi_sync_copy:${phone.id}"),
                )
            }
            if (!confirmingForget) {
                RiffButton(
                    text = "Forget device",
                    onClick = onRequestForget,
                    emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("wifi_sync_forget:${phone.id}"),
                )
            }
        }
        RiffSwitchRow("Sync with this phone", phone.syncEnabled, onToggleSync)
        if (confirmingCopy) {
            Column(
                modifier = Modifier.fillMaxWidth().testTag("wifi_sync_copy_panel:${phone.id}"),
                verticalArrangement = Arrangement.spacedBy(RiffSpace.tight),
            ) {
                RiffText("One-time copy. Device settings do not stay synced after this.", color = RiffColors.muted, maxLines = 2)
                listOf(
                    CopiedSettings.BACKGROUND to "Background",
                    CopiedSettings.EQUALIZER to "Equalizer",
                    CopiedSettings.CROSSFADE to "Crossfade",
                    CopiedSettings.AUTOMIX to "Automix",
                ).forEach { (key, label) ->
                    RiffSwitchRow(label, key in copyChoices, { on -> onToggleCopyChoice(key, on) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffButton(
                        text = "Copy to ${phone.name}",
                        onClick = onConfirmCopy,
                        enabled = copyChoices.isNotEmpty(),
                        modifier = Modifier.testTag("wifi_sync_copy_confirm:${phone.id}"),
                    )
                    RiffButton(text = "Cancel", onClick = onCancelCopy, emphasis = ButtonEmphasis.Quiet)
                }
            }
        }
        if (backups.isNotEmpty()) {
            val latest = backups.first()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
            ) {
                RiffText(
                    "Backups: ${backups.size} (latest ${latest.date})",
                    color = RiffColors.muted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                RiffButton(
                    text = "Restore latest",
                    onClick = { onRestoreBackup(latest.date) },
                    emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("wifi_sync_restore:${phone.id}"),
                )
            }
        }
        if (confirmingForget) {
            Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                RiffText("Forget ${phone.name}? To connect again, pair again.", color = RiffColors.muted, modifier = Modifier.weight(1f), maxLines = 2)
                RiffButton(
                    text = "Confirm forget",
                    onClick = onConfirmForget,
                    modifier = Modifier.testTag("wifi_sync_forget_confirm:${phone.id}"),
                )
                RiffButton(text = "Cancel", onClick = onCancelForget, emphasis = ButtonEmphasis.Quiet)
            }
        }
    }
}

@Composable
private fun SyncPairingQrCode(payload: String, modifier: Modifier = Modifier) {
    val matrix = remember(payload) { blendMatrix(payload) }
    val shape = RoundedCornerShape(RiffWifiPairing.qrRadius)
    Box(modifier.clip(shape).background(Color.White).padding(RiffWifiPairing.qrQuietZone)) {
        Canvas(
            Modifier.fillMaxSize()
                .testTag("wifi_sync_qr_code")
                .semantics { contentDescription = "Wi-Fi sync pairing QR code" },
        ) {
            val cell = kotlin.math.floor(minOf(size.width, size.height) / matrix.width).coerceAtLeast(1f)
            val left = kotlin.math.floor((size.width - cell * matrix.width) / 2f)
            val top = kotlin.math.floor((size.height - cell * matrix.height) / 2f)
            for (y in 0 until matrix.height) {
                var x = 0
                while (x < matrix.width) {
                    if (!matrix[x, y]) { x++; continue }
                    val start = x
                    while (x < matrix.width && matrix[x, y]) x++
                    drawRect(
                        Color.Black,
                        androidx.compose.ui.geometry.Offset(left + start * cell, top + y * cell),
                        androidx.compose.ui.geometry.Size((x - start) * cell, cell),
                    )
                }
            }
        }
    }
}
